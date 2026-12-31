import {database, identity, publisherFor, required} from '../_shared/founder-runtime.ts';
import {handleCommercial} from './handler.mjs';
import {commercialCredential} from './credential.mjs';

Deno.serve(req => handleCommercial(req, {
    enabled: false,
    authenticate: async (request: Request) => (await identity(request, required('GOOGLE_CLIENT_ID'))).sub,
    publisher: () => publisherFor(commercialCredential(required('FOUNDER_COMMERCIAL_SERVICE_ACCOUNT'))),
    database
}));
