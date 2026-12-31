begin;
create table public.founder_events (
    message_id text primary key,
    kind text not null check (kind in ('TEST','PURCHASED','PENDING','CANCELLED')),
    received_at timestamptz not null default now()
);
alter table public.founder_events enable row level security;
revoke all on public.founder_events from public, anon, authenticated, service_role;

create function public.observe_founder(event_id text, event_kind text, digest_hex text)
returns void language plpgsql security definer set search_path = '' as $$
begin
    insert into public.founder_events(message_id,kind) values(event_id,event_kind)
    on conflict do nothing;
    if event_kind = 'CANCELLED' then
        update public.founder_receipts set status='CANCELLED' where token_hash=digest_hex;
    end if;
end;
$$;
revoke all on function public.observe_founder(text,text,text) from public, anon, authenticated;
grant execute on function public.observe_founder(text,text,text) to service_role;
commit;
