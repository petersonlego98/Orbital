# Orbital online — Cloudflare free tier

Event-sourced relay: the client sends only commands (compact varint frames), the Worker assigns an
authoritative `seq`/`tick` and broadcasts it. Room state lives in Worker memory (last 1000 events
per room) — D1 is not used. Clients catch up after a disconnect by sending their last applied
`seq`. No full-state snapshot per tick — that is what keeps the session in the kbps range.

## Deploy (one time)

```bash
cd deploy/cloudflare
wrangler login
wrangler deploy
```

That's it — no D1 database, no Durable Object, no paid resource. The SSE endpoint is
`https://orbital-online.<your-subdomain>.workers.dev/events?room=default`.

The Java client is `SseClient` (same connect/send/receive API as the old `WsClient`), used by
`OnlineClient`. Commands are POSTed to `/event?room=default`.

## Player state sync

The Worker also implements the CloudSync contract under `/api`:

- `GET /api/bootstrap` → stored state JSON, or `{}` when absent (the player id comes from the token).
- `POST /api/sync` with `{"playerId":"<uuid>","state":{...}}` → stores it and returns `{"ok":true}`.

Both routes require `Authorization: Bearer <Google ID token>`. The Worker verifies the JWT
against Google's JWKS and uses the `sub` claim as the player id, so a caller cannot read or
overwrite another player's state. `GOOGLE_CLIENT_ID` is the expected audience. A 401 tells the
client to request a fresh auth code via Play Games.

State is stored in the Supabase table `public.player_states`, the same rows the fallback Edge
Functions use, once both secrets below are set (the service role key comes from the Supabase
dashboard, Project Settings → API; never put it in the APK):

```
npx wrangler secret put SUPABASE_URL          # https://<project-ref>.supabase.co
npx wrangler secret put SUPABASE_SERVICE_KEY  # service_role key
```

Without them the Worker falls back to a KV namespace named `PLAYER_STATE` (free tier: 1,000
writes/day), and without that to Worker memory, which is volatile and only meant for
`wrangler dev`. A Supabase error answers 502, which makes the client fail over to the Edge
Functions. The base URL used in `deploy/cloud-sync/cloud-sync.json` is
`https://orbital-online.<your-subdomain>.workers.dev/api`. A Supabase Edge Function pair
exposes the same endpoints as fallback — see `deploy/cloud-sync/README.md` and
`supabase/README.md`.

## Rate limits and abuse protection

`wrangler.toml` declares four Workers Rate Limiting API bindings (approximate limits,
per Cloudflare location; requires Wrangler >= 4.36.0):

| Binding | Routes | Key | Budget |
|---|---|---|---|
| `CLOUD_API_LIMITER` | `/api/bootstrap`, `/api/sync` | verified Google `sub` | 10 / 60 s |
| `TOKEN_LIMITER` | `/token` | edge IP | 20 / 60 s |
| `RELAY_LIMITER` | `/events` (weight 10), `/event` (weight 1) | room + edge IP | 600 / 60 s |
| `PUBLIC_LIMITER` | `/health`, root, unknown paths | edge IP | 20 / 60 s |

Exceeding a limit returns `429 {"error":"rate_limited"}` with `Retry-After: 60`. The
client already treats 429 as a failover signal for CloudSync. Unauthenticated routes use
the edge IP because there is no stable user id; authenticated routes use the verified
subject, never a caller-supplied id. `/token` also rejects any request carrying an
`Origin` header (the native client sends none), and `/event` caps frames at 4 KiB with
strict length validation.

The bindings are optional in code so `wrangler dev` still works; they become active on
the next `wrangler deploy`. Re-deploying is also required to publish the `/api/*` routes —
the currently deployed Worker predates them and returns the generic root response.

## Play Games → EOS token exchange

The same Worker exposes `POST /token`. The app sends the one-time Play Games server auth code;
the Worker exchanges it with Google using the **web** OAuth client secret and returns the ID token
that EOS Connect needs (`EOS_ECT_GOOGLE_ID_TOKEN`).

Request body sent by `EosIdentityBridge`:

```json
{"authCode": "<server auth code from requestServerSideAccess>"}
```

Success response:

```json
{"idToken": "<Google ID token>"}
```

Errors are JSON too: `method_not_allowed`, `invalid_json`, `missing_authCode`,
`token_exchange_not_configured`, `google_token_request_failed`, `token_exchange_failed`,
`invalid_id_token`.

Set the secrets once, then deploy:

```bash
cd deploy/cloudflare
wrangler login
npx wrangler secret put GOOGLE_CLIENT_ID
npx wrangler secret put GOOGLE_CLIENT_SECRET
npx wrangler deploy
```

Use the **Game server / Web application** OAuth client from Play Console, not the Android client.
The secret stays in the Worker; never put it in the APK or in `wrangler.toml`.

Finally set `orbital.eos.tokenExchangeUrl` in `local.properties` (gitignored) to:

```text
https://orbital-online.<your-subdomain>.workers.dev/token
```

and enable it with `orbital.service.eos=true`. With that flag off, the URL is not injected into
the APK and no auth code is exchanged.

## Client

Java side (in `core`):

- `net/events/EventRecord`, `EventCodec`, `EventStore`, `EventRecorder`, `EventTypeIds` — the
  append-only log and compact codec.
