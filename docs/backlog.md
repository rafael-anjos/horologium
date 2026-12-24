# Backlog Horologium MVP (definido pelo Gerente)

Referências: `AGENTS.md` (modo lazy senior), `docs/design.md` (regras), `docs/prototype.html` (visual aprovado — linhas 8–9 são fontes base64, não leia; leia 10–282).
Ambiente: JDK 21, Gradle 8.14.2, Android SDK em `C:\Users\faelz\AppData\Local\Android\Sdk` (platforms;android-35, build-tools 35.0.0, platform-tools). Sem emulador, sem Docker. Node 22.
Base de aceite Android: `.\gradlew.bat testDebugUnitTest assembleDebug` → BUILD SUCCESSFUL.

## 0. Decisões do gerente
- **D1** Saldo em folga = trabalhado − 0. Saldo em abono = max(0, trabalhado − meta). (Folga/abono só deixam de gerar *falta*.)
- **D2** Dias antes de `inicioUso` (menor data entre batidas e abonos; se nenhuma, hoje) não geram falta → estado `ANTES_DO_USO` (visual igual ao futuro, tracejado).
- **D3** Hoje só entra no saldo depois do FIM; antes, saldo do dia = 0 ("em andamento").
- **D4** Visual das pílulas segue o CSS do protótipo; prioridade segue doc §5.5.
- **D5** Postgres sem `updated_at`/`deleted`; sync faz DELETE real.
- **D6** Sem lib de navegação: abas com `rememberSaveable`, sheets via estado `Sheet?` + `ModalBottomSheet`.
- **D7** Todas as libs no version catalog já no T1a (Room, WorkManager, supabase-kt, Ktor, Robolectric, compose-ui-test), versões compatíveis com **compileSdk 35**; `checkDebugAarMetadata` deve passar. Ninguém mexe em Gradle depois do T1a sem aprovação. *Atualizado na Fase 2 (deploy item 4): compileSdk/targetSdk 36; só o Robolectric subiu (4.14.1 → 4.16, o primeiro com SDK 36; o 4.15 para no 35). AGP 8.10.1 e as demais libs continuam iguais e já compilam com o 36; subir as libs que o lint aponta é tarefa separada.*
- **D8** `android:allowBackup="false"`.
- **D9** minSdk 26 (java.time sem desugaring).
- **D10** ~~Login aparece ao abrir só se: há config Supabase, não há sessão e o banco local não tem batidas. "Continuar offline" esconde até o processo terminar. Login também em Perfil > Conta.~~ *Substituída pela D14 (Fase Web + login obrigatório).*
- **D11** ~~Batida pelo botão usa `dataJornada = agora.toLocalDate()` (shortcut: jornada que cruza meia-noite só por lançamento retroativo).~~ *Substituída pela D38 (design.md §4.5).*
- **D12** Fora: UI para `ativa` nas violações (fica true), campo "Hoje (só para testar)", push, release/R8, Play Store.
- **D13** Detalhe do dia abre para qualquer dia menos FUTURO (snackbar "Esse dia ainda não aconteceu"); folga e ANTES_DO_USO abrem.
- Fontes já convertidas em `app/src/main/res/font/` (cabinet_grotesk_500.ttf, cabinet_grotesk_700.ttf, clash_display_400.ttf).

## 1. Contrato FRONT × BACK (congelado)

### `app/src/main/java/com/horologium/app/domain/Modelos.kt`
```kotlin
package com.horologium.app.domain
import java.time.*

enum class TipoBatida { INICIO, SAIDA_ALMOCO, RETORNO, FIM }
data class Batida(val id: String, val dataJornada: LocalDate, val tipo: TipoBatida, val horario: LocalDateTime, val editada: Boolean = false)
data class EscalaDia(val diaSemana: DayOfWeek, val minutosMin: Int, val folga: Boolean)
data class Abono(val data: LocalDate, val motivo: String)
enum class TipoViolacao { ALMOCO_ACIMA, ALMOCO_ABAIXO, EXTRA_ACIMA }
data class ConfigViolacao(val tipo: TipoViolacao, val limiteMin: Int, val ativa: Boolean = true)
enum class PeriodoModo { ULTIMOS_30, CUSTOM }
enum class Tema { SISTEMA, CLARO, ESCURO }
data class ConfigApp(val periodoModo: PeriodoModo = PeriodoModo.ULTIMOS_30, val diaIni: Int = 21, val diaFim: Int = 20, val tema: Tema = Tema.SISTEMA)
enum class TipoAviso { ALMOCO_ACIMA, ALMOCO_ABAIXO, EXTRA_ACIMA, HORA_FALTA, SEM_FINALIZAR }
data class AvisoLido(val tipo: TipoAviso, val dataJornada: LocalDate)
data class Dados(val escala: List<EscalaDia>, val batidas: List<Batida>, val abonos: List<Abono>,
                 val violacoes: List<ConfigViolacao>, val lidos: Set<AvisoLido>, val config: ConfigApp)

enum class EstadoDia { FUTURO, ANTES_DO_USO, HOJE, FOLGA, ABONO, SEM_LANCAMENTO, POSITIVO, NEGATIVO, ZERO }
data class ResumoDia(val data: LocalDate, val estado: EstadoDia, val batidas: List<Batida>, val trabalhadoMin: Int,
                     val metaMin: Int, val saldoMin: Int, val violacoes: List<TipoViolacao>, val semFinalizar: Boolean)
data class Periodo(val inicio: LocalDate, val fim: LocalDate)
data class ResumoPeriodo(val diasTrabalhados: Int, val saldoMin: Int, val violacoes: Int)
data class Aviso(val tipo: TipoAviso, val dataJornada: LocalDate, val minutos: Int, val lido: Boolean)
```

