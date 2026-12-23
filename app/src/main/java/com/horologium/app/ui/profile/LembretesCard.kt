package com.horologium.app.ui.profile

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.horologium.app.HorologiumApplication
import com.horologium.app.domain.PrefsLembretes
import com.horologium.app.domain.TipoLembrete
import com.horologium.app.ui.Botao
import com.horologium.app.ui.fm
import com.horologium.app.ui.sheets.HorarioDialog
import com.horologium.app.ui.theme.Horologium

private fun rotulo(t: TipoLembrete) = when (t) {
    TipoLembrete.INICIO -> "Início do expediente"; TipoLembrete.RETORNO -> "Volta do intervalo"; TipoLembrete.FIM -> "Horas do dia completas"
}
private fun PrefsLembretes.ligado(t: TipoLembrete) = when (t) { TipoLembrete.INICIO -> inicio; TipoLembrete.RETORNO -> retorno; TipoLembrete.FIM -> fim }
private fun PrefsLembretes.com(t: TipoLembrete, liga: Boolean) = when (t) {
    TipoLembrete.INICIO -> copy(inicio = liga); TipoLembrete.RETORNO -> copy(retorno = liga); TipoLembrete.FIM -> copy(fim = liga)
}

/** D39: lembretes deste aparelho; a web não tem. */
@Composable
internal fun LembretesCard() {
    val lembretes = (LocalContext.current.applicationContext as? HorologiumApplication ?: return).lembretes
    val prefs by lembretes.prefs.collectAsStateWithLifecycle()
    LembretesConteudo(prefs, lembretes::liberadas, lembretes::salvar)
}

/** [liberadas]: o sistema deixa notificar agora? */
@Composable
internal fun LembretesConteudo(p: PrefsLembretes, liberadas: () -> Boolean, salvar: (PrefsLembretes) -> Unit) {
    val c = Horologium.colors
    val ctx = LocalContext.current
    var livres by remember { mutableStateOf(liberadas()) }
    var negou by rememberSaveable { mutableStateOf(false) }
    var ligando by rememberSaveable { mutableStateOf(TipoLembrete.INICIO) }
    var escolhendo by rememberSaveable { mutableStateOf(false) }
    // A pessoa pode ter mudado a permissão nas configurações enquanto o app estava atrás.
    LifecycleResumeEffect(liberadas) {
        livres = liberadas()
        if (livres) negou = false
        onPauseOrDispose {}
    }
    fun ligar(t: TipoLembrete) {
        livres = liberadas()
        negou = !livres
        if (livres) salvar(p.com(t, true))
    }
    val pedir = rememberLauncherForActivityResult(RequestPermission()) { ligar(ligando) }

    Card(IcRelogio, "Lembretes", "Notificações só neste aparelho") {
        TipoLembrete.entries.forEach { t ->
            Linha {
                Text(rotulo(t), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(
                    p.ligado(t),
                    { liga ->
                        if (!liga) salvar(p.com(t, false))
                        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                            ligando = t
                            pedir.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else ligar(t)
                    },
                    Modifier.semantics { contentDescription = "Lembrete: ${rotulo(t)}" },
                    colors = SwitchDefaults.colors(checkedTrackColor = c.pri, checkedThumbColor = c.onpri),
                )
            }
            if (t == TipoLembrete.INICIO && p.inicio) Linha {
                Text("Horário", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Botao(p.horaInicio.toString(), null, Modifier.width(120.dp).semantics { contentDescription = "Horário do lembrete de início: ${p.horaInicio}" }, suave = true) { escolhendo = true }
            }
            if (t == TipoLembrete.RETORNO && p.retorno) Linha {
                Text("Depois de", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Passo("duração do intervalo", fm(p.intervaloMin), p.intervaloMin, 15..180, 15) { salvar(p.copy(intervaloMin = it)) }
            }
        }
        if (!livres && (negou || p.algum)) {
            Text("As notificações do Horologium estão bloqueadas. Para receber os lembretes, permita nas configurações do Android.",
                style = MaterialTheme.typography.bodySmall, color = c.warnT, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Botao("Abrir configurações", null, Modifier.fillMaxWidth(), suave = true) {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) }
            }
        }
        Text("Costuma chegar em até 10 minutos. Com o aparelho em repouso ou economia de bateria, pode demorar mais.", style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
    if (escolhendo) HorarioDialog("Horário do lembrete", p.horaInicio, emptyList(), { _, _ -> false }, { escolhendo = false }) { _, hora ->
        escolhendo = false
        salvar(p.copy(horaInicio = hora))
    }
}
