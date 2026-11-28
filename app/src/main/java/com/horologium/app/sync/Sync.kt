package com.horologium.app.sync

import androidx.room.withTransaction
import com.horologium.app.data.*
import com.horologium.app.domain.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.time.LocalDate
import java.time.LocalDateTime

/** O que o sync precisa da nuvem; o fake dos testes implementa isto. */
interface Remoto {
    suspend fun upsert(tabela: String, linha: JsonObject, onConflict: String)
    suspend fun delete(tabela: String, filtros: Map<String, String>)
    /** Linhas [de, ate] (inclusivo) do usuário, ordenadas por `ordem`. */
    suspend fun select(tabela: String, userId: String, ordem: List<String>, de: Long, ate: Long): List<JsonObject>
}

private const val PAGINA = 1000 // max-rows padrão do PostgREST no Supabase (corta sem avisar)

// Ordem estável (colunas da PK) para a paginação não pular nem repetir linhas.
private val ORDEM = mapOf(
    "escala_dia" to listOf("dia_semana"), "batida" to listOf("id"), "abono" to listOf("data"),
    "config_violacao" to listOf("tipo"), "aviso_lido" to listOf("data_jornada", "tipo"), "config_app" to listOf("user_id"),
)

private suspend fun baixar(remoto: Remoto, tabela: String, userId: String): List<JsonObject> {
    val linhas = mutableListOf<JsonObject>()
    do {
        val pagina = remoto.select(tabela, userId, ORDEM.getValue(tabela), linhas.size.toLong(), linhas.size + PAGINA - 1L)
        linhas += pagina
    } while (pagina.isNotEmpty()) // não "página cheia": max-rows do projeto pode ser menor que PAGINA
    return linhas
}

// Colunas da PK no Postgres além de user_id, a partir da chave da fila (contrato do T1b).
private fun chaveColunas(tabela: String, chave: String): Map<String, String> = when (tabela) {
    "batida" -> mapOf("id" to chave)
    "abono" -> mapOf("data" to chave)
    "escala_dia" -> mapOf("dia_semana" to chave)
    "config_violacao" -> mapOf("tipo" to chave)
    "aviso_lido" -> chave.split("|").let { (t, d) -> mapOf("tipo" to t, "data_jornada" to d) }
    "config_app" -> emptyMap()
    else -> error("Tabela desconhecida: $tabela")
}

