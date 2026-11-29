package com.horologium.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.horologium.app.HorologiumApplication
import com.horologium.app.sync.enfileirarSync
import com.horologium.app.ui.card
import com.horologium.app.ui.login.BotaoPrimario
import com.horologium.app.ui.login.BotaoSecundario
import com.horologium.app.ui.theme.Horologium
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Conta e sincronização. Sem config Supabase não aparece (sync desativado). */
@Composable
fun ContaCard() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as? HorologiumApplication ?: return
    val nuvem = app.nuvem ?: return
    val email by remember(nuvem) { nuvem.email }.collectAsState(initial = "")
    val e = email ?: return // null = deslogado: o gate (D14) já tirou as telas
    if (e == "") return // sessão ainda carregando
    val pendentes by remember(app) { app.db.dao().tamanhoFila() }.collectAsState(initial = null)
    ContaConteudo(e, pendentes, sair = nuvem::sairELimpar, tentar = { enfileirarSync(ctx) }, excluir = nuvem::excluirConta)
}

/** [pendentes] null = fila ainda carregando. [sair] e [excluir] lançam em falha; o card mostra o aviso ou o erro. */
@Composable
internal fun ContaConteudo(email: String, pendentes: Int?, sair: suspend () -> Unit, tentar: () -> Unit, excluir: suspend () -> Unit) {
    val c = Horologium.colors
    var aguardar by remember { mutableStateOf(false) }
    var confirmar by remember { mutableStateOf(false) }
    var excluindo by remember { mutableStateOf(false) }
    var erro by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    if (confirmar) AlertDialog(
        onDismissRequest = { confirmar = false },
        title = { Text("Excluir conta?") },
        text = { Text("Isso apaga sua conta, o backup na nuvem e os registros deste aparelho. Não dá para desfazer.") },
        confirmButton = {
            TextButton({
                confirmar = false; excluindo = true; erro = null
                scope.launch {
                    try {
                        excluir()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        erro = "Não foi possível excluir a conta. Verifique a conexão e tente de novo."
                    } finally {
                        excluindo = false
                    }
                }
            }) { Text("Excluir", color = c.bad) }
        },
        dismissButton = { TextButton({ confirmar = false }) { Text("Cancelar", color = c.ink) } },
    )
    Column(Modifier.fillMaxWidth().card(c).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Conta", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { heading() })
        Text(email, style = MaterialTheme.typography.bodySmall, color = c.muted)
        if (aguardar) {
            Text("Aguarde o envio das alterações antes de sair", style = MaterialTheme.typography.bodySmall, color = c.warnT,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            BotaoPrimario("Tentar de novo", onClick = tentar)
        }
        // Decisão (b): sair só com a fila vazia (contagem conhecida e 0), senão alterações não enviadas se perdem na limpeza (D15).
        BotaoSecundario("Sair", !excluindo) {
            aguardar = pendentes != 0
            if (!aguardar) scope.launch {
                try {
                    sair()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    aguardar = true // sairELimpar recusa se a fila encheu desde a contagem
                }
            }
        }
        BotaoSecundario(if (excluindo) "Excluindo conta…" else "Excluir conta", !excluindo) { confirmar = true }
        erro?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = c.badT, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}
