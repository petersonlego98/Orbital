import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
import {handleCommercial} from '../../../supabase/functions/founder/handler.mjs';
import {accountFor, reconcile} from '../../../supabase/functions/founder/receipt.mjs';
import {commercialCredential} from '../../../supabase/functions/founder/credential.mjs';
import {statusFor} from '../../../supabase/functions/founder-status/handler.mjs';
const {PGlite} = await import(process.env.PGLITE_URL || '@electric-sql/pglite');
const post = body => new Request('https://local/', {method:'POST', body:JSON.stringify(body)});
const account = await accountFor('a');

test('commercial grant and notification revocation leave no probe rows', async t => {
    const sql = new PGlite();
    t.after(() => sql.close());
    await sql.exec('create role anon; create role authenticated; create role service_role;');
    for(const path of ['supabase/migrations/20261228000000_founder_commercial.sql',
        'supabase/migrations/20261228010000_founder_events.sql',
        'tests/adb/founder/commercial/entitlement-rollback.sql']){
        await sql.exec(await readFile(path,'utf8'));
    }
    for(const table of ['founder_receipts','founder_events']){
        assert.equal((await sql.query('select * from public.'+table)).rows.length,0);
    }
});
const receipt = {
    obfuscatedExternalAccountId:account, purchaseStateContext:{purchaseState:'PURCHASED'},
    productLineItem:[{productId:'founder_pack', productOfferDetails:{
        quantity:1, refundableQuantity:1, consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'
    }}], acknowledgementState:'ACKNOWLEDGEMENT_STATE_PENDING'
};

test('account lookup authenticates, refuses save data and only reads the server account',async()=>{
    assert.equal((await statusFor(post({}),{})).status,401);
    const authenticate=async()=> 'a';
    for(const input of [{owner_hash:account},{owned:true},{token:'..'}]){
        assert.equal((await statusFor(post(input),{authenticate})).status,400);
    }
    for(const data of [true,false,null]){
        const database=()=>({rpc(name,args){
            assert.equal(name,'has_founder');
            assert.deepEqual(args,{owner_hash:account});
            return {data};
        }});
        const r=await statusFor(post({}),{authenticate,database});
        assert.equal(r.status,data===null?503:200);
        assert.deepEqual(await r.json(),{status:data===null?'SERVER':data?'RECHECK':'EMPTY',owned:false,salesEnabled:false});
    }
});

test('receipt inspection never acknowledges, grants or writes',async()=>{
    for(const [patch,code] of [[{},200],[{testPurchaseContext:{}},422],[{obfuscatedExternalAccountId:'other'},409],[null,503]]){
        let reads=0;
        const r=await statusFor(post({token:'abc'}),{
            authenticate:()=> 'a',publisher:()=> 'fixture',
            request:(url,options)=>{
                reads++;
                assert.equal(options.method??'GET','GET');
                return patch ? Response.json({...receipt,...patch}) : new Response(null,{status:503});
            }
        });
        assert.equal(reads,1);
        assert.equal(r.status,code);
        const value=await r.json();
        assert.equal(value.owned,false);
        assert.equal(value.salesEnabled,false);
        if(code===200) assert.equal(value.status,'PURCHASED');
    }
});

test('commercial configuration accepts only the designated service account and hides invalid input', () => {
    const fixture = {type:'service_account', project_id:'orbital-play-games',
        client_email:'orbital-founder-commercial@orbital-play-games.iam.gserviceaccount.com',
        private_key:'-----BEGIN PRIVATE KEY-----\nfixture'};
    assert.deepEqual(commercialCredential(JSON.stringify(fixture)),fixture);
    for(const bad of ['broken fixture', 'null', ...[{type:'user'}, {project_id:'other'}, {private_key:''},
        {client_email:'orbital-compras-teste@orbital-play-games.iam.gserviceaccount.com'}]
        .map(change => JSON.stringify({...fixture,...change}))]){
        assert.throws(()=>commercialCredential(bad), {message:'Invalid commercial service account'});
    }
});

test('commercial switch defaults closed and ignores client flags', async () => {
    const response = await handleCommercial(post({enabled:true,owned:true}), {});
    assert.equal(response.status,403);
    assert.deepEqual(await response.json(), {code:'SALES_DISABLED',owned:false});
    assert.equal((await handleCommercial(new Request('https://local/'),{})).status,405);
});

