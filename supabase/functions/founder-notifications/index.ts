import {identity, required, publisher, database, testers} from '../_shared/founder-runtime.ts';
import {handleNotification} from './handler.mjs';

Deno.serve(req => handleNotification(req, {
    authenticate: async (req: Request) => {
        const claims = await identity(req, required('FOUNDER_PUSH_AUDIENCE'));
        return claims.email_verified === true && claims.email === required('FOUNDER_PUSH_EMAIL');
    },
    subscription: required('FOUNDER_PUSH_SUBSCRIPTION'),
    publisher, database, testers: testers()
}));
