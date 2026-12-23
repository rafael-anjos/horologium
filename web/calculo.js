// Porta 1:1 de app/src/main/java/com/horologium/app/domain/Calculo.kt. Datas são strings ISO locais (D21):
// 'YYYY-MM-DD' e 'YYYY-MM-DDTHH:MM:SS', que ordenam como texto; a aritmética usa Date.UTC para não depender do fuso.

const INICIO = 'INICIO', SAIDA_ALMOCO = 'SAIDA_ALMOCO', RETORNO = 'RETORNO', FIM = 'FIM'
const ORDEM = [INICIO, SAIDA_ALMOCO, RETORNO, FIM]

// Igual ao seed do AppDatabase (D17).
export const PADROES = Object.freeze({
  escala: [1, 2, 3, 4, 5, 6, 7].map(d => ({ diaSemana: d, minutosMin: d === 7 ? 0 : d === 6 ? 240 : 480, folga: d === 7 })),
  violacoes: [
    { tipo: 'ALMOCO_ACIMA', limiteMin: 120, ativa: true },
    { tipo: 'ALMOCO_ABAIXO', limiteMin: 60, ativa: true },
    { tipo: 'EXTRA_ACIMA', limiteMin: 120, ativa: true },
  ],
  config: { periodoModo: 'ULTIMOS_30', diaIni: 21, diaFim: 20, tema: 'SISTEMA', paleta: 'LIMA', toleranciaMin: 0 },
})

const utc = iso => Date.UTC(+iso.slice(0, 4), +iso.slice(5, 7) - 1, +iso.slice(8, 10),
  +iso.slice(11, 13) || 0, +iso.slice(14, 16) || 0, +iso.slice(17, 19) || 0)
const dataIso = ms => new Date(ms).toISOString().slice(0, 10) // ms já está no "fuso" UTC-local de utc(), então toISOString é seguro aqui
const hora = (bs, t) => bs.find(b => b.tipo === t)?.horario
const min = (a, b) => a != null && b != null ? Math.trunc((utc(b) - utc(a)) / 60000) : 0
const porHorario = bs => [...bs].sort((a, b) => a.horario < b.horario ? -1 : a.horario > b.horario ? 1 : 0)
const iguais = (a, b) => a.length === b.length && a.every((x, i) => x === b[i])

export const somarDias = (iso, n) => dataIso(utc(iso) + n * 86400000)
export const diaSemana = iso => new Date(utc(iso)).getUTCDay() || 7