/** Envia a fila em ordem de id. true = vazia; false = falhou e o item continua (Result.retry). */
suspend fun processarFila(dao: HorologiumDao, remoto: Remoto, userId: String): Boolean {
    while (true) {
        val itens = dao.fila()
        if (itens.isEmpty()) return true
        for (f in itens) {
            try {
                val chave = chaveColunas(f.tabela, f.chave)
                when (f.op) {
                    // Batida tem PK só em id; as outras incluem user_id. PostgREST em lote não aplica o default auth.uid().
                    OpSync.UPSERT -> linhaLocal(dao, f.tabela, f.chave)?.let {
                        val onConflict = if (f.tabela == "batida") "id" else (listOf("user_id") + chave.keys).joinToString(",")
                        remoto.upsert(f.tabela, JsonObject(it + ("user_id" to JsonPrimitive(userId))), onConflict)
                    } // linha já apagada localmente: o DELETE vem depois na fila
                    OpSync.DELETE -> remoto.delete(f.tabela, mapOf("user_id" to userId) + chave)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return false
            }
            dao.removerDaFila(f.id)
        }
    }
}

private suspend fun linhaLocal(dao: HorologiumDao, tabela: String, chave: String): Map<String, JsonElement>? = when (tabela) {
    "batida" -> dao.batida(chave)?.let {
        mapOf("id" to it.id, "data_jornada" to it.dataJornada.toString(), "tipo" to it.tipo.name,
            "horario" to it.horario.toString(), "editada" to it.editada)
    }
    "abono" -> dao.abono(LocalDate.parse(chave))?.let { mapOf("data" to it.data.toString(), "motivo" to it.motivo) }
    "escala_dia" -> dao.escalaDia(chave.toInt())?.let { mapOf("dia_semana" to it.diaSemana, "minutos_min" to it.minutosMin, "folga" to it.folga) }
    "config_violacao" -> dao.violacao(chave)?.let { mapOf("tipo" to it.tipo.name, "limite_min" to it.limiteMin, "ativa" to it.ativa) }
    "aviso_lido" -> chave.split("|").let { (t, d) -> dao.lido(t, LocalDate.parse(d)) }?.let {
        mapOf("tipo" to it.tipo.name, "data_jornada" to it.dataJornada.toString())
    }
    "config_app" -> dao.configApp()?.let { // local id=1 vira a linha do user_id
        mapOf("periodo_modo" to it.periodoModo.name, "dia_ini" to it.diaIni, "dia_fim" to it.diaFim, "tema" to it.tema.name)
    }
    else -> error("Tabela desconhecida: $tabela")
}?.mapValues { (_, v) ->
    when (v) {
        is Boolean -> JsonPrimitive(v)
        is Int -> JsonPrimitive(v)
        else -> JsonPrimitive(v.toString())
    }
}

private fun JsonObject.s(k: String) = getValue(k).jsonPrimitive.content
private fun JsonObject.i(k: String) = getValue(k).jsonPrimitive.int
private fun JsonObject.b(k: String) = getValue(k).jsonPrimitive.boolean

class FalhaRestauracao(causa: Throwable) : Exception(causa)

/** Exclusão de conta: se o RPC falha, propaga sem limpar nem deslogar (a conta continua viva). Registros locais ficam. */
// NonCancellable: girar a tela no meio não pode deixar a conta apagada no servidor e o app ainda logado.
suspend fun apagarConta(rpc: suspend () -> Unit, limparFila: suspend () -> Unit, sair: suspend () -> Unit) = withContext(NonCancellable) {
    rpc()
    limparFila() // pendências da conta apagada não podem subir para a próxima conta que entrar
    sair()
}

/** Decisão (c): se a restauração falha após o login, desloga e propaga. O banco fica intacto porque restaurar baixa tudo antes de gravar. */
suspend fun restaurarOuSair(restaurar: suspend () -> Unit, sair: suspend () -> Unit) {
    try {
        restaurar()
    } catch (e: Exception) {
        withContext(NonCancellable) { runCatching { sair() } }
        throw if (e is CancellationException) e else FalhaRestauracao(e)
    }
}

/**
 * Login: batida/abono/aviso_lido por união; escala/violações/config vêm da nuvem; depois enfileira tudo que é local.
 * Baixa tudo antes de tocar no banco: falha de rede não deixa restauração pela metade.
 */
suspend fun restaurar(db: AppDatabase, remoto: Remoto, userId: String) {
    val nuvem = ORDEM.keys.associateWith { baixar(remoto, it, userId) }
    val dao = db.dao()
    db.withTransaction {
        // Chave com item pendente (UPSERT ou DELETE) vence a nuvem em todas as tabelas: nem edição offline some nem deleção volta.
        val pendentes = dao.fila().map { it.tabela to it.chave }.toSet()
        fun livre(tabela: String, chave: String) = (tabela to chave) !in pendentes
        nuvem.getValue("batida").filter { livre("batida", it.s("id")) }.forEach {
            dao.inserirSeNovo(BatidaE(it.s("id"), LocalDate.parse(it.s("data_jornada")),
                TipoBatida.valueOf(it.s("tipo")), LocalDateTime.parse(it.s("horario")), it.b("editada")))
        }
        nuvem.getValue("abono").filter { livre("abono", it.s("data")) }.forEach {
            dao.inserirSeNovo(AbonoE(LocalDate.parse(it.s("data")), it.s("motivo")))
        }
        nuvem.getValue("aviso_lido").filter { livre("aviso_lido", "${it.s("tipo")}|${it.s("data_jornada")}") }.forEach {
            dao.inserirSeNovo(AvisoLidoE(TipoAviso.valueOf(it.s("tipo")), LocalDate.parse(it.s("data_jornada"))))
        }
        nuvem.getValue("escala_dia").filter { livre("escala_dia", it.s("dia_semana")) }.forEach {
            dao.upsert(EscalaDiaE(it.i("dia_semana"), it.i("minutos_min"), it.b("folga")))
        }
        nuvem.getValue("config_violacao").filter { livre("config_violacao", it.s("tipo")) }.forEach {
            dao.upsert(ConfigViolacaoE(TipoViolacao.valueOf(it.s("tipo")), it.i("limite_min"), it.b("ativa")))
        }
        nuvem.getValue("config_app").firstOrNull()?.takeIf { livre("config_app", "1") }?.let {
            dao.upsert(ConfigAppE(1, PeriodoModo.valueOf(it.s("periodo_modo")), it.i("dia_ini"), it.i("dia_fim"), Tema.valueOf(it.s("tema"))))
        }
        dao.enfileirarTudo()
    }
}
