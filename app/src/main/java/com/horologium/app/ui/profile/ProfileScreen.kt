package com.horologium.app.ui.profile

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.horologium.app.domain.ConfigApp
import com.horologium.app.domain.ConfigViolacao
import com.horologium.app.domain.Dados
import com.horologium.app.domain.EscalaDia
import com.horologium.app.domain.PeriodoModo
import com.horologium.app.domain.Tema
import com.horologium.app.domain.TipoViolacao
import com.horologium.app.domain.periodo
import com.horologium.app.ui.MESES_CURTOS
import com.horologium.app.ui.fm
import com.horologium.app.ui.BotaoIcone
import com.horologium.app.ui.Chip
import com.horologium.app.ui.Segmentado
import com.horologium.app.ui.card
import com.horologium.app.ui.nomeDia
import com.horologium.app.ui.theme.Horologium
import java.time.LocalDate
import com.horologium.app.ui.IcMinus
import com.horologium.app.ui.IcPlus


private val ROTULO_VIOLACAO = mapOf(
    TipoViolacao.ALMOCO_ACIMA to "Almoço acima de",
    TipoViolacao.ALMOCO_ABAIXO to "Almoço abaixo de",
    TipoViolacao.EXTRA_ACIMA to "Extra por jornada acima de",
)

private fun curta(d: LocalDate) = "${d.dayOfMonth} ${MESES_CURTOS[d.monthValue - 1]}"

@Composable
fun ProfileScreen(
    dados: Dados?,
    hoje: LocalDate,
    salvarEscala: (EscalaDia) -> Unit,
    salvarViolacao: (ConfigViolacao) -> Unit,
    salvarConfig: (ConfigApp) -> Unit,
) {
    val d = dados ?: return
    val c = Horologium.colors
    val cfg = d.config
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 13.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Perfil", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })

        Card("Escala semanal", "Horas mínimas por dia ou folga") {
            d.escala.sortedBy { it.diaSemana }.forEach { e ->
                val nome = nomeDia(e.diaSemana).substringBefore("-")
                Linha {
                    Text(nome, Modifier.width(72.dp), style = MaterialTheme.typography.bodyMedium)
                    // folga=true mantém minutosMin: desligar a folga devolve a meta anterior.
                    if (e.folga) Chip("Folga", c.muted)
                    else Passo(fm(e.minutosMin), e.minutosMin, 0..1440, 30) { salvarEscala(e.copy(minutosMin = it)) }
                    Spacer(Modifier.weight(1f))
                    Text("Folga", style = MaterialTheme.typography.bodySmall, color = c.muted)
                    Switch(
                        e.folga, { salvarEscala(e.copy(folga = it)) },
                        Modifier.semantics { contentDescription = "Folga na $nome" },
                        colors = SwitchDefaults.colors(checkedTrackColor = c.pri, checkedThumbColor = c.onpri),
                    )
                }
            }
        }

        Card("Violações", "Você é avisado quando uma jornada passar do limite") {
            d.violacoes.sortedBy { it.tipo }.forEach { v ->
                Linha {
                    Text(ROTULO_VIOLACAO.getValue(v.tipo), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Passo(fm(v.limiteMin), v.limiteMin, 0..1440, 15) { salvarViolacao(v.copy(limiteMin = it)) } // ativa fica como está (D12)
                }
            }
        }

        Card("Período dos cards", "Define os dados da tela inicial") {
            Segmentado("Período dos cards", listOf(PeriodoModo.ULTIMOS_30 to "Últimos 30 dias", PeriodoModo.CUSTOM to "Personalizado"), cfg.periodoModo) {
                salvarConfig(cfg.copy(periodoModo = it))
            }
            val p = periodo(cfg, hoje)
            val atual = "Período atual: ${curta(p.inicio)} – ${curta(p.fim)}"
            if (cfg.periodoModo == PeriodoModo.CUSTOM) {
                Linha {
                    Text("Começa no dia", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Passo("dia ${cfg.diaIni}", cfg.diaIni, 1..31, 1) { salvarConfig(cfg.copy(diaIni = it)) }
                }
                Linha {
                    Text("Termina no dia", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Passo("dia ${cfg.diaFim}", cfg.diaFim, 1..31, 1) { salvarConfig(cfg.copy(diaFim = it)) }
                }
                Text("$atual. Quando chegar o dia ${cfg.diaIni}, o app muda sozinho para o novo período.",
                    style = MaterialTheme.typography.bodySmall, color = c.muted)
            } else Text(atual, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }

        Card("Tema", null) {
            val escuro = if (cfg.tema == Tema.SISTEMA) isSystemInDarkTheme() else cfg.tema == Tema.ESCURO
            Segmentado("Tema", listOf(Tema.CLARO to "Claro", Tema.ESCURO to "Escuro"), if (escuro) Tema.ESCURO else Tema.CLARO) {
                salvarConfig(cfg.copy(tema = it))
            }
        }

        ContaCard()
    }
}

@Composable
private fun Card(titulo: String, sub: String?, conteudo: @Composable ColumnScope.() -> Unit) {
    val c = Horologium.colors
    Column(Modifier.fillMaxWidth().card(c).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Text(titulo, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { heading() })
            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.muted) }
        }
        conteudo()
    }
}

@Composable
private fun Linha(conteudo: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 52.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    content = conteudo,
)

/** `.step`: ±[passo] dentro de [faixa]; o valor é anunciado ao mudar. */
@Composable
private fun Passo(texto: String, valor: Int, faixa: IntRange, passo: Int, onValor: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        BotaoIcone(IcMinus, "Diminuir", valor > faixa.first) { onValor((valor - passo).coerceIn(faixa)) }
        Text(texto, Modifier.width(52.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        BotaoIcone(IcPlus, "Aumentar", valor < faixa.last) { onValor((valor + passo).coerceIn(faixa)) }
    }
}
