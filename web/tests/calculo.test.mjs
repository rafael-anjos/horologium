// Porta 1:1 do app/src/test/.../domain/CalculoTest.kt (mesmos nomes e dados), mais montarDados e agoraLocal.
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { isDeepStrictEqual } from 'node:util'
import {
  PADROES, montarDados, trabalhadoMin, trabalhadoAoVivoMin, proximasBatidas, sequenciaValida,
  resumos, periodo, resumoPeriodo, avisos, agoraLocal, somarDias, diaSemana,
  regrasAGuardar, feriadosNacionais, nacionaisQueFaltam, relatorioCsv,
  jornadaAtual, horarioNaJornada, erroAoLancar, diaSeguinte, ERRO_ORDEM, ERRO_LIMITE, ERRO_VIZINHA,
} from '../calculo.js'

// 2026-11-22 domingo, 23 segunda ... 28 sábado
const dom = '2026-11-22', seg = '2026-11-23', ter = '2026-11-24', qua = '2026-11-25', sab = '2026-11-21'

const escala = [1, 2, 3, 4, 5, 6, 7].map(d =>
  d === 6 ? { diaSemana: d, minutosMin: 240, folga: false }
    : d === 7 ? { diaSemana: d, minutosMin: 0, folga: true }
      : { diaSemana: d, minutosMin: 480, folga: false })
const violacoes = [
  { tipo: 'ALMOCO_ACIMA', limiteMin: 120, ativa: true },
  { tipo: 'ALMOCO_ABAIXO', limiteMin: 60, ativa: true },
  { tipo: 'EXTRA_ACIMA', limiteMin: 120, ativa: true },
]
const configApp = { periodoModo: 'ULTIMOS_30', diaIni: 21, diaFim: 20, tema: 'SISTEMA', paleta: 'LIMA', toleranciaMin: 0 }

let seq = 0
const b = (dia, tipo, hhmm) => ({ id: `b${seq++}`, dataJornada: dia, tipo, horario: `${dia}T${hhmm}:00`, editada: false })
const TIPOS = ['INICIO', 'SAIDA_ALMOCO', 'RETORNO', 'FIM']
const jornada = (dia, ...h) => h.map((x, i) => b(dia, TIPOS[i], x))
const inicioFim = (dia, i, f) => [b(dia, 'INICIO', i), b(dia, 'FIM', f)]
const dados = (batidas = [], { abonos = [], lidos = new Set(), esc = escala, vio = violacoes, config = configApp, anterior = [], feriados = [] } = {}) =>
  ({ escala: esc, escalaAnterior: anterior, batidas, abonos, feriados, violacoes: vio, lidos, config })
const dia = (data, hoje, d) => {
  const rs = resumos({ inicio: data, fim: data }, hoje, d)
  assert.equal(rs.length, 1)
  return rs[0]
}
const aviso = (tipo, dataJornada, minutos, lido) => ({ tipo, dataJornada, minutos, lido })
const contem = (lista, x) => lista.some(y => isDeepStrictEqual(y, x))

// trabalhado / saldo

test('quatroBatidas_08a12_13a17_trabalha480_saldoZero', () => {
  const bs = jornada(seg, '08:00', '12:00', '13:00', '17:00')
  assert.equal(trabalhadoMin(bs), 480)
  const r = dia(seg, qua, dados(bs))
  assert.equal(r.trabalhadoMin, 480)
  assert.equal(r.metaMin, 480)
  assert.equal(r.saldoMin, 0)
  assert.equal(r.estado, 'ZERO')
  assert.equal(r.semFinalizar, false)
})

test('sabado_duasBatidas_meta240', () => {
  const bs = [b(sab, 'INICIO', '08:00'), b(sab, 'FIM', '12:00')]
  const r = dia(sab, qua, dados(bs))
  assert.equal(r.trabalhadoMin, 240)
  assert.equal(r.metaMin, 240)
  assert.equal(r.saldoMin, 0)
})

test('jornadaAberta_ISR_contaSoIS_eSemFinalizarNoDiaSeguinte', () => {
  const bs = jornada(seg, '08:00', '12:00', '13:00')
  assert.equal(trabalhadoMin(bs), 240)
  const noDia = dia(seg, seg, dados(bs))
  assert.equal(noDia.estado, 'HOJE')
  assert.equal(noDia.semFinalizar, false)
  const depois = dia(seg, ter, dados(bs))
  assert.equal(depois.semFinalizar, true)
  assert.equal(depois.trabalhadoMin, 240)
  assert.equal(depois.saldoMin, -240)
  assert.equal(depois.estado, 'NEGATIVO')
})

test('diaPassadoSemBatidaSemAbono_faltaAutomatica', () => {
  const d = dados(jornada(seg, '08:00', '12:00', '13:00', '17:00'))
  const r = dia(ter, qua, d)
  assert.equal(r.estado, 'SEM_LANCAMENTO')
  assert.equal(r.saldoMin, -480)
})

test('abono_semBatida_saldoZero', () => {
  const d = dados(jornada(seg, '08:00', '17:00'), { abonos: [{ data: ter, motivo: 'médico' }] })
  const r = dia(ter, qua, d)
  assert.equal(r.estado, 'ABONO')
  assert.equal(r.saldoMin, 0)
})

test('abono_trabalhouMenosQueMeta_saldoZero', () => {
  const d = dados(jornada(ter, '08:00', '10:00'), { abonos: [{ data: ter, motivo: 'médico' }] })
  assert.equal(dia(ter, qua, d).saldoMin, 0)
})

test('abono_trabalhouMaisQueMeta_saldoExtra', () => {
  const d = dados(inicioFim(ter, '08:00', '17:00'), { abonos: [{ data: ter, motivo: 'médico' }] })
  const r = dia(ter, qua, d)
  assert.equal(r.estado, 'ABONO')
  assert.equal(r.saldoMin, 60)
})

test('folgaTrabalhada_viraExtra', () => {
  const r = dia(dom, qua, dados([b(dom, 'INICIO', '08:00'), b(dom, 'FIM', '10:00')]))
  assert.equal(r.estado, 'FOLGA')
  assert.equal(r.metaMin, 0)
  assert.equal(r.saldoMin, 120)
})

