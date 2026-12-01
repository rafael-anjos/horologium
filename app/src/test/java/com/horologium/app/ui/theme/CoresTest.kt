package com.horologium.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.horologium.app.domain.Paleta
import org.junit.Assert.assertEquals
import org.junit.Test

class CoresTest {
    @Test fun pilulaDoMarinhoEscuroEhCremeEAsOutrasSeguemPri() {
        // Coral (#FF6F59) era quase igual ao bad (#FF7A7A): trabalhado e falta se confundiam.
        assertEquals(Color(0xFFFAF3E3), horologiumColors(Paleta.MARINHO, true).pill)
        for (p in Paleta.entries) for (escuro in listOf(false, true)) {
            if (p == Paleta.MARINHO && escuro) continue
            val c = horologiumColors(p, escuro)
            assertEquals("$p escuro=$escuro", c.pri, c.pill)
        }
    }
}
