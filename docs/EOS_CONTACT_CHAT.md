# Contato entre jogadores via EOS — amigos, presença e chat

## 0. O que precisa ativar (build)

Sem isto o jogo roda **100% offline** (lista de amigos local, mensagens ficam pendentes na conversa,
voz desabilitada) — nada quebra, só não conecta em ninguém:

**Android** — no `local.properties` (gitignored, nunca vai pro repo):
```
orbital.service.eos=true
orbital.eos.productId=...
orbital.eos.sandboxId=...
orbital.eos.deploymentId=...
orbital.eos.clientId=...
orbital.eos.tokenExchangeUrl=https://...
orbital.gpgs.webClientId=...        (login Play Games -> EOS Connect)
orbital.service.cloudflare=true      (opcional: sync da lista de amigos)
orbital.cloudflare.url=https://...
orbital.cloudconfig.url=https://...
```
E o **AAR do EOS SDK** presente em `android/jni/eos-sdk/SDK/Bin/Android/static-stdc++/aar/`
(sem ele o build avisa e usa a bridge no-op: EOS desligado mesmo com a flag ligada).

**Desktop** — mesmas chaves como propriedades do sistema:
`-Dorbital.service.eos=true -Dorbital.eos.productId=... -Dorbital.eos.sandboxId=... -Dorbital.eos.deploymentId=... -Dorbital.eos.clientId=... -Dorbital.eos.clientSecret=... -Dorbital.eos.tokenExchangeUrl=... -Dorbital.gpgs.webClientId=...`
(o `DesktopLauncher` lê essas props pros campos do `EosIdentityBridge`).

**Histórico de conversa: nunca sai do aparelho.** As mensagens ficam num arquivo próprio,
`friends-chat.txt` na pasta de dados do jogo (anel de 50/amigo, teto de 64 conversas, 500
caracteres por mensagem, ~120 mil caracteres no total, escrita com throttle de 5s). Ele **não**
fica nas settings: o Arc grava strings das settings com `writeUTF` (limite de 64 KB) e uma falha
ao salvar apaga o `settings.bin`. O histórico antigo (chave `orbital-chathistory`) é migrado para
o arquivo e removido das settings na primeira leitura. Ele **não** entra no payload do CloudSync
(só a lista de amigos sincroniza). O botão **Exportar** na conversa grava `chat-export-<nome>.txt`
na pasta de dados do jogo.

Spec (pedido do Peterson, 13/dez/2026) sobre a base que **já existe** no jogo:
`EosBridge` (login Connect, P2P por PUID, lobbies), `EosNetProvider`, `EosLobbies` e o login
Play Games → EOS Connect (`PlayGamesService` pede o auth code, `EosIdentityBridge.signInWithGoogle`
troca no servidor). Este documento fecha o desenho; a implementação cai em fases no §6.

## 1. Identidade: um PUID por jogador, pra sempre

- A identidade canônica é o **PUID** (ProductUserId da EOS), não o nome: nome muda, PUID não.
- Login: o caminho atual já resolve isso — Play Games emite o auth code, o backend troca por
  token Google válido no EOS Connect, e `EosBridge.nativeGetLocalPuid()` devolve o nosso PUID.
  O único login implementado é esse (credencial Google ID token); não há login por Device ID.
- Amigo salvo = registro `{puid, nome}`. O nome é só exibido; quem liga o chat/presença é o PUID.
- **Vínculo do PUID de um amigo (com confirmação)**: quando um amigo sem PUID está conectado via
  EOS na partida com o mesmo nome, o PUID da conexão (`EosConnection.puid`) vira apenas um
  **candidato**. A conversa mostra "EOS ID visto" + botão **Vincular**, e só depois da confirmação
  do usuário o PUID é gravado no registro (`Friends.confirmPuid`). Nome não é prova de identidade,
  então nada é vinculado sozinho; um PUID já conhecido nunca é sobrescrito, e o mesmo PUID não
  pode ficar em dois amigos. Ao vincular, a conversa `name:<nome>` passa para a chave do PUID.
  Para desfazer um vínculo errado, remova o amigo e adicione de novo.
- **Descoberta no cliente**: a cada entrada ou saída na partida, o host envia aos convidados EOS
  o mapa de IDs de jogador para PUIDs, incluindo seu próprio PUID. O mapa vale para a partida
  atual. O painel só sugere um vínculo quando há um único participante com aquele nome. O
  vínculo também pode chegar pelo CloudSync, vindo de outro aparelho da mesma conta.

