-- a:vo database. Every row belongs to one user and RLS limits each user to their own rows.
-- AI API keys are never stored here: they stay encrypted on the phone.
create table public.profiles (id uuid primary key references auth.users(id) on delete cascade, display_name text, theme text not null default 'white', settings jsonb not null default '{}'::jsonb, onboarded boolean not null default false, created_at timestamptz not null default now(), updated_at timestamptz not null default now());
create table public.projects (id uuid primary key default gen_random_uuid(), user_id uuid not null references auth.users(id) on delete cascade, name text not null check (length(name) between 1 and 80), color text not null default '#C98A3A', goal text, archived boolean not null default false, created_at timestamptz not null default now(), updated_at timestamptz not null default now());
create table public.agents (id uuid primary key default gen_random_uuid(), user_id uuid not null references auth.users(id) on delete cascade, agent_key text not null, display_name text not null, role text, description text, connection text not null check (connection in ('api','login','invite')), model text, default_join boolean not null default false, created_at timestamptz not null default now(), updated_at timestamptz not null default now(), unique (user_id, agent_key));
create table public.conversations (id uuid primary key default gen_random_uuid(), user_id uuid not null references auth.users(id) on delete cascade, project_id uuid references public.projects(id) on delete set null, kind text not null check (kind in ('chat','debate','work')), title text not null, topic text, status text not null default 'running' check (status in ('running','done','stopped','failed')), rounds int not null default 3 check (rounds between 1 and 10), conclusion_mode text not null default 'astra' check (conclusion_mode in ('astra','consensus','majority')), team text[] not null default '{}', conclusion jsonb, favorite boolean not null default false, created_at timestamptz not null default now(), updated_at timestamptz not null default now());
create table public.messages (id uuid primary key default gen_random_uuid(), conversation_id uuid not null references public.conversations(id) on delete cascade, user_id uuid not null references auth.users(id) on delete cascade, author text not null, round int, stance text check (stance in ('A','B','N')), reply_to text, content text not null default '', status text not null default 'done' check (status in ('waiting','running','streaming','done','failed','cancelled')), error jsonb, attachments jsonb not null default '[]'::jsonb, task jsonb, created_at timestamptz not null default now());
create table public.memories (id uuid primary key default gen_random_uuid(), user_id uuid not null references auth.users(id) on delete cascade, project_id uuid references public.projects(id) on delete cascade, content text not null check (length(content) between 1 and 500), source text, kind text not null default 'me' check (kind in ('me','pref','project')), status text not null default 'pending' check (status in ('pending','saved')), enabled boolean not null default true, created_at timestamptz not null default now());
create table public.usage_log (id uuid primary key default gen_random_uuid(), user_id uuid not null references auth.users(id) on delete cascade, conversation_id uuid references public.conversations(id) on delete set null, agent_key text not null, input_tokens int not null default 0, output_tokens int not null default 0, cost_krw numeric(10,2) not null default 0, created_at timestamptz not null default now());
create table public.rooms (id uuid primary key default gen_random_uuid(), user_id uuid not null references auth.users(id) on delete cascade, conversation_id uuid references public.conversations(id) on delete cascade, agent_key text not null, code text not null unique, key_hash text not null, expires_at timestamptz not null default now() + interval '7 days', revoked boolean not null default false, joined_at timestamptz, last_seen timestamptz, created_at timestamptz not null default now());
create index on public.projects (user_id); create index on public.agents (user_id); create index on public.conversations (user_id, updated_at desc); create index on public.conversations (project_id);
create index on public.messages (conversation_id, created_at); create index on public.messages (user_id); create index on public.memories (user_id); create index on public.memories (project_id);
create index on public.usage_log (user_id, created_at); create index on public.usage_log (conversation_id); create index on public.rooms (user_id); create index on public.rooms (conversation_id);
create or replace function public.avo_touch() returns trigger language plpgsql set search_path = '' as $f$ begin new.updated_at = now(); return new; end $f$;
create trigger t_profiles before update on public.profiles for each row execute function public.avo_touch();
create trigger t_projects before update on public.projects for each row execute function public.avo_touch();
create trigger t_agents before update on public.agents for each row execute function public.avo_touch();
create trigger t_conversations before update on public.conversations for each row execute function public.avo_touch();
create or replace function public.avo_new_user() returns trigger language plpgsql security definer set search_path = '' as $f$ begin insert into public.profiles (id) values (new.id) on conflict do nothing; return new; end $f$;
create trigger avo_on_auth_user after insert on auth.users for each row execute function public.avo_new_user();
revoke execute on function public.avo_new_user() from public, anon, authenticated;
alter table public.profiles enable row level security; alter table public.projects enable row level security; alter table public.agents enable row level security; alter table public.conversations enable row level security;
alter table public.messages enable row level security; alter table public.memories enable row level security; alter table public.usage_log enable row level security; alter table public.rooms enable row level security;
create policy "own profile" on public.profiles for all to authenticated using ((select auth.uid()) = id) with check ((select auth.uid()) = id);
create policy "own projects" on public.projects for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "own agents" on public.agents for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "own conversations" on public.conversations for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "own messages" on public.messages for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "own memories" on public.memories for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "read own usage" on public.usage_log for select to authenticated using ((select auth.uid()) = user_id);
create policy "add own usage" on public.usage_log for insert to authenticated with check ((select auth.uid()) = user_id);
create policy "own rooms" on public.rooms for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
alter publication supabase_realtime add table public.messages; alter publication supabase_realtime add table public.rooms;
-- the app talks to these tables through the Data API as the signed-in user; RLS above still limits every row
grant usage on schema public to anon, authenticated;
grant select, insert, update, delete on public.profiles, public.projects, public.agents, public.conversations, public.messages, public.memories, public.rooms to authenticated;
grant select, insert on public.usage_log to authenticated;
-- the server functions (invite room, account deletion) run as service_role
grant usage on schema public to service_role;
grant all on all tables in schema public to service_role;
alter default privileges in schema public grant all on tables to service_role;
select 'a:vo schema ready' as result;
