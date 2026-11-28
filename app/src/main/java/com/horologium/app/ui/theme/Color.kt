package com.horologium.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Tokens do `:root` de docs/prototype.html, 1:1. */
@Immutable
data class HorologiumColors(
    val bg: Color, val surface: Color, val soft: Color, val ink: Color, val muted: Color,
    val line: Color, val div: Color, val pri: Color, val onpri: Color,
    val ok: Color, val bad: Color, val info: Color, val warn: Color,
    val okT: Color, val badT: Color, val warnT: Color,
    val scrim: Color, val bar: Color, val barnow: Color, val pill: Color,
    val sombra: Dp, // --sh: sombra suave só no claro
)

val ClaroColors = HorologiumColors(
    bg = Color(0xFFF2F2F0), surface = Color(0xFFFFFFFF), soft = Color(0xFFF0F0F0), ink = Color(0xFF161917),
    muted = Color(0xFF666A67), line = Color(0xFF8E928F), div = Color(0xFFE4E5E2), pri = Color(0xFF161917),
    onpri = Color(0xFFFFFFFF), ok = Color(0xFF059669), bad = Color(0xFFDC2626), info = Color(0xFF2563EB),
    warn = Color(0xFFD97706), okT = Color(0xFF047857), badT = Color(0xFFB91C1C), warnT = Color(0xFF92400E),
    scrim = Color(0xB3F0F0F0), bar = Color(0xFFC6C8C5), barnow = Color(0xFF161917), pill = Color(0xFF161917),
    sombra = 6.dp,
)

val EscuroColors = HorologiumColors(
    bg = Color(0xFF0C0D0C), surface = Color(0xFF1A1C1B), soft = Color(0xFF272A28), ink = Color(0xFFF3F4F1),
    muted = Color(0xFFA3A8A4), line = Color(0xFF5A5E5B), div = Color(0xFF2F3230), pri = Color(0xFFE4FF4A),
    onpri = Color(0xFF10130A), ok = Color(0xFF3DDBA8), bad = Color(0xFFFF7A7A), info = Color(0xFF6BA3FF),
    warn = Color(0xFFFBBF24), okT = Color(0xFF3DDBA8), badT = Color(0xFFFF7A7A), warnT = Color(0xFFFBBF24),
    scrim = Color(0x9E0C0D0C), bar = Color(0xFF9AA09B), barnow = Color(0xFFE4FF4A), pill = Color(0xFFE4FF4A),
    sombra = 0.dp,
)

val LocalHorologiumColors = staticCompositionLocalOf { ClaroColors }
