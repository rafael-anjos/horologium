package com.horologium.app.sync

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.horologium.app.data.*
import com.horologium.app.domain.*
import com.horologium.app.domain.TipoBatida.*
import kotlinx.coroutines.CompletableDeferred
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

@RunWith(RobolectricTestRunner::class)
class SyncTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .addCallback(AppDatabase.seed).allowMainThreadQueries().build()
    private val dao = db.dao()
    private val repo = HorologiumRepository(db)
    private val dia = LocalDate.of(2026, 11, 23)
    private val uid = "u1"

    @After fun fecha() = db.close()

    private class Fake(var falharEm: Int = -1, val nuvem: Map<String, List<JsonObject>> = emptyMap(), val selectFalha: String? = null) : Remoto {
        val chamadas = mutableListOf<String>()
        val linhas = mutableListOf<JsonObject>()
        private var tentativas = 0
        override suspend fun upsert(tabela: String, linha: JsonObject, onConflict: String) {
            if (tentativas++ == falharEm) error("rede")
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
            if (tabela == selectFalha) error("rede")
            val l = nuvem[tabela].orEmpty()
            return l.subList(minOf(de.toInt(), l.size), minOf(ate.toInt() + 1, de.toInt() + 500, l.size))
        }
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
        repo.salvarConfig(ConfigApp(tema = Tema.ESCURO))
        repo.marcarLidos(listOf(AvisoLido(TipoAviso.HORA_FALTA, dia)))
        val f = Fake()
        assertTrue(processarFila(dao, f, uid))
        assertEquals(listOf("UPSERT batida id", "UPSERT abono user_id,data", "UPSERT config_app user_id",
            "UPSERT aviso_lido user_id,tipo,data_jornada"), f.chamadas)
        assertTrue(f.linhas.all { it["user_id"]!!.jsonPrimitive.content == uid })
        assertEquals(b.id, f.linhas[0]["id"]!!.jsonPrimitive.content)
        assertEquals("ESCURO", f.linhas[2]["tema"]!!.jsonPrimitive.content)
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
            "config_app" to listOf(buildJsonObject { put("user_id", uid); put("periodo_modo", "CUSTOM"); put("dia_ini", 1); put("dia_fim", 31); put("tema", "CLARO") }),
        )
        restaurar(db, Fake(nuvem = nuvem), uid)
        val d = repo.dados.first()
        assertEquals(setOf(local.id, "n1"), d.batidas.map { it.id }.toSet())
        assertEquals(dia.atTime(8, 0), d.batidas.first { it.id == local.id }.horario)
        assertEquals(mapOf(dia.minusDays(2) to "nuvem", dia.minusDays(1) to "local"), d.abonos.associate { it.data to it.motivo })
        assertEquals(setOf(AvisoLido(TipoAviso.SEM_FINALIZAR, dia)), d.lidos)
        assertEquals(420, d.escala.first { it.diaSemana == DayOfWeek.MONDAY }.minutosMin)
        assertEquals(ConfigViolacao(TipoViolacao.EXTRA_ACIMA, 30, false), d.violacoes.first { it.tipo == TipoViolacao.EXTRA_ACIMA })
        assertEquals(ConfigApp(PeriodoModo.CUSTOM, 1, 31, Tema.CLARO), d.config)
        // 2 batidas + 2 abonos + 1 lido + 7 escala + 3 violações + 1 config
        assertEquals(16, dao.fila().size)
        val f = Fake()
        assertTrue(processarFila(dao, f, uid))
        assertEquals(16, f.chamadas.size)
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
        val erro = runCatching { restaurarOuSair({ restaurar(db, f, uid) }, { sessao = null }) }.exceptionOrNull()
        assertTrue(erro is FalhaRestauracao)
        assertNull(sessao)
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

    @Test fun excluirContaSoLimpaFilaEDeslogaSeORpcDerCerto() = runTest {
        repo.abonar(dia, "local")
        var saiu = false
        val erro = runCatching { apagarConta({ error("rede") }, dao::limparFila) { saiu = true } }.exceptionOrNull()
        assertEquals("rede", erro?.message)
        assertFalse(saiu)
        assertEquals(1, dao.fila().size)

        apagarConta({}, dao::limparFila) { saiu = true }
        assertTrue(saiu)
        assertTrue(dao.fila().isEmpty())
        assertEquals(listOf("local"), repo.dados.first().abonos.map { it.motivo }) // registros ficam no aparelho
    }

    @Test fun excluirContaTerminaMesmoSeQuemChamouForCancelado() = runTest {
        repo.abonar(dia, "local")
        val rpcNoServidor = CompletableDeferred<Unit>()
        var saiu = false
        val tela = launch { apagarConta({ rpcNoServidor.await() }, dao::limparFila) { saiu = true } }
        runCurrent() // RPC em andamento
        tela.cancel() // girou a tela / saiu do Perfil
        rpcNoServidor.complete(Unit)
        tela.join()
        assertTrue(saiu)
        assertTrue(dao.fila().isEmpty())
    }
}
