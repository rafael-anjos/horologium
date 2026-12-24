// Horologium web (TW2): UI, auth e dados. Visual de docs/prototype.html; regras de web/calculo.js; escritas como o HorologiumRepository.
// D22: nada dinâmico entra por innerHTML. Tudo é montado por h()/textContent.
import {
  montarDados, trabalhadoAoVivoMin, proximasBatidas, sequenciaValida, resumos, periodo, resumoPeriodo, avisos, agoraLocal, somarDias, diaSemana,
  regraEm, regrasAGuardar, nacionaisQueFaltam, relatorio, relatorioCsv, DIAS, TEXTO_ESTADO, jornadaAtual, horarioNaJornada, erroAoLancar, diaSeguinte, trabalhadoMin,
} from './calculo.js';
import { criarCeu } from './ceu.js';
import { TABELAS, CHAVE, enfileirar, mesclar, chaveLocal, ler, guardar } from './fila.js';

// Públicas por definição (D22): URL do projeto e chave publishable (sb_publishable_), nunca a chave secreta.
const SUPABASE_URL = 'https://nrtrqjkijdvcackeetto.supabase.co';
const SUPABASE_KEY = 'sb_publishable_sljPLNKQyNqRtrHYkZMJBw_krpuVVy9';

// Links de confirmação/redefinição (implicit, D23) chegam com tokens ou erro no hash. Lê aqui e tira da URL antes de
// qualquer coisa: com detectSessionInUrl o supabase-js limpa via location.hash='' e o token ficaria no Voltar.
const retorno = new URLSearchParams(location.hash.slice(1));
for (const [k, v] of new URLSearchParams(location.search)) if (k.startsWith('error')) retorno.set(k, v);
if (location.hash || location.search) history.replaceState(null, '', location.pathname);
let viaLink = !!(retorno.get('access_token') && retorno.get('refresh_token'));
let recuperando = viaLink && retorno.get('type') === 'recovery';
// shortcut: a sessão fica no localStorage (padrão do supabase-js), legível por um XSS; a CSP + textContent são a defesa; migrar para cookie httpOnly exigiria backend.
const sb = window.supabase.createClient(SUPABASE_URL, SUPABASE_KEY, { auth: { flowType: 'implicit', detectSessionInUrl: false, persistSession: true } });

/* ---------- DOM ---------- */
const $ = (s, r = document) => r.querySelector(s);
const SVG = 'http://www.w3.org/2000/svg';
/** h('button', {class:'btn', on:{click}, 'aria-label':'x'}, 'texto', outroNo). Strings viram nós de texto. */
function h(tag, props = {}, ...kids) {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) {
    if (v == null || v === false) continue;
    if (k === 'on') for (const [ev, fn] of Object.entries(v)) e.addEventListener(ev, fn);
    else if (k === 'class') e.className = v;
    else if (k === 'style') e.style.cssText = v;
    else e.setAttribute(k, v === true ? '' : v);
  }
  e.append(...kids.flat().filter(x => x != null && x !== false));
  return e;
}
function ic(nome, cls = '') {
  const s = document.createElementNS(SVG, 'svg'), u = document.createElementNS(SVG, 'use');
  s.setAttribute('class', 'i ' + cls); s.setAttribute('aria-hidden', 'true'); u.setAttribute('href', '#' + nome); s.append(u);
  return s;
}
const icf = (n, c = '') => ic(n + '-f', 'f ' + c);

/* ---------- formato ---------- */
const MS = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];
const MF = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro', 'novembro', 'dezembro'];
const fm = m => (m < 0 ? '−' : '') + Math.floor(Math.abs(m) / 60) + 'h' + String(Math.abs(m) % 60).padStart(2, '0');
const sg = m => (m > 0 ? '+' : '') + fm(m);
const hhmm = t => t.slice(11, 16);
const horaDe = b => hhmm(b.horario) + (diaSeguinte(b) ? ' (dia seguinte)' : ''); // D38
const dia = iso => +iso.slice(8, 10), mesN = iso => +iso.slice(5, 7), anoN = iso => +iso.slice(0, 4);
const mes = iso => MF[mesN(iso) - 1];
const nomeDia = iso => DIAS[diaSemana(iso) - 1];
const diaCurto = iso => nomeDia(iso).split('-')[0];
const tres = iso => nomeDia(iso).slice(0, 3).toLowerCase();
const curta = iso => dia(iso) + ' ' + MS[mesN(iso) - 1];
const pl = (n, um, varios) => `${n} ${n === 1 ? um : varios}`;
const cor = m => m > 0 ? 'ok' : m < 0 ? 'bad' : '';
const p2 = n => String(n).padStart(2, '0');
const ultimoDia = (y, m) => new Date(Date.UTC(y, m, 0)).getUTCDate(); // m 1..12

const NOME_BATIDA = { INICIO: 'Início do expediente', SAIDA_ALMOCO: 'Saída para intervalo', RETORNO: 'Retorno do intervalo', FIM: 'Fim do expediente' };
const ICONE_BATIDA = { INICIO: 'play', SAIDA_ALMOCO: 'food', RETORNO: 'ret', FIM: 'flag' };
const NO_TL = { INICIO: 'Início', SAIDA_ALMOCO: 'Intervalo', RETORNO: 'Retorno', FIM: 'Fim' };
const PILULA = { ZERO: 'trab', POSITIVO: 'extra', NEGATIVO: 'falta', SEM_LANCAMENTO: 'total', ABONO: 'abono', FOLGA: 'folga', FERIADO: 'folga', HOJE: 'hoje', FUTURO: 'futuro', ANTES_DO_USO: 'futuro' };
const ROTULO_VIOLACAO = { ALMOCO_ACIMA: 'Almoço acima de', ALMOCO_ABAIXO: 'Almoço abaixo de', EXTRA_ACIMA: 'Extra por jornada acima de' };
const textoViolacao = (t, lim) => ({ ALMOCO_ACIMA: 'almoço acima de ', ALMOCO_ABAIXO: 'almoço abaixo de ', EXTRA_ACIMA: 'extra acima de ' })[t] + fm(lim);
const VIOLACOES = ['ALMOCO_ACIMA', 'ALMOCO_ABAIXO', 'EXTRA_ACIMA'];
const ERRO_FUTURO = 'Horário ainda não chegou.';
const ERRO_GUARDAR = 'Não foi possível salvar neste aparelho. Libere espaço no navegador e tente de novo.';
const ERRO_RECUSA = 'O servidor recusou uma alteração. Ela continua guardada neste aparelho.';
const SESSAO_EXPIROU = 'Sua sessão expirou. Entre de novo.';
const SEM_INTERNET = 'Sem internet. Conecte-se e tente de novo.';
const ERRO_ATUALIZAR = 'Não foi possível atualizar. Verifique a conexão.';

/* ---------- estado ---------- */
const CONFLITO = t => t === 'batida' ? 'id' : ['user_id', ...CHAVE[t]].join(','); // igual ao Sync.kt
// D38: [hoje] é a data da jornada em andamento; [dataReal], a do relógio. Os dois saem juntos de atualizar().
let uid = null, email = '', L = null, fila = [], d = null, dataReal = agoraLocal().slice(0, 10), hoje = dataReal;
const ui = { aba: 'home', sel: null, busca: 'Mês', flt: 'Todos', hd: null, hm: null, ha: null, hi: null, hf: null, fd: null, fn: '', ft: false };

/* ---------- toast ---------- */
let toastT, undoFn = null;
const toastEl = $('#toast');
const esconderToast = () => { toastEl.classList.remove('on'); toastEl.querySelector('button')?.remove(); undoFn = null; };
// WCAG 2.2.1: o toast com Desfazer não some enquanto estiver com o ponteiro em cima ou com foco.
const preso = () => toastEl.matches(':hover') || toastEl.contains(document.activeElement);
const agendar = ms => { clearTimeout(toastT); toastT = setTimeout(() => (undoFn && preso() ? null : esconderToast()), ms); };
['mouseenter', 'focusin'].forEach(ev => toastEl.addEventListener(ev, () => undoFn && clearTimeout(toastT)));
['mouseleave', 'focusout'].forEach(ev => toastEl.addEventListener(ev, () => undoFn && setTimeout(() => preso() || agendar(4500))));
function toast(t, desfazer) {
  undoFn = desfazer || null;
  toastEl.textContent = t;
  toastEl.classList.toggle('act', !!desfazer);
  if (desfazer) toastEl.append(h('button', { on: { click: () => { const f = undoFn; esconderToast(); f && f(); } } }, 'Desfazer'));
  toastEl.classList.add('on');
  agendar(desfazer ? 4500 : 2600);
}

/* ---------- dados (D40): a tela lê e grava a cópia local; a fila leva à nuvem ---------- */
class Regra extends Error {}
// Todo ler-mudar-gravar da cópia local passa por esta trava: duas abas não perdem itens uma da outra.
// O localStorage chega às outras abas com atraso, depois até da trava: a versão no Cache API, sempre em dia, diz o que esperar.
const VERSAO = 'horologium.versao';
const travar = fn => navigator.locks.request('horologium.dados', async () => {
  const cofre = await caches.open(VERSAO), atual = await (await cofre.match('/versao'))?.text();
  for (let i = 0; atual && localStorage.getItem(VERSAO) !== atual && i < 100; i++) await new Promise(r => setTimeout(r, 10)); // até 1 s: a aba pode ter fechado entre as duas gravações
  try { return fn(); } finally {
    const nova = crypto.randomUUID();
    try { localStorage.setItem(VERSAO, nova); await cofre.put('/versao', new Response(nova)); } catch { /* sem espaço: as outras abas só esperam 1 s */ }
  }
});
function guardarLocal(u, dados) { try { guardar(localStorage, u, dados); } catch { throw new Error(ERRO_GUARDAR); } }
function abrir(dados) { ({ L, fila } = dados); derivar(); }
/** Mostra o que está guardado, se for diferente do que está na tela. */
function trocar(dados) {
  const antes = JSON.stringify(L);
  abrir(dados);
  if (JSON.stringify(L) !== antes) atualizar();
  indicador();
  if (telaAtual === 'espera' && $('#app').hidden) mostrarApp();
}
addEventListener('storage', e => { if (e.key === chaveLocal(uid) && e.newValue) trocar(ler(localStorage, uid) ?? { L, fila }); });

const mudarLinha = item => { L = mesclar(L, [item]); fila = enfileirar(fila, item); };
const gravar = (tabela, linha, novo) => mudarLinha({ tabela, op: 'UPSERT', linha, novo });
const apagar = (tabela, linha) => mudarLinha({ tabela, op: 'DELETE', linha });
/**
 * Roda uma ação sobre a cópia mais nova e guarda tudo de uma vez, ou nada. A ação pode devolver o que fazer depois de salvo.
 * Erro de regra vai para [erroEl] (ou toast). Devolve true se salvou; o envio segue em segundo plano.
 */
async function rodar(fn, erroEl) {
  if (erroEl) erroEl.textContent = '';
  const u = uid, naTela = L;
  try {
    const depois = await travar(() => {
      const salvo = u === uid && ler(localStorage, u);
      if (!salvo) throw new Error(SESSAO_EXPIROU);
      abrir(salvo);
      try { const f = fn(); guardarLocal(u, { L, fila }); return f; } catch (e) { abrir(salvo); throw e; }
    });
    if (depois) depois();
    atualizar(); sincronizar(); return true;
  } catch (e) {
    if (JSON.stringify(L) !== JSON.stringify(naTela)) atualizar(); // outra aba mudou os dados: a recusa vale para o que está guardado, não para a tela antiga
    if (e instanceof Regra && erroEl) erroEl.textContent = e.message; else toast(e.message);
    return false;
  }
}

