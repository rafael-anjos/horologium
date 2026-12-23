package com.horologium.app.sync

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.data.*
import com.horologium.app.domain.*
import com.horologium.app.domain.TipoBatida.*
import io.github.jan.supabase.auth.status.RefreshFailureCause
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.DayOfWeek
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class) // runCurrent
@RunWith(RobolectricTestRunner::class)
class SyncTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .addCallback(AppDatabase.seed).allowMainThreadQueries().build()
    private val dao = db.dao()
    private val repo = HorologiumRepository(db)
    private val dia = LocalDate.of(2026, 11, 23)
    private val uid = "u1"
    private val prefs = ApplicationProvider.getApplicationContext<android.content.Context>().getSharedPreferences("sync", 0)
        .also { it.edit().clear().commit() }

    @After fun fecha() = db.close()

    private class Fake(
        var falharEm: Int = -1, val nuvem: Map<String, List<JsonObject>> = emptyMap(), val selectFalha: String? = null,
        val bloqueio: CompletableDeferred<Unit>? = null, val repetida: String? = null,
    ) : Remoto {
        val noSelect = CompletableDeferred<Unit>()
        val chamadas = mutableListOf<String>()
        val linhas = mutableListOf<JsonObject>()
        private var tentativas = 0
        override suspend fun upsert(tabela: String, linha: JsonObject, onConflict: String) {
            if (tentativas++ == falharEm) error("rede")
            if (repetida != null && linha["id"]?.jsonPrimitive?.content == repetida) throw BatidaRepetida()
            chamadas += "UPSERT $tabela $onConflict"; linhas += linha
        }
        override suspend fun delete(tabela: String, filtros: Map<String, String>) {
            if (tentativas++ == falharEm) error("rede")
            chamadas += "DELETE $tabela $filtros"
        }
        val ordens = mutableMapOf<String, List<String>>()
        // Como o PostgREST: respeita o range e corta em max-rows (aqui 500, abaixo da página pedida).
        override suspend fun select(tabela: String, userId: String, ordem: List<String>, de: Long, ate: Long): List<JsonObject> {
            ordens[tabela] = ordem
            noSelect.complete(Unit)
            bloqueio?.await()
            if (tabela == selectFalha) error("rede")
            val l = nuvem[tabela].orEmpty()
            return l.subList(minOf(de.toInt(), l.size), minOf(ate.toInt() + 1, de.toInt() + 500, l.size))
        }
    }

    @Test fun batidaJaGravadaNaNuvemNaoTravaAFilaEFicaADaNuvem() = runTest {
        restaurarEMarcar(db, Fake(), uid, prefs)
        val local = repo.baterPonto(INICIO, dia.atTime(8, 1))
        val daNuvem = buildJsonObject {
            put("id", "nuvem"); put("data_jornada", "$dia"); put("tipo", "INICIO"); put("horario", "${dia}T08:00:00"); put("editada", false)
        }
        assertTrue(sincronizar(db, Fake(nuvem = mapOf("batida" to listOf(daNuvem)), repetida = local.id), uid, prefs))
        assertTrue(dao.fila().isEmpty())
        assertEquals(listOf("nuvem"), dao.batidasDoDia(dia).map { it.id })
    }

    @Test fun restauracaoPaginaAlemDe1000LinhasComOrdemEstavel() = runTest {
        val f = Fake(nuvem = mapOf("batida" to (1..2001).map { batida("id%05d".format(it), INICIO, 8) }))
        restaurar(db, f, uid)
        assertEquals(2001, repo.dados.first().batidas.size)
        assertEquals(listOf("id"), f.ordens["batida"])
        assertEquals(listOf("data_jornada", "tipo"), f.ordens["aviso_lido"])
        assertEquals(listOf("data"), f.ordens["abono"])
    }

    @Test fun enviaEmOrdemComUserIdEEsvaziaFila() = runTest {
        val b = repo.baterPonto(INICIO, dia.atTime(8, 0))
        repo.abonar(dia.minusDays(1), "médico")
        repo.salvarConfig(ConfigApp(tema = Tema.ESCURO, paleta = Paleta.MARINHO))
        repo.marcarLidos(listOf(AvisoLido(TipoAviso.HORA_FALTA, dia)))
        val f = Fake()
        assertTrue(processarFila(dao, f, uid))
        assertEquals(listOf("UPSERT batida id", "UPSERT abono user_id,data", "UPSERT config_app user_id",
            "UPSERT aviso_lido user_id,tipo,data_jornada"), f.chamadas)
        assertTrue(f.linhas.all { it["user_id"]!!.jsonPrimitive.content == uid })
        assertEquals(b.id, f.linhas[0]["id"]!!.jsonPrimitive.content)
        assertEquals("ESCURO", f.linhas[2]["tema"]!!.jsonPrimitive.content)
        assertEquals("MARINHO", f.linhas[2]["paleta"]!!.jsonPrimitive.content)
        assertNull(f.linhas[2]["id"]) // id=1 local não sobe
        assertTrue(dao.fila().isEmpty())
    }

    @Test fun falhaMantemItemEPedeRetry() = runTest {
        repo.abonar(dia, "a")
        repo.abonar(dia.plusDays(1), "b")
        repo.removerAbono(dia.plusDays(2))
        val f = Fake(falharEm = 1)
        assertFalse(processarFila(dao, f, uid))
        // Para no item que falhou: o DELETE posterior não passa à frente.
        assertEquals(1, f.chamadas.size)
        assertEquals(listOf(Triple("abono", dia.plusDays(1).toString(), OpSync.UPSERT), Triple("abono", dia.plusDays(2).toString(), OpSync.DELETE)),
            dao.fila().map { Triple(it.tabela, it.chave, it.op) })
        assertTrue(processarFila(dao, Fake(), uid))
        assertTrue(dao.fila().isEmpty())
    }

    @Test fun deleteViraDeleteFiltradoPorUserId() = runTest {
        val b = repo.baterPonto(INICIO, dia.atTime(8, 0))
        repo.excluirBatida(b.id)
        repo.abonar(dia, "a"); repo.removerAbono(dia)
        val f = Fake()
        assertTrue(processarFila(dao, f, uid))
        // UPSERTs de linhas que já não existem são pulados.
        assertEquals(listOf("DELETE batida {user_id=u1, id=${b.id}}", "DELETE abono {user_id=u1, data=$dia}"), f.chamadas)
    }

    private fun batida(id: String, tipo: TipoBatida, h: Int) = buildJsonObject {
        put("id", id); put("user_id", uid); put("data_jornada", dia.toString()); put("tipo", tipo.name)
        put("horario", dia.atTime(h, 0).toString() + ":00"); put("editada", false)
    }

    @Test fun restauraPorUniaoNuvemMandaNaConfigEEnfileiraTudo() = runTest {
        val local = repo.baterPonto(INICIO, dia.atTime(8, 0))
        repo.abonar(dia.minusDays(1), "local")
        repo.salvarEscala(EscalaDia(DayOfWeek.MONDAY, 300, false))
        processarFila(dao, Fake(), uid)
        val nuvem = mapOf(
            // n1: duplicata de INICIO no mesmo dia; local.id com outro horário: o local vence.
            "batida" to listOf(batida("n1", INICIO, 9), batida(local.id, INICIO, 10)),
            "abono" to listOf(
                buildJsonObject { put("user_id", uid); put("data", dia.minusDays(2).toString()); put("motivo", "nuvem") },
                buildJsonObject { put("user_id", uid); put("data", dia.minusDays(1).toString()); put("motivo", "nuvem") },
            ),
            "aviso_lido" to listOf(buildJsonObject { put("user_id", uid); put("tipo", "SEM_FINALIZAR"); put("data_jornada", dia.toString()) }),
            "escala_dia" to listOf(buildJsonObject { put("user_id", uid); put("dia_semana", 1); put("minutos_min", 420); put("folga", false) }),
            "config_violacao" to listOf(buildJsonObject { put("user_id", uid); put("tipo", "EXTRA_ACIMA"); put("limite_min", 30); put("ativa", false) }),
            "config_app" to listOf(buildJsonObject { put("user_id", uid); put("periodo_modo", "CUSTOM"); put("dia_ini", 1); put("dia_fim", 31); put("tema", "CLARO"); put("paleta", "FLORESTA") }),
        )
        restaurar(db, Fake(nuvem = nuvem), uid)
        val d = repo.dados.first()
        assertEquals(setOf(local.id, "n1"), d.batidas.map { it.id }.toSet())
        assertEquals(dia.atTime(8, 0), d.batidas.first { it.id == local.id }.horario)
        assertEquals(mapOf(dia.minusDays(2) to "nuvem", dia.minusDays(1) to "local"), d.abonos.associate { it.data to it.motivo })
        assertEquals(setOf(AvisoLido(TipoAviso.SEM_FINALIZAR, dia)), d.lidos)
        assertEquals(420, d.escala.first { it.diaSemana == DayOfWeek.MONDAY }.minutosMin)
        assertEquals(ConfigViolacao(TipoViolacao.EXTRA_ACIMA, 30, false), d.violacoes.first { it.tipo == TipoViolacao.EXTRA_ACIMA })
        assertEquals(ConfigApp(PeriodoModo.CUSTOM, 1, 31, Tema.CLARO, Paleta.FLORESTA), d.config)
        // 2 batidas + 2 abonos + 1 lido + 7 escala + 1 escala anterior + 3 violações + 1 config
        assertEquals(17, dao.fila().size)
        val f = Fake()
        assertTrue(processarFila(dao, f, uid))
        assertEquals(17, f.chamadas.size)
    }

    /** D34: o histórico da escala e a tolerância vão para a nuvem e voltam iguais em outro aparelho. */
    @Test fun escalaAnteriorEToleranciaVaoEVoltam() = runTest {
        repo.lancarBatida(dia, INICIO, dia.atTime(8, 0))
        repo.salvarConfig(ConfigApp(toleranciaMin = 15), agora = dia.plusDays(1).atTime(8, 0))
        val antes = repo.dados.first()
        val f = Fake()
        assertTrue(processarFila(dao, f, uid))
        assertEquals(7, f.chamadas.count { it == "UPSERT escala_anterior user_id,dia_semana,ate" })
        limparAparelho(db, prefs)
        assertTrue(repo.dados.first().escalaAnterior.isEmpty())
        restaurar(db, Fake(nuvem = mapOf("escala_anterior" to f.linhas.filter { "ate" in it }, "config_app" to f.linhas.filter { "tema" in it })), uid)
        val d = repo.dados.first()
        assertEquals(antes.escalaAnterior.toSet(), d.escalaAnterior.toSet())
        assertEquals(15, d.config.toleranciaMin)
    }

    /** D37: ida e volta, DELETE inclusive. */
    @Test fun feriadoVaiEVolta() = runTest {
        val natal = Feriado(LocalDate.of(2026, 12, 25), "Natal")
        repo.salvarFeriado(natal)
        repo.salvarFeriado(Feriado(dia, "Local"))
        val f = Fake()
        assertTrue(processarFila(dao, f, uid))
        assertEquals(List(2) { "UPSERT feriado user_id,data" }, f.chamadas)
        repo.removerFeriado(dia)
        assertTrue(processarFila(dao, f, uid))
        assertEquals("DELETE feriado {user_id=u1, data=$dia}", f.chamadas.last())

        limparAparelho(db, prefs)
        assertTrue(repo.dados.first().feriados.isEmpty())
        restaurar(db, Fake(nuvem = mapOf("feriado" to f.linhas.take(1))), uid)
        assertEquals(listOf(natal), repo.dados.first().feriados)
        assertTrue("feriado" to "2026-12-25" in dao.fila().map { it.tabela to it.chave }) // enfileirarTudo
    }

    @Test fun puxarFeriadoSegueANuvemMenosOPendente() = runTest {
        repo.salvarFeriado(Feriado(dia, "a")); repo.salvarFeriado(Feriado(dia.plusDays(1), "b"))
        processarFila(dao, Fake(), uid)
        repo.salvarFeriado(Feriado(dia.plusDays(2), "offline"))
        val nuvem = listOf(dia to "renomeado", dia.plusDays(2) to "nuvem").map { (d, n) -> buildJsonObject { put("user_id", uid); put("data", d.toString()); put("nome", n) } }
        puxar(db, Fake(nuvem = mapOf("feriado" to nuvem)), uid)
        assertEquals(listOf(Feriado(dia, "renomeado"), Feriado(dia.plusDays(2), "offline")), repo.dados.first().feriados)
    }

    @Test fun paletaAusenteNulaOuDesconhecidaNaNuvemViraLima() = runTest {
        for (valor in listOf(null, JsonNull, JsonPrimitive("ROSA"))) {
            repo.salvarConfig(ConfigApp(paleta = Paleta.FLORESTA))
            assertTrue(processarFila(dao, Fake(), uid))
            val linha = buildJsonObject {
                put("user_id", uid); put("periodo_modo", "ULTIMOS_30"); put("dia_ini", 21); put("dia_fim", 20); put("tema", "CLARO")
                if (valor != null) put("paleta", valor)
            }
            puxar(db, Fake(nuvem = mapOf("config_app" to listOf(linha))), uid)
            assertEquals("valor $valor", Paleta.LIMA, repo.dados.first().config.paleta)
        }
    }

    private fun escala(dia: Int, min: Int) = buildJsonObject { put("user_id", uid); put("dia_semana", dia); put("minutos_min", min); put("folga", false) }

    @Test fun pendenteVenceTambemEmEscalaEConfig() = runTest {
        repo.salvarEscala(EscalaDia(DayOfWeek.MONDAY, 300, false)) // editado offline, ainda na fila
        repo.salvarConfig(ConfigApp(tema = Tema.ESCURO))
        repo.salvarViolacao(ConfigViolacao(TipoViolacao.EXTRA_ACIMA, 90))
        repo.marcarLidos(listOf(AvisoLido(TipoAviso.HORA_FALTA, dia)))
        // aviso_lido local vence por INSERT IGNORE; só sem a linha local dá para ver o filtro de pendente.
        db.openHelper.writableDatabase.execSQL("DELETE FROM aviso_lido")
        val nuvem = mapOf(
            "config_violacao" to listOf(
                buildJsonObject { put("user_id", uid); put("tipo", "EXTRA_ACIMA"); put("limite_min", 30); put("ativa", true) },
                buildJsonObject { put("user_id", uid); put("tipo", "ALMOCO_ACIMA"); put("limite_min", 45); put("ativa", true) },
            ),
            "aviso_lido" to listOf(
                buildJsonObject { put("user_id", uid); put("tipo", "HORA_FALTA"); put("data_jornada", dia.toString()) },
                buildJsonObject { put("user_id", uid); put("tipo", "SEM_FINALIZAR"); put("data_jornada", dia.toString()) },
            ),
            "escala_dia" to listOf(escala(1, 420), escala(2, 360)),
            "config_app" to listOf(buildJsonObject { put("user_id", uid); put("periodo_modo", "CUSTOM"); put("dia_ini", 1); put("dia_fim", 31); put("tema", "CLARO") }),
        )
        restaurar(db, Fake(nuvem = nuvem), uid)
        val d = repo.dados.first()
        assertEquals(300, d.escala.first { it.diaSemana == DayOfWeek.MONDAY }.minutosMin)
        assertEquals(360, d.escala.first { it.diaSemana == DayOfWeek.TUESDAY }.minutosMin) // sem pendente: nuvem vence
        assertEquals(ConfigApp(tema = Tema.ESCURO), d.config)
        assertEquals(90, d.violacoes.first { it.tipo == TipoViolacao.EXTRA_ACIMA }.limiteMin)
        assertEquals(45, d.violacoes.first { it.tipo == TipoViolacao.ALMOCO_ACIMA }.limiteMin) // sem pendente: nuvem vence
        assertEquals(setOf(AvisoLido(TipoAviso.SEM_FINALIZAR, dia)), d.lidos)
    }

    @Test fun restauracaoQueFalhaDeslogaEPreservaBanco() = runTest {
        repo.abonar(dia, "local")
        processarFila(dao, Fake(), uid)
        val antes = repo.dados.first()
        var sessao: String? = uid
        val f = Fake(nuvem = mapOf("escala_dia" to listOf(escala(1, 420))), selectFalha = "aviso_lido")
        val erro = runCatching { restaurarAposLogin(db, f, prefs, { uid }) { sessao = null } }.exceptionOrNull()
        assertTrue(erro is FalhaRestauracao)
        assertNull(sessao)
        assertNull(prefs.getString("restaurado_uid", null))
        assertEquals(antes, repo.dados.first())
        assertTrue(dao.fila().isEmpty())
    }

    @Test fun restauracaoNaoRessuscitaDeletePendente() = runTest {
        val b = repo.baterPonto(INICIO, dia.atTime(8, 0))
        repo.abonar(dia, "a")
        processarFila(dao, Fake(), uid)
        // Offline, ainda na fila. Abono fica UPSERT e depois DELETE: vale a última operação.
        repo.abonar(dia, "editado")
        repo.excluirBatida(b.id)
        repo.removerAbono(dia)
        val abono = buildJsonObject { put("user_id", uid); put("data", dia.toString()); put("motivo", "a") }
        restaurar(db, Fake(nuvem = mapOf("batida" to listOf(batida(b.id, INICIO, 8)), "abono" to listOf(abono))), uid)
        val d = repo.dados.first()
        assertTrue(d.batidas.isEmpty())
        assertTrue(d.abonos.isEmpty())
    }

    @Test fun excluirContaSoLimpaOAparelhoEDeslogaSeORpcDerCerto() = runTest {
        repo.abonar(dia, "local")
        repo.salvarEscala(EscalaDia(DayOfWeek.MONDAY, 300, false))
        prefs.edit().putString("restaurado_uid", uid).commit()
        val antes = repo.dados.first()
        var saiu = false
        val erro = runCatching { excluirContaELimpar({ error("rede") }, db, prefs) { saiu = true } }.exceptionOrNull()
        assertEquals("rede", erro?.message)
        assertFalse(saiu)
        assertEquals(antes, repo.dados.first())
        assertEquals(3, dao.fila().size) // abono, regra antiga da segunda e a nova
        assertEquals(uid, prefs.getString("restaurado_uid", null))

        excluirContaELimpar({}, db, prefs) { saiu = true }
        assertTrue(saiu)
        assertAparelhoLimpo()
    }

    @Test fun excluirContaTerminaMesmoSeQuemChamouForCancelado() = runTest {
        repo.abonar(dia, "local")
        val rpcNoServidor = CompletableDeferred<Unit>()
        var saiu = false
        val tela = launch { excluirContaELimpar({ rpcNoServidor.await() }, db, prefs) { saiu = true } }
        runCurrent() // RPC em andamento
        tela.cancel() // girou a tela / saiu do Perfil
        rpcNoServidor.complete(Unit)
        tela.join()
        assertTrue(saiu)
        assertTrue(dao.fila().isEmpty())
    }

    private fun abono(d: LocalDate, motivo: String) = buildJsonObject { put("user_id", uid); put("data", d.toString()); put("motivo", motivo) }
    private fun lido(tipo: TipoAviso, d: LocalDate) = buildJsonObject { put("user_id", uid); put("tipo", tipo.name); put("data_jornada", d.toString()) }

    private suspend fun assertAparelhoLimpo() {
        val semente = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .addCallback(AppDatabase.seed).allowMainThreadQueries().build()
        val esperado = HorologiumRepository(semente).dados.first()
        semente.close()
        val d = repo.dados.first()
        assertEquals(esperado, d) // escala, violações e config exatamente no seed
        assertTrue(d.batidas.isEmpty() && d.abonos.isEmpty() && d.lidos.isEmpty())
        assertTrue(dao.fila().isEmpty())
        assertNull(prefs.getString("restaurado_uid", null))
    }

    // 1. Limpeza local (D15)
    @Test fun limparAparelhoApagaTudoEVoltaAoSeed() = runTest {
        repo.baterPonto(INICIO, dia.atTime(8, 0))
        repo.abonar(dia.minusDays(1), "médico")
        repo.marcarLidos(listOf(AvisoLido(TipoAviso.HORA_FALTA, dia)))
        repo.salvarEscala(EscalaDia(DayOfWeek.SATURDAY, 0, true))
        repo.salvarViolacao(ConfigViolacao(TipoViolacao.EXTRA_ACIMA, 30, false))
        repo.salvarConfig(ConfigApp(PeriodoModo.CUSTOM, 1, 31, Tema.ESCURO))
        prefs.edit().putString("restaurado_uid", uid).commit()
        limparAparelho(db, prefs)
        assertAparelhoLimpo()
    }

    @Test fun sairELimparSoDeslogaDepoisDeLimpar() = runTest {
        repo.abonar(dia, "local")
        var sessao: String? = uid
        val erro = runCatching { limparESair({ error("disco") }) { sessao = null } }.exceptionOrNull()
        assertEquals("disco", erro?.message)
        assertEquals(uid, sessao) // limpeza falhou: continua logado, dados da conta não ficam órfãos
        assertEquals(1, repo.dados.first().abonos.size)

        limparESair({ limparAparelho(db, prefs) }) { sessao = null }
        assertNull(sessao)
        assertAparelhoLimpo()
    }

    @Test fun sairELimparRecusaComFilaPendenteSemDeslogarNemLimpar() = runTest {
        repo.abonar(dia, "não enviado")
        prefs.edit().putString("restaurado_uid", uid).commit()
        val antes = repo.dados.first()
        var sessao: String? = uid
        val erro = runCatching { sairELimparAparelho(db, prefs) { sessao = null } }.exceptionOrNull()
        assertTrue(erro is IllegalStateException)
        assertEquals(uid, sessao)
        assertEquals(antes, repo.dados.first())
        assertEquals(1, dao.fila().size)
        assertEquals(uid, prefs.getString("restaurado_uid", null))

        processarFila(dao, Fake(), uid)
        sairELimparAparelho(db, prefs) { sessao = null }
        assertNull(sessao)
        assertAparelhoLimpo()
    }

    @Test fun emailSoViraNullSemSessaoRefreshFailureSegueLogado() = runTest {
        val salvo: suspend () -> String? = { "a@b.c" }
        val offline = SessionStatus.RefreshFailure(RefreshFailureCause.NetworkError(RuntimeException("sem rede")))
        assertEquals("a@b.c", emailDaSessao(offline, salvo))
        assertNull(emailDaSessao(offline) { null }) // nada salvo: login
        assertNull(emailDaSessao(SessionStatus.NotAuthenticated(isSignOut = true), salvo))
        assertNull(emailDaSessao(SessionStatus.NotAuthenticated(isSignOut = false), salvo))
    }

    // 4. puxar (D18)
    @Test fun puxarSubstituiBatidaEditadaNaNuvem() = runTest {
        val b = repo.baterPonto(INICIO, dia.atTime(8, 0))
        processarFila(dao, Fake(), uid)
        val editada = JsonObject(batida(b.id, INICIO, 7) + ("editada" to JsonPrimitive(true)))
        puxar(db, Fake(nuvem = mapOf("batida" to listOf(editada))), uid)
        val local = repo.dados.first().batidas.single()
        assertEquals(dia.atTime(7, 0), local.horario)
        assertTrue(local.editada)
        assertTrue(dao.fila().isEmpty()) // puxar não reenvia
    }

    @Test fun puxarApagaBatidaAbonoELidoApagadosNaNuvem() = runTest {
        val fica = repo.baterPonto(INICIO, dia.atTime(8, 0))
        repo.baterPonto(SAIDA_ALMOCO, dia.atTime(12, 0))
        repo.abonar(dia.minusDays(1), "a"); repo.abonar(dia.minusDays(2), "b")
        repo.marcarLidos(listOf(AvisoLido(TipoAviso.HORA_FALTA, dia), AvisoLido(TipoAviso.SEM_FINALIZAR, dia)))
        processarFila(dao, Fake(), uid)
        val nuvem = mapOf(
            "batida" to listOf(batida(fica.id, INICIO, 8)),
            "abono" to listOf(abono(dia.minusDays(1), "a")),
            "aviso_lido" to listOf(lido(TipoAviso.SEM_FINALIZAR, dia)),
        )
        puxar(db, Fake(nuvem = nuvem), uid)
        val d = repo.dados.first()
        assertEquals(listOf(fica.id), d.batidas.map { it.id })
        assertEquals(listOf(dia.minusDays(1)), d.abonos.map { it.data })
        assertEquals(setOf(AvisoLido(TipoAviso.SEM_FINALIZAR, dia)), d.lidos)
    }

    @Test fun puxarNaoTocaChavePendenteUpsertNemDelete() = runTest {
        val apagada = repo.baterPonto(INICIO, dia.atTime(8, 0))
        processarFila(dao, Fake(), uid)
        // Offline: batida apagada (DELETE); batida, abono e lido novos (UPSERT).
        repo.excluirBatida(apagada.id)
        val nova = repo.baterPonto(INICIO, dia.plusDays(1).atTime(9, 0))
        repo.abonar(dia, "local")
        repo.marcarLidos(listOf(AvisoLido(TipoAviso.HORA_FALTA, dia)))
        val nuvem = mapOf("batida" to listOf(batida(apagada.id, INICIO, 8)), "abono" to listOf(abono(dia, "nuvem")))
        puxar(db, Fake(nuvem = nuvem), uid)
        val d = repo.dados.first()
        assertEquals(listOf(nova.id), d.batidas.map { it.id }) // DELETE pendente não volta; UPSERT pendente não some
        assertEquals("local", d.abonos.single().motivo)
        assertEquals(setOf(AvisoLido(TipoAviso.HORA_FALTA, dia)), d.lidos)
    }

    @Test fun puxarMantemEscalaViolacaoEConfigAusentesNaNuvem() = runTest {
        repo.salvarEscala(EscalaDia(DayOfWeek.MONDAY, 300, false))
        repo.salvarConfig(ConfigApp(tema = Tema.ESCURO))
        processarFila(dao, Fake(), uid)
        val antes = repo.dados.first()
        puxar(db, Fake(nuvem = mapOf("escala_dia" to listOf(escala(2, 360)))), uid)
        val d = repo.dados.first()
        assertEquals(300, d.escala.first { it.diaSemana == DayOfWeek.MONDAY }.minutosMin)
        assertEquals(360, d.escala.first { it.diaSemana == DayOfWeek.TUESDAY }.minutosMin)
        assertEquals(antes.violacoes, d.violacoes)
        assertEquals(ConfigApp(tema = Tema.ESCURO), d.config)
    }

    @Test fun puxarPaginaAlemDe1000SemApagarAsDasPaginasSeguintes() = runTest {
        (1..1500).forEach { dao.upsert(BatidaE("id%05d".format(it), dia, INICIO, dia.atTime(8, 0), false)) }
        puxar(db, Fake(nuvem = mapOf("batida" to (1..2001).map { batida("id%05d".format(it), INICIO, 9) })), uid)
        val d = repo.dados.first()
        assertEquals(2001, d.batidas.size)
        assertTrue(d.batidas.all { it.horario == dia.atTime(9, 0) })
    }

    // 5 e 6. Guarda restaurado_uid (D18): sem a flag deste uid, o worker faz a união em vez de puxar.
    private suspend fun workerSemFlagNaoApaga(flag: String?) {
        val soLocal = repo.baterPonto(INICIO, dia.atTime(8, 0))
        dao.limparFila() // instalação que nunca enviou: só a guarda impede a deleção
        flag?.let { prefs.edit().putString("restaurado_uid", it).commit() }
        val f = Fake(nuvem = mapOf("batida" to listOf(batida("n1", FIM, 17))))
        assertTrue(sincronizar(db, f, uid, prefs))
        assertEquals(setOf(soLocal.id, "n1"), repo.dados.first().batidas.map { it.id }.toSet())
        assertTrue(f.linhas.any { it["id"]?.jsonPrimitive?.content == soLocal.id }) // enfileirada e enviada
        assertEquals(uid, prefs.getString("restaurado_uid", null))
    }

    @Test fun workerSemFlagRestauraEmVezDePuxar() = runTest { workerSemFlagNaoApaga(null) }

    // 6 + D18a: aparelho restaurado por outra conta é limpo antes; os dados dela não sobem para esta.
    @Test fun workerComFlagDeOutroUidLimpaERestauraSemSubirDadosDaOutra() = runTest {
        val deA = repo.baterPonto(INICIO, dia.atTime(8, 0))
        repo.salvarEscala(EscalaDia(DayOfWeek.MONDAY, 300, false))
        prefs.edit().putString("restaurado_uid", "outro").commit()
        val f = Fake(nuvem = mapOf("batida" to listOf(batida("n1", FIM, 17))))
        assertTrue(sincronizar(db, f, uid, prefs))
        val d = repo.dados.first()
        assertEquals(listOf("n1"), d.batidas.map { it.id })
        assertEquals(480, d.escala.first { it.diaSemana == DayOfWeek.MONDAY }.minutosMin) // seed, não a escala de A
        assertFalse(f.linhas.any { it["id"]?.jsonPrimitive?.content == deA.id })
        assertEquals(uid, prefs.getString("restaurado_uid", null))
    }

    @Test fun limpezaEsperaOWorkerEmAndamentoENaoVazaDados() = runTest {
        prefs.edit().putString("restaurado_uid", uid).commit()
        val libera = CompletableDeferred<Unit>()
        val f = Fake(nuvem = mapOf("batida" to listOf(batida("deA", INICIO, 8))), bloqueio = libera)
        var sessao: String? = uid
        val worker = launch { rodarSync(db, f, prefs) { sessao } }
        runCurrent()
        f.noSelect.await() // worker na rede, fora da transação
        val limpeza = launch { sairELimparAparelho(db, prefs) { sessao = null } }
        runCurrent()
        assertEquals(uid, sessao) // ainda esperando a trava
        libera.complete(Unit)
        worker.join(); limpeza.join()
        assertNull(sessao)
        assertAparelhoLimpo()
    }

    @Test fun exclusaoEsperaOWorkerEmAndamentoENaoVazaDados() = runTest {
        prefs.edit().putString("restaurado_uid", uid).commit()
        val libera = CompletableDeferred<Unit>()
        val f = Fake(nuvem = mapOf("batida" to listOf(batida("deA", INICIO, 8))), bloqueio = libera)
        var sessao: String? = uid
        val worker = launch { rodarSync(db, f, prefs) { sessao } }
        runCurrent()
        f.noSelect.await() // worker na rede, fora da transação
        val exclusao = launch { excluirContaELimpar({}, db, prefs) { sessao = null } }
        runCurrent()
        assertEquals(uid, sessao) // ainda esperando a trava
        libera.complete(Unit)
        worker.join(); exclusao.join()
        assertNull(sessao)
        assertAparelhoLimpo()
    }

    @Test fun workerComFlagEnviaEDepoisPuxa() = runTest {
        val soLocal = repo.baterPonto(INICIO, dia.atTime(8, 0))
        processarFila(dao, Fake(), uid)
        prefs.edit().putString("restaurado_uid", uid).commit()
        assertTrue(sincronizar(db, Fake(), uid, prefs))
        assertFalse(soLocal.id in repo.dados.first().batidas.map { it.id }) // apagada na web
    }

    @Test fun workerNaoPuxaSeOEnvioFalhar() = runTest {
        repo.baterPonto(INICIO, dia.atTime(8, 0))
        prefs.edit().putString("restaurado_uid", uid).commit()
        assertFalse(sincronizar(db, Fake(falharEm = 0), uid, prefs))
        assertEquals(1, repo.dados.first().batidas.size)
    }
}
