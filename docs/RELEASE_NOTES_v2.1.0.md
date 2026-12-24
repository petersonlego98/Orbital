# Orbital v2.1.0 — Windows e Android

Release **v2.1.0** com o instalador Windows e o Android `versionName` **2.1.0** /
`versionCode` **210** (`minSdk 24`, `targetSdk 36`). Windows e Android
compartilham o mesmo `core/`.

**Sistemas operacionais:** Windows 10/11 64 bits (JRE 21 embutido, sem exigir
administrador); Android 7.0 (API 24) ou superior.

## Downloads

### Windows

**Download:** `Orbital-2.1.0-win64-usuario.zip` (~174 MB — `OrbitalSetup.exe` + `payload/`)
`SHA-256: d7554a353b015a38971f0e064680c4bdfe4ba0b1dfa68ca7be0725fea0376887`

1. Baixe o zip e confira a integridade com o `.sha256`.
2. Extraia mantendo `OrbitalSetup.exe` e a pasta `payload/` **juntos**.
3. Execute `OrbitalSetup.exe`: instala em `%LOCALAPPDATA%\Programs\Orbital`, cria
   atalhos e registra o desinstalador em `HKCU` — sem UAC.

### Android

**Download (APK debug):** `Orbital-2.1.0-android-debug.apk` (~174 MB)
`SHA-256: 0e40d17aece54cc91f963459bf32cd2e668a4bea1b1465b92b563b0bc977e93a`

O APK debug é assinado com a chave de depuração (`com.orbital.peterson.debug`) e
foi compilado sem os serviços externos opcionais (veja abaixo). Para instalar:

1. Baixe o APK e confira o `.sha256`.
2. Libere *instalar de fontes desconhecidas*.
3. Instale e abra; o pacote convive com a versão release (`com.orbital.peterson`).

## Novidades desde a v2.0.1

- **Modo MOBA 5v5 em 3D:** novo modo de jogo com três rotas, cinco campeões por
  time (vanquish, arkyid, vela, scepter, tecta), tropas por tier (T1 minions,
  T2 acampamentos, T4 campeões), torres, inibidor e Núcleo; cinco monstros T5
  (reign, corvus, conquer, collaris, toxopid) que viram reforço de rota ao
  serem abatidos. Cena 3D com chão texturizado, modelos Tripo, torres do jogo,
  tinta por time, fila de spawn, colisão com bloqueio rígido e projéteis com
  dano na chegada. *Em desenvolvimento:* os bots jogam sozinhos; os controles
  completos do jogador (mover/atacar/comprar) e a rede ainda não estão
  fechados.
- **Unidades terrestres 3D:** 28 unidades em malha única com contorno preto
  (modelos Tripo), catálogo `units3d.json`, shaders próprios e renderizador
  desenhando corpo + contorno.
- **Player de música no monitor lógico grande:** player global com as 19 faixas
  internas, importação de OGG/MP3/WAV, lista, progresso e equalizador no
  monitor.
- **Níveis de construção (A1–A12):** escalas por nível aplicadas em brocas,
  crafters, torres, escudos, minas e lançadores; telas de informação e evolução
  mostram o valor do nível; recarga do `InterplanetaryDrill` por nível.
- **Exploração e combate 3D:** todos os corpos celestes no campo de batalha,
  área de exploração/batalha cobrindo o universo, câmera por mouse no x86,
  órbitas no 3D, stick de câmera mais responsivo no Android, melhorias de
  expedição, construção e UI desktop.
- **Multiplayer e portal 3D:** sinalização de salas pelo worker Cloudflare com
  a migração `mp_signal`; integração de multiplayer, cenas 3D e métricas;
  correções de descarregadores e toques no Android.
- **Interface:** popup de construção ancorado à direita e com corpo rolável;
  atlas de sprites na inicialização; preparação de menus e viagens; prévias de
  mapa empacotadas.
- **Ferramentas e documentação:** análise de sprites/atlas/unidades terrestres
  e relatórios em `docs/` (MOBA, atributos por nível, unidades 3D).

## Serviços por plataforma e privacidade

- O instalador Windows compartilha todo o jogo do `core/`, mas os serviços de
  plataforma que dependem do launcher Android (Google Play Games, saves em
  nuvem, CloudSync autenticado, EOS/lobbies/chat/voz, notificações, compartilhar
  texto e foco de áudio) continuam indisponíveis no Windows. Detalhes em
  [PARIDADE_WINDOWS_ANDROID.md](PARIDADE_WINDOWS_ANDROID.md).
- **APK público sem serviços externos:** o APK debug anexado foi compilado com
  `-PorbitalServicesOff=true`; não contém URLs, IDs nem o segredo de cliente do
  EOS de `local.properties`. Cloudflare, Supabase e EOS ficam desligados; o
  multiplayer usa TCP/LAN e o Play Games continua ativo para conquistas e save
  do modo Novidades.

## Verificação

- `:desktop:dist`, `jpackage` (`app-version=2.1.0`) e `installer/build.sh`:
  concluídos; payload com 374 arquivos.
- `:android:assembleDebug -PorbitalServicesOff=true`: concluído
  (`com.orbital.peterson.debug`, `versionName 2.1.0-debug`).
- Os hashes `.sha256` dos anexos foram conferidos após a geração.

> Build em desenvolvimento: ainda pode conter bugs. Reporte em
> <https://github.com/petersonlego98/Orbital/issues>
