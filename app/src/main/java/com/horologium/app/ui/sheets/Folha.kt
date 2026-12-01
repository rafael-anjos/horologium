package com.horologium.app.ui.sheets

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import com.horologium.app.ui.theme.Horologium
import com.horologium.app.ui.traco

// Ícones do <defs> do protótipo.
internal val IcX = traco("x", "M6 6l12 12M18 6 6 18")
internal val IcPen = traco("pen", "M4 20h4L19 9a2.8 2.8 0 0 0-4-4L4 16v4z", "M13.5 6.5l4 4")
internal val IcCal = traco("cal", "M6 5h12a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z", "M8 3v4M16 3v4M3 10h18M9 15l2 2 4-4")
internal val IcWarn = traco("warn", "M10.3 3.9 2.4 17.5A2 2 0 0 0 4.1 20.5h15.8a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z", "M12 9v4M12 17h.01")
internal val IcClock = traco("clock", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0", "M12 7v5l3 2")
internal val IcOk = traco("ok", "M5 12.5l4.5 4.5L19 7.5")

/** .ov + .sheet do protótipo: scrim do token, blur do fundo no API 31+, conteúdo rolável. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Folha(fechar: () -> Unit, conteudo: @Composable ColumnScope.() -> Unit) {
    val c = Horologium.colors
    ModalBottomSheet(
        onDismissRequest = fechar,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = 440.dp,
        containerColor = c.surface,
        contentColor = c.ink,
        scrimColor = c.scrim,
        dragHandle = { BottomSheetDefaults.DragHandle(width = 40.dp, height = 4.dp, color = c.line) },
    ) {
        BorrarFundo()
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 21.dp, end = 21.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = conteudo,
        )
    }
}

/** backdrop-filter: blur(14px). A janela do sheet é um diálogo próprio, então o blur fica nela sem tocar no App. */
@Composable
private fun BorrarFundo() {
    if (Build.VERSION.SDK_INT < 31) return
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val raio = with(LocalDensity.current) { 14.dp.roundToPx() }
    SideEffect {
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.attributes = window.attributes.apply { blurBehindRadius = raio }
    }
}

/** head() do protótipo. */
@Composable
internal fun Cabecalho(titulo: String, subtitulo: String, fechar: () -> Unit) {
    val c = Horologium.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            Text(subtitulo, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        IconButton(fechar, Modifier.size(48.dp), colors = IconButtonDefaults.iconButtonColors(containerColor = c.soft)) {
            Icon(IcX, "Fechar", tint = c.ink, modifier = Modifier.size(20.dp))
        }
    }
}

/** .btn / .btn.soft do protótipo. */
@Composable
internal fun Botao(texto: String, icone: ImageVector?, modifier: Modifier = Modifier, suave: Boolean = false, habilitado: Boolean = true, onClick: () -> Unit) {
    val c = Horologium.colors
    val fg = (if (suave) c.ink else c.onpri).copy(alpha = if (habilitado) 1f else .5f)
    Row(
        modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(25.dp)).background(if (suave) c.soft else c.pri)
            .then(if (habilitado) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.semantics(mergeDescendants = true) { disabled(); role = Role.Button })
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icone?.let { Icon(it, null, tint = fg, modifier = Modifier.size(20.dp)) }
        // Em 360dp "Lançar batida" não cabia e a quebra escondia "batida": sem quebra, encolhe até 12sp.
        BasicText(texto, style = MaterialTheme.typography.labelLarge.copy(color = fg), maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize))
    }
}

/** .ic do protótipo: ícone decorativo em círculo suave. */
@Composable
internal fun IconeCirculo(icone: ImageVector, cor: Color) = Row(
    Modifier.size(40.dp).clip(CircleShape).background(Horologium.colors.soft),
    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
) { Icon(icone, null, tint = cor, modifier = Modifier.size(20.dp)) }

/** "Quarta", "Sábado" (WD do protótipo, sem "-feira"). */
internal fun diaCurto(d: java.time.DayOfWeek) = com.horologium.app.ui.nomeDia(d).substringBefore("-")