test('folgaSemBatida_naoGeraFalta', () => {
  const r = dia(dom, qua, dados(jornada(sab, '08:00', '12:00')))
  assert.equal(r.estado, 'FOLGA')
  assert.equal(r.saldoMin, 0)
})

test('semEscalaParaODia_meta0SemExcecao', () => {
  const d = dados(jornada(ter, '08:00', '09:00'), { esc: [] })
  const r = dia(ter, qua, d)
  assert.equal(r.metaMin, 0)
  assert.equal(r.saldoMin, 60)
})

// D3 e prioridade de estados

test('hojeSemFim_saldoZero', () => {
  const r = dia(qua, qua, dados([b(qua, 'INICIO', '08:00')]))
  assert.equal(r.estado, 'HOJE')
  assert.equal(r.saldoMin, 0)
})

test('hojeComFim_entraNoSaldo', () => {
  const r = dia(qua, qua, dados(inicioFim(qua, '08:00', '18:00')))
  assert.equal(r.estado, 'HOJE')
  assert.equal(r.saldoMin, 120)
})

test('hojeSemBatida_naoEFalta', () => {
  const r = dia(qua, qua, dados(jornada(seg, '08:00', '17:00')))
  assert.equal(r.estado, 'HOJE')
  assert.equal(r.saldoMin, 0)
})

test('hojeTemPrioridadeSobreFolga', () => {
  assert.equal(dia(dom, dom, dados(jornada(sab, '08:00', '12:00'))).estado, 'HOJE')
})

test('hojeTemPrioridadeSobreAntesDoUso', () => {
  // único dado é um abono futuro: inicioUso > hoje
  const d = dados([], { abonos: [{ data: '2026-11-28', motivo: 'férias' }] })
  assert.equal(dia(qua, qua, d).estado, 'HOJE')
})

test('futuro_eAntesDoUso', () => {
  const d = dados(jornada(ter, '08:00', '17:00'))
  const antes = dia(seg, qua, d)
  assert.equal(antes.estado, 'ANTES_DO_USO')
  assert.equal(antes.saldoMin, 0)
  assert.equal(dia(dom, qua, d).estado, 'ANTES_DO_USO') // folga antes do uso
  const fut = dia('2026-11-26', qua, d)
  assert.equal(fut.estado, 'FUTURO')
  assert.equal(fut.saldoMin, 0)
})

test('inicioUsoSemDados_eHoje', () => {
  assert.equal(dia(ter, qua, dados()).estado, 'ANTES_DO_USO')
})

test('inicioUso_consideraAbono', () => {
  const d = dados([], { abonos: [{ data: seg, motivo: 'x' }] })
  assert.equal(dia(ter, qua, d).estado, 'SEM_LANCAMENTO')
  assert.equal(dia(sab, qua, d).estado, 'ANTES_DO_USO')
})

test('folgaTemPrioridadeSobreAbono', () => {
  const d = dados(jornada(sab, '08:00', '12:00'), { abonos: [{ data: dom, motivo: 'x' }] })
  assert.equal(dia(dom, qua, d).estado, 'FOLGA')
})

test('positivoENegativo', () => {
  const d = dados([...inicioFim(seg, '08:00', '17:30'), ...inicioFim(ter, '08:00', '15:00')])
  assert.equal(dia(seg, qua, d).estado, 'POSITIVO')
  assert.equal(dia(ter, qua, d).estado, 'NEGATIVO')
})

test('resumos_umPorDiaCrescente', () => {
  const rs = resumos({ inicio: dom, fim: qua }, qua, dados())
  assert.deepEqual(rs.map(r => r.data), [dom, seg, ter, qua])
})

// violações

const vios = (...h) => dia(seg, qua, dados(jornada(seg, ...h))).violacoes

test('almocoAcima_limiteExato', () => {
  assert.deepEqual(vios('08:00', '12:00', '14:00', '18:00'), [])
  assert.deepEqual(vios('08:00', '12:00', '14:01', '18:01'), ['ALMOCO_ACIMA'])
})

test('almocoAbaixo_limiteExato', () => {
  assert.deepEqual(vios('08:00', '12:00', '13:00', '17:00'), [])
  assert.deepEqual(vios('08:00', '12:00', '12:59', '16:59'), ['ALMOCO_ABAIXO'])
})

test('extraAcima_limiteExato', () => {
  assert.deepEqual(vios('08:00', '12:00', '13:00', '19:00'), [])
  assert.deepEqual(vios('08:00', '12:00', '13:00', '19:01'), ['EXTRA_ACIMA'])
})

test('extraSemFim_naoViola', () => {
  assert.deepEqual(vios('06:00', '12:00', '13:00'), [])
  // saldo +180 > limite 120, mas sem FIM não há EXTRA_ACIMA
  const r = dia(seg, qua, dados(jornada(seg, '06:00', '17:00')))
  assert.equal(r.saldoMin, 180)
  assert.deepEqual(r.violacoes, [])
})

test('almocoSemRetorno_naoViola', () => {
  assert.deepEqual(vios('08:00', '08:10'), [])
  assert.deepEqual(dia(seg, ter, dados(jornada(seg, '08:00', '08:10'))).violacoes, [])
})

test('violacaoInativa_ignorada', () => {
  const d = dados(jornada(seg, '08:00', '12:00', '12:30', '16:30'),
    { vio: [{ tipo: 'ALMOCO_ABAIXO', limiteMin: 60, ativa: false }] })
  assert.deepEqual(dia(seg, qua, d).violacoes, [])
})

// sequenciaValida / proximasBatidas

test('sequenciaValida_aceitaPrefixos', () => {
  assert.equal(sequenciaValida([]), true)
  assert.equal(sequenciaValida(jornada(seg, '08:00')), true)
  assert.equal(sequenciaValida(jornada(seg, '08:00', '12:00', '13:00', '17:00')), true)
  assert.equal(sequenciaValida([b(seg, 'INICIO', '08:00'), b(seg, 'FIM', '12:00')]), true)
})

test('sequenciaValida_rejeitaRetornoAntesDaSaida', () => {
  assert.equal(sequenciaValida([b(seg, 'INICIO', '08:00'), b(seg, 'SAIDA_ALMOCO', '12:00'), b(seg, 'RETORNO', '11:00')]), false)
})

test('sequenciaValida_rejeitaDuplicado', () => {
  assert.equal(sequenciaValida([b(seg, 'INICIO', '08:00'), b(seg, 'INICIO', '09:00')]), false)
})

