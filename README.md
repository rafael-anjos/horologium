# Horologium

App Android pessoal de controle de ponto. Você registra início, saída para almoço, retorno e fim, e o app calcula horas extras, faltas, saldo e violações (almoço longo/curto, extra acima do limite). Os dados ficam no aparelho e, se você entrar com uma conta, têm backup no Supabase para restaurar depois de reinstalar.

Design: `docs/design.md` · Protótipo aprovado: `docs/prototype.html` · Backlog e decisões: `docs/backlog.md`

## Stack
- Kotlin + Jetpack Compose (Material 3), minSdk 26, target/compileSdk 35
- Room (SQLite) como fonte de verdade; nada calculado é gravado
- Supabase (Postgres + Auth + RLS) via supabase-kt; sem API própria
- WorkManager para enviar a fila de alterações
- Testes: JUnit + Robolectric (Android), node:test + PGlite (SQL, sem Docker)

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
supabase/tests/rls.test.mjs         isolamento entre usuários (PGlite)
```

## Compilar e testar
Requisitos: JDK 17+ (testado com 21), Android SDK com `platforms;android-35` e `build-tools;35.0.0`, Node 22.

Crie `local.properties` na raiz (não vai para o git):
```
sdk.dir=C\:\\Users\\<você>\\AppData\\Local\\Android\\Sdk
```

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug   # testes + APK em app\build\outputs\apk\debug\
.\gradlew.bat lintDebug                         # opcional
npm --prefix supabase ci
npm --prefix supabase test                      # migration + RLS no PGlite
```
Instalar num aparelho: `adb install app\build\outputs\apk\debug\app-debug.apk`.

Sem as chaves do Supabase o app funciona 100% offline.

## Ligar a um projeto Supabase
1. Crie um projeto em supabase.com.
2. Aplique as migrations em ordem: cole `supabase/migrations/0001_init.sql` e depois `supabase/migrations/0002_excluir_conta.sql` no SQL Editor e execute (ou `npx supabase db push` com a CLI ligada ao projeto). Em seguida rode `select has_table_privilege('postgres','auth.users','delete');`: precisa retornar `true`, senão "Excluir conta" falha.
3. Em Project Settings → API copie a URL e a **anon key** (nunca a service_role) para o `local.properties`:
   ```
   SUPABASE_URL=https://<ref>.supabase.co
   SUPABASE_ANON_KEY=<anon key>
   ```
4. Recompile (`.\gradlew.bat assembleDebug`) e instale.
5. Em Authentication → Providers, deixe Email habilitado. Com "Confirm email" ligado, a conta criada só entra depois de confirmar o e-mail.
6. **Teste manual de isolamento (obrigatório antes de usar de verdade):**
   - Entre com a conta A, registre batidas e espere sincronizar (confira as linhas no Table Editor).
   - Entre com a conta B **em outro aparelho ou após reinstalar** e confirme que nada de A aparece.
   - No SQL Editor, confirme que todas as linhas de A têm `user_id` de A.
   - Reinstale o app, entre com A e confirme que os dados voltam.

## Limitações conhecidas
- Um único aparelho por conta; sem resolução de conflitos.
- Sair mantém os dados locais; se outra conta entrar no mesmo aparelho, esses dados sobem para ela.
- Girar a tela durante o login cancela e desloga (sem perda de dados); basta entrar de novo.
- Jornada que cruza a meia-noite só pode ser registrada por lançamento retroativo.
- Aviso de jornada sem finalizar aparece na inbox ao abrir o app (sem notificação push).
- Limites de violação não têm liga/desliga na UI (todos ativos).
- Sessão do Supabase guardada em SharedPreferences sem criptografia (backup do Android desativado).
- Sem migrações Room ainda (versão 1): qualquer mudança de schema precisa de `Migration`, nunca destrutiva.

## Pendências
- Testar contra um Supabase real (os testes de RLS rodam num stub em PGlite).
- Testar em aparelho/emulador (a UI foi verificada por Robolectric e leitura de código).
- Confirmar a licença das fontes Cabinet Grotesk e Clash Display (Fontshare) para distribuição.
- Publicação na Play Store: ícone do app, build release assinado + R8, data extraction rules, política de privacidade e exclusão de conta.
