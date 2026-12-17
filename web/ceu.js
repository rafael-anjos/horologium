// D32: céu das telas de acesso. As mesmas 6 estrelas da constelação do Relógio viram relógio, chave ou carta.
// Pontos num quadro de 100×100; a estrela 0 é a principal. Espelhado em ui/login/Ceu.kt.
export const FORMAS = {
  relogio: { p: [[50, 14], [50, 50], [45.4, 55], [40, 57.6], [32.8, 58.3], [27.5, 63]], aro: [50, 50, 36] },
  chave: { p: [[62.7, 82.5], [72.6, 72.6], [62.7, 62.7], [54.9, 70.5], [62.7, 62.7], [46.5, 46.5]], aro: [35.9, 35.9, 15] },
  carta: { p: [[50, 55], [78, 34], [78, 68], [22, 68], [22, 34], [50, 55]], aro: [50, 50, 42] },
};
const meio = (a, b, t) => a + (b - a) * t;
const entre = (a, b, t) => a.map((v, i) => meio(v, b[i], t));

/** Pontos da linha com [n] estrelas acesas; a fração avança até a próxima. */
export function trilha(p, n) {
  const k = Math.min(Math.floor(n), p.length), r = p.slice(0, k);
  if (k && k < p.length && n > k) r.push(entre(p[k - 1], p[k], n - k));
  return r;
}

const ESTRELA = 'M0-1Q.16-.16 1 0Q.16.16 0 1Q-.16.16-1 0Q-.16-.16 0-1Z';

/** Monta o desenho em [svg] e devolve mostrar(forma, acesas, ms), que anima do estado atual até o pedido. */
export function criarCeu(svg, semMovimento) {
  const el = (tag, pai, attrs) => {
    const e = document.createElementNS('http://www.w3.org/2000/svg', tag);
    for (const [k, v] of Object.entries(attrs)) e.setAttribute(k, v);
    pai.append(e);
    return e;
  };
  const fundo = el('g', svg, { class: 'fundo' });
  for (let k = 0; k < 90; k++) { // ângulo áureo: espalha sem sorteio e sem formar linhas
    const a = k * 2.39996, r = 44 + k * 2.2;
    el('circle', fundo, { cx: 50 + r * Math.cos(a), cy: 50 + r * Math.sin(a), r: .35 + (k * 7 % 5) * .13, opacity: .25 + (k * 3 % 4) * .15 });
  }
  const fig = el('g', svg, { class: 'fig' });
  const aroF = el('circle', fig, { class: 'aro f' }), aro = el('circle', fig, { class: 'aro', pathLength: 1, 'stroke-dasharray': '1 1' });
  const linhaF = el('path', fig, { class: 'linha f' });
  const apagadas = FORMAS.relogio.p.map(() => el('circle', fig, { class: 'apagada', r: 1.3 }));
  const principal = el('path', fig, { class: 'acesa principal', d: ESTRELA }); // antes da linha: o contorno dela corta só o aro
  const linha = el('path', fig, { class: 'linha' });
  const acesas = FORMAS.relogio.p.map((_, k) => k ? el('path', fig, { class: 'acesa', d: ESTRELA }) : principal);

  const caminho = pts => pts.length > 1 ? 'M' + pts.map(q => q.map(v => v.toFixed(2)).join(' ')).join('L') : 'M0 0';
  let atual = { ...FORMAS.relogio, n: 0 }, quadro;
  function pintar({ p, aro: [cx, cy, r], n }) {
    for (const a of [aroF, aro]) { a.setAttribute('cx', cx); a.setAttribute('cy', cy); a.setAttribute('r', r); a.setAttribute('transform', `rotate(-90 ${cx} ${cy})`); }
    aro.setAttribute('stroke-dashoffset', 1 - n / p.length);
    linhaF.setAttribute('d', caminho(p));
    linha.setAttribute('d', caminho(trilha(p, n)));
    p.forEach(([x, y], k) => {
      apagadas[k].setAttribute('cx', x); apagadas[k].setAttribute('cy', y);
      const brilho = Math.max(0, Math.min(1, n - k)), salto = Math.sin(brilho * Math.PI) * .6; // passa do tamanho e volta
      acesas[k].setAttribute('transform', `translate(${x} ${y}) scale(${(k ? 4.6 : 13) * (brilho + salto)})`);
    });
  }
  pintar(atual);
  return (forma, n, ms) => {
    const de = atual, para = { ...FORMAS[forma], n }, t0 = performance.now();
    cancelAnimationFrame(quadro);
    const passo = agora => {
      const x = semMovimento.matches ? 1 : Math.max(0, Math.min(1, (agora - t0) / ms)), t = x < .5 ? 4 * x ** 3 : 1 - (2 - 2 * x) ** 3 / 2;
      atual = { p: de.p.map((q, i) => entre(q, para.p[i], t)), aro: entre(de.aro, para.aro, t), n: meio(de.n, para.n, t) };
      pintar(atual);
      if (x < 1) quadro = requestAnimationFrame(passo);
    };
    passo(t0);
  };
}
