# Horologium

Controle de ponto pessoal, para Android e web. Você registra início, almoço, retorno e fim, e o app calcula horas extras, faltas, saldo e violações (almoço longo ou curto, extra acima do limite).

![Telas do Horologium com dados de exemplo: início, histórico e tema escuro](docs/telas.png)

**No ar:** https://horologium-prototipo.pages.dev (precisa de conta)

## O que faz
- Um botão acompanha o dia: iniciar, intervalo, retorno, finalizar.
- Turno que passa da meia-noite conta no dia em que começou.
- Escala por dia da semana, tolerância e limites configuráveis. Mudar a escala não altera dias já trabalhados.
- Feriados: os nacionais num toque, mais os que você cadastrar. Contam como folga.
- Abono com motivo, correção de horário e lançamento retroativo.
- Histórico por dia, mês, ano ou período, com exportação em PDF e planilha (CSV).
- No Android, lembretes opcionais: hora de iniciar, de voltar do intervalo e meta do dia completa.
- Seis paletas, cada uma no claro e no escuro.
- Funciona sem internet no Android e na web: os dados ficam no aparelho e sincronizam com o Supabase quando a conexão volta. A web pode ser instalada como app.

## Decisões técnicas
- **Nada calculado é gravado.** O banco guarda só as batidas; saldo, falta e violação saem de um motor de cálculo puro.
- **Mesmas regras em Kotlin e JavaScript**, com testes espelhados.
- **Sem API própria.** O isolamento entre contas fica no Postgres (Row Level Security) e tem teste automático.
- **405 testes:** 267 no Android, 99 na web e 39 no banco.

Mais: [design](docs/design.md), [visual](docs/visual.md), [decisões e backlog](docs/backlog.md), [publicação](docs/deploy.md), [privacidade](docs/privacidade.md).

## Stack
- Kotlin + Jetpack Compose (Material 3), minSdk 26, target/compileSdk 36
- Web: HTML + JS sem build (`web/`), supabase-js por CDN, publicada no Cloudflare Pages
- Room (SQLite) como fonte de verdade; nada calculado é gravado
- Supabase (Postgres + Auth + RLS) via supabase-kt; sem API própria
- WorkManager para enviar a fila de alterações
- Testes: JUnit + Robolectric (Android), node:test + PGlite (SQL, sem Docker), node:test (cálculo e fila da web)

## Estrutura
```
app/src/main/java/com/horologium/app/
  domain/    motor de cálculo puro (Modelos.kt, Calculo.kt, Lembretes.kt)
  data/      Room: entidades, DAO, AppDatabase (seed dos padrões), HorologiumRepository
  sync/      fila → Supabase (Sync.kt, Nuvem.kt, SyncWorker.kt)
  lembretes/ alarme e notificação dos lembretes (Lembretes.kt)
  ui/        App.kt, HorologiumViewModel.kt, Componentes.kt, Formato.kt
    theme/ home/ history/ profile/ sheets/ login/
app/src/test/  testes unitários e de UI (Robolectric)
supabase/migrations/0001_init.sql   tabelas, CHECKs, RLS
supabase/migrations/0002_excluir_conta.sql  RPC de exclusão de conta
supabase/migrations/0003 e 0004     paletas
supabase/migrations/0005_escala_anterior_tolerancia.sql  histórico da escala e tolerância
supabase/migrations/0006_feriado.sql  feriados
supabase/tests/                     RLS e exclusão (PGlite)
web/index.html, app.js, calculo.js, fila.js, ceu.js  app web (calculo.js = port de Calculo.kt; fila.js = fila e mescla do Sync.kt; ceu.js = constelação do acesso)
web/sw.js, manifest.webmanifest     abrir sem internet e instalar
web/tests/                          testes do cálculo, da fila e da constelação (node:test)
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
npm --prefix web run test:tz                    # cálculo e fila da web em UTC, São Paulo e Tóquio
```
Instalar num aparelho: `adb install app\build\outputs\apk\debug\app-debug.apk`.

Sem as chaves do Supabase o app abre direto, sem login: isso serve só para debug e testes. Um build de release sem chaves fecha ao abrir.

## Ligar a um projeto Supabase
1. Crie um projeto em supabase.com.
2. Aplique as migrations em ordem: cole os arquivos de `supabase/migrations/`, de `0001` a `0007`, no SQL Editor e execute (ou `npx supabase db push` com a CLI ligada ao projeto). Em seguida rode `select has_table_privilege('postgres','auth.users','delete');`: precisa retornar `true`, senão "Excluir conta" falha.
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
- Na web, a sessão, a cópia dos registros e as alterações por enviar ficam no navegador (localStorage), sem criptografia. Limpar os dados do site apaga o que ainda não foi enviado; o Safari faz isso sozinho após 7 dias sem uso, se o app não estiver instalado na tela de início.
- A web exige navegador de 2022 ou mais novo (no iPhone e no Mac, Safari 15.4).
- Na web, o primeiro acesso, entrar, criar conta, redefinir a senha e excluir a conta exigem internet.
- Se o servidor recusar de vez uma alteração, ela e as seguintes ficam guardadas no aparelho e o app não deixa Sair (Android e web).
- A web é servida por um worker do Cloudflare Pages que lê os arquivos de `web/` da branch `master` no GitHub; um push leva até 5 minutos para aparecer.
- Girar a tela durante o login cancela e desloga (sem perda de dados); basta entrar de novo.
- Aviso de jornada sem finalizar aparece na inbox ao abrir o app (sem notificação push).
- Lembretes só no Android e por aparelho: não vão para a nuvem, costumam chegar em até 10 minutos e podem demorar mais com o aparelho em repouso ou economia de bateria. Depois de "Forçar parada", só voltam ao abrir o app.
- Jornada que passa da meia-noite vai até 16 horas: depois disso o app passa para o dia novo, e lançar ou corrigir além desse limite é recusado.
- Limites de violação não têm liga/desliga na UI (todos ativos).
- Sessão do Supabase guardada em SharedPreferences sem criptografia (backup do Android desativado).
- Toda mudança de schema do Room precisa de `Migration`, nunca destrutiva.

## Pendências
- Roteiro manual ponta a ponta com o Supabase real: criar conta, confirmar e-mail, redefinir senha, isolamento entre duas contas, Android e web na mesma conta.
- Testar em aparelho de verdade (a UI foi verificada por Robolectric e num celular virtual com Android 14).
- Publicação na Play Store: build release assinado + R8 (ver `docs/deploy.md`).