/** Falha do sync: [message] vazia não vira aviso, porque o indicador já diz. */
class Falha extends Error { constructor(msg = '', semRede = false) { super(msg); this.semRede = semRede; } }
const prazo = ms => { const c = new AbortController(); setTimeout(() => c.abort(), ms); return c.signal; }; // AbortSignal.timeout só existe no Safari 16
/** Pedido ao Supabase como [u]. Devolve a resposta; lança se faltar rede ou sessão. */
async function pedir(u, montar) {
  if (!navigator.onLine) throw new Falha('', true);
  const { data: { session }, error } = await sb.auth.getSession();
  // Sem token o supabase-js mandaria a chave anônima, e outra aba pode ter trocado de conta: o pedido leva o token de [u] ou não sai.
  if (session?.user.id !== u) throw new Falha('', !!error);
  const r = await montar().setHeader('Authorization', 'Bearer ' + session.access_token).abortSignal(prazo(20000));
  if (r.error && !r.status) throw new Falha('', true);
  if (r.error && u === uid && (r.status === 401 || ['PGRST301', 'PGRST303'].includes(r.error.code) || /jwt/i.test(r.error.message || ''))) {
    infoL.textContent = SESSAO_EXPIROU;
    await sb.auth.signOut({ scope: 'local' });
    throw new Falha();
  }
  return r;
}
// shortcut: carrega todas as linhas da conta (paginado de 1000 em 1000, até vir página vazia, igual ao Android); filtrar por período no select se passar de ~10 mil batidas.
async function baixar(t, u) {
  const out = [];
  for (;;) {
    const { data, error } = await pedir(u, () => {
      let q = sb.from(t).select('*').eq('user_id', u);
      for (const k of CHAVE[t].length ? CHAVE[t] : ['user_id']) q = q.order(k);
      return q.range(out.length, out.length + 999);
    });
    if (error) throw new Falha(ERRO_ATUALIZAR);
    if (!data.length) return out;
    out.push(...data.map(({ user_id, ...linha }) => linha));
  }
}
let sinc = null, querPuxar = false, semRede = false, avisado = false, jaSalva = false, novaTentativa;
/** Envia a fila em ordem. Como no Android, um item que falha segura os seguintes e continua guardado. */
async function enviar(u) {
  for (;;) {
    // Com a trava: leitura atrasada reenviaria um item que outra aba já enviou.
    const f = await travar(() => { const itens = ler(localStorage, u)?.fila ?? []; if (u === uid) fila = itens; return itens[0]; });
    if (!f || u !== uid) return;
    const { error, status } = await pedir(u, () => f.op === 'DELETE' ? sb.from(f.tabela).delete().match({ user_id: u, ...f.linha })
      : sb.from(f.tabela).upsert({ ...f.linha, user_id: u }, { onConflict: CONFLITO(f.tabela), ignoreDuplicates: f.novo }));
    // Outra tentativa, aba ou aparelho já gravou esta batida (0007): vale a da nuvem.
    const repetida = f.tabela === 'batida' && error?.code === '23505';
    if (error && !repetida) throw new Falha(status < 500 && status !== 408 && status !== 429 ? ERRO_RECUSA : '');
    if (repetida) jaSalva = true;
    if (repetida || f.novo) querPuxar = true;
    await travar(() => { const g = ler(localStorage, u); if (g) guardarLocal(u, { ...g, fila: g.fila.filter(x => x.id !== f.id) }); });
  }
}
/** A nuvem substitui a cópia local, menos o que ainda está na fila. */
async function puxar(u) {
  querPuxar = false;
  try {
    const tinha = ler(localStorage, u), nuvem = await Promise.all(TABELAS.map(t => baixar(t, u)));
    await travar(() => {
      const salvo = ler(localStorage, u);
      if (u !== uid || (tinha && !salvo)) return; // saiu da conta durante o download, aqui ou em outra aba
      const pendentes = salvo?.fila ?? [];
      const dados = { L: mesclar(Object.fromEntries(TABELAS.map((t, i) => [t, nuvem[i]])), pendentes), fila: pendentes };
      guardarLocal(u, dados);
      trocar(dados);
    });
  } catch (e) { querPuxar = true; throw e; }
  if (jaSalva && u === uid) { jaSalva = false; toast('Essa batida já estava salva.'); }
}
/** Envia a fila e, se pedido, puxa a nuvem. Uma aba por vez: nenhum envio termina no meio de um download. Devolve true se ficou em dia. */
function sincronizar(comPuxar = false) {
  querPuxar ||= comPuxar;
  setTimeout(indicador, 1000); // envio rápido não pisca o aviso; a cada chamada, porque a rodada em andamento pode demorar
  return sinc ??= (async () => {
    clearTimeout(novaTentativa);
    await null; // [sinc] precisa estar atribuído antes de ser limpo no fim
    let ok = true;
    while (ok && uid && (querPuxar || fila.length)) {
      const u = uid;
      try {
        await navigator.locks.request('horologium.envio', async () => { await enviar(u); if (querPuxar && u === uid) await puxar(u); });
        semRede = avisado = false;
      } catch (e) {
        if (u !== uid) continue;
        ok = false; semRede = !!e.semRede;
        if (e.message && !avisado) { avisado = true; toast(e.message); }
        novaTentativa = setTimeout(() => sincronizar(), 30000);
      }
    }
    sinc = null;
    indicador();
    return ok;
  })();
}
function indicador() {
  const e = $('#rede');
  if (!e) return; // logo após publicar, o index.html ainda pode ser o antigo
  const t = [(semRede || !navigator.onLine) && 'Sem internet', fila.length && pl(fila.length, 'alteração aguardando envio', 'alterações aguardando envio')].filter(Boolean).join(' · ');
  if (e.textContent !== t) e.textContent = t; // o leitor de tela repetiria o aviso
}
addEventListener('online', () => {
  // Campo interno do supabase-js, presa em 2.119.2 pela integridade: sem zerar, a renovação que falhou sem rede só é tentada de novo depois de 60 s.
  sb.auth.lastRefreshFailure = null;
  if (uid) sincronizar(true);
});
addEventListener('offline', indicador);
const exigir = (ok, msg) => { if (!ok) throw new Regra(msg); };
const doDia = data => d.batidas.filter(b => b.dataJornada === data);
const linhaBatida = b => ({ id: b.id, data_jornada: b.dataJornada, tipo: b.tipo, horario: b.horario, editada: b.editada });

// Ações: mesmas regras e mensagens do HorologiumRepository.
function gravarBatida(b) {
  // D38: o limite de 16 h e a jornada vizinha só contam ao lançar ou corrigir.
  const erro = b.editada ? erroAoLancar(b, d.batidas) : !sequenciaValida(doDia(b.dataJornada).concat(b)) && 'Ordem de batidas inválida para este dia';
  exigir(!erro, erro);
  gravar('batida', linhaBatida(b));
}
function baterPonto(tipo) {
  const agora = agoraLocal(); // D21: relógio local, segundos inteiros
  // D38: início é sempre no dia do toque ("Iniciar novo dia"); as outras seguem a jornada em andamento.
  const data = tipo === 'INICIO' ? agora.slice(0, 10) : jornadaAtual(agora, d.batidas);
  exigir(proximasBatidas(doDia(data)).includes(tipo), 'Essa batida não é a próxima do dia');
  const b = { id: crypto.randomUUID(), dataJornada: data, tipo, horario: agora, editada: false };
  gravarBatida(b);
  return b;
}
const lancarBatida = (data, tipo, horario) => gravarBatida({ id: crypto.randomUUID(), dataJornada: data, tipo, horario, editada: true });
function corrigirBatida(id, horario) {
  const b = d.batidas.find(x => x.id === id);
  exigir(b, 'Batida não encontrada');
  return gravarBatida({ ...b, horario, editada: true });
}
function excluirBatida(id) {
  const b = d.batidas.find(x => x.id === id);
  exigir(b, 'Batida não encontrada');
  // Dia já inválido (união do Android) pode ser limpo mesmo que continue inválido.
  if (sequenciaValida(doDia(b.dataJornada))) exigir(sequenciaValida(doDia(b.dataJornada).filter(x => x.id !== id)), 'Ordem de batidas inválida para este dia');
  apagar('batida', { id });
}
function abonar(data, motivo) {
  exigir(motivo.trim() !== '', 'Informe o motivo do abono');
  gravar('abono', { data, motivo: motivo.trim() });
}
const removerAbono = data => apagar('abono', { data });
/** D37: um por data; gravar de novo a mesma data troca o nome. */
function salvarFeriado(data, nome) {
  exigir(nome.trim() !== '', 'Informe o nome do feriado');
  exigir(nome.trim().length <= 60, 'O nome do feriado deve ter até 60 caracteres');
  gravar('feriado', { data, nome: nome.trim() });
}
const removerFeriado = data => apagar('feriado', { data });
function adicionarNacionais() {
  // novo: sem trocar o nome que outro aparelho já gravou; depois do envio, puxar mostra o da nuvem.
  const faltam = nacionaisQueFaltam(hoje, d);
  for (const f of faltam) gravar('feriado', f, true);
  return () => toast(pl(faltam.length, 'feriado adicionado', 'feriados adicionados'));
}
/** D34: dias já realizados ficam com a regra de quando aconteceram. Entra na fila antes da mudança, para chegar antes à nuvem. */
const guardarRegras = dias => regrasAGuardar(dias, hoje, d).forEach(r => gravar('escala_anterior',
  { dia_semana: r.diaSemana, ate: r.ate, minutos_min: r.minutosMin, folga: r.folga, tolerancia_min: r.toleranciaMin }));
function salvarEscala(e) {
  exigir(Number.isInteger(e.minutosMin) && e.minutosMin >= 0 && e.minutosMin <= 1440, 'Minutos devem ficar entre 0 e 1440');
  guardarRegras([e.diaSemana]);
  gravar('escala_dia', { dia_semana: e.diaSemana, minutos_min: e.minutosMin, folga: e.folga });
}
function salvarViolacao(v) {
  exigir(Number.isInteger(v.limiteMin) && v.limiteMin >= 0 && v.limiteMin <= 1440, 'Limite deve ficar entre 0 e 1440 minutos');
  gravar('config_violacao', { tipo: v.tipo, limite_min: v.limiteMin, ativa: v.ativa });
}
function salvarConfig(c) {
  const ok = n => Number.isInteger(n) && n >= 1 && n <= 31;
  exigir(ok(c.diaIni) && ok(c.diaFim), 'Dia do período deve ficar entre 1 e 31');
  exigir(Number.isInteger(c.toleranciaMin) && c.toleranciaMin >= 0 && c.toleranciaMin <= 60, 'Tolerância deve ficar entre 0 e 60 minutos');
  if (c.toleranciaMin !== d.config.toleranciaMin) guardarRegras([1, 2, 3, 4, 5, 6, 7]);
  gravar('config_app', { periodo_modo: c.periodoModo, dia_ini: c.diaIni, dia_fim: c.diaFim, tema: c.tema, paleta: c.paleta, tolerancia_min: c.toleranciaMin });
}
function marcarLidos(lista) {
  // shortcut: um envio por aviso, como no Android; mandar em lote se "Marcar todos" ficar lento.
  for (const a of lista) gravar('aviso_lido', { tipo: a.tipo, data_jornada: a.dataJornada });
}

