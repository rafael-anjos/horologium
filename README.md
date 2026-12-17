# Horologium

App pessoal de controle de ponto, para Android e web. Você registra início, saída para almoço, retorno e fim, e o app calcula horas extras, faltas, saldo e violações (almoço longo/curto, extra acima do limite). É preciso entrar com uma conta. No Android os dados ficam no aparelho (funciona offline) e sincronizam com o Supabase; a versão web (https://horologium-prototipo.pages.dev) lê e grava direto no Supabase.

Design: `docs/design.md` · Protótipo aprovado: `docs/prototype.html` · Backlog e decisões: `docs/backlog.md`

## Stack
- Kotlin + Jetpack Compose (Material 3), minSdk 26, target/compileSdk 36
- Web: HTML + JS sem build (`web/`), supabase-js por CDN, publicada no Cloudflare Pages
- Room (SQLite) como fonte de verdade; nada calculado é gravado
- Supabase (Postgres + Auth + RLS) via supabase-kt; sem API própria
- WorkManager para enviar a fila de alterações
- Testes: JUnit + Robolectric (Android), node:test + PGlite (SQL, sem Docker), node:test (cálculo da web)

## Estrutura
```
app/src/main/java/com/horologium/app/
  domain/    motor de cálculo puro (Modelos.kt, Calculo.kt)
  data/      Room: entidades, DAO, AppDatabase (seed dos padrões), HorologiumRepository
  sync/      fila → Supabase (Sync.kt, Nuvem.kt, SyncWorker.kt)
  ui/        App.kt, HorologiumViewModel.kt, Componentes.kt, Formato.kt
    theme/ home/ history/ profile/ sheets/ login/
app/src/test/  testes unitários e de UI (Robolectric)
supabase/migrations/0001_init.sql   tabelas, CHECKs, RLS
supabase/migrations/0002_excluir_conta.sql  RPC de exclusão de conta
supabase/migrations/0003 e 0004     paletas
supabase/migrations/0005_escala_anterior_tolerancia.sql  histórico da escala e tolerância
supabase/tests/                     RLS e exclusão (PGlite)
web/index.html, app.js, calculo.js, ceu.js  app web (calculo.js = port de Calculo.kt; ceu.js = constelação do acesso)
web/tests/                          testes do cálculo e da constelação (node:test)
```

## Compilar e testar
Requisitos: JDK 17+ (testado com 21), Android SDK com `platforms;android-36` e `build-tools;35.0.0`, Node 22.

Crie `local.properties` na raiz (não vai para o git):
```
sdk.dir=C\:\\Users\\<você>\\AppData\\Local\\Android\\Sdk
```

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug   # testes + APK em app\build\outputs\apk\debug\
.\gradlew.bat lintDebug                         # opcional
npm --prefix supabase ci
npm --prefix supabase test                      # migration + RLS no PGlite
npm --prefix web run test:tz                    # cálculo da web em UTC, São Paulo e Tóquio
```
Instalar num aparelho: `adb install app\build\outputs\apk\debug\app-debug.apk`.

Sem as chaves do Supabase o app abre direto, sem login: isso serve só para debug e testes. Um build de release sem chaves fecha ao abrir.

## Ligar a um projeto Supabase
1. Crie um projeto em supabase.com.
2. Aplique as migrations em ordem: cole os arquivos de `supabase/migrations/`, de `0001` a `0005`, no SQL Editor e execute (ou `npx supabase db push` com a CLI ligada ao projeto). Em seguida rode `select has_table_privilege('postgres','auth.users','delete');`: precisa retornar `true`, senão "Excluir conta" falha.
3. Em Project Settings → API copie a URL e a **anon key** (nunca a service_role) para o `local.properties`:
   ```
   SUPABASE_URL=https://<ref>.supabase.co
   SUPABASE_ANON_KEY=<anon key>
   ```
4. Recompile (`.\gradlew.bat assembleDebug`) e instale.
5. Em Authentication → Providers, deixe Email habilitado. Com "Confirm email" ligado, a conta criada só entra depois de confirmar o e-mail.
6. **Teste manual de isolamento (obrigatório antes de usar de verdade):**
   - Entre com a conta A, registre batidas e espere sincronizar (confira as linhas no Table Editor).
   - Saia (Perfil → Conta → Sair), entre com a conta B no mesmo aparelho e confirme que nada de A aparece.
   - No SQL Editor, confirme que todas as linhas de A têm `user_id` de A.
   - Reinstale o app, entre com A e confirme que os dados voltam.

## Limitações conhecidas
- O Android só puxa as mudanças feitas na web quando a sincronização roda (ao abrir o app e depois de cada alteração); não há tempo real. Em conflito, a alteração pendente do aparelho vence; fora isso, a nuvem vence.
- Numa instalação antiga, de antes do login obrigatório, os registros locais sobem para a primeira conta que entrar.
- Sair e Excluir conta apagam os dados do aparelho. Sair só é liberado depois que todas as alterações foram enviadas.
- Se a sessão de uma conta cair sem Sair (por exemplo, conta excluída pela web) e outra conta entrar no mesmo aparelho, os dados da conta anterior são apagados, inclusive alterações que não chegaram a ser enviadas.
- A versão web só funciona com internet: se uma gravação falhar, nada muda na tela e aparece um aviso. A sessão fica guardada no navegador (localStorage).
- A web é servida por um worker do Cloudflare Pages que lê os arquivos de `web/` da branch `master` no GitHub; um push leva até 5 minutos para aparecer.
- Girar a tela durante o login cancela e desloga (sem perda de dados); basta entrar de novo.
- Jornada que cruza a meia-noite só pode ser registrada por lançamento retroativo.
- Aviso de jornada sem finalizar aparece na inbox ao abrir o app (sem notificação push).
- Limites de violação não têm liga/desliga na UI (todos ativos).
- Sessão do Supabase guardada em SharedPreferences sem criptografia (backup do Android desativado).
- Sem migrações Room ainda (versão 1): qualquer mudança de schema precisa de `Migration`, nunca destrutiva.

## Pendências
- Roteiro manual ponta a ponta com o Supabase real: criar conta, confirmar e-mail, redefinir senha, isolamento entre duas contas, Android e web na mesma conta.
- Testar em aparelho/emulador (a UI foi verificada por Robolectric e leitura de código).
- Confirmar a licença das fontes Cabinet Grotesk e Clash Display (Fontshare) para distribuição.
- Publicação na Play Store: build release assinado + R8 (ver `docs/deploy.md`).
