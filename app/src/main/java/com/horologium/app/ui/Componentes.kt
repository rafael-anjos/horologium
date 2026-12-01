package com.horologium.app.ui

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.horologium.app.ui.theme.Horologium
import com.horologium.app.ui.theme.HorologiumColors

// Peças do protótipo usadas por mais de uma tela (.card, .chip, .seg/.fchip, .ib e ícones do <defs>).
internal val CardShape = RoundedCornerShape(25.dp)
internal fun Modifier.card(c: HorologiumColors) = shadow(c.sombra, CardShape).clip(CardShape).background(c.surface)

internal val IcChr = traco("chr", "M9 6l6 6-6 6")
internal val IcPlay = traco("play", "M7 4.5v15a1 1 0 0 0 1.5.9l12-7.5a1 1 0 0 0 0-1.8l-12-7.5A1 1 0 0 0 7 4.5z")
internal val IcFood = traco("food", "M7 3v8a3 3 0 0 0 3 3v7M4 3v6a3 3 0 0 0 3 3M10 3v8", "M18 21V3c-2.5 1-4 3.5-4 7v4h4")
internal val IcFlag = traco("flag", "M5 21V4M5 4h11l-2 4 2 4H5")
internal val IcRet = traco("ret", "M4 4v6a4 4 0 0 0 4 4h12M16 10l4 4-4 4")
internal val IcMinus = traco("minus", "M5 12h14")
internal val IcPlus = traco("plus", "M12 5v14M5 12h14")

@Composable
internal fun Chip(texto: String, cor: Color = Horologium.colors.muted, modifier: Modifier = Modifier) = Text(
    texto, color = cor, style = MaterialTheme.typography.bodySmall,
    modifier = modifier.clip(CircleShape).background(Horologium.colors.soft).padding(horizontal = 10.dp, vertical = 4.dp),
)

/** `.seg` (trilho único) ou `.fchip` ([chips]): opções exclusivas num grupo rotulado. */
@Composable
internal fun <T> Segmentado(rotulo: String, opcoes: List<Pair<T, String>>, atual: T, chips: Boolean = false, onSelect: (T) -> Unit) {
    val c = Horologium.colors
    Row(
        (if (chips) Modifier else Modifier.fillMaxWidth().clip(CircleShape).background(c.soft).padding(4.dp))
            .selectableGroup().semantics { contentDescription = rotulo },
        horizontalArrangement = Arrangement.spacedBy(if (chips) 8.dp else 4.dp),
    ) {
        opcoes.forEach { (v, t) ->
            val sel = v == atual
            Box(
                (if (chips) Modifier else Modifier.weight(1f)).heightIn(min = 48.dp).clip(CircleShape)
                    .background(if (sel) c.pri else if (chips) c.soft else Color.Transparent)
                    .selectable(sel, role = Role.RadioButton) { onSelect(v) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) { Text(t, color = if (sel) c.onpri else c.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1) }
        }
    }
}

/** `.ib` com alvo de 48dp. */
@Composable
internal fun BotaoIcone(icone: ImageVector, desc: String, habilitado: Boolean = true, onClick: () -> Unit) {
    val c = Horologium.colors
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(c.soft)
            .clickable(enabled = habilitado, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) { Icon(icone, null, tint = if (habilitado) c.ink else c.muted.copy(alpha = .5f), modifier = Modifier.size(20.dp)) }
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