/* ---------- render ---------- */
// Com sessão salva, a espera abre com a última paleta e tema usados neste aparelho. Valores fora da lista caem no padrão (Lima, sistema).
const VISUAL = 'horologium.visual';
// Cores de cada paleta (principal, secundária, destaque), como em docs/visual.md D27.
const PALETAS = [
  ['LIMA', 'Lima', ['#161917', '#FFFFFF', '#E4FF4A']], ['MARINHO', 'Marinho', ['#14213D', '#FAF3E3', '#FF6F59']], ['FLORESTA', 'Floresta', ['#1F3D2B', '#EADFC8', '#7C3AED']],
  ['OCEANO', 'Oceano', ['#0B3C49', '#DCEDEC', '#FFC93C']], ['VINHO', 'Vinho', ['#4A1130', '#F8E4EB', '#6CCBFF']], ['COBALTO', 'Cobalto', ['#1B2CC1', '#E2E7FB', '#FF5DA2']],
];
const sistemaEscuro = matchMedia('(prefers-color-scheme: dark)'), semMovimento = matchMedia('(prefers-reduced-motion: reduce)');
let visual = {};
function aplicarVisual(tema, paleta) {
  visual = { tema, paleta };
  const r = document.documentElement.dataset;
  r.theme = tema === 'ESCURO' || (tema !== 'CLARO' && sistemaEscuro.matches) ? 'dark' : 'light';
  r.paleta = PALETAS.some(p => p[0] === paleta) ? paleta : 'LIMA';
}
sistemaEscuro.addEventListener('change', () => aplicarVisual(visual.tema, visual.paleta));
function visualSalvo() {
  try { const v = JSON.parse(localStorage.getItem(VISUAL)) || {}; aplicarVisual(v.tema, v.paleta); } catch { aplicarVisual(); }
}
visualSalvo();
function derivar() {
  d = montarDados(L);
  const agora = agoraLocal();
  dataReal = agora.slice(0, 10); hoje = jornadaAtual(agora, d.batidas);
}
function atualizar() {
  if (!L) return;
  derivar();
  const { tema, paleta } = d.config;
  // D31: com o app já na tela, a cor nova se abre a partir do toque.
  const trocou = !$('#app').hidden && (tema !== visual.tema || paleta !== visual.paleta);
  if (trocou && document.startViewTransition && !semMovimento.matches) document.startViewTransition(() => aplicarVisual(tema, paleta)); else aplicarVisual(tema, paleta);
  try { localStorage.setItem(VISUAL, JSON.stringify({ tema, paleta })); } catch { /* sem storage: o login só não lembra a paleta */ }
  const foco = document.activeElement?.id;
  renderHome();
  if (ui.aba === 'hist') renderHist();
  if (ui.aba === 'perfil') renderPerfil();
  if (folhaAtual) folhaAtual(true);
  // O sync redesenha sem toque da pessoa: o foco volta ao mesmo controle.
  if (foco && document.activeElement === document.body) document.getElementById(foco)?.focus({ preventScroll: true });
}
const card = (cls, ...kids) => h('div', { class: 'card ' + cls }, ...kids);
const selo = (icone, cls = '') => h('span', { class: 'ic p ' + cls }, icone);
const antes = {}; // última posição de cada segmentado: o marcador desliza de lá para a nova
/** Trilho de opções exclusivas. [ops] = [[valor, texto]]; [aoEscolher] recebe valor e id do botão. */
function segmentado(rot, ops, atual, pref, aoEscolher) {
  const i = ops.findIndex(([v]) => v === atual), de = antes[pref] ?? i;
  antes[pref] = i;
  return h('div', { class: 'seg', role: 'group', 'aria-label': rot, style: `--n:${ops.length};--i:${i};--de:${de}` },
    ops.map(([v, t]) => h('button', { 'aria-pressed': String(v === atual), id: pref + v, on: { click: () => v !== atual && aoEscolher(v, pref + v) } }, t)));
}
/** D33: campo com selo de ícone e rótulo que sobe. O input de texto precisa de placeholder ' ' para o CSS saber que está vazio. */
const campo = (rot, icone, input) => h('label', { class: 'field' }, selo(ic(icone)), input, h('span', { class: 'cap' }, rot));
const chip = (texto, cls = '', style) => h('span', { class: 'chip ' + cls, style }, texto);

function renderHome() {
  const bs = doDia(hoje).sort((a, b) => a.horario < b.horario ? -1 : 1);
  const prox = proximasBatidas(bs), encerrada = prox.length === 0;
  const r0 = resumos({ inicio: hoje, fim: hoje }, hoje, d)[0];
  const vivo = trabalhadoAoVivoMin(bs, agoraLocal());
  const s = r0.saldoMin, deOntem = hoje < dataReal;

  const botao = (tipo) => {
    const [txt, icone, suave] = { INICIO: ['Iniciar expediente', 'play'], SAIDA_ALMOCO: ['Intervalo', 'food', true], RETORNO: ['Retorno', 'ret'], FIM: ['Finalizar', 'flag'] }[tipo];
    return h('button', { class: 'btn' + (suave ? ' soft' : ''), on: { click: () => bater(tipo) } }, ic(icone), txt);
  };
  const botoes = encerrada ? h('button', { class: 'btn soft', disabled: true }, 'Jornada encerrada') : h('div', { class: 'row' + (pop ? ' troca' : ''), style: 'width:100%' }, prox.map(botao));

  let tl = null;
  if (bs.length) {
    const nova = k => pop && k === bs.length - 1;
    const nos = bs.map((b, k) => h('span', { class: 'tn' + (nova(k) ? ' pop' : ''), role: 'img', 'aria-label': `${NO_TL[b.tipo]} às ${horaDe(b)}` }, h('i'), h('b', {}, hhmm(b.horario)), diaSeguinte(b) && h('small', {}, '(dia seguinte)')));
    if (!encerrada) nos.push(h('span', { class: 'tn p', role: 'img', 'aria-label': 'Próxima batida ainda não registrada' }, h('i')));
    tl = h('div', { class: 'tl', role: 'group', 'aria-label': 'Linha do tempo da jornada' }, nos.flatMap((n, k) => k ? [h('span', { class: 'ln' + (!encerrada && k === nos.length - 1 ? ' d' : nova(k) ? ' nova' : '') }), n] : [n]));
  }
  const hojeCard = card('col hero', h('div', { class: 'row sb', style: 'align-items:flex-start' },
    h('div', { class: 'col' }, h('span', { class: 'muted' }, nomeDia(dataReal)), h('span', { class: 'time', id: 'now' }), h('span', { class: 'muted' }, `${dia(dataReal)} de ${mes(dataReal)} de ${anoN(dataReal)}`)),
    h('div', { class: 'col', style: 'align-items:flex-end;text-align:right;gap:2px' },
      h('span', { id: 'wkt', class: 'n20' }, fm(vivo)), h('span', { class: 'cap' }, deOntem ? 'trabalhadas' : 'trabalhadas hoje'),
      encerrada && chip(s > 0 ? 'Hora extra ' + sg(s) : s < 0 ? 'Hora falta ' + sg(s) : 'Jornada cumprida', cor(s), 'margin-top:4px'))),
  deOntem && chip('Jornada iniciada ontem', '', 'align-self:flex-start'), tl, botoes,
  deOntem && h('button', { class: 'btn soft', on: { click: e => confirmarNovoDia(e.currentTarget) } }, ic('play'), 'Iniciar novo dia'));
  hojeCard.style.gap = '14px';

  const p = periodo(d.config, hoje), dias = resumos(p, hoje, d), rp = resumoPeriodo(dias);
  const stat = (i, v, l, cls = '') => card('stat ' + cls, selo(icf(i)), h('b', {}, v), h('span', { class: 'lbl muted' }, l));
  const titulo = d.config.periodoModo === 'ULTIMOS_30' ? 'Últimos 30 dias' : `${curta(p.inicio)} – ${curta(p.fim)}`;
  const peek = h('p', { class: 'cap', id: 'peek', 'aria-live': 'polite' }, 'Toque num dia para ver os detalhes');
  const pills = dias.map((r, k) => {
    const e = h('button', { class: `pill ${PILULA[r.estado]}${r.data === ui.sel ? ' sel' : ''}`, 'data-dia': r.data, style: '--k:' + k, 'aria-label': `Dia ${dia(r.data)} de ${mes(r.data)}: ${TEXTO_ESTADO[r.estado]}` }, h('i'));
    const ver = () => {
      ui.sel = r.data;
      document.querySelectorAll('.pill.sel').forEach(x => x.classList.remove('sel')); e.classList.add('sel');
      const saldo = ['POSITIVO', 'NEGATIVO', 'SEM_LANCAMENTO'].includes(r.estado) ? ' ' + sg(r.saldoMin) : '';
      peek.textContent = `${tres(r.data)}, ${curta(r.data)} · ${TEXTO_ESTADO[r.estado]}${saldo}`;
    };
    e.addEventListener('pointerdown', ver); e.addEventListener('focus', ver);
    e.addEventListener('click', () => r.estado === 'FUTURO' ? toast('Esse dia ainda não aconteceu') : abrirDia(r.data, e)); // D13
    return e;
  });
  const offset = dias.length ? diaSemana(dias[0].data) % 7 : 0; // domingo = coluna 0
  const lg = (c, t) => h('span', {}, h('b', { class: c }), t);
  const periodoCard = card('col', h('div', { class: 'row sb lbl' }, h('span', {}, titulo), h('span', { class: 'muted' }, pl(rp.diasTrabalhados, 'dia trabalhado', 'dias trabalhados'))),
    h('div', { class: 'wk', 'aria-hidden': 'true' }, [...'DSTQQSS'].map(l => h('span', {}, l))),
    h('div', { class: 'pills' }, Array.from({ length: offset }, () => h('span')), pills),
    h('div', { class: 'lg', 'aria-hidden': 'true' }, lg('', 'Trabalhado'), lg('e', 'Hora extra'), lg('f', 'Falta'), lg('o', 'Folga ou feriado')), peek);
  periodoCard.style.gap = '10px';

  const nl = avisos(hoje, d).filter(a => !a.lido);
  const viol = nl.filter(a => VIOLACOES.includes(a.tipo)).length, falta = nl.filter(a => a.tipo === 'HORA_FALTA').length, semFim = nl.filter(a => a.tipo === 'SEM_FINALIZAR').length;
  const mini = (i, n) => h('span', { class: 'mini' }, icf(i), String(n));
  const avisosCard = h('button', { class: 'card', 'aria-label': `Avisos: ${pl(nl.length, 'não lido', 'não lidos')}, ${pl(viol, 'violação', 'violações')}, ${pl(falta, 'hora falta', 'horas falta')}, ${semFim} sem finalizar`, on: { click: e => abrirAvisos(e.currentTarget) } },
    h('span', { class: 'row lbl' }, selo(icf('inbox')), 'Avisos'),
    h('span', { class: 'col' }, h('span', { class: 'cap' }, 'notificações'), h('span', { class: 'n20' }, String(nl.length))),
    h('span', { class: 'row', style: 'gap:4px' }, mini('warn', viol), mini('minus', falta), mini('clock', semFim)),
    h('span', { class: 'btn soft sm', style: 'margin-top:auto;flex:none' }, 'Ver todos'));

  const sem = semana(), horas = sem.reduce((a, r) => a + r.trabalhadoMin, 0), saldo = sem.reduce((a, r) => a + r.saldoMin, 0);
  const semanaCard = h('button', { class: 'card', 'aria-label': `Esta semana: ${fm(horas)} trabalhadas, saldo ${sg(saldo)}`, on: { click: e => abrirSemana(e.currentTarget) } },
    h('span', { class: 'row lbl' }, selo(icf('cal')), 'Esta semana'),
    h('span', { class: 'col' }, h('span', { class: 'cap' }, 'horas trabalhadas'),
      h('span', { class: 'row sb', style: 'align-items:baseline' }, h('span', { class: 'n20' }, fm(horas)),
        h('span', { class: 'cap', style: saldo ? `color:var(--${saldo < 0 ? 'badT' : 'okT'})` : null }, sg(saldo)))),
    h('span', { class: 'bars' }, sem.map((r, i) => h('div', { class: r.data === hoje ? 'h' : '' },
      r.trabalhadoMin > 0 && h('span', { class: 'b', style: `height:${Math.min(36, Math.max(4, 36 * r.trabalhadoMin / 600))}px` }), 'DSTQQSS'[i]))));

  $('#s-home').replaceChildren(hojeCard,
    h('div', { class: 'stats' }, stat('clock', sg(rp.saldoMin), 'saldo', 'dest'), stat('cal', String(rp.diasTrabalhados), rp.diasTrabalhados === 1 ? 'dia trabalhado' : 'dias trabalhados'), stat('warn', String(rp.violacoes), 'violações')),
    periodoCard, h('div', { class: 'two' }, avisosCard, semanaCard));
  tick();
}
let pop = false, ultima = -Infinity;
function tick() {
  if (!d) return;
  const agora = agoraLocal();
  if (agora.slice(0, 10) !== dataReal || jornadaAtual(agora, d.batidas) !== hoje) return atualizar(); // virou o dia, ou a jornada de ontem completou 16 h
  const n = $('#now'), hm = hhmm(agora); if (n && n.textContent !== hm) n.replaceChildren(hm.slice(0, 2), h('span', { class: 'dp' }, ':'), hm.slice(3));
  const vivo = trabalhadoAoVivoMin(doDia(hoje), agora);
  const w = $('#wkt'); if (w) w.textContent = fm(vivo);
}
setInterval(tick, 1000);

