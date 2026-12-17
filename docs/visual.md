# Visual: fonte, paletas e animações (D26–D33)

Vale para o Android e para a web. Os dois precisam ficar iguais.

## D26. Fonte: Manrope (SIL Open Font License 1.1)
- Origem: https://github.com/google/fonts/tree/main/ofl/manrope. A licença OFL permite embutir a fonte no app e na web, inclusive em app comercial. Basta manter o aviso de licença junto (`OFL-Manrope.txt`).
- Uma família para tudo, no lugar de Cabinet Grotesk e Clash Display, que tinham licença incerta.
  - **Display** (relógio, números grandes, `h1`, `.stat b`, `.list .dt`): Manrope 300 (Light), letter-spacing -0.02em.
  - **Corpo:** Manrope 500. Títulos e rótulos fortes: 700.
- Arquivos:
  - Android: `res/font/manrope_300.ttf`, `manrope_400.ttf`, `manrope_500.ttf` e `manrope_700.ttf`, instâncias estáticas da fonte variável.
  - Web: woff2 variável (eixo `wght` 200–800), só com os caracteres latinos, embutido em base64 no `@font-face` (a CSP só permite `font-src data:`).

## D27. Paletas
São seis paletas, cada uma com modo claro e escuro. O botão Claro/Escuro é separado do campo **Paleta**, no Perfil. A escolha fica salva em `config_app.paleta` (padrão `LIMA`) e é sincronizada como o tema (migrations `0003_paleta.sql` e `0004_paletas_novas.sql`). App antigo que recebe uma paleta desconhecida usa Lima.

Ordem em cada paleta: 1) cor principal, 2) cor secundária, 3) cor de destaque.

| Paleta | Principal | Secundária | Destaque |
|---|---|---|---|
| Lima (`LIMA`) | preto #161917 | branco #FFFFFF | verde-limão #E4FF4A |
| Marinho (`MARINHO`) | azul-marinho #14213D | creme #FAF3E3 | coral #FF6F59 |
| Floresta (`FLORESTA`) | verde-floresta #1F3D2B | bege-areia #EADFC8 | roxo-elétrico #7C3AED |
| Oceano (`OCEANO`) | petróleo #0B3C49 | gelo #DCEDEC | amarelo-sol #FFC93C |
| Vinho (`VINHO`) | vinho #4A1130 | rosa-claro #F8E4EB | azul-céu #6CCBFF |
| Cobalto (`COBALTO`) | cobalto #1B2CC1 | lavanda #E2E7FB | pink #FF5DA2 |

Cada cor tem uma função, e ela é a mesma nas seis paletas:
- **Principal** (`hero`/`onhero`, `pri`/`onpri`): o card de hoje inteiro, a aba ativa, a opção selecionada, a chave ligada e os dias trabalhados.
- **Secundária** (`bg`, `surface`, `soft`): o fundo e os outros cards.
- **Destaque** (`acc`/`onacc`): a tecla principal, o progresso da linha do tempo, o dia de hoje e o aviso de batida. `accT` é a versão para ícone e texto; `tint` é o tom claro, usado nas teclas de apoio, nos selos de ícone e no card de saldo.
- `ok`, `bad`, `info` e `warn` são cores de significado e não mudam com a paleta.

