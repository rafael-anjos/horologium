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
    val bg: Color, val surface: Color, val soft: Color, val ink: Color, val muted: Color, val line: Color, val div: Color,
    val hero: Color, val onhero: Color, // card de hoje: a cor principal da paleta
    val acc: Color, val onacc: Color, val edge: Color, // tecla principal: face, texto e espessura
    val accT: Color, // destaque para ícone/texto sobre surface, bg e tint
    val tint: Color, val tedge: Color, // tecla de apoio e selo de ícone
    val pri: Color, val onpri: Color, // opção selecionada
    val hacc: Color, val honacc: Color, // destaque dentro do card de hoje
    val ok: Color, val bad: Color, val info: Color, val warn: Color,
    val okT: Color, val badT: Color, val warnT: Color,
    val scrim: Color, val bar: Color, val pill: Color,
    val sombra: Dp, // --sh: sombra suave só no claro
) {
    /** D28: dentro do card de hoje os mesmos tokens valem sobre a cor principal. */
    fun noHero(): HorologiumColors {
        val suave = misturar(onhero, hero, .16f)
        val discreto = misturar(onhero, hero, .78f)
        return copy(
            surface = hero, ink = onhero, muted = discreto, line = discreto, soft = suave, tint = suave, tedge = Color.Black.copy(alpha = .35f),
            acc = hacc, accT = hacc, onacc = honacc, edge = misturar(hacc, Color.Black, .68f),
        )
    }
}

/** Mistura em sRGB, igual à da web (o lerp do Compose mistura em Oklab). */
private fun misturar(a: Color, b: Color, t: Float) =
    Color(a.red * t + b.red * (1 - t), a.green * t + b.green * (1 - t), a.blue * t + b.blue * (1 - t))

// Colunas da tabela do D27; ok/bad/info/warn não mudam com a paleta.
private fun cores(
    escuro: Boolean, bg: Long, surface: Long, soft: Long, ink: Long, muted: Long, line: Long, div: Long, hero: Long,
    onhero: Long, acc: Long, onacc: Long, accT: Long, tint: Long, pill: Long, bar: Long, hacc: Long = acc, honacc: Long = onacc,
) = HorologiumColors(
    bg = Color(bg), surface = Color(surface), soft = Color(soft), ink = Color(ink), muted = Color(muted), line = Color(line), div = Color(div),
    hero = Color(hero), onhero = Color(onhero), acc = Color(acc), onacc = Color(onacc), edge = misturar(Color(acc), Color.Black, .68f),
    accT = Color(accT), tint = Color(tint), tedge = misturar(Color(tint), Color.Black, .84f),
    pri = Color(if (escuro) acc else hero), onpri = Color(if (escuro) onacc else onhero), hacc = Color(hacc), honacc = Color(honacc),
    ok = Color(if (escuro) 0xFF3DDBA8 else 0xFF059669), bad = Color(if (escuro) 0xFFFF7A7A else 0xFFDC2626),
    info = Color(if (escuro) 0xFF6BA3FF else 0xFF2563EB), warn = Color(if (escuro) 0xFFFBBF24 else 0xFFD97706),
    okT = Color(if (escuro) 0xFF3DDBA8 else 0xFF047857), badT = Color(if (escuro) 0xFFFF7A7A else 0xFFB91C1C),
    warnT = Color(if (escuro) 0xFFFBBF24 else 0xFF92400E),
    scrim = Color(bg).copy(alpha = if (escuro) .62f else .7f), bar = Color(bar), pill = Color(pill), sombra = if (escuro) 0.dp else 6.dp,
)

private val LimaClaro = cores(false, 0xFFF2F2F0, 0xFFFFFFFF, 0xFFEDEEEA, 0xFF161917, 0xFF5F6360, 0xFF8E928F, 0xFFE4E5E2, 0xFF161917,
    0xFFFFFFFF, 0xFFE4FF4A, 0xFF161917, 0xFF566900, 0xFFF4FFB3, 0xFF161917, 0xFFB9BCB7)
private val LimaEscuro = cores(true, 0xFF0C0D0C, 0xFF1A1C1B, 0xFF272A28, 0xFFF3F4F1, 0xFFA3A8A4, 0xFF6B706C, 0xFF2F3230, 0xFF30362A,
    0xFFF3F4F1, 0xFFE4FF4A, 0xFF161917, 0xFFE4FF4A, 0xFF424924, 0xFFE4FF4A, 0xFF7C827D)
private val MarinhoClaro = cores(false, 0xFFF5EEDF, 0xFFFFFBF3, 0xFFEFE6D3, 0xFF14213D, 0xFF55607A, 0xFF8A91A3, 0xFFE7DDC8, 0xFF14213D,
    0xFFFAF3E3, 0xFFFF6F59, 0xFF14213D, 0xFFB83A25, 0xFFFFDFD4, 0xFF14213D, 0xFFB4B7C0)
private val MarinhoEscuro = cores(true, 0xFF0A1222, 0xFF142038, 0xFF1E2C4A, 0xFFFAF3E3, 0xFFA8B0C2, 0xFF66728C, 0xFF26355A, 0xFF27457F,
    0xFFFAF3E3, 0xFFFF6F59, 0xFF14213D, 0xFFFF8B78, 0xFF48313F, 0xFFFAF3E3, 0xFF7F89A0) // pílula coral se confundia com a de falta (bad #FF7A7A); a rosa do Cobalto também
