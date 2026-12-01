package com.horologium.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.horologium.app.HorologiumApplication
import com.horologium.app.domain.Paleta
import com.horologium.app.domain.Tema
import com.horologium.app.ui.login.GateLogin
import com.horologium.app.ui.history.HistoryScreen
import com.horologium.app.ui.home.HomeScreen
import com.horologium.app.ui.profile.ProfileScreen
import com.horologium.app.ui.sheets.AvisosSheet
import com.horologium.app.ui.sheets.DiaSheet
import com.horologium.app.ui.sheets.SemanaSheet
import com.horologium.app.ui.theme.Horologium
import com.horologium.app.ui.theme.HorologiumTheme
import java.time.LocalDate

sealed interface Sheet {
    data class Dia(val data: LocalDate) : Sheet
    data object Avisos : Sheet
    data object Semana : Sheet
}

// Ícones .nav do protótipo (#bars, #hist, #user), traço 1.75.
internal fun traco(nome: String, vararg d: String) = ImageVector.Builder(nome, 24.dp, 24.dp, 24f, 24f).apply {
    d.forEach {
        addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.75f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }
}.build()

private enum class Aba(val rotulo: String, val icone: ImageVector) {
    INICIO("Início", traco("bars", "M5 20V11M12 20V4M19 20v-6")),
    HISTORICO("Histórico", traco("hist", "M3 12a9 9 0 1 0 3-6.7L3 8", "M3 3v5h5", "M12 7v5l3 2")),
    PERFIL("Perfil", traco("user", "M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0", "M4 21a8 8 0 0 1 16 0")),
}

@Composable
fun HorologiumApp(vm: HorologiumViewModel, tema: Tema = Tema.SISTEMA, paleta: Paleta = Paleta.LIMA) = HorologiumTheme(tema, paleta) {
    // Sem config (só debug e testes, D14) abre direto.
    val nuvem = (LocalContext.current.applicationContext as? HorologiumApplication)?.nuvem
    if (nuvem == null) Telas(vm)
    else GateLogin(nuvem.email, nuvem::entrar, nuvem::criarConta, nuvem::redefinirSenha) { Telas(vm) }
}

@Composable
internal fun Telas(vm: HorologiumViewModel) {
    var aba by rememberSaveable { mutableStateOf(Aba.INICIO) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    val abrir: (Sheet) -> Unit = { sheet = it }
    val dados by vm.dados.collectAsStateWithLifecycle()
    val hoje by vm.hoje.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm) { vm.mensagem.collect { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(it) } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = { NavPilula(aba) { aba = it } },
        snackbarHost = { SnackbarHost(snack) },
    ) { inner ->
        Box(
            Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
                when (aba) {
                    Aba.INICIO -> HomeScreen(dados, hoje, vm::baterPonto, vm::excluirBatida, snack, abrir)
                    Aba.HISTORICO -> HistoryScreen(dados, hoje, abrir)
                    Aba.PERFIL -> ProfileScreen(dados, hoje, vm::salvarEscala, vm::salvarViolacao, vm::salvarConfig)
                }
            }
        }
    }
    val d = dados ?: return
    val fechar = { sheet = null }
    when (val s = sheet) {
        is Sheet.Dia -> DiaSheet(s.data, d, hoje, vm::corrigirBatida, vm::lancarBatida, vm::abonar, vm::removerAbono, fechar)
        Sheet.Avisos -> AvisosSheet(d, hoje, vm::marcarLidos, abrir, fechar)
        Sheet.Semana -> SemanaSheet(d, hoje, fechar)
        null -> Unit
    }
}

@Composable
private fun NavPilula(atual: Aba, onSelect: (Aba) -> Unit) {
    val c = Horologium.colors
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = CircleShape,
            color = c.surface,
            border = BorderStroke(1.dp, c.div),
            shadowElevation = c.sombra,
        ) {
            Row(Modifier.padding(5.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Aba.entries.forEach { a ->
                    val ativa = a == atual
                    Row(
                        Modifier
                            .heightIn(min = 48.dp)
                            .widthIn(min = 56.dp)
                            .clip(CircleShape)
                            .background(if (ativa) c.soft else Color.Transparent)
                            .selectable(selected = ativa, role = Role.Tab) { onSelect(a) }
                            // Depois do selectable para manter o clique; limpa o Text filho (TalkBack não repete o rótulo).
                            .clearAndSetSemantics { contentDescription = a.rotulo; selected = ativa; role = Role.Tab }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        val cor = if (ativa) c.ink else c.muted
                        Icon(a.icone, contentDescription = null, tint = cor, modifier = Modifier.size(20.dp))
                        if (ativa) Text(a.rotulo, color = cor, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
        }
    }
}
