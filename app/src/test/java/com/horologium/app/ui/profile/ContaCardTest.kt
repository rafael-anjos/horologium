package com.horologium.app.ui.profile

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.horologium.app.domain.Tema
import com.horologium.app.ui.theme.HorologiumTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ContaCardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var saidas = 0
    private var tentativas = 0
    private var exclusoes = 0
    private var falharExclusao = false
    private var falharSaida = false

    private fun abrir(email: String, pendentes: Int?) = rule.setContent {
        HorologiumTheme(Tema.CLARO) {
            ContaConteudo(email, pendentes, { saidas++; if (falharSaida) error("fila não vazia") }, { tentativas++ }) { exclusoes++; if (falharExclusao) error("rede") }
        }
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
        rule.waitForIdle()
        assertEquals(1, saidas)
        rule.onNodeWithText("Aguarde o envio das alterações antes de sair").assertDoesNotExist()
    }

    @Test fun cancelarExclusaoNaoChamaNada() {
        abrir("a@b.com", 0)
        rule.onNodeWithText("Excluir conta").performClick()
        rule.onNodeWithText("Isso apaga sua conta, o backup na nuvem e os registros deste aparelho. Não dá para desfazer.").assertExists()
        rule.onNodeWithText("Cancelar").performClick()
        rule.onNodeWithText("Não dá para desfazer", substring = true).assertDoesNotExist()
        assertEquals(0, exclusoes)
        assertEquals(0, saidas)
    }

    @Test fun confirmarExclusaoChamaExcluir() {
        abrir("a@b.com", 0)
        rule.onNodeWithText("Excluir conta").performClick()
        rule.onNodeWithText("Excluir").performClick()
        rule.waitForIdle()
        assertEquals(1, exclusoes)
    }

    @Test fun falhaNaExclusaoMostraErroNoCard() {
        falharExclusao = true
        abrir("a@b.com", 0)
        rule.onNodeWithText("Excluir conta").performClick()
        rule.onNodeWithText("Excluir").performClick()
        rule.onNodeWithText("Não foi possível excluir a conta", substring = true).assertExists()
    }

    @Test fun excluindoDesabilitaOsBotoes() {
        rule.setContent { HorologiumTheme(Tema.CLARO) { ContaConteudo("a@b.com", 0, {}, {}) { kotlinx.coroutines.awaitCancellation() } } }
        rule.onNodeWithText("Excluir conta").performClick()
        rule.onNodeWithText("Excluir").performClick()
        rule.onNodeWithText("Excluindo conta…").assertIsNotEnabled()
        rule.onNodeWithText("Sair").assertIsNotEnabled()
    }

    @Test fun filaAindaCarregandoSairAvisaENaoSai() {
        abrir("a@b.com", null)
        rule.onNodeWithText("Sair").performClick()
        rule.onNodeWithText("Aguarde o envio das alterações antes de sair").assertExists()
        assertEquals(0, saidas)
    }

    @Test fun sairRecusadoPelaNuvemMostraAguardeSemCrash() {
        falharSaida = true
        abrir("a@b.com", 0)
        rule.onNodeWithText("Sair").performClick()
        rule.onNodeWithText("Aguarde o envio das alterações antes de sair").assertExists()
        assertEquals(1, saidas)
    }
}
