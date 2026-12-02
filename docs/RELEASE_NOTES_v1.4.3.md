# Orbital v1.4.3 — Android

Release **v1.4.3** — `versionName` **1.4.3**, `versionCode` **143**.
 Mantém `minSdk 24` (Android 7.0) e todos os ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`).

> Esta versão foi superada pela 1.4.5. Use a 1.4.5 para publicar.

## Build

**AAB desta build:** `deploy/android/Orbital-1.4.3-unsigned.aab` (~112 MB)
`SHA-256: e397a6312a48c58ef00c0e1eebc2fed302b6210e74518f2aaae6ebc7d60e9d75`

O AAB foi gerado **sem assinatura**, para ser assinado com a keystore de release antes do upload, como nas versões anteriores. O `mapping.txt` correspondente está em `deploy/android/mapping-1.4.3.txt`.

O diretório ativo `deploy/android/` contém agora os arquivos da 1.4.5; os artefatos desta versão não estão mais no diretório ativo.

## Conteúdo

Esta versão contém o mesmo conjunto de correções da 1.4.2, com o `versionCode` atualizado para 143:

- **HUD do Novidades**: duplicação do HUD compacto e clássico corrigida no Android; Battle Royale mantém o HUD clássico.
- **Play Games**: `signIn()` interativo implementado — sem ele a build 1.4.1 mostrava o prompt do Google mas nunca concluía o login. Trophies/Ranking disparam o login e reabrem a overlay depois dele.
- **Diagnóstico de login**: o logcat agora registra o erro real do Google em `[GPGS] Silent authentication failed` e `[GPGS] Interactive sign-in failed`, para distinguir tester, certificado e token inválido.
- **Play Games → EOS**: Cloudflare Worker publicado com `POST /token`, que troca o `authCode` por um `idToken` da Google usando os secrets `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET`. O segredo não vai no APK.
- **EOS no Android**: plataforma inicializa com as credenciais do portal; dependências AndroidX exigidas pelo SDK adicionadas (`browser:1.8.0`, `security-crypto:1.0.0`). Todas as chamadas ao SDK rodam na thread do jogo — rodar o tick em thread separada causava SIGSEGV no `libEOSSDK.so`.
- **Lobbies/P2P/relay**: lobby EOS criado no setup da Batalha Real, dimensionado com o número de jogadores escolhido. Quem entra lê o PUID do dono e o tamanho da partida pelo lobby e conecta em `eos:<puid>`. P2P e relays da Epic (`EOS_RC_AllowRelays`) já existiam no bridge nativo.

## Verificação

- `bundleRelease`: **BUILD SUCCESSFUL**.
- AAB conferido: `versionCode 143` e `versionName 1.4.3` no manifest; DEX contém `EosLobbies`, `nativeCreateLobby`, `nativeLobbyMaxMembers`, `classic-hud`, `eos.lobby.created`, `mode.battleRoyale.setup.join`, o achievement `CgkIvJbxjMQWEAIQAQ` e as duas mensagens de diagnóstico; bibliotecas `libEOSSDK.so` e `liborbital_eos.so` presentes.
- suíte completa na 1.4.2: **840 testes, 5 falhas preexistentes, 9 skipped**; nenhuma falha nova desde então. A 1.4.3 altera apenas versão e já continha os logs de diagnóstico validados na rebuild da 1.4.2.
- `sha256sum -c` do artefato publicado: OK.

## Pendente para publicar/testar (fora do código)

1. Assinar o AAB com a **mesma upload key** das versões anteriores e conferir o SHA-1 da **app signing key** em *Play Console → Setup → App integrity*. Com Play App Signing, é esse SHA-1 que deve estar em *Play Games Services → Credentials*, não o da upload key.
2. Manter a conta de tester no projeto Play Games e no track interno, com as alterações do Play Games publicadas.
3. Epic Developer Portal: política customizada com **Lobbies** associada ao client (em `local.properties`, gitignored); Google cadastrado como identity provider e habilitado no sandbox do deployment. **Não** configurar Epic Account Services — isso bloqueia o login com identity provider externo. EOS está desativado por padrão; `orbital.service.eos=true` reativa.
4. Instalar a 1.4.5 pela Play Store e conferir a versão no app antes de testar. Se o login ainda falhar, enviar as linhas `[GPGS]` do logcat — agora elas trazem o motivo do Google.
5. **Não verificado**: o fluxo completo lobby → EOS Connect → P2P ainda não foi exercitado com um `authCode` real e dois jogadores.

> ⚠️ Build em desenvolvimento: ainda pode conter bugs. Reporte em
> <https://github.com/petersonlego98/Orbital/issues>