### `domain/Calculo.kt` (funções puras)
```kotlin
fun trabalhadoMin(batidas: List<Batida>): Int                         // só intervalos fechados: I→S, R→F, I→F
fun trabalhadoAoVivoMin(batidas: List<Batida>, agora: LocalDateTime): Int // + intervalo aberto até agora
fun proximasBatidas(batidas: List<Batida>): List<TipoBatida>          // []→[INICIO]; [I]→[SAIDA_ALMOCO,FIM]; [I,S]→[RETORNO]; [I,S,R]→[FIM]; senão []
fun sequenciaValida(batidas: List<Batida>): Boolean                   // prefixo de [I,S,R,F] ou [I,F], sem tipo repetido, horários estritamente crescentes
fun resumos(periodo: Periodo, hoje: LocalDate, d: Dados): List<ResumoDia> // 1 por dia, crescente
fun periodo(config: ConfigApp, hoje: LocalDate): Periodo              // porta range() do protótipo
fun resumoPeriodo(dias: List<ResumoDia>): ResumoPeriodo               // diasTrabalhados = dias com ≥1 batida
fun avisos(hoje: LocalDate, d: Dados): List<Aviso>                    // sobre periodo(d.config,hoje) ∩ ≤hoje; não lidos primeiro, depois data desc
```
Semântica:
- Estado: data>hoje → FUTURO; HOJE; data<inicioUso → ANTES_DO_USO; FOLGA; ABONO; SEM_LANCAMENTO (meta>0, sem batida, sem abono, passado); depois sinal do saldo (POSITIVO/NEGATIVO/ZERO).
- Saldo segue D1 e D3. Dia passado sem batida e sem abono (e não folga) = −meta.
- Violações: ALMOCO_* só com SAIDA e RETORNO (almoço = R−S; acima se > limite, abaixo se < limite). EXTRA_ACIMA só com FIM e saldo > limite. Só configs `ativa`.
- Avisos: um por (dia, tipo de violação). HORA_FALTA para cada dia com saldo<0 e jornada encerrada (sem semFinalizar; hoje só se tiver FIM). SEM_FINALIZAR para dia<hoje com batidas e sem FIM. `minutos` = valor medido (almoço, extra ou |falta|), 0 em SEM_FINALIZAR. `lido` = existe em `d.lidos`.

### `data/HorologiumRepository.kt`
```kotlin
class HorologiumRepository(private val db: AppDatabase) {
  val dados: Flow<Dados>
  suspend fun baterPonto(tipo: TipoBatida, agora: LocalDateTime = LocalDateTime.now()): Batida
  suspend fun lancarBatida(data: LocalDate, tipo: TipoBatida, horario: LocalDateTime)  // editada = true
  suspend fun corrigirBatida(id: String, horario: LocalDateTime)                       // editada = true
  suspend fun excluirBatida(id: String)                                                // "Desfazer"
  suspend fun abonar(data: LocalDate, motivo: String)                                  // motivo em branco → IAE
  suspend fun removerAbono(data: LocalDate)
  suspend fun salvarEscala(dia: EscalaDia)
  suspend fun salvarViolacao(c: ConfigViolacao)
  suspend fun salvarConfig(c: ConfigApp)
  suspend fun marcarLidos(avisos: List<AvisoLido>)
}
```
- Erros de regra lançam `IllegalArgumentException` com mensagem pt-BR; o ViewModel mostra em snackbar.
- Toda escrita, na mesma transação Room: valida com `sequenciaValida`, grava, insere em `fila_sync(id autoinc, tabela, chave, op UPSERT|DELETE)`.
- Sem DI: `HorologiumApplication` tem `val repo by lazy { ... }`.

**ViewModel (dono: T4b):** `ui/HorologiumViewModel.kt` expõe `dados: StateFlow<Dados?>`, `hoje: StateFlow<LocalDate>`, todas as ações do repositório, IAE → `mensagem: SharedFlow<String>`. Telas chamam `domain` em `remember`. T5, T6, T7 não editam o ViewModel.
**Sheets:** `ui/App.kt` (T4a) declara `sealed interface Sheet { data class Dia(val data: LocalDate); data object Avisos; data object Semana }` e `abrir(Sheet)`. T4b deixa stubs em `ui/sheets/*.kt`; T5 preenche.

