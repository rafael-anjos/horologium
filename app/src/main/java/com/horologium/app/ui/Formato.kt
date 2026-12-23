package com.horologium.app.ui

import com.horologium.app.domain.Batida
import com.horologium.app.domain.PT_BR
import com.horologium.app.domain.diaSeguinte
import com.horologium.app.domain.hhmm
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import kotlin.math.abs

/** fm() do protótipo: 480 → "8h00", -230 → "−3h50". */
fun fm(m: Int): String = (if (m < 0) "−" else "") + "${abs(m) / 60}h" + (abs(m) % 60).toString().padStart(2, '0')

/** sg() do protótipo: 105 → "+1h45". */
fun sg(m: Int): String = (if (m > 0) "+" else "") + fm(m)

/** D38: "06:00", ou "06:00 (dia seguinte)" se a batida caiu na data seguinte à da jornada. */
fun horaDe(b: Batida): String = hhmm(b.horario) + if (b.diaSeguinte) " (dia seguinte)" else ""

/** O relógio das telas: emite ao começar a ser coletado (ao voltar para o app) e a cada virada de minuto. */
val agoraPorMinuto: Flow<LocalDateTime> = flow { while (true) { emit(LocalDateTime.now()); delay(60_000 - System.currentTimeMillis() % 60_000) } }

val MESES_CURTOS = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")

fun mes(d: LocalDate): String = d.month.getDisplayName(TextStyle.FULL, PT_BR)
