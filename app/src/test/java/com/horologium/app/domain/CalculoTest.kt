package com.horologium.app.domain

import com.horologium.app.domain.TipoBatida.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

class CalculoTest {
    // 2026-11-22 domingo, 23 segunda ... 28 sábado
    private val dom = LocalDate.of(2026, 11, 22)
    private val seg = LocalDate.of(2026, 11, 23)
    private val ter = LocalDate.of(2026, 11, 24)
    private val qua = LocalDate.of(2026, 11, 25)
    private val sab = LocalDate.of(2026, 11, 21)

    private val escala = DayOfWeek.values().map {
        when (it) {
            DayOfWeek.SATURDAY -> EscalaDia(it, 240, false)
            DayOfWeek.SUNDAY -> EscalaDia(it, 0, true)
            else -> EscalaDia(it, 480, false)
        }
    }
    private val violacoes = listOf(
        ConfigViolacao(TipoViolacao.ALMOCO_ACIMA, 120),
        ConfigViolacao(TipoViolacao.ALMOCO_ABAIXO, 60),
        ConfigViolacao(TipoViolacao.EXTRA_ACIMA, 120),
    )

    private var seq = 0
    private fun b(dia: LocalDate, tipo: TipoBatida, hhmm: String) =
        Batida("b${seq++}", dia, tipo, dia.atTime(LocalTime.parse(hhmm)))

    private fun jornada(dia: LocalDate, vararg h: String) =
        listOf(INICIO, SAIDA_ALMOCO, RETORNO, FIM).zip(h).map { (t, x) -> b(dia, t, x) }

    private fun inicioFim(dia: LocalDate, i: String, f: String) = listOf(b(dia, INICIO, i), b(dia, FIM, f))

    private fun dados(
        batidas: List<Batida> = emptyList(),
        abonos: List<Abono> = emptyList(),
        lidos: Set<AvisoLido> = emptySet(),
        esc: List<EscalaDia> = escala,
        vio: List<ConfigViolacao> = violacoes,
        config: ConfigApp = ConfigApp(),
        anterior: List<RegraEscala> = emptyList(),
        feriados: List<Feriado> = emptyList(),
    ) = Dados(esc, batidas, abonos, vio, lidos, config, anterior, feriados)

    private fun dia(data: LocalDate, hoje: LocalDate, d: Dados) =
        resumos(Periodo(data, data), hoje, d).single()

    // trabalhado / saldo

    @Test fun quatroBatidas_08a12_13a17_trabalha480_saldoZero() {
        val bs = jornada(seg, "08:00", "12:00", "13:00", "17:00")
        assertEquals(480, trabalhadoMin(bs))
        val r = dia(seg, qua, dados(bs))
        assertEquals(480, r.trabalhadoMin)
        assertEquals(480, r.metaMin)
        assertEquals(0, r.saldoMin)
        assertEquals(EstadoDia.ZERO, r.estado)
        assertFalse(r.semFinalizar)
    }

    @Test fun sabado_duasBatidas_meta240() {
        val bs = listOf(b(sab, INICIO, "08:00"), b(sab, FIM, "12:00"))
        val r = dia(sab, qua, dados(bs))
        assertEquals(240, r.trabalhadoMin)
        assertEquals(240, r.metaMin)
        assertEquals(0, r.saldoMin)
    }

    @Test fun jornadaAberta_ISR_contaSoIS_eSemFinalizarNoDiaSeguinte() {
        val bs = jornada(seg, "08:00", "12:00", "13:00")
        assertEquals(240, trabalhadoMin(bs))
        val noDia = dia(seg, seg, dados(bs))
        assertEquals(EstadoDia.HOJE, noDia.estado)
        assertFalse(noDia.semFinalizar)
        val depois = dia(seg, ter, dados(bs))
        assertTrue(depois.semFinalizar)
        assertEquals(240, depois.trabalhadoMin)
        assertEquals(-240, depois.saldoMin)
        assertEquals(EstadoDia.NEGATIVO, depois.estado)
    }

    @Test fun diaPassadoSemBatidaSemAbono_faltaAutomatica() {
        val d = dados(jornada(seg, "08:00", "12:00", "13:00", "17:00"))
        val r = dia(ter, qua, d)
        assertEquals(EstadoDia.SEM_LANCAMENTO, r.estado)
        assertEquals(-480, r.saldoMin)
    }

    @Test fun abono_semBatida_saldoZero() {
        val d = dados(jornada(seg, "08:00", "17:00"), abonos = listOf(Abono(ter, "médico")))
        val r = dia(ter, qua, d)
        assertEquals(EstadoDia.ABONO, r.estado)
        assertEquals(0, r.saldoMin)
    }

    @Test fun abono_trabalhouMenosQueMeta_saldoZero() {
        val d = dados(jornada(ter, "08:00", "10:00"), abonos = listOf(Abono(ter, "médico")))
        assertEquals(0, dia(ter, qua, d).saldoMin)
    }

    @Test fun abono_trabalhouMaisQueMeta_saldoExtra() {
        val d = dados(inicioFim(ter, "08:00", "17:00"), abonos = listOf(Abono(ter, "médico")))
        val r = dia(ter, qua, d)
        assertEquals(EstadoDia.ABONO, r.estado)
        assertEquals(60, r.saldoMin)
    }

    @Test fun folgaTrabalhada_viraExtra() {
        val r = dia(dom, qua, dados(listOf(b(dom, INICIO, "08:00"), b(dom, FIM, "10:00"))))
        assertEquals(EstadoDia.FOLGA, r.estado)
        assertEquals(0, r.metaMin)
        assertEquals(120, r.saldoMin)
    }

