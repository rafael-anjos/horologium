package com.horologium.app.ui

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.horologium.app.ui.theme.Horologium
import com.horologium.app.ui.theme.HorologiumColors
import kotlinx.coroutines.launch

// Peças do protótipo usadas por mais de uma tela (.card, .chip, .seg/.fchip, .ib e ícones do <defs>).
internal val CardShape = RoundedCornerShape(25.dp)
internal fun Modifier.card(c: HorologiumColors, fundo: Color = c.surface) = shadow(c.sombra, CardShape).clip(CardShape).background(fundo)

internal val IcChr = traco("chr", "M9 6l6 6-6 6")
internal val IcPlay = traco("play", "M7 4.5v15a1 1 0 0 0 1.5.9l12-7.5a1 1 0 0 0 0-1.8l-12-7.5A1 1 0 0 0 7 4.5z")
internal val IcFood = traco("food", "M7 3v8a3 3 0 0 0 3 3v7M4 3v6a3 3 0 0 0 3 3M10 3v8", "M18 21V3c-2.5 1-4 3.5-4 7v4h4")
internal val IcFlag = traco("flag", "M5 21V4M5 4h11l-2 4 2 4H5")
internal val IcRet = traco("ret", "M4 4v6a4 4 0 0 0 4 4h12M16 10l4 4-4 4")
internal val IcMinus = traco("minus", "M5 12h14")
internal val IcHist = traco("hist", "M3 12a9 9 0 1 0 3-6.7L3 8", "M3 3v5h5", "M12 7v5l3 2")
internal val IcUser = traco("user", "M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0", "M4 21a8 8 0 0 1 16 0")
internal val IcPlus = traco("plus", "M12 5v14M5 12h14")

@Composable
internal fun Chip(
    texto: String, cor: Color = Horologium.colors.muted, modifier: Modifier = Modifier,
    fundo: Color = if (cor == Horologium.colors.muted) Horologium.colors.soft else cor.copy(alpha = .1f),
) = Text(
    texto, color = cor, style = MaterialTheme.typography.bodySmall,
    modifier = modifier.clip(CircleShape).background(fundo).padding(horizontal = 10.dp, vertical = 4.dp),
)

/** Selo de ícone (D28): círculo no tom claro do destaque, ou no tom de [cor] quando ela tem significado (aviso, falta). */
@Composable
internal fun Selo(
    icone: ImageVector, cor: Color = Horologium.colors.accT, tam: Dp = 32.dp,
    fundo: Color = if (cor == Horologium.colors.accT) Horologium.colors.tint else cor.copy(alpha = .12f),
) = Box(Modifier.size(tam).clip(CircleShape).background(fundo), contentAlignment = Alignment.Center) {
    Icon(icone, null, tint = cor, modifier = Modifier.size(if (tam > 32.dp) 20.dp else 18.dp))
}

/** `.seg`: opções exclusivas num trilho rotulado; o marcador desliza até a escolhida. */
@Composable
internal fun <T> Segmentado(rotulo: String, opcoes: List<Pair<T, String>>, atual: T, onSelect: (T) -> Unit) {
    val c = Horologium.colors
    val pos = animateFloatAsState(opcoes.indexOfFirst { it.first == atual }.toFloat(), spring(dampingRatio = .75f, stiffness = 450f), label = "seg")
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).background(c.soft).padding(4.dp)
            .drawBehind {
                val w = size.width / opcoes.size
                drawRoundRect(c.pri, Offset(pos.value * w, 0f), Size(w, size.height), CornerRadius(size.height / 2))
            }
            .selectableGroup().semantics { contentDescription = rotulo },
    ) {
        opcoes.forEach { (v, t) ->
            val sel = v == atual
            val cor by animateColorAsState(if (sel) c.onpri else c.muted, label = "cor")
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).selectable(sel, role = Role.RadioButton) { onSelect(v) }.padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) { Text(t, color = cor, style = MaterialTheme.typography.bodyMedium, maxLines = 1) }
        }
    }
}

