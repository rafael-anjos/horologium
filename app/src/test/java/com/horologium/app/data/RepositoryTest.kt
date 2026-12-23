package com.horologium.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.domain.*
import com.horologium.app.domain.TipoBatida.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
class RepositoryTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .addCallback(AppDatabase.seed).allowMainThreadQueries().build()
    private val repo = HorologiumRepository(db)
    private val dia = LocalDate.of(2026, 11, 23) // segunda
    private fun h(hora: Int, min: Int = 0) = dia.atTime(hora, min)

    @After fun fecha() = db.close()

    private suspend fun fila() = db.dao().fila().map { Triple(it.tabela, it.chave, it.op) }

    @Test fun seedPadrao() = runTest {
        val d = repo.dados.first()
        assertEquals(DayOfWeek.entries.map { EscalaDia(it, if (it == DayOfWeek.SATURDAY) 240 else if (it == DayOfWeek.SUNDAY) 0 else 480, it == DayOfWeek.SUNDAY) },
            d.escala.sortedBy { it.diaSemana })
        assertEquals(setOf(ConfigViolacao(TipoViolacao.ALMOCO_ACIMA, 120), ConfigViolacao(TipoViolacao.ALMOCO_ABAIXO, 60), ConfigViolacao(TipoViolacao.EXTRA_ACIMA, 120)),
            d.violacoes.toSet())
        assertEquals(ConfigApp(), d.config)
        assertTrue(d.batidas.isEmpty() && d.abonos.isEmpty() && d.lidos.isEmpty())
        assertTrue(fila().isEmpty())
    }

    @Test fun baterPontoGravaEEnfileira() = runTest {
        val b = repo.baterPonto(INICIO, h(8))
        assertEquals(Batida(b.id, dia, INICIO, h(8)), b)
        assertEquals(listOf(b), repo.dados.first().batidas)
        assertEquals(listOf(Triple("batida", b.id, OpSync.UPSERT)), fila())
    }

    @Test fun baterPontoForaDaVezLancaSemGravar() = runTest {
        repo.baterPonto(INICIO, h(8))
        val e = assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { repo.baterPonto(RETORNO, h(9)) } }
        assertTrue(e.message!!.isNotBlank())
        assertEquals(1, repo.dados.first().batidas.size)
        assertEquals(1, fila().size)
    }

    @Test fun ordemInvalidaLancaSemGravarNemEnfileirar() = runTest {
        repo.baterPonto(INICIO, h(8))
        repo.baterPonto(SAIDA_ALMOCO, h(12))
        val e = assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { repo.lancarBatida(dia, RETORNO, h(11)) } // retorno antes da saída
        }
        assertEquals(ERRO_ORDEM, e.message)
        assertEquals(listOf(INICIO, SAIDA_ALMOCO), repo.dados.first().batidas.map { it.tipo })
        assertEquals(2, fila().size)
    }

    @Test fun corrigirELancarMarcamEditada() = runTest {
        val i = repo.baterPonto(INICIO, h(8))
        repo.corrigirBatida(i.id, h(7, 30))
        repo.lancarBatida(dia, FIM, h(17))
        val bs = repo.dados.first().batidas.sortedBy { it.horario }
        assertEquals(listOf(Batida(i.id, dia, INICIO, h(7, 30), true)), bs.take(1))
        assertEquals(FIM to true, bs[1].tipo to bs[1].editada)
        assertEquals(36, bs[1].id.length) // UUID
        assertEquals(listOf("batida" to i.id, "batida" to i.id, "batida" to bs[1].id), fila().map { it.first to it.second })
    }

    @Test fun corrigirParaOrdemInvalidaLanca() = runTest {
        val i = repo.baterPonto(INICIO, h(8))
        repo.baterPonto(FIM, h(17))
        assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { repo.corrigirBatida(i.id, h(18)) } }
        assertEquals(h(8), repo.dados.first().batidas.first { it.id == i.id }.horario)
        assertEquals(2, fila().size)
    }

    @Test fun validacaoConsideraSoODia() = runTest {
        val dia2 = dia.plusDays(1)
        repo.baterPonto(INICIO, h(8))
        repo.baterPonto(FIM, h(17))
        repo.baterPonto(INICIO, dia2.atTime(8, 0))
        repo.lancarBatida(dia2, FIM, dia2.atTime(17, 0))
        assertEquals(listOf(dia to INICIO, dia to FIM, dia2 to INICIO, dia2 to FIM),
            repo.dados.first().batidas.map { it.dataJornada to it.tipo })
    }

    @Test fun horariosTruncadosEmSegundos() = runTest {
        val i = repo.baterPonto(INICIO, h(8).plusSeconds(5).plusNanos(123_456_789))
        assertEquals(h(8).plusSeconds(5), i.horario)
        repo.corrigirBatida(i.id, h(7).plusNanos(999_000))
        repo.lancarBatida(dia, FIM, h(17).plusNanos(1))
        assertEquals(listOf(h(7), h(17)), repo.dados.first().batidas.map { it.horario })
    }

    @Test fun excluirQueInvalidaDiaValidoLanca() = runTest {
        val i = repo.baterPonto(INICIO, h(8))
        repo.baterPonto(SAIDA_ALMOCO, h(12))
        val e = assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { repo.excluirBatida(i.id) } }
        assertEquals("Ordem de batidas inválida para este dia", e.message)
        assertEquals(2, repo.dados.first().batidas.size)
        assertEquals(2, fila().size)
    }

    @Test fun excluirEmDiaJaInvalidoPermiteLimparDuplicatas() = runTest {
        listOf("a", "b", "c").forEachIndexed { n, id -> db.dao().upsert(BatidaE(id, dia, INICIO, h(8, n), false)) }
        repo.excluirBatida("a") // resto [I, I] continua inválido
        assertEquals(listOf("b", "c"), repo.dados.first().batidas.map { it.id })
        assertEquals(listOf(Triple("batida", "a", OpSync.DELETE)), fila())
    }

    @Test fun excluirEnfileiraDelete() = runTest {
        val i = repo.baterPonto(INICIO, h(8))
        repo.excluirBatida(i.id)
        assertTrue(repo.dados.first().batidas.isEmpty())
        assertEquals(Triple("batida", i.id, OpSync.DELETE), fila().last())
    }

    @Test fun abonoMotivoEmBrancoLanca() = runTest {
        assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { repo.abonar(dia, "  ") } }
        assertTrue(repo.dados.first().abonos.isEmpty())
        assertTrue(fila().isEmpty())
        repo.abonar(dia, "Atestado")
        repo.removerAbono(dia)
        assertEquals(listOf(Triple("abono", "2026-11-23", OpSync.UPSERT), Triple("abono", "2026-11-23", OpSync.DELETE)), fila())
    }

    @Test fun configsValidamFaixaEEnfileiramChaveNatural() = runTest {
        assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { repo.salvarEscala(EscalaDia(DayOfWeek.MONDAY, 1441, false)) } }
        assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { repo.salvarViolacao(ConfigViolacao(TipoViolacao.EXTRA_ACIMA, -1)) } }
        repo.salvarEscala(EscalaDia(DayOfWeek.MONDAY, 510, false))
        repo.salvarViolacao(ConfigViolacao(TipoViolacao.EXTRA_ACIMA, 90))
        repo.salvarConfig(ConfigApp(tema = Tema.ESCURO))
        repo.marcarLidos(listOf(AvisoLido(TipoAviso.HORA_FALTA, dia)))
        val d = repo.dados.first()
        assertEquals(510, d.escala.first { it.diaSemana == DayOfWeek.MONDAY }.minutosMin)
        assertEquals(90, d.violacoes.first { it.tipo == TipoViolacao.EXTRA_ACIMA }.limiteMin)
        assertEquals(Tema.ESCURO, d.config.tema)
        assertEquals(setOf(AvisoLido(TipoAviso.HORA_FALTA, dia)), d.lidos)
        assertEquals(listOf("escala_dia" to "1", "config_violacao" to "EXTRA_ACIMA", "config_app" to "1", "aviso_lido" to "HORA_FALTA|2026-11-23"),
            fila().map { it.first to it.second })
    }

    /** D34: só a primeira mudança guarda a regra antiga, e sem dia realizado não há o que guardar. */
    @Test fun mudarEscalaOuToleranciaGuardaARegraDosDiasJaRealizados() = runTest {
        repo.salvarEscala(EscalaDia(DayOfWeek.MONDAY, 420, false), agora = h(8))
        assertTrue(repo.dados.first().escalaAnterior.isEmpty()) // conta nova ainda acertando a escala

        repo.lancarBatida(dia, INICIO, h(8)); repo.lancarBatida(dia, FIM, h(15))
        val terca = dia.plusDays(1)
        repo.salvarEscala(EscalaDia(DayOfWeek.MONDAY, 360, false), agora = terca.atTime(8, 0))
        repo.salvarEscala(EscalaDia(DayOfWeek.MONDAY, 330, false), agora = terca.atTime(8, 0))
        val d = repo.dados.first()
        assertEquals(listOf(RegraEscala(EscalaDia(DayOfWeek.MONDAY, 420, false), dia, 0)), d.escalaAnterior)
        assertEquals(0, resumos(Periodo(dia, dia), terca, d).single().saldoMin)
        assertEquals(330, resumos(Periodo(dia.plusDays(7), dia.plusDays(7)), terca, d).single().metaMin)
        assertEquals(1, fila().count { it.first == "escala_anterior" })
        assertTrue(Triple("escala_anterior", "1|$dia", OpSync.UPSERT) in fila())

        repo.salvarConfig(ConfigApp(toleranciaMin = 10), agora = terca.atTime(8, 0))
        assertEquals(7, repo.dados.first().escalaAnterior.size)
        assertTrue(repo.dados.first().escalaAnterior.all { it.toleranciaMin == 0 })
        assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { repo.salvarConfig(ConfigApp(toleranciaMin = 61)) } }
    }

    /** Jornada de hoje já encerrada também é dia realizado. */
    @Test fun mudarEscalaDepoisDoFimNaoMudaHoje() = runTest {
        repo.lancarBatida(dia, INICIO, h(8)); repo.lancarBatida(dia, FIM, h(16))
        repo.salvarEscala(EscalaDia(DayOfWeek.MONDAY, 360, false), agora = h(17))
        assertEquals(0, resumos(Periodo(dia, dia), dia, repo.dados.first()).single().saldoMin)
    }

    // D38

    @Test fun jornadaNoturnaInteiraPeloBotaoFicaNoDiaEmQueComecou() = runTest {
        val dia2 = dia.plusDays(1)
        repo.baterPonto(INICIO, h(22))
        repo.baterPonto(SAIDA_ALMOCO, dia2.atTime(2, 0))
        repo.baterPonto(RETORNO, dia2.atTime(3, 0))
        repo.baterPonto(FIM, dia2.atTime(6, 0))
        assertEquals(List(4) { dia }, repo.dados.first().batidas.map { it.dataJornada })
        assertEquals(dia2, repo.baterPonto(INICIO, dia2.atTime(22, 0)).dataJornada) // a de ontem terminou
    }

    @Test fun iniciarNovoDiaGravaHojeEDesfazerDevolveAJornadaDeOntem() = runTest {
        val dia2 = dia.plusDays(1)
        repo.baterPonto(INICIO, h(18))
        val novo = repo.baterPonto(INICIO, dia2.atTime(8, 0))
        assertEquals(dia2, novo.dataJornada)
        assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { repo.baterPonto(INICIO, dia2.atTime(8, 1)) } }
        repo.excluirBatida(novo.id)
        assertEquals(dia, repo.baterPonto(FIM, dia2.atTime(8, 2)).dataJornada)
    }

    /** O toque recalcula a jornada: tela antiga que ainda oferece "Finalizar" depois das 16 h não grava nada. */
    @Test fun finalizarDepoisDe16hNaoGrava() = runTest {
        repo.baterPonto(INICIO, h(18))
        assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { repo.baterPonto(FIM, dia.plusDays(1).atTime(10, 0)) } }
        assertEquals(1, repo.dados.first().batidas.size)
    }

    @Test fun limiteDe16hSoAoLancarOuCorrigir() = runTest {
        val i = repo.baterPonto(INICIO, h(5))
        val f = repo.baterPonto(FIM, h(22))
        repo.corrigirBatida(f.id, h(23)) // na mesma data não há limite
        val e = assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { repo.corrigirBatida(f.id, dia.plusDays(1).atTime(0, 0)) } }
        assertEquals(ERRO_LIMITE, e.message)
        repo.corrigirBatida(i.id, h(8))
        repo.corrigirBatida(f.id, dia.plusDays(1).atTime(0, 0))
        assertEquals(listOf(h(8), dia.plusDays(1).atTime(0, 0)), repo.dados.first().batidas.map { it.horario })
    }

    @Test fun jornadasNaoSeSobrepoemAoLancarOuCorrigir() = runTest {
        val dia2 = dia.plusDays(1)
        repo.baterPonto(INICIO, h(17))
        val i2 = repo.baterPonto(INICIO, dia2.atTime(8, 0))
        fun recusa(acao: suspend () -> Unit) =
            assertEquals(ERRO_VIZINHA, assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { acao() } }.message)
        recusa { repo.lancarBatida(dia, FIM, dia2.atTime(8, 30)) }
        repo.lancarBatida(dia, FIM, dia2.atTime(8, 0)) // iguais são aceitos
        recusa { repo.corrigirBatida(i2.id, dia2.atTime(7, 59)) }
        assertEquals(3, repo.dados.first().batidas.size)
    }

    /** D34 na madrugada: a jornada de ontem em andamento ainda não é dia realizado. */
    @Test fun mudarEscalaDeMadrugadaNaoCongelaAJornadaEmAndamento() = runTest {
        repo.lancarBatida(dia.minusDays(3), INICIO, dia.minusDays(3).atTime(8, 0))
        repo.baterPonto(INICIO, h(22))
        repo.salvarEscala(EscalaDia(DayOfWeek.MONDAY, 360, false), agora = dia.plusDays(1).atTime(1, 0))
        assertEquals(listOf(dia.minusDays(1)), repo.dados.first().escalaAnterior.map { it.ate })
    }

    // D37

    @Test fun feriadoGravaTrocaNomeRemoveEEnfileira() = runTest {
        repo.salvarFeriado(Feriado(dia, "Aniversário"))
        repo.salvarFeriado(Feriado(dia, "Aniversário da cidade")) // mesma data: troca o nome
        assertEquals(listOf(Feriado(dia, "Aniversário da cidade")), repo.dados.first().feriados)
        repo.removerFeriado(dia)
        assertTrue(repo.dados.first().feriados.isEmpty())
        assertEquals(listOf(OpSync.UPSERT, OpSync.UPSERT, OpSync.DELETE).map { Triple("feriado", dia.toString(), it) }, fila())
        for (nome in listOf("  ", "x".repeat(61)))
            assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { repo.salvarFeriado(Feriado(dia, nome)) } }
        assertTrue(repo.dados.first().feriados.isEmpty())
    }

    @Test fun adicionarNacionaisDuasVezesNaoRepeteNemTrocaNome() = runTest {
        val natal = LocalDate.of(2026, 12, 25)
        repo.salvarFeriado(Feriado(natal, "Natal em família"))
        val nacionais = nacionaisQueFaltam(dia, Dados(emptyList(), emptyList(), emptyList(), emptyList(), emptySet(), ConfigApp())) // tela desatualizada: inclui o Natal
        assertEquals(nacionais.size - 1, repo.adicionarFeriados(nacionais)) // o Natal já estava gravado
        assertEquals(0, repo.adicionarFeriados(nacionais))
        val d = repo.dados.first()
        assertEquals(nacionais.map { it.data }, d.feriados.map { it.data })
        assertEquals("Natal em família", d.feriados.first { it.data == natal }.nome)
        assertEquals(nacionais.size, fila().size)
        assertTrue(nacionaisQueFaltam(dia, d).isEmpty())
    }

    /** Uma transação: o último falha e nenhum dos anteriores fica gravado. */
    @Test fun adicionarFeriadosComFalhaNaoDeixaNadaPelaMetade() = runTest {
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER falha BEFORE INSERT ON feriado WHEN NEW.nome = 'ruim' BEGIN SELECT RAISE(ABORT, 'disco'); END")
        val erro = runCatching { repo.adicionarFeriados(listOf(Feriado(dia, "bom"), Feriado(dia.plusDays(1), "ruim"))) }
        assertTrue(erro.isFailure)
        assertTrue(repo.dados.first().feriados.isEmpty())
        assertTrue(fila().isEmpty())
    }

    @Test fun dadosReemiteAposEscrita() = runTest {
        val ch = Channel<Dados>(Channel.UNLIMITED)
        val job = launch(Dispatchers.Default) { repo.dados.collect { ch.send(it) } }
        assertTrue(ch.receive().batidas.isEmpty())
        repo.baterPonto(INICIO, h(8))
        while (ch.receive().batidas.isEmpty()) Unit
        job.cancel()
    }
}