test('sequenciaValida_rejeitaFimAposSaidaSemRetorno', () => {
  assert.equal(sequenciaValida([b(seg, 'INICIO', '08:00'), b(seg, 'SAIDA_ALMOCO', '12:00'), b(seg, 'FIM', '17:00')]), false)
})

test('sequenciaValida_rejeitaHorarioIgualOuSemInicio', () => {
  assert.equal(sequenciaValida([b(seg, 'INICIO', '08:00'), b(seg, 'FIM', '08:00')]), false)
  assert.equal(sequenciaValida([b(seg, 'FIM', '08:00')]), false)
})

test('proximasBatidas_todosOsEstados', () => {
  assert.deepEqual(proximasBatidas([]), ['INICIO'])
  assert.deepEqual(proximasBatidas(jornada(seg, '08:00')), ['SAIDA_ALMOCO', 'FIM'])
  assert.deepEqual(proximasBatidas(jornada(seg, '08:00', '12:00')), ['RETORNO'])
  assert.deepEqual(proximasBatidas(jornada(seg, '08:00', '12:00', '13:00')), ['FIM'])
  assert.deepEqual(proximasBatidas(jornada(seg, '08:00', '12:00', '13:00', '17:00')), [])
  assert.deepEqual(proximasBatidas([b(seg, 'INICIO', '08:00'), b(seg, 'FIM', '12:00')]), [])
})

// trabalhadoAoVivoMin

test('trabalhadoAoVivo_somaIntervaloAberto', () => {
  const agora = `${seg}T10:30:00`
  assert.equal(trabalhadoAoVivoMin([], agora), 0)
  assert.equal(trabalhadoAoVivoMin(jornada(seg, '08:00'), agora), 150)
  assert.equal(trabalhadoAoVivoMin(jornada(seg, '08:00', '12:00'), `${seg}T12:40:00`), 240)
  assert.equal(trabalhadoAoVivoMin(jornada(seg, '08:00', '12:00', '13:00'), `${seg}T13:30:00`), 270)
  assert.equal(trabalhadoAoVivoMin(jornada(seg, '08:00', '12:00', '13:00', '17:00'), `${seg}T20:00:00`), 480)
})

// periodo

test('periodo_ultimos30', () => {
  assert.deepEqual(periodo(configApp, qua), { inicio: '2026-10-27', fim: qua })
})

const custom = (ini, fim) => ({ periodoModo: 'CUSTOM', diaIni: ini, diaFim: fim, tema: 'SISTEMA' })
const p = (inicio, fim) => ({ inicio, fim })

test('periodo_custom_inicioNoMesAtual', () => {
  assert.deepEqual(periodo(custom(21, 20), '2026-11-25'), p('2026-11-21', '2026-12-20'))
})

test('periodo_custom_inicioAindaNaoChegou_usaMesAnterior', () => {
  assert.deepEqual(periodo(custom(21, 20), '2026-11-10'), p('2026-10-21', '2026-11-20'))
})

test('periodo_custom_viradaDeAno', () => {
  assert.deepEqual(periodo(custom(21, 20), '2026-01-05'), p('2025-12-21', '2026-01-20'))
})

test('periodo_custom_mesmoMes', () => {
  assert.deepEqual(periodo(custom(1, 31), '2026-11-25'), p('2026-11-01', '2026-11-30'))
})

test('periodo_custom_dia31EmFevereiro', () => {
  assert.deepEqual(periodo(custom(1, 31), '2027-02-10'), p('2027-02-01', '2027-02-28'))
  assert.deepEqual(periodo(custom(31, 30), '2027-02-10'), p('2027-01-31', '2027-02-28'))
  assert.deepEqual(periodo(custom(31, 30), '2027-02-28'), p('2027-02-28', '2027-03-30'))
})

// resumoPeriodo

test('resumoPeriodo_somaDiasSaldoEViolacoes', () => {
  const d = dados([...jornada(seg, '08:00', '12:00', '12:30', '16:30'), ...jornada(ter, '08:00', '12:00')])
  const r = resumoPeriodo(resumos({ inicio: dom, fim: qua }, qua, d))
  assert.deepEqual(r, { diasTrabalhados: 2, saldoMin: -240, violacoes: 1 })
})

// avisos

test('avisos_tiposMinutosEOrdem', () => {
  const bs = [...jornada(seg, '08:00', '12:00', '14:30', '18:30'), // almoço 150, saldo 0
    // ter: dia útil sem batida → falta automática 480
    b(qua, 'INICIO', '08:00')] // hoje sem FIM: nada
  const lidos = new Set([`ALMOCO_ACIMA|${seg}`])
  const av = avisos(qua, dados(bs, { lidos }))
  assert.deepEqual(av, [
    aviso('HORA_FALTA', ter, 480, false),
    aviso('ALMOCO_ACIMA', seg, 150, true),
  ])
})

test('avisos_naoLidosPrimeiroDepoisDataDesc', () => {
  const bs = [...inicioFim(seg, '08:00', '12:00'), ...inicioFim(ter, '08:00', '12:00')]
  const av = avisos(qua, dados(bs, { lidos: new Set([`HORA_FALTA|${ter}`]) }))
  assert.deepEqual(av.map(a => [a.dataJornada, a.lido]), [[seg, false], [ter, true]])
})

test('avisos_naoLidosEmDataDecrescente', () => {
  const bs = [...inicioFim(seg, '08:00', '12:00'), ...inicioFim(ter, '08:00', '12:00')]
  assert.deepEqual(avisos(qua, dados(bs)).map(a => a.dataJornada), [ter, seg])
})

test('avisos_semFinalizarEExtra', () => {
  const bs = [...jornada(seg, '06:00', '12:00', '13:00'), ...jornada(ter, '06:00', '12:00', '13:00', '19:00')]
  const av = avisos(qua, dados(bs))
  assert.ok(contem(av, aviso('SEM_FINALIZAR', seg, 0, false)))
  assert.ok(contem(av, aviso('EXTRA_ACIMA', ter, 240, false)))
  assert.ok(!av.some(a => a.tipo === 'HORA_FALTA' && a.dataJornada === seg))
})

