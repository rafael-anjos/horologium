-- Horologium: espelho na nuvem do SQLite local (docs/design.md §5.4). Sem updated_at/deleted: o sync faz DELETE real (D5).
-- Enums gravados como texto com o .name do Kotlin.

create table escala_dia (
  user_id     uuid     not null default auth.uid() references auth.users on delete cascade,
  dia_semana  smallint not null check (dia_semana between 1 and 7), -- ISO: 1 = segunda
  minutos_min int      not null check (minutos_min between 0 and 1440),
  folga       boolean  not null default false,
  primary key (user_id, dia_semana)
);

create table batida (
  id           uuid      primary key,
  user_id      uuid      not null default auth.uid() references auth.users on delete cascade,
  data_jornada date      not null,
  tipo         text      not null check (tipo in ('INICIO', 'SAIDA_ALMOCO', 'RETORNO', 'FIM')),
  horario      timestamp not null, -- LocalDateTime: hora local, sem fuso
  editada      boolean   not null default false
);
create index batida_user_id_data_jornada_idx on batida (user_id, data_jornada);

create table abono (
  user_id uuid not null default auth.uid() references auth.users on delete cascade,
  data    date not null,
  motivo  text not null check (btrim(motivo) <> ''),
  primary key (user_id, data)
);

create table config_violacao (
  user_id    uuid    not null default auth.uid() references auth.users on delete cascade,
  tipo       text    not null check (tipo in ('ALMOCO_ACIMA', 'ALMOCO_ABAIXO', 'EXTRA_ACIMA')),
  limite_min int     not null check (limite_min between 0 and 1440),
  ativa      boolean not null default true,
  primary key (user_id, tipo)
);

create table aviso_lido (
  user_id      uuid not null default auth.uid() references auth.users on delete cascade,
  tipo         text not null check (tipo in ('ALMOCO_ACIMA', 'ALMOCO_ABAIXO', 'EXTRA_ACIMA', 'HORA_FALTA', 'SEM_FINALIZAR')),
  data_jornada date not null,
  primary key (user_id, tipo, data_jornada)
);

create table config_app (
  user_id      uuid     primary key default auth.uid() references auth.users on delete cascade,
  periodo_modo text     not null default 'ULTIMOS_30' check (periodo_modo in ('ULTIMOS_30', 'CUSTOM')),
  dia_ini      smallint not null default 21 check (dia_ini between 1 and 31),
  dia_fim      smallint not null default 20 check (dia_fim between 1 and 31),
  tema         text     not null default 'SISTEMA' check (tema in ('SISTEMA', 'CLARO', 'ESCURO'))
);

-- Cada usuário só vê e altera as próprias linhas (§5.3). (select auth.uid()) é avaliado uma vez por query.
do $$
declare t text;
begin
  foreach t in array array['escala_dia', 'batida', 'abono', 'config_violacao', 'aviso_lido', 'config_app'] loop
    execute format('alter table %I enable row level security', t);
    execute format('create policy dono on %I for all to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()))', t);
    -- revoke também de authenticated: o default privilege do Supabase dá TRUNCATE, que ignora RLS.
    execute format('revoke all on %I from anon, authenticated', t);
    execute format('grant select, insert, update, delete on %I to authenticated', t);
  end loop;
end $$;
