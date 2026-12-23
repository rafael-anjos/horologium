package com.horologium.app.ui.profile

import android.Manifest
import android.app.NotificationManager
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.domain.PrefsLembretes
import com.horologium.app.domain.Tema
import com.horologium.app.lembretes.AppDeTeste
import com.horologium.app.ui.theme.HorologiumTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(application = AppDeTeste::class, qualifiers = "w320dp-h640dp")
class LembretesCardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<AppDeTeste>()
    private val notificacoes = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val sdk = Build.VERSION.SDK_INT
    private val pedidas = mutableListOf<String>()
    private var responde = true
    private val inicio = "Lembrete: Início do expediente"
    private val volta = "Lembrete: Volta do intervalo"
    private val fim = "Lembrete: Horas do dia completas"

    @After fun fecha() { ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk); app.encerrar() }

    private fun prefs() = app.lembretes.prefs.value

    /** No aparelho a permissão do Android 13 e as notificações do app são a mesma coisa. */
    private fun permissao(dada: Boolean) {
        shadowOf(app).run { if (dada) grantPermissions(Manifest.permission.POST_NOTIFICATIONS) else denyPermissions(Manifest.permission.POST_NOTIFICATIONS) }
        notificacoes.setNotificationsEnabled(dada)
    }

    private fun abrir() {
        val registro = object : ActivityResultRegistry(), ActivityResultRegistryOwner {
            override val activityResultRegistry get() = this
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                pedidas += input as String
                permissao(responde)
                dispatchResult(requestCode, responde)
            }
        }
        rule.setContent {
            HorologiumTheme(Tema.CLARO) {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides registro) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 13.dp)) { LembretesCard() }
                }
            }
        }
    }
    private fun chave(nome: String) = rule.onNodeWithContentDescription(nome).performScrollTo()
    private fun bloqueio() = rule.onNodeWithText("As notificações do Horologium estão bloqueadas", substring = true)
    private fun voltarAoApp() = rule.activityRule.scenario.run { moveToState(Lifecycle.State.STARTED); moveToState(Lifecycle.State.RESUMED) }

    @Test fun abrirNaoPedePermissao_ligarPedeUmaVezELiga() {
        permissao(false)
        abrir()
        listOf(inicio, volta, fim).forEach { chave(it).assertIsOff() }
        bloqueio().assertDoesNotExist()
        assertEquals(emptyList<String>(), pedidas)
        chave(volta).performClick()
        chave(volta).assertIsOn()
        chave(fim).performClick()
        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), pedidas) // a segunda chave não pede de novo
        assertEquals(PrefsLembretes(retorno = true, fim = true), prefs())
        chave(volta).performClick()
        chave(volta).assertIsOff()
        assertEquals(PrefsLembretes(fim = true), prefs())
    }

    @Test fun negada_aChaveFicaDesligadaExplicaEAbreAsConfiguracoes() {
        permissao(false)
        responde = false
        abrir()
        chave(inicio).performClick()
        chave(inicio).assertIsOff()
        assertEquals(PrefsLembretes(), prefs())
        bloqueio().performScrollTo().assertExists()
        rule.onNodeWithText("Abrir configurações").performScrollTo().performClick()
        val i = shadowOf(rule.activity).nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, i.action)
        assertEquals(app.packageName, i.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        // permitiu nas configurações e voltou
        permissao(true)
        voltarAoApp()
        bloqueio().assertDoesNotExist()
        chave(inicio).performClick()
        chave(inicio).assertIsOn()
    }

    @Test fun bloqueadaDepoisNasConfiguracoes_aTelaPercebeAoVoltar() {
        permissao(true)
        app.lembretes.salvar(PrefsLembretes(fim = true))
        abrir()
        bloqueio().assertDoesNotExist()
        notificacoes.setNotificationsEnabled(false)
        voltarAoApp()
        bloqueio().performScrollTo().assertExists()
        chave(fim).assertIsOn() // a escolha fica: ao liberar, volta a lembrar
        notificacoes.setNotificationsEnabled(true)
        voltarAoApp()
        bloqueio().assertDoesNotExist()
    }

    /** Abaixo do 13 não existe a permissão: nada a pedir, e o bloqueio do app explica do mesmo jeito. */
    @Test fun abaixoDoAndroid13_naoPedeEExplicaSeBloqueada() {
        permissao(false)
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 32)
        abrir()
        chave(inicio).performClick()
        chave(inicio).assertIsOff()
        bloqueio().performScrollTo().assertExists()
        notificacoes.setNotificationsEnabled(true)
        voltarAoApp()
        chave(inicio).performClick()
        chave(inicio).assertIsOn()
        assertEquals(emptyList<String>(), pedidas)
    }

    @Test fun horarioEDuracao() {
        permissao(true)
        abrir()
        rule.onNodeWithText("Costuma chegar em até 10 minutos. Com o aparelho em repouso ou economia de bateria, pode demorar mais.").assertExists()
        rule.onNodeWithText("08:00").assertDoesNotExist()
        chave(inicio).performClick()
        rule.onNodeWithContentDescription("Horário do lembrete de início: 08:00").performScrollTo().performClick()
        rule.onNodeWithContentDescription("10 hours", substring = true).performClick()
        rule.onNodeWithText("Salvar").performClick()
        assertEquals(LocalTime.of(10, 0), prefs().horaInicio)

        chave(volta).performClick()
        rule.onNodeWithContentDescription("Aumentar duração do intervalo").performScrollTo().performClick()
        assertEquals(75, prefs().intervaloMin)
        rule.onNodeWithText("1h15").assertExists()
        app.lembretes.salvar(prefs().copy(intervaloMin = 180))
        rule.onNodeWithContentDescription("Aumentar duração do intervalo").performClick()
        assertEquals(180, prefs().intervaloMin)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE) // medida real do texto
    @Test fun cabeEm320dpComAlvosDe48() {
        permissao(true)
        app.lembretes.salvar(PrefsLembretes(inicio = true, retorno = true, fim = true, intervaloMin = 180))
        abrir()
        val limite = rule.onRoot().getBoundsInRoot().right - 13.dp - 16.dp
        listOf(inicio, volta, fim, "Horário do lembrete de início: 08:00", "Diminuir duração do intervalo", "Aumentar duração do intervalo").forEach {
            val n = chave(it)
            // A chave desenha 32 dp e alarga o toque para 48.
            if (it.startsWith("Lembrete:")) n.assertTouchHeightIsEqualTo(48.dp) else n.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            assertTrue(it, n.getBoundsInRoot().right <= limite + 0.5.dp)
        }
    }
}
