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
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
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
    @Volatile var horaRepetida = false // na volta do horário de verão, a segunda passagem da mesma hora
    @Volatile var falhar = false
    @Volatile var falhas = 0
    var conta: Flow<String?> = MutableStateFlow("a@b.com")
    fun novos() = Lembretes(this, repo.dados.map { if (falhar) { falhas++; error("banco") } else it }, conta) { relogio.atZone(ZoneId.systemDefault()).run { if (horaRepetida) withLaterOffsetAtOverlap() else this } }
    override val lembretes by lazy { novos() }
    /** Observador e receiver param antes de o banco fechar: senão falham e armam a nova tentativa no meio do teste seguinte. */
    fun encerrar() { runBlocking { escopoLembretes.coroutineContext.job.cancelAndJoin() }; db.close() }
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
    @After fun fecha() { app.encerrar(); TimeZone.setDefault(fuso) }

    private fun ate(oQue: String, cond: () -> Boolean) {
        repeat(500) { shadowOf(Looper.getMainLooper()).idle(); if (cond()) return; Thread.sleep(10) }
        throw AssertionError("não aconteceu: $oQue; alarmes ${alarmes.scheduledAlarms.map { it.triggerAtMs }}")
    }
    private fun ms(h: LocalDateTime) = h.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun alarmeEm(h: LocalDateTime) = alarmes.scheduledAlarms.map { it.triggerAtMs } == listOf(ms(h), ms(h))
    /** Os dois alarmes do mesmo lembrete, e só eles. */
    private fun esperaAlarme(h: LocalDateTime) = ate("alarmes às $h") { alarmeEm(h) }
    private fun esperaSemAlarme() = ate("nenhum alarme") { alarmes.scheduledAlarms.isEmpty() }
    private fun naTela() = notificacoes.allNotifications.map { it.extras.getString("android.title") }
    private fun bater(tipo: TipoBatida, h: LocalDateTime) = runBlocking { app.repo.baterPonto(tipo, h) }
    private fun ligar(p: PrefsLembretes = todos) = app.lembretes.salvar(p)

    private fun cancelar(op: PendingIntent) = app.getSystemService(AlarmManager::class.java).cancel(op)
    private fun pontual() = alarmes.scheduledAlarms.single { !it.isAllowWhileIdle }.operation!!
    private fun reserva() = alarmes.scheduledAlarms.single { it.isAllowWhileIdle }.operation!!

    /** O sistema dispara o alarme com o relógio em [h]: ele sai da lista e o PendingIntent chega ao receiver do manifesto. */
    private fun disparar(h: LocalDateTime, op: PendingIntent = pontual()) {
        cancelar(op)
        app.relogio = h
        op.send()
    }
    private fun receber() = runBlocking { app.lembretes.receber() }
    /** Desligar o aparelho perde os alarmes e a notificação; ligar em [h] entrega o boot. */
    private fun religar(h: LocalDateTime) {
        listOf(pontual(), reserva()).forEach(::cancelar)
        app.getSystemService(NotificationManager::class.java).cancelAll()
        app.relogio = h
        app.sendBroadcast(Intent(Intent.ACTION_BOOT_COMPLETED))
    }

    // agendar e reagendar

    @Test fun desligadoPorPadrao_ligarAgendaOsDoisAlarmesQueAcordamSemSeremExatos() {
        assertEquals(PrefsLembretes(), app.lembretes.prefs.value)
        esperaSemAlarme()
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        assertEquals(10 * 60_000L, alarmes.scheduledAlarms.single { !it.isAllowWhileIdle }.windowLengthMs)
        alarmes.scheduledAlarms.forEach {
            assertEquals(AlarmManager.RTC_WAKEUP, it.type)
            assertTrue(shadowOf(it.operation).flags and PendingIntent.FLAG_IMMUTABLE != 0)
            assertEquals(ComponentName(app, LembretesReceiver::class.java), shadowOf(it.operation).savedIntent.component)
        }
        assertFalse(pontual() == reserva())
        ligar(PrefsLembretes())
        esperaSemAlarme()
    }

    @Test fun mudarPreferenciaOuDadosTrocaOsDoisAlarmes() {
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
        assertEquals(emptyList<String>(), naTela())
        disparar(seg.atTime(17, 5))
        ate("fim") { naTela() == listOf("Você completou as horas de hoje") }
    }

    /** Em qualquer ordem, o segundo alarme do mesmo lembrete, que já estava a caminho, não avisa de novo. */
    private fun umAvisoSo(primeiro: PendingIntent, segundo: PendingIntent) {
        disparar(seg.atTime(8, 0), primeiro)
        ate("notificação") { naTela() == listOf(TipoLembrete.INICIO.texto) }
        esperaAlarme(ter.atTime(8, 0))
        app.getSystemService(NotificationManager::class.java).cancelAll() // a pessoa dispensou
        app.relogio = seg.atTime(8, 9)
        segundo.send()
        shadowOf(Looper.getMainLooper()).idle()
        receber()
        assertEquals(emptyList<String>(), naTela())
        esperaAlarme(ter.atTime(8, 0))
    }
    @Test fun pontualEDepoisReserva_umAvisoSo() { ligar(); esperaAlarme(seg.atTime(8, 0)); umAvisoSo(pontual(), reserva()) }
    @Test fun reservaEDepoisPontual_umAvisoSo() { ligar(); esperaAlarme(seg.atTime(8, 0)); umAvisoSo(reserva(), pontual()) }

    @Test fun batidaJaFeita_naoNotificaEAgendaOProximo() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        bater(INICIO, seg.atTime(7, 58))
        app.relogio = seg.atTime(8, 0)
        receber() // alarme antigo que já estava a caminho
        assertEquals(emptyList<String>(), naTela())
        esperaAlarme(seg.atTime(15, 58))
    }

    @Test fun abonoDesligadoOuHorarioTrocado_naoNotifica() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        runBlocking { app.repo.abonar(seg, "x") }
        app.relogio = seg.atTime(8, 0)
        receber()
        esperaAlarme(ter.atTime(8, 0))
        app.relogio = ter.atTime(8, 0)
        ligar(todos.copy(inicio = false))
        receber()
        esperaSemAlarme()
        assertEquals(emptyList<String>(), naTela())
    }

    @Test fun atrasoDe90MinAindaNotifica_masNaoAntesDaHoraNemNoDiaSeguinte() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        receber() // 07:00, fuso a oeste: o alarme chegou antes da hora local
        assertEquals(emptyList<String>(), naTela())
        esperaAlarme(seg.atTime(8, 0))
        disparar(seg.atTime(9, 30), reserva())
        ate("notificação") { naTela() == listOf(TipoLembrete.INICIO.texto) }
        esperaAlarme(ter.atTime(8, 0))
        disparar(ter.plusDays(1).atTime(0, 10)) // terça já acabou
        esperaAlarme(ter.plusDays(1).atTime(8, 0))
        assertEquals(emptyList<String>(), naTela())
    }

    @Test fun mudancaNoRoomDuranteOAtraso_naoPerdeOLembreteNemRepete() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        val aCaminho = reserva()
        app.relogio = seg.atTime(8, 20)
        runBlocking { app.repo.abonar(ter, "x") } // não mexe com o lembrete vencido
        ate("notificação") { naTela() == listOf(TipoLembrete.INICIO.texto) }
        esperaAlarme(seg.plusDays(2).atTime(8, 0))
        app.getSystemService(NotificationManager::class.java).cancelAll()
        aCaminho.send()
        shadowOf(Looper.getMainLooper()).idle()
        receber()
        assertEquals(emptyList<String>(), naTela())
    }

    @Test fun ligadoOuAlteradoComHorarioQueJaPassou_naoDispara() {
        app.relogio = seg.atTime(10, 0)
        ligar()
        esperaAlarme(ter.atTime(8, 0))
        ligar(todos.copy(horaInicio = LocalTime.of(9, 0)))
        esperaAlarme(ter.atTime(9, 0))
        ligar(todos.copy(horaInicio = LocalTime.of(10, 30)))
        esperaAlarme(seg.atTime(10, 30))
        app.relogio = seg.atTime(10, 40) // o das 10:30 está atrasado e deixa de existir
        ligar(todos.copy(horaInicio = LocalTime.of(10, 35)))
        esperaAlarme(ter.atTime(10, 35))
        receber()
        assertEquals(emptyList<String>(), naTela())
    }

    @Test fun batidaLancadaDepois_comMetaJaCumprida_naoDispara() {
        ligar(PrefsLembretes(fim = true))
        app.relogio = seg.atTime(17, 0)
        bater(INICIO, seg.atTime(8, 0))
        receber()
        assertEquals(emptyList<String>(), naTela())
        esperaSemAlarme()
    }

    @Test fun falhaAoLerNaoDerrubaEANovaTentativaAvisa() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        app.falhar = true
        disparar(seg.atTime(8, 0))
        esperaAlarme(seg.atTime(8, 15))
        assertEquals(emptyList<String>(), naTela())
        app.falhar = false
        disparar(seg.atTime(8, 15))
        ate("notificação") { naTela() == listOf(TipoLembrete.INICIO.texto) }
        esperaAlarme(ter.atTime(8, 0))
    }

    @Test fun falhaNoObservador_aBatidaSeguinteAindaReagenda() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        app.falhar = true
        runBlocking { app.repo.abonar(ter, "x") }
        ate("falha lida") { app.falhas > 0 }
        app.falhar = false
        bater(INICIO, seg.atTime(7, 10))
        esperaAlarme(seg.atTime(15, 10))
    }

    // tirar da tela

    @Test fun lembreteQueDeixaDeValer_saiDaTela() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        disparar(seg.atTime(8, 0))
        ate("notificação") { naTela().size == 1 }
        esperaAlarme(ter.atTime(8, 0))
        receber() // ainda vale: fica
        assertEquals(listOf(TipoLembrete.INICIO.texto), naTela())
        bater(INICIO, seg.atTime(8, 5))
        ate("fora da tela") { naTela().isEmpty() }
    }

    /** Sem batida nem alarme na virada do dia, é o Android que tira. */
    @Test fun notificacaoExpiraNoFimDaJornada() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        disparar(seg.atTime(8, 0))
        ate("notificação") { naTela().size == 1 }
        assertEquals(16 * 3_600_000L, notificacoes.allNotifications.single().timeoutAfter)
    }

    // boot, hora, fuso e atualização

    @Test fun bootDepoisDoHorario_avisaSeAindaVale_umaVez() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        religar(seg.atTime(10, 0))
        ate("notificação") { naTela() == listOf(TipoLembrete.INICIO.texto) }
        esperaAlarme(ter.atTime(8, 0))
        religar(seg.atTime(11, 0))
        esperaAlarme(ter.atTime(8, 0))
        receber()
        assertEquals(emptyList<String>(), naTela())
        religar(ter.plusDays(1).atTime(9, 0)) // desligado por dois dias: vale o de hoje
        ate("notificação") { naTela() == listOf(TipoLembrete.INICIO.texto) }
        esperaAlarme(ter.plusDays(2).atTime(8, 0))
    }

    @Test fun bootDepoisDaJornada_naoAvisa() {
        app.relogio = seg.atTime(12, 1)
        bater(INICIO, seg.atTime(8, 0)); bater(SAIDA_ALMOCO, seg.atTime(12, 0))
        ligar(PrefsLembretes(retorno = true))
        esperaAlarme(seg.atTime(13, 0))
        religar(ter.atTime(7, 0))
        esperaSemAlarme()
        assertEquals(emptyList<String>(), naTela())
    }

    @Test fun trocaDeHoraFusoEAtualizacaoReagendam() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        app.relogio = seg.atTime(7, 30)
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        assertFalse(alarmeEm(seg.atTime(8, 0)))
        app.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED))
        esperaAlarme(seg.atTime(8, 0)) // 08:00 no fuso novo
        app.relogio = ter.atTime(7, 0)
        app.sendBroadcast(Intent(Intent.ACTION_TIME_CHANGED))
        esperaAlarme(ter.atTime(8, 0))
        app.relogio = seg.atTime(7, 0)
        app.sendBroadcast(Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        esperaAlarme(seg.atTime(8, 0))
    }

    @Test fun relogioVoltaDepoisDoAviso_naoRepeteOMesmoLembrete() {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        disparar(seg.atTime(8, 0))
        ate("notificação") { naTela().size == 1 }
        app.relogio = seg.atTime(7, 30)
        receber()
        esperaAlarme(ter.atTime(8, 0))
    }

    /** Fim do horário de verão em Nova York: em 01/11/2026 a hora de 01:00 a 01:59 acontece duas vezes. */
    @Test fun relogioAdiantadoUmDiaEVoltado_oAvisoDoDiaCertoAindaSai() {
        ligar(PrefsLembretes(inicio = true)); esperaAlarme(seg.atTime(8, 0))
        disparar(seg.atTime(8, 1)); esperaAlarme(ter.atTime(8, 0))
        app.relogio = ter.atTime(9, 0); receber() // adiantou para terça: avisa e trata
        esperaAlarme(ter.plusDays(1).atTime(8, 0))
        app.relogio = seg.atTime(10, 0); receber()
        esperaAlarme(ter.atTime(8, 0))
        assertEquals(emptyList<String>(), naTela())
        disparar(ter.atTime(8, 1))
        ate("aviso de terça") { naTela().size == 1 }
    }

    private fun horaRepetida(ligadoNaSegunda: Boolean) {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        val dom = LocalDate.of(2026, 11, 1)
        val primeira = dom.atTime(1, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        app.relogio = dom.atTime(1, 10)
        app.horaRepetida = ligadoNaSegunda
        bater(INICIO, dom.atTime(0, 5)); bater(SAIDA_ALMOCO, dom.atTime(0, 30))
        ligar(PrefsLembretes(retorno = true))
        val esperado = if (ligadoNaSegunda) primeira + 3_600_000 else primeira
        ate("alarmes na passagem certa") { alarmes.scheduledAlarms.map { it.triggerAtMs } == listOf(esperado, esperado) }
        disparar(dom.atTime(1, 30))
        ate("notificação") { naTela() == listOf(TipoLembrete.RETORNO.texto) }
        esperaSemAlarme()
        app.horaRepetida = true
        app.relogio = dom.atTime(1, 10)
        receber() // a hora se repete: nem laço nem segundo aviso
        esperaSemAlarme()
    }
    @Test fun horaRepetida_avisaNaPrimeiraPassagemESoUmaVez() = horaRepetida(ligadoNaSegunda = false)
    @Test fun horaRepetida_primeiraJaPassou_usaASegunda() = horaRepetida(ligadoNaSegunda = true)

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

    /** Outro processo, com o que ficou guardado, às 08:00 do lembrete armado. */
    private fun soltoNaHora(conta: Flow<String?>): Lembretes {
        ligar()
        esperaAlarme(seg.atTime(8, 0))
        return Lembretes(app, app.repo.dados, conta) { seg.atTime(8, 0).atZone(ZoneId.systemDefault()) }
    }

    /** Sessão encerrada com o app fechado: o alarme que sobrou acorda o app, que não notifica e limpa. */
    @Test fun alarmeSemConta_naoNotificaELimpa() {
        val solto = soltoNaHora(MutableStateFlow(null))
        runBlocking { solto.receber() }
        assertEquals(emptyList<String>(), naTela())
        assertEquals(PrefsLembretes(), solto.prefs.value)
        esperaSemAlarme()
    }

    /** Sem resposta da sessão (rede lenta), vale a preferência. */
    @Test fun contaQueNaoResponde_notificaMesmoAssim() {
        val solto = soltoNaHora(MutableSharedFlow())
        runBlocking { solto.receber() }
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
