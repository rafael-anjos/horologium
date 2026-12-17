package com.horologium.app.ui.login

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.horologium.app.domain.Paleta
import com.horologium.app.domain.Tema
import com.horologium.app.sync.FalhaRestauracao
import com.horologium.app.ui.Botao
import com.horologium.app.ui.Campo
import com.horologium.app.ui.IcLock
import com.horologium.app.ui.IcMail
import com.horologium.app.ui.theme.Display
import com.horologium.app.ui.theme.Horologium
import com.horologium.app.ui.theme.HorologiumTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** D14: sem sessão só o login é composto ([app] fica fora da árvore, o TalkBack não alcança a Home); sessão carregando = só o fundo. */
@Composable
internal fun GateLogin(
    emailFlow: Flow<String?>,
    entrar: suspend (String, String) -> Unit, criarConta: suspend (String, String) -> Boolean, redefinir: suspend (String) -> Unit,
    tema: Tema = Tema.SISTEMA, paleta: Paleta = Paleta.LIMA, app: @Composable () -> Unit,
) {
    val email by emailFlow.collectAsState(initial = "") // "" = sessão ainda carregando
    // Trava aberto: só fechar() tira a tela. Durante o entrar o e-mail muda, e sair da composição cancelaria a restauração.
    var travado by remember { mutableStateOf(false) }
    val acesso = travado || email == null
    // D32: o acesso é sempre Lima claro; as cores da conta entram junto com o app.
    HorologiumTheme(if (acesso) Tema.CLARO else tema, if (acesso) Paleta.LIMA else paleta, ceu = acesso) {
        when {
            acesso -> {
                SideEffect { travado = true }
                LoginScreen(entrar, criarConta, redefinir) { travado = false }
            }
            email == "" -> Surface(Modifier.fillMaxSize(), color = Horologium.colors.bg) {}
            else -> app()
        }
    }
}

private enum class Modo(val titulo: String, val sub: String?, val forma: Forma) {
    LOGIN("Hora de entrar", "Use seu e-mail e senha para bater o ponto.", Forma.RELOGIO),
    CADASTRO("Crie sua conta", "Cada caractere da senha acende uma estrela do relógio.", Forma.RELOGIO),
    RECUPERAR("Esqueceu a senha?", "Enviamos um link para você criar outra.", Forma.CHAVE),
    ENVIADO("Verifique seu e-mail", null, Forma.CARTA),
}
private enum class Qual { EMAIL, SENHA, CONFIRMAR }