async function bater(tipo) {
  if (performance.now() - ultima < 1000) return; // toque duplo: o segundo cairia no botão da próxima etapa
  ultima = performance.now();
  let b;
  const foco = $('#s-home').contains(document.activeElement);
  const ok = await rodar(() => { b = baterPonto(tipo); pop = true; });
  pop = false;
  if (!ok) { ultima = -Infinity; return; }
  // O redesenho troca os botões: quem usa teclado segue no botão principal do ponto, ou no card se a jornada encerrou.
  if (foco && document.activeElement === document.body) {
    const hero = $('#s-home .hero');
    hero.tabIndex = -1;
    ($('button:not(:disabled)', hero) || hero).focus();
  }
  navigator.vibrate && navigator.vibrate(12);
  // D38: a tela já passou para hoje; o aviso conta como terminou a jornada de ontem.
  const texto = b.tipo === 'FIM' && diaSeguinte(b) ? `${hhmm(b.horario)}. Jornada de ontem finalizada: ${fm(trabalhadoMin(doDia(b.dataJornada)))}` : horaDe(b);
  toast('Batida registrada às ' + texto, () => rodar(() => excluirBatida(b.id)).then(ok => ok && toast('Batida desfeita')));
}
// O foco já está na próxima etapa: Enter segurado não pode batê-la também. Espaço só aciona ao soltar.
$('#s-home').addEventListener('keydown', e => { if (e.repeat && e.key === 'Enter' && e.target.closest('.hero button')) e.preventDefault(); });
function confirmarNovoDia(from) {
  abrirFolha(() => [head('Iniciar novo dia?', 'Jornada iniciada ontem'), h('p', {}, 'A jornada de ontem fica sem finalizar e o início de hoje é registrado agora. Você pode lançar o fim de ontem depois, no Histórico.'),
    h('div', { class: 'acoes' }, h('button', { class: 'btn soft', on: { click: fecharFolha } }, 'Cancelar'),
      h('button', { class: 'btn', on: { click: () => { fecharFolha(); bater('INICIO'); } } }, 'Iniciar'))], from);
}
function semana() {
  const dom = somarDias(hoje, -(diaSemana(hoje) % 7));
  return resumos({ inicio: dom, fim: somarDias(dom, 6) }, hoje, d);
}

/* ---------- folhas (sheets) ---------- */
let opener = null, folhaAtual = null, travaY = 0;
const head = (t, s) => h('div', { class: 'row sb' },
  h('div', { class: 'col' }, h('h2', { id: 'ovt', class: 'n20' }, t), h('span', { class: 'cap' }, s)),
  h('button', { class: 'ib', 'data-close': true, 'aria-label': 'Fechar', on: { click: fecharFolha } }, ic('x')));
/** [montar] devolve os filhos; é chamado de novo (refaz=true) quando os dados mudam com a folha aberta. */
function abrirFolha(montar, from) {
  const sh = $('#sheet');
  const pintar = (refaz) => {
    const foco = refaz && document.activeElement && sh.contains(document.activeElement) ? document.activeElement.dataset.foco : null;
    sh.replaceChildren(h('span', { class: 'grab' }), ...montar().flat(Infinity).filter(x => x != null && x !== false));
    const alvo = (foco && sh.querySelector(`[data-foco="${CSS.escape(foco)}"]`)) || (!refaz && sh.querySelector('[data-close]'));
    alvo && alvo.focus();
  };
  if (!folhaAtual) { opener = from || document.activeElement; travaY = scrollY; document.documentElement.classList.add('trava'); }
  folhaAtual = pintar;
  sh.style.transform = sh.style.transition = '';
  $('#app').inert = $('#nav').inert = true;
  $('#ov').classList.add('on');
  pintar(false);
}
function fecharFolha() {
  if (!folhaAtual) return;
  folhaAtual = null;
  $('#app').inert = $('#nav').inert = false;
  $('#ov').classList.remove('on');
  document.documentElement.classList.remove('trava'); scrollTo(0, travaY);
  // O redesenho troca os nós (e o rótulo da pílula muda): volta ao botão do mesmo dia, ou de mesmo aria-label.
  const dd = opener?.dataset?.dia, lab = opener?.getAttribute?.('aria-label');
  const alvo = opener?.isConnected ? opener : dd ? $(`.screen.on button[data-dia="${CSS.escape(dd)}"]`)
    : lab && [...document.querySelectorAll('button[aria-label]')].find(b => b.getAttribute('aria-label') === lab);
  alvo && alvo.focus();
}

function abrirDia(data, from) {
  const est = { edicao: null, abonando: false, motivo: '' };
  const erro = h('p', { class: 'erro', 'aria-live': 'polite' });
  // Correção/lançamento e abono são excludentes: abrir um fecha o outro e limpa o erro.
  const abrirForm = (edicao, abonando = false) => { erro.textContent = ''; est.edicao = edicao; est.abonando = abonando; folhaAtual(true); };
  abrirFolha(() => {
    const r = resumos({ inicio: data, fim: data }, hoje, d)[0], bs = r.batidas, prox = proximasBatidas(bs);
    const abono = d.abonos.find(a => a.data === data), feriado = d.feriados.find(f => f.data === data), folga = regraEm(data, d)?.folga === true;
    const emAndamento = data === hoje && bs.length && !bs.some(b => b.tipo === 'FIM');
    const lim = t => d.violacoes.find(v => v.tipo === t).limiteMin;
    const chips = h('div', { class: 'row', style: 'flex-wrap:wrap' },
      r.saldoMin > 0 && chip('Hora extra ' + sg(r.saldoMin), 'ok'), r.saldoMin < 0 && chip('Hora falta ' + sg(r.saldoMin), 'bad'),
      r.violacoes.map(v => chip('Violação: ' + textoViolacao(v, lim(v)), 'warn')), folga ? chip('Folga') : feriado ? chip('Feriado') : abono && chip('Abonado'));
    const linhas = bs.length ? bs.map((b, k) => h('div', { class: 'row bat' + (est.edicao?.b?.id === b.id ? ' editando' : '') },
      h('span', { class: 'ic' }, ic(ICONE_BATIDA[b.tipo])),
      h('span', { class: 'col', style: 'flex:1' }, h('span', {}, NOME_BATIDA[b.tipo]),
        h('span', { class: 'row', style: 'gap:0 6px;flex-wrap:wrap' }, h('span', { class: 'cap' }, `${k + 1}ª batida`), diaSeguinte(b) && h('span', { class: 'cap' }, '(dia seguinte)'), b.editada && chip('editada'))),
      h('span', {}, hhmm(b.horario)),
      h('button', { class: 'ib nu', 'aria-label': `Corrigir ${NOME_BATIDA[b.tipo]}, ${horaDe(b)}`, 'data-foco': 'pen' + b.id, on: { click: () => { abrirForm({ b }); focarEdicao(); } } }, ic('pen'))))
      : [h('p', { class: 'muted', style: 'padding:12px 0' }, folga ? 'Dia de folga na escala.' : feriado ? 'Dia de feriado.' : abono ? 'Dia abonado.' : 'Nenhuma batida neste dia.')];

    let edicao = null;
    if (est.edicao) {
      const corr = est.edicao.b, tipos = corr ? [] : prox;
      if (!corr && !tipos.includes(est.edicao.tipo)) est.edicao.tipo = tipos[0];
      const ini = corr ? hhmm(corr.horario) : bs.length ? p2((+hhmm(bs[bs.length - 1].horario).slice(0, 2) + 1) % 24) + hhmm(bs[bs.length - 1].horario).slice(2) : '08:00';
      const tipo = corr ? corr.tipo : est.edicao.tipo, outras = bs.filter(b => b.id !== corr?.id);
      const digitada = () => ({ id: corr?.id, dataJornada: data, tipo, horario: horarioNaJornada(data, tipo, inp.value, outras) });
      const dica = h('p', { class: 'info', 'aria-live': 'polite' });
      const dizerDia = () => { dica.textContent = inp.value && diaSeguinte(digitada()) ? '(dia seguinte)' : ''; };
      const inp = h('input', { type: 'time', id: 'ed-hora', value: est.edicao.hora || ini, required: true, on: { input: e => { est.edicao.hora = e.target.value; dizerDia(); } } });
      dizerDia();
      const salvar = async () => {
        if (!inp.value) { erro.textContent = 'Informe o horário.'; return; }
        const nova = digitada(), novo = nova.horario, recusa = erroAoLancar(nova, d.batidas);
        // A recusa vem antes: 07:00 digitado depois de um início às 08:00 cairia amanhã, e "ainda não chegou" esconderia o engano (D38).
        if (recusa) { erro.textContent = recusa; return; }
        if (novo > agoraLocal()) { erro.textContent = ERRO_FUTURO; return; } // D3: horário futuro faria hoje entrar no saldo antes do FIM real
        if (await rodar(() => corr ? corrigirBatida(corr.id, novo) : lancarBatida(data, tipo, novo), erro)) { est.edicao = null; folhaAtual(true); }
      };
      edicao = h('div', { class: 'col', style: 'gap:10px' },
        h('span', { class: 'lbl', id: 'ed-t' }, corr ? `Corrigir ${NOME_BATIDA[corr.tipo]}` : 'Lançar batida'),
        tipos.length > 0 && h('div', { class: 'tipos', role: 'group', 'aria-label': 'Tipo da batida' }, tipos.map(t => h('button', {
          class: 'fchip', 'aria-pressed': String(t === est.edicao.tipo), 'data-foco': 'tipo' + t, on: { click: () => { est.edicao.tipo = t; folhaAtual(true); } },
        }, NOME_BATIDA[t]))),
        campo('Horário', 'clock', inp), dica,
        h('div', { class: 'acoes' }, h('button', { class: 'btn', 'data-foco': 'lancar', on: { click: salvar } }, 'Salvar'),
          h('button', { class: 'btn soft', 'data-foco': 'lancar', on: { click: () => abrirForm(null) } }, 'Cancelar')));
    }

    let abonoForm = null;
    if (est.abonando && !abono) {
      const salvarAb = h('button', { class: 'btn', 'data-foco': 'abono', disabled: !est.motivo.trim() }, 'Salvar abono'); // após salvar, o foco vai para "Remover abono"
      const inp = h('input', { type: 'text', placeholder: ' ', id: 'ab-motivo', 'aria-describedby': 'ab-obr', on: { input: e => { est.motivo = e.target.value; salvarAb.disabled = !est.motivo.trim(); } } });
      inp.value = est.motivo;
      salvarAb.addEventListener('click', async () => { if (await rodar(() => abonar(data, est.motivo), erro)) { est.abonando = false; est.motivo = ''; } });
      abonoForm = h('div', { class: 'col', style: 'gap:10px' },
        campo('Motivo do abono', 'pen', inp), h('span', { class: 'cap', id: 'ab-obr' }, 'Obrigatório'), salvarAb);
    }

    return [
      head(`${diaCurto(data)}, ${dia(data)} de ${mes(data)}`, emAndamento ? 'Jornada em andamento' : data === hoje ? 'Jornada de hoje' : 'Jornada encerrada'),
      chips,
      feriado && h('p', { class: 'muted lbl quebra' }, 'Feriado: ' + feriado.nome),
      abono && h('p', { class: 'muted lbl' }, 'Motivo: ' + abono.motivo),
      h('div', { class: 'row sb' },
        h('div', { class: 'col' }, h('span', { class: 'n20' }, fm(r.trabalhadoMin)), h('span', { class: 'cap' }, 'trabalhadas')),
        h('div', { class: 'col', style: 'text-align:right' }, h('span', { class: 'n20', style: `color:var(--${r.saldoMin >= 0 ? 'okT' : 'badT'})` }, sg(r.saldoMin)), h('span', { class: 'cap' }, 'saldo'))),
      h('div', { class: 'col' }, linhas),
      erro,
      edicao,
      h('div', { class: 'acoes' },
        h('button', { class: 'btn', disabled: !prox.length, 'data-foco': 'lancar', on: { click: () => { abrirForm({ tipo: prox[0] }); focarEdicao(); } } }, ic('plus'), 'Lançar batida'),
        abono ? h('button', { class: 'btn soft', 'data-foco': 'abono', on: { click: () => rodar(() => removerAbono(data), erro) } }, ic('cal'), 'Remover abono')
          : h('button', { class: 'btn soft', 'data-foco': 'abono', 'aria-expanded': String(est.abonando), on: { click: () => { abrirForm(null, !est.abonando); est.abonando && $('#ab-motivo').focus(); } } }, ic('cal'), 'Abono')),
      abonoForm,
    ];
  }, from);
}
const focarEdicao = () => $('#ed-hora') && $('#ed-hora').focus();

