export const product = 'founder_pack';
const base = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/com.orbital.peterson/purchases';

export async function digest(value){
    const bytes = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value));
    return Array.from(new Uint8Array(bytes), b => b.toString(16).padStart(2, '0')).join('');
}
export const accountFor = subject => digest('orbital:commercial:founder:' + subject);

export async function inspectReceipt(account, token, accessToken, request = fetch){
    if(!accessToken) throw Error('Publisher unavailable');
    const headers = {Authorization:'Bearer ' + accessToken};
    const key = encodeURIComponent(token);
    const response = await request(base + '/productsv2/tokens/' + key, {headers, redirect:'error'});
    if([400,404,410].includes(response.status)) return 'INVALID';
    if(!response.ok) throw Error('Play unavailable');
    const receipt = await response.json();
    const state = receipt.purchaseStateContext?.purchaseState;
    const items = receipt.productLineItem;
    if('testPurchaseContext' in receipt || !Array.isArray(items) || items.length !== 1 ||
       items[0]?.productId !== product || !['PURCHASED','CANCELLED','PENDING'].includes(state)) return 'INVALID';
    if(receipt.obfuscatedExternalAccountId !== account) return 'MISMATCH';
    if(state === 'PURCHASED'){
        const details = items[0].productOfferDetails;
        if(details?.quantity !== 1 || details.refundableQuantity !== 1 ||
           details.consumptionState !== 'CONSUMPTION_STATE_YET_TO_BE_CONSUMED' ||
           !['ACKNOWLEDGEMENT_STATE_PENDING','ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED'].includes(receipt.acknowledgementState)) return 'INVALID';
    }
    return {state,acknowledgement:receipt.acknowledgementState};
}

export async function reconcile(account, token, db, accessToken, request = fetch){
    const checked = await inspectReceipt(account, token, accessToken, request);
    if(typeof checked === 'string') return checked;
    const {state,acknowledgement} = checked;
    const digest_hex = await digest(token);
    async function record(verified_status){
        const {data,error} = await db.rpc('record_founder', {owner_hash: account, digest_hex, verified_status});
        if(error || !['PENDING','VERIFIED','PURCHASED','CANCELLED'].includes(data)) throw Error('Storage unavailable');
        return data;
    }
    if(state !== 'PURCHASED'){
        const saved = await record(state);
        return saved === 'CANCELLED' ? saved : state;
    }
    if(acknowledgement === 'ACKNOWLEDGEMENT_STATE_PENDING'){
        const headers = {Authorization:'Bearer '+accessToken};
        const key = encodeURIComponent(token);
        if(await record('VERIFIED') === 'CANCELLED') return 'CANCELLED';
        const ack = await request(base + '/products/' + product + '/tokens/' + key + ':acknowledge',
            {method:'POST', headers:{...headers, 'Content-Type':'application/json'}, body:'{}', redirect:'error'});
        if(!ack.ok) throw Error('Retry acknowledgement');
    }
    return record('PURCHASED');
}
