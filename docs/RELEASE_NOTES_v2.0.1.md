# Orbital v2.0.1 - Windows e Android

Release **v2.0.1** com o instalador Windows atualizado e o Android
`versionName` **2.0.1** / `versionCode` **201** (`minSdk 24`, `targetSdk 36`).
Windows e Android compartilham o mesmo `core/`; o pacote Windows volta a ficar
alinhado ao codigo atual.

**Sistemas operacionais:** Windows 10/11 64 bits (JRE 21 embutido, sem exigir
administrador); Android 7.0 (API 24) ou superior.

## Downloads

### Windows

**Download:** `Orbital-2.0.1-win64-usuario.zip` (~149 MB - `OrbitalSetup.exe` + `payload/`)
`SHA-256: ce9ec0833ea2b680de7e53bbac32c38a54a0cd76c266fb367c0dff7f13f133da`

1. Baixe o zip e confira a integridade com o `.sha256`.
2. Extraia mantendo `OrbitalSetup.exe` e a pasta `payload/` **juntos**.
3. Execute `OrbitalSetup.exe`: instala em `%LOCALAPPDATA%\Programs\Orbital`, cria
   atalhos e registra o desinstalador em `HKCU` - sem UAC.

### Android

**Download (APK debug):** `Orbital-2.0.1-android-debug.apk` (~147 MB)
`SHA-256: f7c8d2de86c1c1966c4738318f8471208a9be960671a65ec454ef9f17c65a7ab`

O APK debug e assinado com a chave de depuracao (`com.orbital.peterson.debug`) e
foi compilado sem os servicos externos opcionais (veja abaixo). Para instalar:

1. Baixe o APK e confira o `.sha256`.
2. Libere *instalar de fontes desconhecidas*.
3. Instale e abra; o pacote convive com a versao release (`com.orbital.peterson`).

**AAB para publicacao (local, nao anexado ao release):**
`deploy/android/Orbital-2.0.1-unsigned.aab`
`SHA-256: 09cfb525f6beb92e310f6ade81bd21550c0fa197f47321f385507627d4bf69c3`
O `mapping` correspondente esta em `deploy/android/mapping-2.0.1.txt`. O AAB e
gerado sem assinatura e precisa da keystore de release antes do upload.

## Novidades desde a v1.3 (Windows e Android)

- **Automacao e colonias:** mapa estelar expandido, colonias e producao por
  plataforma, fretes animados entre setores, contratos locais, marcos de Quatia,
  evolucao em lote e progressao offline com relatorio de retorno.
- **Universo e combate:** expedicoes, portal 3D perto de Quatia, batalha espacial
  com camera pelo mouse, cometa eletrico e melhorias de desempenho em alvos,
  projeteis e sprites.
- **Interface e audio:** menu e tela de boas-vindas animados, HUD classico e
  compacto revisados, trilha propria, monitor de musica, tutoriais, tela de logica
  e correcoes de layout/Android.
- **Android:** aceleracao de particulas opcional (GPU/Vulkan/limite termico),
  Google Play Games (login, conquistas, ranking e Saved Games), chat e voz de
  amigos, CloudSync com Cloudflare/Supabase, notificacoes de upgrade/broca.
- **Conteudo e plataforma:** versao 2.0.1, pagina da Google Play atualizada,
  arte 3:4 do Orbital para a categoria na Kick (`docs/kick/`) e documentacao de
  paridade Windows x Android em `docs/PARIDADE_WINDOWS_ANDROID.md`.

## Servicos por plataforma e privacidade

- O instalador Windows compartilha todo o jogo do `core/`, mas os servicos de
  plataforma que dependem do launcher Android (Google Play Games, saves em
  nuvem, CloudSync autenticado, EOS/lobbies/chat/voz, notificacoes, compartilhar
  texto e foco de audio) continuam indisponiveis no Windows. Detalhes em
  [PARIDADE_WINDOWS_ANDROID.md](PARIDADE_WINDOWS_ANDROID.md).
- **APK publico sem servicos externos:** o APK debug anexado foi compilado com
  `-PorbitalServicesOff=true`; nao contem URLs, IDs nem o segredo de cliente do
  EOS de `local.properties`. Cloudflare, Supabase e EOS ficam desligados; o
  multiplayer usa TCP/LAN e o Play Games continua ativo para conquistas e save
  do modo Novidades.
- **AAB local:** o AAB em `deploy/android/` foi gerado com os flags de
  `local.properties` ligados (Cloudflare, Supabase e EOS), por design, e nao e
  anexado a este release publico.
- **Auditoria de vazamento:** 29 logs de crash (`hs_err_pid*.log`/`replay_pid*.log`)
  e a pasta local `core/assets/config/` foram removidos antes do empacotamento;
  eles nao aparecem nos artefatos desta release. Nenhum segredo ou caminho local
  foi encontrado no zip/instalador Windows nem no APK publico.

## Verificacao

- `:desktop:dist`, `jpackage` (`app-version=2.0.1`) e `installer/build.sh`:
  concluidos; payload com 374 arquivos.
- `:android:bundleRelease`: concluido (AAB sem assinatura, `versionCode 201`).
- `:android:assembleDebug -PorbitalServicesOff=true`: concluido
  (`com.orbital.peterson.debug`, `versionName 2.0.1-debug`).
- Os hashes `.sha256` dos anexos foram conferidos apos a geracao.

> Build em desenvolvimento: ainda pode conter bugs. Reporte em
> <https://github.com/petersonlego98/Orbital/issues>