## 2. Armazenamento offline + Play Games (mínimo de memória)

- A lista mora nas **settings do aparelho** (chave `orbital-friends`), formato por linha
  `nome<TAB>puid<TAB>lastSeenMillis<TAB>favorito(0/1)` (linhas antigas só-nome e o formato
  intermediário `puid<TAB>nome` continuam sendo lidos).
  Offline o jogo lê a lista do disco, sem rede nenhuma.
- Sync com Play Games: a lista viaja no **payload já existente do CloudSync** (campo `friends`,
  objetos `{puid, nome, lastSeen}`), montado no `updateCloudState` a cada save e mesclado no
  bootstrap (`mergeRemote`: união por nome/PUID, lastSeen mais novo vence). Salvar a lista local
  marca o cloud dirty — o próximo pause/save empurra. Sem backend configurado, fica só local.
  **Atualização dez/2026:** o CloudSync (Cloudflare/Supabase) está desligado em código
  (`CloudSyncService.enabled = false`); a lista agora fica em `friends.txt` e no snapshot
  `orbital-friends` do Play Games Saved Games — ver `docs/AMIGOS_HUD.md` §3.1.
- **Memória mínima** (regras aplicadas no código):
  - Lista parseada fica em **cache** (re-parse só quando a string crua muda).
  - Nomes conectados/online são recalculados no máximo **2×/s** (TTL), nunca por frame —
    o botão e o painel leem do cache.
  - Histórico de chat em memória: **anel de 50 mensagens por amigo**, strings curtas.
  - Nada de polling de rede em idle: presença só é consultada quando a UI pede (painel aberto
    ou assinatura do painel mudando).

## 3. Presença (bolinha verde/azul do painel de amigos)

Camadas, da mais forte pra mais fraca — online se **qualquer** uma afirmar:
1. **PUID no lobby atual** (`nativeLobbyMembers`) — estamos na mesma sala EOS.
2. **PUID/nome na partida atual** (`Groups.player` + `EosConnection.puid` quando via EOS).
3. (Fase 2) **EOS Friends API** — presença global de amigos EOS fora de lobby/partida;
   a bridge atual não expõe essa interface, então hoje fora de lobby/partida o status é
   "offline" mesmo se a pessoa estiver no jogo em outro lobby. Registrado como limitação conhecida.

## 4. Chat

### Texto (implementado)
- **Direto, sempre P2P**: pacote P2P confiável pro PUID do amigo no socket `orbital-chat`, com
  magic `ORBCHAT1` + byte de tipo: `2` = texto (`id` 8 bytes, `replyTo` 8 bytes, corpo UTF-8),
  `3` = reação (`id` alvo, índice do emoji, liga/desliga), `4` = ACK de entrega (`id` recebido).
  Pacotes antigos só com magic + texto ainda são lidos. O recebimento é interceptado no loop do
  `EosNetProvider` **antes** do serializer do jogo (pacotes de chat nunca entram no parser de gameplay).
- **Só de amigos**: pacote de chat de um PUID que não está na lista de amigos é consumido e
  descartado (não entra no histórico nem no contador de não lidas).
- **Limites**: até 500 caracteres e 1000 bytes UTF-8 por mensagem (o campo de texto limita, o
  envio corta e o recebimento corta de novo). Um pacote EOS tem no máximo 1170 bytes.
- **Sem fallback público**: mensagem privada **nunca** vai pro chat do servidor. Sem PUID
  confirmado, ela fica pendente na conversa `name:<nome>` até o vínculo existir.
- **IDs**: cada mensagem recebe um id aleatório de 63 bits, então os dois lados não colidem e o
  id que vem da rede não mexe em contador local. Reações, respostas e dedupe usam esse id.
- Histórico **só local e barato**: veja §0 (arquivo `friends-chat.txt`, limites, migração).
  **Nunca** vai pra nuvem: o payload de sync carrega só a lista de amigos. O botão **Exportar**
  grava a conversa em texto na pasta de dados. Abrir o painel e tocar num amigo seleciona o alvo;
  campo de texto + Enviar ficam na seção de chat do painel de amigos.
