package com.horologium.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.data.AppDatabase
import com.horologium.app.data.HorologiumRepository
import com.horologium.app.domain.Batida
import com.horologium.app.domain.ConfigApp
import com.horologium.app.domain.Feriado
import com.horologium.app.domain.PeriodoModo
import com.horologium.app.domain.TipoBatida
import com.horologium.app.ui.home.HomeScreen
import com.horologium.app.ui.theme.HorologiumTheme
import kotlinx.coroutines.flow.MutableStateFlow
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
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp") // na tela padrão do Robolectric o snackbar cobre os botões
class HomeScreenTest {
    @get:Rule val rule = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .addCallback(AppDatabase.seed).build()

    @After fun fecha() = db.close()

    private fun espera(m: SemanticsMatcher) = rule.waitUntil(5_000) { rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
    private fun some(m: SemanticsMatcher) = rule.waitUntil(5_000) { rule.onAllNodes(m).fetchSemanticsNodes().isEmpty() }

    // O repositório grava segundos inteiros; duas batidas no mesmo segundo violam "horários estritamente crescentes".
    private fun passaUmSegundo() = Thread.sleep(1_100)

    @Test
    fun fluxoDeBatidasComDesfazer() {
        rule.setContent { HorologiumApp(HorologiumViewModel(HorologiumRepository(db))) }

        espera(hasText("Iniciar expediente"))
        rule.onNodeWithText("Iniciar expediente").performClick()
        espera(hasText("Intervalo"))
        // D28: checkpoint pendente só com o círculo (e a descrição para o TalkBack); sem barra de meta.
        rule.onNodeWithText("--:--").assertDoesNotExist()
        rule.onNode(hasContentDescription("Próxima batida ainda não registrada")).assertExists()
        rule.onNodeWithText("meta", substring = true).assertDoesNotExist()
        passaUmSegundo()
        rule.onNodeWithText("Finalizar").performClick()
        espera(hasText("Jornada encerrada"))
        rule.onNodeWithText("Jornada encerrada").assertIsNotEnabled()
        some(hasText("Intervalo"))

        rule.onNodeWithText("Desfazer").performClick()
        espera(hasText("Intervalo"))
        rule.onNodeWithText("Finalizar").assertExists()
        some(hasText("Jornada encerrada"))
    }

    @Test
    fun jornadaCompletaComIntervalo() {
        rule.setContent { HorologiumApp(HorologiumViewModel(HorologiumRepository(db))) }

        espera(hasText("Iniciar expediente"))
        rule.onNodeWithText("Iniciar expediente").performClick()
        espera(hasText("Intervalo"))
        // Protótipo: Intervalo à esquerda de Finalizar.
        assertTrue(rule.onNodeWithText("Intervalo").getBoundsInRoot().right <= rule.onNodeWithText("Finalizar").getBoundsInRoot().left)
        passaUmSegundo()
        rule.onNodeWithText("Intervalo").performClick()
        espera(hasText("Retorno"))
        some(hasText("Finalizar"))
        passaUmSegundo()
        rule.onNodeWithText("Retorno").performClick()
        espera(hasText("Finalizar"))
        some(hasText("Retorno"))
        passaUmSegundo()
        rule.onNodeWithText("Finalizar").performClick()
        espera(hasText("Jornada encerrada"))
        rule.onNodeWithText("Jornada encerrada").assertIsNotEnabled()
    }

    @Test
    fun avisoNovoSubstituiOAnteriorEDesfazerContinua() {
        val vm = HorologiumViewModel(HorologiumRepository(db))
        rule.setContent { HorologiumApp(vm) }
        espera(hasText("Iniciar expediente"))
        vm.exportar { false }
        espera(hasText("Não foi possível salvar o arquivo."))
        val antes = rule.mainClock.currentTime
        vm.salvarFeriado(Feriado(LocalDate.now(), "Local"))
        espera(hasText("Feriado de", substring = true))
        assertTrue(rule.mainClock.currentTime - antes < 2_000) // sozinho, o anterior ficaria 4 s

        rule.onNodeWithText("Iniciar expediente").performClick()
        espera(hasText("Desfazer"))
        some(hasText("Feriado de", substring = true))
        rule.onNodeWithText("Desfazer").performClick()
        espera(hasText("Iniciar expediente"))
    }

    /** D38: na madrugada o card segue a jornada de ontem, com a data real, e oferece "Iniciar novo dia". */
    @Test
    fun jornadaDeOntemEmAndamentoOfereceIniciarNovoDia() {
        val hoje = LocalDate.now()
        val ontem = hoje.minusDays(1)
        val dados = runBlocking {
            val repo = HorologiumRepository(db)
            repo.baterPonto(TipoBatida.INICIO, ontem.atTime(23, 0))
            repo.baterPonto(TipoBatida.SAIDA_ALMOCO, hoje.atStartOfDay())
            repo.dados.first()
        }
        val batidos = mutableListOf<TipoBatida>()
        rule.setContent { HorologiumTheme { HomeScreen(dados, ontem, { t, _ -> batidos += t }, {}, SnackbarHostState()) {} } }
        rule.onNodeWithText("Jornada iniciada ontem").assertExists()
        rule.onNodeWithText("${hoje.dayOfMonth} de ${mes(hoje)} de ${hoje.year}").assertExists()
        rule.onNodeWithText("trabalhadas hoje").assertDoesNotExist()
        rule.onNode(hasContentDescription("Intervalo às 00:00 (dia seguinte)")).assertExists()
        rule.onNodeWithText("Retorno").performClick()
        rule.onNodeWithText("Iniciar novo dia").performClick()
        rule.onNodeWithText("Cancelar").performClick()
        assertEquals(listOf(TipoBatida.RETORNO), batidos)
        rule.onNodeWithText("Iniciar novo dia").performClick()
        rule.onNodeWithText("Iniciar").performClick()
        rule.onNodeWithText("Iniciar novo dia?").assertDoesNotExist()
        assertEquals(listOf(TipoBatida.RETORNO, TipoBatida.INICIO), batidos)
    }

    /** A tela já passou para hoje: o aviso conta como terminou a jornada de ontem. */
    @Test
    fun finalizarDepoisDaMeiaNoiteMostraOTotalDeOntem() {
        val hoje = LocalDate.now()
        val ontem = hoje.minusDays(1)
        val dados = runBlocking {
            val repo = HorologiumRepository(db)
            repo.baterPonto(TipoBatida.INICIO, ontem.atTime(22, 0))
            repo.dados.first()
        }
        val fim = Batida("f", ontem, TipoBatida.FIM, hoje.atTime(6, 0))
        val snack = SnackbarHostState()
        rule.setContent { HorologiumTheme { Column { SnackbarHost(snack); HomeScreen(dados, ontem, { _, aoBater -> aoBater(fim) }, {}, snack) {} } } }
        rule.onNodeWithText("Finalizar").performClick()
        espera(hasText("Batida registrada às 06:00. Jornada de ontem finalizada: 8h00"))
        rule.onNodeWithText("Desfazer").assertExists()
    }

    /** Toque duplo grava uma batida só, e o segundo toque não vira aviso de erro no lugar do "Desfazer". */
    @Test
    fun segundoToqueEnquantoGravaEIgnorado() {
        val vm = HorologiumViewModel(HorologiumRepository(db))
        rule.setContent { HorologiumApp(vm) }
        espera(hasText("Iniciar expediente"))
        val gravadas = mutableListOf<Batida>()
        rule.runOnUiThread { repeat(2) { vm.baterPonto(TipoBatida.INICIO) { gravadas += it } } }
        rule.waitUntil(5_000) { rule.waitForIdle(); gravadas.isNotEmpty() }
        assertTrue(vm.dados.value!!.batidas.isNotEmpty()) // só libera o próximo toque com a tela já atualizada
        rule.waitForIdle()
        rule.onNodeWithText("Essa batida não é a próxima do dia").assertDoesNotExist()
        passaUmSegundo()
        rule.onNodeWithText("Finalizar").performClick()
        espera(hasText("Jornada encerrada"))
        assertEquals(1, gravadas.size)
    }

    /** O "hoje" das telas sai da jornada em andamento; jornada comum não muda nada. */
    @Test
    fun appUsaAJornadaEmAndamentoComoHoje() {
        val dia = LocalDate.of(2026, 11, 23)
        val repo = HorologiumRepository(db)
        runBlocking { repo.baterPonto(TipoBatida.INICIO, dia.atTime(22, 0)) }
        val relogio = MutableStateFlow(dia.atTime(23, 59))
        val vm = HorologiumViewModel(repo)
        rule.setContent { HorologiumTheme { Telas(vm, relogio) } }
        espera(hasText("23:59"))
        rule.onNodeWithText("Finalizar").assertExists()
        rule.onNodeWithText("Iniciar novo dia").assertDoesNotExist()

        relogio.value = dia.plusDays(1).atTime(1, 0) // virou com o app aberto
        espera(hasText("Jornada iniciada ontem"))
        rule.onNodeWithText("3h00").assertExists()
        rule.onNodeWithText("24 de novembro de 2026").assertExists()
        rule.onNodeWithText("Finalizar").assertExists()
        rule.onNodeWithText("Iniciar novo dia").assertExists()

        relogio.value = dia.plusDays(1).atTime(14, 0) // 16 h: deixa de ser o "hoje"
        espera(hasText("Iniciar expediente"))
        rule.onNodeWithText("Jornada iniciada ontem").assertDoesNotExist()
    }

    @Test
    fun pilulasECardsAbremSheets() {
        val repo = HorologiumRepository(db)
        val hoje = LocalDate.now()
        // CUSTOM 21..20 termina depois de hoje: há pílulas FUTURO.
        val dados = runBlocking { repo.salvarConfig(ConfigApp(PeriodoModo.CUSTOM, 21, 20)); repo.dados.first() }
        val abertas = mutableListOf<Sheet>()
        val snack = SnackbarHostState()
        rule.setContent {
            HorologiumTheme {
                Column {
                    SnackbarHost(snack)
                    HomeScreen(dados, hoje, { _, _ -> }, {}, snack) { abertas += it }
                }
            }
        }

        rule.onNode(hasContentDescription("Dia ${hoje.dayOfMonth} de ${mes(hoje)}: hoje")).assertHasClickAction().performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf<Sheet>(Sheet.Dia(hoje)), abertas)

        rule.onAllNodes(hasContentDescription("ainda não aconteceu", substring = true)).onFirst().performScrollTo().performClick()
        espera(hasText("Esse dia ainda não aconteceu")) // D13
        assertEquals(1, abertas.size)

        rule.onNode(hasContentDescription("Avisos:", substring = true)).assertHasClickAction().performScrollTo().performClick()
        rule.onNode(hasContentDescription("Esta semana:", substring = true)).assertHasClickAction().performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf(Sheet.Dia(hoje), Sheet.Avisos, Sheet.Semana), abertas)
    }

    @Test
    fun formatoDeMinutosComoNoPrototipo() {
        assertEquals(listOf("8h00", "+1h45", "−3h50", "0h00"), listOf(fm(480), sg(105), sg(-230), sg(0)))
    }
}
