import assert from 'node:assert/strict';
import {test} from 'node:test';
import {handleFounder} from '../../../supabase/functions/founder-test/handler.mjs';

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

test('reject account and product substitution, blank token and unverified grants', async () => {
    for(const body of [{subject: 'bob'}, {product: 'other'}, {token: ''}, {token: 1}, {token:'a'.repeat(4097)}]){
        assert.equal((await run(body)).status, 400);
    }
    assert.equal((await run({}, {database: () => ({rpc: async () => ({data:true})})})).status, 409);
});
