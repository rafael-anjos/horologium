package com.horologium.app.ui

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

/** fm() do protótipo: 480 → "8h00", -230 → "−3h50". */
fun fm(m: Int): String = (if (m < 0) "−" else "") + "${abs(m) / 60}h" + (abs(m) % 60).toString().padStart(2, '0')

/** sg() do protótipo: 105 → "+1h45". */
fun sg(m: Int): String = (if (m > 0) "+" else "") + fm(m)

fun hhmm(t: LocalDateTime): String = "%02d:%02d".format(t.hour, t.minute)

val MESES_CURTOS = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")

fun mes(d: LocalDate): String = d.month.getDisplayName(TextStyle.FULL, PT_BR)

/** "Quarta-feira", "Sábado". */
fun nomeDia(d: DayOfWeek): String = d.getDisplayName(TextStyle.FULL, PT_BR).replaceFirstChar { it.uppercase() }
