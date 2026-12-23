package com.horologium.app.ui.sheets

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.horologium.app.ui.BotaoIcone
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
        BotaoIcone(IcX, "Fechar", onClick = fechar)
    }
}

/** "Quarta", "Sábado" (WD do protótipo, sem "-feira"). */
internal fun diaCurto(d: java.time.DayOfWeek) = com.horologium.app.domain.nomeDia(d).substringBefore("-")
