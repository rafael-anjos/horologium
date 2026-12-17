package com.horologium.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.horologium.app.R

/** D26: uma família só (SIL OFL 1.1, aviso em web/OFL-Manrope.txt). */
val Manrope = FontFamily(
    Font(R.font.manrope_300, FontWeight.Light),
    Font(R.font.manrope_400, FontWeight.Normal),
    Font(R.font.manrope_500, FontWeight.Medium),
    Font(R.font.manrope_700, FontWeight.Bold),
)

private val corpo = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium)
/** Display: relógio, números grandes, h1, .stat b, .list .dt. */
val Display = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Light, letterSpacing = (-0.02).em)

val HorologiumTypography = Typography(
    displaySmall = Display.copy(fontSize = 40.sp, lineHeight = 44.sp),   // .time
    headlineLarge = Display.copy(fontSize = 32.sp, lineHeight = 38.sp),  // h1, .stat b
    headlineSmall = Display.copy(fontSize = 20.sp, lineHeight = 22.sp),  // .list .dt
    titleLarge = corpo.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleMedium = corpo.copy(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold),
    bodyLarge = corpo.copy(fontSize = 15.sp, lineHeight = 20.sp),        // body 15px/1.35
    bodyMedium = corpo.copy(fontSize = 13.sp, lineHeight = 18.sp),       // .lbl
    bodySmall = corpo.copy(fontSize = 12.sp, lineHeight = 16.sp),        // .cap, .chip
    labelLarge = corpo.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold), // .btn
    labelMedium = corpo.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold), // .nav .lb
    labelSmall = corpo.copy(fontSize = 12.sp, lineHeight = 16.sp),
)