test('avisos_somemAposCorrecao', () => {
  const antes = jornada(ter, '08:00', '12:00', '13:00')
  const lidos = new Set([`SEM_FINALIZAR|${ter}`])
  assert.ok(contem(avisos(qua, dados(antes, { lidos })), aviso('SEM_FINALIZAR', ter, 0, true)))
  const depois = [...antes, b(ter, 'FIM', '17:00')]
  assert.deepEqual(avisos(qua, dados(depois, { lidos })), [])
})

test('avisos_hojeComFimAbaixoDaMeta_horaFalta', () => {
  const av = avisos(qua, dados(inicioFim(qua, '08:00', '12:00')))
  assert.deepEqual(av, [aviso('HORA_FALTA', qua, 240, false)])
})

test('avisos_soDentroDoPeriodoAteHoje', () => {
  const config = custom(24, 23) // 24/11 até 23/12
  const bs = [...inicioFim(seg, '08:00', '12:00'), ...inicioFim(ter, '08:00', '12:00')]
  const av = avisos(qua, dados(bs, { config }))
  assert.deepEqual(av.map(a => a.dataJornada), [ter])
})

// sugestões do revisor

test('trabalhadoMin_truncaSegundosComoChronoUnit', () => {
  const ib = (i, f) => [{ ...b(seg, 'INICIO', '00:00'), horario: `${seg}T${i}` }, { ...b(seg, 'FIM', '00:00'), horario: `${seg}T${f}` }]
  assert.equal(trabalhadoMin(ib('08:00:30', '09:00:00')), 59)
  assert.equal(trabalhadoMin(ib('08:00:59', '08:01:58')), 0)
  // trunc(-0,5) = -0 (floor daria -1); === porque o assert/strict usa Object.is e -0 !== 0 lá
  assert.ok(trabalhadoMin(ib('08:00:30', '08:00:00')) === 0)
})

test('trabalhadoAoVivo_agoraAntesDoInicio_zero', () => {
  assert.equal(trabalhadoAoVivoMin(jornada(seg, '08:00'), `${seg}T07:00:00`), 0)
})

test('avisos_batidaFuturaDentroDoPeriodo_naoGeraAviso', () => {
  const config = custom(24, 23) // 24/11 até 23/12; hoje = 25/11
  const qui = '2026-11-26'
  const av = avisos(qua, dados(jornada(qui, '08:00', '12:00', '14:30', '18:30'), { config })) // almoço 150 > 120
  assert.deepEqual(av, [])
})

// D34 e D35

test('regraAnterior_valeAteODiaGuardado_depoisValeAAtual', () => {
  const datas = [somarDias(seg, -7), seg, somarDias(seg, 7)], hoje = somarDias(seg, 9)
  const anterior = [{ diaSemana: 1, ate: seg, minutosMin: 480, folga: true, toleranciaMin: 0 }, { diaSemana: 1, ate: datas[0], minutosMin: 360, folga: false, toleranciaMin: 0 }]
  const d = dados(datas.flatMap(x => inicioFim(x, '08:00', '14:00')), { anterior })
  assert.deepEqual(datas.map(x => dia(x, hoje, d).metaMin), [360, 0, 480])
  assert.deepEqual(datas.map(x => dia(x, hoje, d).saldoMin), [0, 360, -120])
  assert.equal(dia(seg, hoje, d).estado, 'FOLGA')
})

test('tolerancia_ateOLimiteZera_acimaContaInteiro_semBatidaEFaltaCheia', () => {
  const config = { ...configApp, toleranciaMin: 10 }
  const r = f => dia(ter, qua, dados(inicioFim(ter, '08:00', f), { config }))
  assert.deepEqual(['16:10', '15:50', '16:11', '15:49'].map(f => r(f).saldoMin), [0, 0, 11, -11])
  assert.equal(r('15:50').estado, 'ZERO')
  const esc = [{ diaSemana: 2, minutosMin: 5, folga: false }]
  assert.equal(dia(ter, qua, dados(inicioFim(seg, '08:00', '16:00'), { esc, config })).saldoMin, -5)
})

test('regrasAGuardar_protegeDiasRealizados_umaVezPorDia', () => {
  assert.deepEqual(regrasAGuardar([1], ter, dados()), []) // conta nova ainda acertando a escala
  const bs = inicioFim(seg, '08:00', '16:00'), guardada = { diaSemana: 1, minutosMin: 480, folga: false, ate: seg, toleranciaMin: 0 }
  assert.deepEqual(regrasAGuardar([1], ter, dados(bs)), [guardada])
  assert.deepEqual(regrasAGuardar([1], seg, dados(bs)), [guardada]) // hoje já encerrado também é dia realizado
  assert.deepEqual(regrasAGuardar([1], seg, dados([bs[0]])), []) // hoje em andamento segue a regra nova
  assert.deepEqual(regrasAGuardar([1], ter, dados(bs, { anterior: [guardada] })), [])
})

// feriados (D37)

test('feriadosNacionais_sextaFeiraSantaSegueAPascoa', () => {
  // Páscoa: 31/03/2024, 20/04/2025, 05/04/2026, 28/03/2027 e 25/04/2038
  assert.deepEqual([2024, 2025, 2026, 2027, 2038].map(a => feriadosNacionais(a).find(f => f.nome === 'Sexta-feira Santa').data),
    ['2024-03-29', '2025-04-18', '2026-04-03', '2027-03-26', '2038-04-23'])
})

test('feriadosNacionais_listaCompletaEmOrdem', () => {
  assert.deepEqual(feriadosNacionais(2026), [
    { data: '2026-01-01', nome: 'Confraternização Universal' },
    { data: '2026-04-03', nome: 'Sexta-feira Santa' },
    { data: '2026-04-21', nome: 'Tiradentes' },
    { data: '2026-05-01', nome: 'Dia do Trabalho' },
    { data: '2026-09-07', nome: 'Independência do Brasil' },
    { data: '2026-10-12', nome: 'Nossa Senhora Aparecida' },
    { data: '2026-11-02', nome: 'Finados' },
    { data: '2026-11-15', nome: 'Proclamação da República' },
    { data: '2026-11-20', nome: 'Dia Nacional de Zumbi e da Consciência Negra' },
    { data: '2026-12-25', nome: 'Natal' },
  ])
  assert.deepEqual(feriadosNacionais(2038).map(f => f.nome).slice(1, 3), ['Tiradentes', 'Sexta-feira Santa'])
})

