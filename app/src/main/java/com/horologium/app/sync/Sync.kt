package com.horologium.app.sync

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.room.withTransaction
import com.horologium.app.data.*
import com.horologium.app.domain.*
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

/** A nuvem já tem essa batida, gravada por outra tentativa ou aparelho (0007). */
class BatidaRepetida : Exception()

private const val PAGINA = 1000 // max-rows padrão do PostgREST no Supabase (corta sem avisar)

// Ordem estável (colunas da PK) para a paginação não pular nem repetir linhas.
private val ORDEM = mapOf(
    "escala_dia" to listOf("dia_semana"), "escala_anterior" to listOf("dia_semana", "ate"), "batida" to listOf("id"), "abono" to listOf("data"),
    "feriado" to listOf("data"),
    "config_violacao" to listOf("tipo"), "aviso_lido" to listOf("data_jornada", "tipo"), "config_app" to listOf("user_id"),
)

// shortcut: paginação por offset; uma deleção concorrente na web pode pular uma linha nesta leitura, e o próximo puxar corrige; usar keyset (ordem > última chave) se isso incomodar.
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
    "abono", "feriado" -> mapOf("data" to chave)
    "escala_dia" -> mapOf("dia_semana" to chave)
    "escala_anterior" -> chave.split("|").let { (d, a) -> mapOf("dia_semana" to d, "ate" to a) }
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
            } catch (_: BatidaRepetida) {
                // Vale a da nuvem: sai da fila, e o próximo puxar troca a local por ela.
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
    "feriado" -> dao.feriado(LocalDate.parse(chave))?.let { mapOf("data" to it.data.toString(), "nome" to it.nome) }
    "escala_dia" -> dao.escalaDia(chave.toInt())?.let { mapOf("dia_semana" to it.diaSemana, "minutos_min" to it.minutosMin, "folga" to it.folga) }
    "escala_anterior" -> chave.split("|").let { (d, a) -> dao.escalaAnterior(d.toInt(), LocalDate.parse(a)) }?.let {
        mapOf("dia_semana" to it.diaSemana, "ate" to it.ate.toString(), "minutos_min" to it.minutosMin, "folga" to it.folga, "tolerancia_min" to it.toleranciaMin)
    }
    "config_violacao" -> dao.violacao(chave)?.let { mapOf("tipo" to it.tipo.name, "limite_min" to it.limiteMin, "ativa" to it.ativa) }
    "aviso_lido" -> chave.split("|").let { (t, d) -> dao.lido(t, LocalDate.parse(d)) }?.let {
        mapOf("tipo" to it.tipo.name, "data_jornada" to it.dataJornada.toString())
    }
    "config_app" -> dao.configApp()?.let { // local id=1 vira a linha do user_id
        mapOf("periodo_modo" to it.periodoModo.name, "dia_ini" to it.diaIni, "dia_fim" to it.diaFim, "tema" to it.tema.name,
            "paleta" to it.paleta.name, "tolerancia_min" to it.toleranciaMin)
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

/** Exclusão de conta: se o RPC falha, propaga sem limpar nem deslogar (a conta continua viva). */
// NonCancellable: girar a tela no meio não pode deixar a conta apagada no servidor e o app ainda logado.
suspend fun apagarConta(rpc: suspend () -> Unit, limpar: suspend () -> Unit, sair: suspend () -> Unit) = withContext(NonCancellable) {
    rpc()
    limpar() // pendências e registros da conta apagada não podem ficar para a próxima conta que entrar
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
 * Login: batida/abono/feriado/aviso_lido por união; escala/violações/config vêm da nuvem; depois enfileira tudo que é local.
 * Baixa tudo antes de tocar no banco: falha de rede não deixa restauração pela metade.
 */
suspend fun restaurar(db: AppDatabase, remoto: Remoto, userId: String) = mesclar(db, remoto, userId, puxando = false)

/**
 * D18: a nuvem substitui o local por chave (última escrita vence); batida/abono/feriado/aviso_lido só locais e sem pendência são apagados.
 * shortcut: só puxa ao abrir o processo e depois de cada envio, sem realtime; usar Supabase Realtime ou pull-to-refresh se o uso em dois aparelhos ao mesmo tempo incomodar.
 */
suspend fun puxar(db: AppDatabase, remoto: Remoto, userId: String) = mesclar(db, remoto, userId, puxando = true)

private suspend fun mesclar(db: AppDatabase, remoto: Remoto, userId: String, puxando: Boolean) {
    val nuvem = ORDEM.keys.associateWith { baixar(remoto, it, userId) }
    val dao = db.dao()
    db.withTransaction {
        // Chave com item pendente (UPSERT ou DELETE) vence a nuvem em todas as tabelas: nem edição offline some nem deleção volta.
        val pendentes = dao.fila().map { it.tabela to it.chave }.toSet()
        fun livre(tabela: String, chave: String) = (tabela to chave) !in pendentes
        val batidas = nuvem.getValue("batida").map {
            BatidaE(it.s("id"), LocalDate.parse(it.s("data_jornada")), TipoBatida.valueOf(it.s("tipo")), LocalDateTime.parse(it.s("horario")), it.b("editada"))
        }
        val abonos = nuvem.getValue("abono").map { AbonoE(LocalDate.parse(it.s("data")), it.s("motivo")) }
        val feriados = nuvem.getValue("feriado").map { FeriadoE(LocalDate.parse(it.s("data")), it.s("nome")) }
        val lidos = nuvem.getValue("aviso_lido").map { AvisoLidoE(TipoAviso.valueOf(it.s("tipo")), LocalDate.parse(it.s("data_jornada"))) }
        fun AvisoLidoE.chave() = "${tipo.name}|$dataJornada"
        if (puxando) {
            val idsNuvem = batidas.map { it.id }.toSet()
            dao.idsBatidas().filter { it !in idsNuvem && livre("batida", it) }.forEach { dao.excluirBatida(it) }
            val datasNuvem = abonos.map { it.data }.toSet()
            dao.datasAbonos().filter { it !in datasNuvem && livre("abono", it.toString()) }.forEach { dao.excluirAbono(it) }
            val feriadosNuvem = feriados.map { it.data }.toSet()
            dao.datasFeriados().filter { it !in feriadosNuvem && livre("feriado", it.toString()) }.forEach { dao.excluirFeriado(it) }
            dao.todosLidos().filter { it !in lidos && livre("aviso_lido", it.chave()) }.forEach { dao.excluir(it) }
            batidas.filter { livre("batida", it.id) }.forEach { dao.upsert(it) }
            abonos.filter { livre("abono", it.data.toString()) }.forEach { dao.upsert(it) }
            feriados.filter { livre("feriado", it.data.toString()) }.forEach { dao.upsert(it) }
            lidos.filter { livre("aviso_lido", it.chave()) }.forEach { dao.upsert(it) }
        } else {
            batidas.filter { livre("batida", it.id) }.forEach { dao.inserirSeNovo(it) }
            abonos.filter { livre("abono", it.data.toString()) }.forEach { dao.inserirSeNovo(it) }
            feriados.filter { livre("feriado", it.data.toString()) }.forEach { dao.inserirSeNovo(it) }
            lidos.filter { livre("aviso_lido", it.chave()) }.forEach { dao.inserirSeNovo(it) }
        }
        nuvem.getValue("escala_dia").filter { livre("escala_dia", it.s("dia_semana")) }.forEach {
            dao.upsert(EscalaDiaE(it.i("dia_semana"), it.i("minutos_min"), it.b("folga")))
        }
        nuvem.getValue("escala_anterior").filter { livre("escala_anterior", "${it.s("dia_semana")}|${it.s("ate")}") }.forEach {
            dao.upsert(EscalaAnteriorE(it.i("dia_semana"), LocalDate.parse(it.s("ate")), it.i("minutos_min"), it.b("folga"), it.i("tolerancia_min")))
        }
        nuvem.getValue("config_violacao").filter { livre("config_violacao", it.s("tipo")) }.forEach {
            dao.upsert(ConfigViolacaoE(TipoViolacao.valueOf(it.s("tipo")), it.i("limite_min"), it.b("ativa")))
        }
        nuvem.getValue("config_app").firstOrNull()?.takeIf { livre("config_app", "1") }?.let {
            dao.upsert(ConfigAppE(1, PeriodoModo.valueOf(it.s("periodo_modo")), it.i("dia_ini"), it.i("dia_fim"), Tema.valueOf(it.s("tema")),
                // Nuvem sem a 0003 ou valor de versão futura: cai na Lima em vez de quebrar o sync.
                Paleta.entries.find { p -> p.name == it["paleta"]?.jsonPrimitive?.contentOrNull } ?: Paleta.LIMA,
                it["tolerancia_min"]?.jsonPrimitive?.intOrNull ?: 0))
        }
        if (!puxando) dao.enfileirarTudo()
    }
}

// D18: só puxa depois que este aparelho restaurou esta conta; senão a deleção local apagaria dados nunca enviados.
private const val RESTAURADO = "restaurado_uid"

/** Serializa worker, login, Sair e Excluir: rede fora da transação não pode gravar dados de A depois da limpeza. */
val travaSync = Mutex()

suspend fun restaurarEMarcar(db: AppDatabase, remoto: Remoto, userId: String, prefs: SharedPreferences) {
    // D18a: aparelho restaurado por outra conta (sessão de A perdida sem Sair): os dados de A não sobem para B.
    if (prefs.getString(RESTAURADO, null).let { it != null && it != userId }) limparAparelho(db, prefs)
    restaurar(db, remoto, userId)
    prefs.edit { putString(RESTAURADO, userId) }
}

/** Corpo do SyncWorker. true = success; false = retry. Sem a flag deste uid roda a união (segura) em vez de puxar. */
suspend fun sincronizar(db: AppDatabase, remoto: Remoto, userId: String, prefs: SharedPreferences): Boolean = try {
    val restaurado = prefs.getString(RESTAURADO, null) == userId
    if (!restaurado) restaurarEMarcar(db, remoto, userId, prefs)
    processarFila(db.dao(), remoto, userId).also { if (it && restaurado) puxar(db, remoto, userId) }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    false
}

/** Limpa antes de deslogar: se a limpeza falha, o erro sobe e o usuário continua logado, nunca deslogado com dados da conta no aparelho. */
// NonCancellable: cancelar entre os dois passos deixaria o aparelho limpo mas logado, ou o contrário.
suspend fun limparESair(limpar: suspend () -> Unit, sair: suspend () -> Unit) = withContext(NonCancellable) {
    limpar()
    sair()
}

/** D15: apaga o Room inteiro (8 tabelas + fila), grava o seed de novo e zera a flag, numa transação só. */
// soComFilaVazia: o Sair checa na mesma transação, para nenhuma alteração não enviada sumir entre a checagem e a limpeza.
suspend fun limparAparelho(db: AppDatabase, prefs: SharedPreferences, soComFilaVazia: Boolean = false) {
    db.withTransaction {
        if (soComFilaVazia) check(db.dao().fila().isEmpty()) { "Há alterações não enviadas" }
        val sql = db.openHelper.writableDatabase
        listOf("escala_dia", "escala_anterior", "batida", "abono", "feriado", "config_violacao", "aviso_lido", "config_app", "fila_sync").forEach { sql.execSQL("DELETE FROM $it") }
        AppDatabase.semear(sql)
    }
    prefs.edit { remove(RESTAURADO) }
}

/** D14 offline-first: RefreshFailure (ex.: offline com token vencido) segue logado com a sessão salva; só NotAuthenticated vai ao login. */
suspend fun emailDaSessao(status: SessionStatus, emailSalvo: suspend () -> String?): String? = when (status) {
    is SessionStatus.Authenticated -> status.session.user?.email
    is SessionStatus.RefreshFailure -> emailSalvo()
    is SessionStatus.NotAuthenticated, is SessionStatus.Initializing -> null
}

// Composição usada pela Nuvem, aqui para os testes exercitarem a mesma trava e as mesmas opções da produção.

/** Corpo do SyncWorker. uid lido dentro da trava: depois de um Sair que esperou a trava, já não há sessão. null = sem sessão. */
suspend fun rodarSync(db: AppDatabase, remoto: Remoto, prefs: SharedPreferences, userId: suspend () -> String?): Boolean? =
    travaSync.withLock { userId()?.let { sincronizar(db, remoto, it, prefs) } }

/** Sair do ContaCard (D15): recusa com fila pendente; limpa Room + seed + flag, depois a sessão. */
suspend fun sairELimparAparelho(db: AppDatabase, prefs: SharedPreferences, sair: suspend () -> Unit) =
    travaSync.withLock { limparESair({ limparAparelho(db, prefs, soComFilaVazia = true) }, sair) }

suspend fun excluirContaELimpar(rpc: suspend () -> Unit, db: AppDatabase, prefs: SharedPreferences, sair: suspend () -> Unit) =
    travaSync.withLock { apagarConta(rpc, { limparAparelho(db, prefs) }, sair) }

suspend fun restaurarAposLogin(db: AppDatabase, remoto: Remoto, prefs: SharedPreferences, userId: suspend () -> String?, sair: suspend () -> Unit) =
    travaSync.withLock { restaurarOuSair({ restaurarEMarcar(db, remoto, requireNotNull(userId()), prefs) }, sair) }
