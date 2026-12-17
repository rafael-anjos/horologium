-- Três paletas novas (D27). Só amplia a lista aceita: nenhuma linha existente deixa de valer.
alter table config_app
  drop constraint config_app_paleta_check,
  add constraint config_app_paleta_check check (paleta in ('LIMA', 'MARINHO', 'FLORESTA', 'OCEANO', 'VINHO', 'COBALTO'));