    @Test fun folgaSemBatida_naoGeraFalta() {
        val r = dia(dom, qua, dados(jornada(sab, "08:00", "12:00")))
        assertEquals(EstadoDia.FOLGA, r.estado)
        assertEquals(0, r.saldoMin)
    }

    @Test fun semEscalaParaODia_meta0SemExcecao() {
        val d = dados(jornada(ter, "08:00", "09:00"), esc = emptyList())
        val r = dia(ter, qua, d)
        assertEquals(0, r.metaMin)
        assertEquals(60, r.saldoMin)
    }

    // D3 e prioridade de estados

    @Test fun hojeSemFim_saldoZero() {
        val r = dia(qua, qua, dados(listOf(b(qua, INICIO, "08:00"))))
        assertEquals(EstadoDia.HOJE, r.estado)
        assertEquals(0, r.saldoMin)
    }

    @Test fun hojeComFim_entraNoSaldo() {
        val r = dia(qua, qua, dados(inicioFim(qua, "08:00", "18:00")))
        assertEquals(EstadoDia.HOJE, r.estado)
        assertEquals(120, r.saldoMin)
    }

    @Test fun hojeSemBatida_naoEFalta() {
        val r = dia(qua, qua, dados(jornada(seg, "08:00", "17:00")))
        assertEquals(EstadoDia.HOJE, r.estado)
        assertEquals(0, r.saldoMin)
    }

    @Test fun hojeTemPrioridadeSobreFolga() {
        assertEquals(EstadoDia.HOJE, dia(dom, dom, dados(jornada(sab, "08:00", "12:00"))).estado)
    }

    @Test fun hojeTemPrioridadeSobreAntesDoUso() {
        // único dado é um abono futuro: inicioUso > hoje
        val d = dados(abonos = listOf(Abono(qua.plusDays(3), "férias")))
        assertEquals(EstadoDia.HOJE, dia(qua, qua, d).estado)
    }

    @Test fun futuro_eAntesDoUso() {
        val d = dados(jornada(ter, "08:00", "17:00"))
        val antes = dia(seg, qua, d)
        assertEquals(EstadoDia.ANTES_DO_USO, antes.estado)
        assertEquals(0, antes.saldoMin)
        assertEquals(EstadoDia.ANTES_DO_USO, dia(dom, qua, d).estado) // folga antes do uso
        val fut = dia(qua.plusDays(1), qua, d)
        assertEquals(EstadoDia.FUTURO, fut.estado)
        assertEquals(0, fut.saldoMin)
    }

    @Test fun inicioUsoSemDados_eHoje() {
        assertEquals(EstadoDia.ANTES_DO_USO, dia(ter, qua, dados()).estado)
    }

    @Test fun inicioUso_consideraAbono() {
        val d = dados(abonos = listOf(Abono(seg, "x")))
        assertEquals(EstadoDia.SEM_LANCAMENTO, dia(ter, qua, d).estado)
        assertEquals(EstadoDia.ANTES_DO_USO, dia(sab, qua, d).estado)
    }

    @Test fun folgaTemPrioridadeSobreAbono() {
        val d = dados(jornada(sab, "08:00", "12:00"), abonos = listOf(Abono(dom, "x")))
        assertEquals(EstadoDia.FOLGA, dia(dom, qua, d).estado)
    }

    @Test fun positivoENegativo() {
        val d = dados(inicioFim(seg, "08:00", "17:30") + inicioFim(ter, "08:00", "15:00"))
        assertEquals(EstadoDia.POSITIVO, dia(seg, qua, d).estado)
        assertEquals(EstadoDia.NEGATIVO, dia(ter, qua, d).estado)
    }

    @Test fun resumos_umPorDiaCrescente() {
        val rs = resumos(Periodo(dom, qua), qua, dados())
        assertEquals(listOf(dom, seg, ter, qua), rs.map { it.data })
    }

    // violações

    private fun vios(vararg h: String) =
        dia(seg, qua, dados(jornada(seg, *h))).violacoes

    @Test fun almocoAcima_limiteExato() {
        assertEquals(emptyList<TipoViolacao>(), vios("08:00", "12:00", "14:00", "18:00"))
        assertEquals(listOf(TipoViolacao.ALMOCO_ACIMA), vios("08:00", "12:00", "14:01", "18:01"))
    }

    @Test fun almocoAbaixo_limiteExato() {
        assertEquals(emptyList<TipoViolacao>(), vios("08:00", "12:00", "13:00", "17:00"))
        assertEquals(listOf(TipoViolacao.ALMOCO_ABAIXO), vios("08:00", "12:00", "12:59", "16:59"))
    }

    @Test fun extraAcima_limiteExato() {
        assertEquals(emptyList<TipoViolacao>(), vios("08:00", "12:00", "13:00", "19:00"))
        assertEquals(listOf(TipoViolacao.EXTRA_ACIMA), vios("08:00", "12:00", "13:00", "19:01"))
    }

    @Test fun extraSemFim_naoViola() {
        assertEquals(emptyList<TipoViolacao>(), vios("06:00", "12:00", "13:00"))
        // saldo +180 > limite 120, mas sem FIM não há EXTRA_ACIMA
        val r = dia(seg, qua, dados(jornada(seg, "06:00", "17:00")))
        assertEquals(180, r.saldoMin)
        assertEquals(emptyList<TipoViolacao>(), r.violacoes)
    }

    @Test fun almocoSemRetorno_naoViola() {
        assertEquals(emptyList<TipoViolacao>(), vios("08:00", "08:10"))
        assertEquals(emptyList<TipoViolacao>(), dia(seg, ter, dados(jornada(seg, "08:00", "08:10"))).violacoes)
    }

