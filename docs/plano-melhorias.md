# Plano das 5 melhorias

**Objetivo:** relatório do mês, feriados, jornada que passa da meia-noite, lembretes e web instalável/sem internet, uma por vez, na branch `melhorias`.

**Spec:** este arquivo é a especificação. Regras já existentes: `docs/design.md`, `docs/backlog.md`, `docs/visual.md`.

**Ordem:** a jornada da meia-noite vem antes dos lembretes porque os lembretes dependem de saber qual é a jornada em andamento.

## Papéis

Um agente novo por papel e por melhoria, nunca dois escrevendo ao mesmo tempo.

| Papel | Função | Escreve código? |
|---|---|---|
| Coordenação (sessão principal) | Especifica, decide dúvidas, encaminha correções, faz os commits de documentação e pede a publicação | Não |
| Desenvolvimento | Faz a melhoria inteira (domínio, banco, web, Android, testes, docs) e um commit | Sim |
| Revisão | Lê o diff contra a especificação: erros, segurança, perda de dados, paridade | Não |
| Testes | Roda todas as suítes e usa o app no navegador como celular (390 e 320 px, claro e escuro) | Não |

Uma melhoria só termina com a revisão sem problema importante e todos os testes passando. Correções voltam para quem desenvolveu.

## Global Constraints

- Seguir `AGENTS.md`: menor mudança completa, sem dependência nova, sem abstração para depois, atalhos comentados como `shortcut: <limite>, <quando melhorar>`.
- **Paridade:** `web/calculo.js` é port 1:1 de `domain/Calculo.kt`, com testes espelhados e de mesmo nome. Textos de tela iguais na web e no Android, em português do Brasil.
- **Nada calculado é gravado** no banco.
- **D34:** nenhuma mudança de configuração altera dia já realizado.
- **Web:** sem build, sem framework, sem `innerHTML`. CSP mantida o mais fechada possível. `web/index.html` tem uma linha enorme de fonte em base64: nunca ler o arquivo inteiro.
- **Celular:** nada pode alargar a página (`scrollWidth` igual a `innerWidth` em 390 e 320 px). A onda do toque só vale em botões com `overflow:hidden`.
- **Acessibilidade:** alvos de 44 px (web) e 48 dp (Android), rótulos, foco visível, contraste AA, `prefers-reduced-motion`.
- **Room:** toda mudança de schema tem `Migration` não destrutiva e teste em `MigracaoTest.kt`. **Supabase:** migration nova em `supabase/migrations/`, só acrescentando; RLS `dono`, `revoke all from anon, authenticated` e `grant` igual à 0005; casos em `supabase/tests/rls.test.mjs`. App antigo continua funcionando com o banco novo.
- **Tabela nova** entra em: DAO, `enfileirarTudo`, `Sync.kt` (`ORDEM`, `chaveColunas`, `linhaLocal`, `mesclar`, `limparAparelho`), `TABELAS`/`CHAVE`/`montarDados` da web e nos testes correspondentes. A 0005 (`escala_anterior`) é o modelo a seguir.
- **Segurança:** nunca `service_role`; nunca criar conta, digitar senha ou chamar o Supabase de produção em teste; nunca commitar `local.properties` ou chaves.
- **Git:** só a branch `melhorias`. Sem push. Mensagem de commit em português, sem linhas de atribuição.
- **Suítes** (todas precisam passar): `npm --prefix web run test:tz`; `npm --prefix supabase test`; `./gradlew testDebugUnitTest lintDebug assembleDebug`.
- Cada tarefa atualiza `docs/design.md` e, se mudar arquivos ou limitações, `README.md`.

### Task 1: Relatório do mês (D36)

**Regra.** O Histórico exporta o período que está na tela em PDF e em planilha (CSV), sem depender do filtro Todos/Extras/Faltas.

