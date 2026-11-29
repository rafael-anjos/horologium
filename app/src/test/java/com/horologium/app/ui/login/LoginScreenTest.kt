package com.horologium.app.ui.login

import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.horologium.app.domain.Tema
import com.horologium.app.sync.FalhaRestauracao
import com.horologium.app.ui.theme.HorologiumTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LoginScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val redefinidos = mutableListOf<String>()

    private fun abrir(entrar: suspend (String, String) -> Unit = { _, _ -> }) = rule.setContent {
        HorologiumTheme(Tema.CLARO) { LoginScreen(entrar, { _, _ -> true }, { redefinidos += it }) {} }
    }

    private fun preencher() {
        rule.onNodeWithText("E-mail").performTextInput("a@b.com")
        rule.onNodeWithText("Senha").performTextInput("123456")
    }

    @Test fun gateFicaAbertoAteOFecharMesmoComSessaoNoMeioDoEntrar() {
        val email = MutableStateFlow<String?>(null)
        val liberar = CompletableDeferred<Unit>()
        rule.setContent {
            HorologiumTheme(Tema.CLARO) {
                GateLogin(email, { _, _ ->
                    email.value = "a@b.com" // signInWith autenticou
                    liberar.await() // restaurar ainda rodando
                }, { _, _ -> true }, {}) { Text("Telas do app") }
            }
        }
        rule.onNodeWithText("Continuar offline").assertDoesNotExist()
        preencher()
        rule.onNodeWithText("Entrar").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Entrar").assertExists().assertIsNotEnabled()
        rule.onNodeWithText("Telas do app").assertDoesNotExist()
        liberar.complete(Unit)
        rule.waitForIdle()
        rule.onNodeWithText("Entrar").assertDoesNotExist()
        rule.onNodeWithText("Telas do app").assertExists()
        email.value = null // sairELimpar
        rule.onNodeWithText("Entrar").assertExists()
        rule.onNodeWithText("Telas do app").assertDoesNotExist()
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
        rule.onNodeWithText("Esqueci a senha").assertIsNotEnabled()
        assertEquals(1, chamadas)
    }

    /** D14: Voltar não fecha o login; parado vai para o sistema (fecha o app), carregando é engolido. */
    @Test fun voltarNaoFechaOLogin() {
        var paraOSistema = 0
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.addCallback { paraOSistema++ } }
        val trava = CompletableDeferred<Unit>()
        abrir { _, _ -> trava.await(); error("401") }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(1, paraOSistema)
        rule.onNodeWithText("Entrar").assertExists()
        preencher()
        rule.onNodeWithText("Entrar").performClick()
        rule.onNodeWithText("Entrar").assertIsNotEnabled()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(1, paraOSistema)
        trava.complete(Unit)
        rule.onNodeWithText("Não foi possível entrar", substring = true).assertExists()
        rule.onNodeWithText("Entrar").assertExists()
    }

    @Test fun esqueciASenhaSemEmailMostraErroENaoChama() {
        abrir()
        rule.onNodeWithText("Esqueci a senha").performScrollTo().performClick()
        rule.onNodeWithText("Informe o e-mail para redefinir a senha.").assertExists()
        assertTrue(redefinidos.isEmpty())
    }

    @Test fun esqueciASenhaComEmailChamaEAvisa() {
        abrir()
        rule.onNodeWithText("E-mail").performTextInput("a@b.com") // senha não é exigida
        rule.onNodeWithText("Esqueci a senha").performScrollTo().performClick()
        rule.onNodeWithText("Enviamos um link para redefinir a senha.").assertExists()
        assertEquals(listOf("a@b.com"), redefinidos)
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
