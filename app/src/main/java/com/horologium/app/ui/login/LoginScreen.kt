package com.horologium.app.ui.login

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.horologium.app.domain.Dados
import com.horologium.app.sync.FalhaRestauracao
import kotlinx.coroutines.flow.Flow
import com.horologium.app.ui.card
import com.horologium.app.ui.theme.Horologium
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Gate D10 em memória: "Continuar offline" vale até o processo terminar; ContaCard reabre com [pedido]. */
// shortcut: estado global do processo (testes zeram no @Before), mover para o ViewModel se surgir mais de uma Activity
internal object PortaLogin {
    var dispensado by mutableStateOf(false)
    var pedido by mutableStateOf(false)
}

/** D10: abre sozinho só com config Supabase, sem sessão e sem batidas locais. */
@Composable
internal fun GateLogin(
    emailFlow: Flow<String?>, dados: Dados?,
    entrar: suspend (String, String) -> Unit, criarConta: suspend (String, String) -> Boolean,
) {
    val email by emailFlow.collectAsState(initial = "") // "" = sessão ainda carregando
    val gate = !PortaLogin.dispensado && email == null && dados?.batidas?.isEmpty() == true
    // Trava aberto: só fechar() tira a tela. Durante o entrar o e-mail e as batidas mudam, e sair da composição cancelaria a restauração.
    LaunchedEffect(gate) { if (gate) PortaLogin.pedido = true }
    if (PortaLogin.pedido) LoginScreen(entrar, criarConta) { PortaLogin.dispensado = true; PortaLogin.pedido = false }
}

/** [criarConta] devolve false quando a conta foi criada mas falta confirmar o e-mail. */
@Composable
fun LoginScreen(entrar: suspend (String, String) -> Unit, criarConta: suspend (String, String) -> Boolean, fechar: () -> Unit) {
    val c = Horologium.colors
    var email by rememberSaveable { mutableStateOf("") }
    var senha by remember { mutableStateOf("") } // senha fora do Bundle salvo
    var carregando by remember { mutableStateOf(false) }
    var erro by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var tentar by remember { mutableStateOf<(() -> Unit)?>(null) }
    // shortcut: rotação durante o login cancela e desloga (decisão c), mover a ação para o ViewModel se incomodar
    val scope = rememberCoroutineScope()

    fun rodar(falha: String, acao: suspend () -> Unit) {
        // Sem guard de carregando: botões e campo de senha (dono do Done) ficam desabilitados enquanto a ação roda.
        if ('@' !in email || senha.length < 6) { erro = "Informe o e-mail e uma senha com pelo menos 6 caracteres."; return }
        carregando = true; erro = null; info = null; tentar = null
        scope.launch {
            try {
                acao()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FalhaRestauracao) {
                erro = "Não foi possível baixar seus dados. Verifique a conexão e tente de novo."
                tentar = { rodar(falha, acao) }
            } catch (e: Exception) {
                erro = falha
            } finally {
                carregando = false
            }
        }
    }

    val doEntrar = { rodar("Não foi possível entrar. Confira o e-mail, a senha e a conexão.") { entrar(email, senha); fechar() } }
    BackHandler(enabled = !carregando, onBack = fechar)
    Surface(Modifier.fillMaxSize(), color = c.bg) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(horizontal = 13.dp, vertical = 48.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Horologium", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
                Text("Entre para fazer backup e usar seus registros em outro aparelho.", style = MaterialTheme.typography.bodyMedium, color = c.muted)
                Column(Modifier.fillMaxWidth().card(c).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        email, { email = it.trim() }, Modifier.fillMaxWidth(), label = { Text("E-mail") }, singleLine = true,
                        enabled = !carregando,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    )
                    OutlinedTextField(
                        senha, { senha = it }, Modifier.fillMaxWidth(), label = { Text("Senha") }, singleLine = true,
                        enabled = !carregando, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { doEntrar() }),
                    )
                    (erro ?: info)?.let {
                        Text(it, color = if (erro != null) c.badT else c.muted, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    tentar?.let { BotaoPrimario("Tentar de novo", !carregando, it) }
                    BotaoPrimario("Entrar", !carregando, doEntrar)
                    BotaoSecundario("Criar conta", !carregando) {
                        rodar("Não foi possível criar a conta. Verifique a conexão ou use outro e-mail.") {
                            if (criarConta(email, senha)) fechar()
                            else info = "Conta criada. Confirme pelo link enviado ao seu e-mail e depois toque em Entrar."
                        }
                    }
                }
                TextButton(fechar, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !carregando) {
                    Text("Continuar offline", color = c.muted, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** Botão preto do protótipo (amarelo no escuro), alvo ≥ 48dp. */
@Composable
internal fun BotaoPrimario(texto: String, habilitado: Boolean = true, onClick: () -> Unit) {
    val c = Horologium.colors
    Button(
        onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = habilitado, shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = c.pri, contentColor = c.onpri),
    ) { Text(texto, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
internal fun BotaoSecundario(texto: String, habilitado: Boolean = true, onClick: () -> Unit) {
    val c = Horologium.colors
    Button(
        onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = habilitado, shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = c.soft, contentColor = c.ink),
    ) { Text(texto, style = MaterialTheme.typography.bodyMedium) }
}
