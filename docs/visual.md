# Visual: fonte, paletas e animações (D26–D30)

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
São três paletas, cada uma com modo claro e escuro. O botão Claro/Escuro continua como está, e o Perfil ganha o campo **Paleta**. A escolha fica salva em `config_app.paleta` (`LIMA` | `MARINHO` | `FLORESTA`, padrão `LIMA`) e é sincronizada como o tema (migration `0003_paleta.sql`).

Ordem pedida em cada paleta: 1) cor principal, 2) cor secundária, 3) cor de destaque.

| Paleta | Principal | Secundária | Destaque |
|---|---|---|---|
| Lima (`LIMA`) | preto #161917 | branco #FFFFFF | verde-limão #E4FF4A |
| Marinho (`MARINHO`) | azul-marinho #14213D | creme #FAF3E3 | coral #FF6F59 |
| Floresta (`FLORESTA`) | verde-floresta #1F3D2B | bege-areia #EADFC8 | roxo-elétrico #7C3AED |

Tokens novos:
- `acc`: cor de destaque usada como preenchimento.
- `accT`: cor de destaque para ícones e texto sobre `surface` e `bg`, com contraste ≥ 3:1. No claro, o limão e o coral precisam de um tom mais escuro.

O contraste foi conferido em todos os pares: ink/bg ≥ 9.9, muted/surface ≥ 5.5, onpri/pri ≥ 5.8, accT/surface ≥ 5.0.

| token | lima claro | lima escuro | marinho claro | marinho escuro | floresta claro | floresta escuro |
|---|---|---|---|---|---|---|
| bg | #F2F2F0 | #0C0D0C | #F5EEDF | #0A1222 | #F0E9DA | #0B1610 |
| surface | #FFFFFF | #1A1C1B | #FFFBF3 | #142038 | #FBF8F1 | #16271D |
| soft | #F0F0F0 | #272A28 | #EFE6D3 | #1E2C4A | #EAE1CD | #203428 |
| ink | #161917 | #F3F4F1 | #14213D | #FAF3E3 | #1F3D2B | #EADFC8 |
| muted | #666A67 | #A3A8A4 | #55607A | #A8B0C2 | #566759 | #A9B3A3 |
| line | #8E928F | #5A5E5B | #8A91A3 | #56627C | #8A968C | #55665A |
| div | #E4E5E2 | #2F3230 | #E7DDC8 | #26355A | #E0D6C0 | #28402F |
| pri | #161917 | #E4FF4A | #14213D | #FF6F59 | #1F3D2B | #A78BFA |
| onpri | #FFFFFF | #10130A | #FFFBF3 | #14213D | #FBF8F1 | #160B33 |
| acc | #E4FF4A | #E4FF4A | #FF6F59 | #FF6F59 | #7C3AED | #A78BFA |
| accT | #5C7000 | #E4FF4A | #C2412B | #FF7E6A | #7C3AED | #B49CFB |

Tokens derivados:
- `pill` = `pri`, exceto no Marinho escuro: lá é #FAF3E3 (creme), porque o coral ficava igual à pílula de falta (#FF7A7A).
- `barnow` = `pri` no claro e `acc` no escuro.
- `bar`: #C6C8C5 no lima claro e #9AA09B no lima escuro, como hoje. Nas outras paletas, `line` no claro e `muted` no escuro.
- `scrim` = `bg` com alpha (claro 0xB3, escuro 0x9E).
- `ok`/`bad`/`info`/`warn` e as versões `T` não mudam com a paleta. São cores de significado e ficam como estão hoje no claro e no escuro.
- `sombra` como hoje: 6 no claro, 0 no escuro.

Seletor no Perfil, no card "Tema": abaixo do segmentado Claro/Escuro vem o rótulo "Paleta" e três opções em grupo de rádio (`role=radiogroup` na web, `selectableGroup` + `Role.RadioButton` no Android). Cada opção mostra três bolinhas (principal, secundária, destaque) com borda de 1,5 em `muted` (com `line` a bolinha preta sumia no Lima escuro) e o nome; a selecionada tem a borda de 2 px em `pri`. Alvo de toque ≥ 48 px/dp.

- Foco e seleção: o anel de foco e o de seleção das pílulas usam `accT` em todas as paletas, e não mais `info` (azul).

## D28. Tela inicial
- **Ícones:** todos os ícones da Início usam `accT`: stats, rótulos dos cards (cal, inbox), minis dos Avisos e ícones de botões suaves. A exceção são os ícones dentro de botão primário (fundo `pri`), que seguem `onpri`, porque no escuro `pri` já é a cor de destaque.
- **Barra de meta:** sai a barra de progresso "Meta de … cumprida / Faltam … para a meta" que ficava entre a linha do tempo e o botão de bater ponto, com o texto dela.
- **Linha do tempo:**
  - Cada checkpoint novo surge suave: fade e scale de 0.6 para 1, com ~350 ms de ease-out.
  - O trecho tracejado até o próximo checkpoint fica em movimento contínuo (dash offset animado, ~1 s por ciclo, linear, infinito).
  - O checkpoint ainda não batido não tem nada embaixo (sem "--:--"). Só o círculo vazio aparece.
- **Cards Avisos e Esta semana:**
  - Mesmo espaçamento interno e mesma altura, ocupando a altura da linha.
  - No Esta semana, o mini gráfico de barras desce para o pé do card, na mesma altura do botão "Ver todos" do card Avisos, e não fica mais colado nas horas trabalhadas.

## D29. Login, cadastro e link enviado
Mais visual, sem perder o minimalismo:
- **Marca no topo:** um relógio desenhado (círculo com borda `ink` e um ponteiro na cor de destaque `accT` girando devagar, uma volta a cada ~6 s) ao lado de "Horologium".
- **Fundo:** uma forma orgânica grande e desfocada na cor de destaque `acc` com baixa opacidade (~18%), no canto superior direito, atrás do conteúdo.
- **Card:** entra com fade e slide-up de ~12 px (~300 ms). Ao trocar entre login, cadastro e enviado, o conteúdo faz crossfade.
- **Tela "Verifique seu e-mail":** ícone grande de envelope (~64) num círculo `pri` com o ícone em `onpri`. Um check se desenha (stroke animado, ~500 ms) ao abrir. Abaixo vêm o texto e o botão "Voltar para o login".
- O login usa a paleta salva no aparelho (web: `localStorage` com a última paleta e tema; Android: a `config_app` local). Sem nada salvo, usa Lima e segue o sistema.

## D30. Movimento reduzido
Toda animação respeita a preferência do sistema:
- Web: `@media (prefers-reduced-motion: reduce)` desliga as animações.
- Android: se a escala de animação do sistema for 0, nada se mexe. O Compose já respeita isso nas APIs `animate*`. Animações infinitas precisam checar `Settings.Global.ANIMATOR_DURATION_SCALE`.
