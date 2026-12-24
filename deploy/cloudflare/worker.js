/**
 * Orbital online relay — 100% Cloudflare free tier.
 *
 * No Durable Objects (paid) and no D1 writes (100k/day cap). Each room keeps its
 * event log and the set of connected clients in the Worker's memory. Clients
 * open one long-lived SSE stream (GET /events) and post commands (POST /event).
 * One SSE connection is one Worker request, so daily request usage stays tiny.
 *
 * Also hosts GET /api/bootstrap and POST /api/sync (player state in Supabase), and POST /token: exchanges a Play Games server auth code for a Google
 * ID token using the GOOGLE_CLIENT_ID / GOOGLE_CLIENT_SECRET Worker secrets.
 * That token is what EosIdentityBridge passes to EOS_Connect_Login.
 *
 * Trade-off: if the Worker is evicted, in-memory events are lost and clients
 * reconnect from their last applied seq (the game can request a keyframe).
 *
 * Public routes are protected by the Workers Rate Limiting API bindings declared in
 * wrangler.toml: authenticated CloudSync calls are keyed by the verified Google sub,
 * while the unauthenticated relay/token routes are keyed by the edge IP. Limits are
 * approximate and apply per Cloudflare location.
 */

const OP_JOIN = 1;
const OP_EVENT = 2;
const OP_KEYFRAME = 3;
const OP_ACK = 4;

/** Max events retained per room (memory hygiene). */
const MAX_EVENTS = 1000;
/** How often the SSE loop checks for new events (ms). */
const POLL_MS = 200;

const GOOGLE_TOKEN_URL = 'https://oauth2.googleapis.com/token';
const GOOGLE_CERTS_URL = 'https://www.googleapis.com/oauth2/v3/certs';
const GOOGLE_ISSUERS = ['https://accounts.google.com', 'accounts.google.com'];

// Google JWKS cache. The same helper is used by both /api routes to authenticate CloudSync.
let jwksCache = null, jwksFetchedAt = 0;

function b64urlBytes(value){
  const base64 = value.replace(/-/g, '+').replace(/_/g, '/');
  const pad = base64.length % 4 ? '='.repeat(4 - base64.length % 4) : '';
  const binary = atob(base64 + pad);
  return Uint8Array.from(binary, c => c.charCodeAt(0));
}

async function googleJwks(){
  if(jwksCache && Date.now() - jwksFetchedAt < 3600_000) return jwksCache;
  const res = await fetch(GOOGLE_CERTS_URL);
  if(!res.ok) throw new Error('jwks_fetch_failed');
  jwksCache = await res.json();
  jwksFetchedAt = Date.now();
  return jwksCache;
}

/**
 * Verifies the Google ID token with RS256 against Google's public keys. The CloudSync endpoints
 * accept no anonymous requests: the player id comes from the verified `sub` claim.
 */