    @Test fun violacaoInativa_ignorada() {
        val d = dados(jornada(seg, "08:00", "12:00", "12:30", "16:30"),
            vio = listOf(ConfigViolacao(TipoViolacao.ALMOCO_ABAIXO, 60, ativa = false)))
        assertEquals(emptyList<TipoViolacao>(), dia(seg, qua, d).violacoes)
    }

    // sequenciaValida / proximasBatidas

    @Test fun sequenciaValida_aceitaPrefixos() {
        assertTrue(sequenciaValida(emptyList()))
        assertTrue(sequenciaValida(jornada(seg, "08:00")))
        assertTrue(sequenciaValida(jornada(seg, "08:00", "12:00", "13:00", "17:00")))
        assertTrue(sequenciaValida(listOf(b(seg, INICIO, "08:00"), b(seg, FIM, "12:00"))))
    }

    @Test fun sequenciaValida_rejeitaRetornoAntesDaSaida() {
        assertFalse(sequenciaValida(listOf(b(seg, INICIO, "08:00"), b(seg, SAIDA_ALMOCO, "12:00"), b(seg, RETORNO, "11:00"))))
    }

    @Test fun sequenciaValida_rejeitaDuplicado() {
        assertFalse(sequenciaValida(listOf(b(seg, INICIO, "08:00"), b(seg, INICIO, "09:00"))))
    }

    @Test fun sequenciaValida_rejeitaFimAposSaidaSemRetorno() {
        assertFalse(sequenciaValida(listOf(b(seg, INICIO, "08:00"), b(seg, SAIDA_ALMOCO, "12:00"), b(seg, FIM, "17:00"))))
    }

    @Test fun sequenciaValida_rejeitaHorarioIgualOuSemInicio() {
        assertFalse(sequenciaValida(listOf(b(seg, INICIO, "08:00"), b(seg, FIM, "08:00"))))
        assertFalse(sequenciaValida(listOf(b(seg, FIM, "08:00"))))
    }

    @Test fun proximasBatidas_todosOsEstados() {
        assertEquals(listOf(INICIO), proximasBatidas(emptyList()))
        assertEquals(listOf(SAIDA_ALMOCO, FIM), proximasBatidas(jornada(seg, "08:00")))
        assertEquals(listOf(RETORNO), proximasBatidas(jornada(seg, "08:00", "12:00")))
        assertEquals(listOf(FIM), proximasBatidas(jornada(seg, "08:00", "12:00", "13:00")))
        assertEquals(emptyList<TipoBatida>(), proximasBatidas(jornada(seg, "08:00", "12:00", "13:00", "17:00")))
        assertEquals(emptyList<TipoBatida>(), proximasBatidas(listOf(b(seg, INICIO, "08:00"), b(seg, FIM, "12:00"))))
    }

    // trabalhadoAoVivoMin

    @Test fun trabalhadoAoVivo_somaIntervaloAberto() {
        val agora = seg.atTime(10, 30)
        assertEquals(0, trabalhadoAoVivoMin(emptyList(), agora))
        assertEquals(150, trabalhadoAoVivoMin(jornada(seg, "08:00"), agora))
        assertEquals(240, trabalhadoAoVivoMin(jornada(seg, "08:00", "12:00"), seg.atTime(12, 40)))
        assertEquals(270, trabalhadoAoVivoMin(jornada(seg, "08:00", "12:00", "13:00"), seg.atTime(13, 30)))
        assertEquals(480, trabalhadoAoVivoMin(jornada(seg, "08:00", "12:00", "13:00", "17:00"), seg.atTime(20, 0)))
    }

    // periodo

    @Test fun periodo_ultimos30() {
        assertEquals(Periodo(qua.minusDays(29), qua), periodo(ConfigApp(), qua))
    }

    private fun custom(ini: Int, fim: Int) = ConfigApp(PeriodoModo.CUSTOM, ini, fim)
    private fun d(y: Int, m: Int, dd: Int) = LocalDate.of(y, m, dd)

    @Test fun periodo_custom_inicioNoMesAtual() {
        assertEquals(Periodo(d(2026, 11, 21), d(2026, 12, 20)), periodo(custom(21, 20), d(2026, 11, 25)))
    }

    @Test fun periodo_custom_inicioAindaNaoChegou_usaMesAnterior() {
        assertEquals(Periodo(d(2026, 10, 21), d(2026, 11, 20)), periodo(custom(21, 20), d(2026, 11, 10)))
    }

    @Test fun periodo_custom_viradaDeAno() {
        assertEquals(Periodo(d(2025, 12, 21), d(2026, 1, 20)), periodo(custom(21, 20), d(2026, 1, 5)))
    }

    @Test fun periodo_custom_mesmoMes() {
        assertEquals(Periodo(d(2026, 11, 1), d(2026, 11, 30)), periodo(custom(1, 31), d(2026, 11, 25)))
    }

    @Test fun periodo_custom_dia31EmFevereiro() {
        assertEquals(Periodo(d(2027, 2, 1), d(2027, 2, 28)), periodo(custom(1, 31), d(2027, 2, 10)))
        assertEquals(Periodo(d(2027, 1, 31), d(2027, 2, 28)), periodo(custom(31, 30), d(2027, 2, 10)))
        assertEquals(Periodo(d(2027, 2, 28), d(2027, 3, 30)), periodo(custom(31, 30), d(2027, 2, 28)))
    }

    // resumoPeriodo

    @Test fun resumoPeriodo_somaDiasSaldoEViolacoes() {
        val d = dados(jornada(seg, "08:00", "12:00", "12:30", "16:30") + jornada(ter, "08:00", "12:00"))
        val r = resumoPeriodo(resumos(Periodo(dom, qua), qua, d))
        assertEquals(ResumoPeriodo(diasTrabalhados = 2, saldoMin = -240, violacoes = 1), r)
    }

