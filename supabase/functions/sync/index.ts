import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

// POST /sync with {"playerId":"<uuid>","state":{...}} -> upserts the player state.
// Requires Authorization: Bearer <Google ID token>; the player id comes from the token's sub.

const CERTS_URL = "https://www.googleapis.com/oauth2/v3/certs";
const ISSUERS = ["https://accounts.google.com", "accounts.google.com"];

// The official client is native and sends no Origin header. No wildcard CORS: a browser
// must not be able to call an authenticated endpoint from an arbitrary page.
const cors = {
  "Access-Control-Allow-Headers": "content-type, authorization",
  "Access-Control-Allow-Methods": "GET,POST,OPTIONS"
};

function json(obj: unknown, status = 200){
  return new Response(JSON.stringify(obj), {
    status,
    headers: {...cors, "Content-Type": "application/json"}
  });
}

function b64urlBytes(value: string): Uint8Array{
  const base64 = value.replace(/-/g, "+").replace(/_/g, "/");
  const pad = base64.length % 4 ? "=".repeat(4 - base64.length % 4) : "";
  const binary = atob(base64 + pad);
  return Uint8Array.from(binary, c => c.charCodeAt(0));
}

// Deno's built-in WebCrypto types expose JsonWebKey; keep this loose so older runtimes work too.
let cachedJwks: any = null;
let jwksFetchedAt = 0;

async function jwks(){
  if(cachedJwks && Date.now() - jwksFetchedAt < 3_600_000) return cachedJwks;
  const res = await fetch(CERTS_URL);
  if(!res.ok) throw new Error("jwks_fetch_failed");
  cachedJwks = await res.json();
  jwksFetchedAt = Date.now();
  return cachedJwks;
}

/** @return the verified Google subject, or null for any invalid/expired token. */
async function authenticate(req: Request): Promise<string | null>{
  const header = req.headers.get("Authorization") || "";
  if(!header.startsWith("Bearer ")) return null;
  try{
    const parts = header.slice(7).split(".");
    if(parts.length !== 3) return null;
    const jose = JSON.parse(new TextDecoder().decode(b64urlBytes(parts[0])));
    const claims = JSON.parse(new TextDecoder().decode(b64urlBytes(parts[1])));

    if(jose.alg !== "RS256") return null;
    if(!ISSUERS.includes(claims.iss)) return null;
    if(claims.aud !== Deno.env.get("GOOGLE_CLIENT_ID")) return null;
    if(!claims.exp || claims.exp * 1000 < Date.now()) return null;
    if(!claims.sub) return null;

    const keyData = (await jwks()).keys.find(k => k.kid === jose.kid);
    if(!keyData) return null;
    const key = await crypto.subtle.importKey(
      "jwk", keyData, {name: "RSASSA-PKCS1-v1_5", hash: "SHA-256"}, false, ["verify"]
    );
    const ok = await crypto.subtle.verify(
      {name: "RSASSA-PKCS1-v1_5"}, key, b64urlBytes(parts[2]),
      new TextEncoder().encode(parts[0] + "." + parts[1])
    );
    return ok ? claims.sub : null;
  }catch(_e){
    return null;
  }
}

Deno.serve(async (req) => {
  if(req.method === "OPTIONS") return new Response("ok", {headers: cors});
  if(req.method !== "POST") return json({error: "method_not_allowed"}, 405);

  const subject = await authenticate(req);
  if(!subject) return json({error: "unauthorized"}, 401);

  let body: {state?: unknown};
  try{
    body = await req.json();
  }catch(_e){
    return json({error: "invalid_json"}, 400);
  }
  if(body.state == null) return json({error: "invalid_payload"}, 400);

  const db = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
  );
  const {error} = await db.from("player_states").upsert(
    {player_id: subject, state: body.state, updated_at: new Date().toISOString()},
    {onConflict: "player_id"}
  );

  if(error) return json({error: error.message}, 500);
  // The client ignores the body on success; it only needs a 2xx status.
  return json({ok: true});
});
