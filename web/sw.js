// D40: guarda só os arquivos do app e o supabase-js. Chamadas ao Supabase nunca passam por aqui.
const CACHE = 'horologium';
const ARQUIVOS = ['/', '/app.js', '/calculo.js', '/fila.js', '/ceu.js', '/manifest.webmanifest', '/favicon.svg', '/icone-180.png', '/icone-192.png', '/icone-512.png', '/icone-maskable-512.png'];
// A mesma versão e integridade do index.html (tests/fila.test.mjs confere).
const SUPABASE = 'https://cdn.jsdelivr.net/npm/@supabase/supabase-js@2.119.2/dist/umd/supabase.js';
const INTEGRIDADE = 'sha384-A97u3Qnt9GZHURO9YJZRe7VQgGUeFzcv6I1oIGnUTxQrCxnpQMwR0/G8F2zt9abZ';
const TUDO = [...ARQUIVOS.map(a => location.origin + a), SUPABASE];

// addAll é tudo ou nada: app.js novo nunca fica guardado ao lado de um calculo.js velho.
const baixar = async signal => (await caches.open(CACHE)).addAll(ARQUIVOS.map(a => new Request(a, { cache: 'no-cache', signal })));

self.addEventListener('install', e => e.waitUntil((async () => {
  const c = await caches.open(CACHE);
  await c.add(new Request(SUPABASE, { integrity: INTEGRIDADE }));
  await baixar();
  await self.skipWaiting();
})()));
self.addEventListener('activate', e => e.waitUntil((async () => {
  const c = await caches.open(CACHE);
  for (const r of await c.keys()) if (!TUDO.includes(r.url)) await c.delete(r);
})()));

/** O arquivo guardado. Sem o max-age original: com ele, a aba reusaria da memória um app.js antigo sem perguntar aqui. */
async function guardado(url) {
  const r = await caches.match(url);
  if (!r || url === SUPABASE) return r;
  const headers = new Headers(r.headers);
  headers.set('cache-control', 'no-store');
  return new Response(r.body, { headers });
}
/** Abrir a página busca a versão nova inteira na rede; sem rede em 5 s, fica a guardada inteira. */
async function abrir(req) {
  try {
    await baixar(AbortSignal.timeout(5000));
  } catch (e) {
    if (e.name === 'QuotaExceededError') await caches.delete(CACHE); // sem espaço para a versão nova: usa a rede, não a antiga
  }
  return await guardado('/') ?? fetch(req);
}
self.addEventListener('fetch', e => {
  const u = new URL(e.request.url);
  if (e.request.mode === 'navigate') { if (u.origin === location.origin && u.pathname === '/') e.respondWith(abrir(e.request)); return; }
  // Os outros arquivos saem do conjunto que a abertura acabou de atualizar.
  if (TUDO.includes(u.href)) e.respondWith(guardado(u.href).then(r => r ?? fetch(e.request)));
});
