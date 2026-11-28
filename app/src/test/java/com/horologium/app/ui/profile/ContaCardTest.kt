package com.horologium.app.ui.profile

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.horologium.app.domain.Tema
import com.horologium.app.ui.login.PortaLogin
import com.horologium.app.ui.theme.HorologiumTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ContaCardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var saidas = 0
    private var tentativas = 0

    @Before fun zera() { PortaLogin.pedido = false }

    private fun abrir(email: String?, pendentes: Int) = rule.setContent {
        HorologiumTheme(Tema.CLARO) { ContaConteudo(email, pendentes, { saidas++ }, { tentativas++ }) }
    }

    @Test fun deslogadoAbreOLogin() {
        abrir(null, 0)
        rule.onNodeWithText("Entrar para fazer backup").performClick()
        assertTrue(PortaLogin.pedido)
    }

    @Test fun comFilaPendenteSairAvisaENaoSai() {
        abrir("a@b.com", 2)
        rule.onNodeWithText("Sair").performClick()
        rule.onNodeWithText("Aguarde o envio das alterações antes de sair").assertExists()
        assertEquals(0, saidas)
        rule.onNodeWithText("Tentar de novo").performClick()
        assertEquals(1, tentativas)
    }

    @Test fun comFilaVaziaSairSai() {
        abrir("a@b.com", 0)
        rule.onNodeWithText("a@b.com").assertExists()
        rule.onNodeWithText("Sair").performClick()
        assertEquals(1, saidas)
        rule.onNodeWithText("Aguarde o envio das alterações antes de sair").assertDoesNotExist()
    }
}