test('nacionaisQueFaltam_deHojeAoFimDoAnoSeguinte_semRepetirData', () => {
  const hoje = '2026-11-20', meu = { data: '2026-12-25', nome: 'Natal em família' }
  const faltam = nacionaisQueFaltam(hoje, dados([], { feriados: [meu] }))
  assert.deepEqual(faltam.slice(0, 2).map(f => f.data), ['2026-11-20', '2027-01-01'])
  assert.equal(faltam.at(-1).data, '2027-12-25')
  assert.equal(faltam.length, 11)
  assert.deepEqual(nacionaisQueFaltam(hoje, dados([], { feriados: [...faltam, meu] })), [])
})

test('nacionaisQueFaltam_jornadaDeHojeEncerradaComecaAmanha', () => {
  const hoje = '2026-11-20', primeiro = batidas => nacionaisQueFaltam(hoje, dados(batidas))[0].data
  assert.equal(primeiro([b(hoje, 'INICIO', '08:00')]), hoje)
  assert.equal(primeiro(inicioFim(hoje, '08:00', '17:00')), '2026-12-25')
})

const local = (...datas) => datas.map(data => ({ data, nome: 'Local' }))

test('feriado_metaZeroSemFalta_trabalhadoEExtra', () => {
  const d = dados(inicioFim(seg, '08:00', '16:00'), { feriados: local(seg, ter, qua) })
  const dias = resumos({ inicio: seg, fim: qua }, qua, d)
  assert.deepEqual(dias.map(r => r.estado), ['FERIADO', 'FERIADO', 'HOJE'])
  assert.deepEqual(dias.map(r => r.metaMin), [0, 0, 0])
  assert.deepEqual(dias.map(r => r.saldoMin), [480, 0, 0])
  assert.deepEqual(avisos(qua, d).map(a => a.tipo), ['EXTRA_ACIMA']) // nenhuma falta
})

test('situacao_hojeSemBatidaDizFolgaOuFeriado_comBatidaSegueHoje', () => {
  const situacao = (hoje, batidas) => {
    const r = resumos({ inicio: hoje, fim: hoje }, hoje, dados(batidas, { feriados: local(ter) }))[0]
    return [r.estado, r.situacao, r.saldoMin]
  }
  assert.deepEqual(situacao(ter, []), ['HOJE', 'FERIADO', 0])
  assert.deepEqual(situacao(dom, []), ['HOJE', 'FOLGA', 0])
  assert.deepEqual(situacao(seg, []), ['HOJE', 'HOJE', 0])
  assert.deepEqual(situacao(ter, [b(ter, 'INICIO', '08:00')]), ['HOJE', 'HOJE', 0])
  assert.match(relatorioCsv({ inicio: ter, fim: ter }, ter, dados([], { feriados: local(ter) })), /;feriado;\r\nTotal/)
})

test('situacao_hojeSemBatidaAbonadoDizAbono_folgaEFeriadoVencem', () => {
  const abonos = [dom, seg, ter].map(data => ({ data, motivo: 'x' }))
  const situacao = (hoje, batidas) => resumos({ inicio: hoje, fim: hoje }, hoje, dados(batidas, { abonos, feriados: local(ter) }))[0].situacao
  assert.deepEqual([dom, seg, ter].map(h => situacao(h, [])), ['FOLGA', 'ABONO', 'FERIADO'])
  assert.equal(situacao(seg, [b(seg, 'INICIO', '08:00')]), 'HOJE')
  assert.match(relatorioCsv({ inicio: seg, fim: seg }, seg, dados([], { abonos })), /;abonado;x\r\nTotal/)
})

test('feriado_comAbonoSegueFeriado_emFolgaSegueFolga', () => {
  const d = dados([...inicioFim(sab, '08:00', '09:00'), ...inicioFim(seg, '08:00', '10:00')],
    { abonos: [{ data: seg, motivo: 'x' }, { data: ter, motivo: 'x' }], feriados: local(dom, seg, ter) })
  const dias = resumos({ inicio: dom, fim: ter }, qua, d)
  assert.deepEqual(dias.map(r => r.estado), ['FOLGA', 'FERIADO', 'FERIADO'])
  assert.deepEqual(dias.map(r => r.saldoMin), [0, 120, 0])
})

test('feriado_naoContaComoInicioDeUso', () => {
  assert.equal(dia(seg, qua, dados(inicioFim(ter, '08:00', '16:00'), { feriados: local(sab, seg) })).estado, 'ANTES_DO_USO')
  assert.equal(dia(qua, qua, dados([], { feriados: local(seg) })).estado, 'HOJE')
  assert.equal(dia(ter, qua, dados([], { feriados: local(seg) })).estado, 'ANTES_DO_USO')
})

// jornada que passa da meia-noite (D38)

const noite = (dia, tipo, hhmm) => ({ ...b(dia, tipo, hhmm), horario: `${somarDias(dia, 1)}T${hhmm}:00` })

test('jornadaAtual_viradaComJornadaAberta_segueOntemAteCompletar16h', () => {
  const bs = [b(seg, 'INICIO', '22:00')]
  assert.equal(jornadaAtual(`${seg}T23:59:59`, bs), seg)
  assert.equal(jornadaAtual(`${ter}T00:00:00`, bs), seg)
  assert.equal(jornadaAtual(`${ter}T06:00:00`, [...bs, noite(seg, 'SAIDA_ALMOCO', '02:00'), noite(seg, 'RETORNO', '03:00')]), seg)
  assert.equal(jornadaAtual(`${ter}T13:59:59`, bs), seg)
  assert.equal(jornadaAtual(`${ter}T14:00:00`, bs), ter) // 16 h exatas
})

test('jornadaAtual_ontemEsquecidoFinalizadoOuHojeIniciado_eHoje', () => {
  const aberta = b(seg, 'INICIO', '18:00'), cedo = `${ter}T07:00:00`
  assert.equal(jornadaAtual(cedo, []), ter)
  assert.equal(jornadaAtual(cedo, [b(seg, 'INICIO', '08:00')]), ter) // esquecida há mais de 16 h
  assert.equal(jornadaAtual(cedo, [aberta]), seg)
  assert.equal(jornadaAtual(cedo, [aberta, noite(seg, 'FIM', '02:00')]), ter)
  assert.equal(jornadaAtual(cedo, [aberta, b(ter, 'INICIO', '07:00')]), ter) // "Iniciar novo dia"
  assert.equal(jornadaAtual(`${qua}T07:00:00`, [aberta]), qua)
})

