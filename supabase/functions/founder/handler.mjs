import {accountFor, product, reconcile} from './receipt.mjs';

const reply = (status, data = {}) => Response.json(data, {status, headers: {'Cache-Control': 'no-store'}});

export async function handleCommercial(req, {enabled, authenticate, publisher, database}){
    if(req.method !== 'POST') return reply(405);
    if(enabled !== true) return reply(403, {code: 'SALES_DISABLED', owned: false});
    let subject, body;
    try{
        subject = await authenticate(req);
        if(typeof subject !== 'string' || !subject.trim()) return reply(401);
    }catch{
        return reply(401);
    }
    try{
        body = await req.json();
        if(!body || typeof body !== 'object' || Array.isArray(body) ||
            Object.keys(body).some(k => k !== 'token')) return reply(400);
        if('token' in body && (typeof body.token !== 'string' || !/^[A-Za-z0-9._~-]{1,4096}$/.test(body.token) ||
            ['.', '..'].includes(body.token))) return reply(400);
    }catch{
        return reply(400);
    }
    try{
        const account = await accountFor(subject);
        const db = database();
        if(!body.token){
            const {data,error} = await db.rpc('has_founder', {owner_hash: account});
            if(error || typeof data !== 'boolean') return reply(503);
            if(data) return reply(409, {code:'REVALIDATION_REQUIRED'});
            return reply(200, {product, account, owned:false});
        }
        const result = await reconcile(account, body.token, db, await publisher());
        if(result === 'INVALID') return reply(422);
        if(result === 'MISMATCH') return reply(409, {code:'ACCOUNT_MISMATCH'});
        return reply(200, {product, account, owned:result === 'PURCHASED', status:result});
    }catch{
        return reply(503);
    }
}
