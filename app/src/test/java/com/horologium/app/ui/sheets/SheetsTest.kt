package com.horologium.app.ui.sheets

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.data.AppDatabase
import com.horologium.app.data.HorologiumRepository
import com.horologium.app.domain.AvisoLido
import com.horologium.app.domain.Feriado
import com.horologium.app.domain.TipoAviso
import com.horologium.app.domain.TipoBatida.FIM
import com.horologium.app.domain.TipoBatida.INICIO
import com.horologium.app.domain.avisos
import com.horologium.app.ui.Sheet
import com.horologium.app.ui.HorologiumViewModel
import com.horologium.app.ui.theme.HorologiumTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

private fun SemanticsNodeInteraction.toque() = performSemanticsAction(SemanticsActions.OnClick)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS-w411dp-h891dp")
class SheetsTest {
    @get:Rule val rule = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .addCallback(AppDatabase.seed).build()
    private val repo = HorologiumRepository(db)
    private val dia = LocalDate.of(2026, 11, 23) // segunda
    private val hoje = dia.plusDays(2)

    @After fun fecha() = db.close()
    private fun dados() = runBlocking { repo.dados.first() }
    private fun esperaTexto(t: String) = rule.waitUntil(5_000) { rule.onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private val chamadas = mutableListOf<List<AvisoLido>>()
    private var aberto: Sheet? = null
    private var fechou = false

    private fun abrirAvisos(h: LocalDate) {
        val vm = HorologiumViewModel(repo)
        rule.setContent {
            HorologiumTheme {
                val d by vm.dados.collectAsState()
                d?.let { AvisosSheet(it, h, { l -> chamadas += l; vm.marcarLidos(l) }, { s -> aberto = s }) { fechou = true } }
            }
        }
        esperaTexto("Avisos")
    }

    @Test fun avisoHoraFaltaMarcaLidoEAbreDia() {
        runBlocking { repo.lancarBatida(dia, INICIO, dia.atTime(8, 0)); repo.lancarBatida(dia, FIM, dia.atTime(12, 0)) }
        assertTrue(avisos(hoje, dados()).any { it.tipo == TipoAviso.HORA_FALTA && it.dataJornada == dia })
        abrirAvisos(hoje)
        esperaTexto("Jornada de 23/11")
        rule.onNodeWithText("Falta de 4h00").assertExists()
        rule.onNodeWithText("Falta de 4h00").toque()
        assertEquals(listOf(listOf(AvisoLido(TipoAviso.HORA_FALTA, dia))), chamadas)
        assertEquals(Sheet.Dia(dia), aberto)
        assertTrue(fechou)
        rule.waitUntil(5_000) { AvisoLido(TipoAviso.HORA_FALTA, dia) in dados().lidos }
    }

    @Test fun marcarTodosMarcaTodos() {
        runBlocking { repo.lancarBatida(dia, INICIO, dia.atTime(8, 0)); repo.lancarBatida(dia, FIM, dia.atTime(12, 0)) }
        val todos = avisos(hoje, dados()).map { AvisoLido(it.tipo, it.dataJornada) }.toSet()
        assertTrue(todos.size >= 1)
        abrirAvisos(hoje)
        esperaTexto("Marcar todos como lidos")
        rule.onNodeWithText("Marcar todos como lidos").toque()
        assertEquals(todos, chamadas.single().toSet())
        rule.waitUntil(5_000) { dados().lidos.toSet().containsAll(todos) }
        esperaTexto("Tudo lido")
    }

    @Test fun semAvisosMostraNenhumAviso() {
        abrirAvisos(hoje)
        esperaTexto("Nenhum aviso")
        rule.onNodeWithText("Tudo lido").assertExists()
    }

    private fun abrirSemana(h: LocalDate) {
        val vm = HorologiumViewModel(repo)
        rule.setContent { HorologiumTheme { val d by vm.dados.collectAsState(); d?.let { SemanaSheet(it, h) {} } } }
        esperaTexto("Esta semana")
    }

    @Test fun semanaTituloDomingoASabadoEHojeEmAndamento() {
        val h = LocalDate.now()
        runBlocking { repo.lancarBatida(h, INICIO, h.atStartOfDay()) }
        abrirSemana(h)
        val dom = h.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
        val sab = dom.plusDays(6)
        assertEquals(DayOfWeek.SATURDAY, sab.dayOfWeek)
        rule.onNodeWithText(intervaloSemana(dom, sab)).assertExists()
        rule.onNodeWithText("em andamento").assertExists()
        rule.onNodeWithText("${diaCurto(h.dayOfWeek)} · hoje").assertExists()
    }

    @Test fun semanaMostraFeriadoSemBatida() {
        runBlocking { repo.lancarBatida(dia, INICIO, dia.atTime(8, 0)); repo.salvarFeriado(Feriado(dia.plusDays(1), "Local")) }
        abrirSemana(hoje)
        rule.onNodeWithText("Feriado").assertExists()
    }

    @Test fun semanaHojeSemBatidaDizFolgaOuFeriado() {
        runBlocking { repo.salvarFeriado(Feriado(hoje, "Local")) }
        abrirSemana(hoje)
        rule.onNodeWithText("Feriado").assertExists()
        rule.onNodeWithText("em andamento").assertDoesNotExist()
    }

    @Test fun semanaHojeSemBatidaAbonadoDizAbonado() {
        runBlocking { repo.abonar(hoje, "Atestado") }
        abrirSemana(hoje)
        rule.onNodeWithText("Abonado").assertExists()
        rule.onNodeWithText("em andamento").assertDoesNotExist()
    }

    @Test fun semanaVirandoMes() {
        abrirSemana(LocalDate.of(2026, 12, 2))
        rule.onNodeWithText("29 de novembro a 5 de dezembro").assertExists()
    }

    @Test fun semanaDomingoEhPrimeiroDia() {
        abrirSemana(LocalDate.of(2026, 11, 29)) // domingo
        rule.onNodeWithText("29 de novembro a 5 de dezembro").assertExists()
        rule.onNodeWithText("Sábado").assertDoesNotExist() // futuro fora da lista
    }

    // Para a mutação 4: dia com só INICIO, "Lançar batida" não pode oferecer INICIO de novo.
    @Test fun lancarOfereceSoProximas() {
        runBlocking { repo.lancarBatida(dia, INICIO, dia.atTime(8, 0)) }
        val vm = HorologiumViewModel(repo)
        rule.setContent { HorologiumTheme { val d by vm.dados.collectAsState(); d?.let { DiaSheet(dia, it, hoje, vm::corrigirBatida, vm::lancarBatida, vm::abonar, vm::removerAbono) {} } } }
        esperaTexto("Início do expediente")
        rule.onNodeWithText("Lançar batida").toque()
        esperaTexto("Cancelar")
        assertEquals(1, rule.onAllNodes(hasText("Início do expediente")).fetchSemanticsNodes().size)
        rule.onNodeWithText("Saída para intervalo").assertExists()
        rule.onNodeWithText("Fim do expediente").assertExists()
    }
}
