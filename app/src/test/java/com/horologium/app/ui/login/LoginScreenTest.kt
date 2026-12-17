package com.horologium.app.ui.login

import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.geometry.Offset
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

    private val cadastrados = mutableListOf<Pair<String, String>>()

    private fun abrir(entrar: suspend (String, String) -> Unit = { _, _ -> }) = rule.setContent {
        HorologiumTheme(Tema.CLARO) { LoginScreen(entrar, { e, s -> cadastrados += e to s; false }, { redefinidos += it }) {} }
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
        rule.onNodeWithText("Entrar").performScrollTo().performClick()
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
        rule.onNodeWithText("Entrar").performScrollTo().performClick()
        rule.onNodeWithText("Entrar").performScrollTo().performClick()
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
        rule.onNodeWithText("Entrar").performScrollTo().performClick()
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
        rule.onNodeWithText("Entrar").assertDoesNotExist()
        rule.onNodeWithText("Senha").assertDoesNotExist()
        rule.onNodeWithText("Enviar link").performScrollTo().performClick()
        rule.onNodeWithText("Informe um e-mail válido.").assertExists()
        assertTrue(redefinidos.isEmpty())
    }

    @Test fun esqueciASenhaLevaOEmailDoLoginEnviaEAvisa() {
        abrir()
        rule.onNodeWithText("E-mail").performTextInput("a@b.com")
        rule.onNodeWithText("Esqueci a senha").performScrollTo().performClick()
        rule.onNodeWithText("Enviar link").performScrollTo().performClick()
        rule.onNodeWithText("Verifique seu e-mail").assertExists()
        rule.onNodeWithText("Enviamos um link para redefinir a senha para a@b.com.").assertExists()
        assertEquals(listOf("a@b.com"), redefinidos)
    }

    @Test fun cadaCaractereDaSenhaContaParaOMinimo() {
        abrir()
        rule.onNodeWithText("Criar conta").performScrollTo().performClick()
        rule.onNodeWithText("Mínimo de 6 caracteres").assertExists()
        rule.onNodeWithText("Senha").performTextInput("1234")
        rule.onNodeWithText("Faltam 2 caracteres").assertExists()
        rule.onNodeWithText("Senha").performTextInput("56")
        rule.onNodeWithText("Senha no tamanho certo").assertExists()
    }

    @Test fun aLinhaLigaSoAsEstrelasAcesas() {
        val p = Forma.RELOGIO.p
        assertEquals(emptyList<Offset>(), trilha(p, 0f))
        assertEquals(listOf(Offset(50f, 14f), Offset(50f, 32f)), trilha(p, 1.5f))
        assertEquals(p, trilha(p, 6f))
        Forma.entries.forEach { assertEquals(ESTRELAS, it.p.size) }
    }

    @Test fun loginNaoTemConfirmarSenhaECadastroEhOutraTela() {
        abrir()
        rule.onNodeWithText("Confirmar senha").assertDoesNotExist()
        rule.onNodeWithText("Criar conta").performScrollTo().performClick()
        rule.onNodeWithText("Confirmar senha").assertExists()
        rule.onNodeWithText("Entrar").assertDoesNotExist()
        rule.onNodeWithText("Já tenho conta: entrar").performScrollTo().performClick()
        rule.onNodeWithText("Entrar").assertExists()
        rule.onNodeWithText("Confirmar senha").assertDoesNotExist()
    }

    @Test fun cadastroComSenhasDiferentesNaoChama() {
        abrir()
        rule.onNodeWithText("Criar conta").performScrollTo().performClick()
        rule.onNodeWithText("E-mail").performTextInput("a@b.com")
        rule.onNodeWithText("Senha").performTextInput("123456")
        rule.onNodeWithText("Confirmar senha").performTextInput("123457")
        rule.onNodeWithText("Cadastrar").performScrollTo().performClick()
        rule.onNodeWithText("As senhas não coincidem.").assertExists()
        assertTrue(cadastrados.isEmpty())
    }

    @Test fun cadastroAbreTelaDeLinkEnviadoEVoltaProLogin() {
        abrir()
        rule.onNodeWithText("Criar conta").performScrollTo().performClick()
        rule.onNodeWithText("E-mail").performTextInput("a@b.com")
        rule.onNodeWithText("Senha").performTextInput("123456")
        rule.onNodeWithText("Confirmar senha").performTextInput("123456")
        rule.onNodeWithText("Cadastrar").performScrollTo().performClick()
        assertEquals(listOf("a@b.com" to "123456"), cadastrados)
        rule.onNodeWithText("Verifique seu e-mail").assertExists()
        rule.onNodeWithText("Enviamos um link de confirmação para a@b.com", substring = true).assertExists()
        rule.onNodeWithText("Cadastrar").assertDoesNotExist()
        rule.onNodeWithText("Voltar para o login").performClick()
        rule.onNodeWithText("Entrar").assertExists()
    }

    @Test fun voltarDoSistemaNoCadastroVaiProLogin() {
        var paraOSistema = 0
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.addCallback { paraOSistema++ } }
        abrir()
        rule.onNodeWithText("Criar conta").performScrollTo().performClick()
        rule.waitForIdle() // BackHandler do cadastro registrado
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText("Entrar").assertExists()
        assertEquals(0, paraOSistema)
    }

    @Test fun falhaNaRestauracaoMostraErroETentarDeNovo() {
        var chamadas = 0
        abrir { _, _ -> chamadas++; throw FalhaRestauracao(RuntimeException("rede")) }
        preencher()
        rule.onNodeWithText("Entrar").performScrollTo().performClick()
        rule.onNodeWithText("Não foi possível baixar seus dados", substring = true).assertExists()
        rule.onNodeWithText("Tentar de novo").performScrollTo().performClick()
        assertEquals(2, chamadas)
    }

    @Test fun erroDeLoginApareceNaTela() {
        abrir { _, _ -> error("401") }
        preencher()
        rule.onNodeWithText("Entrar").performScrollTo().performClick()
        rule.onNodeWithText("Não foi possível entrar", substring = true).assertExists()
        rule.onNodeWithText("Tentar de novo").assertDoesNotExist()
    }

    private val comErro = SemanticsMatcher.keyIsDefined(SemanticsProperties.Error)

    /** Erro de validação marca o campo inválido e leva o foco ao primeiro deles. */
    @Test fun validacaoMarcaEFocaOCampoInvalido() {
        abrir()
        rule.onNodeWithText("Entrar").performScrollTo().performClick()
        rule.onNodeWithText("E-mail").assert(comErro).assertIsFocused()
        rule.onNodeWithText("Senha").assert(!comErro)

        rule.onNodeWithText("E-mail").performTextInput("a@b.com")
        rule.onNodeWithText("E-mail").assert(!comErro)
        rule.onNodeWithText("Criar conta").performScrollTo().performClick()
        rule.onNodeWithText("Senha").performTextInput("123456")
        rule.onNodeWithText("Confirmar senha").performTextInput("654321")
        rule.onNodeWithText("Cadastrar").performScrollTo().performClick()
        rule.onNodeWithText("Confirmar senha").assert(comErro).assertIsFocused()
        rule.onNodeWithText("Senha").assert(!comErro).assertIsNotFocused()
    }
}
