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
import com.horologium.app.ui.login.PortaLogin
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
    if (email == "") return // sessão ainda carregando
    val pendentes by remember(app) { app.db.dao().tamanhoFila() }.collectAsState(initial = 0)
    val scope = rememberCoroutineScope()
    ContaConteudo(email, pendentes, sair = { scope.launch { nuvem.sair() } }, tentar = { enfileirarSync(ctx) }, excluir = nuvem::excluirConta)
}

/** [email] null = deslogado. [excluir] lança em falha; o card mostra o erro. */
@Composable
internal fun ContaConteudo(email: String?, pendentes: Int, sair: () -> Unit, tentar: () -> Unit, excluir: suspend () -> Unit) {
    val c = Horologium.colors
    var aguardar by remember { mutableStateOf(false) }
    var confirmar by remember { mutableStateOf(false) }
    var excluindo by remember { mutableStateOf(false) }
    var erro by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    if (confirmar) AlertDialog(
        onDismissRequest = { confirmar = false },
        title = { Text("Excluir conta?") },
        text = { Text("Isso apaga sua conta e o backup na nuvem. Os registros continuam neste aparelho. Não dá para desfazer.") },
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
        if (email == null) {
            Text("Seus registros ficam só neste aparelho.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            BotaoPrimario("Entrar para fazer backup") { PortaLogin.pedido = true }
        } else {
            Text(email, style = MaterialTheme.typography.bodySmall, color = c.muted)
            if (aguardar && pendentes > 0) {
                Text("Aguarde o envio das alterações antes de sair", style = MaterialTheme.typography.bodySmall, color = c.warnT,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                BotaoPrimario("Tentar de novo", onClick = tentar)
            }
            // Decisão (b): sair só com a fila vazia, senão alterações não enviadas ficam presas sem dono.
            // shortcut: sair mantém os dados locais e outra conta que entrar recebe esses dados; limpar o banco ao sair se multi-conta virar requisito.
            BotaoSecundario("Sair", !excluindo) { if (pendentes > 0) aguardar = true else sair() }
            BotaoSecundario(if (excluindo) "Excluindo conta…" else "Excluir conta", !excluindo) { confirmar = true }
            erro?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = c.badT, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }
}