/** D31: 0 = solta, 1 = apertada. Desce sempre até o fim, mesmo num toque rápido, e volta com mola. */
@Composable
internal fun pressao(toque: InteractionSource): State<Float> {
    val p = remember { Animatable(0f) }
    LaunchedEffect(toque) {
        toque.interactions.collect {
            when (it) {
                is PressInteraction.Press -> p.animateTo(1f, tween(70))
                is PressInteraction.Release, is PressInteraction.Cancel -> launch { p.animateTo(0f, spring(dampingRatio = .4f, stiffness = 500f)) }
            }
        }
    }
    return p.asState()
}

/** D31: card ou dia que encolhe no toque. A pressão é lida só no graphicsLayer para não recompor a cada quadro. */
internal fun Modifier.encolhe(p: State<Float>, quanto: Float) = graphicsLayer { scaleX = 1 - quanto * p.value; scaleY = scaleX }

/** D31: a tecla do relógio de ponto. Tem [altura] de espessura embaixo, afunda no toque e, desabilitada, fica travada embaixo. */
@Composable
private fun Modifier.tecla(forma: Shape, altura: Dp, fundo: Color, borda: Color, habilitado: Boolean, onClick: () -> Unit): Modifier {
    val toque = remember { MutableInteractionSource() }
    val p = pressao(toque)
    return clickable(toque, null, habilitado, role = Role.Button, onClick = onClick)
        .padding(bottom = altura)
        .drawBehind { if (habilitado) translate(top = altura.toPx()) { drawOutline(forma.createOutline(size, layoutDirection, this), borda) } }
        .graphicsLayer { translationY = altura.toPx() * if (habilitado) p.value else .6f }
        .clip(forma).background(if (habilitado) fundo else Horologium.colors.soft).indication(toque, LocalIndication.current)
}

private val FormaTecla = RoundedCornerShape(20.dp)

/** `.btn`: principal no destaque, [suave] no tom claro dele, [perigo] para apagar dados. */
@Composable
internal fun Botao(
    texto: String, icone: ImageVector?, modifier: Modifier = Modifier, suave: Boolean = false, habilitado: Boolean = true,
    perigo: Boolean = false, altura: Dp = 52.dp, onClick: () -> Unit,
) {
    val c = Horologium.colors
    val fundo = if (perigo) c.bad.copy(alpha = .1f).compositeOver(c.surface) else if (suave) c.tint else c.acc
    val borda = if (perigo) c.bad.copy(alpha = .26f).compositeOver(c.surface) else if (suave) c.tedge else c.edge
    val fg = if (!habilitado) c.muted else if (perigo) c.badT else if (suave) c.ink else c.onacc
    Row(
        modifier.heightIn(min = altura + 5.dp).tecla(FormaTecla, 5.dp, fundo, borda, habilitado, onClick).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icone?.let { Icon(it, null, tint = fg, modifier = Modifier.size(20.dp)) }
        // Em 360dp "Lançar batida" não cabia e a quebra escondia "batida": sem quebra, encolhe até 12sp.
        BasicText(texto, style = MaterialTheme.typography.labelLarge.copy(color = fg), maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize))
    }
}

/** `.ib` com alvo de 48dp. */
@Composable
internal fun BotaoIcone(icone: ImageVector, desc: String, habilitado: Boolean = true, onClick: () -> Unit) {
    val c = Horologium.colors
    Box(
        Modifier.size(48.dp, 51.dp).semantics { contentDescription = desc }.tecla(CircleShape, 3.dp, c.tint, c.tedge, habilitado, onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icone, null, tint = if (habilitado) c.accT else c.muted.copy(alpha = .5f), modifier = Modifier.size(20.dp)) }
}

/** D30: escala de animação do sistema em 0 = nada se mexe. As APIs animate* já respeitam; as infinitas checam aqui. */
// shortcut: lida uma vez por composição da tela, mudar a escala com o app aberto só vale ao reabrir a tela; observar Settings via ContentObserver se incomodar.
@Composable
internal fun movimentoLigado(): Boolean {
    val cr = LocalContext.current.contentResolver
    return remember(cr) { Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f }
}

/** Fase 0→1 em loop linear de [ms]; parada em 0 sem movimento. Ler só em draw/graphicsLayer para não recompor a cada quadro. */
@Composable
internal fun faseInfinita(ms: Int): State<Float> =
    if (movimentoLigado()) rememberInfiniteTransition("fase").animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing)), "fase")
    else remember { mutableFloatStateOf(0f) }
