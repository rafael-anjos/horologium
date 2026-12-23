package com.horologium.app.ui.sheets

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.data.AppDatabase
import com.horologium.app.data.HorologiumRepository
import com.horologium.app.domain.Abono
import com.horologium.app.domain.ERRO_LIMITE
import com.horologium.app.domain.ERRO_ORDEM
import com.horologium.app.domain.ERRO_VIZINHA
import com.horologium.app.domain.Feriado
import com.horologium.app.domain.TipoBatida.FIM
import com.horologium.app.domain.TipoBatida.INICIO
import com.horologium.app.ui.HorologiumViewModel
import com.horologium.app.ui.theme.HorologiumTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

// Toque injetado não chega à janela do ModalBottomSheet no Robolectric; a ação semântica chama o mesmo onClick.
private fun SemanticsNodeInteraction.toque() = performSemanticsAction(SemanticsActions.OnClick)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS-w411dp-h891dp")
class DiaSheetTest {
    @get:Rule val rule = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .addCallback(AppDatabase.seed).build()
    private val repo = HorologiumRepository(db)
    private val dia = LocalDate.of(2026, 11, 23) // segunda, meta 8h

    @After fun fecha() = db.close()

    private fun batidas() = runBlocking { repo.dados.first().batidas.sortedBy { it.horario } }

