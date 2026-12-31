const expectedEmail = 'orbital-founder-commercial@orbital-play-games.iam.gserviceaccount.com';

export function commercialCredential(raw){
    let value;
    try{
        value = JSON.parse(raw);
    }catch{
        throw Error('Invalid commercial service account');
    }
    if(value?.type !== 'service_account' || value.project_id !== 'orbital-play-games' ||
       value.client_email !== expectedEmail || typeof value.private_key !== 'string' ||
       !value.private_key.startsWith('-----BEGIN PRIVATE KEY-----')){
        throw Error('Invalid commercial service account');
    }
    return value;
}
