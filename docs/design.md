# Controle de Ponto Pessoal — Documento de Design (v0.2, 24/11/2026)

Fonte: https://claude.ai/artifact/2vtryzFWRnU2thxUK5DeJk · Protótipo visual aprovado: `docs/prototype.html`.
Decisão do MVP: Kotlin + Jetpack Compose + Room (no lugar de Flutter/sqflite); Supabase mantido como nuvem.

## 1. Visão geral
App mobile pessoal para controle de jornada. O usuário registra entrada e saída; o app calcula horas extras, horas faltas e violações definidas por ele. Meta: Play Store, app muito intuitivo.

## 2. Objetivos
- Registrar batidas de forma rápida e simples.
- Calcular automaticamente o saldo entre extras e faltas.
- Alertar sobre violações configuradas (ex.: almoço acima de 2h).
- Preservar os dados mesmo se o app for desinstalado.
- Intuitivo sem tutorial.

## 3. Escopo
Dentro: batidas (início, saída almoço, retorno, fim); escala semanal com horas mínimas por dia e folga; extras e faltas contadas separadamente com saldo; falta automática para dia da escala sem registro; abono com motivo; violações predeterminadas com limite ajustável e aviso de jornada sem finalizar; backup/sync na nuvem.
Fora: múltiplos dispositivos; backend Node.js; dados de terceiros.

