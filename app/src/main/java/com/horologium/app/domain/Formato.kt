package com.horologium.app.domain

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

fun hhmm(t: LocalDateTime): String = "%02d:%02d".format(t.hour, t.minute)

/** "Quarta-feira", "Sábado". */
fun nomeDia(d: DayOfWeek): String = d.getDisplayName(TextStyle.FULL, PT_BR).replaceFirstChar { it.uppercase() }
