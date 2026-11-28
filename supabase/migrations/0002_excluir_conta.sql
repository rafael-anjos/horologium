-- Exclusão de conta pelo app (exigência da Play Store). O on delete cascade das 6 tabelas apaga os dados.
-- security definer: authenticated não pode apagar de auth.users; a função só apaga a linha do próprio auth.uid().
-- uid nulo: "id = null" não casa com nenhuma linha, nada é apagado.
create function public.excluir_conta() returns void
  language sql
  security definer
  set search_path = ''
as $$
  delete from auth.users where id = auth.uid();
$$;

-- O Supabase dá EXECUTE em funções novas para public/anon por padrão.
revoke all on function public.excluir_conta() from public, anon;
grant execute on function public.excluir_conta() to authenticated;
