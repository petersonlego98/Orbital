import {product} from '../founder/receipt.mjs';

const app = 'com.orbital.peterson';
const subscription = 'projects/orbital-play-games/subscriptions/orbital-founder-commercial-push';

// Sales closed. Only an independently confirmed cancellation may change an existing receipt.
export async function receive(envelope, db, publisher, request = fetch){
    const message = envelope.message;
    if(envelope.subscription !== subscription || !message?.messageId) throw Error('Unexpected delivery');
    const event = JSON.parse(atob(message.data));
    if(event.packageName !== app) return;
    const item = event.oneTimeProductNotification;
    const voided = event.voidedPurchaseNotification;
    let event_kind = 'TEST', digest_hex = null;
    if(!event.testNotification){
        if(item ? item.sku !== product : voided?.productType !== 2) return;
        const token = (item ?? voided).purchaseToken;
        if(typeof token !== 'string' || !token || token === '.' || token === '..') throw Error('Missing token');
        const access = await publisher();
        if(!access) throw Error('Publisher unavailable');
        const url = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/' +
            app + '/purchases/productsv2/tokens/' + encodeURIComponent(token);
        const response = await request(url,{method:'GET',redirect:'error',headers:{Authorization:'Bearer '+access}});
        if(!response.ok) throw Error('Retry verification');
        const receipt = await response.json();
        if('testPurchaseContext' in receipt || receipt.productLineItem?.length !== 1 ||
           receipt.productLineItem[0].productId !== product) return;
        event_kind = receipt.purchaseStateContext?.purchaseState;
        if((voided || item?.notificationType === 2) && event_kind !== 'CANCELLED') throw Error('Retry cancellation');
        const hash = await crypto.subtle.digest('SHA-256',new TextEncoder().encode(token));
        digest_hex = Array.from(new Uint8Array(hash),b => b.toString(16).padStart(2,'0')).join('');
    }
    const {error} = await db.rpc('observe_founder',{event_id:message.messageId,event_kind,digest_hex});
    if(error) throw Error('Retry persistence');
}
