package com.horologium.app.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.horologium.app.domain.*
import com.horologium.app.domain.TipoBatida.*
import com.horologium.app.ui.Botao
import com.horologium.app.ui.Chip
import com.horologium.app.ui.IcFlag
import com.horologium.app.ui.IcFood
import com.horologium.app.ui.IcPlay
import com.horologium.app.ui.IcRet
import com.horologium.app.ui.MESES_CURTOS
import com.horologium.app.ui.Selo
import com.horologium.app.ui.Sheet
import com.horologium.app.ui.agoraPorMinuto
import com.horologium.app.ui.card
import com.horologium.app.ui.encolhe
import com.horologium.app.ui.faseInfinita
import com.horologium.app.ui.fm
import com.horologium.app.domain.hhmm
import com.horologium.app.ui.horaDe
import com.horologium.app.ui.mes
import com.horologium.app.domain.nomeDia
import com.horologium.app.ui.pressao
import com.horologium.app.ui.sg
import com.horologium.app.ui.theme.Display
import com.horologium.app.ui.theme.Horologium
import com.horologium.app.ui.theme.HorologiumColors
import com.horologium.app.ui.theme.LocalHorologiumColors
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

// Ícones do <defs> do protótipo.

private fun cheio(nome: String, d: String) = ImageVector.Builder(nome, 24.dp, 24.dp, 24f, 24f)
    .apply { addPath(addPathNodes(d), fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) }.build()

private val IcClockF = cheio("clock-f", "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm1 5a1 1 0 1 0-2 0v5a1 1 0 0 0 .5.9l3 1.8a1 1 0 1 0 1-1.7L13 11.4z")
private val IcCalF = cheio("cal-f", "M8 2a1 1 0 0 1 1 1v1h6V3a1 1 0 1 1 2 0v1h.5A3.5 3.5 0 0 1 21 7.5V18a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V7.5A3.5 3.5 0 0 1 6.5 4H7V3a1 1 0 0 1 1-1zM5 10v8a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-8z")
private val IcWarnF = cheio("warn-f", "M10.3 3.9a2 2 0 0 1 3.4 0l7.9 13.6a2 2 0 0 1-1.7 3H4.1a2 2 0 0 1-1.7-3zM11 9v4a1 1 0 0 0 2 0V9a1 1 0 0 0-2 0zm1 8.5a1.1 1.1 0 1 0 0-2.2 1.1 1.1 0 0 0 0 2.2z")
private val IcMinusF = cheio("minus-f", "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM7.5 11a1 1 0 0 0 0 2h9a1 1 0 0 0 0-2z")
private val IcInboxF = cheio("inbox-f", "M7.3 3h9.4a2 2 0 0 1 1.8 1.1L22 11v7a3 3 0 0 1-3 3H5a3 3 0 0 1-3-3v-7l3.5-6.9A2 2 0 0 1 7.3 3zM4.2 12H8a1 1 0 0 1 .9.6l.7 1.4h4.8l.7-1.4a1 1 0 0 1 .9-.6h3.8l-2.7-5.3a.3.3 0 0 0-.3-.2H7.2a.3.3 0 0 0-.3.2z")

/** Mesma curva --mola da web: passa um pouco do ponto e volta. */
private val Mola = CubicBezierEasing(.34f, 1.7f, .5f, 1f)

private val fd20 = Display.copy(fontSize = 20.sp, lineHeight = 22.sp)

