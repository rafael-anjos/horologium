// Fila e mescla da web: mesma semântica do Sync.kt. E o sw.js precisa listar o que a página carrega.
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { TABELAS, enfileirar, mesclar, chaveLocal, ler, guardar } from '../fila.js'

const vazio = Object.fromEntries(TABELAS.map(t => [t, []]))
const batida = (id, horario = '08:00') => ({ id, data_jornada: '2026-12-23', tipo: 'INICIO', horario: `2026-12-23T${horario}:00`, editada: false })
const grava = (tabela, linha, novo) => ({ tabela, op: 'UPSERT', linha, novo })
const apaga = (tabela, linha) => ({ tabela, op: 'DELETE', linha })
const filaDe = (...itens) => itens.reduce(enfileirar, [])

test('vale a ultima operacao de cada linha, no fim da fila', () => {
  const f = filaDe(grava('batida', batida('a')), grava('abono', { data: '2026-12-22', motivo: 'x' }), grava('batida', batida('a', '09:00')))
  assert.deepEqual(f.map(x => [x.tabela, x.linha.horario]), [['abono', undefined], ['batida', '2026-12-23T09:00:00']])
  assert.deepEqual(enfileirar(f, apaga('batida', { id: 'a' })).map(x => x.op), ['UPSERT', 'DELETE'])
})

test('chave composta e tabelas diferentes nao se misturam; config tem uma linha so', () => {
  assert.equal(filaDe(grava('escala_anterior', { dia_semana: 1, ate: '2026-12-22' }), grava('escala_anterior', { dia_semana: 1, ate: '2026-12-23' }),
    grava('abono', { data: '2026-12-23' }), grava('feriado', { data: '2026-12-23' })).length, 4)
  assert.equal(filaDe(grava('config_app', { tema: 'CLARO' }), grava('config_app', { tema: 'ESCURO' })).length, 1)
})

test('mudanca feita durante o envio ganha outro id e nao sai com o item enviado', () => {
  const [enviando] = filaDe(grava('batida', batida('a')))
  const depois = enfileirar([enviando], grava('batida', batida('a', '09:00')))
  assert.equal(depois.filter(x => x.id !== enviando.id).length, 1)
})

test('escala_anterior continua antes da mudanca de escala', () => {
  const f = filaDe(grava('escala_anterior', { dia_semana: 1, ate: '2026-12-22', minutos_min: 480 }), grava('escala_dia', { dia_semana: 1, minutos_min: 450 }), grava('escala_dia', { dia_semana: 1, minutos_min: 420 }))
  assert.deepEqual(f.map(x => x.tabela), ['escala_anterior', 'escala_dia'])
})

test('feriado nacional so preserva o nome da nuvem se a pessoa nao mexeu naquela data', () => {
  const data = '2026-12-25', natal = grava('feriado', { data, nome: 'Natal' }, true)
  assert.equal(filaDe(natal)[0].novo, true)
  assert.equal(filaDe(natal, grava('feriado', { data, nome: 'Meu' }))[0].novo, false)
  assert.equal(filaDe(apaga('feriado', { data }), natal)[0].novo, false)
})

test('pendente vence a nuvem e o resto da nuvem substitui o local', () => {
  const nuvem = { ...vazio, batida: [batida('a'), batida('c')], config_app: [{ tema: 'CLARO' }] }
  const L = mesclar(nuvem, filaDe(grava('batida', batida('a', '09:00')), grava('batida', batida('b')), grava('config_app', { tema: 'ESCURO' })))
  assert.deepEqual(L.batida.map(b => [b.id, b.horario.slice(11, 16)]).sort(), [['a', '09:00'], ['b', '08:00'], ['c', '08:00']])
  assert.deepEqual(L.config_app, [{ tema: 'ESCURO' }])
  assert.equal(nuvem.batida.length, 2)
})

test('DELETE pendente nao ressuscita', () => {
  assert.deepEqual(mesclar({ ...vazio, batida: [batida('a')] }, filaDe(apaga('batida', { id: 'a' }))).batida, [])
})

test('usuarios separados', () => {
  const m = new Map(), armazem = { getItem: k => m.get(k) ?? null, setItem: (k, v) => m.set(k, v) }
  const deA = { L: { ...vazio, batida: [batida('a')] }, fila: filaDe(grava('batida', batida('a'))) }
  guardar(armazem, 'A', deA)
  assert.equal(ler(armazem, 'B'), null)
  guardar(armazem, 'B', { L: vazio, fila: [] })
  assert.deepEqual(ler(armazem, 'A').fila, deA.fila)
  assert.notEqual(chaveLocal('A'), chaveLocal('B'))
})

test('copia antiga sem uma tabela nova ganha a tabela vazia', () => {
  const { feriado, ...antiga } = { ...vazio, batida: [batida('a')] }
  const armazem = { getItem: () => JSON.stringify({ L: antiga, fila: [] }) }
  assert.deepEqual(ler(armazem, 'A').L, { ...antiga, feriado: [] })
})

test('sw.js guarda tudo que a pagina carrega, com o mesmo supabase-js', () => {
  const texto = f => readFileSync(new URL('../' + f, import.meta.url), 'utf8')
  const html = texto('index.html'), app = texto('app.js'), sw = texto('sw.js')
  const cdn = html.match(/<script src="(https:[^"]+)" integrity="([^"]+)"/)
  assert.ok(sw.includes(`'${cdn[1]}'`) && sw.includes(`'${cdn[2]}'`))
  const usados = [...html.matchAll(/(?:href|src)="([\w.-]+\.\w+)"/g), ...app.matchAll(/from '\.\/([\w.]+)'/g)].map(m => m[1])
  usados.push(...JSON.parse(texto('manifest.webmanifest')).icons.map(i => i.src))
  assert.ok(usados.includes('app.js') && usados.includes('fila.js'))
  for (const f of usados) assert.ok(sw.includes(`'/${f}'`), f)
})
