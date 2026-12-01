package com.horologium.app.ui.login

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import com.horologium.app.ui.faseInfinita
import com.horologium.app.ui.traco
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

private enum class Modo { LOGIN, CADASTRO, ENVIADO }
private enum class Campo { EMAIL, SENHA, CONFIRMAR }

/** Login e cadastro em telas separadas; o link enviado (cadastro ou senha) abre uma tela própria. [criarConta] devolve false quando falta confirmar o e-mail. [fechar] só depois de entrar. */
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
    var invalido by remember { mutableStateOf<Campo?>(null) }
    val foco = remember { Campo.entries.associateWith { FocusRequester() } }
    // shortcut: rotação durante o login cancela e desloga (decisão c), mover a ação para o ViewModel se incomodar
    val scope = rememberCoroutineScope()

    fun ir(para: Modo) { modo = para; erro = null; tentar = null; invalido = null; senha = ""; confirmar = "" }

    /** Marca o campo (isError, lido pelo TalkBack) e leva o foco até ele. */
    fun invalidar(campo: Campo, msg: String) { erro = msg; tentar = null; invalido = campo; foco.getValue(campo).requestFocus() }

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
        val campo = if ('@' !in email) Campo.EMAIL else if (senha.length < 6) Campo.SENHA else null
        if (campo != null) invalidar(campo, "Informe o e-mail e uma senha com pelo menos 6 caracteres.")
        else rodar("Não foi possível entrar. Confira o e-mail, a senha e a conexão.") { entrar(email, senha); fechar() }
    }
    val doCadastrar = {
        when {
            '@' !in email -> invalidar(Campo.EMAIL, "Informe um e-mail válido.")
            senha.length < 6 -> invalidar(Campo.SENHA, "A senha precisa ter pelo menos 6 caracteres.")
            senha != confirmar -> invalidar(Campo.CONFIRMAR, "As senhas não coincidem.")
            else -> rodar("Não foi possível criar a conta. Verifique a conexão ou use outro e-mail.") {
                if (criarConta(email, senha)) fechar()
                else {
                    enviado = "Enviamos um link de confirmação para $email. Abra o link para ativar a conta e depois entre com seu e-mail e senha."
                    ir(Modo.ENVIADO)
                }
            }
        }
    }
    // D14: no login parado, Voltar segue para o sistema e fecha o app; só engole durante o entrar/restaurar, que sair da tela cancelaria.
    BackHandler(enabled = carregando) {}
    BackHandler(enabled = !carregando && modo != Modo.LOGIN) { ir(Modo.LOGIN) }
    val entrada = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrada.animateTo(1f, tween(300, easing = LinearOutSlowInEasing)) }
    Surface(Modifier.fillMaxSize(), color = c.bg) {
        Box(
            Modifier.fillMaxSize()
                // D29: forma desfocada no canto superior direito. Gradiente radial em vez de Modifier.blur: mesmo efeito em todo minSdk (blur só existe no 31+).
                .drawBehind {
                    val centro = Offset(size.width * .9f, size.height * .04f)
                    val raio = size.minDimension * .75f
                    drawCircle(Brush.radialGradient(listOf(c.acc.copy(alpha = .18f), Color.Transparent), centro, raio), raio, centro)
                }
                .safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(horizontal = 13.dp, vertical = 48.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Relogio()
                    Text("Horologium", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
                }
                Text(
                    if (modo == Modo.CADASTRO) "Crie sua conta para usar o Horologium."
                    else "Entre com sua conta para usar o Horologium. Seus registros ficam salvos no aparelho e na nuvem.",
                    style = MaterialTheme.typography.bodyMedium, color = c.muted,
                )
                AnimatedContent(
                    modo,
                    Modifier.fillMaxWidth()
                        .graphicsLayer { alpha = entrada.value; translationY = (1 - entrada.value) * 12.dp.toPx() }
                        .card(c),
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(220)) },
                    label = "modo",
                ) { m -> Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (m == Modo.ENVIADO) {
                        Enviado()
                        Text("Verifique seu e-mail", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                        Text(enviado, style = MaterialTheme.typography.bodyMedium)
                        BotaoPrimario("Voltar para o login") { ir(Modo.LOGIN) }
                        return@Column
                    }
                    val cadastro = m == Modo.CADASTRO
                    if (cadastro) Text("Criar conta", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    OutlinedTextField(
                        email, { email = it.trim(); if (invalido == Campo.EMAIL) invalido = null }, Modifier.fillMaxWidth().focusRequester(foco.getValue(Campo.EMAIL)),
                        label = { Text("E-mail") }, singleLine = true, enabled = !carregando, isError = invalido == Campo.EMAIL,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    )
                    OutlinedTextField(
                        senha, { senha = it; if (invalido == Campo.SENHA) invalido = null }, Modifier.fillMaxWidth().focusRequester(foco.getValue(Campo.SENHA)),
                        label = { Text(if (cadastro) "Senha (mínimo 6 caracteres)" else "Senha") }, singleLine = true,
                        enabled = !carregando, isError = invalido == Campo.SENHA, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (cadastro) ImeAction.Next else ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { doEntrar() }),
                    )
                    if (cadastro) OutlinedTextField(
                        confirmar, { confirmar = it; if (invalido == Campo.CONFIRMAR) invalido = null }, Modifier.fillMaxWidth().focusRequester(foco.getValue(Campo.CONFIRMAR)),
                        label = { Text("Confirmar senha") }, singleLine = true,
                        enabled = !carregando, isError = invalido == Campo.CONFIRMAR, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { doCadastrar() }),
                    )
                    erro?.let {
                        Text(it, color = c.badT, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    tentar?.let { BotaoPrimario("Tentar de novo", !carregando, it) }
                    if (cadastro) {
                        BotaoPrimario("Cadastrar", !carregando, doCadastrar)
                        LinkTexto("Já tenho conta: entrar", !carregando) { ir(Modo.LOGIN) }
                    } else {
                        BotaoPrimario("Entrar", !carregando, doEntrar)
                        LinkTexto("Esqueci a senha", !carregando) {
                            if ('@' !in email) invalidar(Campo.EMAIL, "Informe o e-mail para redefinir a senha.")
                            else rodar("Não foi possível enviar o link. Verifique a conexão e tente de novo.") {
                                redefinir(email)
                                enviado = "Enviamos um link para redefinir a senha para $email."
                                ir(Modo.ENVIADO)
                            }
                        }
                        BotaoSecundario("Criar conta", !carregando) { ir(Modo.CADASTRO) }
                    }
                } }
            }
        }
    }
}

