import {accountFor, digest, inspectReceipt, product} from '../founder/receipt.mjs';

const reply = (code,status) => Response.json({status,owned:status==='ENTITLED',salesEnabled:false,
    ...(status==='ENTITLED' ? {product} : {})},
    {status:code,headers:{'Cache-Control':'no-store'}});

export async function statusFor(req,{authenticate,database,publisher,request}){
    if(req.method !== 'POST') return reply(405,'METHOD');
    let subject,token;
    try{
        subject = await authenticate(req);
        if(typeof subject !== 'string' || !subject.trim()) return reply(401,'AUTH');
    }catch{return reply(401,'AUTH');}
    try{
        const body = await req.json();
        if(!body || typeof body !== 'object' || Array.isArray(body) ||
           Object.keys(body).some(k=>k!=='token')) return reply(400,'INPUT');
        token = body.token;
        if(token !== undefined && (typeof token !== 'string' || !/^[A-Za-z0-9._~-]{1,4096}$/.test(token) ||
           token === '.' || token === '..')) return reply(400,'INPUT');
    }catch{return reply(400,'INPUT');}
    try{
        const account = await accountFor(subject);
        if(!token){
            const {data,error} = await database().rpc('has_founder',{owner_hash:account});
            if(error || typeof data !== 'boolean') return reply(503,'SERVER');
            return reply(200,data ? 'RECHECK' : 'EMPTY');
        }
        const receipt = await inspectReceipt(account,token,await publisher(),request);
        if(receipt === 'MISMATCH') return reply(409,'MISMATCH');
        if(receipt === 'INVALID') return reply(422,'INVALID');
        if(receipt.state === 'PURCHASED' && receipt.acknowledgement === 'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED'){
            const {data,error} = await database().rpc('founder_receipt_active',{
                owner_hash:account, digest_hex:await digest(token)
            });
            if(error || typeof data !== 'boolean') return reply(503,'SERVER');
            if(data) return reply(200,'ENTITLED');
        }
        return reply(200,receipt.state);
    }catch{return reply(503,'SERVER');}
}
