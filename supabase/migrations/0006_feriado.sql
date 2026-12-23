-- D37: feriado conta como folga naquela data (meta zero). Um registro por data.
-- Só acrescenta: apps antigos seguem funcionando sem ler esta tabela.
create table feriado (
  user_id uuid not null default auth.uid() references auth.users on delete cascade,
  data    date not null,
  nome    text not null check (btrim(nome) <> '' and char_length(nome) <= 60),
  primary key (user_id, data)
);

-- Mesmo acesso das outras tabelas (0001).
alter table feriado enable row level security;
create policy dono on feriado for all to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
revoke all on feriado from anon, authenticated;
grant select, insert, update, delete on feriado to authenticated;