function textoAviso(a) {
  const limite = d.violacoes.find(v => v.tipo === a.tipo)?.limiteMin ?? 0;
  const jornada = `Jornada de ${p2(dia(a.dataJornada))}/${p2(mesN(a.dataJornada))} · `;
  switch (a.tipo) {
    case 'ALMOCO_ACIMA': return ['Almoço acima de ' + fm(limite), jornada + fm(a.minutos) + ' de almoço'];
    case 'ALMOCO_ABAIXO': return ['Almoço abaixo de ' + fm(limite), jornada + fm(a.minutos) + ' de almoço'];
    case 'EXTRA_ACIMA': return ['Hora extra acima de ' + fm(limite), jornada + sg(a.minutos)];
    case 'HORA_FALTA': return ['Falta de ' + fm(a.minutos), jornada + (doDia(a.dataJornada).length ? 'saída antecipada' : 'sem registros')];
    default: return ['Falta o registro de fim', jornada + 'toque para corrigir'];
  }
}
function abrirAvisos(from) {
  abrirFolha(() => {
    const lista = avisos(hoje, d), nl = lista.filter(a => !a.lido);
    const grupos = [['Violações', 'warn', '--warnT', VIOLACOES], ['Horas falta', 'minus', '--badT', ['HORA_FALTA']], ['Jornada sem finalizar', 'clock', '--info', ['SEM_FINALIZAR']]];
    return [
      head('Avisos', nl.length === 0 ? 'Tudo lido' : nl.length === 1 ? '1 não lido' : `${nl.length} não lidos`),
      !lista.length && h('p', { class: 'muted', style: 'padding:12px 0' }, 'Nenhum aviso'),
      grupos.flatMap(([titulo, icone, c, tipos]) => {
        const itens = lista.filter(a => tipos.includes(a.tipo)); // mantém a ordem de avisos(): não lidos primeiro
        if (!itens.length) return [];
        return [h('h3', { class: 'lbl muted', style: 'font-weight:500' }, titulo), h('div', { class: 'list' }, itens.map(a => {
          const [t, s] = textoAviso(a);
          return h('button', {
            on: { click: async () => { if (!a.lido && !(await rodar(() => marcarLidos([a])))) return; fecharFolha(); abrirDia(a.dataJornada, from); } },
          }, h('span', { class: 'ic s', style: `color:var(${c})` }, ic(icone)), h('span', { class: 'col', style: 'flex:1' }, h('span', {}, t), h('span', { class: 'cap' }, s)),
          !a.lido && h('span', { style: 'width:10px;height:10px;border-radius:50%;background:var(--accT);flex:none', role: 'img', 'aria-label': 'não lido' }), ic('chr', 'muted'));
        }))];
      }),
      lista.length > 0 && h('button', { class: 'btn soft', disabled: !nl.length, 'data-foco': 'todos', on: { click: () => rodar(() => marcarLidos(nl)).then(ok => ok && toast('Avisos marcados como lidos')) } }, ic('ok'), 'Marcar todos como lidos'),
    ];
  }, from);
}

function abrirSemana(from) {
  abrirFolha(() => {
    const sem = semana(), horas = sem.reduce((a, r) => a + r.trabalhadoMin, 0), saldo = sem.reduce((a, r) => a + r.saldoMin, 0), agora = agoraLocal();
    const a = sem[0].data, b = sem[6].data;
    const intervalo = mesN(a) === mesN(b) ? `${dia(a)} a ${dia(b)} de ${mes(b)}` : `${dia(a)} de ${mes(a)} a ${dia(b)} de ${mes(b)}`;
    return [
      head('Esta semana', intervalo),
      h('div', { class: 'row sb' },
        h('div', { class: 'col' }, h('span', { class: 'n20' }, fm(horas)), h('span', { class: 'cap' }, 'trabalhadas')),
        h('div', { class: 'col', style: 'text-align:right' }, h('span', { class: 'n20', style: `color:var(--${saldo < 0 ? 'badT' : saldo > 0 ? 'okT' : 'ink'})` }, sg(saldo)), h('span', { class: 'cap' }, 'saldo até agora'))),
      // A lista abaixo diz o mesmo em texto; as barras ficam fora da árvore de acessibilidade.
      h('div', { class: 'bars', style: 'height:150px;padding-top:8px', 'aria-hidden': 'true' }, sem.map((r, i) => h('div', { class: r.data === hoje ? 'h' : '', style: 'width:44px' },
        r.trabalhadoMin > 0 && [h('span', { class: 'cap' }, fm(r.trabalhadoMin)), h('span', { class: 'b', style: `width:26px;border-radius:7px;height:${Math.min(110, Math.max(4, 110 * r.trabalhadoMin / 600))}px` })],
        h('span', { style: 'color:var(--ink)' }, 'DSTQQSS'[i])))),
      h('div', { class: 'list' }, sem.filter(r => r.estado !== 'FUTURO').map(r => {
        const andamento = r.data === hoje && !r.batidas.some(x => x.tipo === 'FIM');
        const min = andamento ? trabalhadoAoVivoMin(r.batidas, agora) : r.trabalhadoMin;
        const tipoDia = r.trabalhadoMin === 0 && { FOLGA: 'Folga', FERIADO: 'Feriado', ABONO: 'Abonado' }[r.situacao];
        const c = tipoDia ? chip(tipoDia) : andamento ? chip('em andamento') : chip(sg(r.saldoMin), cor(r.saldoMin));
        return h('div', { style: 'min-height:48px;justify-content:space-between' }, h('span', {}, diaCurto(r.data) + (r.data === hoje ? ' · hoje' : '')), h('span', { class: 'row' }, min > 0 ? fm(min) : '—', c));
      })),
    ];
  }, from);
}

// Foco preso na folha, Esc fecha, arrastar a alça para baixo fecha (como no protótipo).
document.addEventListener('keydown', e => {
  if (!folhaAtual) return;
  if (e.key === 'Escape') return fecharFolha();
  if (e.key !== 'Tab') return;
  const f = [...$('#sheet').querySelectorAll('button:not([disabled]),input,[tabindex]:not([tabindex="-1"])')];
  if (!f.length) return;
  const [a, z] = [f[0], f[f.length - 1]];
  if (e.shiftKey && (document.activeElement === a || !$('#sheet').contains(document.activeElement))) { e.preventDefault(); z.focus(); }
  else if (!e.shiftKey && (document.activeElement === z || !$('#sheet').contains(document.activeElement))) { e.preventDefault(); a.focus(); }
});
$('#ov').addEventListener('click', e => { if (e.target.id === 'ov') fecharFolha(); });
(() => {
  const sh = $('#sheet'); let y = null, dy = 0;
  sh.addEventListener('pointerdown', e => { if (!e.target.closest('.grab')) return; y = e.clientY; dy = 0; sh.style.transition = 'none'; sh.setPointerCapture(e.pointerId); });
  sh.addEventListener('pointermove', e => { if (y === null) return; dy = Math.max(0, e.clientY - y); sh.style.transform = 'translateY(' + dy + 'px)'; });
  const fim = () => { if (y === null) return; y = null; sh.style.transition = ''; if (dy > 90) fecharFolha(); else { sh.style.transition = 'transform .3s var(--mola),translate .22s ease-in'; sh.style.transform = ''; } };
  sh.addEventListener('pointerup', fim); sh.addEventListener('pointercancel', fim);
})();

/* ---------- histórico ---------- */
const dataBr = iso => `${iso.slice(8, 10)}/${iso.slice(5, 7)}/${anoN(iso)}`;
const textosResumo = rp => [pl(rp.diasTrabalhados, 'dia trabalhado', 'dias trabalhados'), `${sg(rp.saldoMin)} de saldo`, pl(rp.violacoes, 'violação', 'violações')];