- `net/online/SseClient`, `OnlineClient` — SSE transport (the older `WsClient` remains only for the
  legacy WebSocket path) and event envelope.

Enable the server-side log with `-Dorbital.eventlog=1 -Dorbital.eventlog.dir=<folder>`.

## Free tier limits (100% free, no payment method needed)

- Workers: **100k requests/day**. One long-lived SSE connection is one request, so normal play
  uses a handful of requests per day — nowhere near the cap.
- D1: **not used**. The old design wrote one row per event and would hit the 100k writes/day cap
  in minutes. Room state now lives in Worker memory (last 1000 events per room).
- Durable Objects: **not used** (paid on the current pricing).
- Trade-off: if the Worker is evicted, in-memory events are lost; clients reconnect from their
  last applied seq and the game requests a keyframe. There is no persistent history.

`wrangler.toml` contains only `name`, `main` and `compatibility_date` — nothing billable.

## Authoritative mode (implemented)

Enable on the server with `-Dorbital.authoritative=1` (optionally `-Dorbital.tickrate=60`). When
on:

- `Logic.update()` advances `state.tick` with `FixedStep` — whole, equal ticks instead of the
  variable `delta * 60f`. Given the same elapsed time, every run produces the same tick sequence.
- `NetServer.sync()` stops sending full-state snapshots and flushes the event log instead, via
  `EventReplicator` (one batched, reliable binary frame per tick).
- The server must also start the log with `-Dorbital.eventlog=1`.

Both flags are opt-in: without them the legacy variable-step loop and ArcNet snapshots are
byte-for-byte unchanged. The clients still need the matching apply side (keyframe + event replay)
before an end-to-end match can run — that is the next step.

## Client apply side (implemented)

- `EventApplier` receives batches, drops duplicates from reconnects, applies in commit order and
  flags gaps that need a resync.
- `WorldEventApplier` maps event ids to real world changes (tile/build/unit/config/wave/game over).
- `OnlineSession` installs the binary handler on the client, applies events and acknowledges the
  cursor; `NetClient.update()` uses it instead of the legacy UDP snapshot path when authoritative
  mode is on.
- 18 online tests pass (codec, store, fixed step, mode, applier).

## Keyframe / recovery (implemented)

- `KeyframeStore` writes the full world (via `NetworkIO.writeWorld`) as numbered `.kf` files,
  named by the event seq they correspond to, and prunes old ones.
- `KeyframeManager` writes one at session start and every 500 events, using any connected player
  as the world source.
- A client that asks for recovery (`orbital.keyframe.request`) receives the newest keyframe at or
  before its cursor plus the world payload; `OnlineSession` loads it and resumes replay from there.
- 20 online tests pass (codec, store, fixed step, mode, applier, keyframes).

## Deterministic RNG (implemented)

- `TickRng` re-seeds both global RNGs (`GlobalVars.rand` and `Mathf.rand`) from
  `hash(seed0, seed1, tick)` at the start of every tick — covers ~330 call sites without rewriting
  them. Opt-in via authoritative mode; single-player is unchanged.
- `Logic.update()` now runs the full simulation **once per fixed tick** (the previous code advanced
  the tick by N but simulated once, which diverged between 30fps and 60fps clients).
- `NetClient` no longer overwrites the seed mid-tick in authoritative mode; `Team`/`Pathfinder`/
  `SuppressionFieldAbility` no longer use identity `hashCode()` as a seed (stable `team.id`/`unit.id`).
- 25 online tests pass (codec, store, fixed step, mode, applier, keyframes, tick RNG).

## Server-side input authority (implemented)

- `InputCommand` carries only intentions (aim, movement vector, shoot/boost/build flags), ~10-16
  bytes per tick, never the resulting position.
- `InputSender` samples the local player each tick and sends via the binary channel.
- `InputReplicator` buffers commands by tick on the server; `InputSimulator` derives the unit's
  state from the command and the unit's own physics. A modified client can no longer teleport or
  set an impossible velocity — the legacy `strict` distance check is no longer the only authority.
- `Logic` applies buffered inputs at the start of each authoritative tick, after `TickRng`.
- 29 online tests pass (adds input round-trip and buffer dedupe/fallback).

## Unique sector per 4-player squad (implemented)

- `SquadSectorRegistry` persists `squadId -> {seed, uuids[], createdAt}` under a settings key and
  is saved immediately on assignment. A group of up to 4 players always gets the same sector seed;
  a different group gets a different seed, checked against a used-seed set to avoid collisions.
- `SquadAssigner` assigns the connecting player to a squad and its team slot (sharded/crux/malis/green).
- `SquadSectorGenerator` generates a 256x256 4-quadrant sector from the squad seed — terrain, lakes
  and deposits all differ per seed. `SquadSectorSession` saves it as `squad-<id>.msav` so a reload
  never changes the map.
- Server commands: `squad <id>` generates/persists the sector, `squads` lists groups and seeds.
- 31 online tests pass (adds quadrant/team/seed-difference checks).

## Not implemented yet

- End-to-end match test across the Cloudflare relay (needs a deployed Worker; no D1 is used).
- Real client UI toggle for authoritative mode (today it is activated by `-Dorbital.authoritative=1`).
- Multiple squads simulated simultaneously in one JVM (the engine has one global world; use one
  server process per squad, or the Cloudflare room as the cross-process session id).
