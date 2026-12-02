# CloudSync: fallback do Cloudflare com Supabase

Este documento descreve a configuração **implementada** de sincronização do estado do jogador,
com Cloudflare como provedor principal e Supabase Edge Functions como fallback. O objetivo é
evitar a indisponibilidade quando a cota diária gratuita da Cloudflare se esgota, sem exigir
uma nova versão do APK.

## Componentes

| Arquivo | Função |
|---|---|
| `core/src/orbital/service/CloudSyncService.java` | Cliente: remote config, `GET /bootstrap`, `POST /sync`, failover e dirty flag. |
| `core/src/orbital/ClientLauncher.java` | Chama `bootstrap()` ao carregar e `updateLocalState()` a cada save. |
| `android/src/orbital/android/AndroidLauncher.java` | Define a URL do JSON de configuração remota. |
| `deploy/cloudflare/worker.js` | Rotas `/api/bootstrap` e `/api/sync` (KV opcional). |
| `supabase/functions/{bootstrap,sync}/index.ts` | Mesmo contrato no fallback. |
| `supabase/migrations/20261201000000_player_states.sql` | Tabela `player_states` com RLS. |
| `deploy/cloud-sync/cloud-sync.json` | URLs e kill switch `forceFallback`. |

## Contrato de API

- `GET <base>/bootstrap` → JSON do estado salvo, ou `{}`.
- `POST <base>/sync` → body `{"playerId":"<uuid>","state":{...}}`; resposta 2xx.

O `playerId` não é mais enviado na URL do `/bootstrap`: o identificador vem do token e
expô-lo em query strings poderia vazá-lo em logs e proxies. O campo no body do `/sync`
é mantido por compatibilidade, mas também é ignorado pelos backends.

As duas rotas exigem `Authorization: Bearer <Google ID token>`. O token vem do fluxo
`Play Games → authCode → Worker /token → idToken` e é reaproveitado por `CloudSyncService`.
Tanto o Worker quanto as Edge Functions verificam RS256 contra o JWKS do Google, `iss`, `aud`
(`GOOGLE_CLIENT_ID`) e `exp`, e derivam o `playerId` do claim `sub` — o valor enviado no body é
ignorado. Num 401 o cliente pede um novo `authCode`; jogadores sem login não sincronizam.

O estado atual é intencionalmente pequeno: `name`, `color`, `build` e `savedAt`. Ele pode ser
ampliado em `ClientLauncher.updateCloudState()` sem alterar o protocolo.

## Failover

`CloudSyncService.shouldFailover()` troca para o fallback em **404, 429, 5xx ou erro de
rede/timeout**. A troca vale pelo restante do processo; reiniciar o app volta a tentar o
primário. O campo `forceFallback` do JSON remoto desativa o primário imediatamente em todos
os clientes na próxima abertura. O Worker responde 429 quando os limites de requisição são
atingidos. O fallback aponta para o projeto `orbital-cloud-sync` (ref em `local.properties`,
gitignored), com as duas functions e as migrations já publicadas; o secret `GOOGLE_CLIENT_ID` ainda está
pendente, portanto as chamadas ao fallback retornam 401 até ele ser criado. Por enquanto o fallback
fica desativado: `orbital.service.supabase` precisa ser `true` para o cliente usá-lo.

## Configuração

1. Supabase: ver `supabase/README.md` (SQL + deploy das duas functions sem JWT verify).
2. Cloudflare: ver `deploy/cloudflare/README.md` (rotas `/api/*` e KV opcional).
3. `deploy/cloud-sync/cloud-sync.json` já usa a URL do projeto Orbital; publique-o.
   O cliente ignora valores que ainda contenham `SEU-PROJETO`.
4. Se usar fork, ajuste a URL padrão em `AndroidLauncher.onCreate()` (branch `master`).
5. Faça `wrangler deploy` para publicar as rotas `/api/*` e os limites de requisição.

No Android, o mesmo login do Play Games é exigido para entrar/criar partidas com jogadores;
o multiplayer local com bots e o desktop/servidor headless não são afetados.

## Economia dos planos gratuitos

- `bootstrapCooldownMs` = 5 min; `/sync` apenas quando `dirty`.
- Timeout de 15 s para cobrir o "acordar" de um projeto Supabase pausado.
- KV opcional na Cloudflare evita depender de memória volátil sem pagar D1.
- Use `forceFallback: true` como kill switch antes de atingir a cota diária do Worker.

## Configuração necessária

- Cloudflare: secret `GOOGLE_CLIENT_ID` (o mesmo web client usado por `/token`).
- Supabase: `supabase secrets set GOOGLE_CLIENT_ID=<web-client-id>`.

## Limitação

O token é uma credencial de curta duração e o cliente precisa renová-lo via Play Games. Mesmo
com autenticação, não armazene dados sensíveis no estado sincronizado: o replay de um token
válido ainda é possível até ele expirar.