test('jornadaNoturna_naoViraFaltaNemSemFinalizarNaVirada', () => {
  const agora = `${ter}T01:00:00`, aberta = [b(seg, 'INICIO', '22:00')], d = dados(aberta), hoje = jornadaAtual(agora, aberta)
  const r = dia(seg, hoje, d)
  assert.deepEqual([r.estado, r.saldoMin, r.semFinalizar], ['HOJE', 0, false])
  assert.equal(dia(ter, hoje, d).estado, 'FUTURO')
  assert.deepEqual(avisos(hoje, d), [])
  assert.equal(trabalhadoAoVivoMin(aberta, agora), 180)

  const semIntervalo = [...aberta, noite(seg, 'FIM', '06:00')]
  assert.equal(dia(seg, ter, dados(semIntervalo)).saldoMin, 0)
  const comIntervalo = [...aberta, noite(seg, 'SAIDA_ALMOCO', '02:00'), noite(seg, 'RETORNO', '03:00'), noite(seg, 'FIM', '06:00')]
  assert.equal(sequenciaValida(comIntervalo), true)
  assert.equal(dia(seg, ter, dados(comIntervalo)).trabalhadoMin, 420)
})

test('horarioNaJornada_horaMenorOuIgualAAnteriorValeParaODiaSeguinte', () => {
  const i = b(seg, 'INICIO', '22:00'), s = noite(seg, 'SAIDA_ALMOCO', '02:00')
  assert.equal(horarioNaJornada(seg, 'INICIO', '08:00', []), `${seg}T08:00:00`)
  assert.equal(horarioNaJornada(seg, 'SAIDA_ALMOCO', '23:30', [i]), `${seg}T23:30:00`)
  assert.equal(horarioNaJornada(seg, 'SAIDA_ALMOCO', '02:00', [i]), `${ter}T02:00:00`)
  assert.equal(horarioNaJornada(seg, 'SAIDA_ALMOCO', '22:00', [i]), `${ter}T22:00:00`)
  assert.equal(horarioNaJornada(seg, 'RETORNO', '03:00', [i, s]), `${ter}T03:00:00`)
  assert.deepEqual([i, s].map(diaSeguinte), [false, true])
})

test('horarioNaJornada_correcaoCruzaEDeixaDeCruzarAMeiaNoite', () => {
  const i = b(seg, 'INICIO', '18:00'), f = b(seg, 'FIM', '23:00')
  const corrigida = hm => ({ ...f, horario: horarioNaJornada(seg, 'FIM', hm, [i]) })
  assert.equal(corrigida('01:00').horario, `${ter}T01:00:00`)
  assert.equal(corrigida('23:30').horario, `${seg}T23:30:00`)
  assert.equal(erroAoLancar(corrigida('01:00'), [i, f]), null)
})

/** Lança em [dia] a hora digitada, sobre as batidas já gravadas. */
const lancar = (dia, tipo, hhmm, bs) =>
  erroAoLancar({ ...b(dia, tipo, hhmm), horario: horarioNaJornada(dia, tipo, hhmm, bs.filter(x => x.dataJornada === dia)) }, bs)

test('erroAoLancar_cruzandoAMeiaNoiteAte16hInclusive_sequenciaValidaNaoMuda', () => {
  const fim = (inicio, hhmm) => lancar(seg, 'FIM', hhmm, [b(seg, 'INICIO', inicio)])
  assert.equal(fim('14:00', '06:00'), null)
  assert.equal(fim('14:00', '06:01'), ERRO_LIMITE)
  assert.equal(fim('08:00', '07:00'), ERRO_LIMITE) // erro de digitação
  assert.equal(fim('08:00', '08:00'), ERRO_LIMITE)
  assert.equal(sequenciaValida([b(seg, 'INICIO', '08:00'), noite(seg, 'FIM', '07:00')]), true) // dado já gravado continua válido
})

test('erroAoLancar_jornadaNaMesmaDataNaoTemLimiteDeHoras', () => {
  const i = b(seg, 'INICIO', '05:00'), f = b(seg, 'FIM', '22:00')
  assert.equal(lancar(seg, 'FIM', '22:00', [i]), null)
  assert.equal(erroAoLancar({ ...f, horario: `${seg}T23:59:00` }, [i, f]), null)
  assert.equal(erroAoLancar({ ...i, horario: `${seg}T00:00:00` }, [i, f]), null)
})

test('erroAoLancar_naoEntraNaJornadaDoDiaSeguinte', () => {
  const bs = [b(seg, 'INICIO', '17:00'), ...inicioFim(ter, '08:00', '16:00')]
  assert.equal(lancar(seg, 'FIM', '08:30', bs), ERRO_VIZINHA)
  assert.equal(lancar(seg, 'FIM', '08:00', bs), null) // horários iguais são aceitos
  assert.equal(lancar(seg, 'FIM', '08:30', bs.slice(0, 1)), null)
  assert.equal(lancar(seg, 'FIM', '09:30', bs), ERRO_LIMITE)
})

test('erroAoLancar_inicioNaoEntraNaJornadaDoDiaAnterior', () => {
  const ontem = [b(seg, 'INICIO', '18:00'), noite(seg, 'FIM', '02:00')], [i, f] = inicioFim(ter, '08:00', '16:00')
  assert.equal(lancar(ter, 'INICIO', '01:59', ontem), ERRO_VIZINHA)
  assert.equal(lancar(ter, 'INICIO', '02:00', ontem), null)
  assert.equal(erroAoLancar({ ...i, horario: `${ter}T01:00:00` }, [...ontem, i, f]), ERRO_VIZINHA)
  // já gravadas uma sobre a outra: dá para corrigir o fim de hoje sem mexer em ontem
  const cedo = b(ter, 'INICIO', '01:00')
  assert.equal(erroAoLancar({ ...f, horario: `${ter}T15:00:00` }, [...ontem, cedo, f]), null)
})