- Função pura espelhada `relatorioCsv(periodo, hoje, d): String`. Uma linha por dia, do início do período até o menor entre o fim e hoje, em ordem crescente, sem dias `ANTES_DO_USO`.
- Colunas: `Data;Dia;Início;Saída almoço;Retorno;Fim;Trabalhado;Meta;Saldo;Situação;Motivo do abono`. Data `dd/mm/aaaa`, hora `hh:mm`, durações `h:mm` com `-` ASCII quando negativas. Última linha: `Total`, com a soma de Trabalhado e de Saldo.
- Situação usa os mesmos textos de estado da tela; dia com batida e sem FIM antes de hoje é `sem finalizar`.
- Arquivo UTF-8 com BOM, separador `;`, linhas `\r\n`. Aspas conforme RFC 4180. Texto livre (motivo) que comece com `=`, `+`, `-`, `@`, tab ou CR recebe `'` na frente, para a planilha não executar como fórmula.
- Nome: `horologium-<inicio>-a-<fim>.csv` ou `.pdf`, datas ISO.
- **PDF:** título, período, resumo (dias trabalhados, saldo, violações) e a mesma tabela, em A4, preto no branco, cabeçalho repetido em cada página. Web: `window.print()` com CSS de impressão que esconde o app. Android: `android.graphics.pdf.PdfDocument`.
- **Android salva** por `ActivityResultContracts.CreateDocument`, sem permissão nova, com a escrita fora da thread principal e aviso se falhar.
- Período sem dias: botões desabilitados. Nenhum dado sai do aparelho.

**Testes:** CSV exato espelhado (4 batidas, 2 batidas, falta, abono com motivo contendo `;`, aspas e `=`, folga, sem finalizar, hoje aberto, total); PDF no Android gera mais de uma página num período de um ano, sem linha perdida.

### Task 2: Feriados (D37)

**Regra.** Feriado funciona como folga naquela data: meta 0, não gera falta, e o que for trabalhado é extra.

- Tabela `feriado(user_id, data, nome)`, chave `(user_id, data)`, `nome` sem ser vazio e com até 60 caracteres. Migration `0006_feriado.sql`; Room versão 4.
- Um registro por data, editável e removível. Não existe chave geral ligada, para nunca recalcular o passado sozinho (D34).
- Função pura espelhada `feriadosNacionais(ano)`: 01/01 Confraternização Universal; Sexta-feira Santa (Páscoa menos 2 dias, algoritmo gregoriano); 21/04 Tiradentes; 01/05 Dia do Trabalho; 07/09 Independência do Brasil; 12/10 Nossa Senhora Aparecida; 02/11 Finados; 15/11 Proclamação da República; 20/11 Dia Nacional de Zumbi e da Consciência Negra; 25/12 Natal. Carnaval e Corpus Christi são ponto facultativo: não entram.
- Perfil ganha o card **Feriados**: lista dos próximos, campo de data e nome para acrescentar, remover, e o botão "Adicionar nacionais", que grava os que faltam de hoje até 31/12 do ano seguinte sem trocar nomes já gravados. Acrescentar uma data passada é permitido e muda só aquele dia, porque é escolha explícita.
- Novo `EstadoDia.FERIADO`, com prioridade folga, feriado, abono. Texto do estado: `feriado`; a folha do dia mostra o nome. A pílula usa o visual de folga e a legenda diz "folga ou feriado". `folga` na folha do dia e na semana trata feriado igual.
- Feriado não conta como início de uso.
- O relatório da Task 1 mostra `feriado` na situação.

**Testes:** Páscoa em 2024, 2025, 2026, 2027 e 2038; feriado sem batida, com batida, com abono, em folga; idempotência de "Adicionar nacionais"; sync ida e volta; migração 3→4; RLS.

### Task 3: Jornada que passa da meia-noite (D38)

**Regra.** A jornada pertence ao dia em que começou.

- Função pura espelhada `jornadaAtual(agora, batidas): data`. Devolve **ontem** se ontem tem INICIO e não tem FIM, se o INICIO foi há menos de 16 horas e se hoje não tem batida. Senão, hoje.
- Esse valor passa a ser o `hoje` do app inteiro (web e Android): botão, saldo, avisos, congelamento da D34. Assim, a jornada em andamento não vira falta nem "sem finalizar" à meia-noite. A data e a hora mostradas no relógio continuam reais; o card indica "Jornada iniciada ontem".
- `baterPonto` grava com `data_jornada` da jornada atual, no app e no repositório.
- Quem esqueceu de finalizar ontem não pode ficar preso: enquanto a jornada for a de ontem, o card oferece também **"Iniciar novo dia"**, que grava INICIO hoje.
- Lançar e corrigir: a hora digitada menor ou igual à da batida anterior vale para o dia seguinte, desde que do INICIO até a última batida haja no máximo 16 horas; fora disso continua o erro de ordem. Vale também para corrigir o INICIO. Hora futura continua recusada. A tela mostra "(dia seguinte)" quando a batida cai em outra data.
- O relatório também marca essas horas com ` (+1)`.
- Remover o `shortcut` da D11 e a limitação correspondente do README.

