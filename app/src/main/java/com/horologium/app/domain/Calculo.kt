package com.horologium.app.domain

import com.horologium.app.domain.TipoBatida.*
import java.time.*
import java.time.temporal.ChronoUnit
import kotlin.math.abs

private fun List<Batida>.hora(t: TipoBatida) = firstOrNull { it.tipo == t }?.horario
private fun min(a: LocalDateTime?, b: LocalDateTime?) = if (a != null && b != null) ChronoUnit.MINUTES.between(a, b).toInt() else 0

fun trabalhadoMin(batidas: List<Batida>): Int {
    val (i, s, r, f) = listOf(INICIO, SAIDA_ALMOCO, RETORNO, FIM).map(batidas::hora)
    return if (s == null) min(i, f) else min(i, s) + min(r, f)
}

fun trabalhadoAoVivoMin(batidas: List<Batida>, agora: LocalDateTime): Int {
    val (i, s, r, f) = listOf(INICIO, SAIDA_ALMOCO, RETORNO, FIM).map(batidas::hora)
    val aberto = when {
        f != null -> null
        r != null -> r
        s == null -> i
        else -> null
    }
    return trabalhadoMin(batidas) + min(aberto, agora).coerceAtLeast(0)
}

fun proximasBatidas(batidas: List<Batida>): List<TipoBatida> =
    when (batidas.sortedBy { it.horario }.map { it.tipo }) {
        emptyList<TipoBatida>() -> listOf(INICIO)
        listOf(INICIO) -> listOf(SAIDA_ALMOCO, FIM)
        listOf(INICIO, SAIDA_ALMOCO) -> listOf(RETORNO)
        listOf(INICIO, SAIDA_ALMOCO, RETORNO) -> listOf(FIM)
        else -> emptyList()
    }

fun sequenciaValida(batidas: List<Batida>): Boolean {
    val ord = batidas.sortedBy { it.horario }
    val tipos = ord.map { it.tipo }
    val prefixo = listOf(INICIO, SAIDA_ALMOCO, RETORNO, FIM).take(tipos.size) == tipos || tipos == listOf(INICIO, FIM)
    return prefixo && ord.zipWithNext().all { (a, b) -> a.horario < b.horario }
}

internal val LIMITE_JORNADA = Duration.ofHours(16)

/** D38: o "hoje" do app. É ontem enquanto a jornada de ontem está aberta há menos de 16 h e hoje não tem batida. */
fun jornadaAtual(agora: LocalDateTime, batidas: List<Batida>): LocalDate {
    val hoje = agora.toLocalDate()
    val ontem = hoje.minusDays(1)
    val bs = batidas.filter { it.dataJornada == ontem }
    val inicio = bs.hora(INICIO)
    val aberta = inicio != null && bs.hora(FIM) == null && Duration.between(inicio, agora) < LIMITE_JORNADA
    return if (aberta && batidas.none { it.dataJornada == hoje }) ontem else hoje
}

/** D38: horário da batida digitada: hora menor ou igual à da batida anterior é do dia seguinte. [outras]: as demais da jornada. */
fun horarioNaJornada(data: LocalDate, tipo: TipoBatida, hora: LocalTime, outras: List<Batida>): LocalDateTime {
    val anterior = outras.filter { it.tipo < tipo }.maxByOrNull { it.horario }?.horario ?: return data.atTime(hora)
    val h = anterior.toLocalDate().atTime(hora)
    return if (h > anterior) h else h.plusDays(1)
}

const val ERRO_ORDEM = "Horário fora de ordem: as batidas seguem início, intervalo, retorno e fim, em horários crescentes."
const val ERRO_LIMITE = "Com esse horário, a jornada vai até o dia seguinte e passa de 16 horas. Confira o horário."
const val ERRO_VIZINHA = "Esse horário entra na jornada do outro dia. Confira os horários dos dois dias."