test('erroAoLancar_jornadasJaSobrepostas_temConsertoPelosDoisLados', () => {
  const [i, s] = [b(seg, 'INICIO', '17:00'), b(seg, 'SAIDA_ALMOCO', '20:00')], r = noite(seg, 'RETORNO', '08:10'), f = noite(seg, 'FIM', '08:30')
  const [i2, s2] = [b(ter, 'INICIO', '08:00'), b(ter, 'SAIDA_ALMOCO', '08:20')]
  const bs = [i, s, r, f, i2, s2], com = novo => bs.map(x => x.id === novo.id ? novo : x)

  // por segunda: retorno e depois fim
  const r21 = { ...r, horario: `${seg}T21:00:00` }
  assert.equal(erroAoLancar(r21, bs), null)
  assert.equal(erroAoLancar({ ...f, horario: `${seg}T23:00:00` }, com(r21)), null)
  assert.equal(erroAoLancar({ ...r, horario: `${ter}T08:05:00` }, bs), ERRO_VIZINHA) // a própria batida ainda invade

  // por terça: intervalo e depois início
  const s9 = { ...s2, horario: `${ter}T09:00:00` }
  assert.equal(erroAoLancar(s9, bs), null)
  assert.equal(erroAoLancar({ ...i2, horario: `${ter}T08:30:00` }, com(s9)), null)
  assert.equal(erroAoLancar({ ...i2, horario: `${ter}T08:29:00` }, com(s9)), ERRO_VIZINHA)
})

/** União de dois aparelhos: 18 h gravadas. O limite conta até a batida corrigida; só ao corrigir o início, até a última. */
test('erroAoLancar_jornadaJaComMaisDe16h_temConserto', () => {
  const i = b(seg, 'INICIO', '08:00'), s = b(seg, 'SAIDA_ALMOCO', '09:30'), r = noite(seg, 'RETORNO', '01:00'), f = noite(seg, 'FIM', '02:00')
  const bs = [i, s, r, f], em = (x, dia, hm) => ({ ...x, horario: `${dia}T${hm}:00` })
  assert.equal(erroAoLancar(em(r, ter, '00:30'), bs), ERRO_LIMITE)
  assert.equal(erroAoLancar(em(f, ter, '01:30'), bs), ERRO_LIMITE)
  assert.equal(erroAoLancar(em(s, seg, '12:00'), bs), null)
  const r13 = em(r, seg, '13:00')
  assert.equal(erroAoLancar(r13, bs), null)
  assert.equal(erroAoLancar(em(f, seg, '18:00'), [i, s, r13, f]), null)
  assert.equal(erroAoLancar(em(i, seg, '09:00'), bs), ERRO_LIMITE) // ainda 17 h
  const s13 = em(s, seg, '13:00')
  assert.equal(erroAoLancar(s13, bs), null)
  assert.equal(erroAoLancar(em(i, seg, '10:00'), [i, s13, r, f]), null)
})

test('corrigirInicio_naoMexeNasSeguintes_combinacaoInvalidaRecusada', () => {
  const resto = [noite(seg, 'SAIDA_ALMOCO', '02:00'), noite(seg, 'RETORNO', '03:00'), noite(seg, 'FIM', '06:00')]
  assert.deepEqual(['21:00', '23:30', '14:00', '13:59', '01:00'].map(hm => lancar(seg, 'INICIO', hm, resto)), [null, null, null, ERRO_LIMITE, ERRO_LIMITE])
  const diurno = jornada(seg, '08:00', '12:00', '13:00', '17:00').slice(1)
  assert.equal(lancar(seg, 'INICIO', '22:00', diurno), ERRO_ORDEM)
})

test('regrasAGuardar_jornadaDeOntemEmAndamento_naoCongelaEla', () => {
  const d = dados([b(sab, 'INICIO', '08:00'), b(seg, 'INICIO', '22:00')])
  assert.deepEqual(regrasAGuardar([1], jornadaAtual(`${ter}T01:00:00`, d.batidas), d).map(r => r.ate), [dom])
})

test('relatorioCsv_batidaNoDiaSeguinteMarcaMaisUm', () => {
  const d = dados([b(seg, 'INICIO', '22:00'), noite(seg, 'SAIDA_ALMOCO', '02:00'), noite(seg, 'RETORNO', '03:00'), noite(seg, 'FIM', '07:00')])
  assert.equal(relatorioCsv({ inicio: seg, fim: seg }, ter, d), CABECALHO +
    '\r\n23/11/2026;Segunda-feira;22:00;02:00 (+1);03:00 (+1);07:00 (+1);8:00;8:00;0:00;dia trabalhado;\r\nTotal;;;;;;8:00;;0:00;;\r\n')
})

// montarDados (D17)

const vazio = { escala_dia: [], escala_anterior: [], batida: [], abono: [], feriado: [], config_violacao: [], aviso_lido: [], config_app: [] }

test('montarDados_tudoVazio_daPadroes', () => {
  const d = montarDados(vazio)
  assert.deepEqual(d, { ...PADROES, escalaAnterior: [], batidas: [], abonos: [], feriados: [], lidos: new Set() })
  assert.deepEqual(PADROES.escala, escala)
  assert.deepEqual(PADROES.violacoes, violacoes)
  assert.deepEqual(PADROES.config, configApp)
})

test('montarDados_escalaParcial_completaComPadroes', () => {
  const d = montarDados({ ...vazio, escala_dia: [{ user_id: 'u', dia_semana: 1, minutos_min: 300, folga: false }] })
  assert.deepEqual(d.escala, [{ diaSemana: 1, minutosMin: 300, folga: false }, ...escala.slice(1)])
})