    // avisos

    @Test fun avisos_tiposMinutosEOrdem() {
        val bs = jornada(seg, "08:00", "12:00", "14:30", "18:30") + // almoço 150, saldo 0
            // ter: dia útil sem batida → falta automática 480
            listOf(b(qua, INICIO, "08:00"))                        // hoje sem FIM: nada
        val lidos = setOf(AvisoLido(TipoAviso.ALMOCO_ACIMA, seg))
        val av = avisos(qua, dados(bs, lidos = lidos))
        assertEquals(
            listOf(
                Aviso(TipoAviso.HORA_FALTA, ter, 480, false),
                Aviso(TipoAviso.ALMOCO_ACIMA, seg, 150, true),
            ),
            av,
        )
    }

    @Test fun avisos_naoLidosPrimeiroDepoisDataDesc() {
        val bs = inicioFim(seg, "08:00", "12:00") + inicioFim(ter, "08:00", "12:00")
        val av = avisos(qua, dados(bs, lidos = setOf(AvisoLido(TipoAviso.HORA_FALTA, ter))))
        assertEquals(listOf(seg to false, ter to true), av.map { it.dataJornada to it.lido })
    }

    @Test fun avisos_naoLidosEmDataDecrescente() {
        val bs = inicioFim(seg, "08:00", "12:00") + inicioFim(ter, "08:00", "12:00")
        assertEquals(listOf(ter, seg), avisos(qua, dados(bs)).map { it.dataJornada })
    }

    // D34 e D35

    @Test fun regraAnterior_valeAteODiaGuardado_depoisValeAAtual() {
        val curta = RegraEscala(EscalaDia(DayOfWeek.MONDAY, 360, false), seg.minusDays(7), 0)
        val folga = RegraEscala(EscalaDia(DayOfWeek.MONDAY, 480, true), seg, 0)
        val bs = listOf(seg.minusDays(7), seg, seg.plusDays(7)).flatMap { inicioFim(it, "08:00", "14:00") }
        val d = dados(bs, anterior = listOf(folga, curta)) // fora de ordem de propósito
        val hoje = seg.plusDays(9)
        assertEquals(listOf(360, 0, 480), listOf(seg.minusDays(7), seg, seg.plusDays(7)).map { dia(it, hoje, d).metaMin })
        assertEquals(listOf(0, 360, -120), listOf(seg.minusDays(7), seg, seg.plusDays(7)).map { dia(it, hoje, d).saldoMin })
        assertEquals(EstadoDia.FOLGA, dia(seg, hoje, d).estado)
    }

    @Test fun tolerancia_ateOLimiteZera_acimaContaInteiro_semBatidaEFaltaCheia() {
        val cfg = ConfigApp(toleranciaMin = 10)
        fun saldo(f: String) = dia(ter, qua, dados(inicioFim(ter, "08:00", f), config = cfg)).saldoMin
        assertEquals(listOf(0, 0, 11, -11), listOf("16:10", "15:50", "16:11", "15:49").map(::saldo))
        assertEquals(EstadoDia.ZERO, dia(ter, qua, dados(inicioFim(ter, "08:00", "15:50"), config = cfg)).estado)
        val curta = listOf(EscalaDia(DayOfWeek.TUESDAY, 5, false))
        assertEquals(-5, dia(ter, qua, dados(inicioFim(seg, "08:00", "16:00"), esc = curta, config = cfg)).saldoMin)
    }

    @Test fun avisos_semFinalizarEExtra() {
        val bs = jornada(seg, "06:00", "12:00", "13:00") + jornada(ter, "06:00", "12:00", "13:00", "19:00")
        val av = avisos(qua, dados(bs))
        assertTrue(Aviso(TipoAviso.SEM_FINALIZAR, seg, 0, false) in av)
        assertTrue(Aviso(TipoAviso.EXTRA_ACIMA, ter, 240, false) in av)
        assertFalse(av.any { it.tipo == TipoAviso.HORA_FALTA && it.dataJornada == seg })
    }

    @Test fun avisos_somemAposCorrecao() {
        val antes = jornada(ter, "08:00", "12:00", "13:00")
        val lidos = setOf(AvisoLido(TipoAviso.SEM_FINALIZAR, ter))
        assertTrue(Aviso(TipoAviso.SEM_FINALIZAR, ter, 0, true) in avisos(qua, dados(antes, lidos = lidos)))
        val depois = antes + b(ter, FIM, "17:00")
        assertEquals(emptyList<Aviso>(), avisos(qua, dados(depois, lidos = lidos)))
    }

    @Test fun avisos_hojeComFimAbaixoDaMeta_horaFalta() {
        val av = avisos(qua, dados(inicioFim(qua, "08:00", "12:00")))
        assertEquals(listOf(Aviso(TipoAviso.HORA_FALTA, qua, 240, false)), av)
    }

    @Test fun avisos_soDentroDoPeriodoAteHoje() {
        val config = custom(24, 23) // 24/11 até 23/12
        val bs = inicioFim(seg, "08:00", "12:00") + inicioFim(ter, "08:00", "12:00")
        val av = avisos(qua, dados(bs, config = config))
        assertEquals(listOf(ter), av.map { it.dataJornada })
    }

    // feriados (D37)

    @Test fun feriadosNacionais_sextaFeiraSantaSegueAPascoa() {
        // Páscoa: 31/03/2024, 20/04/2025, 05/04/2026, 28/03/2027 e 25/04/2038
        assertEquals(
            listOf(d(2024, 3, 29), d(2025, 4, 18), d(2026, 4, 3), d(2027, 3, 26), d(2038, 4, 23)),
            listOf(2024, 2025, 2026, 2027, 2038).map { a -> feriadosNacionais(a).single { it.nome == "Sexta-feira Santa" }.data },
        )
    }