## 2. Tarefas
- **T1a BACK** Esqueleto Gradle (wrapper 8.14.2, version catalog com todas as libs D7, min 26/compile 35/target 35, namespace/applicationId `com.horologium.app`, manifest INTERNET + allowBackup=false, `MainActivity` com `enableEdgeToEdge`, `HorologiumApplication`, `domain/Modelos.kt`, `.gitignore`, BuildConfig SUPABASE_URL/SUPABASE_ANON_KEY de `local.properties` com vazio por padrão). Aceite: `gradlew --version` 8.14.2; `assembleDebug` gera APK; `git check-ignore local.properties` imprime. Skills: android-cli, testing-setup, android-permissions-security.
- **T2 BACK** `domain/Calculo.kt` + `CalculoTest.kt` (JUnit4): 4 batidas 08–12/13–17 = 480 saldo 0; sábado 2 batidas meta 240; jornada aberta [I,S,R] conta só I→S e semFinalizar no dia seguinte; falta automática; abono (D1 nos dois sentidos); folga trabalhada = extra; prioridade de estados incl. hoje sobre folga e ANTES_DO_USO; 3 violações e limites exatos; almoço sem retorno não viola; sequenciaValida rejeita retorno antes da saída, duplicado, FIM após S sem R; proximasBatidas todos os estados; periodo (30, custom, virada de mês, dia 31 em fevereiro, corte 92); avisos (lido/não lido, ordem, some após correção); trabalhadoAoVivoMin. Skill: test-driven-development.
- **T1b BACK** Room (7 tabelas, DAOs, AppDatabase, TypeConverters ISO TEXT, repositório), seed no onCreate (seg–sex 480, sáb 240, dom folga 0; limites 120/60/120; ConfigApp padrão), `RepositoryTest` (Robolectric + in-memory): seed; baterPonto grava e enfileira; ordem inválida → IAE sem gravar nem enfileirar; corrigir/lançar marcam editada; excluir enfileira DELETE; abonar("") IAE; dados reemite após escrita.
- **T3 BACK** `supabase/migrations/0001_init.sql` (6 tabelas sem fila_sync; `user_id uuid not null default auth.uid() references auth.users on delete cascade`; PKs: batida id uuid, escala (user_id,dia_semana 1–7 ISO), abono (user_id,data), config_violacao (user_id,tipo), aviso_lido (user_id,tipo,data_jornada), config_app (user_id); CHECKs; índice batida(user_id,data_jornada); RLS em todas com policy `for all to authenticated using/with check (user_id = (select auth.uid()))`; revoke anon). `supabase/package.json` (@electric-sql/pglite), `supabase/tests/rls.test.mjs` (node:test, stub do schema auth + roles anon/authenticated, `SET ROLE authenticated`). Aceite: `npm --prefix supabase ci` + `npm --prefix supabase test`: A lê os próprios; B não vê/atualiza/apaga de A; B não insere com user_id de A; anon nada; insert sem user_id preenche auth.uid(). Skill: planetscale:postgres.
- **T4a FRONT** `ui/theme/` (tokens claro/escuro do `:root`, incl. okT/badT/warnT, pill, bar, barnow), fontes de `res/font`, `ui/App.kt` (Scaffold, nav em pílula flutuante 3 abas, `Sheet`, `abrir()`), stubs Home/History/Profile, tema segue `ConfigApp.tema`, `widthIn(max=440.dp)`, insets edge-to-edge. Aceite: `ui/AppTest.kt` Robolectric troca as 3 abas. Skills: edge-to-edge, frontend-design, ui-ux-pro-max, testing-setup.
- **T4b FRONT** `ui/HorologiumViewModel.kt`, `ui/home/HomeScreen.kt` (relógio isolado, data, botões por proximasBatidas: "Iniciar expediente" → "Intervalo"+"Finalizar" → "Retorno" → "Finalizar" → "Jornada encerrada" desabilitado; timeline; progresso + texto; chip extra/falta/"Jornada cumprida"; snackbar "Batida registrada às HH:MM" com Desfazer; 3 stats; grade de pílulas com offset, legenda e peek; cards Avisos e Esta semana; contentDescription "Dia 3 de novembro: hora falta"; alvos ≥48dp), stubs `ui/sheets/DiaSheet.kt|AvisosSheet.kt|SemanaSheet.kt`. Aceite: `HomeScreenTest` Iniciar → Intervalo/Finalizar → Finalizar → "Jornada encerrada"; Desfazer volta. Skills: jetpack-compose-performance, testing-setup, frontend-design.
- **T5 FRONT** só `ui/sheets/*.kt`: ModalBottomSheet com scrim (blur só API 31+). Dia: título "Quarta, 25 de novembro", chips, trabalhadas/saldo, lista com lápis → TimePicker → corrigirBatida, marca "editada", "Lançar batida" (tipos de proximasBatidas + horário), Abono com motivo obrigatório / Remover abono. Avisos: grupos Violações/Horas falta/Jornada sem finalizar, não lidos primeiro com ponto azul, tocar marca lido e abre Dia, "Marcar todos como lidos". Semana: barras D–S e lista. Aceite: `DiaSheetTest` horário inválido mostra erro sem alterar; abono vazio bloqueado.
- **T6 FRONT** só `ui/history/*` e `ui/profile/*`. Histórico: segmentado Dia/Mês/Ano/Período, chips de resumo, filtro Todos/Extras/Faltas, LazyColumn com key, tocar abre Dia. Perfil: escala ±30 (0–1440) + switch folga que mantém minutos; limites ±15 (0–1440, igual ao CHECK do Postgres); período dos cards (30 / Personalizado 1–31 + texto); tema Claro/Escuro; slot `ContaCard()` vazio. Aceite: `ProfileScreenTest` + de segunda persiste 510; folga persiste true sem zerar minutos.
- **T7 BACK** `sync/` (supabase-kt auth+postgrest só se BuildConfig não vazio; `SyncWorker` CoroutineWorker único, rede, retry; percorre fila em ordem, upsert onConflict PK ou DELETE, enviando user_id explícito da sessão (PostgREST em lote não aplica default), remove da fila só após sucesso; restauração no login: batida/abono/aviso_lido por união, escala/violações/config da nuvem, depois enfileira upload de tudo local), `ui/login/LoginScreen.kt` (e-mail/senha, Entrar/Criar conta, Continuar offline, D10), `ui/profile/ContaCard.kt`, enfileirar worker após escrita e ao abrir com sessão. Aceite: `SyncTest` (fake: ordem, falha mantém item + retry, DELETE); teste de merge; `git grep -i service_role` vazio; sem chave no repo; manifest só INTERNET (+ACCESS_NETWORK_STATE se preciso).
- **T8 GERENTE** `.\gradlew.bat clean testDebugUnitTest assembleDebug lintDebug`, `npm --prefix supabase test`, conferência doc §4/5.4/5.5/6 e D1–D13, paridade visual por leitura de código, nenhum valor calculado gravado, sem segredos.

Revisor em todas: engineering:code-review, android-permissions-security, android-intent-security, acessibilidade (contentDescription, alvo ≥48dp).

## 3. Paralelismo
T3 com qualquer tarefa · {T2, T4a} após T1a · {T5, T6, núcleo T7} após T4b. Único arquivo compartilhado: `ui/App.kt` (T4a cria, T4b monta sheets, T7 acrescenta gate de login no fim).

