// Server only. Called after authentication with a short-lived Android Publisher access token.
async function digest(value){
    const bytes = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value));
    return Array.from(new Uint8Array(bytes), b => b.toString(16).padStart(2, '0')).join('');
}

export function founderAccount(subject){
    return digest('orbital:founder:' + subject);
}

export const founderPackage = 'com.orbital.peterson.foundertest';
export const founderProduct = 'founder_test';
export class FounderAccountMismatch extends Error {}
export class InvalidFounderReceipt extends Error {}

export async function verifyFounderTest({subject, token, product, accessToken, db}, request = fetch, notification = null){
    if((!subject && !notification) || !accessToken || !/^[a-z0-9_][a-z0-9_.]*$/.test(product ?? '') ||
       typeof token !== 'string' || !token || token === '.' || token === '..') throw Error('Invalid verification input');
    const base = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/' + founderPackage + '/purchases';
    const key = encodeURIComponent(token);
    const headers = {Authorization: 'Bearer ' + accessToken};
    const response = await request(base + '/productsv2/tokens/' + key, {headers, redirect: 'error'});
    if([400, 404, 410].includes(response.status)) throw new InvalidFounderReceipt('Unknown Play receipt');
    if(!response.ok) throw Error('Play verification failed');
    const receipt = await response.json();
    const status = receipt.purchaseStateContext?.purchaseState;
    if(notification){
        if(notification.cancelled && status !== 'CANCELLED') throw Error('Cancellation not yet visible');
        if(status === 'PENDING') throw Error('Purchase not yet visible');
        for(const tester of notification.testers){
            if(await founderAccount(tester) === receipt.obfuscatedExternalAccountId){
                subject = tester;
                break;
            }
        }
        if(!subject) throw Error('Unknown test account');
    }
    const owner = receipt.obfuscatedExternalAccountId;
    if(!receipt.testPurchaseContext || typeof owner !== 'string' || !/^[a-f0-9]{64}$/.test(owner) ||
       receipt.productLineItem?.length !== 1 || receipt.productLineItem[0].productId !== product ||
       !['PENDING', 'PURCHASED', 'CANCELLED'].includes(status)) throw new InvalidFounderReceipt('Unexpected Play receipt');
    if(status === 'PURCHASED' && !['ACKNOWLEDGEMENT_STATE_PENDING', 'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED'].includes(receipt.acknowledgementState)){
        throw new InvalidFounderReceipt('Unknown acknowledgement state');
    }
    if(owner !== await founderAccount(subject)){
        if(status === 'PURCHASED') throw new FounderAccountMismatch('Unexpected Play receipt owner');
        throw new InvalidFounderReceipt('Unexpected Play receipt');
    }
    const {data, error} = await db.rpc('record_founder_test', {
        owner_id: subject, digest_hex: await digest(token), verified_status: status
    });
    if(error || typeof data !== 'boolean') throw Error('Receipt persistence failed');
    if(data && status === 'PURCHASED' && receipt.acknowledgementState === 'ACKNOWLEDGEMENT_STATE_PENDING'){
        const ack = await request(base + '/products/' + product + '/tokens/' + key + ':acknowledge',
            {method: 'POST', headers: {...headers, 'Content-Type': 'application/json'}, body: '{}', redirect: 'error'});
        if(!ack.ok) throw Error('Acknowledgement requires retry');
    }
    return data;
}
