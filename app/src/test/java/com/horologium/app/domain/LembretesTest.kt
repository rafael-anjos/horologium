package com.horologium.app.domain

import com.horologium.app.domain.TipoBatida.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class LembretesTest {
    private val sex = LocalDate.of(2026, 11, 20)
    private val sab = sex.plusDays(1)
    private val seg = sex.plusDays(3)
    private val ter = seg.plusDays(1)
    private val qua = seg.plusDays(2)

    private val escala = DayOfWeek.entries.map { EscalaDia(it, if (it == DayOfWeek.SATURDAY) 240 else 480, it == DayOfWeek.SUNDAY) }
    private val todos = PrefsLembretes(inicio = true, retorno = true, fim = true)
    private val soInicio = PrefsLembretes(inicio = true)
    private val soRetorno = PrefsLembretes(retorno = true)
    private val soFim = PrefsLembretes(fim = true)

    private fun dados(batidas: List<Batida> = emptyList(), abonos: List<LocalDate> = emptyList(), feriados: List<LocalDate> = emptyList(), escala: List<EscalaDia> = this.escala) =
        Dados(escala, batidas, abonos.map { Abono(it, "x") }, emptyList(), emptySet(), ConfigApp(), feriados = feriados.map { Feriado(it, "x") })

    /** Jornada de [dia], na ordem início, intervalo, retorno e fim. */
    private fun jornada(dia: LocalDate, vararg horas: LocalDateTime) =
        horas.zip(listOf(INICIO, SAIDA_ALMOCO, RETORNO, FIM)) { h, t -> Batida("$dia$t", dia, t, h) }

    private fun inicio(quando: LocalDateTime) = Lembrete(TipoLembrete.INICIO, quando)
    private fun retorno(quando: LocalDateTime) = Lembrete(TipoLembrete.RETORNO, quando)
    private fun fim(quando: LocalDateTime) = Lembrete(TipoLembrete.FIM, quando)

    @Test fun tudoDesligado_semLembrete() {
        assertNull(proximoLembrete(seg.atTime(7, 0), dados(), PrefsLembretes()))
        assertNull(proximoLembrete(seg.atTime(9, 0), dados(jornada(seg, seg.atTime(8, 0))), PrefsLembretes()))
        assertEquals(PrefsLembretes(false, false, false, LocalTime.of(8, 0), 60), PrefsLembretes()) // padrões
    }

    // início

    @Test fun inicio_hojeSeOHorarioNaoPassou_senaoNoProximoDiaComMeta() {
        assertEquals(inicio(seg.atTime(8, 0)), proximoLembrete(seg.atTime(7, 59, 59), dados(), soInicio))
        assertEquals(inicio(ter.atTime(8, 0)), proximoLembrete(seg.atTime(8, 0), dados(), soInicio)) // sempre depois de agora
        assertEquals(inicio(seg.atTime(6, 30)), proximoLembrete(sab.atTime(7, 0), dados(), soInicio.copy(horaInicio = LocalTime.of(6, 30)))) // domingo é folga
    }

    @Test fun inicio_pulaFolgaFeriadoAbonoEDiaSemMeta() {
        val semMetaNaQuarta = escala.map { if (it.diaSemana == DayOfWeek.WEDNESDAY) it.copy(minutosMin = 0) else it }
        val d = dados(abonos = listOf(seg), feriados = listOf(ter), escala = semMetaNaQuarta)
        assertEquals(inicio(qua.plusDays(1).atTime(8, 0)), proximoLembrete(sab.atTime(9, 0), d, soInicio))
    }

    @Test fun inicio_jaBatido_ficaParaOProximoDia() {
        assertEquals(inicio(ter.atTime(8, 0)), proximoLembrete(seg.atTime(7, 30), dados(jornada(seg, seg.atTime(7, 10))), soInicio))
        val encerrada = jornada(seg, seg.atTime(5, 0), seg.atTime(6, 0), seg.atTime(6, 10), seg.atTime(7, 0))
        assertEquals(inicio(ter.atTime(8, 0)), proximoLembrete(seg.atTime(7, 30), dados(encerrada), soInicio))
    }

    @Test fun inicio_procuraAte366DiasAFrente() {
        val soUmDia = { dia: LocalDate -> dados(feriados = (0L..800L).map(seg::plusDays) - dia, escala = escala.map { it.copy(folga = false) }) }
        assertEquals(inicio(seg.plusDays(366).atTime(8, 0)), proximoLembrete(seg.atTime(9, 0), soUmDia(seg.plusDays(366)), soInicio))
        assertNull(proximoLembrete(seg.atTime(9, 0), soUmDia(seg.plusDays(367)), soInicio))
        assertNull(proximoLembrete(seg.atTime(9, 0), dados(escala = escala.map { it.copy(folga = true) }), soInicio))
    }

    @Test fun inicio_comJornadaDeOntemEmAndamento_naoLembraNoMeioDela() {
        val aberta = jornada(seg, seg.atTime(22, 0))
        // às 08:00 de terça a jornada de segunda ainda está aberta (10 h)
        assertEquals(inicio(qua.atTime(8, 0)), proximoLembrete(ter.atTime(1, 0), dados(aberta), soInicio))
        // encerrada às 06:00, terça volta a valer
        assertEquals(inicio(ter.atTime(8, 0)), proximoLembrete(ter.atTime(6, 1), dados(aberta + Batida("f", seg, FIM, ter.atTime(6, 0))), soInicio))
        // às 14:00 completa 16 h: 13:59 ainda é a jornada de ontem, 14:00 já é dia novo
        assertEquals(inicio(qua.atTime(13, 59)), proximoLembrete(ter.atTime(1, 0), dados(aberta), soInicio.copy(horaInicio = LocalTime.of(13, 59))))
        assertEquals(inicio(ter.atTime(14, 0)), proximoLembrete(ter.atTime(1, 0), dados(aberta), soInicio.copy(horaInicio = LocalTime.of(14, 0))))
    }

    @Test fun inicio_jornadaEsquecidaAbertaOntem_naoTiraOLembreteDeHoje() {
        assertEquals(inicio(ter.atTime(8, 0)), proximoLembrete(seg.atTime(20, 0), dados(jornada(seg, seg.atTime(8, 0))), soInicio))
    }

    // retorno

    @Test fun retorno_aDuracaoDepoisDaSaida() {
        val d = dados(jornada(seg, seg.atTime(8, 0), seg.atTime(12, 0, 30)))
        assertEquals(retorno(seg.atTime(13, 0, 30)), proximoLembrete(seg.atTime(12, 1), d, soRetorno))
        assertEquals(retorno(seg.atTime(12, 15, 30)), proximoLembrete(seg.atTime(12, 1), d, soRetorno.copy(intervaloMin = 15)))
        assertEquals(retorno(seg.atTime(15, 0, 30)), proximoLembrete(seg.atTime(12, 1), d, soRetorno.copy(intervaloMin = 180)))
        assertNull(proximoLembrete(seg.atTime(13, 0, 30), d, soRetorno)) // já passou
    }

    @Test fun retorno_soComIntervaloAberto() {
        val completa = jornada(seg, seg.atTime(8, 0), seg.atTime(12, 0), seg.atTime(12, 30), seg.atTime(16, 0))
        listOf(0, 1, 3, 4).forEach { assertNull("$it batidas", proximoLembrete(seg.atTime(12, 31), dados(completa.take(it)), soRetorno)) }
    }

    @Test fun retorno_valeEmFolgaENaMadrugada() {
        val dom = sab.plusDays(1)
        assertEquals(retorno(dom.atTime(13, 0)), proximoLembrete(dom.atTime(12, 1), dados(jornada(dom, dom.atTime(8, 0), dom.atTime(12, 0))), soRetorno))
        assertEquals(retorno(ter.atTime(0, 30)), proximoLembrete(seg.atTime(23, 45), dados(jornada(seg, seg.atTime(20, 0), seg.atTime(23, 30))), soRetorno))
        assertEquals(retorno(ter.atTime(3, 0)), proximoLembrete(ter.atTime(2, 1), dados(jornada(seg, seg.atTime(22, 0), ter.atTime(2, 0))), soRetorno))
    }

    // fim

    @Test fun fim_quandoOTrabalhadoAtingeAMeta() {
        val completa = jornada(seg, seg.atTime(8, 0), seg.atTime(12, 0), seg.atTime(13, 30), seg.atTime(17, 0))
        assertEquals(fim(seg.atTime(16, 0)), proximoLembrete(seg.atTime(9, 0), dados(completa.take(1)), soFim))
        assertNull(proximoLembrete(seg.atTime(12, 30), dados(completa.take(2)), soFim)) // no intervalo não conta
        assertEquals(fim(seg.atTime(17, 30)), proximoLembrete(seg.atTime(14, 0), dados(completa.take(3)), soFim))
        assertNull(proximoLembrete(seg.atTime(17, 30), dados(completa.take(3)), soFim)) // sempre depois de agora
        assertNull(proximoLembrete(seg.atTime(17, 0), dados(completa), soFim))
        // o mesmo minuto em que o app passa a mostrar a meta cumprida
        val quebrada = jornada(seg, seg.atTime(8, 0, 40), seg.atTime(12, 0, 10), seg.atTime(13, 0, 20))
        val quando = proximoLembrete(seg.atTime(14, 0), dados(quebrada), soFim)!!.quando
        assertEquals(listOf(479, 480), listOf(quando.minusSeconds(1), quando).map { trabalhadoAoVivoMin(quebrada, it) })
    }

    @Test fun fim_semMetaNaoLembra_eMetaJaCumpridaAntesDoIntervaloTambemNao() {
        val aberta = jornada(seg, seg.atTime(8, 0))
        assertNull(proximoLembrete(seg.atTime(9, 0), dados(aberta, feriados = listOf(seg)), soFim))
        assertNull(proximoLembrete(seg.atTime(9, 0), dados(aberta, escala = escala.map { it.copy(minutosMin = 0) }), soFim))
        assertNull(proximoLembrete(seg.atTime(9, 0), dados(aberta, escala = escala.map { it.copy(folga = true) }), soFim))
        assertNull(proximoLembrete(seg.atTime(18, 0), dados(jornada(seg, seg.atTime(8, 0), seg.atTime(16, 30), seg.atTime(17, 30))), soFim))
    }

    @Test fun fim_jornadaDaMeiaNoiteUsaAMetaDoDiaEmQueComecou() {
        // sábado, meta de 4 h, começa 22:00: completa às 02:00 de domingo, que é folga
        assertEquals(fim(sab.plusDays(1).atTime(2, 0)), proximoLembrete(sab.plusDays(1).atTime(0, 30), dados(jornada(sab, sab.atTime(22, 0))), soFim))
        // retorno às 03:00 da madrugada, 4 h já feitas de 8
        val d = dados(jornada(seg, seg.atTime(22, 0), ter.atTime(2, 0), ter.atTime(3, 0)))
        assertEquals(fim(ter.atTime(7, 0)), proximoLembrete(ter.atTime(3, 1), d, soFim))
    }

    // Depois de 16 h a jornada deixa de estar em andamento (D38): não há mais o que lembrar dela.
    @Test fun retornoEFim_depoisDe16hNaoValem() {
        val d = dados(jornada(seg, seg.atTime(10, 0), ter.atTime(1, 30)))
        assertNull(proximoLembrete(ter.atTime(1, 31), d, soRetorno))
        val longa = dados(jornada(seg, seg.atTime(12, 0), seg.atTime(13, 0), seg.atTime(23, 0)))
        assertNull(proximoLembrete(seg.atTime(23, 30), longa, soFim)) // 7 h restantes acabariam às 06:00, com 18 h
    }

    // todos juntos

    @Test fun oMaisProximoVence_eTipoDesligadoNaoConta() {
        val emIntervalo = dados(jornada(seg, seg.atTime(8, 0), seg.atTime(12, 0)))
        assertEquals(retorno(seg.atTime(13, 0)), proximoLembrete(seg.atTime(12, 10), emIntervalo, todos))
        assertEquals(inicio(ter.atTime(8, 0)), proximoLembrete(seg.atTime(12, 10), emIntervalo, todos.copy(retorno = false)))
        assertEquals(inicio(ter.atTime(8, 0)), proximoLembrete(seg.atTime(13, 0), emIntervalo, todos)) // retorno perdido não volta
        assertEquals(fim(seg.atTime(16, 0)), proximoLembrete(seg.atTime(9, 0), dados(jornada(seg, seg.atTime(8, 0))), todos))
    }

    // o da jornada em andamento, mesmo vencido

    @Test fun daJornada_continuaValendoDepoisDoHorarioAteABatidaOuOFimDaJornada() {
        assertEquals(inicio(seg.atTime(8, 0)), lembreteDaJornada(seg.atTime(23, 59), dados(), todos))
        assertEquals(inicio(ter.atTime(8, 0)), lembreteDaJornada(ter.atTime(0, 0), dados(), todos))
        assertNull(lembreteDaJornada(seg.atTime(9, 30), dados(abonos = listOf(seg)), todos))
        val emIntervalo = jornada(seg, seg.atTime(20, 0), seg.atTime(23, 30))
        assertEquals(retorno(ter.atTime(0, 30)), lembreteDaJornada(ter.atTime(2, 0), dados(emIntervalo), todos))
        assertNull(lembreteDaJornada(ter.atTime(12, 0), dados(emIntervalo), todos)) // 16 h: às 08:00 de terça ainda era a de segunda
        assertEquals(fim(seg.atTime(16, 0)), lembreteDaJornada(seg.atTime(17, 30), dados(jornada(seg, seg.atTime(8, 0))), todos))
        assertNull(lembreteDaJornada(seg.atTime(17, 30), dados(jornada(seg, seg.atTime(8, 0))), soRetorno))
    }

    @Test fun fimDaJornada_eQuandoJornadaAtualMudaDeDia() {
        listOf(emptyList(), jornada(seg, seg.atTime(5, 0)), jornada(seg, seg.atTime(22, 0))).forEach { bs ->
            val fim = fimDaJornada(seg, bs)
            assertEquals(listOf(seg, ter), listOf(fim.minusNanos(1), fim).map { jornadaAtual(it, bs) })
        }
    }
}