    private fun abrir() {
        runBlocking {
            repo.lancarBatida(dia, INICIO, dia.atTime(8, 0))
            repo.lancarBatida(dia, FIM, dia.atTime(17, 0))
        }
        val vm = HorologiumViewModel(repo)
        rule.setContent {
            HorologiumTheme {
                val d by vm.dados.collectAsState() // stateIn no Main: o Flow do Room emite em thread de IO
                d?.let { DiaSheet(dia, it, dia.plusDays(2), vm::corrigirBatida, vm::lancarBatida, vm::abonar, vm::removerAbono) {} }
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Fim do expediente")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun corrigirFimParaAntesDoInicioMostraErroSemAlterar() {
        abrir()
        val antes = batidas()
        rule.onNodeWithContentDescription("Corrigir Fim do expediente, 17:00").toque()
        rule.onNodeWithText("(dia seguinte)").assertDoesNotExist()
        rule.onNodeWithContentDescription("7 hours").toque() // mostrador do TimePicker (locale fixo em en-US no @Config): 07:00, antes do INICIO 08:00
        rule.onNodeWithText("(dia seguinte)").assertExists() // D38: avisa antes de salvar
        rule.onNodeWithText("Salvar").toque()

        rule.onNodeWithText(ERRO_LIMITE).assertExists()
        rule.waitForIdle()
        assertEquals(antes, batidas())
    }

    @Test fun validacaoLocalNaoChamaAcaoComOrdemImpossivel() {
        abrir()
        val bs = batidas()
        var chamou = false
        val depois = dia.plusDays(2).atStartOfDay()
        assertEquals(ERRO_LIMITE, corrigir(bs, bs[1], LocalTime.of(7, 0), depois) { _, _ -> chamou = true })
        assertEquals(ERRO_ORDEM, lancar(bs, dia, INICIO, LocalTime.of(9, 0), depois) { _, _, _ -> chamou = true })
        assertEquals(false, chamou)
        assertNull(corrigir(bs, bs[1], LocalTime.of(18, 0), depois) { _, _ -> chamou = true })
        assertEquals(true, chamou)
    }

    @Test fun horarioFuturoDeHojeRejeitadoSemChamarAcao() {
        val agora = dia.atTime(10, 0) // "hoje" às 10h
        val inicio = com.horologium.app.domain.Batida("i", dia, INICIO, dia.atTime(8, 0))
        var chamou = false
        assertEquals(ERRO_FUTURO, lancar(listOf(inicio), dia, FIM, LocalTime.of(18, 0), agora) { _, _, _ -> chamou = true })
        assertEquals(ERRO_FUTURO, corrigir(listOf(inicio), inicio, LocalTime.of(10, 1), agora) { _, _ -> chamou = true })
        assertEquals(false, chamou)
        assertNull(lancar(listOf(inicio), dia, FIM, agora.toLocalTime(), agora) { _, _, _ -> chamou = true }) // exatamente agora vale
        assertEquals(true, chamou)
    }

    // D38

    @Test fun horaMenorQueAAnteriorValeParaODiaSeguinte() {
        val inicio = com.horologium.app.domain.Batida("i", dia, INICIO, dia.atTime(22, 0))
        val madrugada = dia.plusDays(1).atTime(7, 0)
        val gravados = mutableListOf<LocalDateTime>()
        assertNull(lancar(listOf(inicio), dia, FIM, LocalTime.of(6, 0), madrugada) { _, _, h -> gravados += h })
        assertEquals(ERRO_FUTURO, lancar(listOf(inicio), dia, FIM, LocalTime.of(7, 1), madrugada) { _, _, h -> gravados += h })
        val fim = com.horologium.app.domain.Batida("f", dia, FIM, dia.plusDays(1).atTime(6, 0))
        assertNull(corrigir(listOf(inicio, fim), fim, LocalTime.of(23, 0), madrugada) { _, h -> gravados += h })
        assertEquals(ERRO_LIMITE, corrigir(listOf(inicio, fim), inicio, LocalTime.of(7, 0), madrugada) { _, h -> gravados += h })
        val outroDia = com.horologium.app.domain.Batida("o", dia.plusDays(1), INICIO, dia.plusDays(1).atTime(5, 0))
        assertEquals(ERRO_VIZINHA, lancar(listOf(inicio, outroDia), dia, FIM, LocalTime.of(6, 0), madrugada) { _, _, h -> gravados += h })
        assertEquals(listOf(dia.plusDays(1).atTime(6, 0), dia.atTime(23, 0)), gravados)
    }

    @Test fun batidaNoDiaSeguinteEMarcadaNaTelaENoLapis() {
        abrir()
        rule.onNodeWithText("(dia seguinte)").assertDoesNotExist()
        val (inicio, fim) = batidas()
        runBlocking { repo.corrigirBatida(inicio.id, dia.atTime(16, 0)); repo.corrigirBatida(fim.id, dia.plusDays(1).atTime(1, 0)) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("(dia seguinte)")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Corrigir Fim do expediente, 01:00 (dia seguinte)").assertExists()
    }

    @Test fun abonoExigeMotivoEGrava() {
        abrir()
        rule.onNodeWithText("Abono").toque()
        rule.onNodeWithText("Salvar abono").assertIsNotEnabled()
        rule.onNode(hasSetTextAction()).performTextInput("   ")
        rule.onNodeWithText("Salvar abono").assertIsNotEnabled()

        rule.onNode(hasSetTextAction()).performTextInput("Atestado")
        rule.onNodeWithText("Salvar abono").assertIsEnabled().toque()

        rule.waitUntil(5_000) { runBlocking { repo.dados.first().abonos } == listOf(Abono(dia, "   Atestado".trim())) }
        rule.onNodeWithText("Remover abono").assertExists()
        rule.onNodeWithText("Motivo: Atestado").assertExists()
    }

    @Test fun feriadoMostraONomeEAindaAceitaAbono() {
        runBlocking { repo.salvarFeriado(Feriado(dia, "Aniversário da cidade")) }
        abrir()
        rule.onNodeWithText("Feriado").assertExists()
        rule.onNodeWithText("Feriado: Aniversário da cidade").assertExists()
        rule.onNodeWithText("Hora extra +9h00").assertExists()
        rule.onNodeWithText("Abono").assertExists()

        runBlocking { repo.abonar(dia, "Atestado") }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Motivo: Atestado")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Feriado").assertExists()
        rule.onNodeWithText("Abonado").assertDoesNotExist()
    }

    /** Correção e abono não ficam abertos juntos; abrir um limpa o erro do outro. O diálogo diz qual batida corrige. */
    @Test fun corrigirEAbonoSeExcluemELimpamOErro() {
        abrir()
        rule.onNodeWithText("Abono").toque()
        rule.onNodeWithText("Motivo do abono").assertExists()
        rule.onNodeWithContentDescription("Corrigir Fim do expediente, 17:00").toque()
        rule.onNodeWithText("Motivo do abono").assertDoesNotExist()
        rule.onNodeWithText("Corrigir Fim do expediente").assertExists()
        rule.onNodeWithContentDescription("7 hours").toque()
        rule.onNodeWithText("Salvar").toque()
        rule.onNodeWithText(ERRO_LIMITE).assertExists()

        rule.onNodeWithText("Abono").toque()
        rule.onNodeWithText(ERRO_LIMITE).assertDoesNotExist()
        rule.onNodeWithText("Motivo do abono").assertExists()
        rule.onNodeWithContentDescription("Corrigir Início do expediente, 08:00").toque()
        rule.onNodeWithText("Motivo do abono").assertDoesNotExist()
        rule.onNodeWithText("Abono").toque() // com o diálogo aberto, o abono fecha a correção
        rule.onNodeWithText("Corrigir Início do expediente").assertDoesNotExist()
    }

    /** Cada lápis tem nome próprio no TalkBack. */
    @Test fun lapisTemDescricaoUnica() {
        abrir()
        rule.onNodeWithContentDescription("Corrigir Início do expediente, 08:00").assertExists()
        rule.onNodeWithContentDescription("Corrigir Fim do expediente, 17:00").assertExists()
        rule.onAllNodesWithContentDescription("Corrigir batida").assertCountEquals(0)
    }

    @Config(qualifiers = "en-rUS-w360dp-h800dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // medida real do texto; no modo legado cada letra vale 1px
    @Test fun botoesNaoCortamOTextoEm360dp() {
        abrir()
        for (t in listOf("Lançar batida", "Abono")) {
            val layout = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(t, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
            assertEquals(t, false, layout.single().hasVisualOverflow)
        }
    }
}
