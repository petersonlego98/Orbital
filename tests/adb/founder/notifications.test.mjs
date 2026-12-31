import assert from 'node:assert/strict';
import {test} from 'node:test';
import {readFile} from 'node:fs/promises';
import {handleNotification} from '../../../supabase/functions/founder-notifications/handler.mjs';
import {founderAccount, founderPackage, founderProduct} from '../../../supabase/functions/_shared/founder.mjs';

const purchase = {oneTimeProductNotification: {sku: founderProduct, purchaseToken: 'fixture', notificationType: 1}};
const refund = {voidedPurchaseNotification: {purchaseToken: 'fixture', productType: 2}};
const subscription = 'projects/test/subscriptions/founder';
const deps = {authenticate: async () => true, subscription, testers: new Set(['alice']), publisher: async () => 'test'};
async function send(event, overrides = {}, play = () => {throw Error('Unexpected request')}){
    const data = Buffer.from(JSON.stringify({packageName: founderPackage, ...event})).toString('base64');
    const request = new Request('https://example.invalid', {method: 'POST', body: JSON.stringify({subscription, message: {data}})});
    return (await handleNotification(request, {...deps, ...overrides}, play)).status;
}

test('reject untrusted pushes and ignore unrelated events before any Play call', async () => {
    assert.equal(await send(purchase, {authenticate: async () => false}), 403);
    assert.equal(await send(purchase, {authenticate: async () => {throw Error()}}), 401);
    assert.equal(await send(purchase, {subscription: 'other'}), 403);
    assert.equal(await send({...purchase, packageName: 'other'}), 204);
    assert.equal(await send({testNotification: {}}), 204);
    assert.equal(await send({voidedPurchaseNotification: {productType: 1}}), 204);
    assert.equal(await send({...refund, ...purchase}), 400);
    assert.equal(await send({oneTimeProductNotification: {...purchase.oneTimeProductNotification, purchaseToken: ''}}), 400);
});

test('retry failed acknowledgement and stale refund, keep cancellation after delayed purchase', async t => {
    const {PGlite} = await import(process.env.PGLITE_URL || '@electric-sql/pglite');
    const sql = new PGlite();
    t.after(() => sql.close());
    await sql.exec('create role anon; create role authenticated; create role service_role;');
    await sql.exec(await readFile('supabase/migrations/20261218000000_founder_test.sql', 'utf8'));
    const database = () => ({rpc: async (name, args) => {
        assert.equal(name, 'record_founder_test');
        const row = await sql.query('select public.record_founder_test($1,$2,$3) as owned',
            [args.owner_id, args.digest_hex, args.verified_status]);
        return {data: row.rows[0].owned};
    }});
    const owned = async () => (await sql.query("select public.has_founder_test('alice') as owned")).rows[0].owned;
    let status = 'PENDING', attempts = 0;
    const play = async (url, init) => {
        if(init.method === 'POST') return {ok: ++attempts > 1};
        return {ok: true, json: async () => ({
            purchaseStateContext: {purchaseState: status}, productLineItem: [{productId: founderProduct}],
            acknowledgementState: 'ACKNOWLEDGEMENT_STATE_PENDING', testPurchaseContext: {},
            obfuscatedExternalAccountId: await founderAccount('alice')
        })};
    };
    const events = [];
    const notify = () => send(purchase, {database, audit: event => events.push(event)}, play);
    assert.equal(await notify(), 503);
    status = 'PURCHASED';
    assert.equal(await send(purchase, {database, testers: new Set(['bob'])}, play), 503);
    assert.equal(await owned(), false);
    assert.equal(await notify(), 503);
    assert.deepEqual(events, []);
    assert.equal(await notify(), 204);
    assert.deepEqual(events, ['PURCHASE_CONFIRMED']);
    assert.equal(await owned(), true);
    assert.equal((await sql.query('select * from public.founder_test_receipts')).rows.length, 1);
    assert.equal(attempts, 2);
    assert.equal(await send(refund, {database}, play), 503);
    assert.equal(await owned(), true);
    status = 'CANCELLED';
    assert.equal(await send(refund, {database}, play), 204);
    assert.equal(await send(refund, {database}, play), 204);
    status = 'PURCHASED';
    assert.equal(await notify(), 204);
    assert.deepEqual(events, ['PURCHASE_CONFIRMED', 'INACTIVE']);
    assert.equal(await owned(), false);
    assert.equal(attempts, 2);
    assert.equal((await sql.query('select * from public.founder_test_receipts')).rows.length, 1);
});

test('DLQ probe always returns 400 without contacting Play or opening the database', async () => {
    let calls = 0;
    const unexpected = () => { calls++; throw Error('Unexpected side effect'); };
    const options = {database: unexpected, publisher: unexpected, audit: unexpected};
    const probe = {testNotification: {version: '1.0'}, oneTimeProductNotification: {}, probe: 'retry-test'};
    for(let i = 0; i < 10; i++) assert.equal(await send(probe, options, unexpected), 400);
    assert.equal(calls, 0);
});

test('diagnostic is authenticated, isolated and emits no private payload', async () => {
    const events = [];
    const audit = event => events.push(event);
    const diagnostic = {testNotification: {version: '1.0'}};
    assert.equal(await send(diagnostic, {audit, subscription: 'another'}), 403);
    assert.equal(await send({...diagnostic, ...refund}, {audit}), 400);
    assert.equal(await send(diagnostic, {audit}), 204);
    assert.deepEqual(events, ['TEST_RECEIVED']);
});

test('product cancellation retries until Play confirms, no writes for a missing test context', async () => {
    const events = [];
    const cancel = {oneTimeProductNotification: {...purchase.oneTimeProductNotification, notificationType: 2}};
    const receipt = {
        purchaseStateContext: {purchaseState: 'CANCELLED'},
        obfuscatedExternalAccountId: await founderAccount('alice'),
        productLineItem: [{productId: founderProduct}]
    };
    const play = async () => ({ok: true, json: async () => receipt});
    let writes = 0;
    const options = {
        audit: event => events.push(event),
        database: () => ({rpc: async (name, args) => {
            writes++;
            assert.equal(name, 'record_founder_test');
            assert.equal(args.verified_status, 'CANCELLED');
            assert.equal(args.owner_id, 'alice');
            return {data: false};
        }})
    };
    assert.equal(await send(cancel, options, play), 503);
    receipt.testPurchaseContext = {};
    receipt.purchaseStateContext.purchaseState = 'PURCHASED';
    assert.equal(await send(cancel, options, play), 503);
    assert.equal(writes, 0);
    receipt.purchaseStateContext.purchaseState = 'CANCELLED';
    assert.equal(await send(cancel, options, play), 204);
    assert.equal(writes, 1);
    assert.deepEqual(events, ['CANCELLATION_RECORDED']);
});
