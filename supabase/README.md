# Supabase — fallback do CloudSync

## Pacote Fundador comercial

A [consulta autenticada](functions/founder-status/index.ts) usa POST em `founder-status`. O cliente envia o ID token Google em Authorization Bearer. A função valida assinatura, emissor, audiência e validade antes de consultar o banco ou o Google Play. A verificação JWT do gateway fica desativada para permitir esse token externo. O corpo aceita apenas `{}` ou `{"token":"..."}`. Sem recibo, `RECHECK` pede revalidação de um registro anterior e `EMPTY` indica ausência de registro ativo. Nenhum dos dois concede benefícios.

Desde 29/12/2026, apenas um recibo comercial reconhecido pelo Play como comprado e confirmado, vinculado à conta e com o mesmo hash de token em estado `PURCHASED` na [consulta restrita](migrations/20261229000000_founder_receipt_active.sql), retorna `ENTITLED` com `owned=true` e `product=founder_pack`. A migração e a função foram publicadas no orbital-cloud-sync. A consulta não grava recibos nem confirma pedidos. Todas as respostas mantêm `salesEnabled=false`. A função comercial `founder` segue bloqueada.

A função aceita em `FOUNDER_COMMERCIAL_SERVICE_ACCOUNT` apenas JSON de conta de serviço de `orbital-founder-commercial@orbital-play-games.iam.gserviceaccount.com` no projeto `orbital-play-games`. Em 28/12/2026 às 17h30, o Supabase obteve HTTP 200 nas leituras do catálogo, do produto `founder_pack` de `com.orbital.peterson` e das compras anuladas. A única opção `founder-standard` estava `INACTIVE`. ProductPurchaseV2 recusou o token fictício com 400. A validação de recibo comercial real continua pendente. O HTTP 403 `SALES_DISABLED` no Android confirma o bloqueio da função antes da autenticação.

Em 28/12/2026, a função [founder](functions/founder/index.ts) foi publicada separadamente em `orbital-cloud-sync`. A [migração](migrations/20261228000000_founder_commercial.sql) já foi aplicada diretamente nesse projeto. Não reaplique o arquivo sobre os objetos existentes. A função faz sua própria autenticação Google quando habilitada. Com o bloqueio atual, POST devolve HTTP 403 e `SALES_DISABLED` mesmo com parâmetros enviados pelo cliente. Não há chave para ativação pelo aplicativo.

O identificador de conta comercial é calculado no servidor. Nunca reutilizar o identificador do app de testes, a credencial de testes ou o save como prova de compra. Consulte o [plano da prioridade 10](../docs/PLANO_ORBITAL_90_DIAS.md) antes de alterar a implantação.

Para repetir os testes na raiz com Node 24 e `@electric-sql/pglite` disponível, execute `node --test tests/adb/founder/*.test.mjs`. A variável `PGLITE_URL` aceita uma URL local para o módulo. Os testes usam banco em memória e respostas controladas do Google.

Duas Edge Functions (`bootstrap`, `sync`) implementam o mesmo contrato do Cloudflare Worker,
para o jogo continuar sincronizando o estado do jogador quando o Worker estiver sem cota.

## Estado atual do projeto Orbital

- Projeto: `orbital-cloud-sync` — ref e região ficam em `local.properties` (gitignored).
- Base das functions: `https://<ref-do-projeto>.supabase.co/functions/v1`.
- O cliente mantém o fallback **desativado** até `orbital.service.supabase=true` em
  `local.properties`. Nada é enviado sem esse opt-in.
- Migration `player_states` aplicada; `20261202000000_grant_service_role.sql` também aplicada
  (tabelas novas não recebem grants automaticamente, então a `service_role` precisou de
  `SELECT, INSERT, UPDATE` explícitos). RLS segue ativo sem policies.
- Functions `bootstrap` e `sync` deployadas com `verify_jwt = false` (a auth é feita no código).
- **Pendente:** secret `GOOGLE_CLIENT_ID` (web client ID do Play Games). Até ele ser criado,
  as functions respondem `401` para qualquer token, inclusive válido. Veja o passo 2.

## 1. Banco

Execute `migrations/20261201000000_player_states.sql` no SQL Editor do projeto, ou:

```bash
supabase link --project-ref <ref-do-projeto>
supabase db push
```

A tabela `player_states` fica com RLS ativo e sem policies. Aplique também
`migrations/20261202000000_grant_service_role.sql`: sem esse grant a `service_role` não consegue
ler/gravar a tabela nas contas onde novas tabelas não são expostas automaticamente à Data API.
Apenas a `service_role` usada dentro das Edge Functions deve ter esses privilégios.

## 2. Deploy das functions

```bash
cd supabase
supabase functions deploy bootstrap --no-verify-jwt --project-ref <ref-do-projeto>
supabase functions deploy sync --no-verify-jwt --project-ref <ref-do-projeto>
```

`--no-verify-jwt` é obrigatório: a autenticação é feita pelo próprio código da function,
não pelo Supabase Auth. As funções exigem `Authorization: Bearer <Google ID token>`,
verificam a assinatura RS256 contra o JWKS do Google e usam o claim `sub` como `player_id`.
Configure a audiência esperada com:

```bash
supabase secrets set GOOGLE_CLIENT_ID=<web-client-id-do-play-games>
```

No projeto Orbital o valor fica em `orbital.gpgs.webClientId` no `local.properties` (gitignored)
e é injetado no app como `R.string.gpgs_web_client_id`. Não guarde esse valor em arquivo
versionado. Ele pode ser criado no Dashboard (Edge Functions → Secrets) ou via MCP/OpenCode.

`SUPABASE_URL` e `SUPABASE_SERVICE_ROLE_KEY` são injetadas automaticamente pela plataforma;
**não** coloque a service role no APK.

## 3. URL do fallback

Após o deploy:

```text
https://<ref-do-projeto>.supabase.co/functions/v1/bootstrap
https://<ref-do-projeto>.supabase.co/functions/v1/sync
```

A base fica em `orbital.supabase.url` no `local.properties` (gitignored) e é injetada no app;
`deploy/cloud-sync/cloud-sync.json` fica sem URLs no repositório. O cliente acrescenta os sufixos.
Para outro fork, substitua o ref pelo do seu projeto.

## 4. Limites do plano gratuito

- Projeto free pausa após 7 dias sem requisições; a primeira chamada após a pausa é lenta.
  Por isso o timeout do cliente foi elevado para 15 s.
- O `/sync` só dispara quando o estado local muda, e o `/bootstrap` tem cooldown de 5 min —
  isso mantém as invocações bem abaixo da cota mensal de Edge Functions e do egress de 5 GB.
- Mantenha o payload pequeno: hoje ele contém apenas `name`, `color`, `build` e `savedAt`.

## Contrato

| Método | Caminho | Resposta |
|---|---|---|
| `GET` | `/bootstrap` | JSON com o estado salvo, ou `{}` se não houver |
| `POST` | `/sync` | Body `{"playerId":"<uuid>","state":{...}}`; qualquer 2xx |

Ambos exigem `Authorization: Bearer <Google ID token>`; o `playerId` do body é ignorado,
o identificador vem do token verificado. Sem token válido a resposta é 401.

## Segurança

Os endpoints não aceitam requisições anônimas: exigem o ID token da Google obtido no login
com Play Games. A service role fica apenas no ambiente da Edge Function; nunca no cliente.
Não há `Access-Control-Allow-Origin: *`: o cliente é nativo e uma página web não deve poder
chamar um endpoint autenticado a partir de qualquer origem.
