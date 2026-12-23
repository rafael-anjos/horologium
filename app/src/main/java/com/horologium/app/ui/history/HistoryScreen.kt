package com.horologium.app.ui.history

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.horologium.app.domain.Dados
import com.horologium.app.domain.EstadoDia
import com.horologium.app.domain.Periodo
import com.horologium.app.domain.ResumoDia
import com.horologium.app.domain.TipoBatida
import com.horologium.app.domain.relatorioCsv
import com.horologium.app.domain.resumoPeriodo
import com.horologium.app.domain.resumos
import com.horologium.app.ui.Botao
import com.horologium.app.ui.BotaoIcone
import com.horologium.app.ui.CardShape
import com.horologium.app.ui.Chip
import com.horologium.app.ui.FormaCampo
import com.horologium.app.ui.IcChr
import com.horologium.app.ui.Segmentado
import com.horologium.app.ui.Selo
import com.horologium.app.ui.Sheet
import com.horologium.app.ui.card
import com.horologium.app.ui.encolhe
import com.horologium.app.ui.hhmm
import com.horologium.app.ui.mes
import com.horologium.app.ui.nomeDia
import com.horologium.app.ui.pressao
import com.horologium.app.ui.sg
import com.horologium.app.ui.sheets.IcCal
import com.horologium.app.ui.theme.Display
import com.horologium.app.ui.theme.Horologium
import com.horologium.app.ui.traco
import java.io.OutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val IcChl = traco("chl", "M15 6l-6 6 6 6")

private enum class Busca(val rotulo: String) { DIA("Dia"), MES("Mês"), ANO("Ano"), PERIODO("Período") }
private enum class Filtro(val rotulo: String) { TODOS("Todos"), EXTRAS("Extras"), FALTAS("Faltas") }

