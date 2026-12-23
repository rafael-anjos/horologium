package com.horologium.app.lembretes

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.edit
import com.horologium.app.HorologiumApplication
import com.horologium.app.MainActivity
import com.horologium.app.R
import com.horologium.app.domain.Dados
import com.horologium.app.domain.PrefsLembretes
import com.horologium.app.domain.TipoLembrete
import com.horologium.app.domain.proximoLembrete
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

private const val CANAL = "lembretes"
private const val NOTIFICACAO = 1
private const val QUANDO = "quando"
private const val TOLERANCIA_ATRASO_MIN = 60L // o Doze segura o alarme por minutos; acima disso o lembrete foi perdido
private const val NOVA_TENTATIVA_MIN = 15L

/** D39: preferências (só deste aparelho), o único alarme e a notificação. [conta]: e-mail da sessão, null = sem conta. */
class Lembretes(
    private val ctx: Context, private val dados: Flow<Dados>, private val conta: Flow<String?>,
    private val agora: () -> LocalDateTime = { LocalDateTime.now() },
) {
    private val guardado = ctx.getSharedPreferences("lembretes", Context.MODE_PRIVATE)
    private val _prefs = MutableStateFlow(PrefsLembretes().let {
        PrefsLembretes(guardado.getBoolean("inicio", it.inicio), guardado.getBoolean("retorno", it.retorno), guardado.getBoolean("fim", it.fim),
            LocalTime.ofSecondOfDay(guardado.getInt("hora_inicio", it.horaInicio.toSecondOfDay()).toLong()), guardado.getInt("intervalo_min", it.intervaloMin))
    })
    val prefs: StateFlow<PrefsLembretes> = _prefs
    private val alarmes = ctx.getSystemService(AlarmManager::class.java)
    private val notificacoes = ctx.getSystemService(NotificationManager::class.java)
    // Lê e arma sem intercalar: quem entra depois lê dados mais novos, então um alarme velho nunca fica por cima.
    private val trava = Mutex()

    fun salvar(p: PrefsLembretes) {
        guardado.edit {
            putBoolean("inicio", p.inicio); putBoolean("retorno", p.retorno); putBoolean("fim", p.fim)
            putInt("hora_inicio", p.horaInicio.toSecondOfDay()); putInt("intervalo_min", p.intervaloMin)
        }
        _prefs.value = p // o observador reagenda
    }

    /** Desde que o processo sobe, com ou sem tela: conta, preferências e qualquer mudança no Room, inclusive a do worker de sync. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observar(escopo: CoroutineScope) = escopo.launch {
        protegido {
            conta.map { it != null }.distinctUntilChanged().collectLatest { conectada ->
                // Trocar uma preferência não refaz a assinatura do Room: no intervalo, uma mudança nos dados podia passar sem reagendar.
                if (!conectada) desligar()
                else prefs.map { it.algum }.distinctUntilChanged()
                    .flatMapLatest { algum -> if (algum) combine(prefs, dados) { _, _ -> } else flowOf(Unit) }.conflate().collect { reagendar() }
            }
        }
    }

    /** Alarme, boot, troca de hora ou fuso e atualização do app. [quando]: horário do lembrete que disparou, null nos outros. Nunca lança. */
    suspend fun receber(quando: LocalDateTime?) {
        protegido {
            // Sem resposta a tempo (rede lenta renovando a sessão) vale a preferência: ela só existe enquanto há conta.
            val semConta = withTimeoutOrNull(5_000) { conta.first() == null } ?: false
            if (semConta) desligar() else if (quando != null) notificarSeValer(quando)
        }
        reagendar()
    }

    private suspend fun reagendar() = trava.withLock {
        val ok = protegido {
            val p = prefs.value
            armar(if (p.algum) proximoLembrete(agora(), dados.first(), p)?.quando else null)
        }
        if (!ok) protegido { armar(agora().plusMinutes(NOVA_TENTATIVA_MIN)) } // não bate com lembrete nenhum: só reagenda
    }

    private suspend fun notificarSeValer(quando: LocalDateTime) = trava.withLock {
        if (agora() !in quando..quando.plusMinutes(TOLERANCIA_ATRASO_MIN)) return@withLock
        val l = proximoLembrete(quando.minusNanos(1), dados.first(), prefs.value)
        if (l?.quando == quando) notificar(l.tipo)
    }

    private suspend fun desligar() = trava.withLock {
        guardado.edit { clear() }
        _prefs.value = PrefsLembretes()
        armar(null)
        notificacoes.cancel(NOTIFICACAO)
    }

    /** Sempre o mesmo PendingIntent: armar troca o alarme anterior; null cancela. */
    private fun armar(quando: LocalDateTime?) {
        val pi = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, LembretesReceiver::class.java).putExtra(QUANDO, quando?.toString()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (quando == null) alarmes.cancel(pi)
        else alarmes.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi)
    }

    /** O sistema deixa notificar? Falso sem a permissão do Android 13, com o app bloqueado ou só com o canal bloqueado. */
    fun liberadas(): Boolean = notificacoes.areNotificationsEnabled() &&
        notificacoes.getNotificationChannel(CANAL)?.importance != NotificationManager.IMPORTANCE_NONE

    private fun notificar(tipo: TipoLembrete) {
        notificacoes.createNotificationChannel(NotificationChannel(CANAL, "Lembretes de ponto", NotificationManager.IMPORTANCE_DEFAULT))
        // Mesmo Intent do ícone do app: traz a tela aberta para a frente em vez de abrir outra.
        val abrir = Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        notificacoes.notify(NOTIFICACAO, Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_lembrete).setContentTitle(tipo.texto)
            .setCategory(Notification.CATEGORY_REMINDER).setVisibility(Notification.VISIBILITY_PUBLIC) // o texto não traz dado do ponto
            .setContentIntent(PendingIntent.getActivity(ctx, 0, abrir, PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true).build())
    }

    private suspend fun protegido(bloco: suspend () -> Unit): Boolean = try {
        bloco(); true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("Lembretes", "Falha ao lembrar ou agendar", e); false
    }
}

@SuppressLint("UnsafeProtectedBroadcastReceiver") // não exportado, e qualquer aviso só relê os dados e reagenda
class LembretesReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? HorologiumApplication ?: return
        val quando = intent.getStringExtra(QUANDO)?.let(LocalDateTime::parse)
        val pendente = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try { app.lembretes.receber(quando) } finally { pendente.finish() }
        }
    }
}
