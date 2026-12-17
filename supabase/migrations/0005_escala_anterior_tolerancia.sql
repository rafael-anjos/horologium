-- D34: escala e tolerância que valiam até o dia `ate`, inclusive. Mudar a escala não recalcula dias já realizados.
-- Só acrescenta: escala_dia continua sendo a regra atual, e apps antigos seguem funcionando.
alter table config_app
  add column tolerancia_min int not null default 0 check (tolerancia_min between 0 and 60);

create table escala_anterior (
  user_id        uuid     not null default auth.uid() references auth.users on delete cascade,
  dia_semana     smallint not null check (dia_semana between 1 and 7), -- ISO: 1 = segunda
  ate            date     not null,
  minutos_min    int      not null check (minutos_min between 0 and 1440),
  folga          boolean  not null,
  tolerancia_min int      not null check (tolerancia_min between 0 and 60),
  primary key (user_id, dia_semana, ate)
);

-- Mesmo acesso das outras tabelas (0001).
alter table escala_anterior enable row level security;
create policy dono on escala_anterior for all to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
revoke all on escala_anterior from anon, authenticated;
grant select, insert, update, delete on escala_anterior to authenticated;