export function agoraLocal(date = new Date()) {
  const p = n => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${p(date.getMonth() + 1)}-${p(date.getDate())}T${p(date.getHours())}:${p(date.getMinutes())}:${p(date.getSeconds())}`
}

export function montarDados(linhas) {
  const escala = new Map(linhas.escala_dia.map(e => [e.dia_semana, { diaSemana: e.dia_semana, minutosMin: e.minutos_min, folga: e.folga }]))
  const vios = new Map(linhas.config_violacao.map(v => [v.tipo, { tipo: v.tipo, limiteMin: v.limite_min, ativa: v.ativa }]))
  const c = linhas.config_app[0]
  return {
    escala: PADROES.escala.map(e => escala.get(e.diaSemana) ?? { ...e }),
    // 19 chars para a comparação de texto valer: 'T08:00' ganha segundos, fração de segundo cai
    escalaAnterior: linhas.escala_anterior.map(e => ({ diaSemana: e.dia_semana, ate: e.ate, minutosMin: e.minutos_min, folga: e.folga, toleranciaMin: e.tolerancia_min })),
    batidas: linhas.batida.map(b => ({ id: b.id, dataJornada: b.data_jornada, tipo: b.tipo, horario: b.horario.length === 16 ? b.horario + ':00' : b.horario.slice(0, 19), editada: b.editada })),
    abonos: linhas.abono.map(a => ({ data: a.data, motivo: a.motivo })),
    feriados: linhas.feriado.map(f => ({ data: f.data, nome: f.nome })),
    violacoes: PADROES.violacoes.map(v => vios.get(v.tipo) ?? { ...v }),
    lidos: new Set(linhas.aviso_lido.map(l => `${l.tipo}|${l.data_jornada}`)),
    config: c ? { periodoModo: c.periodo_modo, diaIni: c.dia_ini, diaFim: c.dia_fim, tema: c.tema, paleta: c.paleta ?? 'LIMA', toleranciaMin: c.tolerancia_min } : { ...PADROES.config },
  }
}

export function trabalhadoMin(batidas) {
  const [i, s, r, f] = ORDEM.map(t => hora(batidas, t))
  return s == null ? min(i, f) : min(i, s) + min(r, f)
}

export function trabalhadoAoVivoMin(batidas, agora) {
  const [i, s, r, f] = ORDEM.map(t => hora(batidas, t))
  const aberto = f != null ? null : r != null ? r : s == null ? i : null
  return trabalhadoMin(batidas) + Math.max(0, min(aberto, agora))
}

export function proximasBatidas(batidas) {
  const tipos = porHorario(batidas).map(b => b.tipo)
  if (tipos.length === 0) return [INICIO]
  if (iguais(tipos, [INICIO])) return [SAIDA_ALMOCO, FIM]
  if (iguais(tipos, [INICIO, SAIDA_ALMOCO])) return [RETORNO]
  if (iguais(tipos, [INICIO, SAIDA_ALMOCO, RETORNO])) return [FIM]
  return []
}

export function sequenciaValida(batidas) {
  const ord = porHorario(batidas)
  const tipos = ord.map(b => b.tipo)
  const prefixo = iguais(ORDEM.slice(0, tipos.length), tipos) || iguais(tipos, [INICIO, FIM])
  return prefixo && ord.every((b, i) => i === 0 || ord[i - 1].horario < b.horario)
}

const LIMITE_JORNADA = 16 * 3600000

/** D38: o "hoje" do app. É ontem enquanto a jornada de ontem está aberta há menos de 16 h e hoje não tem batida. */
export function jornadaAtual(agora, batidas) {
  const hoje = agora.slice(0, 10), ontem = somarDias(hoje, -1)
  const bs = batidas.filter(b => b.dataJornada === ontem), inicio = hora(bs, INICIO)
  const aberta = inicio != null && hora(bs, FIM) == null && utc(agora) - utc(inicio) < LIMITE_JORNADA
  return aberta && !batidas.some(b => b.dataJornada === hoje) ? ontem : hoje
}

/** D38: horário da batida digitada: hora menor ou igual à da batida anterior é do dia seguinte. [outras]: as demais da jornada. */
export function horarioNaJornada(data, tipo, hhmm, outras) {
  const anterior = porHorario(outras.filter(b => ORDEM.indexOf(b.tipo) < ORDEM.indexOf(tipo))).at(-1)?.horario
  const h = `${anterior?.slice(0, 10) ?? data}T${hhmm}:00`
  return anterior == null || h > anterior ? h : somarDias(h, 1) + h.slice(10)
}

export const ERRO_ORDEM = 'Horário fora de ordem: as batidas seguem início, intervalo, retorno e fim, em horários crescentes.'
export const ERRO_LIMITE = 'Com esse horário, a jornada vai até o dia seguinte e passa de 16 horas. Confira o horário.'
export const ERRO_VIZINHA = 'Esse horário entra na jornada do outro dia. Confira os horários dos dois dias.'

/** D38: por que recusar a batida [b] ao lançar ou corrigir, ou null. [batidas]: as do dia dela e dos vizinhos. O que já está gravado segue só [sequenciaValida]. */
export function erroAoLancar(b, batidas) {
  const jornada = porHorario(batidas.filter(x => x.dataJornada === b.dataJornada && x.id !== b.id).concat(b))
  // As 16 h contam até a batida [b]; só o início muda a distância até a última. Jornada já gravada acima do limite pode ser consertada uma batida por vez.
  const ate = b.tipo === INICIO ? jornada.at(-1) : b
  const horarios = dias => batidas.filter(x => x.dataJornada === somarDias(b.dataJornada, dias)).map(x => x.horario)
  if (!sequenciaValida(jornada)) return ERRO_ORDEM
  if (diaSeguinte(ate) && utc(ate.horario) - utc(jornada[0].horario) > LIMITE_JORNADA) return ERRO_LIMITE
  // Só a batida [b] é comparada: jornadas já sobrepostas podem ser consertadas uma batida por vez.
  if (horarios(1).some(h => h < b.horario) || (b.tipo === INICIO && horarios(-1).some(h => h > b.horario))) return ERRO_VIZINHA
  return null
}

export const diaSeguinte = b => b.horario.slice(0, 10) > b.dataJornada

/** D34: escala e tolerância que valiam em [data]: a regra guardada com o menor `ate` que ainda alcança o dia, ou a atual. */
export function regraEm(data, d) {
  const ds = diaSemana(data)
  const antigas = d.escalaAnterior.filter(e => e.diaSemana === ds && e.ate >= data).sort((a, b) => a.ate < b.ate ? -1 : 1)
  if (antigas.length) return antigas[0]
  const atual = d.escala.find(e => e.diaSemana === ds)
  return atual && { ...atual, toleranciaMin: d.config.toleranciaMin }
}

/** D34: regras a guardar antes de mudar a escala de [dias] ou a tolerância. Vazio sem dia realizado a proteger ou se a regra de antes de hoje já foi guardada. */
export function regrasAGuardar(dias, hoje, d) {
  const ate = d.batidas.some(b => b.dataJornada === hoje && b.tipo === FIM) ? hoje : somarDias(hoje, -1)
  if (![...d.batidas.map(b => b.dataJornada), ...d.abonos.map(a => a.data)].some(x => x <= ate)) return []
  return d.escala.filter(e => dias.includes(e.diaSemana) && !d.escalaAnterior.some(a => a.diaSemana === e.diaSemana && a.ate === ate))
    .map(e => ({ ...e, ate, toleranciaMin: d.config.toleranciaMin }))
}

/** D37: feriados nacionais do ano, em ordem. Carnaval e Corpus Christi são ponto facultativo e ficam de fora. */
export function feriadosNacionais(ano) {
  // Páscoa pelo algoritmo gregoriano anônimo (Meeus)
  const div = (x, y) => Math.floor(x / y)
  const a = ano % 19, b = div(ano, 100), c = ano % 100
  const h = (19 * a + b - div(b, 4) - div(b - div(b + 8, 25) + 1, 3) + 15) % 30
  const l = (32 + 2 * (b % 4) + 2 * div(c, 4) - h - c % 4) % 7
  const n = h + l - 7 * div(a + 11 * h + 22 * l, 451) + 114
  const pascoa = dataIso(Date.UTC(ano, div(n, 31) - 1, n % 31 + 1))
  return [
    ['01-01', 'Confraternização Universal'], ['04-21', 'Tiradentes'], ['05-01', 'Dia do Trabalho'], ['09-07', 'Independência do Brasil'],
    ['10-12', 'Nossa Senhora Aparecida'], ['11-02', 'Finados'], ['11-15', 'Proclamação da República'],
    ['11-20', 'Dia Nacional de Zumbi e da Consciência Negra'], ['12-25', 'Natal'],
  ].map(([md, nome]) => ({ data: `${ano}-${md}`, nome })).concat({ data: somarDias(pascoa, -2), nome: 'Sexta-feira Santa' })
    .sort((x, y) => x.data < y.data ? -1 : 1)
}

/** D37: nacionais de hoje (de amanhã, se a jornada de hoje já terminou) até 31/12 do ano seguinte, só em datas ainda sem feriado. */
export function nacionaisQueFaltam(hoje, d) {
  const ano = +hoje.slice(0, 4)
  const desde = d.batidas.some(b => b.dataJornada === hoje && b.tipo === FIM) ? somarDias(hoje, 1) : hoje // D34: dia realizado não muda
  return [ano, ano + 1].flatMap(feriadosNacionais).filter(f => f.data >= desde && !d.feriados.some(x => x.data === f.data))
}

export function resumos(periodo, hoje, d) {
  const porDia = new Map()
  for (const b of d.batidas) porDia.set(b.dataJornada, [...(porDia.get(b.dataJornada) ?? []), b])
  const abonados = new Set(d.abonos.map(a => a.data))
  const feriados = new Set(d.feriados.map(f => f.data))
  const inicioUso = [...d.batidas.map(b => b.dataJornada), ...abonados].sort()[0] ?? hoje
  const limites = new Map(d.violacoes.filter(v => v.ativa).map(v => [v.tipo, v.limiteMin]))

  const out = []
  for (let data = periodo.inicio; data <= periodo.fim; data = somarDias(data, 1)) {
    const bs = porHorario(porDia.get(data) ?? [])
    const esc = regraEm(data, d)
    const folga = esc?.folga === true
    const feriado = feriados.has(data)
    const meta = esc == null || folga || feriado ? 0 : esc.minutosMin
    const abono = abonados.has(data)
    const temFim = bs.some(b => b.tipo === FIM)
    const trab = trabalhadoMin(bs)
    // D35: dentro da tolerância não é extra nem falta; acima dela conta inteiro. Dia sem batida é falta cheia.
    const dif = bs.length > 0 && Math.abs(trab - meta) <= esc?.toleranciaMin ? 0 : trab - meta
    const saldo =
      data > hoje || data < inicioUso ? 0
        : data === hoje && !temFim ? 0 // D3
          : abono ? Math.max(0, dif) // D1
            : dif
    const estado =
      data > hoje ? 'FUTURO'
        : data === hoje ? 'HOJE' // antes de ANTES_DO_USO: inicioUso pode ser futuro (abono lançado adiante)
          : data < inicioUso ? 'ANTES_DO_USO'
            : folga ? 'FOLGA'
              : feriado ? 'FERIADO'
                : abono ? 'ABONO'
                  : bs.length === 0 && meta > 0 ? 'SEM_LANCAMENTO'
                    : saldo > 0 ? 'POSITIVO'
                      : saldo < 0 ? 'NEGATIVO'
                        : 'ZERO'
    // Hoje sem batida em folga, feriado ou abono não é "sem lançamento" nem "em andamento": as telas e o relatório dizem o tipo do dia.
    const situacao = estado === 'HOJE' && bs.length === 0 ? (folga ? 'FOLGA' : feriado ? 'FERIADO' : abono ? 'ABONO' : estado) : estado
    const s = hora(bs, SAIDA_ALMOCO), r = hora(bs, RETORNO)
    const almoco = s != null && r != null ? min(s, r) : null
    const violacoes = []
    if (limites.has('ALMOCO_ACIMA') && almoco != null && almoco > limites.get('ALMOCO_ACIMA')) violacoes.push('ALMOCO_ACIMA')
    if (limites.has('ALMOCO_ABAIXO') && almoco != null && almoco < limites.get('ALMOCO_ABAIXO')) violacoes.push('ALMOCO_ABAIXO')
    if (limites.has('EXTRA_ACIMA') && temFim && saldo > limites.get('EXTRA_ACIMA')) violacoes.push('EXTRA_ACIMA')
    out.push({ data, estado, situacao, batidas: bs, trabalhadoMin: trab, metaMin: meta, saldoMin: saldo, violacoes, semFinalizar: data < hoje && bs.length > 0 && !temFim })
  }
  return out
}

export function periodo(config, hoje) {
  if (config.periodoModo === 'ULTIMOS_30') return { inicio: somarDias(hoje, -29), fim: hoje }
  // m pode sair de 0..11: Date.UTC rola para o ano vizinho, como YearMonth.minusMonths/plusMonths
  const cl = (y, m, dia) => dataIso(Date.UTC(y, m, Math.min(Math.max(dia, 1), new Date(Date.UTC(y, m + 1, 0)).getUTCDate())))
  const y = +hoje.slice(0, 4), m = +hoje.slice(5, 7) - 1
  let a = cl(y, m, config.diaIni)
  if (a > hoje) a = cl(y, m - 1, config.diaIni)
  const ya = +a.slice(0, 4), ma = +a.slice(5, 7) - 1
  const b = config.diaFim >= config.diaIni ? cl(ya, ma, config.diaFim) : cl(ya, ma + 1, config.diaFim)
  return { inicio: a, fim: b }
}

export function resumoPeriodo(dias) {
  return {
    diasTrabalhados: dias.filter(r => r.batidas.length > 0).length,
    saldoMin: dias.reduce((s, r) => s + r.saldoMin, 0),
    violacoes: dias.reduce((s, r) => s + r.violacoes.length, 0),
  }
}

export function avisos(hoje, d) {
  const p = periodo(d.config, hoje)
  const lista = resumos({ inicio: p.inicio, fim: p.fim < hoje ? p.fim : hoje }, hoje, d).flatMap(r => {
    const itens = r.violacoes.map(v => [v, v === 'EXTRA_ACIMA' ? r.saldoMin : min(hora(r.batidas, SAIDA_ALMOCO), hora(r.batidas, RETORNO))])
    if (r.saldoMin < 0 && !r.semFinalizar) itens.push(['HORA_FALTA', -r.saldoMin])
    if (r.semFinalizar) itens.push(['SEM_FINALIZAR', 0])
    return itens.map(([tipo, minutos]) => ({ tipo, dataJornada: r.data, minutos, lido: d.lidos.has(`${tipo}|${r.data}`) }))
  })
  // sort é estável, como o sortedWith do Kotlin: não lidos primeiro, depois data decrescente
  return lista.sort((a, b) => (a.lido - b.lido) || (a.dataJornada < b.dataJornada ? 1 : a.dataJornada > b.dataJornada ? -1 : 0))
}

export const DIAS = ['Segunda-feira', 'Terça-feira', 'Quarta-feira', 'Quinta-feira', 'Sexta-feira', 'Sábado', 'Domingo'] // ISO 1..7
export const TEXTO_ESTADO = {
  ZERO: 'dia trabalhado', POSITIVO: 'hora extra', NEGATIVO: 'hora falta', SEM_LANCAMENTO: 'sem lançamento', ABONO: 'abonado',
  FOLGA: 'folga', FERIADO: 'feriado', HOJE: 'hoje', FUTURO: 'ainda não aconteceu', ANTES_DO_USO: 'antes do início do uso',
}

const duracao = m => `${m < 0 ? '-' : ''}${Math.trunc(Math.abs(m) / 60)}:${String(Math.abs(m) % 60).padStart(2, '0')}`

/** D36: linhas do relatório (cabeçalho, um dia por linha em ordem crescente, total) e o resumo do período. */
export function relatorio(periodo, hoje, d) {
  const dias = resumos({ inicio: periodo.inicio, fim: periodo.fim < hoje ? periodo.fim : hoje }, hoje, d).filter(r => r.estado !== 'ANTES_DO_USO')
  const motivos = new Map(d.abonos.map(a => [a.data, a.motivo]))
  const resumo = resumoPeriodo(dias)
  const linhas = [
    ['Data', 'Dia', 'Início', 'Saída almoço', 'Retorno', 'Fim', 'Trabalhado', 'Meta', 'Saldo', 'Situação', 'Motivo do abono'],
    ...dias.map(r => [
      `${r.data.slice(8, 10)}/${r.data.slice(5, 7)}/${r.data.slice(0, 4)}`, DIAS[diaSemana(r.data) - 1],
      ...ORDEM.map(t => r.batidas.find(b => b.tipo === t)).map(b => b ? b.horario.slice(11, 16) + (diaSeguinte(b) ? ' (+1)' : '') : ''),
      duracao(r.trabalhadoMin), duracao(r.metaMin), duracao(r.saldoMin),
      r.semFinalizar ? 'sem finalizar' : TEXTO_ESTADO[r.situacao], motivos.get(r.data) ?? '',
    ]),
    ['Total', '', '', '', '', '', duracao(dias.reduce((s, r) => s + r.trabalhadoMin, 0)), '', duracao(resumo.saldoMin), '', ''],
  ]
  return { linhas, resumo }
}

// Motivo é texto livre: o apóstrofo impede a planilha de executar como fórmula.
const semFormula = t => /^[=+\-@\t\r]/.test(t) ? "'" + t : t
const celula = t => /[";\r\n]/.test(t) ? `"${t.replaceAll('"', '""')}"` : t

/** CSV (D36): BOM, ';', CRLF e aspas do RFC 4180. */
export function relatorioCsv(periodo, hoje, d) {
  return '\uFEFF' + relatorio(periodo, hoje, d).linhas
    .map(l => l.map((t, i) => celula(i === 10 ? semFormula(t) : t)).join(';') + '\r\n').join('')
}