    @Test fun feriadosNacionais_listaCompletaEmOrdem() {
        assertEquals(
            listOf(
                Feriado(d(2026, 1, 1), "Confraternização Universal"),
                Feriado(d(2026, 4, 3), "Sexta-feira Santa"),
                Feriado(d(2026, 4, 21), "Tiradentes"),
                Feriado(d(2026, 5, 1), "Dia do Trabalho"),
                Feriado(d(2026, 9, 7), "Independência do Brasil"),
                Feriado(d(2026, 10, 12), "Nossa Senhora Aparecida"),
                Feriado(d(2026, 11, 2), "Finados"),
                Feriado(d(2026, 11, 15), "Proclamação da República"),
                Feriado(d(2026, 11, 20), "Dia Nacional de Zumbi e da Consciência Negra"),
                Feriado(d(2026, 12, 25), "Natal"),
            ),
            feriadosNacionais(2026),
        )
        assertEquals(listOf("Tiradentes", "Sexta-feira Santa"), feriadosNacionais(2038).map { it.nome }.slice(1..2))
    }

    @Test fun nacionaisQueFaltam_deHojeAoFimDoAnoSeguinte_semRepetirData() {
        val hoje = d(2026, 11, 20)
        val meu = Feriado(d(2026, 12, 25), "Natal em família")
        val faltam = nacionaisQueFaltam(hoje, dados(feriados = listOf(meu)))
        assertEquals(listOf(d(2026, 11, 20), d(2027, 1, 1)), faltam.take(2).map { it.data })
        assertEquals(d(2027, 12, 25), faltam.last().data)
        assertEquals(11, faltam.size)
        assertEquals(emptyList<Feriado>(), nacionaisQueFaltam(hoje, dados(feriados = faltam + meu)))
    }

    @Test fun nacionaisQueFaltam_jornadaDeHojeEncerradaComecaAmanha() {
        val hoje = d(2026, 11, 20)
        fun primeiro(batidas: List<Batida>) = nacionaisQueFaltam(hoje, dados(batidas)).first().data
        assertEquals(hoje, primeiro(listOf(b(hoje, INICIO, "08:00"))))
        assertEquals(d(2026, 12, 25), primeiro(inicioFim(hoje, "08:00", "17:00")))
    }

    @Test fun situacao_hojeSemBatidaDizFolgaOuFeriado_comBatidaSegueHoje() {
        val feriados = listOf(Feriado(ter, "Local"))
        fun situacao(hoje: LocalDate, batidas: List<Batida> = emptyList()) =
            resumos(Periodo(hoje, hoje), hoje, dados(batidas, feriados = feriados)).single().let { Triple(it.estado, it.situacao, it.saldoMin) }
        assertEquals(Triple(EstadoDia.HOJE, EstadoDia.FERIADO, 0), situacao(ter))
        assertEquals(Triple(EstadoDia.HOJE, EstadoDia.FOLGA, 0), situacao(dom))
        assertEquals(Triple(EstadoDia.HOJE, EstadoDia.HOJE, 0), situacao(seg))
        assertEquals(Triple(EstadoDia.HOJE, EstadoDia.HOJE, 0), situacao(ter, listOf(b(ter, INICIO, "08:00"))))
        assertTrue(";feriado;\r\nTotal" in relatorioCsv(Periodo(ter, ter), ter, dados(feriados = feriados)))
    }

    @Test fun situacao_hojeSemBatidaAbonadoDizAbono_folgaEFeriadoVencem() {
        val abonos = listOf(dom, seg, ter).map { Abono(it, "x") }
        fun situacao(hoje: LocalDate, batidas: List<Batida> = emptyList()) =
            dia(hoje, hoje, dados(batidas, abonos, feriados = listOf(Feriado(ter, "Local")))).situacao
        assertEquals(listOf(EstadoDia.FOLGA, EstadoDia.ABONO, EstadoDia.FERIADO), listOf(dom, seg, ter).map { situacao(it) })
        assertEquals(EstadoDia.HOJE, situacao(seg, listOf(b(seg, INICIO, "08:00"))))
        assertTrue(";abonado;x\r\nTotal" in relatorioCsv(Periodo(seg, seg), seg, dados(abonos = abonos)))
    }

    @Test fun feriado_metaZeroSemFalta_trabalhadoEExtra() {
        val d = dados(inicioFim(seg, "08:00", "16:00"), feriados = listOf(Feriado(seg, "Local"), Feriado(ter, "Local"), Feriado(qua, "Local")))
        val (comBatida, semBatida, hoje) = resumos(Periodo(seg, qua), qua, d)
        assertEquals(listOf(EstadoDia.FERIADO, EstadoDia.FERIADO, EstadoDia.HOJE), listOf(comBatida, semBatida, hoje).map { it.estado })
        assertEquals(listOf(0, 0, 0), listOf(comBatida, semBatida, hoje).map { it.metaMin })
        assertEquals(listOf(480, 0, 0), listOf(comBatida, semBatida, hoje).map { it.saldoMin })
        assertEquals(listOf(TipoAviso.EXTRA_ACIMA), avisos(qua, d).map { it.tipo }) // nenhuma falta
    }

    @Test fun feriado_comAbonoSegueFeriado_emFolgaSegueFolga() {
        val d = dados(
            inicioFim(sab, "08:00", "09:00") + inicioFim(seg, "08:00", "10:00"),
            abonos = listOf(Abono(seg, "x"), Abono(ter, "x")),
            feriados = listOf(dom, seg, ter).map { Feriado(it, "Local") },
        )
        val dias = resumos(Periodo(dom, ter), qua, d)
        assertEquals(listOf(EstadoDia.FOLGA, EstadoDia.FERIADO, EstadoDia.FERIADO), dias.map { it.estado })
        assertEquals(listOf(0, 120, 0), dias.map { it.saldoMin })
    }