@Composable
fun HomeScreen(
    dados: Dados?,
    hoje: LocalDate,
    baterPonto: (TipoBatida, (Batida) -> Unit) -> Unit,
    excluirBatida: (String) -> Unit,
    snack: SnackbarHostState,
    abertura: Boolean = false,
    relogio: Flow<LocalDateTime> = agoraPorMinuto,
    abrir: (Sheet) -> Unit,
) {
    val d = dados ?: return
    val scope = rememberCoroutineScope()
    val avisar: (String, (() -> Unit)?) -> Unit = { msg, desfazer ->
        scope.launch {
            snack.currentSnackbarData?.dismiss() // a nova batida substitui o aviso anterior
            val r = snack.showSnackbar(msg, if (desfazer != null) "Desfazer" else null, duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) desfazer?.invoke()
        }
    }
    // D31: na entrada no app os dias surgem em ordem e as barras crescem. Uma animação só, lida no desenho.
    val abre = remember { Animatable(if (abertura) 0f else 1f) }
    LaunchedEffect(Unit) { abre.animateTo(1f, tween(800, easing = LinearEasing)) }
    val dias = remember(d, hoje) { resumos(periodo(d.config, hoje), hoje, d) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 13.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val bater: (TipoBatida) -> Unit = { tipo ->
            baterPonto(tipo) { b ->
                // D38: a tela já passou para hoje; o aviso conta como terminou a jornada de ontem.
                val texto = if (b.tipo == FIM && b.diaSeguinte) "${hhmm(b.horario)}. Jornada de ontem finalizada: ${fm(trabalhadoMin(d.batidas.filter { it.dataJornada == b.dataJornada } + b))}"
                else horaDe(b)
                avisar("Batida registrada às $texto") { excluirBatida(b.id) }
            }
        }
        var confirmarNovoDia by remember { mutableStateOf(false) }
        if (confirmarNovoDia) AlertDialog(
            onDismissRequest = { confirmarNovoDia = false },
            title = { Text("Iniciar novo dia?") },
            text = { Text("A jornada de ontem fica sem finalizar e o início de hoje é registrado agora. Você pode lançar o fim de ontem depois, no Histórico.") },
            confirmButton = { TextButton({ confirmarNovoDia = false; bater(INICIO) }) { Text("Iniciar", color = Horologium.colors.ink) } },
            dismissButton = { TextButton({ confirmarNovoDia = false }) { Text("Cancelar", color = Horologium.colors.ink) } },
        )
        val hero = Horologium.colors.noHero()
        CompositionLocalProvider(LocalHorologiumColors provides hero, LocalContentColor provides hero.ink) {
            CardHoje(d, hoje, relogio, bater) { confirmarNovoDia = true }
        }
        Stats(remember(dias) { resumoPeriodo(dias) })
        CardPeriodo(d.config, hoje, dias, abre.asState(), abrir) { avisar(it, null) }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            CardAvisos(d, hoje) { abrir(Sheet.Avisos) }
            CardSemana(d, hoje, abre.asState()) { abrir(Sheet.Semana) }
        }
    }
}

@Composable
private fun CardHoje(d: Dados, hoje: LocalDate, relogio: Flow<LocalDateTime>, bater: (TipoBatida) -> Unit, novoDia: () -> Unit) {
    val c = Horologium.colors
    val bs = remember(d.batidas, hoje) { d.batidas.filter { it.dataJornada == hoje }.sortedBy { it.horario } }
    val proximas = remember(bs) { proximasBatidas(bs) }
    val dia = remember(d, hoje) { resumos(Periodo(hoje, hoje), hoje, d).single() }
    val encerrada = proximas.isEmpty()
    val agora by relogio.collectAsStateWithLifecycle(LocalDateTime.now()) // relógio e trabalhadas: só este card recompõe, por minuto
    val vivo = trabalhadoAoVivoMin(bs, agora)
    val data = agora.toLocalDate() // a do relógio, sempre real; [hoje] é a da jornada (D38)
    val deOntem = hoje < data && bs.isNotEmpty() && bs.none { it.tipo == FIM }

    Column(Modifier.fillMaxWidth().card(c).padding(21.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text(nomeDia(data.dayOfWeek), color = c.muted)
                Relogio(hhmm(agora))
                Text("${data.dayOfMonth} de ${mes(data)} de ${data.year}", color = c.muted)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(fm(vivo), style = fd20)
                Text(if (deOntem) "trabalhadas" else "trabalhadas hoje", style = MaterialTheme.typography.bodySmall, color = c.muted)
                if (encerrada) {
                    val s = dia.saldoMin
                    Chip(
                        when { s > 0 -> "Hora extra ${sg(s)}"; s < 0 -> "Hora falta ${sg(s)}"; else -> "Jornada cumprida" },
                        c.ink, Modifier.padding(top = 4.dp), c.soft,
                    )
                }
            }
        }
        if (deOntem) Chip("Jornada iniciada ontem", c.ink, fundo = c.soft)
        if (bs.isNotEmpty()) Timeline(bs, encerrada)
        if (encerrada) Botao("Jornada encerrada", null, Modifier.fillMaxWidth(), habilitado = false) {}
        else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            proximas.forEach { t ->
                when (t) {
                    INICIO -> Botao("Iniciar expediente", IcPlay, Modifier.weight(1f)) { bater(t) }
                    SAIDA_ALMOCO -> Botao("Intervalo", IcFood, Modifier.weight(1f), suave = true) { bater(t) }
                    RETORNO -> Botao("Retorno", IcRet, Modifier.weight(1f)) { bater(t) }
                    FIM -> Botao("Finalizar", IcFlag, Modifier.weight(1f)) { bater(t) }
                }
            }
        }
        if (deOntem) Botao("Iniciar novo dia", IcPlay, Modifier.fillMaxWidth(), suave = true, onClick = novoDia)
    }
}

