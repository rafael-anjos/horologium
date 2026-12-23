package com.horologium.app.lembretes

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.HorologiumApplication
import com.horologium.app.MainActivity
import com.horologium.app.domain.PrefsLembretes
import com.horologium.app.domain.TipoBatida
import com.horologium.app.domain.TipoBatida.*
import com.horologium.app.domain.TipoLembrete
import com.horologium.app.sync.Nuvem
import com.horologium.app.sync.Remoto
import com.horologium.app.sync.excluirContaELimpar
import com.horologium.app.sync.puxar
import com.horologium.app.sync.sairELimparAparelho
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone

/** O app de verdade (Room em arquivo, observador, receiver do manifesto), sem nuvem, com relógio e conta na mão. */
class AppDeTeste : HorologiumApplication() {
    override val nuvem: Nuvem? = null
    @Volatile var relogio: LocalDateTime = LocalDate.of(2026, 11, 23).atTime(7, 0) // segunda
    @Volatile var falhar = false
    var conta: Flow<String?> = MutableStateFlow("a@b.com")
    fun novos() = Lembretes(this, repo.dados.map { if (falhar) error("banco") else it }, conta) { relogio }
    override val lembretes by lazy { novos() }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = AppDeTeste::class)
class LembretesTest {
    private val app = ApplicationProvider.getApplicationContext<AppDeTeste>()
    private val alarmes = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val notificacoes = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val seg = LocalDate.of(2026, 11, 23)
    private val ter = seg.plusDays(1)
    private val fuso = TimeZone.getDefault()
    private val todos = PrefsLembretes(inicio = true, retorno = true, fim = true)

    @Before fun permite() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    @After fun fecha() { TimeZone.setDefault(fuso); app.db.close() }

    private fun ate(oQue: String, cond: () -> Boolean) {
        repeat(500) { shadowOf(Looper.getMainLooper()).idle(); if (cond()) return; Thread.sleep(10) }
        throw AssertionError("não aconteceu: $oQue; alarmes ${alarmes.scheduledAlarms.map { it.triggerAtMs }}")
    }
    private fun ms(h: LocalDateTime) = h.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun alarmeEm(h: LocalDateTime) = alarmes.scheduledAlarms.map { it.triggerAtMs } == listOf(ms(h))
    private fun esperaAlarme(h: LocalDateTime) = ate("alarme único às $h") { alarmeEm(h) }
    private fun esperaSemAlarme() = ate("nenhum alarme") { alarmes.scheduledAlarms.isEmpty() }
    private fun naTela() = notificacoes.allNotifications.map { it.extras.getString("android.title") }
    private fun bater(tipo: TipoBatida, h: LocalDateTime) = runBlocking { app.repo.baterPonto(tipo, h) }
    private fun ligar(p: PrefsLembretes = todos) = app.lembretes.salvar(p)

    /** O sistema dispara o alarme com o relógio em [h]: ele sai da lista e o PendingIntent chega ao receiver do manifesto. */
    private fun disparar(h: LocalDateTime) {
        val a = alarmes.scheduledAlarms.single()
        app.getSystemService(AlarmManager::class.java).cancel(a.operation!!)
        app.relogio = h
        a.operation!!.send()
    }
    private fun receber(quando: LocalDateTime?) = runBlocking { app.lembretes.receber(quando) }

    // agendar e reagendar

    @Test fun desligadoPorPadrao_ligarAgendaUmAlarmeQueAcordaSemSerExato() {
        assertEquals(PrefsLembretes(), app.lembretes.prefs.value)
        esperaSemAlarme()
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        val a = alarmes.scheduledAlarms.single()
        assertEquals(AlarmManager.RTC_WAKEUP, a.type)
        assertTrue(a.isAllowWhileIdle)
        assertTrue(shadowOf(a.operation).flags and PendingIntent.FLAG_IMMUTABLE != 0)
        assertEquals(ComponentName(app, LembretesReceiver::class.java), shadowOf(a.operation).savedIntent.component)
        ligar(PrefsLembretes())
        esperaSemAlarme()
    }

