// D40: cópia local e fila da web, com a semântica do Sync.kt: uma pendência por linha, enviada em ordem, e o pendente vence a nuvem.
export const TABELAS = ['escala_dia', 'escala_anterior', 'batida', 'abono', 'feriado', 'config_violacao', 'aviso_lido', 'config_app'];
export const CHAVE = { batida: ['id'], abono: ['data'], feriado: ['data'], escala_dia: ['dia_semana'], escala_anterior: ['dia_semana', 'ate'], config_violacao: ['tipo'], aviso_lido: ['tipo', 'data_jornada'], config_app: [] };
const mesmaChave = (t, a, b) => CHAVE[t].every(k => String(a[k]) === String(b[k]));

/**
 * [item]: { tabela, op: 'UPSERT' | 'DELETE', linha (no DELETE, só a chave), novo }. Troca a pendência da mesma linha e vai para o fim.
 * [novo]: não troca o que a nuvem já tem; deixa de valer se a pessoa já tinha mexido nessa linha.
 * O id nunca é o de um item que pode estar sendo enviado: quem termina o envio tira só o que enviou.
 */
export function enfileirar(fila, item) {
  const igual = x => x.tabela === item.tabela && mesmaChave(x.tabela, x.linha, item.linha);
  return fila.filter(x => !igual(x)).concat({ ...item, novo: !!item.novo && !fila.some(igual), id: (fila.at(-1)?.id ?? 0) + 1 });
}

/** As linhas de [base] com as mudanças da [fila] por cima. */
export function mesclar(base, fila) {
  const L = { ...base };
  for (const { tabela: t, op, linha } of fila) L[t] = L[t].filter(x => !mesmaChave(t, x, linha)).concat(op === 'DELETE' ? [] : linha);
  return L;
}

// shortcut: a conta inteira numa chave só, para dados e fila mudarem juntos; o localStorage aceita uns 5 milhões de caracteres (mais de 20 anos de batidas). Migrar para IndexedDB se isso não bastar.
export const chaveLocal = uid => 'horologium.dados.' + uid;
/** { L, fila } da conta, ou null. Tabela criada depois da cópia vem vazia até a nuvem ser puxada. */
export function ler(armazem, uid) {
  const dados = JSON.parse(armazem.getItem(chaveLocal(uid)));
  return dados && { ...dados, L: { ...Object.fromEntries(TABELAS.map(t => [t, []])), ...dados.L } };
}
export const guardar = (armazem, uid, dados) => armazem.setItem(chaveLocal(uid), JSON.stringify(dados));
