package com.horologium.app.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.horologium.app.domain.*
import com.horologium.app.domain.TipoBatida.*
import com.horologium.app.ui.Botao
import com.horologium.app.ui.Campo
import com.horologium.app.ui.Chip
import com.horologium.app.ui.IcFlag
import com.horologium.app.ui.horaDe
import com.horologium.app.ui.IcFood
import com.horologium.app.ui.IcPlay
import com.horologium.app.ui.IcPlus
import com.horologium.app.ui.IcRet
import com.horologium.app.ui.Selo
import com.horologium.app.ui.fm
import com.horologium.app.domain.hhmm
import com.horologium.app.ui.mes
import com.horologium.app.ui.sg
import com.horologium.app.ui.theme.Horologium
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

internal const val ERRO_FUTURO = "Horário ainda não chegou."

// A recusa vem antes: 07:00 digitado depois de um início às 08:00 cairia amanhã, e "ainda não chegou" esconderia o engano (D38).
// Horário futuro faria o dia de hoje entrar no saldo antes do FIM real (D3).
private fun erroDeHorario(nova: Batida, batidas: List<Batida>, agora: LocalDateTime) =
    erroAoLancar(nova, batidas) ?: if (nova.horario > agora) ERRO_FUTURO else null

// O snackbar do Scaffold fica atrás do sheet: valida aqui e só chama a ação se a sequência continuar válida.
/** Devolve a mensagem de erro, ou null depois de chamar [acao]. [batidas]: as do dia e dos vizinhos (D38). */
internal fun corrigir(batidas: List<Batida>, b: Batida, hora: LocalTime, agora: LocalDateTime, acao: (String, LocalDateTime) -> Unit): String? {
    val novo = horarioNaJornada(b.dataJornada, b.tipo, hora, batidas.filter { it.dataJornada == b.dataJornada && it.id != b.id })
    erroDeHorario(b.copy(horario = novo), batidas, agora)?.let { return it }
    acao(b.id, novo)
    return null
}

internal fun lancar(batidas: List<Batida>, data: LocalDate, tipo: TipoBatida, hora: LocalTime, agora: LocalDateTime, acao: (LocalDate, TipoBatida, LocalDateTime) -> Unit): String? {
    val novo = horarioNaJornada(data, tipo, hora, batidas.filter { it.dataJornada == data })
    erroDeHorario(Batida("", data, tipo, novo), batidas, agora)?.let { return it }
    acao(data, tipo, novo)
    return null
}

private fun nomeBatida(t: TipoBatida) = when (t) {
    INICIO -> "Início do expediente"; SAIDA_ALMOCO -> "Saída para intervalo"; RETORNO -> "Retorno do intervalo"; FIM -> "Fim do expediente"
}
private fun iconeBatida(t: TipoBatida) = when (t) { INICIO -> IcPlay; SAIDA_ALMOCO -> IcFood; RETORNO -> IcRet; FIM -> IcFlag }

internal fun textoViolacao(t: TipoViolacao, limite: Int) = when (t) {
    TipoViolacao.ALMOCO_ACIMA -> "almoço acima de ${fm(limite)}"
    TipoViolacao.ALMOCO_ABAIXO -> "almoço abaixo de ${fm(limite)}"
    TipoViolacao.EXTRA_ACIMA -> "extra acima de ${fm(limite)}"
}

private sealed interface Edicao {
    data class Corrigir(val b: Batida) : Edicao
    data object Lancar : Edicao
}