## 4. Regras de negócio
4.1 Escala: por dia da semana, horas mínimas ou "Folga" (ex.: seg–sex 8h, sáb 4h, dom folga). Folga não gera falta.
- **D34. Mudar a escala não recalcula o passado.** A regra nova vale a partir de hoje (ou de amanhã, se a jornada de hoje já foi encerrada). A regra antiga fica em `escala_anterior`, válida até o dia `ate`; só a primeira mudança do dia a guarda. Sem nenhum dia realizado, a mudança vale para tudo: é a conta nova ainda acertando a escala.
- **D37. Feriado funciona como folga naquela data:** meta 0, sem falta, e o que for trabalhado é extra. Um registro por data, com nome (até 60 caracteres); gravar de novo a mesma data troca o nome. "Adicionar nacionais", no Perfil, grava os que faltam de hoje (ou de amanhã, se a jornada de hoje já foi encerrada, como na D34) até 31/12 do ano seguinte, sem trocar nomes já gravados; Carnaval e Corpus Christi são ponto facultativo e não entram. Não há chave geral ligada: só muda o dia que a pessoa escolheu, inclusive no passado (D34). Feriado não conta como início de uso. Em dia de folga o estado continua folga; abono em feriado é permitido.
4.2 Extras e faltas:
- Saldo do dia = trabalhadas − mínimas da escala. Extras e faltas separadas; app exibe o saldo.
- Trabalhadas contam só intervalos fechados: início→saída almoço e retorno→fim. Intervalo sem a batida que o fecha não conta.
- Dia da escala sem nenhuma batida gera as horas mínimas como falta, automaticamente (sábado 4h não trabalhado = 4h de falta).
- A falta é calculada, não gravada.
- **D35. Tolerância por dia**, de 0 a 60 min em passos de 5 (padrão 0, no Perfil). Diferença até o limite não conta como extra nem falta; acima dele conta inteira. Dia da escala sem batida é falta cheia. Mudar a tolerância segue a D34: não mexe em dias já realizados.
4.3 Abono: dia abonado com motivo deixa de gerar falta.
4.4 Violações: tipos fixos, usuário ajusta o limite. App avisa toda vez que uma jornada descumpre um limite.
- Almoço acima de X (padrão 2h). Almoço abaixo de X (padrão 1h). Extra por jornada acima de X (padrão 2h).
4.5 Batidas: após o início, o usuário escolhe a próxima: saída para almoço ou finalizar. Sábado (início e fim) e semana (4 batidas) usam o mesmo mecanismo.
- Jornada sem finalizar: no dia seguinte (D38: quando ela deixa de estar em andamento) o app avisa. Enquanto isso, o dia conta só intervalos fechados.
- **D38. A jornada pertence ao dia em que começou.** Enquanto a de ontem tem início, não tem fim, começou há menos de 16 h e hoje não tem batida, ela é o "hoje" do app inteiro: botão, saldo, avisos, telas e D34. O dia real de hoje fica como futuro. O relógio e a data do card continuam reais, com "Jornada iniciada ontem" e o botão "Iniciar novo dia", que pede confirmação, grava o início hoje e deixa a de ontem sem finalizar; desfazer essa batida devolve a jornada de ontem. Finalizar depois da meia-noite passa a tela para hoje, então o aviso da batida traz "Jornada de ontem finalizada" e o total. Nada disso é gravado: `jornadaAtual` calcula na virada do dia, ao completar 16 h, ao voltar ao app e a cada mudança nos dados. No toque, data da jornada e horário saem do mesmo instante.
- D38, lançar e corrigir: a hora menor ou igual à da batida anterior vale para o dia seguinte, e a folha do dia já mostra isso antes de salvar. Cada recusa tem a sua mensagem (`erroAoLancar`): batidas fora de ordem; jornada que cruza a meia-noite com mais de 16 h do início à batida lançada ou corrigida (ao corrigir o início, até a última; na mesma data não há limite); jornada que entra na do dia vizinho (a batida lançada ou corrigida depois da primeira do dia seguinte, ou início antes da última do dia anterior; horários iguais valem). Só a batida corrigida muda. O limite e a vizinha não contam para o botão nem para o que já está gravado. Batida em outra data aparece com "(dia seguinte)" e, no relatório, com ` (+1)`.
- O usuário pode alterar o horário de qualquer batida e lançar finalização retroativa. O dia é recalculado.
- Toda batida alterada ou lançada retroativamente recebe a marca "editada".
4.6 Relatório:
- **D36. O Histórico exporta o período da tela em PDF ou planilha (CSV)**, sem depender do filtro Todos/Extras/Faltas. Uma linha por dia, do início até o fim ou hoje (o que vier primeiro), em ordem crescente, sem dias anteriores ao uso, mais a linha Total (trabalhado e saldo). CSV: UTF-8 com BOM, `;`, CRLF, aspas do RFC 4180; motivo que comece com `=`, `+`, `-`, `@`, tab ou CR ganha `'` na frente, para não executar como fórmula. PDF: A4, preto no branco, com período, resumo e cabeçalho em cada página (web: impressão do navegador; Android: `PdfDocument`). Arquivo `horologium-<inicio>-a-<fim>`. Gerado no aparelho; nada é enviado. Período sem dias: botões desabilitados.
4.7 Lembretes (só Android):
- **D39. Notificações locais, desligadas por padrão e guardadas só no aparelho**, em `SharedPreferences`, fora do sync e do backup, porque dependem da permissão de cada um. Três chaves no Perfil: **início**, no horário escolhido (padrão 08:00), em dia com meta e sem folga, feriado ou abono, se ainda não houver início; **retorno**, a duração escolhida depois da saída para o intervalo (padrão 60 min, de 15 a 180 em passos de 15); **fim**, quando o trabalhado atinge a meta, se a jornada está contando e a meta é maior que zero.
- `proximoLembrete` é função pura e devolve o próximo horário depois de agora, até 366 dias à frente. "Hoje" é a jornada em andamento (D38), e um lembrete só vale se, no horário dele, a jornada dele ainda for a atual: o de início não toca no meio da jornada que veio de ontem, e o de retorno ou fim não toca depois das 16 h.
- Só o próximo lembrete fica armado, em dois alarmes, sem permissão de alarme exato: `setWindow` com janela de 10 min (pontual com o aparelho em uso) e `setAndAllowWhileIdle` (passa pelo repouso, mas pode atrasar bem mais). O que chegar primeiro notifica, e os dois são trocados ou cancelados juntos. A tela diz que costuma chegar em até 10 minutos e que, em repouso ou economia de bateria, pode demorar mais. São rearmados quando os dados mudam (inclusive pelo sync, sem tela aberta) ou as preferências mudam, ao disparar, no boot, na troca de hora ou fuso e na atualização do app.
- Em cada um desses momentos os dados e as preferências são relidos. Lembrete vencido sai se ainda valer e se a jornada dele ainda for a atual, com qualquer atraso, também ao religar o aparelho. Cada lembrete avisa uma vez só: o último notificado e o último armado ficam guardados no aparelho. Lembrete ligado ou alterado, ou batida lançada, com o horário já passado não avisa na hora. A notificação sai da tela quando a batida é feita, quando o lembrete deixa de valer ou no fim da jornada.
- Na hora que se repete no fim do horário de verão, vale a primeira passagem; se ela já foi, a segunda.
- A notificação traz só um texto fixo, sem saldo nem horários registrados, também na tela de bloqueio. Tocar abre o app.
- `POST_NOTIFICATIONS` (Android 13 ou mais novo) só é pedida ao ligar uma chave; negada, a chave continua desligada. Com as notificações bloqueadas, o card explica e abre as configurações do Android; as chaves já ligadas ficam como estão e voltam a valer ao liberar.
- Sair, Excluir conta e sessão encerrada cancelam os alarmes, apagam as preferências e tiram a notificação da tela.

4.8 Web instalável e sem internet:
- **D40. A web abre e registra sem internet, e envia depois, como o Android** (substitui a D20). Cópia dos dados e fila ficam no `localStorage`, numa chave por conta. Cada ação relê a cópia, valida a regra e grava tudo de uma vez; se não couber, nada muda e a pessoa é avisada.
- `fila.js` segue o `Sync.kt`: uma pendência por linha (vale a última), enviada em ordem; o pendente vence a nuvem, inclusive exclusão. A nova tentativa reusa o id da batida. Batida que a nuvem já tem (23505) sai da fila, vale a da nuvem e aparece "Essa batida já estava salva.".
- Envia a cada ação, ao abrir, ao voltar para a aba, quando a conexão volta e a cada 30 s enquanto falhar. Recusa definitiva avisa e continua na fila, segurando as seguintes, como no Android.
- Duas abas: `navigator.locks` serializa as gravações e deixa só uma aba enviar ou puxar por vez; o evento `storage` redesenha a outra. Como o `localStorage` chega às outras abas com atraso, uma versão no Cache API diz quando a leitura está em dia.
- Sessão salva abre a cópia local, mesmo com o token vencido. Sessão recusada pede login e mantém a cópia só se houver pendência. Cada pedido leva o token da conta dona da fila: trocar de conta em outra aba não mistura dados.
- No topo da tela: "Sem internet" e "N alterações aguardando envio". Sair só com a fila vazia, e apaga a cópia local. Excluir conta exige internet e apaga a cópia.
- `sw.js`: abrir a página busca os arquivos na rede (os ícones, só quando o `sw.js` muda) e troca o conjunto guardado inteiro; sem rede, ou depois de 5 s, abre o guardado. Guarda só os arquivos do app e o supabase-js, nunca chamadas ao Supabase.

