-- Temporary Portal 3D room signaling for the Cloudflare Worker. Workers do not share memory
-- across isolates, so rooms/offers live here and are touched only through the service_role RPC
-- below. Rows expire on their own: a room after 90 s (the host's GET /ports polling refreshes
-- it), an offer after 3 s. The Worker still falls back to isolate memory without Supabase secrets.

create table if not exists public.mp_rooms (
  code text primary key check (code ~ '^[23456789ABCDEFGHJKMNPQRSTUVWXYZ]{5,6}$'),
  owner text not null,
  advert text not null check (length(advert) between 8 and 1600),
  offers jsonb not null default '[]'::jsonb check (jsonb_typeof(offers) = 'array'),
  expires_at timestamptz not null,
  updated_at timestamptz not null default now()
);

create index if not exists mp_rooms_expires_at_idx on public.mp_rooms (expires_at);

alter table public.mp_rooms enable row level security;
revoke all on table public.mp_rooms from public, anon, authenticated;
grant select, insert, update, delete on table public.mp_rooms to service_role;

create or replace function public.mp_signal(
  p_action text,
  p_code text,
  p_owner text default '',
  p_advert text default null,
  p_ip text default null,
  p_port int default null
) returns jsonb
language plpgsql
security invoker
set search_path = public
as $$
declare
  v_room public.mp_rooms%rowtype;
  v_now timestamptz := now();
  v_ms bigint := (extract(epoch from clock_timestamp()) * 1000)::bigint;
  v_offers jsonb;
  v_offer jsonb;
begin
  if p_code is null or p_code !~ '^[23456789ABCDEFGHJKMNPQRSTUVWXYZ]{5,6}$' then
    return jsonb_build_object('status', 400);
  end if;

  if p_action = 'put' then
    if p_owner = '' or p_advert is null or length(p_advert) < 8 or length(p_advert) > 1600 then
      return jsonb_build_object('status', 400);
    end if;
    delete from public.mp_rooms where expires_at <= v_now;
    insert into public.mp_rooms(code, owner, advert, offers, expires_at, updated_at)
    values (p_code, p_owner, p_advert, '[]'::jsonb, v_now + interval '90 seconds', v_now)
    on conflict (code) do update
      set owner = excluded.owner,
          advert = excluded.advert,
          offers = '[]'::jsonb,
          expires_at = excluded.expires_at,
          updated_at = v_now
      where public.mp_rooms.owner = excluded.owner or public.mp_rooms.expires_at <= v_now;
    if not found then
      return jsonb_build_object('status', 409);
    end if;
    return jsonb_build_object('status', 200);

  elsif p_action = 'get' then
    select * into v_room
      from public.mp_rooms
     where code = p_code and expires_at > v_now;
    if not found then
      return jsonb_build_object('status', 404);
    end if;
    return jsonb_build_object('status', 200, 'advert', v_room.advert);

  elsif p_action = 'offer' then
    if p_ip is null or p_ip !~ '^([0-9]{1,3}\.){3}[0-9]{1,3}$'
       or p_port is null or p_port < 1024 or p_port > 65535 then
      return jsonb_build_object('status', 400);
    end if;
    select * into v_room
      from public.mp_rooms
     where code = p_code and expires_at > v_now
       for update;
    if not found then
      return jsonb_build_object('status', 404);
    end if;
    select coalesce(jsonb_agg(recent.o), '[]'::jsonb)
      into v_offers
      from (
        select e.o
          from jsonb_array_elements(v_room.offers) as e(o)
         where coalesce((e.o->>'expires')::bigint, 0) > v_ms
           and coalesce(e.o->>'key', '') <> (p_ip || ':' || p_port)
         order by coalesce((e.o->>'expires')::bigint, 0) desc
         limit 127
      ) recent;
    v_offer := jsonb_build_object(
      'key', p_ip || ':' || p_port,
      'ip', p_ip,
      'port', p_port,
      'expires', v_ms + 3000);
    update public.mp_rooms
       set offers = v_offers || jsonb_build_array(v_offer),
           updated_at = v_now
     where code = p_code;
    return jsonb_build_object('status', 200);

  elsif p_action = 'ports' then
    select * into v_room
      from public.mp_rooms
     where code = p_code and expires_at > v_now
       for update;
    if not found then
      return jsonb_build_object('status', 404);
    end if;
    if v_room.owner <> p_owner then
      return jsonb_build_object('status', 403);
    end if;
    -- The host polls here, which also keeps the room alive while the lobby is open.
    select coalesce(jsonb_agg(jsonb_build_object('ip', x.o->>'ip', 'port', (x.o->>'port')::int)), '[]'::jsonb)
      into v_offers
      from (
        select e.o
          from jsonb_array_elements(v_room.offers) as e(o)
         where coalesce((e.o->>'expires')::bigint, 0) > v_ms
         order by coalesce((e.o->>'expires')::bigint, 0) desc
         limit 64
      ) x;
    update public.mp_rooms
       set offers = v_offers,
           expires_at = v_now + interval '90 seconds',
           updated_at = v_now
     where code = p_code;
    return jsonb_build_object('status', 200, 'offers', v_offers);

  elsif p_action = 'delete' then
    select * into v_room
      from public.mp_rooms
     where code = p_code and expires_at > v_now
       for update;
    if not found then
      return jsonb_build_object('status', 404);
    end if;
    if v_room.owner <> p_owner then
      return jsonb_build_object('status', 403);
    end if;
    delete from public.mp_rooms where code = p_code;
    return jsonb_build_object('status', 200);
  end if;

  return jsonb_build_object('status', 400);
end;
$$;

revoke all on function public.mp_signal(text, text, text, text, text, int) from public, anon, authenticated;
grant execute on function public.mp_signal(text, text, text, text, text, int) to service_role;