    @Test fun mudarPreferenciaOuDadosReagendaOMesmoAlarme() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        ligar(todos.copy(horaInicio = LocalTime.of(7, 30)))
        esperaAlarme(seg.atTime(7, 30))
        bater(INICIO, seg.atTime(7, 10))
        esperaAlarme(seg.atTime(15, 10))
        app.relogio = seg.atTime(12, 1)
        bater(SAIDA_ALMOCO, seg.atTime(12, 0))
        esperaAlarme(seg.atTime(13, 0))
        ligar(todos.copy(intervaloMin = 90))
        esperaAlarme(seg.atTime(13, 30))
    }

    @Test fun mudancaVindaDoWorkerDeSyncReagendaSemTelaAberta() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        val batida = JsonObject(mapOf("id" to "w1", "data_jornada" to "$seg", "tipo" to "INICIO", "horario" to "${seg}T06:30:00", "editada" to "false").mapValues { JsonPrimitive(it.value) })
        runBlocking {
            puxar(app.db, object : Remoto {
                override suspend fun upsert(tabela: String, linha: JsonObject, onConflict: String) = Unit
                override suspend fun delete(tabela: String, filtros: Map<String, String>) = Unit
                override suspend fun select(tabela: String, userId: String, ordem: List<String>, de: Long, ate: Long) =
                    if (tabela == "batida" && de == 0L) listOf(batida) else emptyList()
            }, "u1")
        }
        esperaAlarme(seg.atTime(14, 30))
    }

    @Test fun preferenciasSobrevivemAoProcesso() {
        val p = PrefsLembretes(inicio = true, fim = true, horaInicio = LocalTime.of(6, 45), intervaloMin = 45)
        ligar(p)
        assertEquals(p, app.novos().prefs.value)
    }

    // disparar

    @Test fun dispararNotificaEAgendaOProximo() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        disparar(seg.atTime(8, 4)) // o Android atrasou
        ate("notificação") { naTela() == listOf(TipoLembrete.INICIO.texto) }
        esperaAlarme(ter.atTime(8, 0))
        val n = notificacoes.allNotifications.single()
        assertEquals("lembretes", n.channelId)
        assertNull(n.extras.getCharSequence("android.text")) // só o texto fixo, sem dado do ponto
        assertEquals(MainActivity::class.java.name, shadowOf(n.contentIntent).savedIntent.component!!.className)
        assertTrue(shadowOf(n.contentIntent).flags and PendingIntent.FLAG_IMMUTABLE != 0)
    }

    @Test fun retornoEFimNotificamNaHoraDeles() {
        bater(INICIO, seg.atTime(8, 0)); bater(SAIDA_ALMOCO, seg.atTime(12, 0))
        app.relogio = seg.atTime(12, 1)
        ligar()
        esperaAlarme(seg.atTime(13, 0))
        disparar(seg.atTime(13, 0))
        ate("retorno") { naTela() == listOf("Hora de voltar do intervalo") }
        bater(RETORNO, seg.atTime(13, 5))
        esperaAlarme(seg.atTime(17, 5))
        disparar(seg.atTime(17, 5))
        ate("fim") { naTela() == listOf("Você completou as horas de hoje") } // uma só: a nova substitui
    }

    @Test fun batidaJaFeita_naoNotificaEAgendaOProximo() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        bater(INICIO, seg.atTime(7, 58))
        app.relogio = seg.atTime(8, 0)
        receber(seg.atTime(8, 0)) // alarme antigo que já estava a caminho
        assertEquals(emptyList<String>(), naTela())
        esperaAlarme(seg.atTime(15, 58))
    }

    @Test fun preferenciaDesligadaHorarioTrocadoOuAbono_naoNotifica() {
        app.relogio = seg.atTime(8, 0)
        receber(seg.atTime(8, 0))
        ligar(todos.copy(horaInicio = LocalTime.of(9, 0)))
        receber(seg.atTime(8, 0))
        ligar()
        runBlocking { app.repo.abonar(seg, "x") }
        receber(seg.atTime(8, 0))
        assertEquals(emptyList<String>(), naTela())
    }

    @Test fun perdidoPorMaisDeUmaHoraOuRelogioAtrasado_naoNotifica() {
        ligar()
        app.relogio = seg.atTime(9, 1)
        receber(seg.atTime(8, 0))
        app.relogio = seg.atTime(7, 0) // fuso a oeste: o alarme chegou antes da hora local
        receber(seg.atTime(8, 0))
        assertEquals(emptyList<String>(), naTela())
        esperaAlarme(seg.atTime(8, 0))
        app.relogio = seg.atTime(9, 0)
        receber(seg.atTime(8, 0))
        assertEquals(listOf(TipoLembrete.INICIO.texto), naTela())
    }

    @Test fun falhaAoLerNaoDerrubaETentaDeNovo() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        app.falhar = true
        disparar(seg.atTime(8, 0))
        esperaAlarme(seg.atTime(8, 15))
        assertEquals(emptyList<String>(), naTela())
        app.falhar = false
        disparar(seg.atTime(8, 15)) // a nova tentativa só reagenda
        esperaAlarme(ter.atTime(8, 0))
        assertEquals(emptyList<String>(), naTela())
    }

    // boot, hora, fuso e atualização

    @Test fun boot_agendaSoOProximoSemNotificarOPerdido() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        alarmes.scheduledAlarms.toList().forEach { app.getSystemService(AlarmManager::class.java).cancel(it.operation!!) } // desligar o aparelho perde os alarmes
        app.relogio = seg.atTime(10, 0)
        app.sendBroadcast(Intent(Intent.ACTION_BOOT_COMPLETED))
        esperaAlarme(ter.atTime(8, 0))
        assertEquals(emptyList<String>(), naTela())
    }

    @Test fun trocaDeHoraFusoEAtualizacaoReagendam() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        app.relogio = seg.atTime(8, 30)
        app.sendBroadcast(Intent(Intent.ACTION_TIME_CHANGED))
        esperaAlarme(ter.atTime(8, 0))
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        assertFalse(fuso == TimeZone.getDefault() || alarmeEm(ter.atTime(8, 0)))
        app.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED))
        esperaAlarme(ter.atTime(8, 0)) // 08:00 no fuso novo
        app.relogio = seg.atTime(7, 0)
        app.sendBroadcast(Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        esperaAlarme(seg.atTime(8, 0))
    }

    @Test fun receiverNaoExportadoESoAsPermissoesPedidas() {
        val r = app.packageManager.getReceiverInfo(ComponentName(app, LembretesReceiver::class.java), 0)
        assertFalse(r.exported)
        val pedidas = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions!!.toList()
        assertTrue(pedidas.containsAll(listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.RECEIVE_BOOT_COMPLETED)))
        assertTrue(pedidas.none { "EXACT_ALARM" in it })
    }

    // conta

    private fun notificadoEAgendado() {
        ligar(todos.copy(intervaloMin = 45))
        esperaAlarme(seg.atTime(8, 0))
        disparar(seg.atTime(8, 0))
        ate("notificação") { naTela().size == 1 }
        esperaAlarme(ter.atTime(8, 0))
    }
    private fun assertTudoApagado() {
        ate("tudo apagado") { alarmes.scheduledAlarms.isEmpty() && naTela().isEmpty() && app.lembretes.prefs.value == PrefsLembretes() }
        assertEquals(PrefsLembretes(), app.novos().prefs.value)
    }
    private fun sessaoAcaba() { (app.conta as MutableStateFlow).value = null }

    @Test fun sair_cancelaApagaETiraDaTela() {
        notificadoEAgendado()
        runBlocking { sairELimparAparelho(app.db, app.prefsSync) { sessaoAcaba() } }
        assertTudoApagado()
        (app.conta as MutableStateFlow).value = "outra@b.com" // outra conta começa do zero
        ligar(PrefsLembretes(retorno = true))
        esperaSemAlarme()
    }

    @Test fun excluirConta_cancelaApagaETiraDaTela() {
        notificadoEAgendado()
        runBlocking { excluirContaELimpar({}, app.db, app.prefsSync) { sessaoAcaba() } }
        assertTudoApagado()
    }

    @Test fun sessaoEncerrada_cancelaApagaETiraDaTela() {
        notificadoEAgendado()
        sessaoAcaba()
        assertTudoApagado()
    }

    /** Sessão encerrada com o app fechado: o alarme que sobrou acorda o app, que não notifica e limpa. */
    @Test fun alarmeSemConta_naoNotificaELimpa() {
        val solto = Lembretes(app, app.repo.dados, MutableStateFlow(null)) { seg.atTime(8, 0) }
        solto.salvar(todos)
        runBlocking { solto.receber(seg.atTime(8, 0)) }
        assertEquals(emptyList<String>(), naTela())
        assertEquals(PrefsLembretes(), solto.prefs.value)
        esperaSemAlarme()
    }

    /** Sem resposta da sessão (rede lenta), vale a preferência. */
    @Test fun contaQueNaoResponde_notificaMesmoAssim() {
        val solto = Lembretes(app, app.repo.dados, MutableSharedFlow()) { seg.atTime(8, 0) }
        solto.salvar(todos)
        runBlocking { solto.receber(seg.atTime(8, 0)) }
        assertEquals(listOf(TipoLembrete.INICIO.texto), naTela())
        assertEquals(todos, solto.prefs.value)
    }

    @Test fun liberadas_segueOAppEOCanal() {
        val nm = app.getSystemService(NotificationManager::class.java)
        assertTrue(app.lembretes.liberadas())
        notificacoes.setNotificationsEnabled(false)
        assertFalse(app.lembretes.liberadas())
        notificacoes.setNotificationsEnabled(true)
        nm.createNotificationChannel(android.app.NotificationChannel("lembretes", "x", NotificationManager.IMPORTANCE_NONE))
        assertFalse(app.lembretes.liberadas())
    }
}
