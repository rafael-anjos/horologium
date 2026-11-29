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
- **D10** Login aparece ao abrir só se: há config Supabase, não há sessão e o banco local não tem batidas. "Continuar offline" esconde até o processo terminar. Login também em Perfil > Conta.
- **D11** Batida pelo botão usa `dataJornada = agora.toLocalDate()` (shortcut: jornada que cruza meia-noite só por lançamento retroativo).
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