/** Marca: mostrador com borda ink e ponteiro accT, uma volta a cada ~6s. Decorativo. */
@Composable
private fun Relogio() {
    val c = Horologium.colors
    val fase = faseInfinita(6_000)
    Box(
        Modifier.size(32.dp).drawBehind {
            val r = size.minDimension / 2
            drawCircle(c.ink, r - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
            rotate(fase.value * 360f) { // lido no draw: gira sem recompor
                drawLine(c.accT, center, center - Offset(0f, r * .62f), 2.5.dp.toPx(), StrokeCap.Round)
            }
            drawCircle(c.accT, 2.dp.toPx())
        },
    )
}

private val IcMail = traco("mail", "M3 6.5A1.5 1.5 0 0 1 4.5 5h15A1.5 1.5 0 0 1 21 6.5v11a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 17.5z", "M3.5 6l8.5 7 8.5-7")

/** Envelope num círculo pri; o check se desenha (~500ms) ao abrir. Decorativo: o título já diz o que houve. */
@Composable
private fun Enviado() {
    val c = Horologium.colors
    val progresso = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progresso.animateTo(1f, tween(500, delayMillis = 150, easing = LinearOutSlowInEasing)) }
    Box(Modifier.size(104.dp)) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(c.pri), contentAlignment = Alignment.Center) {
            Icon(IcMail, null, tint = c.onpri, modifier = Modifier.size(56.dp))
        }
        Box(
            Modifier.align(Alignment.BottomEnd).size(36.dp).clip(CircleShape).background(c.surface).border(2.dp, c.pri, CircleShape)
                .drawWithCache {
                    val check = Path().apply {
                        moveTo(size.width * .28f, size.height * .52f)
                        lineTo(size.width * .44f, size.height * .68f)
                        lineTo(size.width * .73f, size.height * .36f)
                    }
                    val medida = PathMeasure().apply { setPath(check, false) }
                    val parcial = Path()
                    onDrawBehind {
                        parcial.rewind()
                        medida.getSegment(0f, medida.length * progresso.value, parcial)
                        drawPath(parcial, c.accT, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                },
        )
    }
}

@Composable
private fun LinkTexto(texto: String, habilitado: Boolean, onClick: () -> Unit) {
    val c = Horologium.colors
    TextButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = habilitado) {
        Text(texto, color = if (habilitado) c.muted else c.muted.copy(alpha = 0.38f), style = MaterialTheme.typography.bodyMedium)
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
