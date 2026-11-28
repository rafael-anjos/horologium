package com.horologium.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.horologium.app.R

/** --fb */
val Cabinet = FontFamily(
    Font(R.font.cabinet_grotesk_500, FontWeight.Medium),
    Font(R.font.cabinet_grotesk_700, FontWeight.Bold),
)

/** --fd */
val Clash = FontFamily(Font(R.font.clash_display_400, FontWeight.Normal))

private val corpo = TextStyle(fontFamily = Cabinet, fontWeight = FontWeight.Medium)
private val display = TextStyle(fontFamily = Clash, fontWeight = FontWeight.Normal)

val HorologiumTypography = Typography(
    displaySmall = display.copy(fontSize = 40.sp, lineHeight = 44.sp),   // .time
    headlineLarge = display.copy(fontSize = 32.sp, lineHeight = 38.sp),  // h1, .stat b
    headlineSmall = display.copy(fontSize = 20.sp, lineHeight = 22.sp),  // .list .dt
    titleMedium = corpo.copy(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold),
    bodyLarge = corpo.copy(fontSize = 15.sp, lineHeight = 20.sp),        // body 15px/1.35
    bodyMedium = corpo.copy(fontSize = 13.sp, lineHeight = 18.sp),       // .lbl
    bodySmall = corpo.copy(fontSize = 12.sp, lineHeight = 16.sp),        // .cap, .chip
    labelLarge = corpo.copy(fontSize = 15.sp, lineHeight = 20.sp),       // .btn
    labelMedium = corpo.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold), // .nav .lb
    labelSmall = corpo.copy(fontSize = 12.sp, lineHeight = 16.sp),
)
