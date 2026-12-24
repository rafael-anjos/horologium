# Plano de deploy: Horologium

Objetivo: publicar o app na Play Store com o backup no Supabase funcionando. As fases seguem a ordem em que precisam ser feitas. Um item marcado como **[bloqueia]** impede a publicação.

Estado atual: Android com login obrigatório e sincronização nos dois sentidos com a web; app web publicado. Contagem de testes no README. Rodou em celular virtual com Android 14 e servidor local; falta o aparelho de verdade e o teste de ponta a ponta com o Supabase real (roteiro manual pendente).

Código em https://github.com/rafael-anjos/horologium. O app web (`web/`) está em https://horologium-prototipo.pages.dev: um `_worker.js` no Cloudflare Pages serve os arquivos de `web/` na `master` listados abaixo, pelo raw do GitHub (qualquer outro caminho dá 404), então cada push o atualiza em até 5 min. **Arquivo novo em `web/` precisa entrar no `MAPA` do worker antes do push**; sem isso dá 404 e o app não abre. O protótipo com dados fake (`docs/prototype.html`) fica só no repositório como referência. Não há backend no Workers: o app fala direto com o Supabase, protegido por RLS.

Supabase: projeto `horologium-sp` (`nrtrqjkijdvcackeetto`), região **sa-east-1 (São Paulo)**, com `0001` a `0005` e `0007` aplicadas (falta a `0006`, ver a ordem abaixo). Conferido: `has_table_privilege('postgres','auth.users','delete') = true`, RLS e a policy `dono` nas 6 tabelas, anon sem acesso (REST devolve 401) e sem EXECUTE em `excluir_conta`. O aviso do advisor sobre `rls_auto_enable` é do próprio Supabase (event trigger) e pode ser ignorado. O projeto antigo `horologium` (`sigsijflnvynmpgbddhg`, Oregon) deve ser excluído no painel. Faltam os itens 3 (Auth/SMTP) e 5 (teste com 2 contas) da Fase 1.

### Arquivos que o worker do Pages precisa servir
| Caminho | Content-Type |
|---|---|
| `/` (`index.html`) | `text/html; charset=utf-8` |
| `/app.js`, `/calculo.js`, `/ceu.js` | `text/javascript; charset=utf-8` |
| `/fila.js` (novo) | `text/javascript; charset=utf-8` |
| `/sw.js` (novo) | `text/javascript; charset=utf-8` |
| `/manifest.webmanifest` (novo) | `application/manifest+json` |
| `/favicon.svg` | `image/svg+xml` |
| `/icone-180.png` | `image/png` |
| `/icone-192.png`, `/icone-512.png`, `/icone-maskable-512.png` (novos) | `image/png` |

- **Ordem para publicar as cinco melhorias:**
  1. Aplicar `0006_feriado.sql` (a `0007` já está em produção desde 2026-12-23; `supabase db push` pode recusar a ordem, então aplicar só a 0006) e conferir RLS e grants. Sem a tabela `feriado`, a web nova não abre a conta e o Android novo não recebe dados.
  2. Enviar o commit ao GitHub em outra branch e publicar o worker com o `MAPA` completo e o `RAW` apontando para o SHA desse commit: todos os arquivos trocam juntos, sem misturar versões.
  3. Conferir o site e só então enviar para a `master`.
  4. Passados 5 minutos, publicar o worker de novo com o `RAW` na `master`.
  5. Instalar o APK novo.
- Os seis novos entram no `MAPA` **antes** do push na `master`. Sem `fila.js` o app não abre; se faltar qualquer outro, o service worker não instala e a web só deixa de abrir sem internet.
- `sw.js` precisa ficar na raiz, com o tipo certo. Se o worker mandar o cabeçalho `Content-Security-Policy`, o do `sw.js` tem de liberar em `connect-src` o próprio site e `https://cdn.jsdelivr.net`.
- Cada abertura da página confere os arquivos na rede, menos os ícones, e troca o conjunto guardado inteiro, ou nenhum (`sw.js`). Se o worker guarda cada arquivo por até 5 minutos em separado, ele ainda pode entregar `app.js` novo com `calculo.js` antigo logo depois de um push, como já acontecia; passados os 5 minutos, a próxima abertura com internet corrige.
- Arquivo novo em `web/` também entra na lista do `sw.js`; trocar a versão do supabase-js muda `index.html` e `sw.js`. `tests/fila.test.mjs` falha se um dos dois for esquecido.

