import {identity, required, publisherFor, database} from '../_shared/founder-runtime.ts';
import {commercialCredential} from '../founder/credential.mjs';
import {receive} from './receive.mjs';

Deno.serve(async req => {
    if(req.method !== 'POST') return new Response(null,{status:405});
    try{
        const claims = await identity(req, required('SUPABASE_URL') + '/functions/v1/founder-events');
        if(claims.email_verified !== true || claims.email !== 'orbital-commercial-push@orbital-play-games.iam.gserviceaccount.com'){
            return new Response(null,{status:403});
        }
    }catch{
        return new Response(null,{status:401});
    }
    try{
        await receive(await req.json(), database(), () =>
            publisherFor(commercialCredential(required('FOUNDER_COMMERCIAL_SERVICE_ACCOUNT'))));
        return new Response(null,{status:204});
    }catch{
        return new Response(null,{status:503});
    }
});
