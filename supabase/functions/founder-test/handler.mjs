import {founderAccount, verifyFounderTest} from '../_shared/founder.mjs';

const product = 'founder_test';
const reply = (status, data = {}) => Response.json(data, {status, headers: {'Cache-Control': 'no-store'}});

export async function handleFounder(req, {authenticate, testers, publisher, database}){
    if(req.method !== 'POST') return reply(405);
    let subject;
    try{
        subject = await authenticate(req);
    }catch{
        return reply(401);
    }
    if(!subject || !testers.has(subject)) return reply(403);
    let token;
    try{
        const body = await req.json();
        if(!body || typeof body !== 'object' || Array.isArray(body) || Object.keys(body).some(key => key !== 'token')) return reply(400);
        token = body.token;
        if(token !== undefined && (typeof token !== 'string' || !token.trim() || token.length > 4096)) return reply(400);
    }catch{
        return reply(400);
    }
    try{
        const db = database();
        const account = await founderAccount(subject);
        const accessToken = await publisher();
        if(!accessToken) return reply(503);
        if(token === undefined){
            const {data, error} = await db.rpc('has_founder_test', {owner_id: subject});
            // A stored grant alone is not proof that the Play account still owns the item.
            if(error || data !== false) return reply(409);
            return reply(200, {product, account, owned: false});
        }
        const owned = await verifyFounderTest({subject, product, token, accessToken, db});
        return reply(200, {product, account, owned});
    }catch{
        return reply(503);
    }
}