## 5. Arquitetura
5.2 SQLite é a fonte de verdade. Uma fila de sync envia alterações direto ao Supabase. Ao reinstalar, o app recupera a cópia da nuvem. Um único celular: sem resolução de conflitos.
5.3 Até 100 mil usuários; cada usuário só vê os próprios dados.
5.4 Modelo de dados — o app guarda só escala, batidas, abonos, feriados e configurações; o resto é calculado.

| Tabela | O que guarda |
|---|---|
| escala_dia | Dia da semana, horas mínimas (min) e se é folga |
| escala_anterior | Escala e tolerância que valeram até uma data (D34) |
| batida | Data da jornada, tipo (início, saída almoço, retorno, fim), horário e marca editada |
| abono | Data e motivo |
| feriado | Data e nome (D37) |
| config_violacao | Tipo (almoco_acima, almoco_abaixo, extra_acima), limite em min e se está ativa |
| fila_sync | O que mudou e ainda não subiu |
| aviso_lido | Tipo do aviso e data da jornada, só para avisos lidos |
| config_app | Período dos cards da tela inicial (padrão 30 dias), tema, paleta e tolerância |

Padrões: almoço acima 120, abaixo 60, extra acima 120. A data da jornada fica gravada na batida (não derivada do horário), para o dia não mudar ao editar perto da meia-noite.
Nunca gravado: trabalhadas, saldo, extras/faltas do dia; falta automática (dia da escala, sem folga, sem feriado, sem abono, sem batida); jornada sem finalizar; violações (almoço só avaliado com saída e retorno; extra avaliada por jornada).

5.5 Estado do dia (pílula), primeira condição que se aplicar:
1. É hoje → borda azul
2. Folga na escala → cinza tracejada
3. Feriado → igual à folga
4. Abono lançado → cinza
5. Dia da escala sem batida e sem abono → vermelha cheia
6. Trabalhado, saldo positivo → preta com borda verde
7. Trabalhado, saldo negativo → preta com borda vermelha
8. Trabalhado, saldo zero → preta

Inbox: três tipos de aviso — violação, hora falta na última jornada encerrada, jornada sem finalizar. Não lidos se acumulam. O app calcula os avisos e guarda só o lido (tipo + data); se uma correção faz o aviso deixar de valer, ele some.

## 6. UX
- Registrar batida com o mínimo de toques. Saldo, faltas e violações visíveis na tela principal. Configuração simples.
6.1 Tela inicial: topo com horário, dia da semana, data e botão central de batida. Sem jornada aberta, a primeira batida é o início. Depois do início, dois botões lado a lado: "Almoço" e "Finalizar". Depois da saída, só "Retorno"; depois dele, só "Finalizar". Três cards: saldo, dias trabalhados, violações no período (padrão 30 dias). Card do período com uma pílula por dia e total de dias trabalhados. Dois cards: inbox de avisos e minigráfico de barras da semana. Navegação inferior: início, histórico, perfil.
6.2 Fluxo: detalhes sobem como cards sobrepostos com fundo translúcido e borrado.
- Pílula → detalhe do dia; "ver todas" → avisos; card da semana → detalhe das horas.
- Detalhe do dia: componente único (aberto por pílula, aviso ou histórico). Permite abono, corrigir batida e lançar batida. Toda alteração recebe "editada"; ordem impossível de batidas é rejeitada (ex.: retorno antes da saída).
- Avisos: não lidos primeiro. Tocar leva ao dia e marca como lido.
- Histórico: consulta por dia, mês, ano ou período; cada dia abre o detalhe; exporta PDF e planilha (D36).
- Perfil: escala, tolerância, feriados (os próximos 5, ou todos), violações, lembretes (só Android, D39), período dos cards, tema (claro/escuro) e paleta.
6.3 Visual: claro = fundo cinza muito claro, cards brancos bem arredondados, sombra suave, botões como teclas na cor de destaque, tipografia em dois níveis (rótulo pequeno cinza, número grande). Verde, vermelho e azul só para status. Navegação em pílula flutuante com aba ativa em cápsula. Escuro com verde-limão (#E4FF4A) de destaque. Fonte Manrope, seis paletas (Lima, Marinho, Floresta, Oceano, Vinho, Cobalto) com claro e escuro e as animações: ver [visual.md](visual.md) (D26–D33).