## Status
- T1a ✅ aprovado (revisor, testador, gerente).
- T4a ✅ aprovado. T4b OBRIGATÓRIO: aba ativa com `clearAndSetSemantics { contentDescription = rotulo; selected = ativa; role = Role.Tab }`; MainActivity passa `dados.config.tema`. T6: teste confirma que escolher Escuro troca o tema.
- T3 ✅ aprovado (revisor, testador, gerente). Aceite: `npm --prefix supabase ci && npm --prefix supabase test` (27/27).
- Notas T7: upsert com `user_id` explícito; `onConflict` lista as colunas da PK incluindo `user_id`; restauração lê enums por `valueOf`; não depender de `request.jwt.claim.sub` (é só stub de teste); primeira ligação a projeto real precisa de teste manual de isolamento com 2 contas.
- Notas T4b (do revisor do T4a): (1) `ui/App.kt` aba ativa lê "Início, Início" no TalkBack → `contentDescription` só nas abas inativas; ajustar AppTest para achar a ativa por texto. (2) `MainActivity` deve passar `ConfigApp.tema` do ViewModel para `HorologiumApp(tema)`.
- T1b ✅ aprovado. Contrato para T7: config_app local é linha id=1 (Postgres: PK user_id); seed não entra na fila; chaves da fila: batida=id, abono=data ISO, escala_dia=dia_semana 1–7, config_violacao=tipo.name, aviso_lido="TIPO|data", config_app="1". Merge da restauração direto pelo DAO (não pelos métodos do repo) e depois enfileirar tudo. Mudança de schema Room exige Migration; NUNCA fallbackToDestructiveMigration.
- T2 ✅ aprovado (48 testes; 21 mutantes detectados; HORA_FALTA só para jornada encerrada; corte de 92 dias removido por ser inalcançável).
- T4b: revisor aprovou. Para a auditoria do gerente: relógio HH:MM:SS (o protótipo usa HH:MM); pílulas com ~42dp de largura em tela de 360dp; T5 precisa validar dentro da sheet porque o snackbar fica atrás do ModalBottomSheet.
- T7 (núcleo): o revisor reprovou porque o select não pagina; em correção. Pontos para o gerente decidir na auditoria: (a) `sair()` mantém os dados locais (D10), então entrar com outra conta sobe os dados da conta anterior para a nova; (b) se `restaurar` falhar depois do login, o LoginScreen deve mostrar o erro e oferecer nova tentativa; (c) no T8, rodar os testes com o local.properties sem a config do Supabase.
- T4b ✅ aprovado pelo gerente: relógio HH:MM; pílulas de ~42dp aceitas; toque duplo aceito; "dias trabalhados" segue o contrato. Nota para o T5: na SemanaSheet, a linha de hoje pode usar trabalhadoAoVivoMin.
- Dívida para o T8: unificar Chip/Botao/CardShape/ícones duplicados (HomeScreen, history/Componentes.kt, sheets/Folha.kt) num ui/Componentes.kt comum.
- T5 ✅ aprovado (suíte completa verde: 90 testes; SheetsTest 7 + DiaSheetTest 4).
- Antes do T8 (decisão do gerente): um dev FRONT junta Chip/Botao/ícones duplicados em ui/Componentes.kt, sem mudar comportamento; aceite = suíte verde.
- T7 núcleo ✅ aprovado. Decisões para o T7 UI: (a) na restauração, o pendente vence em TODAS as tabelas (escala/violações/config também pulam chaves com item pendente) + teste; (b) `sair()` só com fila vazia ("Aguarde o envio das alterações antes de sair" + tentar de novo), dados locais ficam, com comentário shortcut sobre multi-conta; (c) se `restaurar` falhar após o login → signOut + erro na LoginScreen com "Tentar de novo" + teste (sessão nula, banco intacto).
- T6 ✅ aprovado (HistoryScreenTest 3, ProfileScreenTest 3; mutantes Faltas<=0 e ordem crescente agora detectados).
- T7 ✅ aprovado (núcleo + UI; 101 testes). Pendente antes do T8: comentários shortcut em PortaLogin (estado global do processo) e no rodar/aposLogin (rotação cancela e desloga). Nota T8: sessão supabase-kt em SharedPreferences sem criptografia (aceito, porque allowBackup=false).
- T8 ✅ MVP aprovado pelo gerente (101 testes Android + 27 SQL; lint 0 erros).
- T9 (Fase Web) ✅ APROVADO pelo gerente em 2026-11-29, na segunda rodada; os itens manuais abaixo ficam com o Rafael. Na primeira rodada foi REPROVADO só por pendências pequenas (abaixo); o código Android e o web já estavam aprovados.
  - Segunda rodada: o TA2 entregou `exclusaoEsperaOWorkerEmAndamentoENaoVazaDados`. Conferido na cópia: tirar a trava do `excluirContaELimpar` faz o teste falhar (SyncTest 25 testes, 1 falha). O TW3 corrigiu a privacidade (exclusão pelo app Android x pela web, D16, Cloudflare/jsDelivr) e o README (D16 nas limitações, passo 6 com Sair no mesmo aparelho). Suíte de novo: `clean testDebugUnitTest assembleDebug lintDebug` sem config, BUILD SUCCESSFUL, 127 testes, 0 falhas, lint 0 erros.
  - Automáticos ok: `clean testDebugUnitTest assembleDebug lintDebug` numa cópia com `local.properties` só com `sdk.dir`: BUILD SUCCESSFUL, 126 testes, 0 falhas, lint 0 erros (13 warnings). `npm --prefix supabase test`: 30/30. `npm --prefix web run test:tz`: 57/57 em UTC, America/Sao_Paulo e Asia/Tokyo. `node --check web/app.js` ok; sem `innerHTML` nem `on*=`; os 2 scripts têm `src`; supabase-js 2.119.2 com SRI; meta CSP presente; chave `sb_publishable_`; nenhum "2026-" no `app.js`.
  - Aceitos: `robolectric.properties` (`application=android.app.Application`); limpar → sair (D15 corrigida acima); Sair recusa com fila pendente; RefreshFailure segue logado; `travaSync` (D18a); D23 com `detectSessionInUrl:false` (corrigida acima); M13 (ContaCard ligado a `nuvem::sairELimpar` sem teste, conferido na leitura); M17 (login sem trava: worker e login rodam o mesmo restaurar de união, idempotente) e M18 (uid lido fora da trava: depois do Sair o cliente está deslogado, o `baixar` toma 401 antes de tocar no banco e a fila já está vazia).
  - Volta para o TA2: M16. Tirar a trava do `excluirContaELimpar` não é detectado, e é um vazamento entre contas: o worker no meio do `puxar` grava linhas de A depois da limpeza; a flag já foi zerada, então o login de B as sobe para B. Exigido: um teste igual ao `limpezaEsperaOWorkerEmAndamentoENaoVazaDados`, mas com `excluirContaELimpar`.
  - Volta para o TW3 (docs): (1) `docs/privacidade.md` diz que excluir a conta apaga os registros do aparelho, mas pela web isso não acontece na hora (o `docs/exclusao-de-conta.md` já explica certo): qualificar "pelo app Android" e citar o caso da web. (2) A D16 manda documentar no README e na privacidade que, numa instalação antiga do MVP, os dados locais sobem para a primeira conta que entrar; isso não está em nenhum dos dois.
  - Sugestões que não bloqueiam: no README, o passo 6.2 do teste de isolamento ("em outro aparelho ou após reinstalar") já pode ser feito no mesmo aparelho com Sair. A privacidade pode citar que Cloudflare e jsDelivr veem o IP ao servir a web.
  - Risco registrado (sem ação): no Sair, o `signOut` de rede roda depois da limpeza, ainda logado. Uma batida feita nesse intervalo fica sem flag e sobe para a próxima conta que entrar. A janela é curta e pede que o usuário troque de aba e bata o ponto durante o Sair.
  - Manuais pendentes para o Rafael (sem aparelho e sem conta real aqui): itens do painel acima; roteiro do TW2 no link publicado (inclui links reais de confirmação/redefinição e o `setSession` real); Android + web na mesma conta (batida da web aparece no Android depois de reabrir; batida apagada na web some do Android; batida do Android aparece na web ao voltar o foco); sair no Android e entrar com B, sem nada de A; excluir pela web com o Android aberto (volta ao login quando o token vence); worker do Pages (D25) conferido com `curl -sI` depois do push.