    @Test fun feriado_naoContaComoInicioDeUso() {
        val d = dados(inicioFim(ter, "08:00", "16:00"), feriados = listOf(Feriado(sab, "Local"), Feriado(seg, "Local")))
        assertEquals(EstadoDia.ANTES_DO_USO, dia(seg, qua, d).estado)
        assertEquals(EstadoDia.HOJE, dia(qua, qua, dados(feriados = listOf(Feriado(seg, "Local")))).estado)
        assertEquals(EstadoDia.ANTES_DO_USO, dia(ter, qua, dados(feriados = listOf(Feriado(seg, "Local")))).estado)
    }

    @Test fun relatorioCsv_feriadoNaSituacao() {
        val d = dados(inicioFim(seg, "08:00", "09:00"), feriados = listOf(Feriado(seg, "Local"), Feriado(ter, "Local")))
        assertEquals(
            "$cabecalho\r\n23/11/2026;Segunda-feira;08:00;;;09:00;1:00;0:00;1:00;feriado;\r\n" +
                "24/11/2026;Terça-feira;;;;;0:00;0:00;0:00;feriado;\r\nTotal;;;;;;1:00;;1:00;;\r\n",
            relatorioCsv(Periodo(seg, ter), qua, d),
        )
    }

    // jornada que passa da meia-noite (D38)

    private fun noite(dia: LocalDate, tipo: TipoBatida, hhmm: String) = b(dia, tipo, hhmm).let { it.copy(horario = it.horario.plusDays(1)) }
    private fun na(dia: LocalDate, tipo: TipoBatida, hhmm: String, outras: List<Batida>) = horarioNaJornada(dia, tipo, LocalTime.parse(hhmm), outras)

    @Test fun jornadaAtual_viradaComJornadaAberta_segueOntemAteCompletar16h() {
        val bs = listOf(b(seg, INICIO, "22:00"))
        assertEquals(seg, jornadaAtual(seg.atTime(23, 59, 59), bs))
        assertEquals(seg, jornadaAtual(ter.atStartOfDay(), bs))
        assertEquals(seg, jornadaAtual(ter.atTime(6, 0), bs + noite(seg, SAIDA_ALMOCO, "02:00") + noite(seg, RETORNO, "03:00")))
        assertEquals(seg, jornadaAtual(ter.atTime(13, 59, 59), bs))
        assertEquals(ter, jornadaAtual(ter.atTime(14, 0), bs)) // 16 h exatas
    }

    @Test fun jornadaAtual_ontemEsquecidoFinalizadoOuHojeIniciado_eHoje() {
        val aberta = b(seg, INICIO, "18:00")
        val cedo = ter.atTime(7, 0)
        assertEquals(ter, jornadaAtual(cedo, emptyList()))
        assertEquals(ter, jornadaAtual(cedo, listOf(b(seg, INICIO, "08:00")))) // esquecida há mais de 16 h
        assertEquals(seg, jornadaAtual(cedo, listOf(aberta)))
        assertEquals(ter, jornadaAtual(cedo, listOf(aberta, noite(seg, FIM, "02:00"))))
        assertEquals(ter, jornadaAtual(cedo, listOf(aberta, b(ter, INICIO, "07:00")))) // "Iniciar novo dia"
        assertEquals(qua, jornadaAtual(qua.atTime(7, 0), listOf(aberta)))
    }

    @Test fun jornadaNoturna_naoViraFaltaNemSemFinalizarNaVirada() {
        val agora = ter.atTime(1, 0)
        val aberta = listOf(b(seg, INICIO, "22:00"))
        val d = dados(aberta)
        val hoje = jornadaAtual(agora, aberta)
        assertEquals(Triple(EstadoDia.HOJE, 0, false), dia(seg, hoje, d).let { Triple(it.estado, it.saldoMin, it.semFinalizar) })
        assertEquals(EstadoDia.FUTURO, dia(ter, hoje, d).estado)
        assertEquals(emptyList<Aviso>(), avisos(hoje, d))
        assertEquals(180, trabalhadoAoVivoMin(aberta, agora))

        val semIntervalo = aberta + noite(seg, FIM, "06:00")
        assertEquals(0, dia(seg, ter, dados(semIntervalo)).saldoMin)
        val comIntervalo = aberta + noite(seg, SAIDA_ALMOCO, "02:00") + noite(seg, RETORNO, "03:00") + noite(seg, FIM, "06:00")
        assertTrue(sequenciaValida(comIntervalo))
        assertEquals(420, dia(seg, ter, dados(comIntervalo)).trabalhadoMin)
    }

    @Test fun horarioNaJornada_horaMenorOuIgualAAnteriorValeParaODiaSeguinte() {
        val i = b(seg, INICIO, "22:00")
        val s = noite(seg, SAIDA_ALMOCO, "02:00")
        assertEquals(seg.atTime(8, 0), na(seg, INICIO, "08:00", emptyList()))
        assertEquals(seg.atTime(23, 30), na(seg, SAIDA_ALMOCO, "23:30", listOf(i)))
        assertEquals(ter.atTime(2, 0), na(seg, SAIDA_ALMOCO, "02:00", listOf(i)))
        assertEquals(ter.atTime(22, 0), na(seg, SAIDA_ALMOCO, "22:00", listOf(i)))
        assertEquals(ter.atTime(3, 0), na(seg, RETORNO, "03:00", listOf(i, s)))
        assertEquals(listOf(false, true), listOf(i, s).map { it.diaSeguinte })
    }

