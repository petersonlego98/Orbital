import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
import {receive} from '../../../supabase/functions/founder-events/receive.mjs';
const {PGlite} = await import(process.env.PGLITE_URL || '@electric-sql/pglite');
const envelope = (messageId, event) => ({
    subscription:'projects/orbital-play-games/subscriptions/orbital-founder-commercial-push',
    message:{messageId,data:btoa(JSON.stringify({packageName:'com.orbital.peterson',...event}))}
});

test('commercial push isolates subscription, package and SKU',async()=>{
    await assert.rejects(receive({...envelope('1',{}),subscription:'test'}));
    await receive(envelope('2',{packageName:'com.orbital.peterson.foundertest',testNotification:{}}));
    await receive(envelope('3',{oneTimeProductNotification:{sku:'founder_test'}}));
});

test('commercial observation deduplicates, never grants and revokes only after Play confirms',async t=>{
    const sql = new PGlite();
    t.after(()=>sql.close());
    await sql.exec('create role anon; create role authenticated; create role service_role;');
    for(const file of ['000000_founder_commercial','010000_founder_events']){
        await sql.exec(await readFile('supabase/migrations/20261228'+file+'.sql','utf8'));
    }
    const db = {async rpc(name,{event_id,event_kind,digest_hex}){
        assert.equal(name,'observe_founder');
        return sql.query('select public.observe_founder($1,$2,$3)',[event_id,event_kind,digest_hex]);
    }};
    const purchase=envelope('1',{oneTimeProductNotification:{sku:'founder_pack',notificationType:1,purchaseToken:'xyz'}});
    const refund=envelope('2',{voidedPurchaseNotification:{productType:2,purchaseToken:'xyz'}});
    let purchaseState='PURCHASED';
    const deliver = msg=>receive(msg,db,async()=> 'fixture',async (_,opts)=>{
        assert.equal(opts.method,'GET');
        return Response.json({productLineItem:[{productId:'founder_pack'}],purchaseStateContext:{purchaseState}});
    });
    await deliver(purchase);
    await deliver(purchase);
    assert.equal((await sql.query('select * from founder_events')).rows.length,1);
    assert.equal((await sql.query('select * from founder_receipts')).rows.length,0);
    await sql.exec("select record_founder(repeat('a',64),encode(sha256('xyz'::bytea),'hex'),'PURCHASED')");
    await assert.rejects(deliver(refund),/Retry cancellation/);
    purchaseState='CANCELLED';
    await deliver(refund);
    assert.equal((await sql.query('select status from founder_receipts')).rows[0].status,'CANCELLED');
});