- **Entrega e store-and-forward**: `EOS_P2P_SendPacket` com sucesso só quer dizer "aceito na
  fila", não entregue. Por isso a mensagem fica **pendente** até chegar o ACK do amigo. Os
  estados são: "pendente" (ainda não foi entregue à EOS: sem EOS ou sem PUID), "enviado"
  (entregue à EOS, esperando ACK) e sem selo (ACK recebido). Um flush com throttle de 5s
  (`flushOutbox`, hoje chamado pelo botão Amigos do HUD, ou seja, só com o HUD de jogo ativo)
  envia as pendentes em ordem e reenvia as "enviadas" sem ACK a cada 30s, até 10 tentativas por
  sessão. Depois disso ela continua "enviada", e uma versão antiga do jogo, que não manda ACK,
  deixa a mensagem nesse estado. O receptor descarta duplicadas pelo id e responde ACK de novo.
- **Respostas e reações**: mensagens v2 carregam `id` + `replyTo`; passar/tocar numa mensagem
  revela **Responder** e os **4 emojis de reação** (🔥 ❤️ 😂 👍 do atlas). Reação é toggle por
  sender com estado explícito no pacote (contagem não infla com duplicado); a resposta aparece
  citada acima da mensagem. Reação local vale mesmo sem PUID (eco local; o pacote só sai com EOS).
- **Notificação de conversa fechada**: mensagem que chega com o painel fechado (ou outra conversa
  aberta) toca `uiNotify`, mostra toast com o nome e reforça o contador no botão Amigos;
  abrir a conversa zera o não-lidas dela.

### Voz (push-to-talk sobre o P2P já existente)
- **Implementado sem RTC**: segurar o botão de voz captura o microfone (Android `AudioRecord` /
  desktop line-in, via hook `Vars.voiceCapture` nos launchers) e manda frames PCM16 16kHz de 20ms
  pro PUID do amigo no socket `orbital-voice` (confiabilidade baixa). O receptor
  tira o pacote no mesmo loop do provedor e só toca se: o remetente é um amigo salvo, a voz não está
  mutada (botão **Mudo** na conversa, chave `orbital-voice-muted`), o frame tem tamanho par e no
  máximo 640 bytes, e não passou de 75 frames/s.
- **Formato do pacote**: `ORBVOICE2` + número de sequência de 16 bits (big-endian) + PCM
  (`VoiceChat.packet` / `VoiceChat.readHeader`). O formato antigo `ORBVOICE1` (sem sequência)
  continua **aceito** na recepção (os frames são numerados na ordem de chegada), mas não é mais
  enviado. Limitação: uma build antiga não reconhece `ORBVOICE2`, então não ouve uma build nova
  (o pacote cai no parser de jogo e é descartado); a build nova ouve a antiga.
- **Reprodução em fluxo**: os frames aceitos entram num jitter buffer (`VoiceJitterBuffer`, ~80 ms =
  4 frames de colchão, reordena por sequência, pula frame perdido, descarta atrasado/duplicado,
  refaz o colchão depois de esvaziar, solta rajada curta após 200 ms) e uma thread própria
  (`Voice Playback`) tira 1 frame a cada 20 ms para o hook `Platform.voicePlayback()`: Android
  `AudioTrack` `MODE_STREAM` (uso `USAGE_GAME`, para não ir pro alto-falante de ouvido), desktop
  `SourceDataLine`. O volume segue `sfxvol`. A thread fecha a saída depois de 2 s sem voz. Só um
  amigo toca por vez (o segundo espera 400 ms de silêncio do primeiro). Onde o hook devolve `null`
  (iOS, falha ao abrir) vale o caminho antigo: cada frame vira um WAV em memória num anel de 8
  `Sound` com `dispose` no reuso.
- **Silêncio não é enviado**: `VoiceGate` mede o RMS de cada frame (limiar 260, ~-42 dBFS) e mantém
  o envio por 300 ms depois do último frame com voz. O número de sequência só avança em frame
  enviado, então pausa não parece perda.
- **Microfone** (Configurações → Som → **Microfone**): "Padrão do sistema" ou um dispositivo fixo
  escolhido da lista de `Platform.microphones()` (lida de novo a cada abertura). Fica salvo em
  `voice-mic` (id; vazio = padrão) e `voice-mic-name` (nome, mostrado mesmo desconectado).
  Android: `AudioManager.getDevices(GET_DEVICES_INPUTS)` filtrado em embutido / fone com fio / USB /
  Bluetooth, id = tipo + nome do produto + endereço, aplicado com `AudioRecord.setPreferredDevice`.
  Desktop: mixers do `javax.sound.sampled` que suportam `TargetDataLine` em 16 kHz mono (id = nome
  do mixer). Se o fixo não estiver conectado, a captura usa o padrão e avisa uma vez.
  **Limitação Bluetooth**: microfone Bluetooth precisa do link de chamada (SCO). No Android 12+
  pedimos com `AudioManager.setCommunicationDevice` (sem permissão nova) e liberamos ao soltar o
  botão; o link demora ~1 s pra subir (o começo da fala pode se perder) e o áudio do fone cai pra
  qualidade de chamada enquanto dura. No Android 7–11 isso exigiria `startBluetoothSco` +
  `MODIFY_AUDIO_SETTINGS`, que **não** foi implementado: lá o microfone Bluetooth fixo pode gravar
  silêncio ou o sistema pode usar outro microfone.
