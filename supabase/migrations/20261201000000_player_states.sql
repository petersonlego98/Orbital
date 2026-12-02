-- Player profile state shared by the Cloudflare Worker and the Supabase Edge Functions.
-- Row Level Security is enabled with no policies: anon/authenticated clients cannot read or
-- write the table directly. Only the service_role key, available inside Edge Functions, can
-- access it. Never ship that key to the game client.

create table if not exists public.player_states (
  player_id text primary key,
  state jsonb not null,
  updated_at timestamptz not null default now()
);

alter table public.player_states enable row level security;
