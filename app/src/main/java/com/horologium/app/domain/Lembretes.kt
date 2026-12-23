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

/** D39: o próximo lembrete depois de [agora], ou null. Só vale o que cai com a jornada dele ainda sendo a atual (D38). */
fun proximoLembrete(agora: LocalDateTime, d: Dados, p: PrefsLembretes): Lembrete? {
    val hoje = jornadaAtual(agora, d.batidas)
    val dias = resumos(Periodo(hoje, hoje.plusDays(366)), hoje, d)
    val atual = dias.first()
    val ultima = atual.batidas.lastOrNull()?.horario
    val proximas = proximasBatidas(atual.batidas)
    fun vale(dia: LocalDate, quando: LocalDateTime) = quando > agora && jornadaAtual(quando, d.batidas) == dia

    val inicio = if (!p.inicio) null else dias.asSequence()
        .filter { r -> r.metaMin > 0 && d.abonos.none { it.data == r.data } && r.batidas.none { it.tipo == TipoBatida.INICIO } }
        .map { it.data to it.data.atTime(p.horaInicio) }.firstOrNull { (dia, quando) -> vale(dia, quando) }?.second
    val retorno = ultima?.plusMinutes(p.intervaloMin.toLong())?.takeIf { p.retorno && TipoBatida.RETORNO in proximas }
    // Com FIM entre as próximas, a jornada está contando desde a última batida.
    val fim = ultima?.plusMinutes((atual.metaMin - atual.trabalhadoMin).toLong())?.takeIf { p.fim && atual.metaMin > 0 && TipoBatida.FIM in proximas }
    return listOfNotNull(
        inicio?.let { Lembrete(TipoLembrete.INICIO, it) },
        retorno?.let { Lembrete(TipoLembrete.RETORNO, it) }?.takeIf { vale(hoje, it.quando) },
        fim?.let { Lembrete(TipoLembrete.FIM, it) }?.takeIf { vale(hoje, it.quando) },
    ).minByOrNull { it.quando }
}