### Para fazer no painel do Supabase (`nrtrqjkijdvcackeetto`)
1. Authentication → Providers → Email: habilitado, com "Confirm email" ligado.
2. Authentication → URL Configuration: Site URL = `https://horologium-prototipo.pages.dev`; Redirect URLs = `https://horologium-prototipo.pages.dev/**`. Sem isso, os links de confirmação e de redefinição de senha (do Android e da web) não abrem o app web.
3. Authentication → SMTP: SMTP próprio (Resend, SES…). O padrão do Supabase manda poucos e-mails por hora, e confirmação e redefinição de senha agora são obrigatórias para usar o app.
4. (Opcional) Authentication → Email Templates em pt-BR, mantendo o `{{ .ConfirmationURL }}`.
5. Apagar o projeto antigo `horologium` (`sigsijflnvynmpgbddhg`, Oregon).

## Fase 1: Supabase de produção
1. **[bloqueia]** Criar o projeto de produção. Se quiser, crie também um de teste/staging.
2. **[bloqueia]** Aplicar `supabase/migrations/0001_init.sql`, pelo SQL Editor ou com `npx supabase db push`.
3. **[bloqueia]** Configurar o Auth:
   - Deixar Email habilitado e "Confirm email" ligado.
   - Configurar um SMTP próprio (Resend, SES etc.). O SMTP padrão do Supabase tem limite baixo de envio e não serve para produção.
   - Definir Site URL e Redirect URLs. Sem isso, o link de confirmação do e-mail cai numa página vazia. Uma página estática simples de "e-mail confirmado" resolve.
4. Conferir que o "Max Rows" do PostgREST continua ≥ 1000. A restauração pagina e funciona com qualquer valor, mas valores menores geram mais requisições.
5. **[bloqueia]** Fazer o teste manual de isolamento com 2 contas e de restauração após reinstalar (README, passo 6), usando o APK de debug apontado para o projeto.
6. **[bloqueia]** Aplicar `0002_excluir_conta.sql` e conferir que `select has_table_privilege('postgres','auth.users','delete');` retorna `true`. Se retornar `false`, a migration não funciona nesse projeto. Nesse caso, troque a função por uma Edge Function que use a service_role e chame `auth.admin.deleteUser`; a service_role fica só no servidor, nunca no app. Depois, teste "Excluir conta" de ponta a ponta.
7. Escolher a região do projeto. São Paulo (sa-east-1) evita a transferência internacional de dados prevista na LGPD.

> Fase 2, já feito na branch `fase2-play-store`: exclusão de conta (app + `0002`), ícone adaptativo, `dataExtractionRules` e os rascunhos `docs/privacidade.md` e `docs/exclusao-de-conta.md`. Pendentes: targetSdk 36, que precisa da sua autorização para baixar o SDK, e licença das fontes, que é decisão sua.

## Fase 2: Itens exigidos pela Play Store que faltam no app
1. **[bloqueia] Exclusão de conta.** A Play exige que o usuário consiga excluir a conta pelo app e também por um link na web.
   - No backend: uma migration `0002` com uma função `security definer` que apaga `auth.users` onde `id = auth.uid()`. O `on delete cascade` já remove os dados.
   - No app: um botão "Excluir conta" no ContaCard, com confirmação.
   - Na web: uma página que explica como pedir a exclusão.
   - Passa pelo ciclo dev → revisor → testador → gerente.
