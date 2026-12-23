package com.horologium.app.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.data.AppDatabase
import com.horologium.app.data.HorologiumRepository
import com.horologium.app.domain.Dados
import com.horologium.app.domain.Feriado
import com.horologium.app.domain.Paleta
import com.horologium.app.domain.Tema
import com.horologium.app.domain.nacionaisQueFaltam
import androidx.core.view.WindowCompat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class ProfileScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .addCallback(AppDatabase.seed).build()
    private val repo = HorologiumRepository(db)

    @After fun fecha() = db.close()

    private fun dados(): Dados = runBlocking { repo.dados.first() }
    private fun segunda() = dados().escala.first { it.diaSemana == DayOfWeek.MONDAY }
    private fun ate(cond: () -> Boolean) = rule.waitUntil(5_000) { cond() }

    /** Enquanto está na tela, o aviso cobre os botões de baixo: espera aparecer e sumir. */
    private fun esperaAviso(texto: String) {
        ate { rule.onAllNodesWithText(texto).fetchSemanticsNodes().isNotEmpty() }
        ate { rule.onAllNodesWithText(texto).fetchSemanticsNodes().isEmpty() }
    }

    @Before fun abrePerfil() {
        val vm = HorologiumViewModel(repo)
        // Igual à MainActivity: o tema vem da config gravada.
        rule.setContent {
            val d by vm.dados.collectAsState()
            HorologiumApp(vm, d?.config?.tema ?: Tema.SISTEMA, d?.config?.paleta ?: Paleta.LIMA)
        }
        rule.onNodeWithContentDescription("Perfil").performClick()
        ate { rule.onAllNodesWithContentDescription("Aumentar", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun maisNaSegundaPersiste510() {
        rule.onNodeWithContentDescription("Aumentar Segunda").performClick()
        ate { segunda().minutosMin == 510 }
    }

    @Test
    fun folgaPreservaMinutos() {
        rule.onNodeWithContentDescription("Folga na Segunda").performClick()
        ate { segunda().folga }
        assertEquals(480, segunda().minutosMin)
    }

    @Test
    fun escuroPersisteETrocaOTema() {
        // HorologiumTheme acerta os ícones das barras pelo tema aplicado: claro = ícones escuros.
        fun barrasClaras() = rule.activity.window.let { WindowCompat.getInsetsController(it, it.decorView).isAppearanceLightStatusBars }
        rule.onNodeWithText("Claro").performScrollTo().performClick()
        ate { dados().config.tema == Tema.CLARO }
        ate { barrasClaras() }

        rule.onNodeWithText("Escuro").performScrollTo().performClick()
        ate { dados().config.tema == Tema.ESCURO }
        ate { !barrasClaras() } // o tema aplicado segue a config gravada
    }

    @Test
    fun toleranciaSobeDe5Em5EPersiste() {
        rule.onNodeWithText("Sem tolerância: todo minuto conta.").performScrollTo().assertExists()
        rule.onNodeWithContentDescription("Aumentar tolerância").performScrollTo().performClick()
        ate { dados().config.toleranciaMin == 5 }
        rule.onNodeWithText("Passou de 5 min, a diferença conta inteira. Dias já realizados não mudam.").assertExists()
    }

    @Test
    fun paletaPersisteEFicaSelecionada() {
        rule.onNodeWithText("Lima").performScrollTo().assertIsSelected()
        rule.onNodeWithText("Marinho").performScrollTo().performClick()
        ate { dados().config.paleta == Paleta.MARINHO }
        rule.onNodeWithText("Marinho").assertIsSelected()
        rule.onNodeWithText("Lima").assertIsNotSelected()
    }

    @Test
    fun feriados_adicionaRemoveEMostraCincoAteVerTodos() {
        val hoje = LocalDate.now()
        val passado = Feriado(hoje.minusDays(3), "Passado")
        runBlocking { repo.salvarFeriado(passado) }
        rule.onNodeWithText("Nenhum feriado de hoje em diante.").performScrollTo().assertExists()

        rule.onNodeWithText("Adicionar feriado").performScrollTo().assertIsNotEnabled()
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("  Aniversário da cidade ")
        rule.onNodeWithText("Adicionar feriado").performScrollTo().performClick()
        ate { Feriado(hoje, "Aniversário da cidade") in dados().feriados }
        esperaAviso("Feriado de ${"%02d/%02d".format(hoje.dayOfMonth, hoje.monthValue)} salvo")

        val faltam = nacionaisQueFaltam(hoje, dados()).size
        rule.onNodeWithText("Adicionar nacionais").performScrollTo().performClick()
        ate { nacionaisQueFaltam(hoje, dados()).isEmpty() }
        esperaAviso("$faltam feriados adicionados")
        ate { rule.onAllNodesWithContentDescription("Remover ", substring = true).fetchSemanticsNodes().size == 5 }
        rule.onNodeWithText("Adicionar nacionais").assertIsNotEnabled()
        rule.onNodeWithText("Passado").assertDoesNotExist()

        rule.onNodeWithText("Ver todos (${dados().feriados.size})").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Remover Passado", substring = true).performScrollTo().performClick()
        ate { passado !in dados().feriados }
        ate { rule.onAllNodesWithContentDescription("Remover ", substring = true).fetchSemanticsNodes().size == dados().feriados.size }
    }

    /** Os +/− dizem o que mudam ("Aumentar Segunda"), um nome por botão. */
    @Test
    fun maisEMenosTemDescricaoUnica() {
        listOf("Segunda", "Sábado", "Almoço acima de", "Extra por jornada acima de").forEach {
            rule.onNodeWithContentDescription("Aumentar $it").assertExists()
            rule.onNodeWithContentDescription("Diminuir $it").assertExists()
        }
    }

    /** Em 320dp as 7 linhas da escala cabem no card, com as colunas alinhadas e o nome sem corte. */
    @Config(qualifiers = "w320dp-h800dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // medida real do texto; no modo legado cada letra vale 1px
    @Test
    fun escalaCabeEm320dpComColunasAlinhadas() {
        val dias = listOf("Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado", "Domingo")
        val limite = rule.onRoot().getBoundsInRoot().right - 13.dp - 16.dp // padding da tela + do card
        val switches = dias.map { rule.onNodeWithContentDescription("Folga na $it").performScrollTo().getBoundsInRoot() }
        switches.forEach { assertTrue("switch passa da borda: ${it.right} > $limite", it.right <= limite + 0.5.dp) }
        assertEquals(1, switches.map { it.left }.toSet().size)
        assertEquals(1, dias.dropLast(1).map { rule.onNodeWithContentDescription("Diminuir $it").getBoundsInRoot().left }.toSet().size) // domingo é folga
        dias.forEach { d ->
            val layout = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(d).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
            assertEquals(d, false, layout.single().hasVisualOverflow)
        }
    }
}
