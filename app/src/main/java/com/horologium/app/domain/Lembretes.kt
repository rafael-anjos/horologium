package com.horologium.app.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** [texto] é tudo o que a notificação mostra, inclusive na tela de bloqueio: nunca horário registrado nem saldo. */
enum class TipoLembrete(val texto: String) {
    INICIO("Hora de iniciar o expediente"), RETORNO("Hora de voltar do intervalo"), FIM("Você completou as horas de hoje"),
}
data class Lembrete(val tipo: TipoLembrete, val quando: LocalDateTime)
/** D39: escolhas só deste aparelho, tudo desligado por padrão. */
data class PrefsLembretes(val inicio: Boolean = false, val retorno: Boolean = false, val fim: Boolean = false,
                          val horaInicio: LocalTime = LocalTime.of(8, 0), val intervaloMin: Int = 60) {
    val algum get() = inicio || retorno || fim
}

/** D39: o próximo lembrete depois de [agora], ou null. */
fun proximoLembrete(agora: LocalDateTime, d: Dados, p: PrefsLembretes): Lembrete? {
    val hoje = jornadaAtual(agora, d.batidas)
    return resumos(Periodo(hoje, hoje.plusDays(366)), hoje, d).firstNotNullOfOrNull { r -> lembreteDe(r, d, p)?.takeIf { it.quando > agora } }
}

/** D39: o lembrete que a jornada em andamento pede, com o horário já passado ou não, ou null. */
fun lembreteDaJornada(agora: LocalDateTime, d: Dados, p: PrefsLembretes): Lembrete? {
    val hoje = jornadaAtual(agora, d.batidas)
    return lembreteDe(resumos(Periodo(hoje, hoje), hoje, d).single(), d, p)
}

/** O estado da jornada pede no máximo um lembrete por vez. Só vale o que cai com ela ainda sendo a atual (D38). */
private fun lembreteDe(r: ResumoDia, d: Dados, p: PrefsLembretes): Lembrete? {
    val ultima = r.batidas.lastOrNull()?.horario
    val proximas = proximasBatidas(r.batidas)
    return when {
        r.batidas.none { it.tipo == TipoBatida.INICIO } ->
            if (p.inicio && r.metaMin > 0 && d.abonos.none { it.data == r.data }) Lembrete(TipoLembrete.INICIO, r.data.atTime(p.horaInicio)) else null
        TipoBatida.RETORNO in proximas -> if (p.retorno) Lembrete(TipoLembrete.RETORNO, ultima!!.plusMinutes(p.intervaloMin.toLong())) else null
        // Com FIM entre as próximas, a jornada está contando desde a última batida.
        TipoBatida.FIM in proximas -> if (p.fim && r.metaMin > 0) Lembrete(TipoLembrete.FIM, ultima!!.plusMinutes((r.metaMin - r.trabalhadoMin).toLong())) else null
        else -> null
    }?.takeIf { jornadaAtual(it.quando, d.batidas) == r.data }
}

/** Quando a jornada aberta de [dia] deixa de ser a atual (D38), se nada mais for batido. */
fun fimDaJornada(dia: LocalDate, batidas: List<Batida>): LocalDateTime {
    val inicio = batidas.find { it.dataJornada == dia && it.tipo == TipoBatida.INICIO }?.horario
    return listOfNotNull(dia.plusDays(1).atStartOfDay(), inicio?.plus(LIMITE_JORNADA)).max()
}