/** Hora com os dois-pontos piscando, como num relógio de ponto. O TalkBack lê a hora inteira. */
@Composable
private fun Relogio(hora: String) {
    val fase = faseInfinita(2_000)
    Row(Modifier.clearAndSetSemantics { text = AnnotatedString(hora) }) {
        val estilo = MaterialTheme.typography.displaySmall
        Text(hora.substringBefore(":"), style = estilo)
        Text(":", Modifier.graphicsLayer { alpha = if (fase.value < .5f) 1f else .25f }, style = estilo)
        Text(hora.substringAfter(":"), style = estilo)
    }
}

private fun nome(t: TipoBatida) = when (t) { INICIO -> "Início"; SAIDA_ALMOCO -> "Intervalo"; RETORNO -> "Retorno"; FIM -> "Fim" }

@Composable
private fun Timeline(bs: List<Batida>, encerrada: Boolean) {
    // Chave estável por batida: só o checkpoint novo anima ao surgir. O pendente não tem hora embaixo (D28).
    val nos: List<Pair<String, Batida?>> = bs.map { it.id to it } + if (encerrada) emptyList() else listOf("pendente" to null)
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
        nos.forEachIndexed { k, (id, b) ->
            key(id) {
                if (k > 0) Trecho(pendente = b == null)
                if (b == null) Pendente("Próxima batida ainda não registrada") else Checkpoint(b)
            }
        }
    }
}

@Composable
private fun RowScope.Trecho(pendente: Boolean) {
    val c = Horologium.colors
    val fase = if (pendente) faseInfinita(1_000) else null // tracejado em movimento até o próximo checkpoint
    val avanco = remember { Animatable(if (pendente) 1f else 0f) } // o trecho novo avança até a batida
    LaunchedEffect(Unit) { avanco.animateTo(1f, tween(300, easing = LinearOutSlowInEasing)) }
    Box(
        Modifier.weight(1f).padding(top = 5.5.dp).height(3.dp).drawBehind {
            val ext = 12.dp.toPx() // a linha passa por baixo dos nós (margin -12px do protótipo)
            drawLine(
                if (pendente) c.line else c.acc, Offset(-ext, size.height / 2), Offset(-ext + (size.width + 2 * ext) * avanco.value, size.height / 2),
                strokeWidth = if (pendente) 2.dp.toPx() else size.height,
                // fase lida no draw: o quadro redesenha sem recompor
                pathEffect = fase?.let { PathEffect.dashPathEffect(floatArrayOf(6f, 4f), (1 - it.value) * 10f) },
            )
        },
    )
}

@Composable
private fun Pendente(desc: String) {
    val c = Horologium.colors
    Box(
        Modifier.zIndex(1f).size(14.dp).clip(CircleShape).background(c.soft).border(1.5.dp, c.line, CircleShape)
            .clearAndSetSemantics { contentDescription = desc },
    )
}

