package com.horologium.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.horologium.app.domain.Paleta
import com.horologium.app.domain.Tema

// .pill/.field 14px, .card/.btn 25px
private val HorologiumShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(25.dp),
    extraLarge = RoundedCornerShape(25.dp),
)

/** [ceu]: o topo da tela é o céu escuro do acesso (D32), então os ícones da barra de status ficam claros. */
@Composable
fun HorologiumTheme(tema: Tema = Tema.SISTEMA, paleta: Paleta = Paleta.LIMA, ceu: Boolean = false, content: @Composable () -> Unit) {
    val escuro = when (tema) {
        Tema.SISTEMA -> isSystemInDarkTheme()
        Tema.CLARO -> false
        Tema.ESCURO -> true
    }
    val c = horologiumColors(paleta, escuro)
    val base = if (escuro) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = c.pri, onPrimary = c.onpri,
        secondary = c.ink, onSecondary = c.surface,
        // Seletor de horário e chips: sem isto o Material usa o lilás padrão.
        primaryContainer = c.tint, onPrimaryContainer = c.ink, secondaryContainer = c.tint, onSecondaryContainer = c.ink,
        tertiary = c.info, onTertiary = c.onpri,
        background = c.bg, onBackground = c.ink,
        surface = c.surface, onSurface = c.ink,
        surfaceVariant = c.soft, onSurfaceVariant = c.muted,
        surfaceContainerLowest = c.surface, surfaceContainerLow = c.surface, surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface, surfaceContainerHighest = c.soft,
        outline = c.line, outlineVariant = c.div,
        error = c.bad, onError = c.onpri, scrim = c.scrim,
    )

    // enableEdgeToEdge escolhe ícones das barras pelo sistema; CLARO/ESCURO forçado precisa sobrescrever.
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !escuro && !ceu
            isAppearanceLightNavigationBars = !escuro
        }
    }

    CompositionLocalProvider(LocalHorologiumColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = HorologiumTypography, shapes = HorologiumShapes, content = content)
    }
}

/** Atalho: `Horologium.colors.okT` etc. */
object Horologium {
    val colors: HorologiumColors
        @Composable get() = LocalHorologiumColors.current
}
