package com.horologium.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.horologium.app.domain.Paleta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoresTest {
    private fun contraste(a: Color, b: Color) =
        (maxOf(a.luminance(), b.luminance()) + .05f) / (minOf(a.luminance(), b.luminance()) + .05f)

    @Test fun pilulaSegueAOpcaoSelecionadaMenosOndeSeConfundeComFalta() {
        // Coral e rosa são quase iguais ao bad do escuro (#FF7A7A): trabalhado e falta se confundiam.
        assertEquals(Color(0xFFFAF3E3), horologiumColors(Paleta.MARINHO, true).pill)
        assertEquals(Color(0xFFDDE2FF), horologiumColors(Paleta.COBALTO, true).pill)
        for (p in Paleta.entries) for (escuro in listOf(false, true)) {
            if (escuro && (p == Paleta.MARINHO || p == Paleta.COBALTO)) continue
            val c = horologiumColors(p, escuro)
            assertEquals("$p escuro=$escuro", c.pri, c.pill)
        }
    }

    @Test fun textoLegivelEmTodasAsPaletas() {
        for (p in Paleta.entries) for (escuro in listOf(false, true)) {
            val c = horologiumColors(p, escuro)
            val h = c.noHero()
            listOf(
                "ink/bg" to (c.ink to c.bg), "muted/bg" to (c.muted to c.bg), "muted/surface" to (c.muted to c.surface), "muted/soft" to (c.muted to c.soft),
                "onacc/acc" to (c.onacc to c.acc), "ink/tint" to (c.ink to c.tint), "accT/tint" to (c.accT to c.tint), "accT/surface" to (c.accT to c.surface),
                "onpri/pri" to (c.onpri to c.pri), "hero ink" to (h.ink to h.surface), "hero muted" to (h.muted to h.surface),
                "hero soft" to (h.ink to h.soft), "hero onacc" to (h.onacc to h.acc),
                "okT/chip" to (c.okT to c.okT.copy(alpha = .1f).compositeOver(c.surface)), "badT/chip" to (c.badT to c.badT.copy(alpha = .1f).compositeOver(c.surface)),
                "warnT/chip" to (c.warnT to c.warnT.copy(alpha = .1f).compositeOver(c.surface)),
            ).forEach { (nome, par) -> contraste(par.first, par.second).let { assertTrue("$p escuro=$escuro $nome: $it", it >= 4.4f) } }
        }
    }
}
