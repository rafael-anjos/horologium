package com.horologium.app.ui.login

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.horologium.app.domain.Batida
import com.horologium.app.domain.ConfigApp
import com.horologium.app.domain.Dados
import com.horologium.app.domain.Tema
import com.horologium.app.domain.TipoBatida
import com.horologium.app.sync.FalhaRestauracao
import com.horologium.app.ui.theme.HorologiumTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LoginScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun abrir(entrar: suspend (String, String) -> Unit = { _, _ -> }) = rule.setContent {
        var aberto by remember { mutableStateOf(true) }
        HorologiumTheme(Tema.CLARO) { if (aberto) LoginScreen(entrar, { _, _ -> true }) { aberto = false } }
    }

    private fun preencher() {
        rule.onNodeWithText("E-mail").performTextInput("a@b.com")
        rule.onNodeWithText("Senha").performTextInput("123456")
    }

    @Before fun zeraPorta() { PortaLogin.dispensado = false; PortaLogin.pedido = false }

    @Test fun gateFicaAbertoAteOFecharMesmoComSessaoEBatidaNoMeioDoEntrar() {
        val email = MutableStateFlow<String?>(null)
        var dados by mutableStateOf<Dados?>(Dados(emptyList(), emptyList(), emptyList(), emptyList(), emptySet(), ConfigApp()))
        val liberar = CompletableDeferred<Unit>()
        var concluiu = false
        rule.setContent {
            HorologiumTheme(Tema.CLARO) {
                GateLogin(email, dados, { _, _ ->
                    email.value = "a@b.com" // signInWith autenticou
                    dados = dados!!.copy(batidas = listOf(Batida("b1", LocalDate.of(2026, 11, 23), TipoBatida.INICIO, LocalDateTime.of(2026, 11, 23, 8, 0))))
                    liberar.await() // restaurar ainda rodando
                    concluiu = true
                }, { _, _ -> true })
            }
        }
        preencher()
        rule.onNodeWithText("Entrar").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Entrar").assertExists().assertIsNotEnabled()
        liberar.complete(Unit)
        rule.waitForIdle()
        assertTrue(concluiu)
        rule.onNodeWithText("Entrar").assertDoesNotExist()
        assertFalse(PortaLogin.pedido)
    }

    @Test fun continuarOfflineEscondeOLogin() {
        abrir()
        rule.onNodeWithText("Continuar offline").performScrollTo().performClick()
        rule.onNodeWithText("Entrar").assertDoesNotExist()
    }

    @Test fun carregandoNaoDeixaClicarDuasVezes() {
        var chamadas = 0
        val trava = CompletableDeferred<Unit>()
        abrir { _, _ -> chamadas++; trava.await() }
        preencher()
        rule.onNodeWithText("Entrar").performClick()
        rule.onNodeWithText("Entrar").performClick()
        rule.onNodeWithText("Entrar").assertIsNotEnabled()
        rule.onNodeWithText("Criar conta").assertIsNotEnabled()
        assertEquals(1, chamadas)
    }

    @Test fun voltarNaoFechaEnquantoCarregaEFechaParado() {
        val trava = CompletableDeferred<Unit>()
        abrir { _, _ -> trava.await(); error("401") }
        preencher()
        rule.onNodeWithText("Entrar").performClick()
        rule.onNodeWithText("Entrar").assertIsNotEnabled()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText("Entrar").assertExists()
        trava.complete(Unit)
        rule.onNodeWithText("Não foi possível entrar", substring = true).assertExists()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText("Entrar").assertDoesNotExist()
    }

    @Test fun falhaNaRestauracaoMostraErroETentarDeNovo() {
        var chamadas = 0
        abrir { _, _ -> chamadas++; throw FalhaRestauracao(RuntimeException("rede")) }
        preencher()
        rule.onNodeWithText("Entrar").performClick()
        rule.onNodeWithText("Não foi possível baixar seus dados", substring = true).assertExists()
        rule.onNodeWithText("Tentar de novo").performClick()
        assertEquals(2, chamadas)
    }

    @Test fun erroDeLoginApareceNaTela() {
        abrir { _, _ -> error("401") }
        preencher()
        rule.onNodeWithText("Entrar").performClick()
        rule.onNodeWithText("Não foi possível entrar", substring = true).assertExists()
        rule.onNodeWithText("Tentar de novo").assertDoesNotExist()
    }
}