test('montarDados_converteSnakeCaseDeTodasAsTabelas', () => {
  const d = montarDados({
    escala_dia: [],
    escala_anterior: [{ user_id: 'u', dia_semana: 1, ate: seg, minutos_min: 360, folga: false, tolerancia_min: 5 }],
    batida: [{ id: 'x', user_id: 'u', data_jornada: seg, tipo: 'INICIO', horario: `${seg}T08:00:00`, editada: true }],
    abono: [{ user_id: 'u', data: ter, motivo: 'médico' }],
    feriado: [{ user_id: 'u', data: ter, nome: 'Local' }],
    config_violacao: [{ user_id: 'u', tipo: 'EXTRA_ACIMA', limite_min: 30, ativa: false }],
    aviso_lido: [{ user_id: 'u', tipo: 'HORA_FALTA', data_jornada: ter }],
    config_app: [{ user_id: 'u', periodo_modo: 'CUSTOM', dia_ini: 1, dia_fim: 31, tema: 'ESCURO', paleta: 'FLORESTA', tolerancia_min: 10 }],
  })
  assert.deepEqual(d.escalaAnterior, [{ diaSemana: 1, ate: seg, minutosMin: 360, folga: false, toleranciaMin: 5 }])
  assert.deepEqual(d.batidas, [{ id: 'x', dataJornada: seg, tipo: 'INICIO', horario: `${seg}T08:00:00`, editada: true }])
  assert.deepEqual(d.abonos, [{ data: ter, motivo: 'médico' }])
  assert.deepEqual(d.feriados, [{ data: ter, nome: 'Local' }])
  assert.deepEqual(d.violacoes, [...violacoes.slice(0, 2), { tipo: 'EXTRA_ACIMA', limiteMin: 30, ativa: false }])
  assert.deepEqual(d.lidos, new Set([`HORA_FALTA|${ter}`]))
  assert.deepEqual(d.config, { ...custom(1, 31), tema: 'ESCURO', paleta: 'FLORESTA', toleranciaMin: 10 })
})

test('montarDados_horarioSemSegundosOuComFracao_normalizaPara19', () => {
  const comBatida = horario => montarDados({ ...vazio, batida: [{ id: 'x', data_jornada: qua, tipo: 'INICIO', horario, editada: false }] })
  const esperado = comBatida('2026-11-25T08:00:00')
  assert.deepEqual(comBatida('2026-11-25T08:00'), esperado)
  assert.deepEqual(comBatida('2026-11-25T08:00:00.123'), esperado)
  assert.equal(esperado.batidas[0].horario, '2026-11-25T08:00:00')
})

// agoraLocal (D21) e datas

test('agoraLocal_usaHoraLocalTruncadaNoSegundo', () => {
  assert.equal(agoraLocal(new Date(2026, 10, 25, 8, 5, 9, 999)), '2026-11-25T08:05:09')
  assert.equal(agoraLocal(new Date(2026, 0, 1, 0, 0, 0)), '2026-01-01T00:00:00') // perto da meia-noite: UTC daria outro dia
  assert.match(agoraLocal(), /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}$/)
})

test('somarDias_eDiaSemana_viradaDeMesEAno', () => {
  assert.equal(somarDias('2026-11-30', 1), '2026-12-01')
  assert.equal(somarDias('2026-12-31', 1), '2027-01-01')
  assert.equal(somarDias('2026-03-01', -1), '2026-02-28')
  assert.equal(diaSemana(seg), 1)
  assert.equal(diaSemana(dom), 7)
  assert.equal(diaSemana(sab), 6)
})

// relatório do mês (D36)

const CABECALHO = '\uFEFFData;Dia;Início;Saída almoço;Retorno;Fim;Trabalhado;Meta;Saldo;Situação;Motivo do abono'

test('relatorioCsv_diasVariados_textoExato', () => {
  const sex = '2026-11-27', sabado = '2026-11-28', domingo = '2026-11-29', hoje = '2026-11-30'
  const d = dados([
    ...jornada(seg, '08:00', '12:00', '13:00', '17:00'),
    ...inicioFim(ter, '08:00', '17:00'),
    ...jornada(sex, '08:00', '12:00', '13:00'),
    ...inicioFim(sabado, '08:00', '11:00'),
    b(hoje, 'INICIO', '08:00'),
  ], { abonos: [{ data: '2026-11-26', motivo: '=1+1; "atestado"' }] })
  // começa antes do uso e termina depois de hoje: as duas pontas ficam fora
  assert.equal(relatorioCsv({ inicio: '2026-11-20', fim: '2026-12-05' }, hoje, d), [
    CABECALHO,
    '23/11/2026;Segunda-feira;08:00;12:00;13:00;17:00;8:00;8:00;0:00;dia trabalhado;',
    '24/11/2026;Terça-feira;08:00;;;17:00;9:00;8:00;1:00;hora extra;',
    '25/11/2026;Quarta-feira;;;;;0:00;8:00;-8:00;sem lançamento;',
    '26/11/2026;Quinta-feira;;;;;0:00;8:00;0:00;abonado;"\'=1+1; ""atestado"""',
    '27/11/2026;Sexta-feira;08:00;12:00;13:00;;4:00;8:00;-4:00;sem finalizar;',
    '28/11/2026;Sábado;08:00;;;11:00;3:00;4:00;-1:00;hora falta;',
    '29/11/2026;Domingo;;;;;0:00;0:00;0:00;folga;',
    '30/11/2026;Segunda-feira;08:00;;;;0:00;8:00;0:00;hoje;',
    'Total;;;;;;24:00;;-12:00;;',
    '',
  ].join('\r\n'))
})

test('relatorioCsv_motivo_formulaGanhaApostrofoEAspasRfc4180', () => {
  const csvDe = motivo => relatorioCsv({ inicio: seg, fim: seg }, ter, dados([], { abonos: [{ data: seg, motivo }] }))
    .split(';abonado;')[1].split('\r\nTotal;')[0]
  assert.deepEqual(['=a', '+a', '-a', '@a', '\ta', '\ra', 'a=b', 'a\nb', 'diz "oi"', 'x;y'].map(csvDe),
    ["'=a", "'+a", "'-a", "'@a", "'\ta", '"\'\ra"', 'a=b', '"a\nb"', '"diz ""oi"""', '"x;y"'])
})

test('relatorioCsv_periodoSemDias_soCabecalhoETotal', () => {
  const d = dados(jornada(ter, '08:00', '12:00', '13:00', '17:00'))
  assert.equal(relatorioCsv({ inicio: dom, fim: seg }, qua, d), CABECALHO + '\r\nTotal;;;;;;0:00;;0:00;;\r\n')
})

test('relatorioCsv_feriadoNaSituacao', () => {
  const d = dados(inicioFim(seg, '08:00', '09:00'), { feriados: local(seg, ter) })
  assert.equal(relatorioCsv({ inicio: seg, fim: ter }, qua, d), CABECALHO +
    '\r\n23/11/2026;Segunda-feira;08:00;;;09:00;1:00;0:00;1:00;feriado;' +
    '\r\n24/11/2026;Terça-feira;;;;;0:00;0:00;0:00;feriado;\r\nTotal;;;;;;1:00;;1:00;;\r\n')
})