## Fase Web + login obrigatório

Decisão do Rafael, final: (1) o Android só entra com conta; (2) https://horologium-prototipo.pages.dev vira o app web real (login → mesmas telas do protótipo, começando vazias, lendo e gravando as 6 tabelas reais); (3) produção = `nrtrqjkijdvcackeetto` (sa-east-1), com 0001 e 0002 aplicadas. Sem backend no Workers e sem build Node.

### Decisões
- **D14** Login obrigatório no Android (substitui a D10). Com config do Supabase e sem sessão, `HorologiumApp` mostra só a `LoginScreen`: não compõe Scaffold, abas nem sheets por baixo, para o TalkBack não alcançar a Home. Sai o "Continuar offline". Voltar no login fecha o app, porque não há `BackHandler` que feche o login. Enquanto a sessão carrega (`email == ""`) aparece só o fundo `c.bg`. Sem config, que só acontece em build de debug e nos testes, o app abre direto como hoje. Em release sem config, `HorologiumApplication.onCreate` faz `check(BuildConfig.DEBUG || nuvem != null)` e falha na hora, para nunca publicar um APK sem nuvem. Depois do login o app continua offline-first: Room + `fila_sync` + worker, sem mudança.
- **D15** Sair e Excluir limpam o aparelho:
  - **Sair** continua liberado só com a fila vazia (decisão b do T7). Ele apaga primeiro o Room inteiro (as 6 tabelas e a `fila_sync`), grava de novo os padrões do seed e zera a flag `restaurado_uid` (D18), numa transação que confere de novo que a fila está vazia; só depois apaga a sessão. *Corrigido na T9: a ordem é limpar → sair, para que uma falha na limpeza deixe o usuário logado com os dados, nunca deslogado com dados da conta no aparelho; com fila pendente o `sairELimpar` recusa sem limpar nem deslogar.* Assim o próximo usuário do aparelho não herda nada. Os dados não se perdem, porque com a fila vazia tudo já está na nuvem.
  - **Excluir conta** chama o RPC. Se o RPC falhar, nada é limpo e o usuário continua logado (como hoje). Se der certo, limpa o Room inteiro, grava os padrões de novo e sai.
  - **Falha da restauração logo após o login** (decisão c do T7) só desloga e NÃO limpa. Esse caminho não pode usar a função de sair-e-limpar, senão os dados locais de instalações antigas se perdem com um erro de rede. Por isso são duas funções: `sair()`, que só cuida da sessão e é usada por `restaurarOuSair`, e `sairELimpar()`, usada pelo ContaCard.
  - Texto novo do diálogo: "Isso apaga sua conta, o backup na nuvem e os registros deste aparelho. Não dá para desfazer."
- **D16** Instalações antigas do MVP que têm dados locais e nunca entraram numa conta: no primeiro login vale o comportamento atual, união + `enfileirarTudo`, e os dados sobem para a conta que entrar primeiro. Isso fica documentado no README e na política de privacidade. Não há tela de "de quem são estes dados?": o aparelho é pessoal.
- **D17** Padrões (seed) sem duplicar:
  - A nuvem nunca recebe seed da web. Para a web, linha ausente = padrão, com os mesmos valores do `AppDatabase.seed`: seg–sex 480, sáb 240, dom folga 0; violações 120/60/120 ativas; `config_app` ULTIMOS_30/21/20/SISTEMA. Isso fica em `PADROES` + `montarDados` no `calculo.js`.
  - A web grava só a linha que o usuário editou, com upsert de uma linha.
  - O Android continua com o seed local e sobe tudo no login (`enfileirarTudo`). No `restaurar`, a chave que existe na nuvem vence a local, como já acontece. Não há conflito nem linha duplicada, porque as PKs são naturais: (user_id, dia_semana), (user_id, tipo) e user_id.
- **D18** O Android puxa as mudanças da web. Novo `puxar(db, remoto, userId)` em `sync/Sync.kt`. O `SyncWorker` o chama depois que `processarFila` devolve true. O worker passa a ser enfileirado também no `onCreate` do Application quando há nuvem; sem sessão ele sai cedo, como hoje.
  - Semântica, por chave: baixa tudo com o `baixar` paginado existente e, numa transação, ignora as chaves pendentes na fila (o pendente vence, como no restaurar). Linhas da nuvem substituem as locais em todas as tabelas: upsert de verdade, não `inserirSeNovo`. Batida, abono e aviso_lido que existem só no aparelho e não estão pendentes são APAGADOS do aparelho (deleção feita na web). Escala, violação e config ausentes na nuvem ficam como estão.
  - Guarda contra apagar dados antigos: `puxar` só roda se a SharedPreferences `sync` tiver `restaurado_uid == uid`. A flag é gravada no fim do `restaurar` e zerada no `sairELimpar`. Se o worker achar sessão sem a flag (usuário logado pela versão do MVP, ou worker que rodou entre o signIn e o restaurar), ele roda `restaurar` (união, que é segura) e grava a flag, em vez de puxar.
  - Conflito: a última escrita por linha vence, sem merge. `shortcut: só puxa ao abrir o processo e depois de cada envio, sem realtime; usar Supabase Realtime ou pull-to-refresh se o uso em dois aparelhos ao mesmo tempo incomodar.`
