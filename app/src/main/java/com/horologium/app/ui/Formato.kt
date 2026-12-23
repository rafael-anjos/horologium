package com.horologium.app.ui

import com.horologium.app.domain.PT_BR
import java.time.LocalDate
import java.time.format.TextStyle
import kotlin.math.abs

/** fm() do protótipo: 480 → "8h00", -230 → "−3h50". */
fun fm(m: Int): String = (if (m < 0) "−" else "") + "${abs(m) / 60}h" + (abs(m) % 60).toString().padStart(2, '0')

/** sg() do protótipo: 105 → "+1h45". */
fun sg(m: Int): String = (if (m > 0) "+" else "") + fm(m)

val MESES_CURTOS = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")

fun mes(d: LocalDate): String = d.month.getDisplayName(TextStyle.FULL, PT_BR)