**Testes:** 22h às 6h com e sem intervalo; virada com o app aberto; 16 h exatas; ontem esquecido; ontem já finalizado; "Iniciar novo dia"; correção que cruza e que deixa de cruzar a meia-noite; erro de digitação 08:00 → 07:00 recusado; nos 3 fusos da suíte web.

### Task 4: Lembretes de ponto no Android (D39)

**Regra.** Notificações locais, desligadas por padrão, guardadas só no aparelho (SharedPreferences), porque dependem da permissão de cada um.

- Função pura `proximoLembrete(agora, dados, prefs): Lembrete?` (só Kotlin), sempre com horário depois de `agora`:
  - **Início:** no horário escolhido (padrão 08:00), em dia com meta e sem folga, feriado ou abono, se ainda não houver INICIO.
  - **Retorno:** a duração escolhida depois da saída para almoço (padrão 60 min, 15 a 180 em passos de 15), se não houver RETORNO.
  - **Fim:** quando o trabalhado atinge a meta, se a jornada está contando e a meta é maior que zero.
- `AlarmManager.setAndAllowWhileIdle`, sem permissão de alarme exato; o Android pode atrasar alguns minutos, e a tela diz isso.
- Um só alarme por vez, reagendado quando os dados ou as preferências mudam, ao disparar, no boot, na troca de hora ou fuso e na atualização do app. Ao disparar, confere de novo com os dados do Room se o lembrete ainda vale antes de notificar.
- Receivers não exportados (salvo o que o sistema exigir), `PendingIntent` imutável, canal próprio, toque abre o app. A notificação não mostra saldo nem horários registrados.
- `POST_NOTIFICATIONS` é pedida só ao ligar. Se negada, a chave volta para desligada e a tela explica como permitir.
- Sair e Excluir conta cancelam o alarme e apagam as preferências.
- Perfil ganha o card **Lembretes** com uma chave por tipo, horário e duração. A web não tem o card.

**Testes:** a função pura em todos os casos acima, incluindo jornada da meia-noite; Robolectric para agendar, cancelar ao sair, notificar e não notificar quando a batida já foi feita.

### Task 5: Web instalável e sem internet (D40)

**Regra.** A web abre e registra sem internet, e envia depois, como o Android.

- `web/manifest.webmanifest`, ícones 192, 512 e maskable a partir da logo, e `web/sw.js`. O service worker guarda só os arquivos do app e o supabase-js do CDN (com a mesma integridade). Rede primeiro para os arquivos do app, cache como reserva; nunca guarda chamadas ao Supabase.
- CSP ganha só `worker-src 'self'` e `manifest-src 'self'`.
- Módulo puro `web/fila.js`: fila compactada por tabela e chave (vale a última operação) e mescla em que o pendente vence a nuvem, com a semântica de `Sync.kt`.
- Cópia local e fila por usuário no `localStorage`. Se a gravação local falhar (cota), a ação falha com aviso: nunca dizer que salvou sem ter salvo.
- Gravar aplica na tela, põe na fila e tenta enviar. Falha de rede mantém na fila; envia de novo ao voltar a conexão, ao abrir e ao voltar para a aba. Recusa definitiva do servidor segue o que o Android faz e avisa.
- Duas abas não podem perder nem duplicar itens da fila (`navigator.locks` e evento `storage`).
- Abrir sem internet com sessão salva mostra a cópia local, mesmo com o token vencido; o token renova quando a rede voltar. Sessão recusada pelo servidor pede login e **mantém** a fila daquele usuário.
- Indicador discreto: "Sem internet" e "N alterações aguardando envio".
- Sair é recusado com alterações pendentes, como no Android, e apaga a cópia local. Excluir conta exige internet e também apaga. Trocar de conta nunca mistura dados.
- Login, cadastro e recuperação continuam exigindo internet, com mensagem clara.
- `docs/deploy.md`: lista dos arquivos novos que o worker do Pages precisa servir e seus tipos MIME. README: remover a limitação "só funciona com internet".

**Testes:** `fila.js` com node:test (compactar, mesclar, DELETE pendente não ressuscita, usuários separados); no navegador, com servidor falso: abrir offline, bater ponto, recarregar ainda offline, voltar a rede, conferir uma única gravação.
