-- Synthetic commercial lifecycle. A subtransaction always undoes all writes,
-- even when the SQL client automatically commits the outer statement.
do $probe$
declare
    owner_id text := replace(gen_random_uuid()::text, '-', '') || replace(gen_random_uuid()::text, '-', '');
    receipt text := replace(gen_random_uuid()::text, '-', '') || replace(gen_random_uuid()::text, '-', '');
    event_id text := 'probe-' || gen_random_uuid()::text;
begin
    if exists(select 1 from public.founder_receipts where account_hash = owner_id or token_hash = receipt)
       or exists(select 1 from public.founder_events where message_id = event_id)
    then raise exception 'Collision'; end if;
    begin
        set local role service_role;
        perform public.record_founder(owner_id, receipt, 'VERIFIED');
        perform public.observe_founder(event_id, 'PURCHASED', receipt);
        if public.has_founder(owner_id) is distinct from false then raise exception 'Early grant'; end if;
        perform public.record_founder(owner_id, receipt, 'PURCHASED');
        if public.has_founder(owner_id) is distinct from true or public.has_founder(receipt) is distinct from false
        then raise exception 'Incorrect owner'; end if;
        perform public.observe_founder(event_id || '-refund', 'CANCELLED', receipt);
        if public.has_founder(owner_id) is distinct from false then raise exception 'Refund failed'; end if;
        perform public.observe_founder(event_id || '-refund', 'CANCELLED', receipt);
        if public.record_founder(owner_id, receipt, 'PURCHASED') is distinct from 'CANCELLED'
        then raise exception 'Replay accepted'; end if;
        if public.has_founder(owner_id) is distinct from false then raise exception 'Grant restored'; end if;
        raise exception using errcode = 'Z3040', message = 'Undo probe';
    exception when sqlstate 'Z3040' then null;
    end;
    if exists(select 1 from public.founder_receipts where token_hash = receipt)
       or exists(select 1 from public.founder_events where message_id in (event_id, event_id || '-refund'))
    then raise exception 'Rollback failed'; end if;
end
$probe$;