/** D32: login, cadastro, recuperar senha e link enviado, com o céu em cima e a folha embaixo. [criarConta] devolve false quando falta confirmar o e-mail. [fechar] só depois de entrar. */
@Composable
fun LoginScreen(
    entrar: suspend (String, String) -> Unit, criarConta: suspend (String, String) -> Boolean, redefinir: suspend (String) -> Unit,
    fechar: () -> Unit,
) {
    val c = Horologium.colors
    var modo by rememberSaveable { mutableStateOf(Modo.LOGIN) }
    var email by rememberSaveable { mutableStateOf("") }
    var senha by remember { mutableStateOf("") } // senhas fora do Bundle salvo
    var confirmar by remember { mutableStateOf("") }
    var carregando by remember { mutableStateOf(false) }
    var erro by remember { mutableStateOf<String?>(null) }
    var enviado by rememberSaveable { mutableStateOf("") }
    var tentar by remember { mutableStateOf<(() -> Unit)?>(null) }
    var invalido by remember { mutableStateOf<Qual?>(null) }
    val foco = remember { Qual.entries.associateWith { FocusRequester() } }
    // shortcut: rotação durante o login cancela e desloga (decisão c), mover a ação para o ViewModel se incomodar
    val scope = rememberCoroutineScope()

    fun ir(para: Modo) { modo = para; erro = null; tentar = null; invalido = null; senha = ""; confirmar = "" }

    /** Marca o campo (isError, lido pelo TalkBack) e leva o foco até ele. */
    fun invalidar(campo: Qual, msg: String) { erro = msg; tentar = null; invalido = campo; foco.getValue(campo).requestFocus() }

    fun rodar(falha: String, acao: suspend () -> Unit) {
        // Sem guard de carregando: botões e campos (donos do Done) ficam desabilitados enquanto a ação roda.
        carregando = true; erro = null; tentar = null; invalido = null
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

    val doEntrar = {
        val campo = if ('@' !in email) Qual.EMAIL else if (senha.length < 6) Qual.SENHA else null
        if (campo != null) invalidar(campo, "Informe o e-mail e uma senha com pelo menos 6 caracteres.")
        else rodar("Não foi possível entrar. Confira o e-mail, a senha e a conexão.") { entrar(email, senha); fechar() }
    }
    val doCadastrar = {
        when {
            '@' !in email -> invalidar(Qual.EMAIL, "Informe um e-mail válido.")
            senha.length < 6 -> invalidar(Qual.SENHA, "A senha precisa ter pelo menos 6 caracteres.")
            senha != confirmar -> invalidar(Qual.CONFIRMAR, "As senhas não coincidem.")
            else -> rodar("Não foi possível criar a conta. Verifique a conexão ou use outro e-mail.") {
                if (criarConta(email, senha)) fechar()
                else {
                    enviado = "Enviamos um link de confirmação para $email. Abra o link para ativar a conta e depois entre com seu e-mail e senha."
                    ir(Modo.ENVIADO)
                }
            }
        }
    }
    val doRecuperar = {
        if ('@' !in email) invalidar(Qual.EMAIL, "Informe um e-mail válido.")
        else rodar("Não foi possível enviar o link. Verifique a conexão e tente de novo.") {
            redefinir(email)
            enviado = "Enviamos um link para redefinir a senha para $email."
            ir(Modo.ENVIADO)
        }
    }
    // D14: no login parado, Voltar segue para o sistema e fecha o app; só engole durante o entrar/restaurar, que sair da tela cancelaria.
    BackHandler(enabled = carregando) {}
    BackHandler(enabled = !carregando && modo != Modo.LOGIN) { ir(Modo.LOGIN) }
    Surface(Modifier.fillMaxSize(), color = c.hero, contentColor = c.ink) {
        BoxWithConstraints(Modifier.imePadding()) {
            val topo = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
            val ceu by animateDpAsState(topo + if (modo == Modo.CADASTRO) 200.dp else 290.dp, tween(450), label = "ceu")
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Box(Modifier.fillMaxWidth().height(ceu).clipToBounds()) {
                    Ceu(modo.forma, if (modo == Modo.CADASTRO) senha.length.coerceAtMost(ESTRELAS) else ESTRELAS, carregando, Modifier.fillMaxSize().padding(top = topo))
                    Text("Horologium", Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp), color = c.onhero, style = Display.copy(fontSize = 28.sp))
                }
                Box(
                    Modifier.fillMaxWidth().heightIn(min = (this@BoxWithConstraints.maxHeight - ceu).coerceAtLeast(0.dp))
                        .clip(RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)).background(c.surface).navigationBarsPadding(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    AnimatedContent(
                        modo, Modifier.widthIn(max = 440.dp).fillMaxWidth(), label = "modo",
                        transitionSpec = { (fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 12 }) togetherWith fadeOut(tween(120)) },
                    ) { m -> Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(m.titulo, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
                        m.sub?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.muted) }
                        if (m == Modo.ENVIADO) {
                            Text(enviado, style = MaterialTheme.typography.bodyMedium)
                            Text("Não chegou em alguns minutos? Procure também na caixa de spam.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                            Botao("Voltar para o login", null, Modifier.fillMaxWidth()) { ir(Modo.LOGIN) }
                            return@Column
                        }
                        val cadastro = m == Modo.CADASTRO
                        Campo(
                            email, { email = it.trim(); if (invalido == Qual.EMAIL) invalido = null }, "E-mail", IcMail, Modifier.focusRequester(foco.getValue(Qual.EMAIL)),
                            habilitado = !carregando, erro = invalido == Qual.EMAIL, certo = '@' in email,
                            teclado = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = if (m == Modo.RECUPERAR) ImeAction.Done else ImeAction.Next),
                            acoes = KeyboardActions(onDone = { doRecuperar() }),
                        )
                        if (m != Modo.RECUPERAR) Campo(
                            senha, { senha = it; if (invalido == Qual.SENHA) invalido = null }, "Senha", IcLock, Modifier.focusRequester(foco.getValue(Qual.SENHA)),
                            habilitado = !carregando, erro = invalido == Qual.SENHA, certo = senha.length >= 6, senha = true,
                            teclado = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (cadastro) ImeAction.Next else ImeAction.Done),
                            acoes = KeyboardActions(onDone = { doEntrar() }),
                        )
                        if (cadastro) {
                            Medidor(senha.length)
                            Campo(
                                confirmar, { confirmar = it; if (invalido == Qual.CONFIRMAR) invalido = null }, "Confirmar senha", IcLock, Modifier.focusRequester(foco.getValue(Qual.CONFIRMAR)),
                                habilitado = !carregando, erro = invalido == Qual.CONFIRMAR, certo = confirmar.length >= 6 && confirmar == senha, senha = true,
                                teclado = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), acoes = KeyboardActions(onDone = { doCadastrar() }),
                            )
                        }
                        if (m == Modo.LOGIN) LinkTexto("Esqueci a senha", !carregando, Modifier.align(Alignment.End)) { ir(Modo.RECUPERAR) }
                        erro?.let {
                            Text(it, color = c.badT, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        }
                        tentar?.let { Botao("Tentar de novo", null, Modifier.fillMaxWidth(), habilitado = !carregando, onClick = it) }
                        when (m) {
                            Modo.CADASTRO -> {
                                Botao("Cadastrar", null, Modifier.fillMaxWidth(), habilitado = !carregando, onClick = doCadastrar)
                                LinkTexto("Já tenho conta: entrar", !carregando, Modifier.align(Alignment.CenterHorizontally)) { ir(Modo.LOGIN) }
                            }
                            Modo.RECUPERAR -> {
                                Botao("Enviar link", null, Modifier.fillMaxWidth(), habilitado = !carregando, onClick = doRecuperar)
                                LinkTexto("Voltar para o login", !carregando, Modifier.align(Alignment.CenterHorizontally)) { ir(Modo.LOGIN) }
                            }
                            else -> {
                                Botao("Entrar", null, Modifier.fillMaxWidth(), habilitado = !carregando, onClick = doEntrar)
                                Botao("Criar conta", null, Modifier.fillMaxWidth(), suave = true, habilitado = !carregando) { ir(Modo.CADASTRO) }
                            }
                        }
                    } }
                }
            }
        }
    }
}

/** O mínimo da senha são 6 caracteres, e a constelação tem 6 estrelas: cada caractere acende uma. */
@Composable
private fun Medidor(n: Int) {
    val c = Horologium.colors
    Row(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(ESTRELAS) { k ->
            val luz by animateFloatAsState(if (k < n) 1f else 0f, spring(dampingRatio = .4f, stiffness = 500f), label = "luz")
            Canvas(Modifier.size(16.dp)) { rotate(luz * 90) { estrela(center, 7.dp.toPx() * (1 + .2f * luz), if (k < n) c.accT else c.bar) } }
        }
        Text(
            when { n == 0 -> "Mínimo de 6 caracteres"; n < 5 -> "Faltam ${6 - n} caracteres"; n == 5 -> "Falta 1 caractere"; else -> "Senha no tamanho certo" },
            Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodySmall, color = c.muted,
        )
    }
}

@Composable
private fun LinkTexto(texto: String, habilitado: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Horologium.colors
    TextButton(onClick, modifier.heightIn(min = 48.dp), enabled = habilitado) {
        Text(texto, color = if (habilitado) c.muted else c.muted.copy(alpha = 0.38f), style = MaterialTheme.typography.bodyMedium, textDecoration = TextDecoration.Underline)
    }
}
