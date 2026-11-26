-- =====================================================================
--  ECO · Configuración de Supabase (clasificación mundial)
--  Pega TODO este archivo en Supabase > SQL Editor y pulsa "Run".
--  Antes, activa: Authentication > Sign In / Providers > "Allow anonymous sign-ins".
-- =====================================================================

-- 1) Perfiles: un nickname único por cuenta anónima
create table if not exists public.profiles (
  id         uuid primary key references auth.users(id) on delete cascade,
  nickname   text not null check (char_length(nickname) between 3 and 12 and nickname ~ '^[A-Za-z0-9_ñÑ]+$'),
  created_at timestamptz not null default now()
);
-- Único sin distinguir mayúsculas ("Santi" y "santi" cuentan como el mismo)
create unique index if not exists profiles_nickname_lower_idx on public.profiles (lower(nickname));

-- 2) Récords de la Arena Imposible (uno por jugador: su mejor marca)
create table if not exists public.scores (
  user_id    uuid primary key references public.profiles(id) on delete cascade,
  best       int  not null default 0 check (best between 0 and 1000),
  updated_at timestamptz not null default now()
);

-- 3) Seguridad (Row Level Security): cada uno solo toca lo suyo
alter table public.profiles enable row level security;
alter table public.scores   enable row level security;

drop policy if exists "perfiles visibles"   on public.profiles;
drop policy if exists "crear mi perfil"     on public.profiles;
drop policy if exists "cambiar mi nickname" on public.profiles;
drop policy if exists "records visibles"    on public.scores;

-- Permisos de la API (por si el proyecto se creó sin "dar acceso automático a las tablas nuevas")
grant usage on schema public to anon, authenticated;
grant select on public.profiles to anon, authenticated;
grant insert (id, nickname) on public.profiles to authenticated;
grant update (nickname) on public.profiles to authenticated;
grant select on public.scores to anon, authenticated;

create policy "perfiles visibles"   on public.profiles for select using (true);
create policy "crear mi perfil"     on public.profiles for insert to authenticated with check (auth.uid() = id);
create policy "cambiar mi nickname" on public.profiles for update to authenticated using (auth.uid() = id) with check (auth.uid() = id);
create policy "records visibles"    on public.scores   for select using (true);
-- Ojo: NO hay política para escribir en "scores". Solo se puede a través de la función de abajo,
-- que comprueba que la puntuación sea razonable.

-- 4) Subir un récord (solo guarda si es mejor que el anterior)
create or replace function public.submit_score(p_score int)
returns int
language plpgsql
security definer
set search_path = public
as $$
declare
  v_best int;
  v_last timestamptz;
begin
  if auth.uid() is null then
    raise exception 'Sin sesión';
  end if;
  if p_score < 0 or p_score > 1000 then
    raise exception 'Puntuación no válida';
  end if;
  if not exists (select 1 from profiles where id = auth.uid()) then
    raise exception 'Primero hay que elegir nickname';
  end if;

  select updated_at into v_last from scores where user_id = auth.uid();
  if v_last is not null and v_last > now() - interval '5 seconds' then
    raise exception 'Demasiado rápido';   -- frena a quien intente enviar muchas puntuaciones seguidas
  end if;

  insert into scores (user_id, best) values (auth.uid(), p_score)
  on conflict (user_id) do update
    set best = greatest(scores.best, excluded.best),
        updated_at = now();

  select best into v_best from scores where user_id = auth.uid();
  return v_best;
end;
$$;

revoke all on function public.submit_score(int) from public, anon;
grant execute on function public.submit_score(int) to authenticated;

-- 5) La clasificación (solo nickname y estrellas; nunca datos de la cuenta)
create or replace view public.leaderboard
with (security_invoker = on) as
  select p.nickname, s.best, s.updated_at
  from scores s
  join profiles p on p.id = s.user_id
  where s.best > 0;

grant select on public.leaderboard to anon, authenticated;

-- 6) Tu puesto en la clasificación
create or replace function public.my_rank()
returns int
language sql
stable
security definer
set search_path = public
as $$
  select case
           when me.best is null then null
           else (select count(*)::int + 1 from scores o where o.best > me.best)
         end
  from (select (select best from scores where user_id = auth.uid()) as best) me;
$$;

revoke all on function public.my_rank() from public, anon;
grant execute on function public.my_rank() to authenticated;