/** D31: depois que a linha chega, o ponto salta com um eco e a hora é carimbada. */
@Composable
private fun Checkpoint(b: Batida) {
    val desc = "${nome(b.tipo)} às ${horaDe(b)}"
    val c = Horologium.colors
    val salto = remember { Animatable(0f) }
    val eco = remember { Animatable(0f) }
    val carimbo = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { salto.animateTo(1f, tween(450, 220, Mola)) }
        launch { eco.animateTo(1f, tween(700, 300, LinearOutSlowInEasing)) }
        carimbo.animateTo(1f, tween(340, 420, Mola))
    }
    Column(
        Modifier.zIndex(1f).clearAndSetSemantics { contentDescription = desc },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(14.dp).drawBehind {
                val raio = size.minDimension / 2
                if (eco.value > 0f && eco.value < 1f) drawCircle(c.acc.copy(alpha = 1 - eco.value), raio * (1 + 2.4f * eco.value), style = Stroke(2.dp.toPx()))
                drawCircle(c.acc, raio * salto.value)
            },
        )
        Text(
            hhmm(b.horario), style = MaterialTheme.typography.bodyMedium, color = c.ink,
            modifier = Modifier.graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha // sem camada própria: ampliada, a hora não é cortada
                val v = carimbo.value
                alpha = v.coerceIn(0f, 1f); scaleX = 2.4f - 1.4f * v; scaleY = scaleX; rotationZ = -14f * (1 - v)
            },
        )
        // Largura 0: o texto não afasta o ponto das linhas ao lado.
        if (b.diaSeguinte) Text("(dia\nseguinte)", Modifier.width(0.dp).wrapContentWidth(unbounded = true), style = MaterialTheme.typography.bodySmall, color = c.muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Stats(r: ResumoPeriodo) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Stat(IcClockF, sg(r.saldoMin), "saldo", destaque = true)
        Stat(IcCalF, "${r.diasTrabalhados}", if (r.diasTrabalhados == 1) "dia trabalhado" else "dias trabalhados")
        Stat(IcWarnF, "${r.violacoes}", "violações")
    }
}