// D36: tudo é montado no aparelho; nada é enviado.
function salvarCsv(per, nome) {
  const url = URL.createObjectURL(new Blob([relatorioCsv(per, hoje, d)], { type: 'text/csv;charset=utf-8' }));
  h('a', { href: url, download: nome + '.csv' }).click();
  setTimeout(() => URL.revokeObjectURL(url), 10000);
}
// O Safari do iPhone dispara afterprint com o diálogo ainda aberto (WebKit 245171): a limpeza espera o próximo toque ou tecla.
const INTERACOES = ['pointerdown', 'keydown'];
function limparRelatorio() {
  INTERACOES.forEach(e => removeEventListener(e, limparRelatorio, true));
  $('#relatorio')?.replaceChildren(); // index.html antigo logo após publicar
  document.title = 'Horologium';
}
function imprimir(per, nome) {
  const { linhas, resumo } = relatorio(per, hoje, d), alvo = $('#relatorio');
  const tr = (l, tag) => h('tr', {}, l.map(t => h(tag, {}, t)));
  alvo.replaceChildren(h('h1', {}, 'Relatório de ponto'), h('p', {}, `${dataBr(per.inicio)} a ${dataBr(per.fim)}`), h('p', {}, textosResumo(resumo).join(' · ')),
    h('table', {}, h('thead', {}, tr(linhas[0], 'th')), h('tbody', {}, linhas.slice(1).map(l => tr(l, 'td')))));
  document.title = nome; // o navegador sugere o título como nome do PDF
  INTERACOES.forEach(e => addEventListener(e, limparRelatorio, true)); // a mesma função não é registrada duas vezes
  print();
}
function renderHist() {
  ui.hd ??= hoje; ui.hm ??= hoje.slice(0, 7); ui.ha ??= anoN(hoje); ui.hi ??= hoje.slice(0, 8) + '01'; ui.hf ??= hoje;
  const [y, m] = ui.hm.split('-').map(Number);
  const [a, b] = { Dia: [ui.hd, ui.hd], Mês: [ui.hm + '-01', `${ui.hm}-${p2(ultimoDia(y, m))}`], Ano: [ui.ha + '-01-01', ui.ha + '-12-31'], Período: [ui.hi, ui.hf] }[ui.busca];
  // Futuro não entra; antes do primeiro lançamento não há o que mostrar.
  const dias = resumos({ inicio: a, fim: b < hoje ? b : hoje }, hoje, d).filter(r => r.estado !== 'ANTES_DO_USO').reverse();
  const rp = resumoPeriodo(dias);
  const lista = ui.flt === 'Extras' ? dias.filter(r => r.saldoMin > 0) : ui.flt === 'Faltas' ? dias.filter(r => r.saldoMin < 0) : dias;
  const data = (rot, k, min) => campo(rot, 'cal', h('input', {
    type: 'date', value: ui[k], max: hoje, min, on: { change: e => { if (!e.target.value) return; ui[k] = e.target.value; if (k === 'hi' && ui.hf < ui.hi) ui.hf = ui.hi; renderHist(); $('#' + 'h-' + k)?.focus(); } }, id: 'h-' + k,
  }));
  const setas = (txt, ant, prox) => h('div', { class: 'row sb' }, h('button', { class: 'ib', 'aria-label': 'Anterior', id: 'h-ant', on: { click: () => { ant(); renderHist(); $('#h-ant').focus(); } } }, ic('chl')),
    h('span', { 'aria-live': 'polite' }, txt), h('button', { class: 'ib', 'aria-label': 'Próximo', id: 'h-prox', on: { click: () => { prox(); renderHist(); $('#h-prox').focus(); } } }, ic('chr')));
  const exportar = (rot, id, fazer) => h('button', { class: 'btn soft sm', id, disabled: !dias.length, on: { click: () => fazer({ inicio: a, fim: b }, `horologium-${a}-a-${b}`) } }, rot);
  const somaMes = n => { const t = y * 12 + (m - 1) + n; ui.hm = `${Math.floor(t / 12)}-${p2(t % 12 + 1)}`; };
  const ctl = { Dia: () => data('Data', 'hd'), Período: () => h('div', { class: 'row', style: 'align-items:flex-end' }, data('Data inicial', 'hi'), data('Data final', 'hf', ui.hi)),
    Ano: () => setas(String(ui.ha), () => ui.ha--, () => ui.ha++), Mês: () => setas(`${MF[m - 1][0].toUpperCase() + MF[m - 1].slice(1)} de ${y}`, () => somaMes(-1), () => somaMes(1)) }[ui.busca]();
  const seg = (rot, opcoes, k) => segmentado(rot, opcoes.map(t => [t, t]), ui[k], `h-${k}-`, (v, id) => { ui[k] = v; renderHist(); document.getElementById(id).focus(); });

  const linha = r => {
    const bs = r.batidas, temFim = bs.some(x => x.tipo === 'FIM'), aberta = r.estado === 'HOJE' && bs.length && !temFim;
    const titulo = r.semFinalizar ? 'Jornada sem finalizar' : aberta ? 'Jornada aberta' : temFim ? 'Jornada encerrada' : r.situacao === 'ABONO' ? 'Abonado' : r.situacao === 'FOLGA' ? 'Folga' : r.situacao === 'FERIADO' ? 'Feriado' : 'Sem lançamento';
    const det = !bs.length ? ({ FOLGA: 'sem escala', FERIADO: 'dia de feriado', ABONO: 'dia abonado' }[r.situacao] || 'nenhuma batida')
      : temFim ? `${horaDe(bs[0])} – ${horaDe(bs[bs.length - 1])}`
      : aberta ? `${horaDe(bs[0])} – em andamento`
      : horaDe(bs[0]) + (bs.length > 1 ? ` – ${horaDe(bs[bs.length - 1])}` : '') + ' · falta o fim';
    const c = r.estado === 'HOJE' && !temFim ? 'hoje' : r.saldoMin === 0 && r.estado === 'FOLGA' ? 'folga' : r.saldoMin === 0 && r.estado === 'FERIADO' ? 'feriado' : r.saldoMin === 0 && r.estado === 'ABONO' ? 'abono' : sg(r.saldoMin);
    return h('button', { 'data-dia': r.data, on: { click: e => abrirDia(r.data, e.currentTarget) } },
      h('span', { class: 'dt' + (r.data === hoje ? ' h' : '') }, String(dia(r.data)), h('small', {}, tres(r.data))),
      h('span', { class: 'col', style: 'flex:1' }, h('span', {}, titulo), h('span', { class: 'cap' }, det)), chip(c, cor(r.saldoMin)), ic('chr', 'muted'));
  };
  $('#s-hist').replaceChildren(h('h1', {}, 'Histórico'),
    h('div', { class: 'card col', style: 'gap:12px;padding:16px' }, h('span', { class: 'lbl muted' }, 'Consultar dias trabalhados'),
      seg('Tipo de busca', ['Dia', 'Mês', 'Ano', 'Período'], 'busca'), ctl,
      h('div', { class: 'row', style: 'flex-wrap:wrap' }, textosResumo(rp).map((t, i) => chip(t, ['', cor(rp.saldoMin), rp.violacoes ? 'warn' : ''][i]))),
      h('div', { class: 'acoes' }, exportar('Exportar PDF', 'h-pdf', imprimir), exportar('Exportar planilha', 'h-csv', salvarCsv))),
    h('div', { class: 'card' }, h('div', { class: 'row sb', style: 'padding-bottom:8px' }, h('h2', { class: 'lbl', style: 'font-weight:500' }, 'Resultados'), h('span', { class: 'cap' }, 'toque para abrir o dia')),
      seg('Filtrar resultados', ['Todos', 'Extras', 'Faltas'], 'flt'),
      lista.length ? h('div', { class: 'list' }, lista.map(linha)) : h('p', { class: 'cap' }, 'Nenhum dia neste filtro.')));
}

/* ---------- perfil ---------- */
function renderPerfil() {
  const cfg = d.config;
  const passo = (id, nome, texto, valor, min, max, delta, salvar) => h('span', { class: 'step' },
    h('button', { class: 'ib', 'aria-label': 'Diminuir ' + nome, id: id + '-', disabled: valor <= min, on: { click: () => mudar(id + '-', () => salvar(Math.max(min, valor - delta))) } }, ic('minus')),
    h('b', { 'aria-live': 'polite' }, texto),
    h('button', { class: 'ib', 'aria-label': 'Aumentar ' + nome, id: id + '+', disabled: valor >= max, on: { click: () => mudar(id + '+', () => salvar(Math.min(max, valor + delta))) } }, ic('plus')));
  const titulo = (i, t, s, id) => h('div', { class: 'row', style: 'gap:10px;padding-bottom:8px' }, selo(ic(i)), h('div', { class: 'col' }, h('h2', { class: 'lbl', style: 'font-weight:700', id, tabindex: id && '-1' }, t), s && h('span', { class: 'cap' }, s)));

  const escala = [...d.escala].sort((a, b) => a.diaSemana - b.diaSemana).map(e => {
    const nome = DIAS[e.diaSemana - 1].split('-')[0], id = 'esc' + e.diaSemana;
    return h('div', { class: 'esc-l' }, h('span', {}, nome),
      // folga=true mantém minutosMin: desligar a folga devolve a meta anterior.
      e.folga ? chip('Folga') : passo(id, nome, fm(e.minutosMin), e.minutosMin, 0, 1440, 30, v => salvarEscala({ ...e, minutosMin: v })),
      h('span', { class: 'cap' }, 'Folga'),
      h('button', { class: 'sw', role: 'switch', 'aria-checked': String(e.folga), 'aria-label': `Folga na ${nome}`, id: id + 'sw', on: { click: () => mudar(id + 'sw', () => salvarEscala({ ...e, folga: !e.folga })) } }));
  });
  const viol = VIOLACOES.map(t => d.violacoes.find(v => v.tipo === t)).map(v =>
    h('div', { class: 'set' }, h('span', {}, ROTULO_VIOLACAO[v.tipo]), passo('vio' + v.tipo, 'limite de ' + ROTULO_VIOLACAO[v.tipo].toLowerCase(), fm(v.limiteMin), v.limiteMin, 0, 1440, 15, x => salvarViolacao({ ...v, limiteMin: x })))); // ativa fica como está (D12)
  const p = periodo(cfg, hoje), atual = `Período atual: ${curta(p.inicio)} – ${curta(p.fim)}`;
  const segBtns = (rot, ops, atualV, onSel, pref) => segmentado(rot, ops, atualV, pref, (v, id) => mudar(id, () => onSel(v)));
  const ciclo = cfg.periodoModo === 'CUSTOM' ? [
    h('div', { class: 'set' }, h('span', {}, 'Começa no dia'), passo('dini', 'dia de início do período', 'dia ' + cfg.diaIni, cfg.diaIni, 1, 31, 1, v => salvarConfig({ ...cfg, diaIni: v }))),
    h('div', { class: 'set' }, h('span', {}, 'Termina no dia'), passo('dfim', 'dia de fim do período', 'dia ' + cfg.diaFim, cfg.diaFim, 1, 31, 1, v => salvarConfig({ ...cfg, diaFim: v }))),
    h('span', { class: 'cap' }, `${atual}. Quando chegar o dia ${cfg.diaIni}, o app muda sozinho para o novo período.`)] : [h('span', { class: 'cap' }, atual)];
  const escuro = cfg.tema === 'SISTEMA' ? sistemaEscuro.matches : cfg.tema === 'ESCURO';

  const erroConta = h('p', { class: 'erro', 'aria-live': 'polite' });
  const conta = h('div', { class: 'card col', style: 'gap:8px' }, titulo('user', 'Conta', email),
    h('button', { class: 'btn soft', on: { click: () => sair(erroConta) } }, 'Sair'),
    h('button', { class: 'btn soft perigo', on: { click: e => confirmarExclusao(e.currentTarget, erroConta) } }, 'Excluir conta'), erroConta);

  trocarFilhos($('#s-perfil'), [h('h1', {}, 'Perfil'),
    h('div', { class: 'card col', style: 'gap:4px' }, titulo('cal', 'Escala semanal', 'Horas mínimas por dia ou folga'), h('div', { class: 'esc' }, escala),
      h('span', { class: 'cap' }, 'Mudanças valem daqui para a frente. Dias já realizados não mudam.')),
    h('div', { class: 'card col', style: 'gap:4px' }, titulo('clock', 'Tolerância', 'Diferença por dia que não conta como extra nem falta'),
      h('div', { class: 'set' }, h('span', {}, 'Ignorar até'), passo('tol', 'tolerância', cfg.toleranciaMin + ' min', cfg.toleranciaMin, 0, 60, 5, v => salvarConfig({ ...cfg, toleranciaMin: v }))),
      h('span', { class: 'cap' }, cfg.toleranciaMin ? `Passou de ${cfg.toleranciaMin} min, a diferença conta inteira. Dias já realizados não mudam.` : 'Sem tolerância: todo minuto conta.')),
    feriadosPerfil(titulo('cal', 'Feriados', 'Contam como folga: sem meta nem falta', 'fer-t')),
    h('div', { class: 'card col', style: 'gap:4px' }, titulo('warn', 'Violações', 'Você é avisado quando uma jornada passar do limite'), viol),
    h('div', { class: 'card col', style: 'gap:12px' }, titulo('hist', 'Período dos cards', 'Define os dados da tela inicial'),
      segBtns('Período dos cards', [['ULTIMOS_30', 'Últimos 30 dias'], ['CUSTOM', 'Personalizado']], cfg.periodoModo, v => salvarConfig({ ...cfg, periodoModo: v }), 'per'), ciclo),
    h('div', { class: 'card col', style: 'gap:12px' }, titulo('tema', 'Tema', 'Aparência do app neste e nos outros aparelhos'), segBtns('Tema', [['CLARO', 'Claro'], ['ESCURO', 'Escuro']], escuro ? 'ESCURO' : 'CLARO', v => salvarConfig({ ...cfg, tema: v }), 'tema'),
      h('span', { class: 'cap', id: 'pal-t' }, 'Paleta'), paletas(cfg)),
    conta]);
}
/** Troca os filhos de [pai] sem tirar do DOM os que continuam: sair do DOM perde foco, cursor e data digitada pela metade. */
function trocarFilhos(pai, novos) {
  [...pai.children].forEach(e => novos.includes(e) || e.remove());
  let ref = pai.firstChild;
  for (const n of novos) if (n === ref) ref = ref.nextSibling; else pai.insertBefore(n, ref);
}
// Os campos e o cartão são sempre os mesmos nós: o Perfil é redesenhado a cada gravação e a cada volta ao app.
const cartaoFeriados = h('div', { class: 'card col', style: 'gap:8px' });
const semFeriado = () => !(ui.fd ?? hoje) || !ui.fn.trim();
const validarFeriado = () => { $('#fer-add').disabled = semFeriado(); };
// Fora da faixa (ano com 5 dígitos, por exemplo) o Android não saberia ler a data.
const ferData = h('input', { type: 'date', id: 'fer-data', min: '1900-01-01', max: '2100-12-31', on: { input: () => { ui.fd = ferData.validity.valid ? ferData.value : ''; validarFeriado(); } } });
const ferNome = h('input', { type: 'text', id: 'fer-nome', placeholder: ' ', maxlength: 60, on: { input: () => { ui.fn = ferNome.value; validarFeriado(); } } });
const camposFeriado = [campo('Data do feriado', 'cal', ferData), campo('Nome do feriado', 'pen', ferNome)];
/** D37: os próximos 5 ou todos (com os passados), o formulário e os nacionais. */
function feriadosPerfil(titulo) {
  const todos = [...d.feriados].sort((a, b) => a.data < b.data ? -1 : 1), proximos = todos.filter(f => f.data >= hoje).slice(0, 5);
  const lista = ui.ft ? todos : proximos, faltam = nacionaisQueFaltam(hoje, d);
  // O botão usado pode sumir ou ficar desabilitado: o foco vai para [alvo] em vez de se perder.
  const agir = (id, fn, alvo = 'fer-t') => mudar(id, fn).then(() => {
    const e = document.getElementById(id);
    if (!e || e.disabled) document.getElementById(alvo)?.focus({ preventScroll: true });
  });
  const linha = (f, i) => {
    const id = 'fer' + f.data, vizinho = lista[i + 1] ?? lista[i - 1];
    const remover = () => agir(id, () => removerFeriado(f.data), vizinho && 'fer' + vizinho.data);
    return h('div', { class: 'set' }, h('span', { class: 'col quebra', style: 'flex:1' }, h('span', {}, f.nome), h('span', { class: 'cap' }, `${dataBr(f.data)} · ${nomeDia(f.data)}`)),
      h('button', { class: 'ib', id, 'aria-label': `Remover ${f.nome}, ${dataBr(f.data)}`, on: { click: remover } }, ic('x')));
  };
  const salvar = () => {
    const data = ui.fd ?? hoje;
    salvarFeriado(data, ui.fn);
    return () => { ui.fn = ''; toast(`Feriado de ${dataBr(data).slice(0, 5)} salvo`); };
  };
  const dataAtual = ui.fd ?? hoje;
  if (dataAtual && ferData.value !== dataAtual) ferData.value = dataAtual; // '' é data pela metade: fica como está no campo
  if (ferNome.value !== ui.fn) ferNome.value = ui.fn;
  trocarFilhos(cartaoFeriados, [
    titulo, ...(lista.length ? lista.map(linha) : [h('span', { class: 'cap' }, 'Nenhum feriado de hoje em diante.')]),
    todos.length > proximos.length && h('button', { class: 'btn soft', id: 'fer-todos', on: { click: () => { ui.ft = !ui.ft; renderPerfil(); $('#fer-todos').focus(); } } }, ui.ft ? 'Ver só os próximos' : `Ver todos (${todos.length})`),
    ...camposFeriado,
    h('button', { class: 'btn', id: 'fer-add', disabled: semFeriado(), on: { click: () => agir('fer-add', salvar) } }, ic('plus'), 'Adicionar feriado'),
    h('button', { class: 'btn soft', id: 'fer-nac', disabled: !faltam.length, on: { click: () => agir('fer-nac', adicionarNacionais) } }, ic('cal'), 'Adicionar nacionais'),
    h('span', { class: 'cap' }, (faltam.length ? '' : `Nacionais já adicionados até 31/12/${anoN(hoje) + 1}. `) + 'Repetir a data troca o nome. Uma data passada muda só aquele dia.'),
  ].filter(Boolean));
  return cartaoFeriados;
}
/** Grupo de rádio (APG): Tab entra na opção marcada, setas movem e escolhem. */
function paletas(cfg) {
  const escolher = v => v !== cfg.paleta && mudar('pal' + v, () => salvarConfig({ ...cfg, paleta: v }));
  return h('div', { class: 'pals', role: 'radiogroup', 'aria-labelledby': 'pal-t' }, PALETAS.map(([v, nome, cores], i) => h('button', {
    role: 'radio', 'aria-checked': String(v === cfg.paleta), tabindex: v === cfg.paleta ? '0' : '-1', id: 'pal' + v, style: cores.map((c, n) => `--c${n + 1}:${c}`).join(';'),
    on: {
      click: () => escolher(v),
      keydown: e => {
        const k = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 }[e.key];
        if (!k) return;
        e.preventDefault();
        const nv = PALETAS[(i + k + PALETAS.length) % PALETAS.length][0];
        document.getElementById('pal' + nv).focus(); escolher(nv);
      },
    },
  }, nome, h('i', { 'aria-hidden': 'true' }))));
}
/** Salva e devolve o foco ao mesmo controle depois do redesenho. */
async function mudar(id, fn) {
  const ok = await rodar(fn), e = document.getElementById(id);
  if (!e) return;
  if (!e.disabled) e.focus();
  if (!ok) return;
  // O redesenho troca os nós: o valor novo entra pelo lado do botão usado e a chave desliza da posição anterior.
  if (e.matches('.sw')) e.classList.add('virou');
  e.parentElement.matches('.step') && $('b', e.parentElement).classList.add(id.endsWith('+') ? 'mais' : 'menos');
}

