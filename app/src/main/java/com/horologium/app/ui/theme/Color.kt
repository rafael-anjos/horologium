package com.horologium.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.horologium.app.domain.Paleta

/** Tokens de docs/visual.md (D27), 1:1. */
@Immutable
data class HorologiumColors(
    val bg: Color, val surface: Color, val soft: Color, val ink: Color, val muted: Color,
    val line: Color, val div: Color, val pri: Color, val onpri: Color,
    val acc: Color, // destaque como preenchimento
    val accT: Color, // destaque para ícone/texto sobre surface e bg (contraste ≥ 3:1)
    val ok: Color, val bad: Color, val info: Color, val warn: Color,
    val okT: Color, val badT: Color, val warnT: Color,
    val scrim: Color, val bar: Color, val barnow: Color, val pill: Color,
    val sombra: Dp, // --sh: sombra suave só no claro
)

// Colunas da tabela do D27; ok/bad/info/warn não mudam com a paleta.
private fun cores(
    escuro: Boolean, bg: Long, surface: Long, soft: Long, ink: Long, muted: Long, line: Long, div: Long,
    pri: Long, onpri: Long, acc: Long, accT: Long, bar: Long = if (escuro) muted else line, pill: Long = pri,
) = HorologiumColors(
    bg = Color(bg), surface = Color(surface), soft = Color(soft), ink = Color(ink), muted = Color(muted),
    line = Color(line), div = Color(div), pri = Color(pri), onpri = Color(onpri), acc = Color(acc), accT = Color(accT),
    ok = Color(if (escuro) 0xFF3DDBA8 else 0xFF059669), bad = Color(if (escuro) 0xFFFF7A7A else 0xFFDC2626),
    info = Color(if (escuro) 0xFF6BA3FF else 0xFF2563EB), warn = Color(if (escuro) 0xFFFBBF24 else 0xFFD97706),
    okT = Color(if (escuro) 0xFF3DDBA8 else 0xFF047857), badT = Color(if (escuro) 0xFFFF7A7A else 0xFFB91C1C),
    warnT = Color(if (escuro) 0xFFFBBF24 else 0xFF92400E),
    scrim = Color(bg).copy(alpha = (if (escuro) 0x9E else 0xB3) / 255f), bar = Color(bar),
    barnow = Color(if (escuro) acc else pri), pill = Color(pill), sombra = if (escuro) 0.dp else 6.dp,
)

private val LimaClaro = cores(false, 0xFFF2F2F0, 0xFFFFFFFF, 0xFFF0F0F0, 0xFF161917, 0xFF666A67, 0xFF8E928F, 0xFFE4E5E2,
    0xFF161917, 0xFFFFFFFF, 0xFFE4FF4A, 0xFF5C7000, bar = 0xFFC6C8C5)
private val LimaEscuro = cores(true, 0xFF0C0D0C, 0xFF1A1C1B, 0xFF272A28, 0xFFF3F4F1, 0xFFA3A8A4, 0xFF5A5E5B, 0xFF2F3230,
    0xFFE4FF4A, 0xFF10130A, 0xFFE4FF4A, 0xFFE4FF4A, bar = 0xFF9AA09B)
private val MarinhoClaro = cores(false, 0xFFF5EEDF, 0xFFFFFBF3, 0xFFEFE6D3, 0xFF14213D, 0xFF55607A, 0xFF8A91A3, 0xFFE7DDC8,
    0xFF14213D, 0xFFFFFBF3, 0xFFFF6F59, 0xFFC2412B)
private val MarinhoEscuro = cores(true, 0xFF0A1222, 0xFF142038, 0xFF1E2C4A, 0xFFFAF3E3, 0xFFA8B0C2, 0xFF56627C, 0xFF26355A,
    0xFFFF6F59, 0xFF14213D, 0xFFFF6F59, 0xFFFF7E6A, pill = 0xFFFAF3E3) // pílula coral se confundia com a de falta (bad #FF7A7A)
private val FlorestaClaro = cores(false, 0xFFF0E9DA, 0xFFFBF8F1, 0xFFEAE1CD, 0xFF1F3D2B, 0xFF566759, 0xFF8A968C, 0xFFE0D6C0,
    0xFF1F3D2B, 0xFFFBF8F1, 0xFF7C3AED, 0xFF7C3AED)
private val FlorestaEscuro = cores(true, 0xFF0B1610, 0xFF16271D, 0xFF203428, 0xFFEADFC8, 0xFFA9B3A3, 0xFF55665A, 0xFF28402F,
    0xFFA78BFA, 0xFF160B33, 0xFFA78BFA, 0xFFB49CFB)

fun horologiumColors(paleta: Paleta, escuro: Boolean) = when (paleta) {
    Paleta.LIMA -> if (escuro) LimaEscuro else LimaClaro
    Paleta.MARINHO -> if (escuro) MarinhoEscuro else MarinhoClaro
    Paleta.FLORESTA -> if (escuro) FlorestaEscuro else FlorestaClaro
}

/** Bolinhas do seletor no Perfil: principal, secundária e destaque (tabela do D27). */
val Paleta.amostra get() = when (this) {
    Paleta.LIMA -> listOf(Color(0xFF161917), Color(0xFFFFFFFF), Color(0xFFE4FF4A))
    Paleta.MARINHO -> listOf(Color(0xFF14213D), Color(0xFFFAF3E3), Color(0xFFFF6F59))
    Paleta.FLORESTA -> listOf(Color(0xFF1F3D2B), Color(0xFFEADFC8), Color(0xFF7C3AED))
}

val LocalHorologiumColors = staticCompositionLocalOf { LimaClaro }