private val FlorestaClaro = cores(false, 0xFFF0E9DA, 0xFFFBF8F1, 0xFFEAE1CD, 0xFF1F3D2B, 0xFF566759, 0xFF859187, 0xFFE0D6C0, 0xFF1F3D2B,
    0xFFF6EFDF, 0xFF7C3AED, 0xFFFFFFFF, 0xFF6D28D9, 0xFFE7DAF0, 0xFF1F3D2B, 0xFFAEB6A8, hacc = 0xFFA78BFA, honacc = 0xFF160B33) // o roxo elétrico some sobre o verde: o card de hoje usa o roxo claro
private val FlorestaEscuro = cores(true, 0xFF0B1610, 0xFF16271D, 0xFF203428, 0xFFEADFC8, 0xFFA9B3A3, 0xFF64756A, 0xFF28402F, 0xFF27543A,
    0xFFF6EFDF, 0xFFA78BFA, 0xFF160B33, 0xFFBBA6FC, 0xFF393F52, 0xFFA78BFA, 0xFF7B8A7C)
private val OceanoClaro = cores(false, 0xFFDCEDEC, 0xFFF7FCFB, 0xFFE0EFEE, 0xFF0B3C49, 0xFF456169, 0xFF7C959B, 0xFFCBE0DF, 0xFF0B3C49,
    0xFFE3F2F1, 0xFFFFC93C, 0xFF0B3C49, 0xFF7A5400, 0xFFFAEBBA, 0xFF0B3C49, 0xFFA3BCC0)
private val OceanoEscuro = cores(true, 0xFF061C22, 0xFF0E2B33, 0xFF163A44, 0xFFE3F2F1, 0xFF9DB8BC, 0xFF5F8088, 0xFF1C4450, 0xFF11606F,
    0xFFE9F7F6, 0xFFFFC93C, 0xFF0B3C49, 0xFFFFC93C, 0xFF3E4B35, 0xFFFFC93C, 0xFF74959B)
private val VinhoClaro = cores(false, 0xFFF8E4EB, 0xFFFFF8FA, 0xFFF5E2E9, 0xFF4A1130, 0xFF755063, 0xFFA58593, 0xFFEFD5DF, 0xFF4A1130,
    0xFFFBE9EF, 0xFF6CCBFF, 0xFF3A0B25, 0xFF0A5F8C, 0xFFD3EAFC, 0xFF4A1130, 0xFFCBB0BC)
private val VinhoEscuro = cores(true, 0xFF1C0711, 0xFF2C0F1D, 0xFF3E1729, 0xFFFBE9EF, 0xFFC5A3B1, 0xFF8A6375, 0xFF481C30, 0xFF7D2150,
    0xFFFBE9EF, 0xFF6CCBFF, 0xFF3A0B25, 0xFF7FD2FF, 0xFF3A384F, 0xFF6CCBFF, 0xFF99788A)
private val CobaltoClaro = cores(false, 0xFFE2E7FB, 0xFFFAFBFF, 0xFFE7EAFB, 0xFF131B5E, 0xFF515988, 0xFF868DB7, 0xFFD3D9F5, 0xFF1B2CC1,
    0xFFF1F3FF, 0xFFFF5DA2, 0xFF14103A, 0xFFB5135C, 0xFFFBDBEC, 0xFF1B2CC1, 0xFFB3B9DE)
private val CobaltoEscuro = cores(true, 0xFF0A0D2B, 0xFF141942, 0xFF1F2659, 0xFFE9ECFB, 0xFFA7AED6, 0xFF6A72A8, 0xFF283070, 0xFF2936BE,
    0xFFF1F3FF, 0xFFFF5DA2, 0xFF14103A, 0xFFFF8ABB, 0xFF482857, 0xFFDDE2FF, 0xFF7B83B8)

fun horologiumColors(paleta: Paleta, escuro: Boolean) = when (paleta) {
    Paleta.LIMA -> if (escuro) LimaEscuro else LimaClaro
    Paleta.MARINHO -> if (escuro) MarinhoEscuro else MarinhoClaro
    Paleta.FLORESTA -> if (escuro) FlorestaEscuro else FlorestaClaro
    Paleta.OCEANO -> if (escuro) OceanoEscuro else OceanoClaro
    Paleta.VINHO -> if (escuro) VinhoEscuro else VinhoClaro
    Paleta.COBALTO -> if (escuro) CobaltoEscuro else CobaltoClaro
}

/** Miniatura do seletor no Perfil: principal, secundária e destaque (tabela do D27). */
val Paleta.amostra get() = when (this) {
    Paleta.LIMA -> listOf(Color(0xFF161917), Color(0xFFFFFFFF), Color(0xFFE4FF4A))
    Paleta.MARINHO -> listOf(Color(0xFF14213D), Color(0xFFFAF3E3), Color(0xFFFF6F59))
    Paleta.FLORESTA -> listOf(Color(0xFF1F3D2B), Color(0xFFEADFC8), Color(0xFF7C3AED))
    Paleta.OCEANO -> listOf(Color(0xFF0B3C49), Color(0xFFDCEDEC), Color(0xFFFFC93C))
    Paleta.VINHO -> listOf(Color(0xFF4A1130), Color(0xFFF8E4EB), Color(0xFF6CCBFF))
    Paleta.COBALTO -> listOf(Color(0xFF1B2CC1), Color(0xFFE2E7FB), Color(0xFFFF5DA2))
}

val LocalHorologiumColors = staticCompositionLocalOf { LimaClaro }