private val fd20 = Display.copy(fontSize = 20.sp, lineHeight = 22.sp)
private val DDMMAAAA = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private const val DIA_MS = 86_400_000L

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(dados: Dados?, hoje: LocalDate, snack: SnackbarHostState = remember { SnackbarHostState() }, abrir: (Sheet) -> Unit) {
    val d = dados ?: return
    val c = Horologium.colors
    var busca by rememberSaveable { mutableStateOf(Busca.MES) }
    var dia by rememberSaveable { mutableStateOf(hoje) }
    var mesRef by rememberSaveable { mutableStateOf(YearMonth.from(hoje)) }
    var ano by rememberSaveable { mutableIntStateOf(hoje.year) }
    var ini by rememberSaveable { mutableStateOf(hoje.withDayOfMonth(1)) }
    var fim by rememberSaveable { mutableStateOf(hoje) }
    var filtro by rememberSaveable { mutableStateOf(Filtro.TODOS) }

    val (a, b) = when (busca) {
        Busca.DIA -> dia to dia
        Busca.MES -> mesRef.atDay(1) to mesRef.atEndOfMonth()
        Busca.ANO -> LocalDate.of(ano, 1, 1) to LocalDate.of(ano, 12, 31)
        Busca.PERIODO -> ini to fim
    }
    // Futuro não entra; antes do primeiro lançamento não há o que mostrar.
    val dias = remember(d, hoje, a, b) {
        resumos(Periodo(a, minOf(b, hoje)), hoje, d).filter { it.estado != EstadoDia.ANTES_DO_USO }.reversed()
    }
    val resumo = remember(dias) { resumoPeriodo(dias) }
    val lista = remember(dias, filtro) {
        when (filtro) { Filtro.TODOS -> dias; Filtro.EXTRAS -> dias.filter { it.saldoMin > 0 }; Filtro.FALTAS -> dias.filter { it.saldoMin < 0 } }
    }

    // D36: o usuário escolhe onde gravar (sem permissão) e nada sai do aparelho.
    val resolver = LocalContext.current.applicationContext.contentResolver
    val escopo = LocalLifecycleOwner.current.lifecycleScope // trocar de aba não perde o aviso de falha
    fun avisarFalha() { escopo.launch { snack.showSnackbar("Não foi possível salvar o arquivo.") } }
    fun gravar(uri: Uri?, escrever: (OutputStream) -> Unit) {
        if (uri == null) return // cancelou o seletor
        escopo.launch { if (!withContext(Dispatchers.IO) { salvar(resolver, uri, escrever) }) avisarFalha() }
    }
    val periodo = Periodo(a, b)
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        gravar(uri) { it.write(relatorioCsv(periodo, hoje, d).toByteArray()) }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        gravar(uri) { escreverPdf(periodo, hoje, d, it) }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 13.dp, vertical = 24.dp)) {
        item(contentType = "titulo") {
            Text("Histórico", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(16.dp))
        }
        item(contentType = "consulta") {
            Column(Modifier.fillMaxWidth().card(c).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Consultar dias trabalhados", style = MaterialTheme.typography.bodyMedium, color = c.muted)
                Segmentado("Tipo de busca", Busca.entries.map { it to it.rotulo }, busca) { busca = it }
                when (busca) {
                    Busca.DIA -> CampoData("Data", dia, max = hoje) { dia = it }
                    Busca.MES -> Setas("${mes(mesRef.atDay(1)).replaceFirstChar { it.uppercase() }} de ${mesRef.year}",
                        { mesRef = mesRef.minusMonths(1) }, { mesRef = mesRef.plusMonths(1) })
                    Busca.ANO -> Setas("$ano", { ano-- }, { ano++ })
                    Busca.PERIODO -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CampoData("Data inicial", ini, Modifier.weight(1f), selo = false, max = hoje) { ini = it; if (fim < it) fim = it }
                        CampoData("Data final", fim, Modifier.weight(1f), selo = false, min = ini, max = hoje) { fim = it }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val (trabalhados, saldo, violacoes) = textosResumo(resumo)
                    Chip(trabalhados, c.muted)
                    Chip(saldo, if (resumo.saldoMin > 0) c.okT else if (resumo.saldoMin < 0) c.badT else c.muted)
                    Chip(violacoes, if (resumo.violacoes > 0) c.warnT else c.muted)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Aparelho sem app de arquivos lança exceção no launch.
                    fun exportar(extensao: String, abrirSeletor: (String) -> Unit) {
                        runCatching { abrirSeletor("horologium-$a-a-$b.$extensao") }.onFailure { avisarFalha() }
                    }
                    Botao("Exportar PDF", null, Modifier.weight(1f), suave = true, habilitado = dias.isNotEmpty()) { exportar("pdf", pdf::launch) }
                    Botao("Exportar planilha", null, Modifier.weight(1f), suave = true, habilitado = dias.isNotEmpty()) { exportar("csv", csv::launch) }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        // shortcut: o card "Resultados" é fatiado em itens da LazyColumn e fica sem sombra; trocar por Modifier.shadow por item se o visual pedir.
        item(contentType = "resultados") {
            val topo = RoundedCornerShape(topStart = 25.dp, topEnd = 25.dp)
            Column(
                Modifier.fillMaxWidth().background(c.surface, if (lista.isEmpty()) CardShape else topo).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Resultados", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { heading() })
                    Text("toque para abrir o dia", style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
                Segmentado("Filtrar resultados", Filtro.entries.map { it to it.rotulo }, filtro) { filtro = it }
                if (lista.isEmpty()) Text("Nenhum dia neste filtro.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
        itemsIndexed(lista, key = { _, r -> r.data.toEpochDay() }, contentType = { _, _ -> "dia" }) { i, r ->
            LinhaDia(r, r.data == hoje, ultima = i == lista.lastIndex) { abrir(Sheet.Dia(r.data)) }
        }
    }
}

@Composable
private fun LinhaDia(r: ResumoDia, hoje: Boolean, ultima: Boolean, onClick: () -> Unit) {
    val c = Horologium.colors
    val bs = r.batidas
    val temFim = bs.any { it.tipo == TipoBatida.FIM }
    val aberta = r.estado == EstadoDia.HOJE && bs.isNotEmpty() && !temFim
    val titulo = when {
        r.semFinalizar -> "Jornada sem finalizar"
        aberta -> "Jornada aberta"
        temFim -> "Jornada encerrada"
        r.estado == EstadoDia.ABONO -> "Abonado"
        r.estado == EstadoDia.FOLGA -> "Folga"
        else -> "Sem lançamento"
    }
    val detalhe = when {
        bs.isEmpty() -> when (r.estado) { EstadoDia.FOLGA -> "sem escala"; EstadoDia.ABONO -> "dia abonado"; else -> "nenhuma batida" }
        temFim -> "${hhmm(bs.first().horario)} – ${hhmm(bs.last().horario)}"
        aberta -> "${hhmm(bs.first().horario)} – em andamento"
        else -> hhmm(bs.first().horario) + (if (bs.size > 1) " – ${hhmm(bs.last().horario)}" else "") + " · falta o fim"
    }
    val chip = when {
        r.estado == EstadoDia.HOJE && !temFim -> "hoje"
        r.saldoMin == 0 && r.estado == EstadoDia.FOLGA -> "folga"
        r.saldoMin == 0 && r.estado == EstadoDia.ABONO -> "abono"
        else -> sg(r.saldoMin)
    }
    Row(
        Modifier.fillMaxWidth()
            .clip(if (ultima) RoundedCornerShape(bottomStart = 25.dp, bottomEnd = 25.dp) else RectangleShape)
            .background(c.surface)
            .clickable(role = Role.Button, onClickLabel = "Abrir o dia", onClick = onClick)
            .drawBehind { if (!ultima) drawLine(c.div, Offset(16.dp.toPx(), size.height), Offset(size.width - 16.dp.toPx(), size.height), 1.dp.toPx()) }
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier.width(48.dp).clip(RoundedCornerShape(14.dp)).background(if (hoje) c.tint else c.soft).padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("${r.data.dayOfMonth}", style = fd20, textAlign = TextAlign.Center)
            Text(nomeDia(r.data.dayOfWeek).take(3).lowercase(), style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.bodyMedium)
            Text(detalhe, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        Chip(chip, if (r.saldoMin > 0) c.okT else if (r.saldoMin < 0) c.badT else c.muted)
        Icon(IcChr, null, tint = c.muted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun Setas(texto: String, anterior: () -> Unit, proximo: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        BotaoIcone(IcChl, "Anterior", onClick = anterior)
        Text(texto, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        BotaoIcone(IcChr, "Próximo", onClick = proximo)
    }
}

/** D33: campo de data ([selo] = false quando dois dividem a linha): abre o DatePicker M3; só datas em [min]..[max]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CampoData(rotulo: String, data: LocalDate, modifier: Modifier = Modifier, selo: Boolean = true, min: LocalDate = LocalDate.MIN, max: LocalDate, onData: (LocalDate) -> Unit) {
    val c = Horologium.colors
    var aberto by rememberSaveable { mutableStateOf(false) }
    val toque = remember { MutableInteractionSource() }
    Row(
        modifier.fillMaxWidth().heightIn(min = 62.dp).encolhe(pressao(toque), .03f).clip(FormaCampo).background(c.soft).border(1.5.dp, c.line, FormaCampo)
            .clickable(toque, LocalIndication.current, role = Role.Button, onClickLabel = "Escolher data") { aberto = true }.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selo) Selo(IcCal)
        Column {
            Text(rotulo, style = MaterialTheme.typography.bodySmall, color = c.muted)
            Text(data.format(DDMMAAAA))
        }
    }
    if (!aberto) return
    // O DatePicker trabalha em milissegundos UTC da meia-noite.
    val st = rememberDatePickerState(
        initialSelectedDateMillis = data.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = LocalDate.ofEpochDay(Math.floorDiv(utcTimeMillis, DIA_MS)) in min..max
        },
    )
    DatePickerDialog(
        onDismissRequest = { aberto = false },
        confirmButton = {
            TextButton({ st.selectedDateMillis?.let { onData(LocalDate.ofEpochDay(Math.floorDiv(it, DIA_MS))) }; aberto = false }) { Text("OK") }
        },
        dismissButton = { TextButton({ aberto = false }) { Text("Cancelar") } },
    ) { DatePicker(st) }
}
