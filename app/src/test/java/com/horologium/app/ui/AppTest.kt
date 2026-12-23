package com.horologium.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.data.AppDatabase
import com.horologium.app.data.HorologiumRepository
import com.horologium.app.domain.Tema
import com.horologium.app.domain.TipoBatida
import com.horologium.app.ui.theme.HorologiumTheme
import com.horologium.app.ui.login.GateLogin
import com.horologium.app.ui.profile.ProfileScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class AppTest {
    @get:Rule val rule = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .addCallback(AppDatabase.seed).build()

    @After fun fecha() = db.close()

    // Início não tem título; prova-se a tela pelo botão de batida.
    private val telas = listOf("Início" to hasText("Iniciar expediente"), "Histórico" to (isHeading() and hasText("Histórico")),
        "Perfil" to (isHeading() and hasText("Perfil")))

    @Test
    fun trocaAsTresAbas() {
        rule.setContent { HorologiumApp(HorologiumViewModel(HorologiumRepository(db))) }
        for ((aba, tela) in telas.drop(1) + telas.first()) {
            rule.onNodeWithContentDescription(aba).performClick()
            // clearAndSetSemantics: a aba expõe só o rótulo, sem o Text filho (TalkBack não repete).
            rule.onNodeWithContentDescription(aba).assertIsSelected().assert(!hasText(aba))
            telas.map { it.first }.filter { it != aba }.forEach { rule.onNodeWithContentDescription(it).assertIsNotSelected() }
            rule.waitUntil(5_000) { rule.onAllNodes(tela).fetchSemanticsNodes().isNotEmpty() }
            rule.onNode(tela).assertIsDisplayed()
        }
    }

    /** Com o Perfil aberto na virada do dia, a data padrão acompanha; a que a pessoa escolheu fica. */
    @Test
    fun dataPadraoDoFeriadoAcompanhaAViradaDoDia() {
        var hoje by mutableStateOf(LocalDate.of(2026, 11, 23))
        val dados = runBlocking { HorologiumRepository(db).dados.first() }
        rule.setContent { HorologiumTheme { ProfileScreen(dados, hoje, {}, {}, {}, {}, {}, {}) } }
        rule.onNodeWithText("23/11/2026").assertExists()
        hoje = LocalDate.of(2026, 11, 24)
        rule.onNodeWithText("24/11/2026").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithText("OK").performSemanticsAction(SemanticsActions.OnClick)
        hoje = LocalDate.of(2026, 11, 25)
        rule.onNodeWithText("24/11/2026").assertExists()
    }

    private fun abrirComGate(email: Flow<String?>) {
        val vm = HorologiumViewModel(HorologiumRepository(db))
        rule.setContent { HorologiumTheme(Tema.CLARO) { GateLogin(email, { _, _ -> }, { _, _ -> true }, {}) { Telas(vm) } } }
        rule.waitForIdle()
    }

    private fun semInicio() {
        rule.onAllNodes(hasContentDescription("Início") or hasText("Início")).assertCountEquals(0)
        rule.onAllNodes(hasText("Iniciar expediente")).assertCountEquals(0)
    }

    /** D14: sem sessão, mesmo com batidas locais, só o login é composto; a aba Início nem entra na árvore. */
    @Test
    fun semSessaoComBatidasSoOLogin() {
        runBlocking { HorologiumRepository(db).baterPonto(TipoBatida.INICIO) }
        abrirComGate(MutableStateFlow(null))
        rule.onNodeWithText("Entrar").assertExists()
        rule.onNodeWithText("Continuar offline").assertDoesNotExist()
        semInicio()
    }

    @Test
    fun sessaoCarregandoNaoMostraNemHomeNemLogin() {
        abrirComGate(MutableSharedFlow()) // nunca emite = sessão salva ainda carregando
        semInicio()
        rule.onNodeWithText("Entrar").assertDoesNotExist()
    }

    @Test
    fun comSessaoMostraAsTelasESairVoltaAoLogin() {
        val email = MutableStateFlow<String?>("a@b.com")
        abrirComGate(email)
        rule.onNodeWithContentDescription("Início").assertIsSelected()
        email.value = null
        rule.onNodeWithText("Entrar").assertExists()
        semInicio()
    }
}