- **D18a** Se no `restaurarEMarcar` a flag `restaurado_uid` existe e é de outro uid (sessão de A perdida sem Sair), o aparelho é limpo (`limparAparelho`) antes do restaurar: os dados de A não sobem para B. Worker, login, Sair e Excluir são serializados por um `Mutex` (`travaSync`), e o worker lê o uid dentro da trava.
- **D19** O app web tem 3 arquivos estáticos, sem build: `web/index.html` (HTML + CSS + fontes base64 copiados do `docs/prototype.html`), `web/app.js` (módulo de UI, auth e dados) e `web/calculo.js` (módulo puro, porta do `Calculo.kt`). Também há `web/package.json` (`{"private":true,"type":"module","scripts":{"test":"node --test \"tests/*.test.mjs\""}}`, sem dependências) e `web/tests/`. O `app.js` fica separado para a CSP proibir script inline. O supabase-js entra por `<script src="https://cdn.jsdelivr.net/npm/@supabase/supabase-js@2.X.Y/dist/umd/supabase.js" integrity="sha384-…" crossorigin="anonymous">`, com a versão exata mais recente da 2.x e o SRI calculado com `curl -s URL | openssl dgst -sha384 -binary | openssl base64 -A`.
- **D20** ~~A web é online-only (`shortcut: sem fila offline, cada escrita exige rede; portar a fila para IndexedDB se o uso offline na web virar requisito`).~~ *Substituída pela D40 (design.md §4.8).*
  - Cada ação grava no Supabase e só atualiza o estado em memória depois que dá certo. Se falhar, aparece o toast "Não foi possível salvar. Verifique a conexão." e nada muda na tela.
  - Recarrega as 6 tabelas no login e em `visibilitychange` para visível, para ver o que o Android enviou.
  - `shortcut: carrega todas as linhas da conta (paginado de 1000 em 1000, até vir página vazia, igual ao Android); filtrar por período no select se passar de ~10 mil batidas.`
  - JWT expirado ou sessão perdida volta para o login.
- **D21** Datas na web são strings ISO locais, sem fuso: `data` = `YYYY-MM-DD` e `horario` = `YYYY-MM-DDTHH:MM:SS`, igual ao `timestamp` sem fuso do Postgres e ao `LocalDateTime` do Android.
  - O horário de uma batida nova vem do relógio local do navegador, montado com `getFullYear/getMonth/...` e truncado no segundo, como o repositório faz. NUNCA usar `toISOString()`, que devolve UTC e desloca 3 h.
  - A aritmética usa `Date.UTC`, para não depender do fuso nem de horário de verão.
  - Minutos = `Math.trunc(Δms / 60000)`, igual a `ChronoUnit.MINUTES.between`.
  - `dataJornada` da batida pelo botão = a jornada em andamento (D38, design.md §4.5).
- **D22** Segurança da web:
  - A URL e a chave anon/publishable ficam no `app.js`, porque são públicas por definição. Antes do commit, confirmar que é a publishable (`sb_publishable_…`) ou um JWT com `"role":"anon"`.
  - `git grep -i service_role` continua vazio.
  - Nenhum `innerHTML`/`insertAdjacentHTML` recebe valor dinâmico. Valores vindos do usuário ou do banco (motivo do abono, e-mail, horários) entram por `textContent` ou `createElement`. Templates estáticos podem usar innerHTML.
  - Sem `on*=` no HTML: tudo por `addEventListener`.
  - CSP por `<meta http-equiv="Content-Security-Policy">`: `default-src 'none'; script-src 'self' https://cdn.jsdelivr.net; style-src 'self' 'unsafe-inline'; font-src data:; img-src data:; connect-src https://nrtrqjkijdvcackeetto.supabase.co; base-uri 'none'; form-action 'none'`. O `'unsafe-inline'` de estilo é para os atributos `style` herdados do protótipo.
  - `shortcut: a sessão fica no localStorage (padrão do supabase-js), legível por um XSS; a CSP + textContent são a defesa; migrar para cookie httpOnly exigiria backend.`
- **D23** Auth na web:
  - Tela de login com o visual do protótipo (tokens do `:root`, card branco, botão preto): e-mail + senha (mínimo 6, a mesma regra do Android), "Entrar", "Criar conta" e "Esqueci a senha".
  - 2026-11-29 (Android e web): login e cadastro em telas separadas. Login só com e-mail e senha; cadastro com e-mail, senha e confirmar senha. Depois de cadastrar (ou pedir nova senha), uma tela própria avisa que o link foi enviado, com "Voltar para o login".
  - `createClient(URL, KEY, { auth: { flowType: 'implicit', detectSessionInUrl: false, persistSession: true } })`; o `app.js` lê os tokens do hash, limpa a URL com `history.replaceState` e chama `setSession` (*ajustado no TW2: com `detectSessionInUrl: true` o token ficava no histórico do Voltar*). O fluxo é implicit porque os links de confirmação e de redefinição pedidos pelo Android abrem na web, e o PKCE exige o verifier do mesmo cliente.
  - signUp sem sessão mostra "Conta criada. Confirme pelo link enviado ao seu e-mail e depois toque em Entrar."
  - "Esqueci a senha" chama `resetPasswordForEmail(email, { redirectTo: location.origin })`. O evento `PASSWORD_RECOVERY` abre o formulário "Nova senha", que chama `updateUser({ password })`.
  - O Perfil web ganha um card "Conta", que não existe no protótipo: e-mail, "Sair" (`signOut` → login, estado zerado) e "Excluir conta", que pede confirmação, chama `rpc('excluir_conta')`, faz `signOut` e volta ao login. Isso atende à exigência da Play de excluir a conta pela web.
- **D24** "Esqueci a senha" também no Android, porque login obrigatório sem recuperação tranca o usuário fora dos próprios dados. Fica um `TextButton` na `LoginScreen` que chama `Nuvem.redefinirSenha(email)` = `auth.resetPasswordForEmail(email, redirectUrl = "https://horologium-prototipo.pages.dev")`. Ele valida o e-mail (`'@' in email`) e depois mostra "Enviamos um link para redefinir a senha." O link abre na web (D23). Sem Intent.
- **D25** O worker do Pages (fora do repo; dono: orquestrador) passa a usar um mapa fechado de caminho para arquivo raw da `master`:
  - `/` e `/index.html` → `web/index.html` (`text/html; charset=utf-8`)
  - `/app.js` → `web/app.js`
  - `/calculo.js` → `web/calculo.js` (`text/javascript; charset=utf-8`; o raw do GitHub vem `text/plain` + nosniff, e o módulo não carrega sem esse MIME)
  - `/ceu.js`, `/favicon.svg` e `/icone-180.png` → o arquivo de mesmo nome em `web/`
  - qualquer outro caminho → 404
  - Headers: `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`.
  - O protótipo de dados fake deixa de ser servido (fica no repo como referência).
  - `shortcut: os 3 arquivos são buscados separadamente no raw (cache de até 5 min), então logo depois de um push pode haver mistura de versões; buscar por SHA do commit se isso quebrar.`

### Contrato congelado da Fase Web

**Android (TA1 × TA2):**
`Nuvem` passa a ter
- `suspend fun sairELimpar()`: limpa o Room inteiro, o reseed e a flag (recusa com fila pendente), depois a sessão;
- `suspend fun redefinirSenha(email: String)`.