2. **[bloqueia] Política de privacidade.** Precisa estar numa URL pública e dizer quais dados são coletados (e-mail e registros de ponto), onde ficam (Supabase) e como pedir a exclusão.
3. **[bloqueia] Ícone do app.** Criar um adaptive icon em `res/mipmap-*`, com foreground e background. Hoje o lint avisa que ele não existe.
4. **[feito] targetSdk.** compileSdk/targetSdk = 36, Robolectric 4.16 (único upgrade necessário; AGP 8.10.1 aceita o 36). Sem `screenOrientation`/`resizeableActivity` no manifest, app já edge-to-edge (`enableEdgeToEdge`), BackHandler de login/sheets cobertos por testes. `clean testDebugUnitTest assembleDebug lintDebug` verde (107 testes); lint só aponta versões novas de libs. Texto original: A Play exige que apps novos usem o targetSdk do Android mais recente, no prazo que ela define. Conferir na Play Console a exigência vigente. Se for 36, instalar `platforms;android-36` e subir compileSdk/targetSdk para 36. Isso libera também libs AndroidX mais novas (hoje estão travadas para o 35, ver D7). Depois, rodar a suíte e revisar edge-to-edge e back predictivo.
5. **[feito] Licença das fontes.** Cabinet Grotesk e Clash Display trocadas pela Manrope (SIL OFL 1.1, livre para embutir em app e web; ver `docs/visual.md`, D26).
6. Adicionar `dataExtractionRules` no manifest, excluindo tudo. Isso combina com `allowBackup=false` e tira o aviso do lint.

## Fase 3: Build de release
1. **[bloqueia]** Gerar a chave de upload com `keytool -genkeypair ... -keystore upload.keystore` e guardar fora do repositório. `*.keystore` e `keystore.properties` já estão no `.gitignore`. Na Play Console, usar o Play App Signing: o Google guarda a chave de assinatura e você só guarda a de upload.
2. **[bloqueia]** Configurar `signingConfigs.release` no `app/build.gradle.kts`, lendo de `keystore.properties`.
3. **[bloqueia]** Ligar o R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) e escrever as regras de keep para kotlinx-serialization, Ktor e supabase-kt. Validar com a skill `android-skills:r8-analyzer`.
4. Colocar as chaves de produção do Supabase só no `local.properties` da máquina de build ou como variável de CI, nunca no repositório. Usar só a anon key.
5. Gerar o AAB com `.\gradlew.bat bundleRelease`. A cada envio, incrementar `versionCode` (hoje 1) e `versionName` (hoje 0.1.0).
6. **[bloqueia]** Instalar o build de release num aparelho real (pode ser via `bundletool`) e percorrer o fluxo completo:
   - bater ponto, corrigir batida, abono e avisos;
   - tema escuro e TalkBack;
   - login, logout e restauração;
   - uso sem rede, com sincronização quando a rede voltar.

   É aqui que o R8 costuma quebrar a serialização.

## Fase 4: Play Console
1. **[bloqueia]** Criar a conta de desenvolvedor, com taxa única e verificação de identidade.
2. **[bloqueia]** Preencher a ficha do app: nome, descrição curta e longa, ícone 512 px, gráfico de destaque e screenshots do celular.
3. **[bloqueia]** Preencher os questionários da Play Console:
   - Segurança dos dados: e-mail e dados do app, criptografados em trânsito, com exclusão disponível.
   - Classificação de conteúdo.
   - Público-alvo.
   - Anúncios: não.
   - URL da política de privacidade.
   - Declaração de FOREGROUND_SERVICE, se a Console pedir, porque o WorkManager traz essa permissão.
4. Teste interno: enviar o AAB e instalar pela Play nos seus aparelhos.
5. **[bloqueia, para conta pessoal nova]** Teste fechado: a Play exige um período mínimo com um número mínimo de testadores antes de liberar a produção. Hoje são cerca de 12 testadores por 14 dias. Conferir os números na Console, porque a regra muda.
6. Produção: publicar com lançamento gradual (por exemplo 20% → 100%).

## Fase 5: Depois do lançamento (recomendado)
- Monitorar falhas no Android vitals da Play Console. Adicionar Crashlytics só se o vitals não bastar.
- Daqui em diante, toda mudança de schema precisa de uma `Migration` no Room e de uma migration numerada no Supabase. Nunca usar `fallbackToDestructiveMigration`.
- Quem ainda não tiver login deve receber um aviso para fazer backup.

## Ordem sugerida e o que dá para fazer em paralelo
- Fase 1 e os itens 1, 2, 3 e 5 da Fase 2 podem começar juntos.
- A Fase 3 depende da Fase 2: precisa do ícone e do targetSdk.
- A Fase 4, itens 1 e 2, pode começar quando você quiser. Os itens 4 a 6 dependem da Fase 3.

## Decisões que são suas
- Nome final e conta de desenvolvedor: pessoal ou organização. Conta de organização não tem a exigência do teste fechado.
- Provedor de SMTP e domínio para a política de privacidade e a página de exclusão.
