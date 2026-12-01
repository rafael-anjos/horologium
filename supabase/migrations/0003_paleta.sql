-- Paleta de cores escolhida no Perfil (D27). Default = a paleta original; apps antigos que não mandam a coluna continuam funcionando.
alter table config_app
  add column paleta text not null default 'LIMA' check (paleta in ('LIMA', 'MARINHO', 'FLORESTA'));