`sair()` continua só com a sessão. `excluirConta()` mantém a assinatura (passa a limpar o Room). `GateLogin(emailFlow, entrar, criarConta, redefinir)` perde o parâmetro `dados`. `ContaCard` chama `nuvem::sairELimpar`.

**`web/calculo.js` (TW1 × TW2):** módulo ES, funções puras, mesmos nomes e semântica do `Calculo.kt` (seção 1 deste backlog). Os enums são as strings `.name` do Kotlin.
```js
// Batida {id, dataJornada:'YYYY-MM-DD', tipo:'INICIO'|'SAIDA_ALMOCO'|'RETORNO'|'FIM', horario:'YYYY-MM-DDTHH:MM:SS', editada:bool}
// EscalaDia {diaSemana:1..7 (ISO, 1=seg), minutosMin, folga} · Abono {data, motivo} · ConfigViolacao {tipo, limiteMin, ativa}
// ConfigApp {periodoModo:'ULTIMOS_30'|'CUSTOM', diaIni, diaFim, tema:'SISTEMA'|'CLARO'|'ESCURO'}
// Dados {escala[7], batidas, abonos, violacoes, lidos:Set<'TIPO|YYYY-MM-DD'>, config}
// ResumoDia {data, estado, batidas, trabalhadoMin, metaMin, saldoMin, violacoes:[tipo], semFinalizar}
// Periodo {inicio, fim} · ResumoPeriodo {diasTrabalhados, saldoMin, violacoes} · Aviso {tipo, dataJornada, minutos, lido}
export const PADROES                                  // seed do AppDatabase (D17)
export function montarDados(linhas)                   // {escala_dia:[...], batida:[...], abono, config_violacao, aviso_lido, config_app} (snake_case do PostgREST) → Dados; ausente = PADROES; horario normalizado para 19 chars
export function trabalhadoMin(batidas)
export function trabalhadoAoVivoMin(batidas, agora)   // agora: 'YYYY-MM-DDTHH:MM:SS'
export function proximasBatidas(batidas)
export function sequenciaValida(batidas)
export function resumos(periodo, hoje, d)
export function periodo(config, hoje)
export function resumoPeriodo(dias)
export function avisos(hoje, d)
export function agoraLocal(date = new Date())         // 'YYYY-MM-DDTHH:MM:SS' no fuso do navegador (D21)
export function somarDias(iso, n); export function diaSemana(iso) // 1..7
```

### Tarefas
- **TA1 FRONT (sênior): Android, login obrigatório na UI.** Arquivos: `ui/login/LoginScreen.kt`, `ui/App.kt`, `ui/profile/ContaCard.kt` e os testes `ui/login/LoginScreenTest.kt`, `ui/profile/ContaCardTest.kt`, `ui/AppTest.kt`.
  - Aplicar D14 e D24 e o texto da D15.
  - Remover o `PortaLogin.dispensado`, o ramo `email == null` do ContaCard (agora inalcançável) e o subtítulo de "backup opcional". Subtítulo novo: "Entre com sua conta para usar o Horologium. Seus registros ficam salvos no aparelho e na nuvem."
  - Manter a trava "fica aberto até terminar o entrar/restaurar", porque sair da composição cancelaria a restauração.

  Aceite:
  - "Continuar offline" não existe;
  - com sessão nula e batidas locais, o login abre;
  - Voltar não fecha o login;
  - com a sessão carregando, nem Home nem login (não acha o texto "Início");
  - com o login aberto, a aba "Início" não existe na árvore de semântica;
  - "Esqueci a senha" sem e-mail mostra erro e não chama `redefinir`; com e-mail, chama e mostra a mensagem;
  - o diálogo de exclusão mostra o texto novo;
  - todos os testes existentes continuam verdes ou foram ajustados com justificativa no PR.

  Base: `.\gradlew.bat testDebugUnitTest assembleDebug lintDebug` verde, rodado SEM config do Supabase no local.properties. Skills: android-permissions-security, testing-setup, acessibilidade (alvos ≥ 48dp).
- **TA2 BACK (sênior): Android, limpeza local + puxar.** Arquivos: `sync/Sync.kt`, `sync/Nuvem.kt`, `sync/SyncWorker.kt`, `data/HorologiumDao.kt`, `data/AppDatabase.kt` (extrair as 3 INSERTs do seed para `fun semear(db: SupportSQLiteDatabase)`, usada no `onCreate` e na limpeza), `HorologiumApplication.kt` (`check` da D14 + enfileirar o worker no start), `test/.../sync/SyncTest.kt`.
  - Aplicar D15, D16, D18 e D24 (a função `redefinirSenha`).
  - Sem mudança de schema Room: nada de Migration nem de versão nova. A flag fica na SharedPreferences.

  Testes (SyncTest, Robolectric + Room in-memory + Remoto fake):
  1. Limpeza local (a função que `sairELimpar` usa): batidas, abonos, lidos e fila ficam vazios, e escala, violações e config voltam exatamente ao seed.
  2. `restaurarOuSair` com falha: os dados locais continuam intactos e a sessão sai.
  3. Excluir com RPC falhando: nada limpo. Com RPC ok: tudo limpo e reseed.
  4. `puxar`:
     - batida com horário editado na nuvem substitui a local;
     - batida/abono/lido apagados na nuvem somem do aparelho;
     - chave pendente (UPSERT e DELETE) vence a nuvem;
     - escala ausente na nuvem continua local;
     - paginação acima de 1000.
  5. Worker sem a flag roda o restaurar: uma linha só local NÃO é apagada e é enfileirada. Depois a flag fica gravada.
  6. Com a flag de outro uid, idem ao item 5.

  Base: igual à do TA1. Skill: test-driven-development.
- **TW1 BACK (sênior): `web/calculo.js` + testes.** Arquivos: `web/calculo.js`, `web/package.json`, `web/tests/calculo.test.mjs`. Porta 1:1 do `domain/Calculo.kt`, com o contrato acima e D1–D3, D11, D13 e D21.

  Testes:
  - um `test()` para cada `@Test` do `CalculoTest.kt`, com o mesmo nome e os mesmos dados (48 hoje);
  - `montarDados`: tudo vazio dá PADROES; escala parcial (só a segunda editada) completa o resto com os padrões; `horario` "2026-11-25T08:00:00" e "2026-11-25T08:00" dão o mesmo resultado;
  - `agoraLocal` com um `Date` fixo;
  - independência de fuso: a suíte passa com `TZ=UTC` e com `TZ=America/Sao_Paulo`.

  Aceite: `npm --prefix web test` verde nos dois TZ (rodar `TZ=UTC npm --prefix web test` e `TZ=America/Sao_Paulo npm --prefix web test` pelo Bash); o revisor injeta 5 mutantes (limites `>` ↔ `>=`, D1 abono, D3 hoje, ordem dos avisos, virada de mês) e os 5 são detectados. Skill: test-driven-development.
