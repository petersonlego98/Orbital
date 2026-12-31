import assert from 'node:assert/strict';
import {test} from 'node:test';
import {handleFounder} from '../../../supabase/functions/founder-test/handler.mjs';
import {founderAccount} from '../../../supabase/functions/_shared/founder.mjs';

function run(body, overrides = {}){
    const req = new Request('https://example.invalid', {method: 'POST', body: JSON.stringify(body)});
    return handleFounder(req, {
        testers: new Set(['alice']), authenticate: async () => 'alice',
        database: () => ({rpc: async (fn, args) => {
            assert.equal(fn, 'has_founder_test');
            assert.deepEqual(args, {owner_id: 'alice'});
            return {data: false};
        }}),
        publisher: async () => 'fixture', ...overrides
    });
}

test('only authenticated testers can request a checkout session', async () => {
    assert.equal((await run({}, {authenticate: () => {throw Error()}})).status, 401);
    assert.equal((await run({}, {testers: new Set()})).status, 403);
    assert.equal((await run({}, {publisher: async () => null})).status, 503);
    const body = await (await run({})).json();
    assert.equal(body.product, 'founder_test');
    assert.equal(body.owned, false);
    assert.match(body.account, /^[a-f0-9]{64}$/);
    assert.deepEqual(Object.keys(body).sort(), ['account','owned','product']);
});

test('campaign data cannot grant or revoke a founder receipt', async () => {
    let calls = 0;
    const database = () => { calls++; throw Error('unexpected database access'); };
    for(const owned of [true, false]){
        for(const save of [{owned}, {campaign: {founder_test: owned}}, {inventory: {founder_test: 1}},
            {unlocks: ['founder_test']}, {status: owned ? 'PURCHASED' : 'CANCELLED'}]){
            assert.equal((await run(save, {database})).status, 400);
            assert.equal((await run({...save, token: 'receipt-test'}, {database})).status, 400);
        }
    }
    assert.equal(calls, 0);
});

test('reject account and product substitution, blank token and unverified grants', async () => {
    for(const body of [{subject: 'bob'}, {product: 'other'}, {token: ''}, {token: 1}, {token:'a'.repeat(4097)}]){
        assert.equal((await run(body)).status, 400);
    }
    const missing = await run({}, {database: () => ({rpc: async () => ({data:true})})});
    assert.equal(missing.status, 409);
    assert.deepEqual(await missing.json(), {});
    assert.equal((await run({}, {database: () => ({rpc: async () => ({error:true})})})).status, 503);
});

test('only a validated purchased receipt for another account signals mismatch', async t => {
    const receipt = {testPurchaseContext: {}, productLineItem: [{productId:'founder_test'}],
        purchaseStateContext:{purchaseState:'PURCHASED'}, acknowledgementState:'ACKNOWLEDGEMENT_STATE_PENDING',
        obfuscatedExternalAccountId: await founderAccount('bob')};
    let writes = 0;
    const options = {database: () => ({rpc: async () => { writes++; throw Error(); }})};
    const verify = () => run({token:'fixture'}, options);
    let extra = {};
    const play = t.mock.method(globalThis, 'fetch', async () => Response.json({...receipt, ...extra}));
    const result = await verify();
    assert.equal(result.status, 409);
    assert.deepEqual(await result.json(), {code:'ACCOUNT_MISMATCH'});
    for(extra of [{testPurchaseContext:null}, {productLineItem:[]}, {obfuscatedExternalAccountId:null},
        {purchaseStateContext:{purchaseState:'CANCELLED'}}, {acknowledgementState:'UNKNOWN'}]){
        assert.equal((await verify()).status, 422);
    }
    play.mock.mockImplementation(async () => {throw Error('offline');});
    assert.equal((await verify()).status, 503);
    assert.equal(play.mock.callCount(), 7);
    assert.equal(writes, 0);
});
