import {founderPackage, founderProduct, verifyFounderTest} from '../_shared/founder.mjs';

const respond = status => new Response(null, {status});

// Pub/Sub delivers at least once. Only an independent Play lookup may change ownership.
export async function handleNotification(req, {authenticate, subscription, publisher, database, testers, audit = (_event) => {}}, request = fetch){
    if(req.method !== 'POST') return respond(405);
    try{
        if(await authenticate(req) !== true) return respond(403);
    }catch{
        return respond(401);
    }
    let event;
    try{
        const envelope = await req.json();
        if(!subscription || envelope.subscription !== subscription) return respond(403);
        const data = envelope.message.data;
        if(typeof data !== 'string' || data.length > 32768) return respond(400);
        event = JSON.parse(new TextDecoder().decode(Uint8Array.from(atob(data), c => c.charCodeAt(0))));
        if(!event || typeof event.packageName !== 'string') return respond(400);
    }catch{
        return respond(400);
    }
    if(event.packageName !== founderPackage) return respond(204);
    if(event.testNotification){
        if(event.oneTimeProductNotification || event.voidedPurchaseNotification) return respond(400);
        audit('TEST_RECEIVED');
        return respond(204);
    }
    const item = event.oneTimeProductNotification;
    const voided = event.voidedPurchaseNotification;
    if(item && voided) return respond(400);
    if(item){
        if(item.sku !== founderProduct || ![1, 2].includes(item.notificationType)) return respond(204);
    }else if(voided?.productType !== 2) return respond(204);
    const token = (item ?? voided).purchaseToken;
    if(typeof token !== 'string' || !token.trim() || token.length > 4096) return respond(400);
    try{
        const cancelled = !!voided || item.notificationType === 2;
        const owned = await verifyFounderTest({
            token, product: founderProduct, accessToken: await publisher(), db: database()
        }, request, {testers, cancelled});
        audit(cancelled ? 'CANCELLATION_RECORDED' : owned ? 'PURCHASE_CONFIRMED' : 'INACTIVE');
        return respond(204);
    }catch{
        // Non-success requests redelivery, including when Play acknowledgement failed.
        return respond(503);
    }
}