/** D38: por que recusar a batida [b] ao lançar ou corrigir, ou null. [batidas]: as do dia dela e dos vizinhos. O que já está gravado segue só [sequenciaValida]. */
fun erroAoLancar(b: Batida, batidas: List<Batida>): String? {
    val jornada = (batidas.filter { it.dataJornada == b.dataJornada && it.id != b.id } + b).sortedBy { it.horario }
    // As 16 h contam até a batida [b]; só o início muda a distância até a última. Jornada já gravada acima do limite pode ser consertada uma batida por vez.
    val ate = if (b.tipo == INICIO) jornada.last() else b
    fun horarios(dias: Long) = batidas.filter { it.dataJornada == b.dataJornada.plusDays(dias) }.map { it.horario }
    return when {
        !sequenciaValida(jornada) -> ERRO_ORDEM
        ate.diaSeguinte && Duration.between(jornada.first().horario, ate.horario) > LIMITE_JORNADA -> ERRO_LIMITE
        // Só a batida [b] é comparada: jornadas já sobrepostas podem ser consertadas uma batida por vez.
        horarios(1).any { it < b.horario } || b.tipo == INICIO && horarios(-1).any { it > b.horario } -> ERRO_VIZINHA
        else -> null
    }
}

val Batida.diaSeguinte get() = horario.toLocalDate() > dataJornada

/** D34: escala e tolerância que valiam em [data]: a regra guardada com o menor `ate` que ainda alcança o dia, ou a atual. */
fun regraEm(data: LocalDate, d: Dados): RegraEscala? =
    d.escalaAnterior.filter { it.escala.diaSemana == data.dayOfWeek && it.ate >= data }.minByOrNull { it.ate }
        ?: d.escala.find { it.diaSemana == data.dayOfWeek }?.let { RegraEscala(it, LocalDate.MAX, d.config.toleranciaMin) }

/** D37: feriados nacionais do ano, em ordem. Carnaval e Corpus Christi são ponto facultativo e ficam de fora. */
fun feriadosNacionais(ano: Int): List<Feriado> {
    // Páscoa pelo algoritmo gregoriano anônimo (Meeus)
    val a = ano % 19
    val b = ano / 100
    val c = ano % 100
    val h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
    val l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7
    val n = h + l - 7 * ((a + 11 * h + 22 * l) / 451) + 114
    val pascoa = LocalDate.of(ano, n / 31, n % 31 + 1)
    return listOf(
        Feriado(LocalDate.of(ano, 1, 1), "Confraternização Universal"),
        Feriado(pascoa.minusDays(2), "Sexta-feira Santa"),
        Feriado(LocalDate.of(ano, 4, 21), "Tiradentes"),
        Feriado(LocalDate.of(ano, 5, 1), "Dia do Trabalho"),
        Feriado(LocalDate.of(ano, 9, 7), "Independência do Brasil"),
        Feriado(LocalDate.of(ano, 10, 12), "Nossa Senhora Aparecida"),
        Feriado(LocalDate.of(ano, 11, 2), "Finados"),
        Feriado(LocalDate.of(ano, 11, 15), "Proclamação da República"),
        Feriado(LocalDate.of(ano, 11, 20), "Dia Nacional de Zumbi e da Consciência Negra"),
        Feriado(LocalDate.of(ano, 12, 25), "Natal"),
    ).sortedBy { it.data }
}

/** D37: nacionais de hoje (de amanhã, se a jornada de hoje já terminou) até 31/12 do ano seguinte, só em datas ainda sem feriado. */
fun nacionaisQueFaltam(hoje: LocalDate, d: Dados): List<Feriado> {
    val desde = if (d.batidas.any { it.dataJornada == hoje && it.tipo == FIM }) hoje.plusDays(1) else hoje // D34: dia realizado não muda
    return listOf(hoje.year, hoje.year + 1).flatMap(::feriadosNacionais).filter { f -> f.data >= desde && d.feriados.none { it.data == f.data } }
}