| token | lima claro | lima escuro | marinho claro | marinho escuro | floresta claro | floresta escuro | oceano claro | oceano escuro | vinho claro | vinho escuro | cobalto claro | cobalto escuro |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| bg | #F2F2F0 | #0C0D0C | #F5EEDF | #0A1222 | #F0E9DA | #0B1610 | #DCEDEC | #061C22 | #F8E4EB | #1C0711 | #E2E7FB | #0A0D2B |
| surface | #FFFFFF | #1A1C1B | #FFFBF3 | #142038 | #FBF8F1 | #16271D | #F7FCFB | #0E2B33 | #FFF8FA | #2C0F1D | #FAFBFF | #141942 |
| soft | #EDEEEA | #272A28 | #EFE6D3 | #1E2C4A | #EAE1CD | #203428 | #E0EFEE | #163A44 | #F5E2E9 | #3E1729 | #E7EAFB | #1F2659 |
| ink | #161917 | #F3F4F1 | #14213D | #FAF3E3 | #1F3D2B | #EADFC8 | #0B3C49 | #E3F2F1 | #4A1130 | #FBE9EF | #131B5E | #E9ECFB |
| muted | #5F6360 | #A3A8A4 | #55607A | #A8B0C2 | #566759 | #A9B3A3 | #456169 | #9DB8BC | #755063 | #C5A3B1 | #515988 | #A7AED6 |
| line | #8E928F | #6B706C | #8A91A3 | #66728C | #859187 | #64756A | #7C959B | #5F8088 | #A58593 | #8A6375 | #868DB7 | #6A72A8 |
| div | #E4E5E2 | #2F3230 | #E7DDC8 | #26355A | #E0D6C0 | #28402F | #CBE0DF | #1C4450 | #EFD5DF | #481C30 | #D3D9F5 | #283070 |
| hero | #161917 | #30362A | #14213D | #27457F | #1F3D2B | #27543A | #0B3C49 | #11606F | #4A1130 | #7D2150 | #1B2CC1 | #2936BE |
| onhero | #FFFFFF | #F3F4F1 | #FAF3E3 | #FAF3E3 | #F6EFDF | #F6EFDF | #E3F2F1 | #E9F7F6 | #FBE9EF | #FBE9EF | #F1F3FF | #F1F3FF |
| acc | #E4FF4A | #E4FF4A | #FF6F59 | #FF6F59 | #7C3AED | #A78BFA | #FFC93C | #FFC93C | #6CCBFF | #6CCBFF | #FF5DA2 | #FF5DA2 |
| onacc | #161917 | #161917 | #14213D | #14213D | #FFFFFF | #160B33 | #0B3C49 | #0B3C49 | #3A0B25 | #3A0B25 | #14103A | #14103A |
| accT | #566900 | #E4FF4A | #B83A25 | #FF8B78 | #6D28D9 | #BBA6FC | #7A5400 | #FFC93C | #0A5F8C | #7FD2FF | #B5135C | #FF8ABB |
| tint | #F4FFB3 | #424924 | #FFDFD4 | #48313F | #E7DAF0 | #393F52 | #FAEBBA | #3E4B35 | #D3EAFC | #3A384F | #FBDBEC | #482857 |
| pill | #161917 | #E4FF4A | #14213D | #FAF3E3 | #1F3D2B | #A78BFA | #0B3C49 | #FFC93C | #4A1130 | #6CCBFF | #1B2CC1 | #DDE2FF |
| bar | #B9BCB7 | #7C827D | #B4B7C0 | #7F89A0 | #AEB6A8 | #7B8A7C | #A3BCC0 | #74959B | #CBB0BC | #99788A | #B3B9DE | #7B83B8 |