function confirmarExclusao(from, erroConta) {
  abrirFolha(() => {
    const erro = h('p', { class: 'erro', 'aria-live': 'polite' });
    const btn = h('button', { class: 'btn perigo' }, 'Excluir');
    btn.addEventListener('click', async () => {
      btn.disabled = true; btn.textContent = 'Excluindo conta…';
      const { error } = await sb.rpc('excluir_conta');
      if (error) { btn.disabled = false; btn.textContent = 'Excluir'; erro.textContent = 'Não foi possível excluir a conta. Verifique a conexão e tente de novo.'; erroConta.textContent = ''; return; }
      fecharFolha();
      localStorage.removeItem(chaveLocal(uid)); fila = [];
      await sb.auth.signOut({ scope: 'local' }); // o usuário já não existe no servidor
      $('#l-info').textContent = 'Conta excluída.';
    });
    return [head('Excluir conta?', email), h('p', {}, 'Isso apaga sua conta e todos os seus registros na nuvem e neste navegador. Não dá para desfazer.'), erro,
      h('div', { class: 'acoes' }, h('button', { class: 'btn soft', 'data-close': true, on: { click: fecharFolha } }, 'Cancelar'), btn)];
  }, from);
}

/* ---------- toque (D31) ---------- */
let tecla = null, desde = 0;
function apertar(b, x, y) {
  soltar();
  tecla = b; desde = performance.now();
  b.style.setProperty('--x', x + 'px'); b.style.setProperty('--y', y + 'px');
  b.classList.remove('onda'); void b.offsetWidth; // reinicia a onda em toques seguidos
  b.classList.add('ap', 'onda');
}
// Segura a tecla embaixo por 110 ms: num toque rápido, :active some antes de alguém ver.
function soltar() { const b = tecla; tecla = null; b && setTimeout(() => b !== tecla && b.classList.remove('ap'), Math.max(0, 110 - (performance.now() - desde))); }
document.addEventListener('pointerdown', e => {
  const s = document.documentElement.style; s.setProperty('--vx', e.clientX + 'px'); s.setProperty('--vy', e.clientY + 'px');
  const b = e.target.closest('button'), r = b && b.getBoundingClientRect();
  if (b && !b.disabled) apertar(b, e.clientX - r.left, e.clientY - r.top);
});
document.addEventListener('keydown', e => {
  const b = (e.key === 'Enter' || e.key === ' ') && !e.repeat && e.target.closest('button'), r = b && b.getBoundingClientRect();
  if (b) apertar(b, r.width / 2, r.height / 2);
});
['pointerup', 'pointercancel', 'keyup'].forEach(ev => document.addEventListener(ev, soltar));

/* ---------- abas ---------- */
document.querySelectorAll('.nav button').forEach(b => b.addEventListener('click', () => {
  ui.aba = b.dataset.tab;
  document.querySelectorAll('.screen').forEach(s => s.classList.toggle('on', s.id === 's-' + ui.aba));
  document.querySelectorAll('.nav button').forEach(x => x === b ? x.setAttribute('aria-current', 'page') : x.removeAttribute('aria-current'));
  if (ui.aba === 'hist') renderHist();
  if (ui.aba === 'perfil') renderPerfil();
  window.scrollTo(0, 0);
}));

