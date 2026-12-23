package com.horologium.app.domain

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

val EstadoDia.texto get() = when (this) {
    EstadoDia.ZERO -> "dia trabalhado"
    EstadoDia.POSITIVO -> "hora extra"
    EstadoDia.NEGATIVO -> "hora falta"
    EstadoDia.SEM_LANCAMENTO -> "sem lançamento"
    EstadoDia.ABONO -> "abonado"
    EstadoDia.FOLGA -> "folga"
    EstadoDia.FERIADO -> "feriado"
    EstadoDia.HOJE -> "hoje"
    EstadoDia.FUTURO -> "ainda não aconteceu"
    EstadoDia.ANTES_DO_USO -> "antes do início do uso"
}

data class Relatorio(val linhas: List<List<String>>, val resumo: ResumoPeriodo)

private val DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private fun duracao(m: Int) = (if (m < 0) "-" else "") + "${abs(m) / 60}:" + (abs(m) % 60).toString().padStart(2, '0')

/** D36: linhas do relatório (cabeçalho, um dia por linha em ordem crescente, total) e o resumo do período. */
fun relatorio(periodo: Periodo, hoje: LocalDate, d: Dados): Relatorio {
    val dias = resumos(Periodo(periodo.inicio, minOf(periodo.fim, hoje)), hoje, d).filter { it.estado != EstadoDia.ANTES_DO_USO }
    val motivos = d.abonos.associate { it.data to it.motivo }
    val resumo = resumoPeriodo(dias)
    val linhas = buildList {
        add(listOf("Data", "Dia", "Início", "Saída almoço", "Retorno", "Fim", "Trabalhado", "Meta", "Saldo", "Situação", "Motivo do abono"))
        dias.forEach { r ->
            add(
                listOf(r.data.format(DATA_BR), nomeDia(r.data.dayOfWeek)) +
                    TipoBatida.entries.map { t -> r.batidas.firstOrNull { it.tipo == t }?.let { hhmm(it.horario) + if (it.diaSeguinte) " (+1)" else "" }.orEmpty() } +
                    listOf(
                        duracao(r.trabalhadoMin), duracao(r.metaMin), duracao(r.saldoMin),
                        if (r.semFinalizar) "sem finalizar" else r.situacao.texto, motivos[r.data].orEmpty(),
                    ),
            )
        }
        add(listOf("Total", "", "", "", "", "", duracao(dias.sumOf { it.trabalhadoMin }), "", duracao(resumo.saldoMin), "", ""))
    }
    return Relatorio(linhas, resumo)
}

// Motivo é texto livre: o apóstrofo impede a planilha de executar como fórmula.
private fun semFormula(t: String) = if (t.isNotEmpty() && t[0] in "=+-@\t\r") "'$t" else t
private fun celula(t: String) = if (t.any { it in "\";\r\n" }) "\"" + t.replace("\"", "\"\"") + "\"" else t

/** CSV (D36): BOM, ';', CRLF e aspas do RFC 4180. */
fun relatorioCsv(periodo: Periodo, hoje: LocalDate, d: Dados): String =
    "\uFEFF" + relatorio(periodo, hoje, d).linhas.joinToString("") { l ->
        l.mapIndexed { i, t -> celula(if (i == 10) semFormula(t) else t) }.joinToString(";") + "\r\n"
    }
