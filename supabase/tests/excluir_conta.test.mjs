import { test, before } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { PGlite } from '@electric-sql/pglite';

const A = '00000000-0000-0000-0000-00000000000a';
const B = '00000000-0000-0000-0000-00000000000b';
const sql = (f) => readFileSync(new URL(`../migrations/${f}`, import.meta.url), 'utf8');

// Mesmo stub do rls.test.mjs, mais o default do Supabase que dá EXECUTE em funções novas para anon/authenticated.
const stubSupabase = `
  create schema auth;
  create table auth.users (id uuid primary key);
  create function auth.uid() returns uuid language sql stable
    as $$ select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid $$;
  create role anon nologin;
  create role authenticated nologin;
  grant usage on schema auth to anon, authenticated;
  grant usage on schema public to anon, authenticated;
  alter default privileges in schema public grant all on tables to anon, authenticated;
  alter default privileges in schema public grant execute on functions to anon, authenticated;
  insert into auth.users values ('${A}'), ('${B}');
`;

let db;

async function como(role, sub, q) {
  await db.exec(`reset role; select set_config('request.jwt.claim.sub', '${sub ?? ''}', false); set role ${role};`);
  try {
    return await db.query(q);
  } finally {
    await db.exec('reset role');
  }
}

const contar = async (q) => Number((await db.query(q)).rows[0].n);
const dadosDe = (u) => contar(`select (select count(*) from batida where user_id = '${u}') + (select count(*) from abono where user_id = '${u}') as n`);

before(async () => {
  db = new PGlite();
  await db.exec(stubSupabase);
  await db.exec(sql('0001_init.sql'));
  await db.exec(sql('0002_excluir_conta.sql'));
  for (const u of [A, B]) {
    await como('authenticated', u, "insert into batida (id, data_jornada, tipo, horario) values (gen_random_uuid(), '2026-11-02', 'INICIO', '2026-11-02 08:00')");
    await como('authenticated', u, "insert into abono (data, motivo) values ('2026-11-03', 'médico')");
  }
});

test('anon não executa excluir_conta', async () => {
  await assert.rejects(como('anon', null, 'select public.excluir_conta()'), /permission denied/);
  assert.equal(await contar('select count(*) as n from auth.users'), 2);
});

test('authenticated sem uid não apaga nada', async () => {
  await como('authenticated', null, 'select public.excluir_conta()');
  assert.equal(await contar('select count(*) as n from auth.users'), 2);
});

test('A exclui a própria conta: dados de A somem, os de B ficam', async () => {
  await como('authenticated', A, 'select public.excluir_conta()');
  assert.equal(await contar(`select count(*) as n from auth.users where id = '${A}'`), 0);
  assert.equal(await dadosDe(A), 0);
  assert.equal(await contar(`select count(*) as n from auth.users where id = '${B}'`), 1);
  assert.equal(await dadosDe(B), 2);
});