/* ---------- auth (D23) ---------- */
const TELAS = { // título, texto e desenho do céu (D32)
  login: ['Hora de entrar', 'Use seu e-mail e senha para bater o ponto.', 'relogio'],
  cadastro: ['Crie sua conta', 'Cada caractere da senha acende uma estrela do relógio.', 'relogio'],
  recuperar: ['Esqueceu a senha?', 'Enviamos um link para você criar outra.', 'chave'],
  enviado: ['Verifique seu e-mail', '', 'carta'],
  nova: ['Crie uma nova senha', 'Depois de salvar, você já entra.', 'relogio'],
  espera: ['Quase lá', '', 'relogio'],
};
const FORMS = [['#f-login', 'login'], ['#f-cad', 'cadastro'], ['#f-rec', 'recuperar'], ['#enviado', 'enviado'], ['#f-nova', 'nova'], ['#espera', 'espera']];
const ceu = criarCeu($('#ceu'), semMovimento);
let telaAtual = 'login';
const tela = (qual) => {
  const abrindo = $('#entrada').hidden;
  $('#entrada').hidden = qual === 'app';
  $('#app').hidden = $('#nav').hidden = qual !== 'app';
  if (qual === 'app') return;
  telaAtual = qual;
  if (qual !== 'espera') aplicarVisual('CLARO', 'LIMA'); // acesso é sempre Lima claro; a espera já usa as cores da conta
  const [titulo, sub, forma] = TELAS[qual], folha = $('#folha');
  $('#entrada').dataset.tela = qual;
  $('#ent-t').textContent = titulo; $('#ent-sub').textContent = sub; $('#ent-sub').hidden = !sub;
  for (const [id, q] of FORMS) $(id).hidden = qual !== q;
  document.querySelectorAll('.ver').forEach(b => verSenha(b, false));
  folha.classList.remove('sobe'); void folha.offsetWidth; folha.classList.add('sobe'); // recomeça a entrada dos itens
  const senha = { cadastro: '#c-senha', nova: '#n-senha' }[qual];
  ceu(forma, senha ? Math.min(6, $(senha).value.length) : 6, abrindo ? 1600 : 800);
  if (senha) medirSenha(senha);
};
function verSenha(b, mostrar) {
  b.setAttribute('aria-pressed', String(mostrar));
  $('#' + b.getAttribute('aria-controls')).type = mostrar ? 'text' : 'password';
}
document.querySelectorAll('.ver').forEach(b => b.addEventListener('click', () => verSenha(b, b.getAttribute('aria-pressed') !== 'true')));
/** O mínimo da senha são 6 caracteres, e a constelação tem 6 estrelas: cada caractere acende uma. */
function medirSenha(id) {
  const p = id[1], n = Math.min(6, $(id).value.length);
  $(`#${p}-estrelas`).childNodes.forEach((e, k) => e.classList.toggle('on', k < n));
  $(`#${p}-dica`).textContent = n === 0 ? 'Mínimo de 6 caracteres' : n < 6 ? (n === 5 ? 'Falta 1 caractere' : `Faltam ${6 - n} caracteres`) : 'Senha no tamanho certo';
}
for (const id of ['#c-senha', '#n-senha']) {
  $(id).dataset.dica = id[1] + '-dica'; $(id).setAttribute('aria-describedby', id[1] + '-dica');
  $(`#${id[1]}-estrelas`).append(...Array.from({ length: 6 }, () => ic('estrela', 'f')));
  $(id).addEventListener('input', () => { medirSenha(id); ceu('relogio', Math.min(6, $(id).value.length), 450); });
}
// "Confirmar senha" só fica válido (selo aceso) quando bate com a senha.
['#c-senha', '#c-senha2'].forEach(c => $(c).addEventListener('input', () => $('#c-senha2').setCustomValidity($('#c-senha').value === $('#c-senha2').value ? '' : 'diferente')));
const erroL = $('#l-erro'), infoL = $('#l-info');
/** Mostra [msg] em [erroId] e marca [campos] (dentre [todos]) com aria-invalid; sem msg, limpa tudo. */
function marcarErro(erroId, todos, msg, campos = todos) {
  $('#' + erroId).textContent = msg || '';
  for (const c of todos) {
    const on = !!msg && campos.includes(c);
    for (const [k, v] of [['aria-invalid', 'true'], ['aria-describedby', erroId]]) on ? $(c).setAttribute(k, v) : $(c).removeAttribute(k);
    if (!on && $(c).dataset.dica) $(c).setAttribute('aria-describedby', $(c).dataset.dica);
  }
  const primeiro = msg && todos.find(c => campos.includes(c));
  if (primeiro) $(primeiro).focus();
}
const erroLogin = (msg, campos) => marcarErro('l-erro', ['#l-email', '#l-senha'], msg, campos);
const erroCad = (msg, campos) => marcarErro('c-erro', ['#c-email', '#c-senha', '#c-senha2'], msg, campos);
const erroRec = (msg, campos) => marcarErro('r-erro', ['#r-email'], msg, campos);
const erroNova = (msg, campos) => marcarErro('n-erro', ['#n-senha'], msg, campos);
const limparErros = () => { erroLogin(''); erroCad(''); erroRec(''); erroNova(''); infoL.textContent = ''; };
/** Erro de acesso: sem rede, diz isso em vez de culpar os dados digitados. */
const ouSemRede = (error, msg) => !navigator.onLine || (error.name === 'AuthRetryableFetchError' && !error.status) ? SEM_INTERNET : msg;
const girar = on => $('#entrada').classList.toggle('girando', on); // o relógio corre enquanto a rede responde
async function ocupado(form, fn) {
  const bts = document.querySelectorAll(form + ' button');
  bts.forEach(b => { b.disabled = true; });
  limparErros(); girar(true);
  try { await fn(); } finally { bts.forEach(b => { b.disabled = false; }); if (telaAtual !== 'espera') girar(false); }
}
const CAMPO_EMAIL = { login: '#l-email', cadastro: '#c-email', recuperar: '#r-email' };
function irPara(qual) {
  limparErros();
  $(CAMPO_EMAIL[qual]).value = $(CAMPO_EMAIL[telaAtual] || '#l-email').value.trim();
  if (qual === 'login') $('#c-senha').value = $('#c-senha2').value = '';
  tela(qual);
  $(CAMPO_EMAIL[qual]).focus({ preventScroll: true }); scrollTo(0, 0);
}
/** Tela de confirmação depois de enviar um link por e-mail (cadastro ou redefinição). */
function mostrarEnviado(texto) {
  $('#v-msg').textContent = texto;
  $('#c-senha').value = $('#c-senha2').value = $('#l-senha').value = '';
  tela('enviado');
  $('#ent-t').focus();
}
$('#b-ir-cad').addEventListener('click', () => irPara('cadastro'));
$('#b-esqueci').addEventListener('click', () => irPara('recuperar'));
document.querySelectorAll('.ir-login').forEach(b => b.addEventListener('click', () => irPara('login')));
$('#f-login').addEventListener('submit', e => {
  e.preventDefault();
  const em = $('#l-email').value.trim(), s = $('#l-senha').value;
  if (!em.includes('@') || s.length < 6) return erroLogin('Informe o e-mail e uma senha com pelo menos 6 caracteres.', [!em.includes('@') && '#l-email', s.length < 6 && '#l-senha']);
  ocupado('#f-login', async () => {
    const { error } = await sb.auth.signInWithPassword({ email: em, password: s });
    if (!error) $('#l-senha').value = '';
    if (error) erroLogin(/confirm/i.test(error.message) ? 'Confirme o e-mail pelo link que enviamos antes de entrar.' : ouSemRede(error, 'Não foi possível entrar. Confira o e-mail, a senha e a conexão.'));
  });
});
$('#f-cad').addEventListener('submit', e => {
  e.preventDefault();
  const em = $('#c-email').value.trim(), s = $('#c-senha').value, s2 = $('#c-senha2').value;
  if (!em.includes('@')) return erroCad('Informe um e-mail válido.', ['#c-email']);
  if (s.length < 6) return erroCad('A senha precisa ter pelo menos 6 caracteres.', ['#c-senha']);
  if (s !== s2) return erroCad('As senhas não coincidem.', ['#c-senha2']);
  ocupado('#f-cad', async () => {
    const { data, error } = await sb.auth.signUp({ email: em, password: s, options: { emailRedirectTo: location.origin } });
    if (error) return erroCad(ouSemRede(error, 'Não foi possível criar a conta. Verifique a conexão ou use outro e-mail.'), ['#c-email']);
    $('#l-email').value = em;
    if (!data.session) mostrarEnviado(`Enviamos um link de confirmação para ${em}. Abra o link para ativar a conta e depois entre com seu e-mail e senha.`);
  });
});
$('#f-rec').addEventListener('submit', e => {
  e.preventDefault();
  const em = $('#r-email').value.trim();
  if (!em.includes('@')) return erroRec('Informe um e-mail válido.');
  ocupado('#f-rec', async () => {
    const { error } = await sb.auth.resetPasswordForEmail(em, { redirectTo: location.origin });
    if (error) return erroRec(ouSemRede(error, 'Não foi possível enviar o link. Verifique a conexão e tente de novo.'), []);
    $('#l-email').value = em;
    mostrarEnviado(`Enviamos um link para redefinir a senha para ${em}. Abra o link neste navegador para escolher a nova senha.`);
  });
});
$('#f-nova').addEventListener('submit', e => {
  e.preventDefault();
  const s = $('#n-senha').value;
  if (s.length < 6) return erroNova('A senha precisa ter pelo menos 6 caracteres.');
  ocupado('#f-nova', async () => {
    const { error } = await sb.auth.updateUser({ password: s });
    if (error) return erroNova(ouSemRede(error, 'Não foi possível salvar a nova senha. Abra o link do e-mail de novo.'), []);
    recuperando = false; $('#n-senha').value = '';
    const { data } = await sb.auth.getSession();
    entrou(data.session);
  });
});
async function entrou(s) {
  if (!navigator.locks) { tela('espera'); $('#e-msg').textContent = 'Este navegador é antigo demais para o Horologium. Atualize-o e abra de novo.'; return; }
  if (uid && uid !== s.user.id) saiu(); // outra conta entrou, talvez em outra aba
  const u = uid = s.user.id; email = s.user.email || '';
  tela('espera'); $('#e-msg').textContent = 'Carregando seus dados…'; $('#e-acoes').hidden = true; girar(true);
  const salvo = ler(localStorage, u);
  if (salvo) trocar(salvo);
  await sincronizar(true);
  if (u !== uid || L) return;
  $('#e-msg').textContent = 'Não foi possível baixar seus dados. Verifique a conexão e tente de novo.';
  $('#e-acoes').hidden = false; girar(false);
}
function mostrarApp() {
  tela('app'); girar(false);
  $('#s-home').classList.add('abre'); setTimeout(() => $('#s-home').classList.remove('abre'), 1500); // D31: só na entrada, não a cada redesenho
}
/** Como no Android: só sai com a fila vazia, e apaga a cópia local antes da sessão. */
async function sair(erroEl) {
  const u = uid;
  erroEl.textContent = '';
  const livre = await travar(() => {
    if (ler(localStorage, u)?.fila.length) return false;
    localStorage.removeItem(chaveLocal(u));
    return true;
  });
  if (!livre) { erroEl.textContent = 'Aguarde o envio das alterações antes de sair'; sincronizar(); return; }
  if (!navigator.onLine) localStorage.removeItem(sb.auth.storageKey); // com o token vencido, o signOut tentaria renovar por 30 s
  await sb.auth.signOut({ scope: 'local' });
}
function saiu() {
  fecharFolha();
  // Sessão perdida: a cópia só fica se houver alteração por enviar, para quando a mesma conta voltar.
  const u = uid;
  if (u) travar(() => { if (uid !== u && !ler(localStorage, u)?.fila.length) localStorage.removeItem(chaveLocal(u)); });
  clearTimeout(novaTentativa); semRede = avisado = jaSalva = false;
  uid = null; email = ''; L = null; fila = []; d = null; ui.sel = ui.hd = ui.hm = ui.ha = ui.hi = ui.hf = ui.fd = null; ui.fn = ''; ui.ft = false;
  ['#s-home', '#s-hist', '#s-perfil'].forEach(s => $(s).replaceChildren());
  limparRelatorio();
  $('#l-senha').value = $('#c-senha').value = $('#c-senha2').value = '';
  girar(false); tela('login');
}
$('#b-tentar').addEventListener('click', () => entrou({ user: { id: uid, email } }));
$('#b-sair-e').addEventListener('click', () => sair($('#e-msg')));
document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible' && uid) sincronizar(true); });
const sessaoSalva = () => { try { return JSON.parse(localStorage.getItem(sb.auth.storageKey)); } catch { return null; } };
// Não chamar o cliente dentro do callback (trava o lock do supabase-js): adia com setTimeout.
sb.auth.onAuthStateChange((ev, s) => setTimeout(() => {
  if (ev === 'INITIAL_SESSION' && viaLink) return; // o setSession do link abaixo decide, mesmo com outra conta já salva
  if (ev === 'PASSWORD_RECOVERY' || (recuperando && s)) { recuperando = true; tela('nova'); return $('#n-senha').focus(); }
  if (ev === 'SIGNED_OUT' || (!s && !sessaoSalva())) { if (fila.length) infoL.textContent = SESSAO_EXPIROU; return saiu(); }
  if (!s) return; // token vencido e sem rede: a sessão salva continua valendo
  if (s.user.id !== uid && (ev === 'INITIAL_SESSION' || ev === 'SIGNED_IN')) return entrou(s);
  if (ev === 'TOKEN_REFRESHED') sincronizar();
}, 0));
// Abre pela sessão salva, sem esperar o supabase-js: com o token vencido e sem rede, ele tentaria renovar por 30 s.
if (!viaLink && sessaoSalva()?.user) entrou(sessaoSalva());
const LINK_INVALIDO = 'O link expirou ou é inválido. Peça outro.';
if (retorno.get('error') || retorno.get('error_code')) infoL.textContent = LINK_INVALIDO;
if (viaLink) {
  sb.auth.setSession({ access_token: retorno.get('access_token'), refresh_token: retorno.get('refresh_token') }).then(({ error }) => {
    viaLink = false;
    if (error) { recuperando = false; infoL.textContent = LINK_INVALIDO; saiu(); }
  });
}
navigator.serviceWorker?.register('/sw.js').catch(() => { /* sem service worker, só deixa de abrir sem internet */ });
