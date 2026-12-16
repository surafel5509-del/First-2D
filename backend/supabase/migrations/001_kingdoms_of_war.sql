-- Kingdoms of War — Server-Authoritative Multiplayer & Clan Schema (Supabase / PostgreSQL 15+)
-- Apply via Supabase SQL Editor or `supabase db push`. Never expose service_role keys in clients.

create extension if not exists pgcrypto;

-- 1. Player Profiles (linked 1:1 with auth.users)
create table if not exists public.player_profiles (
    id uuid primary key default gen_random_uuid(),
    auth_user_id uuid unique not null references auth.users(id) on delete cascade,
    player_name text not null check (char_length(player_name) between 2 and 24),
    kingdom_name text not null default 'New Realm' check (char_length(kingdom_name) between 2 and 36),
    town_hall_level int not null default 1 check (town_hall_level between 1 and 10),
    trophies int not null default 1000 check (trophies >= 0),
    xp int not null default 0 check (xp >= 0),
    level int not null default 1 check (level between 1 and 100),
    war_stars int not null default 0 check (war_stars >= 0),
    clan_id uuid null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

-- 2. Server-authoritative resource balances (clients NEVER write directly)
create table if not exists public.player_resources (
    player_id uuid primary key references public.player_profiles(id) on delete cascade,
    gold bigint not null default 4500 check (gold >= 0),
    elixir bigint not null default 4500 check (elixir >= 0),
    dark_elixir bigint not null default 180 check (dark_elixir >= 0),
    gems bigint not null default 320 check (gems >= 0),
    builder_tokens bigint not null default 6 check (builder_tokens >= 0),
    updated_at timestamptz not null default now()
);

-- 3. Cloud Saves with optimistic revision locking + SHA-256 verification
create table if not exists public.cloud_saves (
    player_id uuid primary key references public.player_profiles(id) on delete cascade,
    revision bigint not null default 1,
    sha256 text not null,
    envelope jsonb not null,
    updated_at timestamptz not null default now()
);

-- 4. Clans & Membership
create table if not exists public.clans (
    id uuid primary key default gen_random_uuid(),
    name text unique not null check (char_length(name) between 3 and 24),
    tag text unique not null,
    description text not null default '' check (char_length(description) <= 160),
    trophies int not null default 0 check (trophies >= 0),
    created_by uuid not null references public.player_profiles(id),
    created_at timestamptz not null default now()
);

alter table public.player_profiles
    add constraint fk_profile_clan foreign key (clan_id) references public.clans(id) on delete set null;

create table if not exists public.clan_members (
    clan_id uuid not null references public.clans(id) on delete cascade,
    player_id uuid unique not null references public.player_profiles(id) on delete cascade,
    role text not null default 'Member' check (role in ('Leader', 'Co-Leader', 'Elder', 'Member')),
    donations int not null default 0 check (donations >= 0),
    joined_at timestamptz not null default now(),
    primary key (clan_id, player_id)
);

-- 5. Clan Chat
create table if not exists public.clan_chat (
    id uuid primary key default gen_random_uuid(),
    clan_id uuid not null references public.clans(id) on delete cascade,
    sender_id uuid not null references public.player_profiles(id) on delete cascade,
    sender_name text not null,
    body text not null check (char_length(body) between 1 and 200),
    created_at timestamptz not null default now()
);
create index if not exists idx_clan_chat_recent on public.clan_chat(clan_id, created_at desc);

-- 6. Troop Donations
create table if not exists public.troop_donations (
    id uuid primary key default gen_random_uuid(),
    clan_id uuid not null references public.clans(id) on delete cascade,
    requester_id uuid not null references public.player_profiles(id) on delete cascade,
    troop text not null,
    received int not null default 0 check (received >= 0),
    capacity int not null default 10 check (capacity between 1 and 40),
    created_at timestamptz not null default now()
);

-- 7. Clan Wars & Battle Audit Log (anti-cheat server log)
create table if not exists public.clan_wars (
    id uuid primary key default gen_random_uuid(),
    clan_a uuid not null references public.clans(id),
    clan_b uuid not null references public.clans(id),
    stars_a int not null default 0,
    stars_b int not null default 0,
    phase text not null default 'Preparation' check (phase in ('Preparation', 'Battle Day', 'Ended')),
    started_at timestamptz not null default now(),
    ends_at timestamptz not null default (now() + interval '24 hours')
);

create table if not exists public.battle_logs (
    id uuid primary key default gen_random_uuid(),
    attacker_id uuid not null references public.player_profiles(id),
    defender_id uuid null references public.player_profiles(id),
    stars int not null check (stars between 0 and 3),
    destruction_pct int not null check (destruction_pct between 0 and 100),
    gold_awarded bigint not null check (gold_awarded >= 0),
    elixir_awarded bigint not null check (elixir_awarded >= 0),
    dark_awarded bigint not null check (dark_awarded >= 0),
    trophy_delta int not null,
    created_at timestamptz not null default now()
);

-- 8. In-App Purchase Verification Receipts (prevents replay/spoofing)
create table if not exists public.purchase_receipts (
    purchase_token text primary key,
    player_id uuid not null references public.player_profiles(id),
    product_id text not null,
    platform text not null check (platform in ('google_play')),
    verified boolean not null default false,
    granted_gems bigint not null default 0,
    created_at timestamptz not null default now()
);

-- 9. Rate Limiting Buckets
create table if not exists public.rate_limits (
    bucket_key text primary key,
    count int not null default 1,
    window_start timestamptz not null default now()
);

-- 10. Public Leaderboard Views
create or replace view public.leaderboard_players as
select p.id as player_id, p.player_name, coalesce(c.name, 'No Clan') as clan_name,
       p.trophies, p.town_hall_level as town_hall
from public.player_profiles p
left join public.clans c on c.id = p.clan_id
order by p.trophies desc
limit 100;

create or replace view public.leaderboard_clans as
select c.id, c.name, c.tag, c.trophies,
       coalesce((select max(p.town_hall_level) from public.player_profiles p where p.clan_id = c.id), 1) as max_th
from public.clans c
order by c.trophies desc
limit 100;

-- 11. Strict Row-Level Security (RLS)
alter table public.player_profiles enable row level security;
alter table public.player_resources enable row level security;
alter table public.cloud_saves enable row level security;
alter table public.clans enable row level security;
alter table public.clan_members enable row level security;
alter table public.clan_chat enable row level security;
alter table public.troop_donations enable row level security;
alter table public.clan_wars enable row level security;
alter table public.battle_logs enable row level security;
alter table public.purchase_receipts enable row level security;
alter table public.rate_limits enable row level security;

create policy "read_profiles" on public.player_profiles for select using (true);
create policy "read_clans" on public.clans for select using (true);
create policy "read_members" on public.clan_members for select using (true);
create policy "own_resources_read" on public.player_resources for select
    using (player_id in (select id from public.player_profiles where auth_user_id = auth.uid()));
create policy "own_saves_read" on public.cloud_saves for select
    using (player_id in (select id from public.player_profiles where auth_user_id = auth.uid()));
create policy "clan_chat_read" on public.clan_chat for select
    using (clan_id in (select clan_id from public.player_profiles where auth_user_id = auth.uid()));
create policy "own_battles_read" on public.battle_logs for select
    using (attacker_id in (select id from public.player_profiles where auth_user_id = auth.uid()));
-- Writes to resources, battles, saves, purchases, and clans occur exclusively through the Edge Function using service_role.
