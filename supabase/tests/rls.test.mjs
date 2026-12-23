import { test, before } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { PGlite } from '@electric-sql/pglite';

const A = '00000000-0000-0000-0000-00000000000a';
const B = '00000000-0000-0000-0000-00000000000b';
const migration = ['0001_init.sql', '0003_paleta.sql', '0004_paletas_novas.sql', '0005_escala_anterior_tolerancia.sql', '0006_feriado.sql', '0007_batida_unica.sql'].map(f => readFileSync(new URL(`../migrations/${f}`, import.meta.url), 'utf8')).join('\n');

// shortcut: stub mínimo do Supabase (auth.uid via GUC, roles, default privileges do schema public); validar no Supabase real antes de produção.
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
  insert into auth.users values ('${A}'), ('${B}');
`;

// Uma linha válida por tabela (sem user_id: o default auth.uid() preenche) e um update qualquer.
const tabelas = {
  batida: { cols: 'id, data_jornada, tipo, horario, editada', vals: "gen_random_uuid(), '2026-11-02', 'INICIO', '2026-11-02 08:00', false", set: 'editada = true' },
  escala_dia: { cols: 'dia_semana, minutos_min, folga', vals: '1, 480, false', set: 'folga = true' },
  escala_anterior: { cols: 'dia_semana, ate, minutos_min, folga, tolerancia_min', vals: "1, '2026-11-02', 480, false, 0", set: 'minutos_min = 360' },
  abono: { cols: 'data, motivo', vals: "'2026-11-02', 'médico'", set: "motivo = 'x'" },
  feriado: { cols: 'data, nome', vals: "'2026-12-25', 'Natal'", set: "nome = 'x'" },
  config_violacao: { cols: 'tipo, limite_min, ativa', vals: "'ALMOCO_ACIMA', 120, true", set: 'limite_min = 90' },
  aviso_lido: { cols: 'tipo, data_jornada', vals: "'HORA_FALTA', '2026-11-02'", set: "data_jornada = '2026-11-03'" },
  config_app: { cols: 'periodo_modo, dia_ini, dia_fim, tema, paleta', vals: "'ULTIMOS_30', 21, 20, 'SISTEMA', 'MARINHO'", set: "paleta = 'COBALTO'" },
};

let db;

// Roda sql como o role dado (nunca como dono/superuser) e volta ao superuser no fim.
async function como(role, sub, sql) {
  await db.exec(`reset role; select set_config('request.jwt.claim.sub', '${sub ?? ''}', false); set role ${role};`);
  try {
    assert.equal((await db.query('select current_user as u')).rows[0].u, role);
    return await db.query(sql);
  } finally {
    await db.exec('reset role');
  }
}

before(async () => {
  db = new PGlite();
  await db.exec(stubSupabase);
  await db.exec(migration);
  for (const [t, d] of Object.entries(tabelas)) {
    await como('authenticated', A, `insert into ${t} (${d.cols}) values (${d.vals})`);
  }
});

for (const [t, d] of Object.entries(tabelas)) {
  test(`${t}: insert sem user_id preenche auth.uid() e A lê os próprios dados`, async () => {
    const r = await como('authenticated', A, `select user_id from ${t}`);
    assert.deepEqual(r.rows, [{ user_id: A }]);
  });

  test(`${t}: B não vê, não atualiza e não apaga linhas de A`, async () => {
    assert.equal((await como('authenticated', B, `select * from ${t}`)).rows.length, 0);
    assert.equal((await como('authenticated', B, `update ${t} set ${d.set}`)).affectedRows, 0);
    assert.equal((await como('authenticated', B, `delete from ${t}`)).affectedRows, 0);
    assert.equal((await como('authenticated', A, `select * from ${t}`)).rows.length, 1);
  });

  test(`${t}: B não insere com user_id de A`, async () => {
    await assert.rejects(
      como('authenticated', B, `insert into ${t} (user_id, ${d.cols}) values ('${A}', ${d.vals})`),
      /row-level security/,
    );
  });

  test(`${t}: anon não lê nada`, async () => {
    await assert.rejects(como('anon', null, `select * from ${t}`), /permission denied/);
  });
}

test('A atualiza e apaga os próprios dados (controle positivo)', async () => {
  assert.equal((await como('authenticated', A, 'update batida set editada = true')).affectedRows, 1);
  await como('authenticated', A, `insert into batida (id, data_jornada, tipo, horario) values (gen_random_uuid(), '2026-11-03', 'FIM', '2026-11-03 17:00')`);
  assert.equal((await como('authenticated', A, "delete from batida where data_jornada = '2026-11-03'")).affectedRows, 1);
});

test('CHECKs rejeitam valores fora do contrato', async () => {
  const ruins = [
    "insert into batida (id, data_jornada, tipo, horario) values (gen_random_uuid(), '2026-11-02', 'ALMOCO', '2026-11-02 12:00')",
    'insert into escala_dia (dia_semana, minutos_min, folga) values (8, 480, false)',
    'insert into escala_dia (dia_semana, minutos_min, folga) values (2, 1441, false)',
    "insert into abono (data, motivo) values ('2026-11-04', '  ')",
    "insert into feriado (data, nome) values ('2026-11-04', '  ')",
    `insert into feriado (data, nome) values ('2026-11-04', '${'x'.repeat(61)}')`,
    "insert into config_violacao (tipo, limite_min) values ('HORA_FALTA', 10)",
    "insert into aviso_lido (tipo, data_jornada) values ('OUTRO', '2026-11-02')",
    "update config_app set dia_ini = 32",
    "update config_app set tema = 'AZUL'",
    "update config_app set paleta = 'ROSA'",
    'update config_app set tolerancia_min = 61',
    "insert into escala_anterior (dia_semana, ate, minutos_min, folga, tolerancia_min) values (1, '2026-11-03', 1441, false, 0)",
  ];
  for (const sql of ruins) await assert.rejects(como('authenticated', A, sql), /check constraint/, sql);
});

test('authenticated não faz TRUNCATE (ignoraria RLS)', async () => {
  await assert.rejects(como('authenticated', B, 'truncate batida'), /permission denied/);
});

test('0007: tira cópias exatas, impede repetida e recusa apagar horários diferentes', async () => {
  const ler = f => readFileSync(new URL(`../migrations/${f}`, import.meta.url), 'utf8');
  const novo = async (...linhas) => {
    const x = new PGlite();
    await x.exec(stubSupabase); await x.exec(ler('0001_init.sql'));
    for (const [tipo, hora] of linhas) await x.query('insert into batida (id, user_id, data_jornada, tipo, horario) values (gen_random_uuid(), $1, $2, $3, $4)', [A, '2026-11-02', tipo, `2026-11-02 ${hora}`]);
    return x;
  };
  const conta = async x => (await x.query('select count(*)::int n from batida')).rows[0].n;
  const x = await novo(['INICIO', '08:00'], ['SAIDA_ALMOCO', '13:02'], ['SAIDA_ALMOCO', '13:02'], ['SAIDA_ALMOCO', '13:02'], ['RETORNO', '14:03']);
  await x.exec(ler('0007_batida_unica.sql'));
  assert.equal(await conta(x), 3);
  await assert.rejects(x.query("insert into batida (id, user_id, data_jornada, tipo, horario) values (gen_random_uuid(), $1, '2026-11-02', 'RETORNO', '2026-11-02 14:05')", [A]), { code: '23505' });
  const y = await novo(['INICIO', '08:00'], ['INICIO', '08:05']);
  await assert.rejects(y.transaction(t => t.exec(ler('0007_batida_unica.sql'))));
  assert.equal(await conta(y), 2);
});
