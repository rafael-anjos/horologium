package com.horologium.app.ui.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.horologium.app.domain.ConfigApp
import com.horologium.app.domain.ConfigViolacao
import com.horologium.app.domain.Dados
import com.horologium.app.domain.EscalaDia
import com.horologium.app.domain.Feriado
import com.horologium.app.domain.Paleta
import com.horologium.app.domain.PeriodoModo
import com.horologium.app.domain.Tema
import com.horologium.app.domain.TipoViolacao
import com.horologium.app.domain.nacionaisQueFaltam
import com.horologium.app.domain.periodo
import com.horologium.app.ui.Botao
import com.horologium.app.ui.BotaoIcone
import com.horologium.app.ui.Campo
import com.horologium.app.ui.Chip
import com.horologium.app.ui.IcHist
import com.horologium.app.ui.IcMinus
import com.horologium.app.ui.IcPlus
import com.horologium.app.ui.MESES_CURTOS
import com.horologium.app.ui.Segmentado
import com.horologium.app.ui.Selo
import com.horologium.app.ui.card
import com.horologium.app.ui.encolhe
import com.horologium.app.ui.fm
import com.horologium.app.ui.history.CampoData
import com.horologium.app.ui.history.DDMMAAAA
import com.horologium.app.domain.nomeDia
import com.horologium.app.ui.pressao
import com.horologium.app.ui.sheets.IcCal
import com.horologium.app.ui.sheets.IcPen
import com.horologium.app.ui.sheets.IcWarn
import com.horologium.app.ui.sheets.IcX
import com.horologium.app.ui.theme.Horologium
import com.horologium.app.ui.theme.amostra
import com.horologium.app.ui.traco
import java.time.LocalDate


private val ROTULO_VIOLACAO = mapOf(
    TipoViolacao.ALMOCO_ACIMA to "Almoço acima de",
    TipoViolacao.ALMOCO_ABAIXO to "Almoço abaixo de",
    TipoViolacao.EXTRA_ACIMA to "Extra por jornada acima de",
)

