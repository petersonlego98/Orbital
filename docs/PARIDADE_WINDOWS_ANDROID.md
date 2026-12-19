# Paridade Windows x Android e servicos de plataforma

Data: 18/12/2026. Escopo: comparar o modulo `desktop/` (Windows nativo) com o
`android/` na versao **2.0.1** (`versionCode` 201), registrar os servicos de
plataforma encontrados e o estado das builds.

## Resumo

O gameplay, a interface e o conteudo vivem em `core/` e sao compartilhados pelos
dois modulos. O instalador Windows publicado ate a v1.3 estava desatualizado
(app-image de 25/11/2026), mas o codigo desktop nao perdeu recursos de jogo: um
build novo `:desktop:dist` ja inclui tudo o que o Android recebeu desde entao.

O que continua **exclusivo do Android** sao integracoes de plataforma que o
`DesktopLauncher` nao liga: Google Play Games, saves na nuvem do Play Games,
CloudSync autenticado (Cloudflare/Supabase), Epic Online Services (login, P2P,
lobbies, Battle Royale online, chat e voz de amigos), notificacoes de sistema,
compartilhamento de texto e foco de audio.

## Servicos e recursos por plataforma

| Recurso | Android | Windows nativo (nao-Steam) |
|---|---|---|
| Google Play Games: login, conquistas/estatisticas, leaderboard `onlineWins` | `PlayGamesService` (`android/src/orbital/android/PlayGamesService.java`), com UI de conquistas/ranking | `Vars.service` fica no `GameService` vazio: conquistas/estatisticas nao sao salvas nem exibidas e nao ha UI |
| Build Steam (opcional, `-PversionModifier=steam`) | Nao se aplica | `SStats` cobre apenas conquistas/estatisticas quando `Version.isSteam` e o Steam esta rodando; sem cloud save, sem leaderboard e sem login |
| Cloud save de campanha, Novidades e amigos (Play Games Saved Games) | `PlayGamesCampaignSave`, `PlayGamesCloudSave`, `PlayGamesFriendsSave`, `CampaignSync`/`CampaignChoice` | Somente save local; nao ha sincronizacao entre PCs |
| CloudSync Cloudflare/Supabase (`/bootstrap`, `/sync`) | `AndroidLauncher` define `ServiceFlags` por `local.properties`, configura URLs (`primaryUrl`, `fallbackUrl`, `remoteConfigUrl`) e `requireAuth=true`; token vem do Play Games -> EOS | `DesktopLauncher` nao configura `ServiceFlags`, URLs nem autenticacao. `CloudSyncService` aceita `-Dorbital.cloudprimary`/`-Dorbital.cloudfallback`/`-Dorbital.cloudconfig`, mas nao ha fonte de token no desktop |
| EOS: identidade, P2P, lobbies, Battle Royale online, amigos, chat e voz | SDK + ponte JNI (`android/jni/eos_bridge.cpp`, `liborbital_eos.so`), `EosNetProvider` no `getNet()`, login via `authCode` do Play Games -> Worker `/token` | Nao existe ponte EOS nativa Windows. `DesktopLauncher.getNet()` retorna `SNet` (Steam) ou `ArcNetProvider` (TCP/LAN). As propriedades `-Dorbital.eos.*` lidas em `DesktopLauncher` sao codigo morto (registrado tambem em `docs/AUDITORIA_ONLINE_EOS_PLAY_GAMES.md`) |
| Voz push-to-talk | Captura/playback Android + envio por `EosBridge` | Captura e playback existem (`DesktopVoice`), mas sem transporte EOS os frames nao tem destino |
| Notificacoes de sistema | Android notifica upgrade de modulo concluido e perfuratriz planetaria pronta | `Platform.notifyUpgradeComplete`/`notifyDrillReady` sao no-op |
| Compartilhar texto (codigo do lobby EOS) | `canShareText()/shareText()` abre o compartilhamento do Android | `canShareText()` retorna `false`; o botao de compartilhar nao aparece (copiar para clipboard funciona) |
| Foco de audio (duck/pausa em chamadas e outros apps) | `AudioFocus.Platform` configurado no `AndroidLauncher` | `AudioFocus.platform` permanece nulo; o audio sempre toca |
| Aceleracao de particulas / limite termico | `AndroidParticles`, Vulkan/GPU opcionais e limite termico | Exclusivo do Android; desktop usa o caminho de renderizacao proprio (OpenGL/Vulkan experimental) |
| Vibracao, layout touch, rotacao de tela | Exclusivos do Android | Nao se aplicam ao desktop |

Recursos exclusivos do desktop que o Android nao tem: Vulkan experimental,
Discord Rich Presence, build Steam, layout desktop proprio e mods em JAR.

## Por que o Windows parecia atrasado

- O app-image em `deploy/windows64/` era de 25/11/2026 (v1.3); as versoes
  1.4.x, 1.6.x e 2.0.1 do Android (ate 16/12) nao tinham sido recompiladas para
  Windows.
- O `README.md` ainda apontava Windows v1.1.0 e Android v1.4.5.
- Nao havia CI/release automatico de Windows: `.github/workflows/release-aab.yml`
  so publica Android.
- O `jpackage` usava `-Djpackage.app-version=1.0` fixo no documento de build.

A build **2.0.1** corrige o pacote: `:desktop:dist`, `jpackage` com
`-Djpackage.app-version=2.0.1`, `installer/build.sh` e zip
`Orbital-2.0.1-win64-usuario.zip`. O codigo desktop continua sem os servicos
listados acima ate que sejam implementados.

## Seguranca e auditoria de vazamento (18/12/2026)

- `local.properties` continua gitignored e nao versionado; nenhum valor dele foi
  encontrado em arquivos versionados.
- Foram removidos de `core/assets/` 29 logs `hs_err_pid*.log`/`replay_pid*.log`
  e a pasta local `core/assets/config/`. Esses arquivos eram gerados por
  execucoes locais e chegavam a ser empacotados em APKs/AABs antigos, expondo
  caminhos locais do Windows (perfil do usuario e pasta do projeto). O ambiente
  de build publico agora nao os inclui.
- Windows (zip/installer, `Orbital.jar` e `deploy/windows64`): nenhum valor de
  servico, segredo ou caminho local do projeto.
- Android publico (`-PorbitalServicesOff=true`): o APK debug anexado ao release
  nao contem URLs, IDs nem o segredo de cliente do EOS, nem os logs/config
  locais. O Play Games continua ativo.
- Android para publicacao: o AAB local em `deploy/android/Orbital-2.0.1-unsigned.aab`
  foi compilado com os flags de `local.properties` (Cloudflare, Supabase e EOS
  ligados) e contem os endpoints/IDs e o `eosClientSecret` por design (veja
  `docs/PROVISIONAMENTO_EOS_SDK.md`). Ele nao e anexado ao release publico do
  GitHub e deve ser assinado com a keystore de release antes do upload na Play.
- Para gerar artefatos publicos sem configuracao de servico:
  `.\gradlew.bat :android:assembleDebug -PorbitalServicesOff=true`
  (ou `bundleRelease` com a mesma flag).

## Proximos passos sugeridos (fora desta build)

1. Decidir a identidade/online do Windows: Steam (aproveitar `SStats` e evoluir
   para cloud/leaderboards) ou EOS desktop (portar a ponte nativa/JNI e o login).
2. Expor notificacoes e compartilhamento de texto no `DesktopLauncher` se forem
   desejados no Windows.
3. Criar workflow de release Windows (`:desktop:dist` + `jpackage` +
   `installer/build.sh`) para evitar defasagem entre plataformas.
