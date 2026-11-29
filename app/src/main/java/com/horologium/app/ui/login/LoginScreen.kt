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
import androidx.compose.runtime.SideEffect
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
import com.horologium.app.sync.FalhaRestauracao
import kotlinx.coroutines.flow.Flow
import com.horologium.app.ui.card
import com.horologium.app.ui.theme.Horologium
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** D14: sem sessão só o login é composto ([app] fica fora da árvore, o TalkBack não alcança a Home); sessão carregando = só o fundo. */
@Composable
internal fun GateLogin(
    emailFlow: Flow<String?>,
    entrar: suspend (String, String) -> Unit, criarConta: suspend (String, String) -> Boolean, redefinir: suspend (String) -> Unit,
    app: @Composable () -> Unit,
) {
    val email by emailFlow.collectAsState(initial = "") // "" = sessão ainda carregando
    // Trava aberto: só fechar() tira a tela. Durante o entrar o e-mail muda, e sair da composição cancelaria a restauração.
    var travado by remember { mutableStateOf(false) }
    when {
        travado || email == null -> {
            SideEffect { travado = true }
            LoginScreen(entrar, criarConta, redefinir) { travado = false }
        }
        email == "" -> Surface(Modifier.fillMaxSize(), color = Horologium.colors.bg) {}
        else -> app()
    }
}

/** [criarConta] devolve false quando a conta foi criada mas falta confirmar o e-mail. [fechar] só depois de entrar. */
@Composable
fun LoginScreen(
    entrar: suspend (String, String) -> Unit, criarConta: suspend (String, String) -> Boolean, redefinir: suspend (String) -> Unit,
    fechar: () -> Unit,
) {
    val c = Horologium.colors
    var email by rememberSaveable { mutableStateOf("") }
    var senha by remember { mutableStateOf("") } // senha fora do Bundle salvo
    var carregando by remember { mutableStateOf(false) }
    var erro by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var tentar by remember { mutableStateOf<(() -> Unit)?>(null) }
    // shortcut: rotação durante o login cancela e desloga (decisão c), mover a ação para o ViewModel se incomodar
    val scope = rememberCoroutineScope()

    fun rodar(falha: String, comSenha: Boolean = true, acao: suspend () -> Unit) {
        // Sem guard de carregando: botões e campo de senha (dono do Done) ficam desabilitados enquanto a ação roda.
        if ('@' !in email) { erro = if (comSenha) "Informe o e-mail e uma senha com pelo menos 6 caracteres." else "Informe o e-mail para redefinir a senha."; return }
        if (comSenha && senha.length < 6) { erro = "Informe o e-mail e uma senha com pelo menos 6 caracteres."; return }
        carregando = true; erro = null; info = null; tentar = null
        scope.launch {
            try {
                acao()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FalhaRestauracao) {
                erro = "Não foi possível baixar seus dados. Verifique a conexão e tente de novo."
                tentar = { rodar(falha, comSenha, acao) }
            } catch (e: Exception) {
                erro = falha
            } finally {
                carregando = false
            }
        }
    }

    val doEntrar = { rodar("Não foi possível entrar. Confira o e-mail, a senha e a conexão.") { entrar(email, senha); fechar() } }
    // D14: parado, Voltar segue para o sistema e fecha o app; só engole durante o entrar/restaurar, que sair da tela cancelaria.
    BackHandler(enabled = carregando) {}
    Surface(Modifier.fillMaxSize(), color = c.bg) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(horizontal = 13.dp, vertical = 48.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("Horologium", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
                Text("Entre com sua conta para usar o Horologium. Seus registros ficam salvos no aparelho e na nuvem.", style = MaterialTheme.typography.bodyMedium, color = c.muted)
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
                TextButton(
                    { rodar("Não foi possível enviar o link. Verifique a conexão e tente de novo.", comSenha = false) {
                        redefinir(email); info = "Enviamos um link para redefinir a senha."
                    } },
                    Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !carregando,
                ) {
                    Text("Esqueci a senha", color = if (carregando) c.muted.copy(alpha = 0.38f) else c.muted, style = MaterialTheme.typography.bodyMedium)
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
