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
import com.horologium.app.domain.fimDaJornada
import com.horologium.app.domain.jornadaAtual
import com.horologium.app.domain.lembreteDaJornada
import com.horologium.app.domain.proximoLembrete
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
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
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

private const val CANAL = "lembretes"
private const val NOTIFICACAO = 1
private const val JANELA_MS = 10 * 60_000L // a menor que o Android 12+ aceita
private const val ARMADO = "armado" // horário do lembrete armado por último
private const val TRATADO = "tratado" // horário do último lembrete notificado
private const val NOVA_TENTATIVA_MIN = 15L

/** D39: preferências (só deste aparelho), os alarmes do próximo lembrete e a notificação. [conta]: e-mail da sessão, null = sem conta. */
class Lembretes(
    private val ctx: Context, private val dados: Flow<Dados>, private val conta: Flow<String?>,
    private val agora: () -> ZonedDateTime = { ZonedDateTime.now() },
) {
    private val guardado = ctx.getSharedPreferences("lembretes", Context.MODE_PRIVATE)
    private val _prefs = MutableStateFlow(PrefsLembretes().let {
        PrefsLembretes(guardado.getBoolean("inicio", it.inicio), guardado.getBoolean("retorno", it.retorno), guardado.getBoolean("fim", it.fim),
            LocalTime.ofSecondOfDay(guardado.getInt("hora_inicio", it.horaInicio.toSecondOfDay()).toLong()), guardado.getInt("intervalo_min", it.intervaloMin))
    })
    val prefs: StateFlow<PrefsLembretes> = _prefs
    private val alarmes = ctx.getSystemService(AlarmManager::class.java)
    private val notificacoes = ctx.getSystemService(NotificationManager::class.java)
    // Lê, notifica e arma sem intercalar: quem entra depois lê dados mais novos, então um alarme velho nunca fica por cima.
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
        val dados = dados.retryWhen { e, tentativa ->
            Log.w("Lembretes", "Falha ao observar os dados", e)
            delay(minOf(tentativa + 1, 60) * 1_000)
            e is Exception
        }
        protegido {
            conta.map { it != null }.distinctUntilChanged().collectLatest { conectada ->
                // Trocar uma preferência não refaz a assinatura do Room: no intervalo, uma mudança nos dados podia passar sem reagendar.
                if (!conectada) desligar()
                else prefs.map { it.algum }.distinctUntilChanged()
                    .flatMapLatest { algum -> if (algum) combine(prefs, dados) { _, _ -> } else flowOf(Unit) }.conflate().collect { atualizar() }
            }
        }
    }

    /** Alarme, boot, troca de hora ou fuso e atualização do app. Nunca lança. */
    suspend fun receber() {
        protegido {
            // Sem resposta a tempo (rede lenta renovando a sessão) vale a preferência: ela só existe enquanto há conta.
            val semConta = withTimeoutOrNull(5_000) { conta.first() == null } ?: false
            if (semConta) desligar()
        }
        atualizar()
    }

    /** Notifica o lembrete vencido que ainda vale, tira da tela o que deixou de valer e arma o próximo. Repetir não notifica de novo. */
    private suspend fun atualizar() = trava.withLock {
        val ok = protegido {
            val p = prefs.value
            val d = if (p.algum) dados.first() else null
            val agora = agora().toLocalDateTime()
            val atual = d?.let { lembreteDaJornada(agora, it, p) }
            val armado = horario(ARMADO)
            // De um dia que ainda não chegou: o relógio foi adiantado e voltou, e o aviso daquele dia ainda deve sair.
            var tratado = horario(TRATADO)?.takeIf { it.toLocalDate() <= agora.toLocalDate() }
            if (atual != null && atual.quando != tratado) {
                // Só o que foi armado antes da hora: o ligado, alterado ou lançado com o horário já passado não avisa.
                // Aparelho desligado por dias: o armado é de um dia anterior, e o início de hoje vale no lugar dele.
                val esperado = armado == atual.quando ||
                    armado != null && atual.tipo == TipoLembrete.INICIO && armado.toLocalDate() < atual.quando.toLocalDate()
                if (esperado && atual.quando <= agora) {
                    notificar(atual.tipo, fimDaJornada(jornadaAtual(agora, d.batidas), d.batidas))
                    tratado = atual.quando
                }
            }
            if (atual?.quando != tratado) notificacoes.cancel(NOTIFICACAO)
            // Relógio atrasado ou hora repetida: o que já foi tratado não volta.
            val proximo = d?.let { generateSequence(proximoLembrete(agora, it, p)) { l -> proximoLembrete(l.quando, it, p) } }
                ?.map { it.quando }?.firstOrNull { it != tratado }
            armar(proximo)
            guardado.edit { putString(ARMADO, proximo?.toString()); putString(TRATADO, tratado?.toString()) }
        }
        if (!ok) protegido { armar(agora().toLocalDateTime().plusMinutes(NOVA_TENTATIVA_MIN)) } // sem mexer em ARMADO: o vencido continua pendente
    }

    private fun horario(chave: String) = guardado.getString(chave, null)?.let(LocalDateTime::parse)

    private suspend fun desligar() = trava.withLock {
        guardado.edit { clear() }
        _prefs.value = PrefsLembretes()
        armar(null)
        notificacoes.cancel(NOTIFICACAO)
    }

    /**
     * Dois alarmes para o mesmo lembrete: a janela é pontual com o aparelho em uso, e o outro passa pelo repouso, mas pode atrasar muito.
     * Sempre os mesmos PendingIntent: armar troca os anteriores; null cancela os dois.
     */
    private fun armar(quando: LocalDateTime?) {
        val (pontual, reserva) = List(2) { PendingIntent.getBroadcast(ctx, it, Intent(ctx, LembretesReceiver::class.java), PendingIntent.FLAG_IMMUTABLE) }
        if (quando == null) {
            alarmes.cancel(pontual); alarmes.cancel(reserva)
            return
        }
        val agora = agora()
        // Fim do horário de verão: se a primeira passagem da hora repetida já foi, vale a segunda.
        val ms = quando.atZone(agora.zone).let { if (it <= agora) it.withLaterOffsetAtOverlap() else it }.toInstant().toEpochMilli()
        alarmes.setWindow(AlarmManager.RTC_WAKEUP, ms, JANELA_MS, pontual)
        alarmes.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, reserva)
    }

    /** O sistema deixa notificar? Falso sem a permissão do Android 13, com o app bloqueado ou só com o canal bloqueado. */
    fun liberadas(): Boolean = notificacoes.areNotificationsEnabled() &&
        notificacoes.getNotificationChannel(CANAL)?.importance != NotificationManager.IMPORTANCE_NONE

    /** [expira]: a virada do dia não tem alarme, então o próprio Android tira a notificação. */
    private fun notificar(tipo: TipoLembrete, expira: LocalDateTime) {
        notificacoes.createNotificationChannel(NotificationChannel(CANAL, "Lembretes de ponto", NotificationManager.IMPORTANCE_DEFAULT))
        // Mesmo Intent do ícone do app: traz a tela aberta para a frente em vez de abrir outra.
        val abrir = Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        notificacoes.notify(NOTIFICACAO, Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_lembrete).setContentTitle(tipo.texto)
            .setCategory(Notification.CATEGORY_REMINDER).setVisibility(Notification.VISIBILITY_PUBLIC) // o texto não traz dado do ponto
            .setContentIntent(PendingIntent.getActivity(ctx, 0, abrir, PendingIntent.FLAG_IMMUTABLE))
            .setTimeoutAfter(agora().let { Duration.between(it, expira.atZone(it.zone)).toMillis() })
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

@SuppressLint("UnsafeProtectedBroadcastReceiver") // não exportado, e qualquer aviso só relê os dados, sem confiar no Intent
class LembretesReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? HorologiumApplication ?: return
        val pendente = goAsync()
        app.escopoLembretes.launch {
            try { app.lembretes.receber() } finally { pendente.finish() }
        }
    }
}
