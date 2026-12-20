import {handleFounder} from './handler.mjs';
import {identity, required, publisher, database, testers} from '../_shared/founder-runtime.ts';

Deno.serve(req => handleFounder(req, {
    authenticate: async (req: Request) => (await identity(req, required('GOOGLE_CLIENT_ID'))).sub,
    publisher, database, testers: testers()
}));
