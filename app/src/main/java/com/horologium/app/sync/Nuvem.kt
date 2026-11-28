package com.horologium.app.sync

import com.horologium.app.data.AppDatabase
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject

/** Supabase (só anon key; RLS isola por usuário). Sessão persistida pelo SessionManager padrão do auth-kt. */
class Nuvem(url: String, anonKey: String, private val db: AppDatabase) : Remoto {
    private val client = createSupabaseClient(url, anonKey) {
        install(Auth)
        install(Postgrest)
    }
    private val auth = client.auth

    override suspend fun upsert(tabela: String, linha: JsonObject, onConflict: String) {
        client.from(tabela).upsert(linha) { this.onConflict = onConflict }
    }

    override suspend fun delete(tabela: String, filtros: Map<String, String>) {
        client.from(tabela).delete { filter { filtros.forEach { (k, v) -> eq(k, v) } } }
    }

    override suspend fun select(tabela: String, userId: String, ordem: List<String>, de: Long, ate: Long): List<JsonObject> =
        client.from(tabela).select {
            filter { eq("user_id", userId) }
            ordem.forEach { order(it, Order.ASCENDING) }
            range(de, ate)
        }.decodeList<JsonObject>()

    /** E-mail da sessão atual; null = sem sessão. Não emite enquanto a sessão salva carrega (evita piscar o login). */
    val email: Flow<String?> = auth.sessionStatus.filter { it !is SessionStatus.Initializing }
        .map { (it as? SessionStatus.Authenticated)?.session?.user?.email }

    suspend fun userId(): String? {
        auth.awaitInitialization() // sessão salva é carregada de forma assíncrona
        return auth.currentUserOrNull()?.id
    }

    suspend fun entrar(email: String, senha: String) {
        auth.signInWith(Email) { this.email = email; password = senha }
        aposLogin()
    }

    /**
     * false = conta criada mas sem sessão (confirmação de e-mail ligada no projeto): a restauração fica para o primeiro entrar().
     */
    suspend fun criarConta(email: String, senha: String): Boolean {
        auth.signUpWith(Email) { this.email = email; password = senha }
        if (auth.currentSessionOrNull() == null) return false
        aposLogin()
        return true
    }

    /** Dados locais ficam no aparelho. Sem rede o signOut falha; a sessão local é limpa mesmo assim. */
    suspend fun sair() {
        runCatching { auth.signOut() }
        auth.clearSession()
    }

    /** Play Store: apaga a conta e o backup (cascade no Postgres, migration 0002). */
    suspend fun excluirConta() = apagarConta({ client.postgrest.rpc("excluir_conta") }, db.dao()::limparFila, ::sair)

    // O worker é disparado pela observação da fila no Application (restaurar sempre enfileira).
    private suspend fun aposLogin() = restaurarOuSair({ restaurar(db, this, requireNotNull(userId())) }, { sair() })
}