    @Test fun horarioNaJornada_correcaoCruzaEDeixaDeCruzarAMeiaNoite() {
        val i = b(seg, INICIO, "18:00")
        val f = b(seg, FIM, "23:00")
        fun corrigida(hhmm: String) = f.copy(horario = na(seg, FIM, hhmm, listOf(i)))
        assertEquals(ter.atTime(1, 0), corrigida("01:00").horario)
        assertEquals(seg.atTime(23, 30), corrigida("23:30").horario)
        assertNull(erroAoLancar(corrigida("01:00"), listOf(i, f)))
    }

    /** Lança em [dia] a hora digitada, sobre as batidas já gravadas. */
    private fun lancar(dia: LocalDate, tipo: TipoBatida, hhmm: String, bs: List<Batida>) =
        erroAoLancar(b(dia, tipo, hhmm).copy(horario = na(dia, tipo, hhmm, bs.filter { it.dataJornada == dia })), bs)

    @Test fun erroAoLancar_cruzandoAMeiaNoiteAte16hInclusive_sequenciaValidaNaoMuda() {
        fun fim(inicio: String, hhmm: String) = lancar(seg, FIM, hhmm, listOf(b(seg, INICIO, inicio)))
        assertNull(fim("14:00", "06:00"))
        assertEquals(ERRO_LIMITE, fim("14:00", "06:01"))
        assertEquals(ERRO_LIMITE, fim("08:00", "07:00")) // erro de digitação
        assertEquals(ERRO_LIMITE, fim("08:00", "08:00"))
        assertTrue(sequenciaValida(listOf(b(seg, INICIO, "08:00"), noite(seg, FIM, "07:00")))) // dado já gravado continua válido
    }

    @Test fun erroAoLancar_jornadaNaMesmaDataNaoTemLimiteDeHoras() {
        val i = b(seg, INICIO, "05:00")
        val f = b(seg, FIM, "22:00")
        assertNull(lancar(seg, FIM, "22:00", listOf(i)))
        assertNull(erroAoLancar(f.copy(horario = seg.atTime(23, 59)), listOf(i, f)))
        assertNull(erroAoLancar(i.copy(horario = seg.atStartOfDay()), listOf(i, f)))
    }

    @Test fun erroAoLancar_naoEntraNaJornadaDoDiaSeguinte() {
        val bs = listOf(b(seg, INICIO, "17:00")) + inicioFim(ter, "08:00", "16:00")
        assertEquals(ERRO_VIZINHA, lancar(seg, FIM, "08:30", bs))
        assertNull(lancar(seg, FIM, "08:00", bs)) // horários iguais são aceitos
        assertNull(lancar(seg, FIM, "08:30", bs.take(1)))
        assertEquals(ERRO_LIMITE, lancar(seg, FIM, "09:30", bs))
    }

    @Test fun erroAoLancar_inicioNaoEntraNaJornadaDoDiaAnterior() {
        val ontem = listOf(b(seg, INICIO, "18:00"), noite(seg, FIM, "02:00"))
        val (i, f) = inicioFim(ter, "08:00", "16:00")
        assertEquals(ERRO_VIZINHA, lancar(ter, INICIO, "01:59", ontem))
        assertNull(lancar(ter, INICIO, "02:00", ontem))
        assertEquals(ERRO_VIZINHA, erroAoLancar(i.copy(horario = ter.atTime(1, 0)), ontem + i + f))
        // já gravadas uma sobre a outra: dá para corrigir o fim de hoje sem mexer em ontem
        val cedo = b(ter, INICIO, "01:00")
        assertNull(erroAoLancar(f.copy(horario = ter.atTime(15, 0)), ontem + cedo + f))
    }

    @Test fun erroAoLancar_jornadasJaSobrepostas_temConsertoPelosDoisLados() {
        val r = noite(seg, RETORNO, "08:10")
        val f = noite(seg, FIM, "08:30")
        val i2 = b(ter, INICIO, "08:00")
        val s2 = b(ter, SAIDA_ALMOCO, "08:20")
        val bs = listOf(b(seg, INICIO, "17:00"), b(seg, SAIDA_ALMOCO, "20:00"), r, f, i2, s2)
        fun com(novo: Batida) = bs.map { if (it.id == novo.id) novo else it }

        // por segunda: retorno e depois fim
        val r21 = r.copy(horario = seg.atTime(21, 0))
        assertNull(erroAoLancar(r21, bs))
        assertNull(erroAoLancar(f.copy(horario = seg.atTime(23, 0)), com(r21)))
        assertEquals(ERRO_VIZINHA, erroAoLancar(r.copy(horario = ter.atTime(8, 5)), bs)) // a própria batida ainda invade

        // por terça: intervalo e depois início
        val s9 = s2.copy(horario = ter.atTime(9, 0))
        assertNull(erroAoLancar(s9, bs))
        assertNull(erroAoLancar(i2.copy(horario = ter.atTime(8, 30)), com(s9)))
        assertEquals(ERRO_VIZINHA, erroAoLancar(i2.copy(horario = ter.atTime(8, 29)), com(s9)))
    }

