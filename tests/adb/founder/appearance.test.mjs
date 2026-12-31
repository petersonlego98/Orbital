import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFile,writeFile} from 'node:fs/promises';
import {accountFor,digest} from '../../../supabase/functions/founder/receipt.mjs';
import {statusFor} from '../../../supabase/functions/founder-status/handler.mjs';
const {PGlite} = await import(process.env.PGLITE_URL || '@electric-sql/pglite');

test('only the exact active receipt and an acknowledged Play purchase enable visuals',async t=>{
    const sql = new PGlite();
    t.after(()=>sql.close());
    await sql.exec('create role anon; create role authenticated; create role service_role;');
    for(const migration of ['20261228000000_founder_commercial','20261228010000_founder_events',
        '20261229000000_founder_receipt_active']){
        await sql.exec(await readFile('supabase/migrations/'+migration+'.sql','utf8'));
    }
    const owner = await accountFor('one'), token = await digest('fixture');
    const active = 'select public.founder_receipt_active($1,$2) as active';
    for(const role of ['anon','authenticated']){
        await sql.exec('set role '+role);
        await assert.rejects(sql.query(active,[owner,token]), /permission denied/);
    }
    await sql.exec('set role service_role');
    const db = {async rpc(name,args){
        assert.equal(name,'founder_receipt_active');
        return {data:(await sql.query(active,[args.owner_hash,args.digest_hex])).rows[0].active};
    }};
    const check = async (key='fixture',subject='one',state='PURCHASED',database=()=>db)=>{
        const req = new Request('https://local/',{method:'POST',body:JSON.stringify({token:key})});
        const response = await statusFor(req,{authenticate:()=>subject,publisher:()=> 'fixture',database,
            request:async()=>Response.json({
                obfuscatedExternalAccountId:await accountFor(subject),
                purchaseStateContext:{purchaseState:state},
                acknowledgementState:'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED',
                productLineItem:[{productId:'founder_pack',productOfferDetails:{
                    quantity:1,refundableQuantity:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'
                }}]
            })});
        const result = await response.json();
        assert.equal(result.salesEnabled,false);
        return result;
    };
    const record = (key,status)=>sql.query('select public.record_founder($1,$2,$3)',[owner,key,status]);
    await record(await digest('another'),'PURCHASED');
    assert.equal((await check()).owned,false);
    await record(token,'VERIFIED');
    assert.equal((await check()).owned,false);
    await record(token,'PURCHASED');
    const granted = await check();
    assert.deepEqual(granted,{status:'ENTITLED',owned:true,salesEnabled:false,product:'founder_pack'});
    assert.equal((await check('fixture','two')).owned,false);
    assert.equal((await check('fixture','one','CANCELLED')).owned,false);
    assert.equal((await check('fixture','one','PURCHASED',()=>({rpc:()=>({error:true})}))).owned,false);
    await sql.query("select public.observe_founder('refund','CANCELLED',$1)",[token]);
    const revoked = await check();
    assert.equal(revoked.owned,false);
    await record(token,'PURCHASED');
    assert.equal((await check()).owned,false);
    if(process.env.FOUNDER_RESPONSE_DIR){
        for(const [key,value] of Object.entries({granted,revoked})){
            await writeFile(process.env.FOUNDER_RESPONSE_DIR+'/'+key+'.json',JSON.stringify(value));
        }
    }
});
