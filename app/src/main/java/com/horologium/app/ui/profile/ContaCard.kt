package com.horologium.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
    ContaConteudo(email, pendentes, sair = { scope.launch { nuvem.sair() } }, tentar = { enfileirarSync(ctx) })
}

/** [email] null = deslogado. */
@Composable
internal fun ContaConteudo(email: String?, pendentes: Int, sair: () -> Unit, tentar: () -> Unit) {
    val c = Horologium.colors
    var aguardar by remember { mutableStateOf(false) }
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
            BotaoSecundario("Sair") { if (pendentes > 0) aguardar = true else sair() }
        }
    }
}
