-- Test purchases only. Account identity comes from verified server credentials.
create table public.founder_test_receipts (
    token_hash text primary key check (token_hash ~ '^[a-f0-9]{64}$'),
    player_id text not null check (length(trim(player_id)) > 0),
    status text not null check (status in ('PENDING', 'PURCHASED', 'CANCELLED'))
);
create index founder_test_player on public.founder_test_receipts(player_id, status);
alter table public.founder_test_receipts enable row level security;
revoke all on public.founder_test_receipts from public, anon, authenticated, service_role;

-- The grant is a boolean derived from receipts. A delayed retry cannot undo a refund.
create function public.record_founder_test(owner_id text, digest_hex text, verified_status text)
returns boolean language plpgsql security definer set search_path = '' as $$
declare stored_status text;
begin
    insert into public.founder_test_receipts as receipt(token_hash, player_id, status)
    values (digest_hex, owner_id, verified_status)
    on conflict (token_hash) do update set status = case
        when receipt.status = 'CANCELLED' or excluded.status = 'CANCELLED' then 'CANCELLED'
        when receipt.status = 'PURCHASED' then 'PURCHASED'
        else excluded.status end
    where receipt.player_id = excluded.player_id
    returning status into stored_status;
    if not found then raise exception 'Receipt ownership conflict'; end if;
    return stored_status = 'PURCHASED';
end;
$$;

create function public.has_founder_test(owner_id text)
returns boolean language sql stable security definer set search_path = '' as $$
    select exists(select 1 from public.founder_test_receipts
                  where player_id = owner_id and status = 'PURCHASED');
$$;

revoke all on function public.record_founder_test(text,text,text), public.has_founder_test(text)
    from public, anon, authenticated;
grant execute on function public.record_founder_test(text,text,text), public.has_founder_test(text)
    to service_role;
