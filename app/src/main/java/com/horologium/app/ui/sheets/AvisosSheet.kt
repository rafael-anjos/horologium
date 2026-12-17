package com.horologium.app.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.horologium.app.domain.*
import com.horologium.app.ui.Botao
import com.horologium.app.ui.IcChr
import com.horologium.app.ui.IcMinus
import com.horologium.app.ui.Selo
import com.horologium.app.ui.Sheet
import com.horologium.app.ui.fm
import com.horologium.app.ui.sg
import com.horologium.app.ui.theme.Horologium
import java.time.LocalDate

/** Título e detalhe de inboxOv(): "Almoço acima de 2h00" / "Jornada de 03/11 · 2h25 de almoço". */
internal fun textoAviso(a: Aviso, d: Dados): Pair<String, String> {
    val limite = d.violacoes.firstOrNull { it.tipo.name == a.tipo.name }?.limiteMin ?: 0
    val jornada = "Jornada de %02d/%02d · ".format(a.dataJornada.dayOfMonth, a.dataJornada.monthValue)
    return when (a.tipo) {
        TipoAviso.ALMOCO_ACIMA -> "Almoço acima de ${fm(limite)}" to "$jornada${fm(a.minutos)} de almoço"
        TipoAviso.ALMOCO_ABAIXO -> "Almoço abaixo de ${fm(limite)}" to "$jornada${fm(a.minutos)} de almoço"
        TipoAviso.EXTRA_ACIMA -> "Hora extra acima de ${fm(limite)}" to "$jornada${sg(a.minutos)}"
        TipoAviso.HORA_FALTA -> "Falta de ${fm(a.minutos)}" to
            jornada + if (d.batidas.none { it.dataJornada == a.dataJornada }) "sem registros" else "saída antecipada"
        TipoAviso.SEM_FINALIZAR -> "Falta o registro de fim" to "${jornada}toque para corrigir"
    }
}

/** inboxOv() do protótipo. Tocar num aviso marca lido e abre o Dia. */
@Composable
fun AvisosSheet(
    dados: Dados,
    hoje: LocalDate,
    marcarLidos: (List<AvisoLido>) -> Unit,
    abrir: (Sheet) -> Unit,
    fechar: () -> Unit,
) {
    val c = Horologium.colors
    val lista = remember(dados, hoje) { avisos(hoje, dados) }
    val naoLidos = lista.filterNot { it.lido }
    val grupos = listOf(
        Triple("Violações", IcWarn to c.warnT, setOf(TipoAviso.ALMOCO_ACIMA, TipoAviso.ALMOCO_ABAIXO, TipoAviso.EXTRA_ACIMA)),
        Triple("Horas falta", IcMinus to c.badT, setOf(TipoAviso.HORA_FALTA)),
        Triple("Jornada sem finalizar", IcClock to c.info, setOf(TipoAviso.SEM_FINALIZAR)),
    )

    Folha(fechar) {
        Cabecalho(
            "Avisos",
            when (naoLidos.size) { 0 -> "Tudo lido"; 1 -> "1 não lido"; else -> "${naoLidos.size} não lidos" },
            fechar,
        )
        if (lista.isEmpty()) Text("Nenhum aviso", color = c.muted, modifier = Modifier.padding(vertical = 12.dp))
        grupos.forEach { (titulo, icone, tipos) ->
            val itens = lista.filter { it.tipo in tipos } // mantém a ordem de avisos(): não lidos primeiro
            if (itens.isEmpty()) return@forEach
            Text(titulo, style = MaterialTheme.typography.bodyMedium, color = c.muted, modifier = Modifier.semantics { heading() })
            Column {
                itens.forEachIndexed { i, a ->
                    if (i > 0) HorizontalDivider(color = c.div)
                    val (t, s) = textoAviso(a, dados)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button) {
                            if (!a.lido) marcarLidos(listOf(AvisoLido(a.tipo, a.dataJornada)))
                            fechar()
                            abrir(Sheet.Dia(a.dataJornada))
                        },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Selo(icone.first, icone.second, 40.dp)
                        Column(Modifier.weight(1f)) {
                            Text(t)
                            Text(s, style = MaterialTheme.typography.bodySmall, color = c.muted)
                        }
                        if (!a.lido) Box(Modifier.size(10.dp).clip(CircleShape).background(c.accT).semantics { contentDescription = "não lido" })
                        Icon(IcChr, null, tint = c.muted, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        if (lista.isNotEmpty()) Botao("Marcar todos como lidos", IcOk, Modifier.fillMaxWidth(), suave = true, habilitado = naoLidos.isNotEmpty()) {
            marcarLidos(naoLidos.map { AvisoLido(it.tipo, it.dataJornada) })
        }
    }
}
