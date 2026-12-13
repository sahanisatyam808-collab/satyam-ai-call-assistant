create table if not exists public.assistant_chats (
    id uuid primary key,
    owner_id uuid not null references auth.users (id) on delete cascade,
    title text not null,
    updated_at timestamptz not null,
    turns jsonb not null default '[]'::jsonb,
    constraint assistant_chats_turns_array check (jsonb_typeof(turns) = 'array')
);

alter table public.assistant_chats enable row level security;

grant select, insert, update, delete on public.assistant_chats to authenticated;

drop policy if exists "Users can read their own assistant chats" on public.assistant_chats;
create policy "Users can read their own assistant chats"
    on public.assistant_chats for select
    to authenticated
    using (owner_id = (select auth.uid()));

drop policy if exists "Users can create their own assistant chats" on public.assistant_chats;
create policy "Users can create their own assistant chats"
    on public.assistant_chats for insert
    to authenticated
    with check (owner_id = (select auth.uid()));

drop policy if exists "Users can update their own assistant chats" on public.assistant_chats;
create policy "Users can update their own assistant chats"
    on public.assistant_chats for update
    to authenticated
    using (owner_id = (select auth.uid()))
    with check (owner_id = (select auth.uid()));

drop policy if exists "Users can delete their own assistant chats" on public.assistant_chats;
create policy "Users can delete their own assistant chats"
    on public.assistant_chats for delete
    to authenticated
    using (owner_id = (select auth.uid()));

create table if not exists public.assistant_sessions (
    id text primary key,
    owner_id uuid not null references auth.users (id) on delete cascade,
    started_at timestamptz not null,
    duration_seconds bigint not null check (duration_seconds >= 0),
    exchange_count integer not null check (exchange_count >= 0),
    audio_only boolean not null default false
);

alter table public.assistant_sessions enable row level security;

grant select, insert, update, delete on public.assistant_sessions to authenticated;

drop policy if exists "Users can read their own assistant sessions" on public.assistant_sessions;
create policy "Users can read their own assistant sessions"
    on public.assistant_sessions for select
    to authenticated
    using (owner_id = (select auth.uid()));

drop policy if exists "Users can create their own assistant sessions" on public.assistant_sessions;
create policy "Users can create their own assistant sessions"
    on public.assistant_sessions for insert
    to authenticated
    with check (owner_id = (select auth.uid()));

drop policy if exists "Users can update their own assistant sessions" on public.assistant_sessions;
create policy "Users can update their own assistant sessions"
    on public.assistant_sessions for update
    to authenticated
    using (owner_id = (select auth.uid()))
    with check (owner_id = (select auth.uid()));

drop policy if exists "Users can delete their own assistant sessions" on public.assistant_sessions;
create policy "Users can delete their own assistant sessions"
    on public.assistant_sessions for delete
    to authenticated
    using (owner_id = (select auth.uid()));