async function authenticate(request, env){
  const header = request.headers.get('Authorization') || '';
  if(!header.startsWith('Bearer ')) return null;
  try{
    const token = header.slice(7);
    const parts = token.split('.');
    if(parts.length !== 3) return null;
    const jose = JSON.parse(new TextDecoder().decode(b64urlBytes(parts[0])));
    const claims = JSON.parse(new TextDecoder().decode(b64urlBytes(parts[1])));
    if(jose.alg !== 'RS256') return null;
    if(!GOOGLE_ISSUERS.includes(claims.iss)) return null;
    if(!env.GOOGLE_CLIENT_ID || claims.aud !== env.GOOGLE_CLIENT_ID) return null;
    if(!claims.exp || claims.exp * 1000 < Date.now()) return null;
    if(!claims.sub) return null;

    const jwk = (await googleJwks()).keys.find(k => k.kid === jose.kid);
    if(!jwk) return null;
    const key = await crypto.subtle.importKey('jwk', jwk,
      {name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256'}, false, ['verify']);
    const ok = await crypto.subtle.verify(
      {name: 'RSASSA-PKCS1-v1_5'}, key, b64urlBytes(parts[2]),
      new TextEncoder().encode(parts[0] + '.' + parts[1]));
    return ok ? claims : null;
  }catch(e){
    return null;
  }
}

function jsonResponse(obj, status = 200, headers = {}){
  return new Response(JSON.stringify(obj), {
    status,
    headers: {'Content-Type': 'application/json', ...headers}
  });
}

function tooManyRequests(){
  return jsonResponse({error: 'rate_limited'}, 429, {'Retry-After': '60'});
}

function clientIp(request){
  //Unauthenticated routes have no stable user id, so the edge IP is the only usable key.
  return request.headers.get('cf-connecting-ip') || 'unknown';
}

/** Bindings are optional so `wrangler dev` keeps working without them. */
async function overLimit(env, binding, key, delta = 1){
  const limiter = env[binding];
  if(!limiter) return false;
  try{
    const result = await limiter.limit({key, delta});
    return !result.success;
  }catch(e){
    //Availability first: a misconfigured limiter must not take the game offline.
    return false;
  }
}

/**
 * Player profile state for GET /api/bootstrap and POST /api/sync.
 *
 * Storage, first one configured wins:
 *   1. Supabase table public.player_states (secrets SUPABASE_URL + SUPABASE_SERVICE_KEY): the same
 *      rows the Supabase Edge Functions read and write, so a failover never sees another profile.
 *   2. KV binding PLAYER_STATE (free tier: only 1,000 writes/day).
 *   3. Worker memory: volatile, for `wrangler dev` only.
 * Upstream failures throw, so the route answers 502 and the client fails over to the Edge Functions.
 */
const PLAYER_STATES = new Map();

function supabaseConfigured(env){
  return Boolean(env.SUPABASE_URL && env.SUPABASE_SERVICE_KEY);
}

function supabaseFetch(env, path, init = {}){
  const base = String(env.SUPABASE_URL).replace(/\/+$/, '');
  return fetch(base + '/rest/v1/' + path, {
    ...init,
    headers: {
      apikey: env.SUPABASE_SERVICE_KEY,
      Authorization: 'Bearer ' + env.SUPABASE_SERVICE_KEY,
      'Content-Type': 'application/json',
      ...(init.headers || {})
    }
  });
}

async function readPlayerState(env, id){
  if(supabaseConfigured(env)){
    const res = await supabaseFetch(env,
      'player_states?select=state&limit=1&player_id=eq.' + encodeURIComponent(id));
    if(!res.ok) throw new Error('supabase_read_' + res.status);
    const rows = await res.json();
    return rows.length > 0 ? rows[0].state : null;
  }
  if(env.PLAYER_STATE) return await env.PLAYER_STATE.get('player:' + id, 'json');
  return PLAYER_STATES.get(id) ?? null;
}

async function writePlayerState(env, id, state){
  if(supabaseConfigured(env)){
    const res = await supabaseFetch(env, 'player_states?on_conflict=player_id', {
      method: 'POST',
      headers: {Prefer: 'resolution=merge-duplicates,return=minimal'},
      body: JSON.stringify({player_id: id, state, updated_at: new Date().toISOString()})
    });
    if(!res.ok) throw new Error('supabase_write_' + res.status);
    return;
  }
  if(env.PLAYER_STATE) await env.PLAYER_STATE.put('player:' + id, JSON.stringify(state));
  else PLAYER_STATES.set(id, state);
}

/** Kind of Supabase key configured, read from its prefix or JWT role claim; never the key itself. */
function supabaseKeyKind(key){
  if(key.startsWith('sb_secret_')) return 'secret';
  if(key.startsWith('sb_publishable_')) return 'publishable';
  const role = jwtClaims(key)?.role;
  return role === 'service_role' || role === 'anon' ? role : 'unknown';
}

/** @return decoded JWT claims, or null when the id token is malformed. */
function jwtClaims(jwt){
  const part = typeof jwt === 'string' ? jwt.split('.')[1] : null;
  if(!part) return null;
  const base64 = part.replace(/-/g, '+').replace(/_/g, '/');
  const pad = base64.length % 4 ? '='.repeat(4 - base64.length % 4) : '';
  try{
    return JSON.parse(atob(base64 + pad));
  }catch(e){
    return null;
  }
}

/**
 * Play Games hands the app a one-time server auth code. Exchange it here so the
 * Google web client secret never ships inside the APK. The returned id_token is
 * consumed by EOS Connect as EOS_ECT_GOOGLE_ID_TOKEN.
 */
async function exchangeAuthCode(request, env){
  if(request.method !== 'POST'){
    return jsonResponse({error: 'method_not_allowed'}, 405);
  }

  let body;
  try{
    body = await request.json();
  }catch(e){
    return jsonResponse({error: 'invalid_json'}, 400);
  }

  const code = typeof body?.authCode === 'string' ? body.authCode.trim() : '';
  if(!code){
    return jsonResponse({error: 'missing_authCode'}, 400);
  }

  const clientId = env.GOOGLE_CLIENT_ID;
  const clientSecret = env.GOOGLE_CLIENT_SECRET;
  if(!clientId || !clientSecret){
    return jsonResponse({error: 'token_exchange_not_configured'}, 503);
  }

  const form = new URLSearchParams();
  form.set('client_id', clientId);
  form.set('client_secret', clientSecret);
  form.set('code', code);
  form.set('grant_type', 'authorization_code');
  //requestServerSideAccess() does not use a redirect URI; Google expects it empty.
  form.set('redirect_uri', '');

  let tokenResponse, token;
  try{
    tokenResponse = await fetch(GOOGLE_TOKEN_URL, {
      method: 'POST',
      headers: {'Content-Type': 'application/x-www-form-urlencoded'},
      body: form.toString()
    });
    token = await tokenResponse.json();
  }catch(e){
    return jsonResponse({error: 'google_token_request_failed'}, 502);
  }

  if(!tokenResponse.ok || !token.id_token){
    return jsonResponse({
      error: 'token_exchange_failed',
      detail: token.error || 'no_id_token'
    }, 401);
  }

  const claims = jwtClaims(token.id_token);
  const audience = claims?.aud;
  const audienceOk = audience === clientId
    || (Array.isArray(audience) && audience.includes(clientId));
  const issuerOk = claims?.iss === 'https://accounts.google.com'
    || claims?.iss === 'accounts.google.com';
  if(!audienceOk || !issuerOk){
    return jsonResponse({error: 'invalid_id_token'}, 401);
  }

  return jsonResponse({idToken: token.id_token});
}

/** room name -> { seq, tick, events: [], clients: Set<function> } */
const rooms = new Map();

function getRoom(name){
  let room = rooms.get(name);
  if(!room){
    room = {seq: 0n, tick: 0n, events: [], clients: new Set()};
    rooms.set(name, room);
  }
  return room;
}

// ---- varint helpers (unsigned LEB128) ----
function readVarint(view, state){
  let result = 0n, shift = 0n, byte;
  do{
    byte = view.getUint8(state.offset++);
    result |= BigInt(byte & 0x7f) << shift;
    shift += 7n;
  }while(byte & 0x80);
  return result;
}
function writeVarint(bytes, value){
  let v = BigInt(value);
  while(v > 0x7fn){ bytes.push(Number(v & 0x7fn) | 0x80); v >>= 7n; }
  bytes.push(Number(v));
}
function readZigzag(view, state){
  const n = readVarint(view, state);
  return Number((n >> 1n) ^ -(n & 1n));
}
function varintBytes(value){
  const out = [];
  writeVarint(out, value);
  return out;
}
function zigzag(value){
  const out = [];
  writeVarint(out, (BigInt(value) << 1n) ^ (BigInt(value) >> 63n));
  return out;
}

function eventFrame(event){
  return [OP_EVENT, ...varintBytes(event.seq), ...varintBytes(event.tick),
    ...zigzag(-1), ...varintBytes(event.typeId),
    ...varintBytes(event.payload.length), ...event.payload];
}

/**
 * Portal 3D room signaling mirroring tools/battle_gateway.py. Supabase (public.mp_signal) is the
 * store when SUPABASE_* secrets exist, because Workers do not share memory across isolates. The
 * in-memory maps below remain only for `wrangler dev` without Supabase configured.
 */
const MP_ROOMS = new Map();
const MP_ROOM_TTL_MS = 90_000;
const MP_OFFER_TTL_MS = 3_000;
const MP_CODE_PATH = /^\/rooms\/([23456789ABCDEFGHJKMNPQRSTUVWXYZ]{5,6})(\/ports)?$/;
const MP_ERRORS = {
  400: 'invalid request', 403: 'forbidden', 404: 'room not found',
  405: 'method not allowed', 409: 'room owned by another host'
};

function ipv4Bytes(ip){
  const parts = String(ip || '').split('.');
  if(parts.length !== 4) return null;
  const out = new Uint8Array(4);
  for(let i = 0; i < 4; i++){
    const n = Number(parts[i]);
    if(!Number.isInteger(n) || n < 0 || n > 255) return null;
    out[i] = n;
  }
  return out;
}

function bytesToBase64(bytes){
  let binary = '';
  for(let i = 0; i < bytes.length; i += 0x8000){
    binary += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  }
  return btoa(binary);
}

function base64ToBytes(text){
  const binary = atob(text);
  const out = new Uint8Array(binary.length);
  for(let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
  return out;
}

/** Calls public.mp_signal through PostgREST. Throws on transport/HTTP failure. */
async function mpSignal(env, action, args){
  const res = await supabaseFetch(env, 'rpc/mp_signal', {
    method: 'POST',
    body: JSON.stringify({p_action: action, ...args})
  });
  if(!res.ok) throw new Error('mp_signal_' + res.status);
  return await res.json();
}

/** Packs {ip, port} offers into the 6-byte records HttpSignaling expects. */
function mpPackPorts(offers){
  const active = [];
  for(const offer of offers){
    const ip4 = ipv4Bytes(offer.ip);
    const port = Number(offer.port);
    if(ip4 && Number.isInteger(port) && port >= 1024 && port <= 65535) active.push({ip4, port});
  }
  const out = new Uint8Array(active.length * 6);
  active.forEach((offer, i) => {
    out.set(offer.ip4, i * 6);
    out[i * 6 + 4] = offer.port >>> 8;
    out[i * 6 + 5] = offer.port & 0xff;
  });
  return out;
}

/** Isolate-memory room lookup; expired rooms are dropped on every call (dev fallback only). */
function mpMemoryRoom(code){
  const now = Date.now();
  for(const [key, room] of MP_ROOMS){
    if(room.expires <= now) MP_ROOMS.delete(key);
  }
  return MP_ROOMS.get(code) || null;
}

async function handlePortalSignaling(request, env, url){
  const match = url.pathname.match(MP_CODE_PATH);
  if(!match) return null;
  if(await overLimit(env, 'SIGNALING_LIMITER', 'signal:' + clientIp(request))){
    return tooManyRequests();
  }
  const code = match[1], ports = Boolean(match[2]);
  const ip = request.headers.get('cf-connecting-ip') || '';
  const useDb = supabaseConfigured(env);
  const ok = (body = null) => new Response(body, {
    status: 200,
    headers: {'Cache-Control': 'no-store', 'Content-Type': body ? 'application/octet-stream' : 'text/plain'}
  });
  const fail = (status) => new Response(MP_ERRORS[status] || 'request failed', {status});

  if(request.method === 'PUT' && !ports){
    const bytes = new Uint8Array(await request.arrayBuffer());
    if(bytes.byteLength < 6 || bytes.byteLength > 1200){
      return new Response('invalid advert length', {status: 400});
    }
    const prefix = new TextEncoder().encode('OMP1' + String.fromCharCode(code.length) + code);
    for(let i = 0; i < prefix.length; i++){
      if(bytes[i] !== prefix[i]) return new Response('invalid advert', {status: 400});
    }
    if(!useDb){
      const room = mpMemoryRoom(code);
      if(room && room.owner !== ip) return fail(409);
      MP_ROOMS.set(code, {owner: ip, advert: bytes, offers: new Map(), expires: Date.now() + MP_ROOM_TTL_MS});
      return ok();
    }
    try{
      const result = await mpSignal(env, 'put', {p_code: code, p_owner: ip, p_advert: bytesToBase64(bytes)});
      return result.status === 200 ? ok() : fail(result.status);
    }catch(e){
      console.error('[mp_signal]', e.message);
      return jsonResponse({error: 'signaling_unavailable'}, 502);
    }
  }

  if(request.method === 'POST' && ports){
    if(!ipv4Bytes(ip)) return new Response('invalid source address', {status: 400});
    const body = new Uint8Array(await request.arrayBuffer());
    if(body.byteLength !== 2) return new Response('invalid port body', {status: 400});
    const port = (body[0] << 8) | body[1];
    if(port < 1024) return new Response('invalid port', {status: 400});
    if(!useDb){
      const room = mpMemoryRoom(code);
      if(!room) return fail(404);
      room.offers.set(ip + ':' + port, {ip, port, expires: Date.now() + MP_OFFER_TTL_MS});
      return ok();
    }
    try{
      const result = await mpSignal(env, 'offer', {p_code: code, p_ip: ip, p_port: port});
      return result.status === 200 ? ok() : fail(result.status);
    }catch(e){
      console.error('[mp_signal]', e.message);
      return jsonResponse({error: 'signaling_unavailable'}, 502);
    }
  }

  const isDelete = request.method === 'DELETE' && !ports;
  if(request.method === 'GET' || isDelete){
    const action = isDelete ? 'delete' : (ports ? 'ports' : 'get');
    if(useDb){
      try{
        const result = await mpSignal(env, action, {p_code: code, p_owner: ip});
        if(result.status !== 200) return fail(result.status);
        if(action === 'get') return ok(base64ToBytes(result.advert));
        if(action === 'ports') return ok(mpPackPorts(result.offers || []));
        return ok();
      }catch(e){
        console.error('[mp_signal]', e.message);
        return jsonResponse({error: 'signaling_unavailable'}, 502);
      }
    }
    const room = mpMemoryRoom(code);
    if(!room) return fail(404);
    if(action === 'get') return ok(room.advert);
    if(room.owner !== ip) return fail(403);
    if(action === 'delete'){
      MP_ROOMS.delete(code);
      return ok();
    }
    //The host polls here, which also keeps the room alive while the lobby is open.
    const now = Date.now();
    room.expires = now + MP_ROOM_TTL_MS;
    const active = [];
    for(const [key, offer] of room.offers){
      if(offer.expires <= now){ room.offers.delete(key); continue; }
      if(active.length < 64) active.push(offer);
    }
    return ok(mpPackPorts(active));
  }
  return fail(405);
}

export default{
  async fetch(request, env){
    const url = new URL(request.url);
    const name = url.searchParams.get('room') || 'default';

    const signaling = await handlePortalSignaling(request, env, url);
    if(signaling) return signaling;

    if(url.pathname === '/api/bootstrap'){
      const claims = await authenticate(request, env);
      if(!claims) return jsonResponse({error: 'unauthorized'}, 401);
      //Key by the verified Google subject, never by a caller-supplied id.
      if(await overLimit(env, 'CLOUD_API_LIMITER', 'bootstrap:' + claims.sub)){
        return tooManyRequests();
      }
      try{
        const state = await readPlayerState(env, claims.sub);
        return jsonResponse(state ?? {});
      }catch(e){
        console.error('[bootstrap]', e.message);
        return jsonResponse({error: 'storage_unavailable'}, 502);
      }
    }

    if(url.pathname === '/api/sync' && request.method === 'POST'){
      const claims = await authenticate(request, env);
      if(!claims) return jsonResponse({error: 'unauthorized'}, 401);
      if(await overLimit(env, 'CLOUD_API_LIMITER', 'sync:' + claims.sub)){
        return tooManyRequests();
      }
      let body;
      try{
        body = await request.json();
      }catch(e){
        return jsonResponse({error: 'invalid_json'}, 400);
      }
      const state = body && body.state;
      if(state == null) return jsonResponse({error: 'invalid_payload'}, 400);
      //The id comes from the token, never from the request body.
      try{
        await writePlayerState(env, claims.sub, state);
      }catch(e){
        console.error('[sync]', e.message);
        return jsonResponse({error: 'storage_unavailable'}, 502);
      }
      return jsonResponse({ok: true});
    }

    if(url.pathname === '/token'){
      //The official client is native and sends no Origin header: reject browser-origin calls.
      if(request.headers.get('Origin')) return jsonResponse({error: 'origin_not_allowed'}, 403);
      //Each call performs a Google token exchange, so keep this route on a tight budget.
      if(await overLimit(env, 'TOKEN_LIMITER', 'token:' + clientIp(request))){
        return tooManyRequests();
      }
      return exchangeAuthCode(request, env);
    }

    if(url.pathname === '/health'){
      if(await overLimit(env, 'PUBLIC_LIMITER', 'health:' + clientIp(request))){
        return tooManyRequests();
      }
      return new Response('ok');
    }

    //Diagnostic: says which player-state store is active and whether Supabase accepts the
    //configured URL + key. Reads zero rows, so it never exposes player data.
    if(url.pathname === '/health/storage'){
      if(await overLimit(env, 'PUBLIC_LIMITER', 'health:' + clientIp(request))){
        return tooManyRequests();
      }
      if(!supabaseConfigured(env)){
        return jsonResponse({storage: env.PLAYER_STATE ? 'kv' : 'memory', ok: true});
      }
      try{
        const res = await supabaseFetch(env, 'player_states?select=player_id&limit=0');
        const keyKind = supabaseKeyKind(String(env.SUPABASE_SERVICE_KEY));
        //Only a service_role / secret key can write: RLS has no policies for anon or publishable.
        const ok = res.ok && (keyKind === 'service_role' || keyKind === 'secret');
        return jsonResponse({storage: 'supabase', ok, status: res.status, keyKind}, ok ? 200 : 502);
      }catch(e){
        return jsonResponse({storage: 'supabase', ok: false, error: 'unreachable'}, 502);
      }
    }

    if(url.pathname === '/events'){
      //One SSE connection is a long-lived request: charge it 10 units of the relay budget.
      if(await overLimit(env, 'RELAY_LIMITER', 'events:' + name + ':' + clientIp(request), 10)){
        return tooManyRequests();
      }
      //Long-lived Server-Sent Events stream: one request per client, no polling
      //requests from the client and no paid Durable Object.
      const room = getRoom(name);
      let cursor = BigInt(url.searchParams.get('after') || '0');
      const encoder = new TextEncoder();
      let send;
      let closed = false;

      let timer;
      const stream = new ReadableStream({
        start(controller){
          send = (frame) =>{
            if(closed) return;
            try{
              controller.enqueue(encoder.encode('data: ' + btoa(String.fromCharCode(...frame)) + '\n\n'));
            }catch(e){
              closed = true;
            }
          };
          room.clients.add(send);
          //Tell the client which seq the current world corresponds to.
          send([OP_KEYFRAME, ...varintBytes(room.seq)]);

          //setInterval (not an async pull loop) keeps the Worker responsive: each tick is a
          //separate callback and awaiting network time is free on the Workers free plan.
          timer = setInterval(() =>{
            if(closed) return;
            for(const event of room.events){
              if(event.seq > cursor){
                send(eventFrame(event));
                cursor = event.seq;
              }
            }
          }, POLL_MS);
        },
        cancel(){
          closed = true;
          if(timer) clearInterval(timer);
          if(send) room.clients.delete(send);
        }
      });

      //Cloudflare cancels the request when the client disconnects; release the timer then too.
      request.signal.addEventListener('abort', () =>{
        closed = true;
        if(timer) clearInterval(timer);
        if(send) room.clients.delete(send);
      });

      return new Response(stream, {
        headers: {
          'Content-Type': 'text/event-stream',
          'Cache-Control': 'no-cache, no-transform',
          'Connection': 'keep-alive',
          'X-Accel-Buffering': 'no'
        }
      });
    }

    if(url.pathname === '/event' && request.method === 'POST'){
      if(await overLimit(env, 'RELAY_LIMITER', 'event:' + name + ':' + clientIp(request))){
        return tooManyRequests();
      }
      const room = getRoom(name);
      const bytes = new Uint8Array(await request.arrayBuffer());
      if(bytes.byteLength === 0) return new Response('empty payload', {status: 400});
      if(bytes.byteLength > 4096) return new Response('payload too large', {status: 413});
      const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
      const state = {offset: 0};

      try{
        const op = view.getUint8(state.offset++);

        if(op === OP_JOIN || op === OP_ACK){
          //Join cursor is carried by /events?after=; ACK is only a pruning hint.
          return new Response('ok');
        }

        if(op === OP_EVENT){
          const typeId = Number(readVarint(view, state));
          const length = Number(readVarint(view, state));
          if(length < 0 || state.offset + length > bytes.length){
            return new Response('bad payload', {status: 400});
          }
          const payload = bytes.slice(state.offset, state.offset + length);

          //Authoritative sequencing: server assigns seq/tick, never the client.
          room.seq++;
          room.tick++;
          const event = {seq: room.seq, tick: room.tick, typeId, payload};
          room.events.push(event);
          if(room.events.length > MAX_EVENTS) room.events.shift();

          const frame = eventFrame(event);
          for(const client of room.clients) client(frame);
          return new Response('ok');
        }
      }catch(e){
        return new Response('bad frame', {status: 400});
      }

      return new Response('bad op', {status: 400});
    }

    if(await overLimit(env, 'PUBLIC_LIMITER', 'root:' + clientIp(request))){
      return tooManyRequests();
    }
    return new Response('Orbital online relay (free tier, SSE)', {status: 200});
  }
};
