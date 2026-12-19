// Run from the repo root. Supply a local PGlite module URL or install @electric-sql/pglite.
import {readFile} from 'node:fs/promises';
import assert from 'node:assert/strict';
import {test} from 'node:test';
import {founderAccount, verifyFounderTest} from '../../../supabase/functions/_shared/founder.mjs';
const {PGlite} = await import(process.env.PGLITE_URL || '@electric-sql/pglite');

test('isolated founder receipts, account binding, acknowledgement retries and refund', async t => {
    const sql = new PGlite();
    t.after(() => sql.close());
    await sql.exec('create role anon; create role authenticated; create role service_role;');
    await sql.exec(await readFile('supabase/migrations/20261218000000_founder_test.sql', 'utf8'));
    await sql.exec('set role authenticated');
    await assert.rejects(sql.query("select public.record_founder_test('a',repeat('0',64),'PURCHASED')"), /permission denied/);
    await assert.rejects(sql.query('select * from public.founder_test_receipts'), /permission denied/);
    await sql.exec('set role service_role');
    const db = {async rpc(name, input){
        assert.equal(name, 'record_founder_test');
        const result = await sql.query('select public.record_founder_test($1,$2,$3) as granted',
            [input.owner_id, input.digest_hex, input.verified_status]);
        return {data: result.rows[0].granted};
    }};
    const owns = async () => (await sql.query("select public.has_founder_test('a') as owned")).rows[0].owned;
    const options = {subject: 'a', token: 'receipt-test', product: 'founder_test', accessToken: 'fixture', db};
    const receipt = {testPurchaseContext: {}, productLineItem: [{productId: options.product}],
        obfuscatedExternalAccountId: await founderAccount('a'), acknowledgementState: 'ACKNOWLEDGEMENT_STATE_PENDING'};
    let attempts = 0;
    const verify = (status, extra = {}) => verifyFounderTest(options, async (url, init) => {
        assert.ok(url.startsWith('https://androidpublisher.googleapis.com/androidpublisher/v3/applications/com.orbital.peterson.foundertest/purchases/'));
        if(init.method === 'POST'){
            assert.ok(url.endsWith(':acknowledge'));
            assert.equal(await owns(), true);
            return {ok: ++attempts > 1};
        }
        return {ok: true, json: async () => ({...receipt, purchaseStateContext: {purchaseState: status}, ...extra})};
    });
    for(const invalid of [{acknowledgementState: 'UNKNOWN'}, {testPurchaseContext: null}, {productLineItem: []}, {obfuscatedExternalAccountId: 'wrong'}]){
        await assert.rejects(verify('PURCHASED', invalid), /Unexpected|Unknown acknowledgement/);
    }
    assert.equal(await verify('PENDING'), false);
    assert.equal(attempts, 0);
    await assert.rejects(verify('PURCHASED'), /requires retry/);
    assert.equal(await verify('PURCHASED'), true);
    assert.equal(await verify('PURCHASED', {acknowledgementState: 'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED'}), true);
    assert.equal(attempts, 2);
    await assert.rejects(sql.query("update public.founder_test_receipts set player_id='b'"), /permission denied/);
    options.subject = 'b';
    await assert.rejects(verify('PURCHASED', {obfuscatedExternalAccountId: await founderAccount('b')}), /conflict/);
    options.subject = 'a';
    assert.equal(await verify('CANCELLED'), false);
    assert.equal(await verify('PURCHASED'), false);
    assert.equal(await owns(), false);
    assert.equal(attempts, 2);
    options.token = 'new-purchase';
    assert.equal(await verify('PURCHASED'), true);
    assert.equal(await owns(), true);
    await sql.exec('reset role');
    assert.equal((await sql.query('select * from public.founder_test_receipts')).rows.length, 2);
});
