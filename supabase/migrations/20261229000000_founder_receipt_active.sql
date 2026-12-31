begin;
create function public.founder_receipt_active(owner_hash text, digest_hex text)
returns boolean language sql stable security definer set search_path = '' as $$
    select exists(select 1 from public.founder_receipts
        where token_hash = digest_hex and account_hash = owner_hash and status = 'PURCHASED');
$$;
revoke all on function public.founder_receipt_active(text,text) from public, anon, authenticated;
grant execute on function public.founder_receipt_active(text,text) to service_role;
commit;