Tokens derivados:
- `pri`/`onpri` = `hero`/`onhero` no claro e `acc`/`onacc` no escuro.
- `edge` (espessura da tecla) = 68% de `acc` com preto; `tedge` = 84% de `tint` com preto.
- `pill` = `pri`, exceto no Marinho e no Cobalto escuros: coral e rosa ficavam iguais à pílula de falta (#FF7A7A).
- Dentro do card de hoje os mesmos nomes valem sobre `hero` (web: `.hero`; Android: `noHero()`): texto `onhero`, texto discreto 78% de `onhero`, superfície suave 16% de `onhero`. No Floresta claro o destaque ali é #A78BFA com texto #160B33, porque o roxo elétrico some sobre o verde.
- `scrim` = `bg` com 70% no claro e 62% no escuro. Sombra só no claro.

Contraste conferido nas 12 combinações: texto ≥ 4,5:1, pílula e contorno ≥ 3:1 (`CoresTest` cobre os pares de texto no Android).

Seletor no Perfil: grupo de rádio com duas linhas de três. Cada opção é uma miniatura com o fundo na cor principal, o nome na secundária e uma tecla no destaque. A selecionada tem um anel `accT`. Foco e seleção usam `accT` em todo o app.

## D28. Tela inicial
- **Card de hoje:** todo na cor principal. É a peça mais forte da tela; os outros cards ficam quietos.
- **Ícones:** ficam em selos redondos `tint` com o ícone em `accT`. O selo do saldo é invertido (`acc` com `onacc`). Dentro de tecla, o ícone segue o texto.
- **Barra de meta:** sai a barra de progresso "Meta de … cumprida / Faltam … para a meta" que ficava entre a linha do tempo e o botão de bater ponto, com o texto dela.
- **Linha do tempo:**
  - Ao bater ponto, a linha avança até o novo checkpoint (300 ms), o ponto salta com um eco e a hora é carimbada.
  - O trecho tracejado até o próximo checkpoint fica em movimento contínuo (dash offset animado, ~1 s por ciclo, linear, infinito).
  - O checkpoint ainda não batido não tem nada embaixo (sem "--:--"). Só o círculo vazio aparece.
- **Cards Avisos e Esta semana:**
  - Mesmo espaçamento interno e mesma altura, ocupando a altura da linha.
  - No Esta semana, o mini gráfico de barras desce para o pé do card, na mesma altura do botão "Ver todos" do card Avisos, e não fica mais colado nas horas trabalhadas.

## D29. Telas de acesso
Entrar, criar conta, esqueci a senha, link enviado e (só na web) nova senha. São sempre **Lima claro**, seja qual for a paleta da conta; as cores da conta entram junto com o app.
- **Céu em cima, folha embaixo:** o topo é um céu `hero` com a constelação em `hacc`; o formulário fica numa folha `surface` de cantos de 34 px. A partir de 860 px, na web, os dois ficam lado a lado.
- **A constelação conta em que tela você está:** relógio para entrar e criar conta, chave para esqueci a senha, carta para link enviado. São as mesmas 6 estrelas, que se movem de uma figura para a outra em 800 ms.
- **Criar conta:** a senha pede no mínimo 6 caracteres e a constelação tem 6 estrelas. Cada caractere acende uma, no céu e no medidor, que também diz em texto quantos faltam.
- **Enquanto a rede responde**, a figura gira.
- **Esqueci a senha** é uma tela própria e leva o e-mail já digitado. O link enviado lembra de procurar na caixa de spam.

## D30. Movimento reduzido
Toda animação respeita a preferência do sistema:
- Web: `@media (prefers-reduced-motion: reduce)` desliga as animações.
- Android: se a escala de animação do sistema for 0, nada se mexe. O Compose já respeita isso nas APIs `animate*`. Animações infinitas precisam checar `Settings.Global.ANIMATOR_DURATION_SCALE`.

## D31. Movimento
O app é um relógio de ponto, então os botões são teclas. O movimento responde ao toque; sem toque, só se mexem os dois-pontos do relógio, o tracejado até a próxima batida e o céu das telas de acesso (uma volta em 4 minutos).
- **Tecla** (`.btn`, `.ib`; `Botao`, `BotaoIcone`): tem 5 px de espessura (3 px nas redondas), afunda em 70 ms e volta com mola. Fica embaixo por pelo menos 110 ms na web, e no Android desce sempre até o fim, para aparecer também num toque rápido. Desabilitada, fica travada embaixo.
- **Cards tocáveis, dias e opções de paleta** encolhem no toque.
- **Segmentado:** o marcador desliza da opção anterior para a nova. **Aba:** o rótulo abre e fecha.
- **Ajuste com + e −:** o valor novo entra por baixo no + e por cima no −.
- **Abertura:** uma vez por entrada no app, os dias do período surgem em ordem e as barras da semana crescem.
- **Trocar paleta ou tema:** na web, a cor nova se abre em círculo a partir do toque (View Transitions; sem suporte, troca direto). No Android a troca é direta.
- **Folha e aviso** entram e saem com movimento.
- **Onda do toque:** só em botões que a recortam (`overflow:hidden`). Solta, ela tem 680 px e alarga a página no celular.
- D30 vale para tudo: com movimento reduzido na web, a tecla apertada só escurece.

## D32. Marca
A logo é um relógio marcando 8 em ponto, desenhado como constelação: Horologium, o Relógio de Pêndulo, existe no céu do hemisfério sul. A estrela principal fica no 12 e a linha das outras forma os ponteiros.
- Cores: fundo #161917, aro branco, estrela e ponteiros #E4FF4A.
- No céu das telas de acesso aparecem as 6 estrelas; no ícone, a versão reduzida, que se lê a 16 px.
- Arquivos: `web/favicon.svg`, `web/icone-180.png`, `docs/marca/play-store-512.png` (ficha da Play Store) e o ícone adaptável do Android, que também serve de monocromático.
- As formas ficam em `web/ceu.js` e `ui/login/Ceu.kt`, com as mesmas coordenadas num quadro de 100×100. Ao mudar uma, mude a outra.

## D33. Campos
O campo é o contrário da tecla: a tecla afunda quando apertada, o campo sobe quando recebe foco.
- Parado: encaixe `soft` de 62 px, cantos de 20 px, selo com o ícone e o rótulo dentro.
- Com foco: sobe 3 px, mostra a borda de baixo em `acc`, o rótulo encolhe para cima e o selo acende.
- Com erro: borda, rótulo e selo em `badT`; na web o campo também balança. O texto do erro continua embaixo.
- Nas telas de acesso, o selo fica aceso quando o valor serve. Senha tem o botão de mostrar.
- Vale para o app todo: data e período no Histórico, motivo do abono e, na web, o horário. No Android o horário usa o seletor do sistema.
