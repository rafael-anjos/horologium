package com.horologium.app.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.horologium.app.domain.*
import com.horologium.app.ui.agoraPorMinuto
import com.horologium.app.ui.fm
import com.horologium.app.ui.mes
import com.horologium.app.ui.sg
import com.horologium.app.ui.theme.Horologium
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.LocalDateTime
import com.horologium.app.ui.Chip

/** "22 a 28 de novembro"; virando o mês, "29 de novembro a 5 de dezembro". */
internal fun intervaloSemana(a: LocalDate, b: LocalDate) =
    if (a.month == b.month) "${a.dayOfMonth} a ${b.dayOfMonth} de ${mes(b)}"
    else "${a.dayOfMonth} de ${mes(a)} a ${b.dayOfMonth} de ${mes(b)}"

/** weekOv() do protótipo: semana de domingo a sábado de [hoje]. */
@Composable
fun SemanaSheet(dados: Dados, hoje: LocalDate, relogio: Flow<LocalDateTime> = agoraPorMinuto, fechar: () -> Unit) {
    val c = Horologium.colors
    val semana = remember(dados, hoje) {
        val dom = hoje.minusDays((hoje.dayOfWeek.value % 7).toLong())
        resumos(Periodo(dom, dom.plusDays(6)), hoje, dados)
    }
    val horas = semana.sumOf { it.trabalhadoMin }
    val saldo = semana.sumOf { it.saldoMin }
    // Tick de minuto como na Home: a linha de hoje sem FIM mostra o trabalhado ao vivo.
    val agora by relogio.collectAsStateWithLifecycle(LocalDateTime.now())

    Folha(fechar) {
        Cabecalho("Esta semana", intervaloSemana(semana.first().data, semana.last().data), fechar)
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(fm(horas), style = MaterialTheme.typography.headlineSmall)
                Text("trabalhadas", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(sg(saldo), style = MaterialTheme.typography.headlineSmall, color = if (saldo < 0) c.badT else if (saldo > 0) c.okT else c.ink)
                Text("saldo até agora", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
        // A lista abaixo diz o mesmo em texto; as barras ficam fora da árvore de acessibilidade.
        Row(
            Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp).clearAndSetSemantics {},
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom,
        ) {
            semana.forEachIndexed { i, r ->
                Column(Modifier.width(44.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (r.trabalhadoMin > 0) {
                        Text(fm(r.trabalhadoMin), style = MaterialTheme.typography.bodySmall, color = c.muted)
                        // 10h = barra cheia (110dp, como 8h12 no protótipo)
                        Box(
                            Modifier.width(26.dp).height((110f * r.trabalhadoMin / 600).coerceIn(4f, 110f).dp).clip(RoundedCornerShape(7.dp))
                                .background(if (r.data == hoje) c.pri else c.bar),
                        )
                    }
                    Text("${"DSTQQSS"[i]}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Column {
            semana.filter { it.estado != EstadoDia.FUTURO }.forEachIndexed { i, r ->
                if (i > 0) HorizontalDivider(color = c.div)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(diaCurto(r.data.dayOfWeek) + if (r.data == hoje) " · hoje" else "", Modifier.weight(1f))
                    val emAndamento = r.data == hoje && r.batidas.none { it.tipo == TipoBatida.FIM }
                    val min = if (emAndamento) trabalhadoAoVivoMin(r.batidas, agora) else r.trabalhadoMin
                    Text(if (min > 0) fm(min) else "—")
                    when {
                        r.situacao == EstadoDia.FOLGA && r.trabalhadoMin == 0 -> Chip("Folga")
                        r.situacao == EstadoDia.FERIADO && r.trabalhadoMin == 0 -> Chip("Feriado")
                        r.situacao == EstadoDia.ABONO && r.trabalhadoMin == 0 -> Chip("Abonado")
                        emAndamento -> Chip("em andamento")
                        else -> Chip(sg(r.saldoMin), if (r.saldoMin > 0) c.okT else if (r.saldoMin < 0) c.badT else c.muted)
                    }
                }
            }
        }
    }
}
