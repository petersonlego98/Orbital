# Configuração remota do CloudSync

O cliente Android lê este JSON no início da partida (`CloudSyncService.fetchRemoteConfig()`).
Ele define qual provedor atende `/bootstrap` e `/sync`, e permite trocar de provedor sem
publicar um novo APK.

> **Desativado por padrão.** Cloudflare e Supabase são opt-in: as URLs ficam em
> `local.properties` (gitignored) e os flags `orbital.service.cloudflare` /
> `orbital.service.supabase` precisam estar `true`. Este arquivo versionado está sem URLs de
> propósito — publique uma cópia preenchida apenas se for usar os serviços.

## Campos

| Campo | Significado |
|---|---|
| `primaryUrl` | Base do provedor principal (Cloudflare Worker). O cliente chama `<base>/bootstrap?playerId=...` e `POST <base>/sync`. |
| `fallbackUrl` | Base do fallback (Supabase Edge Functions). Mesmos sufixos `/bootstrap` e `/sync`. |
| `forceFallback` | `true` ignora o primário e usa o fallback desde a primeira requisição. |

## Publicar

1. Aplique o SQL e faça o deploy das Edge Functions conforme `supabase/README.md`. Falta o
   secret `GOOGLE_CLIENT_ID` no projeto Orbital.
2. `fallbackUrl` recebe a base `<ref-do-seu-projeto>.supabase.co/functions/v1` (sem o nome da
   function — o cliente acrescenta `/bootstrap` e `/sync`). Em forks, troque o ref pelo do seu
   projeto. O ref real fica apenas em `local.properties`, nunca neste arquivo versionado.
3. Ajuste `primaryUrl` se o seu Worker tiver outro domínio. O Worker deste repositório
   implementa as rotas em `deploy/cloudflare/worker.js` sob o prefixo `/api`.
4. Publique o arquivo em uma URL pública estável e informe-a em
   `orbital.cloudconfig.url` no `local.properties`. O cliente só busca esse JSON quando
   `orbital.service.cloudflare` ou `orbital.service.supabase` está `true`.
5. Sem os flags ligados, o Android deixa `remoteConfigUrl`, `primaryUrl` e `fallbackUrl` vazios:
   `CloudSyncService.bootstrap()` retorna antes de qualquer requisição. O cliente ignora
   qualquer `fallbackUrl` que ainda contenha `SEU-PROJETO`.

## Como o failover funciona

- O cliente tenta o primário. Em caso de **404, 429, 5xx ou erro de rede/timeout**, troca para
  o fallback **pelo restante da sessão**.
- Reiniciar o app volta a tentar o primário.
- Para desativar a Cloudflare preventivamente (cota diária perto do limite), mude apenas
  `forceFallback` para `true`. A próxima abertura do app já usa o Supabase.
- O `bootstrapCooldownMs` padrão é 5 minutos e o `/sync` só é enviado quando o estado local
  muda (`dirty flag`), para economizar as cotas gratuitas.

> **Autenticação:** os endpoints exigem `Authorization: Bearer <Google ID token>`. O cliente
> reaproveita o token obtido no login com Play Games; o backend verifica a assinatura e usa o
> claim `sub` como `playerId`. Um 401 faz o cliente pedir um novo `authCode` via silent sign-in.
> Jogadores sem login não fazem sync (`requireAuth = true` no Android).