@Composable
private fun RowScope.Stat(icone: ImageVector, valor: String, rotulo: String, destaque: Boolean = false) {
    val c = Horologium.colors
    Column(
        Modifier.weight(1f).fillMaxHeight().card(c, if (destaque) c.tint else c.surface).padding(horizontal = 8.dp, vertical = 14.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (destaque) Selo(icone, c.onacc, fundo = c.acc) else Selo(icone)
        BasicText(
            valor, maxLines = 1,
            style = MaterialTheme.typography.headlineLarge.copy(color = c.ink, lineHeight = 32.sp, textAlign = TextAlign.Center),
            autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 32.sp),
        )
        Text(rotulo, style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardPeriodo(config: ConfigApp, hoje: LocalDate, dias: List<ResumoDia>, abre: State<Float>, abrir: (Sheet) -> Unit, avisar: (String) -> Unit) {
    val c = Horologium.colors
    if (dias.isEmpty()) return
    val ini = dias.first().data
    val titulo = if (config.periodoModo == PeriodoModo.ULTIMOS_30) "Últimos 30 dias"
    else "${ini.dayOfMonth} ${MESES_CURTOS[ini.monthValue - 1]} – ${dias.last().data.dayOfMonth} ${MESES_CURTOS[dias.last().data.monthValue - 1]}"
    val trabalhados = dias.count { it.batidas.isNotEmpty() }
    var sel by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    val selDia = dias.firstOrNull { it.data == sel }
    val peek = selDia?.let { r ->
        val saldo = if (r.estado in setOf(EstadoDia.POSITIVO, EstadoDia.NEGATIVO, EstadoDia.SEM_LANCAMENTO)) " ${sg(r.saldoMin)}" else ""
        "${nomeDia(r.data.dayOfWeek).take(3).lowercase()}, ${r.data.dayOfMonth} ${MESES_CURTOS[r.data.monthValue - 1]} · ${r.estado.texto}$saldo"
    } ?: "Toque num dia para ver os detalhes"
    val celulas: List<ResumoDia?> = List(ini.dayOfWeek.value % 7) { null } + dias // domingo = coluna 0

    Column(Modifier.fillMaxWidth().card(c).padding(21.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(titulo, style = MaterialTheme.typography.bodyMedium)
            Text(if (trabalhados == 1) "1 dia trabalhado" else "$trabalhados dias trabalhados", style = MaterialTheme.typography.bodyMedium, color = c.muted)
        }
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
            "DSTQQSS".forEach {
                Text("$it", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = c.muted, textAlign = TextAlign.Center)
            }
        }
        // shortcut: pílula ~42dp de largura em telas de 360dp (alvos contíguos de 48dp de altura); reduzir colunas/padding se a auditoria de acessibilidade pedir
        celulas.chunked(7).forEachIndexed { l, semana ->
            Row(Modifier.fillMaxWidth()) {
                (0 until 7).forEach { i ->
                    val r = semana.getOrNull(i)
                    if (r == null) Spacer(Modifier.weight(1f))
                    else Pilula(r, r.data == sel, Modifier.weight(1f).graphicsLayer {
                        val v = ((abre.value * (celulas.size + 12) - (l * 7 + i)) / 12).coerceIn(0f, 1f)
                        scaleX = Mola.transform(v); scaleY = scaleX
                    }) {
                        sel = r.data
                        if (r.estado == EstadoDia.FUTURO) avisar("Esse dia ainda não aconteceu") else abrir(Sheet.Dia(r.data)) // D13
                    }
                }
            }
        }
        FlowRow(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Legenda(c.pill, "Trabalhado")
            Legenda(c.ok, "Hora extra")
            Legenda(c.bad, "Falta")
            Legenda(null, "Folga ou feriado")
        }
        Text(
            peek, style = MaterialTheme.typography.bodySmall, color = c.muted,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun Legenda(cor: Color?, texto: String) {
    val c = Horologium.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.size(10.dp).drawBehind {
                if (cor != null) drawCircle(cor)
                else drawCircle(c.line, style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 2f))))
            },
        )
        Text(texto, style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}

/** Visual de `.pill` do protótipo (D4). */
@Composable
private fun Pilula(r: ResumoDia, selecionada: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Horologium.colors
    val desc = "Dia ${r.data.dayOfMonth} de ${mes(r.data)}: ${r.estado.texto}"
    val toque = remember { MutableInteractionSource() }
    Box(
        modifier.height(48.dp).encolhe(pressao(toque), .2f).clip(RoundedCornerShape(14.dp))
            .clickable(toque, LocalIndication.current, role = Role.Button, onClickLabel = "Ver detalhes", onClick = onClick)
            .clearAndSetSemantics { contentDescription = desc } // depois do clickable: mantém clique e papel
            .drawBehind { desenharPilula(r.estado, selecionada, c) },
    )
}

private fun DrawScope.desenharPilula(e: EstadoDia, sel: Boolean, c: HorologiumColors) {
    val h = 30.dp.toPx()
    val w = size.width - 6.dp.toPx()
    val tl = Offset((size.width - w) / 2, (size.height - h) / 2)
    val sz = Size(w, h)
    fun rr(cor: Color, inset: Float = 0f, stroke: Stroke? = null) = drawRoundRect(
        cor, tl + Offset(inset, inset), Size(sz.width - 2 * inset, sz.height - 2 * inset), CornerRadius(h / 2 - inset),
        style = stroke ?: androidx.compose.ui.graphics.drawscope.Fill,
    )
    if (sel) { rr(c.accT, -4.dp.toPx()); rr(c.surface, -2.dp.toPx()) }
    when (e) {
        EstadoDia.FOLGA, EstadoDia.FERIADO, EstadoDia.FUTURO, EstadoDia.ANTES_DO_USO ->
            rr(c.line, .5.dp.toPx(), Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
        EstadoDia.ABONO -> { rr(c.tint); rr(c.line, .5.dp.toPx(), Stroke(1.dp.toPx())) }
        EstadoDia.SEM_LANCAMENTO -> rr(c.bad, .75.dp.toPx(), Stroke(1.5.dp.toPx()))
        EstadoDia.HOJE -> { rr(c.acc); rr(c.ink, 1.dp.toPx(), Stroke(2.dp.toPx())) }
        else -> rr(c.pill)
    }
    val ponto = when (e) { EstadoDia.POSITIVO -> c.ok; EstadoDia.NEGATIVO, EstadoDia.SEM_LANCAMENTO -> c.bad; else -> null }
    if (ponto != null) {
        val raio = 4.5.dp.toPx()
        val centro = Offset(size.width - 1.dp.toPx() - raio, (size.height - h) / 2 - 3.dp.toPx() + raio)
        drawCircle(c.surface, raio + 2.dp.toPx(), centro)
        drawCircle(ponto, raio, centro)
    }
}

@Composable
private fun RowScope.CardAvisos(d: Dados, hoje: LocalDate, onClick: () -> Unit) {
    val c = Horologium.colors
    val naoLidos = remember(d, hoje) { avisos(hoje, d).filterNot { it.lido } }
    val viol = naoLidos.count { it.tipo in setOf(TipoAviso.ALMOCO_ACIMA, TipoAviso.ALMOCO_ABAIXO, TipoAviso.EXTRA_ACIMA) }
    val falta = naoLidos.count { it.tipo == TipoAviso.HORA_FALTA }
    val semFim = naoLidos.count { it.tipo == TipoAviso.SEM_FINALIZAR }
    CardDuplo(onClick, "Avisos: ${naoLidos.size} não lidos, $viol violações, $falta horas falta, $semFim sem finalizar") {
        Rotulo(IcInboxF, "Avisos")
        Column {
            Text("notificações", style = MaterialTheme.typography.bodySmall, color = c.muted)
            Text("${naoLidos.size}", style = fd20)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Mini(IcWarnF, viol); Mini(IcMinusF, falta); Mini(IcClockF, semFim)
        }
        Spacer(Modifier.weight(1f))
        Botao("Ver todos", null, Modifier.fillMaxWidth(), suave = true, altura = 48.dp, onClick = onClick)
    }
}

@Composable
private fun RowScope.CardSemana(d: Dados, hoje: LocalDate, abre: State<Float>, onClick: () -> Unit) {
    val c = Horologium.colors
    val semana = remember(d, hoje) {
        val dom = hoje.minusDays((hoje.dayOfWeek.value % 7).toLong())
        resumos(Periodo(dom, dom.plusDays(6)), hoje, d)
    }
    val horas = semana.sumOf { it.trabalhadoMin }
    val saldo = semana.sumOf { it.saldoMin }
    CardDuplo(onClick, "Esta semana: ${fm(horas)} trabalhadas, saldo ${sg(saldo)}") {
        Rotulo(IcCalF, "Esta semana")
        Column {
            Text("horas trabalhadas", style = MaterialTheme.typography.bodySmall, color = c.muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                Text(fm(horas), style = fd20)
                Text(sg(saldo), style = MaterialTheme.typography.bodySmall, color = if (saldo < 0) c.badT else if (saldo > 0) c.okT else c.muted)
            }
        }
        Spacer(Modifier.weight(1f))
        // Mesma altura do "Ver todos" (48dp) no pé do card vizinho: 29 + 3 + 16 da letra.
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.Bottom) {
            semana.forEachIndexed { i, r ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    // 10h de trabalho = barra cheia (29dp)
                    if (r.trabalhadoMin > 0) Box(
                        Modifier.graphicsLayer { transformOrigin = TransformOrigin(.5f, 1f); scaleY = abre.value }.width(15.dp).height((29f * r.trabalhadoMin / 600).coerceIn(4f, 29f).dp).clip(RoundedCornerShape(5.dp))
                            .background(if (r.data == hoje) c.pri else c.bar),
                    )
                    Text("${"DSTQQSS"[i]}", style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
            }
        }
    }
}

@Composable
private fun RowScope.CardDuplo(onClick: () -> Unit, desc: String, conteudo: @Composable ColumnScope.() -> Unit) {
    val c = Horologium.colors
    val toque = remember { MutableInteractionSource() }
    Column(
        Modifier.weight(1f).fillMaxHeight().heightIn(min = 150.dp).encolhe(pressao(toque), .04f).card(c)
            .clickable(toque, LocalIndication.current, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = desc } // depois do clickable: mantém clique e papel
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = conteudo,
    )
}

@Composable
private fun Rotulo(icone: ImageVector, texto: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Selo(icone)
        Text(texto, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Mini(icone: ImageVector, n: Int) {
    val c = Horologium.colors
    Row(
        Modifier.clip(CircleShape).background(c.soft).padding(horizontal = 5.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icone, null, tint = c.accT, modifier = Modifier.size(14.dp))
        Text("$n", style = MaterialTheme.typography.bodyMedium)
    }
}
