import { test } from 'node:test'
import assert from 'node:assert/strict'
import { FORMAS, trilha } from '../ceu.js'

const p = FORMAS.relogio.p

test('a linha liga só as estrelas acesas e avança até a próxima', () => {
  assert.deepEqual(trilha(p, 0), [])
  assert.deepEqual(trilha(p, 1), [p[0]])
  assert.deepEqual(trilha(p, 1.5), [[50, 14], [50, 32]])
  assert.deepEqual(trilha(p, 6), p)
})

test('toda forma tem as mesmas 6 estrelas, dentro do quadro', () => {
  for (const { p, aro } of Object.values(FORMAS)) {
    assert.equal(p.length, 6); assert.equal(aro.length, 3)
    assert.ok(p.flat().every(v => v >= 0 && v <= 100))
  }
})