internal val IcRelogio = traco("relogio", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0", "M12 7v5l3 2")
private val IcTema = traco("tema", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0", "M12 3v18M12 7.5h7.6M12 12h9M12 16.5h7.6")
private val NOME_PALETA = mapOf(Paleta.LIMA to "Lima", Paleta.MARINHO to "Marinho", Paleta.FLORESTA to "Floresta",
    Paleta.OCEANO to "Oceano", Paleta.VINHO to "Vinho", Paleta.COBALTO to "Cobalto")

private fun curta(d: LocalDate) = "${d.dayOfMonth} ${MESES_CURTOS[d.monthValue - 1]}"

@Composable
fun ProfileScreen(
    dados: Dados?,
    hoje: LocalDate,
    salvarEscala: (EscalaDia) -> Unit,
    salvarViolacao: (ConfigViolacao) -> Unit,
    salvarConfig: (ConfigApp) -> Unit,
    salvarFeriado: (Feriado) -> Unit,
    adicionarFeriados: (List<Feriado>) -> Unit,
    removerFeriado: (LocalDate) -> Unit,
) {
    val d = dados ?: return
    val c = Horologium.colors
    val cfg = d.config
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 13.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Perfil", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })

        Card(IcCal, "Escala semanal", "Horas mínimas por dia ou folga") {
            // Um rótulo só para a coluna do switch: repetido em cada linha, não cabia em 320dp.
            Text("Folga", Modifier.align(Alignment.End).width(52.dp), style = MaterialTheme.typography.bodySmall, color = c.muted, textAlign = TextAlign.Center)
            d.escala.sortedBy { it.diaSemana }.forEach { e ->
                val nome = nomeDia(e.diaSemana).substringBefore("-")
                Linha {
                    // Colunas fixas: o nome encolhe (até 10sp) em vez de empurrar o switch para fora do card.
                    BasicText(nome, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(color = c.ink), maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 13.sp))
                    Box(Modifier.width(152.dp), contentAlignment = Alignment.Center) {
                        // folga=true mantém minutosMin: desligar a folga devolve a meta anterior.
                        if (e.folga) Chip("Folga", c.muted)
                        else Passo(nome, fm(e.minutosMin), e.minutosMin, 0..1440, 30) { salvarEscala(e.copy(minutosMin = it)) }
                    }
                    Switch(
                        e.folga, { salvarEscala(e.copy(folga = it)) },
                        Modifier.semantics { contentDescription = "Folga na $nome" },
                        colors = SwitchDefaults.colors(checkedTrackColor = c.pri, checkedThumbColor = c.onpri),
                    )
                }
            }
            Text("Mudanças valem daqui para a frente. Dias já realizados não mudam.", style = MaterialTheme.typography.bodySmall, color = c.muted)
        }

        Card(IcRelogio, "Tolerância", "Diferença por dia que não conta como extra nem falta") {
            Linha {
                Text("Ignorar até", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Passo("tolerância", "${cfg.toleranciaMin} min", cfg.toleranciaMin, 0..60, 5) { salvarConfig(cfg.copy(toleranciaMin = it)) }
            }
            Text(if (cfg.toleranciaMin == 0) "Sem tolerância: todo minuto conta."
                else "Passou de ${cfg.toleranciaMin} min, a diferença conta inteira. Dias já realizados não mudam.",
                style = MaterialTheme.typography.bodySmall, color = c.muted)
        }

        Card(IcCal, "Feriados", "Contam como folga: sem meta nem falta") {
            Feriados(d, hoje, salvarFeriado, adicionarFeriados, removerFeriado)
        }

        Card(IcWarn, "Violações", "Você é avisado quando uma jornada passar do limite") {
            d.violacoes.sortedBy { it.tipo }.forEach { v ->
                Linha {
                    Text(ROTULO_VIOLACAO.getValue(v.tipo), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Passo(ROTULO_VIOLACAO.getValue(v.tipo), fm(v.limiteMin), v.limiteMin, 0..1440, 15) { salvarViolacao(v.copy(limiteMin = it)) } // ativa fica como está (D12)
                }
            }
        }

        LembretesCard()

        Card(IcHist, "Período dos cards", "Define os dados da tela inicial") {
            Segmentado("Período dos cards", listOf(PeriodoModo.ULTIMOS_30 to "Últimos 30 dias", PeriodoModo.CUSTOM to "Personalizado"), cfg.periodoModo) {
                salvarConfig(cfg.copy(periodoModo = it))
            }
            val p = periodo(cfg, hoje)
            val atual = "Período atual: ${curta(p.inicio)} – ${curta(p.fim)}"
            if (cfg.periodoModo == PeriodoModo.CUSTOM) {
                Linha {
                    Text("Começa no dia", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Passo("Começa no dia", "dia ${cfg.diaIni}", cfg.diaIni, 1..31, 1) { salvarConfig(cfg.copy(diaIni = it)) }
                }
                Linha {
                    Text("Termina no dia", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Passo("Termina no dia", "dia ${cfg.diaFim}", cfg.diaFim, 1..31, 1) { salvarConfig(cfg.copy(diaFim = it)) }
                }
                Text("$atual. Quando chegar o dia ${cfg.diaIni}, o app muda sozinho para o novo período.",
                    style = MaterialTheme.typography.bodySmall, color = c.muted)
            } else Text(atual, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }

        Card(IcTema, "Tema", "Aparência do app neste e nos outros aparelhos") {
            val escuro = if (cfg.tema == Tema.SISTEMA) isSystemInDarkTheme() else cfg.tema == Tema.ESCURO
            Segmentado("Tema", listOf(Tema.CLARO to "Claro", Tema.ESCURO to "Escuro"), if (escuro) Tema.ESCURO else Tema.CLARO) {
                salvarConfig(cfg.copy(tema = it))
            }
            Text("Paleta", style = MaterialTheme.typography.bodySmall, color = c.muted)
            Column(Modifier.selectableGroup().semantics { contentDescription = "Paleta" }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Paleta.entries.chunked(3).forEach { linha ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        linha.forEach { p -> OpcaoPaleta(p, p == cfg.paleta, Modifier.weight(1f)) { salvarConfig(cfg.copy(paleta = p)) } }
                    }
                }
            }
        }

        ContaCard()
    }
}

/** D37: os próximos 5 ou todos (com os passados), o formulário e os nacionais. */
@Composable
private fun Feriados(d: Dados, hoje: LocalDate, salvar: (Feriado) -> Unit, adicionar: (List<Feriado>) -> Unit, remover: (LocalDate) -> Unit) {
    val c = Horologium.colors
    var todos by rememberSaveable { mutableStateOf(false) }
    var escolhida by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    val data = escolhida ?: hoje
    var nome by rememberSaveable { mutableStateOf("") }
    val proximos = d.feriados.filter { it.data >= hoje }.take(5) // o DAO já ordena por data
    val lista = if (todos) d.feriados else proximos
    if (lista.isEmpty()) Text("Nenhum feriado de hoje em diante.", style = MaterialTheme.typography.bodySmall, color = c.muted)
    lista.forEach { f ->
        val dia = f.data.format(DDMMAAAA)
        Linha {
            Column(Modifier.weight(1f)) {
                Text(f.nome, style = MaterialTheme.typography.bodyMedium)
                Text("$dia · ${nomeDia(f.data.dayOfWeek)}", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            BotaoIcone(IcX, "Remover ${f.nome}, $dia") { remover(f.data) }
        }
    }
    if (d.feriados.size > proximos.size) Botao(if (todos) "Ver só os próximos" else "Ver todos (${d.feriados.size})", null, Modifier.fillMaxWidth(), suave = true) { todos = !todos }
    CampoData("Data do feriado", data) { escolhida = it }
    Campo(nome, { nome = it.take(60) }, "Nome do feriado", IcPen)
    Botao("Adicionar feriado", IcPlus, Modifier.fillMaxWidth(), habilitado = nome.isNotBlank()) { salvar(Feriado(data, nome.trim())); nome = "" }
    val faltam = nacionaisQueFaltam(hoje, d)
    Botao("Adicionar nacionais", IcCal, Modifier.fillMaxWidth(), suave = true, habilitado = faltam.isNotEmpty()) { adicionar(faltam) }
    Text(
        (if (faltam.isEmpty()) "Nacionais já adicionados até 31/12/${hoje.year + 1}. " else "") +
            "Repetir a data troca o nome. Uma data passada muda só aquele dia.",
        style = MaterialTheme.typography.bodySmall, color = c.muted,
    )
}

@Composable
internal fun Card(icone: ImageVector, titulo: String, sub: String, conteudo: @Composable ColumnScope.() -> Unit) {
    val c = Horologium.colors
    Column(Modifier.fillMaxWidth().card(c).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TituloCard(icone, titulo, sub)
        conteudo()
    }
}

@Composable
internal fun TituloCard(icone: ImageVector, titulo: String, sub: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Selo(icone)
    Column {
        Text(titulo, style = MaterialTheme.typography.labelMedium, modifier = Modifier.semantics { heading() })
        Text(sub, style = MaterialTheme.typography.bodySmall, color = Horologium.colors.muted)
    }
}

/** Miniatura da paleta: fundo na cor principal, nome na secundária e uma tecla no destaque. */
@Composable
private fun OpcaoPaleta(p: Paleta, sel: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Horologium.colors
    val (principal, secundaria, destaque) = p.amostra
    val toque = remember { MutableInteractionSource() }
    Column(
        modifier.encolhe(pressao(toque), .06f)
            .border(3.dp, animateColorAsState(if (sel) c.accT else Color.Transparent, label = "sel").value, RoundedCornerShape(20.dp)).padding(5.dp)
            .clip(RoundedCornerShape(16.dp)).background(principal).border(1.dp, c.line, RoundedCornerShape(16.dp))
            .selectable(sel, toque, LocalIndication.current, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 76.dp).padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(NOME_PALETA.getValue(p), style = MaterialTheme.typography.labelMedium.copy(color = secundaria), maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 13.sp))
        Box(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(6.dp)).background(destaque))
    }
}

@Composable
internal fun Linha(conteudo: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 52.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    content = conteudo,
)

/** `.step`: ±[passo] dentro de [faixa]; o valor é anunciado ao mudar. [nome] distingue os botões no TalkBack ("Aumentar Segunda"). */
@Composable
internal fun Passo(nome: String, texto: String, valor: Int, faixa: IntRange, passo: Int, onValor: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        BotaoIcone(IcMinus, "Diminuir $nome", valor > faixa.first) { onValor((valor - passo).coerceIn(faixa)) }
        // O valor novo entra pelo lado do botão usado: subindo no +, descendo no −.
        AnimatedContent(
            valor to texto, Modifier.width(48.dp).semantics { liveRegion = LiveRegionMode.Polite }, label = "valor",
            transitionSpec = {
                val lado = if (targetState.first > initialState.first) 1 else -1
                (slideInVertically { it * lado } + fadeIn()) togetherWith (slideOutVertically { -it * lado } + fadeOut())
            },
        ) { (_, t) -> Text(t, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
        BotaoIcone(IcPlus, "Aumentar $nome", valor < faixa.last) { onValor((valor + passo).coerceIn(faixa)) }
    }
}