fun resumos(periodo: Periodo, hoje: LocalDate, d: Dados): List<ResumoDia> {
    val porDia = d.batidas.groupBy { it.dataJornada }
    val abonados = d.abonos.map { it.data }.toSet()
    val feriados = d.feriados.map { it.data }.toSet()
    val inicioUso = (d.batidas.map { it.dataJornada } + abonados).minOrNull() ?: hoje
    val limites = d.violacoes.filter { it.ativa }.associate { it.tipo to it.limiteMin }

    return generateSequence(periodo.inicio) { it.plusDays(1) }.takeWhile { it <= periodo.fim }.map { data ->
        val bs = porDia[data].orEmpty().sortedBy { it.horario }
        val regra = regraEm(data, d)
        val esc = regra?.escala
        val folga = esc?.folga == true
        val feriado = data in feriados
        val meta = if (esc == null || folga || feriado) 0 else esc.minutosMin
        val abono = data in abonados
        val temFim = bs.any { it.tipo == FIM }
        val trab = trabalhadoMin(bs)
        // D35: dentro da tolerância não é extra nem falta; acima dela conta inteiro. Dia sem batida é falta cheia.
        val dif = if (bs.isNotEmpty() && abs(trab - meta) <= (regra?.toleranciaMin ?: 0)) 0 else trab - meta
        val saldo = when {
            data > hoje || data < inicioUso -> 0
            data == hoje && !temFim -> 0 // D3
            abono -> maxOf(0, dif) // D1
            else -> dif
        }
        val estado = when {
            data > hoje -> EstadoDia.FUTURO
            data == hoje -> EstadoDia.HOJE // antes de ANTES_DO_USO: inicioUso pode ser futuro (abono lançado adiante)
            data < inicioUso -> EstadoDia.ANTES_DO_USO
            folga -> EstadoDia.FOLGA
            feriado -> EstadoDia.FERIADO
            abono -> EstadoDia.ABONO
            bs.isEmpty() && meta > 0 -> EstadoDia.SEM_LANCAMENTO
            saldo > 0 -> EstadoDia.POSITIVO
            saldo < 0 -> EstadoDia.NEGATIVO
            else -> EstadoDia.ZERO
        }
        // Hoje sem batida em folga, feriado ou abono não é "sem lançamento" nem "em andamento": as telas e o relatório dizem o tipo do dia.
        val situacao = when {
            estado != EstadoDia.HOJE || bs.isNotEmpty() -> estado
            folga -> EstadoDia.FOLGA
            feriado -> EstadoDia.FERIADO
            abono -> EstadoDia.ABONO
            else -> estado
        }
        val almoco = bs.hora(SAIDA_ALMOCO)?.let { s -> bs.hora(RETORNO)?.let { r -> min(s, r) } }
        val violacoes = buildList {
            limites[TipoViolacao.ALMOCO_ACIMA]?.let { if (almoco != null && almoco > it) add(TipoViolacao.ALMOCO_ACIMA) }
            limites[TipoViolacao.ALMOCO_ABAIXO]?.let { if (almoco != null && almoco < it) add(TipoViolacao.ALMOCO_ABAIXO) }
            limites[TipoViolacao.EXTRA_ACIMA]?.let { if (temFim && saldo > it) add(TipoViolacao.EXTRA_ACIMA) }
        }
        ResumoDia(data, estado, situacao, bs, trab, meta, saldo, violacoes, data < hoje && bs.isNotEmpty() && !temFim)
    }.toList()
}

fun periodo(config: ConfigApp, hoje: LocalDate): Periodo {
    if (config.periodoModo == PeriodoModo.ULTIMOS_30) return Periodo(hoje.minusDays(29), hoje)
    fun cl(ym: YearMonth, dia: Int) = ym.atDay(dia.coerceIn(1, ym.lengthOfMonth()))
    val mes = YearMonth.from(hoje)
    var a = cl(mes, config.diaIni)
    if (a > hoje) a = cl(mes.minusMonths(1), config.diaIni)
    val mesA = YearMonth.from(a)
    val b = if (config.diaFim >= config.diaIni) cl(mesA, config.diaFim) else cl(mesA.plusMonths(1), config.diaFim)
    return Periodo(a, b)
}

fun resumoPeriodo(dias: List<ResumoDia>): ResumoPeriodo =
    ResumoPeriodo(dias.count { it.batidas.isNotEmpty() }, dias.sumOf { it.saldoMin }, dias.sumOf { it.violacoes.size })

fun avisos(hoje: LocalDate, d: Dados): List<Aviso> {
    val p = periodo(d.config, hoje)
    val lista = resumos(Periodo(p.inicio, minOf(p.fim, hoje)), hoje, d).flatMap { r ->
        buildList {
            r.violacoes.forEach { v ->
                val minutos = if (v == TipoViolacao.EXTRA_ACIMA) r.saldoMin
                else min(r.batidas.hora(SAIDA_ALMOCO), r.batidas.hora(RETORNO))
                add(TipoAviso.valueOf(v.name) to minutos)
            }
            if (r.saldoMin < 0 && !r.semFinalizar) add(TipoAviso.HORA_FALTA to -r.saldoMin)
            if (r.semFinalizar) add(TipoAviso.SEM_FINALIZAR to 0)
        }.map { (t, m) -> Aviso(t, r.data, m, AvisoLido(t, r.data) in d.lidos) }
    }
    return lista.sortedWith(compareBy<Aviso> { it.lido }.thenByDescending { it.dataJornada })
}
