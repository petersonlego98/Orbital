begin;
create table public.founder_receipts (
    token_hash text primary key check (token_hash ~ '^[0-9a-f]{64}$'),
    account_hash text not null check (account_hash ~ '^[0-9a-f]{64}$'),
    status text not null check (status in ('PENDING','VERIFIED','PURCHASED','CANCELLED'))
);
alter table public.founder_receipts enable row level security;
revoke all on public.founder_receipts from public, anon, authenticated, service_role;
create index founder_active_owner on public.founder_receipts(account_hash) where status = 'PURCHASED';

-- One permanent entitlement per account, regardless of the number of receipts.
create function public.has_founder(owner_hash text) returns boolean
language sql stable security definer set search_path = '' as $$
    select exists(select 1 from public.founder_receipts
        where account_hash = owner_hash and status = 'PURCHASED');
$$;

create function public.record_founder(owner_hash text, digest_hex text, verified_status text)
returns text language plpgsql security definer set search_path = '' as $$
declare result text;
begin
    insert into public.founder_receipts as r (token_hash, account_hash, status)
    values (digest_hex, owner_hash, verified_status)
    on conflict (token_hash) do update set status = case
        when r.status = 'CANCELLED' or excluded.status = 'CANCELLED' then 'CANCELLED'
        when r.status = 'PURCHASED' or excluded.status = 'PURCHASED' then 'PURCHASED'
        when r.status = 'VERIFIED' then 'VERIFIED'
        else excluded.status end
    where r.account_hash = excluded.account_hash
    returning status into result;
    if result is null then raise exception 'Receipt owner mismatch'; end if;
    return result;
end;
$$;
revoke all on function public.has_founder(text), public.record_founder(text,text,text)
    from public, anon, authenticated;
grant execute on function public.has_founder(text), public.record_founder(text,text,text) to service_role;
commit;
