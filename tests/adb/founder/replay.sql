-- Run as one script on orbital-testes. Never output player IDs or token hashes.
begin;
set local lock_timeout = '2s';
do $$
declare
    r record;
    checked_count integer := 0;
    incoming text;
begin
    for r in select player_id, token_hash from public.founder_test_receipts
             where status = 'CANCELLED' order by token_hash for update
    loop
        foreach incoming in array array['CANCELLED', 'CANCELLED', 'PURCHASED', 'PENDING']
        loop
            if public.record_founder_test(r.player_id, r.token_hash, incoming) is distinct from false then
                raise exception 'Unexpected grant on %', incoming;
            end if;
            if not exists (select 1 from public.founder_test_receipts
                              where token_hash = r.token_hash and player_id = r.player_id
                              and status = 'CANCELLED') then
                raise exception 'Cancelled receipt changed on %', incoming;
            end if;
        end loop;
        checked_count := checked_count + 1;
    end loop;
    if checked_count = 0 then raise exception 'No cancelled test receipt'; end if;
end $$;
rollback;
select status, count(*) as receipts, bool_or(public.has_founder_test(player_id)) as owned
from public.founder_test_receipts group by status;