test('authenticated requests cannot choose identity, product or state', async () => {
    assert.equal((await handleCommercial(post({}),{enabled:true})).status,401);
    for(const body of [{owner:'a'},{product:'founder_test'},{owned:true},{token:'..'},{token:null}]){
        assert.equal((await handleCommercial(post(body),{enabled:true,authenticate:()=> 'a'})).status,400);
    }
});

test('wrong account, test, consumed, refunded and malformed receipts fail before writing', async () => {
    const check = patch => reconcile(account,'abc',null,'fixture',async () => Response.json({...receipt,...patch}));
    assert.equal(await check({obfuscatedExternalAccountId:'other'}),'MISMATCH');
    for(const patch of [{testPurchaseContext:{}},{productLineItem:[{productId:'founder_test'}]},
        {acknowledgementState:'unknown'},{purchaseStateContext:{}},
        ...[{quantity:2},{refundableQuantity:0},{consumptionState:'CONSUMPTION_STATE_CONSUMED'}].map(change =>
            ({productLineItem:[{productId:'founder_pack',productOfferDetails:{...receipt.productLineItem[0].productOfferDetails,...change}}]}))]){
        assert.equal(await check(patch),'INVALID');
    }
});

test('commercial PostgreSQL permissions, durable retry, replay, refund and repurchase',async t => {
    const sql = new PGlite();
    t.after(()=>sql.close());
    await sql.exec('create role anon; create role authenticated; create role service_role;');
    await sql.exec(await readFile('supabase/migrations/20261228000000_founder_commercial.sql','utf8'));
    for(const role of ['anon','authenticated','service_role']){
        await sql.exec('set role '+role);
        await assert.rejects(sql.query('select * from public.founder_receipts'), /permission denied/);
        if(role !== 'service_role'){
            await assert.rejects(sql.query("select public.has_founder('a')"), /permission denied/);
            await assert.rejects(sql.query("select public.record_founder('a','b','PURCHASED')"), /permission denied/);
        }
    }
    const db = {async rpc(name,{owner_hash,digest_hex,verified_status}){
        const r = name === 'has_founder' ? await sql.query('select public.has_founder($1) as value',[owner_hash]) :
            await sql.query('select public.record_founder($1,$2,$3) as value',[owner_hash,digest_hex,verified_status]);
        return {data:r.rows[0].value};
    }};
    const owns = async () => (await db.rpc('has_founder',{owner_hash:account})).data;
    const call = () => handleCommercial(post({}),{enabled:true,authenticate:()=> 'a',database:()=>db});
    assert.equal((await (await call()).json()).owned,false);
    let acks = 0;
    const play = (state,token='abc') => reconcile(account,token,db,'fixture',async (url,options)=>{
        assert.ok(url.startsWith('https://androidpublisher.googleapis.com/androidpublisher/v3/applications/com.orbital.peterson/purchases/'));
        if(options.method === 'POST'){
            assert.ok(url.endsWith('/products/founder_pack/tokens/'+token+':acknowledge'));
            return new Response(null,{status:++acks === 1 ? 503 : 204});
        }
        return Response.json({...receipt,purchaseStateContext:{purchaseState:state}});
    });
    assert.equal(await play('PENDING'),'PENDING');
    await assert.rejects(play('PURCHASED'),/Retry/);
    assert.equal(await owns(),false);
    assert.equal(await play('PURCHASED'),'PURCHASED');
    assert.equal(await owns(),true);
    assert.equal((await call()).status,409);
    assert.equal(await play('PURCHASED'),'PURCHASED');
    assert.equal(await play('PENDING'),'PENDING');
    assert.equal(await owns(),true);
    assert.equal(await play('CANCELLED'),'CANCELLED');
    assert.equal(await play('PURCHASED'),'CANCELLED');
    assert.equal(await owns(),false);
    assert.equal(await play('PURCHASED','new'),'PURCHASED');
    assert.equal(await owns(),true);
    await sql.exec('reset role');
    const rows = (await sql.query('select * from public.founder_receipts')).rows;
    assert.equal(rows.length,2);
    await assert.rejects(db.rpc('record_founder',{owner_hash:await accountFor('b'),digest_hex:rows[0].token_hash,
        verified_status:'PURCHASED'}),/owner mismatch/);
});