/** dayOv() do protótipo. Abre para qualquer dia menos FUTURO (D13, filtrado por quem chama). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiaSheet(
    data: LocalDate,
    dados: Dados,
    hoje: LocalDate,
    corrigirBatida: (id: String, horario: LocalDateTime) -> Unit,
    lancarBatida: (data: LocalDate, tipo: TipoBatida, horario: LocalDateTime) -> Unit,
    abonar: (data: LocalDate, motivo: String) -> Unit,
    removerAbono: (data: LocalDate) -> Unit,
    fechar: () -> Unit,
) {
    val c = Horologium.colors
    val r = remember(data, dados, hoje) { resumos(Periodo(data, data), hoje, dados).single() }
    val bs = r.batidas
    val proximas = remember(bs) { proximasBatidas(bs) }
    val abono = dados.abonos.firstOrNull { it.data == data }
    val feriado = dados.feriados.firstOrNull { it.data == data }
    val folga = regraEm(data, dados)?.escala?.folga == true
    var erro by remember { mutableStateOf<String?>(null) }
    var edicao by remember { mutableStateOf<Edicao?>(null) }
    var abonando by rememberSaveable { mutableStateOf(false) }
    var motivo by rememberSaveable { mutableStateOf("") }

    Folha(fechar) {
        val emAndamento = data == hoje && bs.isNotEmpty() && bs.none { it.tipo == FIM }
        Cabecalho(
            "${diaCurto(data.dayOfWeek)}, ${data.dayOfMonth} de ${mes(data)}",
            when { emAndamento -> "Jornada em andamento"; data == hoje -> "Jornada de hoje"; else -> "Jornada encerrada" },
            fechar,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (r.saldoMin > 0) Chip("Hora extra ${sg(r.saldoMin)}", c.okT)
            if (r.saldoMin < 0) Chip("Hora falta ${sg(r.saldoMin)}", c.badT)
            r.violacoes.forEach { v ->
                Chip("Violação: ${textoViolacao(v, dados.violacoes.first { it.tipo == v }.limiteMin)}", c.warnT)
            }
            if (folga) Chip("Folga") else if (feriado != null) Chip("Feriado") else if (abono != null) Chip("Abonado")
        }
        feriado?.let { Text("Feriado: ${it.nome}", style = MaterialTheme.typography.bodyMedium, color = c.muted) }
        abono?.let { Text("Motivo: ${it.motivo}", style = MaterialTheme.typography.bodyMedium, color = c.muted) }
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(fm(r.trabalhadoMin), style = MaterialTheme.typography.headlineSmall)
                Text("trabalhadas", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(sg(r.saldoMin), style = MaterialTheme.typography.headlineSmall, color = if (r.saldoMin >= 0) c.okT else c.badT)
                Text("saldo", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }

        Column {
            if (bs.isEmpty()) Text(
                when { folga -> "Dia de folga na escala."; feriado != null -> "Dia de feriado."; abono != null -> "Dia abonado."; else -> "Nenhuma batida neste dia." },
                color = c.muted, modifier = Modifier.padding(vertical = 12.dp),
            )
            bs.forEachIndexed { k, b ->
                val editando = (edicao as? Edicao.Corrigir)?.b?.id == b.id
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp)).background(if (editando) c.soft else Color.Transparent).padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Selo(iconeBatida(b.tipo), tam = 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(nomeBatida(b.tipo))
                        FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${k + 1}ª batida", style = MaterialTheme.typography.bodySmall, color = c.muted)
                            if (b.diaSeguinte) Text("(dia seguinte)", style = MaterialTheme.typography.bodySmall, color = c.muted)
                            if (b.editada) Chip("editada")
                        }
                    }
                    Text(hhmm(b.horario))
                    IconButton({ erro = null; abonando = false; edicao = Edicao.Corrigir(b) }, Modifier.size(48.dp)) {
                        Icon(IcPen, "Corrigir ${nomeBatida(b.tipo)}, ${horaDe(b)}", tint = c.accT, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        erro?.let {
            Text(it, color = c.bad, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Botao("Lançar batida", IcPlus, Modifier.weight(1f), habilitado = proximas.isNotEmpty()) { erro = null; abonando = false; edicao = Edicao.Lancar }
            if (abono != null) Botao("Remover abono", IcCal, Modifier.weight(1f), suave = true) { removerAbono(data) }
            else Botao("Abono", IcCal, Modifier.weight(1f), suave = true) { erro = null; edicao = null; abonando = !abonando }
        }
        if (abonando && abono == null) {
            Campo(motivo, { motivo = it }, "Motivo do abono", IcPen)
            Text("Obrigatório", style = MaterialTheme.typography.bodySmall, color = c.muted)
            Botao("Salvar abono", null, Modifier.fillMaxWidth(), habilitado = motivo.isNotBlank()) {
                abonar(data, motivo.trim()); abonando = false; motivo = ""
            }
        }
    }

    when (val e = edicao) {
        is Edicao.Corrigir -> HorarioDialog(
            "Corrigir ${nomeBatida(e.b.tipo)}", e.b.horario.toLocalTime(), emptyList(),
            { _, hora -> horarioNaJornada(data, e.b.tipo, hora, bs.filter { it.id != e.b.id }).toLocalDate() > data }, { edicao = null },
        ) { _, hora ->
            edicao = null
            erro = corrigir(dados.batidas, e.b, hora, LocalDateTime.now(), corrigirBatida)
        }
        Edicao.Lancar -> HorarioDialog(
            "Lançar batida", bs.lastOrNull()?.horario?.toLocalTime()?.plusHours(1) ?: LocalTime.of(8, 0), proximas,
            { tipo, hora -> tipo != null && horarioNaJornada(data, tipo, hora, bs).toLocalDate() > data }, { edicao = null },
        ) { tipo, hora ->
            edicao = null
            erro = lancar(dados.batidas, data, tipo ?: return@HorarioDialog, hora, LocalDateTime.now(), lancarBatida)
        }
        null -> Unit
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HorarioDialog(
    titulo: String, inicial: LocalTime, tipos: List<TipoBatida>, noDiaSeguinte: (TipoBatida?, LocalTime) -> Boolean, fechar: () -> Unit, confirmar: (TipoBatida?, LocalTime) -> Unit,
) {
    val estado = rememberTimePickerState(inicial.hour, inicial.minute, is24Hour = true)
    var tipo by remember { mutableStateOf(tipos.firstOrNull()) }
    val hora = LocalTime.of(estado.hour, estado.minute)
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(titulo) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (tipos.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tipos.forEach { t ->
                        FilterChip(t == tipo, { tipo = t }, label = { Text(nomeBatida(t), textAlign = TextAlign.Center) })
                    }
                }
                // Vazia, a linha continua ocupando lugar: o mostrador não anda enquanto se escolhe a hora.
                Text(
                    if (noDiaSeguinte(tipo, hora)) "(dia seguinte)" else "", color = Horologium.colors.muted,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                TimePicker(estado)
            }
        },
        confirmButton = { TextButton({ confirmar(tipo, hora) }) { Text("Salvar") } },
        dismissButton = { TextButton(fechar) { Text("Cancelar") } },
    )
}
