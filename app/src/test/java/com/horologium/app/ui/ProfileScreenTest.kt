package com.horologium.app.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.data.AppDatabase
import com.horologium.app.data.HorologiumRepository
import com.horologium.app.domain.Dados
import com.horologium.app.domain.Tema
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
import java.time.DayOfWeek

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

    @Before fun abrePerfil() {
        val vm = HorologiumViewModel(repo)
        // Igual à MainActivity: o tema vem da config gravada.
        rule.setContent {
            val d by vm.dados.collectAsState()
            HorologiumApp(vm, d?.config?.tema ?: Tema.SISTEMA)
        }
        rule.onNodeWithContentDescription("Perfil").performClick()
        ate { rule.onAllNodesWithContentDescription("Aumentar").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun maisNaSegundaPersiste510() {
        rule.onAllNodesWithContentDescription("Aumentar")[0].performClick() // primeira linha da escala = segunda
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
}
