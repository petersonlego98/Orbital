import {identity, required, publisher, database, testers} from '../_shared/founder-runtime.ts';
import {handleNotification} from './handler.mjs';

Deno.serve(async (req: Request) => {
    try{
        const response = await handleNotification(req, {
            authenticate: async (req: Request) => {
                const claims = await identity(req, required('FOUNDER_PUSH_AUDIENCE'));
                return claims.email_verified === true && claims.email === required('FOUNDER_PUSH_EMAIL');
            },
            subscription: required('FOUNDER_PUSH_SUBSCRIPTION'),
            publisher, database, testers: testers(),
            audit: (event: string) => console.info('founder-notifications', event)
        });
        if(!response.ok) console.warn('founder-notifications', response.status);
        return response;
    }catch{
        console.error('founder-notifications configuration unavailable');
        return new Response(null, {status: 503});
    }
});
