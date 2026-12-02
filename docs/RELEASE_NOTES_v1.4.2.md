# Orbital v1.4.2 — Android (HUD, Play Games, EOS lobbies/P2P)

Release **v1.4.2** — `versionName` **1.4.2**, `versionCode` **142**.

> Os artefatos desta versão foram arquivados em `deploy/android/_archive/`. Use a 1.4.5 para publicar.
Mantém `minSdk 24` (Android 7.0) e todos os ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`).

## Build

**AAB para publicação:** `deploy/android/Orbital-1.4.2-unsigned.aab` (~112 MB)
`SHA-256: 11939dac2a987f9f966c9235b87a4a7c9ad9ff3aab1dccb0cab69b8a6885cedf`

O AAB foi gerado **sem assinatura** (`keytool -printcert -jarfile`: `Não é um arquivo jar assinado`), para ser assinado com a keystore de release antes do upload, como na 1.4.1. O `mapping.txt` correspondente está em `deploy/android/mapping-1.4.2.txt`.

## Correções e recursos desta build

- **HUD do Novidades**: corrigida a duplicação do HUD compacto e clássico no Android. Os widgets clássicos agora vivem numa camada com visibilidade determinada em tempo de execução; Battle Royale continua com o HUD clássico.
- **Play Games**: `signIn()` interativo implementado; os botões Trophies/Ranking disparam o login e reabrem a overlay depois dele. O `authCode` é entregue ao `EosIdentityBridge`. Esta rebuild acrescenta log do erro real do Google (`Silent authentication failed` / `Interactive sign-in failed`) para distinguir tester, certificado e token inválido no logcat.
- **Play Games → EOS**: o Cloudflare Worker publicado expõe `POST /token`, que troca o `authCode` por um `idToken` da Google usando os secrets `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET`. O segredo não vai no APK.
- **EOS no Android**: plataforma inicializa com as credenciais do portal; adicionadas as dependências AndroidX exigidas pelo SDK (`browser:1.8.0`, `security-crypto:1.0.0`). O SDK é conduzido exclusivamente pela thread do jogo — rodar o tick numa thread separada causava SIGSEGV no `libEOSSDK.so`.
- **Lobbies/P2P/relay**: o lobby EOS é criado no **setup da Batalha Real**, depois da escolha do número de jogadores, e dimensionado com esse número. Quem entra lê o PUID do dono e o tamanho da partida pelo lobby e conecta em `eos:<puid>`. O P2P e os relays da Epic (`EOS_RC_AllowRelays`) já existiam no bridge nativo.
- **Estrutura**: `GameService.canSignIn()/signIn(Runnable)`, novo `EosLobbies`, `BattleRoyaleMode.startHostedMatch`, `nativeLobbyMaxMembers()`, contratos de teste `PlayGamesSignInTest` e `EosLobbyTest`.

## Verificação

- `bundleRelease`: **BUILD SUCCESSFUL**. AAB com `versionCode 142`, `versionName 1.4.2`, classes `EosLobbies`/`nativeCreateLobby` e bibliotecas `libEOSSDK.so` + `liborbital_eos.so` presentes.
- `assembleDebug`: APK instalado no aparelho em 30/11, sem crash, `[EOS] Platform initialized: true`.
- Suíte completa: **840 testes, 5 falhas, 9 skipped** — as mesmas 5 falhas preexistentes de `ApplicationTests` (saves antigos e bloco removido); nenhuma falha nova.
- Cloudflare: `POST /token` respondeu `401 {"error":"token_exchange_failed","detail":"invalid_grant"}` com um código inválido, provando que a rota e os secrets estão ativos.

## Pendente para publicar/testar (fora do código)

1. Assinar o AAB com a keystore de release e cadastrar o SHA-1 correspondente no Play Games Services → Credentials.
2. Adicionar a conta de tester no projeto Play Games e publicar a conquista `CgkIvJbxjMQWEAIQAQ` (já mapeada como `winOnline`).
3. Epic Developer Portal: política customizada com **Lobbies** associada ao client (em `local.properties`, gitignored); Google cadastrado como identity provider e habilitado no sandbox do deployment. **Não** configurar Epic Account Services — isso bloqueia o login com identity provider externo. EOS está desativado por padrão; `orbital.service.eos=true` reativa.
4. Reautenticar a conta Google no aparelho de teste (no emulador usado no desenvolvimento o token estava invalidado).
5. **Não verificado**: o fluxo completo lobby → EOS Connect → P2P ainda não foi exercitado com um `authCode` real e dois jogadores. A política customizada da Epic não lista P2P entre suas features; se a conexão P2P for recusada, é necessário um segundo client na política predefinida `Peer2Peer` (plano B).

> ⚠️ Build em desenvolvimento: ainda pode conter bugs. Reporte em
> <https://github.com/petersonlego98/Orbital/issues>