- **TW2 FRONT (sênior): `web/index.html` + `web/app.js`.** Pode começar em paralelo com o TW1 usando o contrato congelado (stub local de `calculo.js` até o TW1 entrar; o stub não é commitado).
  - Visual e comportamento iguais aos do `docs/prototype.html` (Início, Histórico, Perfil, sheets Dia/Avisos/Semana, tema), mais a tela de login (D23) e o card Conta.
  - Todo dado fake do protótipo sai. A conta nova começa vazia: zero batidas, escala dos PADROES.
  - Escritas iguais às do repositório Android:
    - validar com `sequenciaValida` o dia inteiro depois da mudança e só então gravar;
    - `motivo.trim()` não vazio;
    - escala e limites entre 0 e 1440;
    - dias 1–31;
    - mesmas mensagens pt-BR do `HorologiumRepository`;
    - batida nova com `id = crypto.randomUUID()`, `editada = true` em lançamento e correção;
    - `user_id` explícito da sessão em todo insert/upsert;
    - `onConflict` igual ao do `Sync.kt` (`id`; `user_id,data`; `user_id,dia_semana`; `user_id,tipo`; `user_id,tipo,data_jornada`; `user_id`);
    - DELETE filtrando `user_id` + PK.
  - "Batida registrada às HH:MM" com Desfazer (DELETE).
  - Aplicar D20, D21, D22 e D23.
  - Acessibilidade: labels nos inputs; erros em `aria-live="polite"`; sheets com `role="dialog"`, `aria-modal`, foco preso e Esc fecha; pílulas são `<button>` com `aria-label` igual ao `contentDescription` do Android ("Dia 3 de novembro: hora falta").

  Aceite verificável:
  - `node --check web/app.js`;
  - nenhuma linha do `app.js` com `innerHTML` ou `insertAdjacentHTML` contém template literal com valor (o revisor confere com grep);
  - nenhum atributo de evento inline (`onclick` e afins) no `index.html`;
  - `git grep -i service_role` vazio;
  - nenhum elemento script inline (todo script tem `src`);
  - o supabase-js tem versão exata + `integrity`;
  - a meta CSP está presente e o console do navegador não mostra violação de CSP;
  - nenhuma data ou batida fixa do protótipo sobra no `app.js` (procurar por "2026-").

  Roteiro manual (no link publicado ou servindo `web/` localmente, gravado no PR):
  1. criar conta, confirmar o e-mail e o link cair na web logada;
  2. Home vazia com escala padrão;
  3. bater as 4 batidas, recarregar e continuar lá;
  4. corrigir, lançar e abonar com um motivo que contenha uma tag HTML com handler de erro, que deve aparecer como texto;
  5. mudar escala e limite;
  6. tema escuro;
  7. conta B não vê nada de A;
  8. offline: a escrita falha com o toast e nada muda;
  9. esqueci a senha → nova senha → entrar;
  10. excluir conta → login.

  Skills: frontend-design, ui-ux-pro-max, acessibilidade.
- **TW3 ORQUESTRADOR: worker + docs.**
  - Worker conforme a D25; conferir com `curl -sI` os 4 caminhos (MIME e headers) e o 404.
  - `docs/deploy.md`: instruções de painel (abaixo), app web, projeto de Oregon apagado.
  - `README.md`: login obrigatório; "sem chaves = só debug"; `npm --prefix web test`; limitações D18/D20/D25, trocando "Um único aparelho por conta" e "Sair mantém os dados locais".
  - `docs/privacidade.md`: conta obrigatória; dados no aparelho só enquanto logado; app web; sessão no navegador; região São Paulo, sem transferência internacional.
  - `docs/exclusao-de-conta.md`: excluir pelo app e pela web (Perfil → Conta) apaga também os registros do aparelho.
- **T9 GERENTE: auditoria.**
  - `.\gradlew.bat clean testDebugUnitTest assembleDebug lintDebug` sem config;
  - `npm --prefix supabase test`;
  - `npm --prefix web test` com os dois TZ;
  - teste manual Android + web na mesma conta: batida feita na web aparece no Android depois de reabrir; batida apagada na web some do Android; batida do Android aparece na web ao voltar o foco;
  - sair no Android e entrar com B: nada de A;
  - conferir D14–D25.

### Paralelismo
- TA1 ∥ TA2 ∥ TW1 ∥ TW2: nenhum arquivo é compartilhado. TA1 só consome as assinaturas da Nuvem do contrato acima e não edita `sync/`. TA2 não edita `ui/`. TW2 só importa `calculo.js`.
- Integração: TA1 compila contra a Nuvem do TA2, então o TA2 entrega primeiro as assinaturas `sairELimpar`/`redefinirSenha`, nem que seja com corpo `TODO()` num commit da branch.
- TW2 integra com o TW1 quando o TW1 for aprovado.
- TW3: o worker pode sair a qualquer momento, mas precisa estar no ar antes do roteiro manual do TW2 no link. As docs ficam por último.
- T9 depois de todos.

### O que fica para o Rafael no painel do Supabase (`nrtrqjkijdvcackeetto`)
1. Authentication → Providers → Email: habilitado, com "Confirm email" ligado.
2. Authentication → URL Configuration:
   - Site URL = `https://horologium-prototipo.pages.dev`;
   - Redirect URLs = `https://horologium-prototipo.pages.dev/**`.
3. Authentication → SMTP: SMTP próprio (Resend, SES…). O padrão do Supabase envia poucos e-mails por hora, e agora confirmação e redefinição de senha são obrigatórias para usar o app.
4. (Opcional) Authentication → Email Templates em pt-BR. Manter o `{{ .ConfirmationURL }}`.
5. Settings → API: copiar a chave publishable/anon para o `local.properties` e entregá-la ao TW2 (vai para o `web/app.js`). Nunca a service_role.
6. Apagar o projeto antigo `sigsijflnvynmpgbddhg` (Oregon).