- **Captura no Android**: fonte `VOICE_COMMUNICATION` (cai pra `MIC` se o aparelho recusar), com
  `AcousticEchoCanceler` e `NoiseSuppressor` quando disponíveis, liberados junto com o gravador.
  Falha ao abrir o microfone (ou microfone ocupado por outro app) mostra aviso.
- **Estado para o HUD**: `VoiceChat.capturing()` (microfone local aberto, via
  `VoiceChat.setCapturing` nos launchers), `VoiceChat.lastSpeakerPuid()` e
  `VoiceChat.lastVoiceMillis()` (último frame aceito de um amigo; atualizados mesmo com a voz mutada).
- O RTC oficial da EOS (qualidade de codec, entitlement no portal) continua sendo o caminho
  "certo" a longo prazo, mas não é pré-requisito: voz já funciona sobre o transporte que o jogo usa.
- O botão de voz fica desabilitado sem hook de captura (`Vars.voiceCapture`), sem PUID confirmado
  ou sem a ponte EOS (`EosBridge.isAvailable()`, por exemplo no desktop sem biblioteca nativa).
  A permissão de microfone (Android) é pedida na primeira vez que se segura o botão (código 77,
  tratado em `onRequestPermissionsResult`): concedida → aviso "segure o botão de novo para falar"
  (a captura não retoma sozinha); negada → aviso explicando; negada em definitivo (sem
  `shouldShowRequestPermissionRationale`) → aviso mandando abrir as configurações do app.

## 5. Emoji do teclado do Google (Gboard)

- **Entrada**: no Android, campo de texto do arc abre o teclado nativo — emoji do Gboard entra
  como Unicode completo (pares surrogate) e é **preservado de ponta a ponta**: settings, pacotes
  de chat (UTF-8) e campo de texto. Nada é filtrado; o único corte é o limite de tamanho da
  mensagem (500 caracteres / 1000 bytes), que nunca parte um emoji ao meio.
- **Exibição em jogo**: `Fonts.loadEmojiFont()` tenta a fonte de emoji do sistema
  (Android: `/system/fonts/NotoColorEmoji.ttf`; Windows: `seguiemj.ttf`; Linux: Noto) incremental
  via FreeType e a registra como **fallback** (`setOverride`) de `def`/`outline` — o mesmo mecanismo
  da fonte japonesa. **Achado de aparelho (S22)**: o FreeType do arc **não carrega strike fixo de
  fonte CBDT colorida** ("Couldn't set size for font" em todos os tamanhos) — o fallback falha
  graciosamente e o jogo segue sem emoji. Enquanto isso, as labels de amigos/chat passam por
  `Friends.displayText()`: os ~40 emoji mais digitados viram shortcode legível (`:fire:`, `:heart:`…)
  na fonte bitmap; texto cru armazenado/transmitido continua sendo o Unicode original.
- **Fase 3 (pictograma)**: gerar atlas de PNGs de emoji (ex.: Twemoji) empacotado no `UI.packer`
  em tempo de build e registrar glifos via `Fonts.registerIcon` com codepoints remapeados —
  mesmo caminho dos ícones de conteúdo, que já funciona nas labels.

## 6. Fases

| Fase | Conteúdo | Estado |
|---|---|---|
| 1 | Registros PUID+nome, captura de PUID da conexão, presença em camadas (lobby/partida/nome), cache com TTL, chat texto P2P, botão de voz desabilitado e sinalizado | **feito** (o fallback pro chat da partida foi removido depois: vazava mensagem privada) |
| 2 | "Visto por último" persistido por amigo (mostrado no cabeçalho da conversa), sync da lista no payload do CloudSync (merge no bootstrap, via login Play Games→EOS), emoji visível via fonte do sistema, voz push-to-talk PCM16 sobre o P2P existente | **feito** |
| 3 | EOS Friends API na bridge (presença global fora de lobby/partida), RTC oficial quando o SDK trouxer, emoji colorido | futuro, depende de provisionar SDK/portal |
