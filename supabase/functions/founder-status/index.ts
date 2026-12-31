import {database, identity, publisherFor, required} from '../_shared/founder-runtime.ts';
import {commercialCredential} from '../founder/credential.mjs';
import {statusFor} from './handler.mjs';

Deno.serve(req => statusFor(req, {
    authenticate: async (request: Request) => (await identity(request, required('GOOGLE_CLIENT_ID'))).sub,
    publisher: () => publisherFor(commercialCredential(required('FOUNDER_COMMERCIAL_SERVICE_ACCOUNT'))),
    database
}));