    /** União de dois aparelhos: 18 h gravadas. O limite conta até a batida corrigida; só ao corrigir o início, até a última. */
    @Test fun erroAoLancar_jornadaJaComMaisDe16h_temConserto() {
        val i = b(seg, INICIO, "08:00")
        val s = b(seg, SAIDA_ALMOCO, "09:30")
        val r = noite(seg, RETORNO, "01:00")
        val f = noite(seg, FIM, "02:00")
        val bs = listOf(i, s, r, f)
        assertEquals(ERRO_LIMITE, erroAoLancar(r.copy(horario = ter.atTime(0, 30)), bs))
        assertEquals(ERRO_LIMITE, erroAoLancar(f.copy(horario = ter.atTime(1, 30)), bs))
        assertNull(erroAoLancar(s.copy(horario = seg.atTime(12, 0)), bs))
        val r13 = r.copy(horario = seg.atTime(13, 0))
        assertNull(erroAoLancar(r13, bs))
        assertNull(erroAoLancar(f.copy(horario = seg.atTime(18, 0)), listOf(i, s, r13, f)))
        assertEquals(ERRO_LIMITE, erroAoLancar(i.copy(horario = seg.atTime(9, 0)), bs)) // ainda 17 h
        val s13 = s.copy(horario = seg.atTime(13, 0))
        assertNull(erroAoLancar(s13, bs))
        assertNull(erroAoLancar(i.copy(horario = seg.atTime(10, 0)), listOf(i, s13, r, f)))
    }

    @Test fun corrigirInicio_naoMexeNasSeguintes_combinacaoInvalidaRecusada() {
        val resto = listOf(noite(seg, SAIDA_ALMOCO, "02:00"), noite(seg, RETORNO, "03:00"), noite(seg, FIM, "06:00"))
        assertEquals(listOf(null, null, null, ERRO_LIMITE, ERRO_LIMITE), listOf("21:00", "23:30", "14:00", "13:59", "01:00").map { lancar(seg, INICIO, it, resto) })
        assertEquals(ERRO_ORDEM, lancar(seg, INICIO, "22:00", jornada(seg, "08:00", "12:00", "13:00", "17:00").drop(1)))
    }

    @Test fun relatorioCsv_batidaNoDiaSeguinteMarcaMaisUm() {
        val d = dados(listOf(b(seg, INICIO, "22:00"), noite(seg, SAIDA_ALMOCO, "02:00"), noite(seg, RETORNO, "03:00"), noite(seg, FIM, "07:00")))
        assertEquals(
            "$cabecalho\r\n23/11/2026;Segunda-feira;22:00;02:00 (+1);03:00 (+1);07:00 (+1);8:00;8:00;0:00;dia trabalhado;\r\nTotal;;;;;;8:00;;0:00;;\r\n",
            relatorioCsv(Periodo(seg, seg), ter, d),
        )
    }

    // relatório do mês (D36)

    private val cabecalho = "\uFEFFData;Dia;Início;Saída almoço;Retorno;Fim;Trabalhado;Meta;Saldo;Situação;Motivo do abono"

    @Test fun relatorioCsv_diasVariados_textoExato() {
        val sex = LocalDate.of(2026, 11, 27)
        val sabado = LocalDate.of(2026, 11, 28)
        val hoje = LocalDate.of(2026, 11, 30)
        val d = dados(
            jornada(seg, "08:00", "12:00", "13:00", "17:00") +
                inicioFim(ter, "08:00", "17:00") +
                jornada(sex, "08:00", "12:00", "13:00") +
                inicioFim(sabado, "08:00", "11:00") +
                b(hoje, INICIO, "08:00"),
            abonos = listOf(Abono(LocalDate.of(2026, 11, 26), "=1+1; \"atestado\"")),
        )
        // começa antes do uso e termina depois de hoje: as duas pontas ficam fora
        assertEquals(
            listOf(
                cabecalho,
                "23/11/2026;Segunda-feira;08:00;12:00;13:00;17:00;8:00;8:00;0:00;dia trabalhado;",
                "24/11/2026;Terça-feira;08:00;;;17:00;9:00;8:00;1:00;hora extra;",
                "25/11/2026;Quarta-feira;;;;;0:00;8:00;-8:00;sem lançamento;",
                "26/11/2026;Quinta-feira;;;;;0:00;8:00;0:00;abonado;\"'=1+1; \"\"atestado\"\"\"",
                "27/11/2026;Sexta-feira;08:00;12:00;13:00;;4:00;8:00;-4:00;sem finalizar;",
                "28/11/2026;Sábado;08:00;;;11:00;3:00;4:00;-1:00;hora falta;",
                "29/11/2026;Domingo;;;;;0:00;0:00;0:00;folga;",
                "30/11/2026;Segunda-feira;08:00;;;;0:00;8:00;0:00;hoje;",
                "Total;;;;;;24:00;;-12:00;;",
                "",
            ).joinToString("\r\n"),
            relatorioCsv(Periodo(LocalDate.of(2026, 11, 20), LocalDate.of(2026, 12, 5)), hoje, d),
        )
    }

    @Test fun relatorioCsv_motivo_formulaGanhaApostrofoEAspasRfc4180() {
        fun csvDe(motivo: String) = relatorioCsv(Periodo(seg, seg), ter, dados(abonos = listOf(Abono(seg, motivo))))
            .substringAfter(";abonado;").substringBefore("\r\nTotal;")
        assertEquals(
            listOf("'=a", "'+a", "'-a", "'@a", "'\ta", "\"'\ra\"", "a=b", "\"a\nb\"", "\"diz \"\"oi\"\"\"", "\"x;y\""),
            listOf("=a", "+a", "-a", "@a", "\ta", "\ra", "a=b", "a\nb", "diz \"oi\"", "x;y").map(::csvDe),
        )
    }

    @Test fun relatorioCsv_periodoSemDias_soCabecalhoETotal() {
        val d = dados(jornada(ter, "08:00", "12:00", "13:00", "17:00"))
        assertEquals("$cabecalho\r\nTotal;;;;;;0:00;;0:00;;\r\n", relatorioCsv(Periodo(dom, seg), qua, d))
    }
}
