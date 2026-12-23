package com.horologium.app.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.data.AppDatabase
import com.horologium.app.data.HorologiumRepository
import com.horologium.app.domain.Feriado
import com.horologium.app.domain.TipoBatida
import com.horologium.app.ui.history.HistoryScreen
import com.horologium.app.ui.theme.HorologiumTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class HistoryScreenTest {
    @get:Rule val rule = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .addCallback(AppDatabase.seed).build()
    private val repo = HorologiumRepository(db)

    @After fun fecha() = db.close()

    private val hoje = LocalDate.of(2026, 11, 26) // quinta; seg 23, ter 24 e qua 25 têm meta de 8h
    private val extra = LocalDate.of(2026, 11, 23)
    private val falta = LocalDate.of(2026, 11, 24)
    private val zero = LocalDate.of(2026, 11, 25)
    private var aberto: Sheet? = null

    private fun jornada(dia: LocalDate, ini: Int, fim: Int) = runBlocking {
        repo.lancarBatida(dia, TipoBatida.INICIO, dia.atTime(ini, 0))
        repo.lancarBatida(dia, TipoBatida.FIM, dia.atTime(fim, 0))
    }

    @Before fun abreHistorico() {
        jornada(extra, 8, 17) // +1h00
        jornada(falta, 8, 15) // −1h00
        jornada(zero, 8, 16) // 0h00
        rule.setContent {
            val d by repo.dados.collectAsState(null)
            HorologiumTheme { HistoryScreen(d, hoje, exportar = {}) { aberto = it } }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("+1h00")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun topo(texto: String) = rule.onNodeWithText(texto).fetchSemanticsNode().boundsInRoot.top

    @Test
    fun filtroFaltasEToqueAbreODia() {
        rule.onNodeWithText("Faltas").performClick()
        rule.onNodeWithText("+1h00").assertDoesNotExist()
        // shortcut: Robolectric legacy não suporta Path de cantos assimétricos, voltar a performClick se migrar para graphics NATIVE
        rule.onNodeWithText("−1h00").performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle { assertEquals(Sheet.Dia(falta), aberto) }
    }

    @Test
    fun saldoZeroSoApareceEmTodos() {
        val linhaZero = hasText("08:00 – 16:00")
        rule.onNode(linhaZero).assertExists()
        rule.onNodeWithText("Faltas").performClick()
        rule.onNode(linhaZero).assertDoesNotExist()
        rule.onNodeWithText("Extras").performClick()
        rule.onNode(linhaZero).assertDoesNotExist()
        rule.onNodeWithText("Todos").performClick()
        rule.onNode(linhaZero).assertExists()
    }

    @Test
    fun exportarDesabilitadoEmPeriodoSemDias() {
        rule.onNodeWithText("Exportar PDF").assertIsEnabled()
        rule.onNodeWithText("Exportar planilha").assertIsEnabled()
        rule.onNodeWithContentDescription("Próximo").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithText("Exportar PDF").assertIsNotEnabled()
        rule.onNodeWithText("Exportar planilha").assertIsNotEnabled()
    }

    @Test
    fun feriadoSemBatidaNaoApareceComoSemLancamento() {
        runBlocking {
            repo.dados.first().batidas.filter { it.dataJornada == zero }.asReversed().forEach { repo.excluirBatida(it.id) }
            repo.salvarFeriado(Feriado(zero, "Local"))
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Feriado")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("dia de feriado").assertExists()
        rule.onNodeWithText("feriado").assertExists()
    }

    @Test
    fun hojeSemBatidaEmFeriadoDizFeriado() {
        rule.onNodeWithText("Sem lançamento").assertExists()
        runBlocking { repo.salvarFeriado(Feriado(hoje, "Local")) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Feriado")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Sem lançamento").assertDoesNotExist()
        rule.onNodeWithText("hoje").assertExists()
    }

    @Test
    fun hojeSemBatidaAbonadoDizAbonado() {
        runBlocking { repo.abonar(hoje, "Atestado") }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Abonado")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("dia abonado").assertExists()
        rule.onNodeWithText("Sem lançamento").assertDoesNotExist()
    }

    @Test
    fun fimNoDiaSeguinteEMarcado() {
        runBlocking {
            repo.dados.first().batidas.last { it.dataJornada == zero }.let { repo.corrigirBatida(it.id, zero.atTime(23, 0)) }
            repo.dados.first().batidas.first { it.dataJornada == zero }.let { repo.corrigirBatida(it.id, zero.atTime(22, 0)) }
            repo.dados.first().batidas.last { it.dataJornada == zero }.let { repo.corrigirBatida(it.id, hoje.atTime(6, 0)) }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("22:00 – 06:00 (dia seguinte)")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun listaEmOrdemDecrescente() {
        assertTrue(topo("−1h00") < topo("+1h00")) // dia 24 acima do dia 23
    }
}
