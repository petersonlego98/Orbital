import {createClient} from 'npm:@supabase/supabase-js@2';
import {createRemoteJWKSet, importPKCS8, jwtVerify, SignJWT} from 'npm:jose@6';
export function required(name: string){
    const value = Deno.env.get(name);
    if(!value) throw Error('Missing test configuration');
    return value;
}

const keys = createRemoteJWKSet(new URL('https://www.googleapis.com/oauth2/v3/certs'));
export async function identity(req: Request, audience: string){
    const header = req.headers.get('authorization') ?? '';
    if(!header.startsWith('Bearer ')) throw Error('Authentication required');
    const {payload} = await jwtVerify(header.slice(7), keys, {
        algorithms: ['RS256'], issuer: ['accounts.google.com', 'https://accounts.google.com'],
        audience, requiredClaims: ['exp', 'sub', 'iat']
    });
    return payload;
}

export async function publisher(){
    return publisherFor(JSON.parse(required('FOUNDER_TEST_SERVICE_ACCOUNT')));
}

export async function publisherFor(credentials: {private_key: string, client_email: string}){
    const url = 'https://oauth2.googleapis.com/token';
    const key = await importPKCS8(credentials.private_key, 'RS256');
    const assertion = await new SignJWT({scope: 'https://www.googleapis.com/auth/androidpublisher'})
        .setProtectedHeader({alg: 'RS256'}).setIssuer(credentials.client_email)
        .setAudience(url).setIssuedAt().setExpirationTime('5m').sign(key);
    const response = await fetch(url, {method: 'POST', redirect: 'error', body: new URLSearchParams({
        grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion
    })});
    if(!response.ok) throw Error('Publisher unavailable');
    return (await response.json()).access_token;
}


export function database(){
    return createClient(required('SUPABASE_URL'), required('SUPABASE_SERVICE_ROLE_KEY'));
}

export function testers(){
    return new Set((Deno.env.get('FOUNDER_TEST_SUBJECTS') ?? '').split(',').map(s => s.trim()).filter(Boolean));
}
