package com.horologium.app.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** D30: com a escala de animação do sistema em 0, as animações infinitas (tracejado, ponteiro) não rodam. */
@RunWith(RobolectricTestRunner::class)
class MovimentoTest {
    @get:Rule val rule = createComposeRule()

    @Test fun escalaZeroDesligaEFaseFicaParada() {
        Settings.Global.putFloat(ApplicationProvider.getApplicationContext<Context>().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        var ligado: Boolean? = null
        var fase = -1f
        rule.setContent { ligado = movimentoLigado(); fase = faseInfinita(1_000).value }
        rule.mainClock.advanceTimeBy(600)
        assertEquals(false, ligado)
        assertEquals(0f, fase)
    }
}
