# Auditoria da camada online: EOS e Google Play Games

Data: 14/12/2026. Escopo: conexão de jogadores via Epic Online Services (lobby, P2P, identidade, chat e voz de amigos) e integração Google Play Games (login, cloud save, conquistas, CloudSync). O restante do jogo ficou fora.

## Resumo

- A auditoria encontrou 72 achados em seis frentes, mais 9 lacunas de fluxo. Um achado foi refutado e 11 dependem de comportamento do SDK que só se confirma em aparelho.
- Antes das correções, o multiplayer via EOS não funcionava de ponta a ponta: havia pelo menos seis bloqueadores independentes.
- As correções foram aplicadas em quatro frentes e passaram por uma revisão independente, que achou 17 problemas nas próprias correções (dois graves), tratados em uma segunda rodada.
- Na primeira rodada, `:core:compileJava`, `:android:compileDebugJavaWithJavac` e `:android:externalNativeBuildDebug` compilaram e 94 testes relacionados passaram.
- A primeira rodada conferiu os fluxos por compilação e leitura de código. O AAB de release não foi regerado. Nada foi commitado.

Após a continuação, há 63 achados corrigidos, 8 parciais, 6 não tratados, 3 pendentes e 1 refutado.

## Continuação de 14/12/2026

- O host envia aos clientes EOS um mapa entre os IDs dos jogadores na partida e os PUIDs autenticados pelo transporte. O painel Amigos usa esse mapa para sugerir o vínculo com o host ou com outro participante e pede confirmação. Nomes duplicados suspendem a sugestão.
- O servidor deriva o UUID dos convidados EOS do PUID autenticado e descarta pacotes de reconexão bloqueados antes de reservar uma vaga. O limite da partida usa a capacidade do lobby e conta o host e os convidados que ainda estão carregando o mapa.
- Registros administrativos antigos indexados pelo UUID enviado pelo cliente podem precisar de revisão. O UUID EOS passa a ser estável por conta e os bloqueios associados ao endereço `eos:<PUID>` continuam valendo.
- O código do lobby pode ser consultado e copiado no menu de pausa. No Android, o mesmo diálogo abre o compartilhamento do sistema.
- A inspeção com `llvm-readelf -d` confirmou que a ponte arm64 do AAB de 13/12/2026 ainda é stub. O pacote contém `libEOSSDK.so`, mas `liborbital_eos.so` não a declara em `DT_NEEDED`. A ponte arm64 disponível no debug declara a dependência. A regeneração da ponte de release ficou bloqueada pela exigência de usar apenas `cl.exe`/MSVC. A configuração Android do projeto usa o NDK com Clang para gerar as bibliotecas Android.
- A compilação Java do jogo e do Android passou. O grupo focado em EOS, lobby, Battle Royale e Play Games passou com 39 testes. A partida EOS entre dois aparelhos continua pendente.
- O APK debug reusou as bibliotecas nativas já compiladas. O pacote instalou e abriu a frio no Moto G34 com Android 15. O SDK EOS 1.20.0.3 retornou `EOS_NotConfigured` em `EOS_Platform_Create`, antes do login.

### Causa de `EOS_NotConfigured` confirmada no Moto G34

Um app temporário sem permissão de internet usou a mesma ponte JNI, o mesmo SDK Java e nativo, e os IDs públicos extraídos do APK debug. Cada cenário partiu de um processo novo e chamou a mesma inicialização do Orbital.

| Client ID | Client secret | Resultado de `EOS_Platform_Create` |
|---|---|---|
| Do APK | Vazio | Falhou com `EOS_NotConfigured` |
| Do APK | Texto fictício de 32 caracteres | Criou a plataforma |
| Do APK | Texto fictício de 1 caractere | Criou a plataforma |
| Vazio | Vazio | Falhou com `EOS_NotConfigured` |

O secret vazio enviado em `AndroidLauncher` explica a falha observada. As variantes fictícias só verificaram a validação local de parâmetros. Login e acesso aos serviços dependem do par real de um cliente de jogo no Epic Developer Portal. Para a distribuição, o cliente de jogo precisa de uma política restrita com usuário obrigatório, conforme o [guia de políticas da Epic](https://dev.epicgames.com/docs/epic-online-services/eos-fundamentals/client-and-client-policy/client-policy-guide?lang=en-US&slug=dev-portal).

A investigação compilou apenas Java e reutilizou as bibliotecas Android existentes. O APK do jogo e o AAB de release permaneceram como estavam.

O APK debug passou a ler o secret de um arquivo privado do app, fora do backup. O
script `tools/Set-OrbitalEosDebugSecret.ps1` transfere o valor do computador pelo
stdin do ADB. O secret fica fora dos recursos do APK, do Git e do logcat. Veja o
[procedimento de provisionamento](PROVISIONAMENTO_EOS_SDK.md#provisionar-o-cliente-de-jogo-no-moto-g34).
O APK debug atualizado instalou e iniciou no Moto G34. Sem o arquivo, o log informou
a ausência da credencial e o app pulou a criação da plataforma EOS. Os 22 testes
focados em EOS e Play Games passaram.

Com a credencial real provisionada no Moto G34, o SDK registrou
`Platform initialized: true`. A API oficial do EOS Connect também aceitou o par
com o deployment do APK e emitiu um token de cliente (HTTP 200). Ao iniciar uma
Batalha Real online, o Play Games exibiu “Nenhum perfil”. O login do jogador e a
criação da sala dependem da conclusão dessa etapa no aparelho.

## Como foi feito

1. Auditoria somente leitura: seis analistas (transporte P2P, ponte JNI, identidade, lobbies/social, Play Games, segurança), cada um seguido de um verificador que tentou refutar os achados, e um crítico de completude para fluxos que cruzam subsistemas.
2. Correção em quatro frentes de arquivos disjuntos: nativo + transporte, Battle Royale via lobby, chat e voz, Play Games e CloudSync.
3. Build e testes, revisão independente das mudanças, ajustes e novo build.

## O que foi corrigido

### Ponte nativa e build

- O Gradle passa `-DORBITAL_EOS_SDK` e `-DORBITAL_EOS_AAR` ao CMake, e as tasks `configureCMake*`/`buildCMake*` dependem de `unzipEosAar`. Isso evita o cache de configuração que gerava a ponte stub no release. Há `FATAL_ERROR` se o SDK está provisionado e a lib falta em ABI de 64 bits, e `WARNING` quando cai no stub.
- Login: `EOS_Connect_CreateUser` quando a conta ainda não existe no produto (`EOS_InvalidUser` + `ContinuanceToken`). O status e o erro do login ficam expostos (`nativeConnectLoginStatus`, `nativeConnectLoginError`).
- Notificações novas: conexão fechada/interrompida (`nativePollClosedPeer`), expiração de autenticação e mudança de status de login (`nativeConsumeReloginRequest`).
- Aceite de conexão controlado pelo Java: `OrbitalP2P` só com `nativeSetHosting(true)` ou vindo do host alvo (`nativeSetRemoteHost`); `orbital-chat` e `orbital-voice` só de PUIDs em `nativeSetAllowedPeers`.
- `nativeSetApplicationStatus` e `nativeSetNetworkStatus` para pause/resume e rede.
- Log do SDK no logcat com a tag `OrbitalEOS`.
- Lobby: ao criar ou entrar em outro lobby, o anterior é abandonado; callbacks de `leave` de outro lobby são ignorados.

### Transporte P2P (`EosNetProvider`, `EosIdentityBridge`, `EosLobbies`)

- O pump do EOS roda em todo frame, inclusive no menu e durante a conexão do cliente.
- Fragmentação e remontagem para pacotes acima de 1170 bytes, com limites por remetente e descarte de montagens de PUIDs que não entram na partida em 5 s. O retorno do envio é checado e logado.
- Desserialização e dispatch protegidos: pacote inválido fecha só a conexão daquele jogador.
- O host detecta saída/queda de clientes e remove a conexão; o cliente recebe `Disconnect` quando o host cai. Há timeout de inatividade.
- O host só admite PUIDs membros do lobby e respeita o limite de membros.
- O cliente sai do lobby ao desconectar, mas não no `net.reset()` que antecede o próprio connect.
- `connectClient` falha cedo sem login/PUID e libera o lobby.
- Identidade: relogin na expiração, retry com backoff na troca de token, auth code que não fica preso quando a plataforma não inicializa, status real do login em vez de inferência por polling, `displayName` sanitizado (sem cor, máx. 32), fila sincronizada.
- Operações de lobby têm timeout de 20 s; se o callback chegar depois, o lobby é abandonado.
- Captura de voz (Android e desktop) enfileira os frames e envia pela thread do jogo.
- `onPause`/`onResume` avisam o SDK.

### Battle Royale via lobby

- O servidor só abre depois do mapa carregado; `NetServer` não fecha mais o host recém-aberto.
- O host local ocupa um time próprio (`Team.sharded`) e reserva slot no `BattleRoyaleTeamAssigner`, que é reiniciado ao iniciar e encerrar. Uma unidade já pilotada não é entregue a outro jogador.
- Falha ao abrir o servidor ou ao criar o lobby desfaz a partida e volta ao menu com a mensagem de erro.
- O ID do lobby pode ser copiado.
- A tela "conectando" fecha em falha, cancelamento ou timeout; erros de login terminais interrompem a espera na hora.
- O convidado recebe o início da partida (coleta de módulos volta a funcionar no cliente).

### Chat e voz de amigos

- Histórico em arquivo próprio (`friends-chat.txt`), com migração do histórico antigo, limite por mensagem e total, e gravação com substituição segura.
- Chat e voz só são aceitos de PUIDs de amigos. Voz tem mute, limite de tamanho do frame e libera os recursos de áudio.
- Removido o fallback de mensagem privada para o chat público.
- Mensagens têm estado "enviado" até confirmação (ACK) e IDs únicos por conversa.
- O PUID do amigo exige confirmação e não sobrescreve um vínculo existente; recusas aparecem na tela.
- A chave da conversa migra de `name:<nome>` para o PUID.
- `docs/EOS_CONTACT_CHAT.md` foi alinhado à implementação.

### Play Games e CloudSync

- O sync decide pelo último timestamp sincronizado e por um flag de alteração local, não pelo mtime do arquivo. A comparação com a nuvem é por igualdade, para não depender do relógio dos aparelhos.
- Erro ao abrir o snapshot não é mais tratado como "não existe save"; o sync pode rodar de novo.
- Upload pendente é reagendado após o cooldown; upload que falha é reenviado no próximo sync.
- A autenticação é revalidada no resume; falha transitória não derruba o estado.
- Troca de conta Google limpa conquistas, estatísticas e o estado em cache do CloudSync.
- CloudSync monta o payload no momento do envio; um 401 renova o token e tenta uma vez.
- Falha de `requestServerSideAccess` é propagada de imediato.

## O que ainda falta

### Decisões do dono do projeto

1. **Configuração EOS no Android.** O teste controlado no Moto G34 confirmou que o secret vazio causa `EOS_NotConfigured`. Falta provisionar e validar o par real de um cliente de jogo do ambiente configurado, com política restrita, mantendo a credencial de servidor no backend.
2. **CI de release.** `release-aab.yml` não cria `local.properties` nem provisiona o AAR do SDK, então o AAB do CI sai com EOS e CloudSync desligados.
3. **Worker da Cloudflare.** `/events` e `/event` não exigem autenticação, o rate limit é contornável por `?room=` e o mapa de salas não tem limite. O cliente não usa esse relay hoje; remover ou proteger.
4. **CloudSync com EOS desligado.** Falta injetar `gpgs_web_client_id` e `eos_token_exchange_url` quando só Cloudflare/Supabase estão ligados (muda o que vai no APK).
5. **Progresso no Google.** Campanha, estatísticas e quase todas as conquistas não são salvos no Play Games.

### Verificação pendente

1. Depois de corrigir a criação da plataforma EOS no Moto G34, validar login com conta nova e existente, criar e entrar em lobby, disputar Battle Royale com dois aparelhos e testar queda de rede, segundo plano, chat e voz.
2. Regenerar o AAB de release e confirmar que `lib/arm64-v8a/liborbital_eos.so` importa `libEOSSDK.so` (no debug isso foi conferido). O cache antigo em `android/.cxx` ficou órfão e pode ser apagado.
3. Cloud save entre dois aparelhos, incluindo conflito e troca de conta.
4. `:desktop:compileJava` falha no lugar enquanto outro processo segurar `desktop/build/classes/java/main`. Os testes rodaram com o build do desktop redirecionado.

### Trabalho de código restante

1. **Amigos no CloudSync:** tombstones para remoção e lista de amigos por conta. Hoje um amigo removido pode voltar pela união no próximo sync.
2. **Notificações de lobby nativas** (`MemberStatus`, `LobbyUpdate`): o estado local não é limpo quando o lobby é destruído. Também não há cancelamento nativo quando um callback de lobby nunca chega.
3. **`nativeLogout`:** limpar o PUID local quando a troca de conta falha.
4. **Relogin no 401 do CloudSync:** hoje a renovação refaz o login EOS Connect inteiro.
5. **Voz:** retomar a captura logo após conceder a permissão do microfone (`onRequestPermissionsResult`).
6. **Limite de reconexões:** a admissão já filtra os PUIDs bloqueados. O controle de frequência das tentativas no aceite nativo permanece pendente.
7. **Desktop:** não há ponte EOS; a configuração `-Dorbital.eos.*` é código morto e o microfone é capturado sem destino.
8. **Testes:** o mapa de jogadores e a derivação do UUID têm testes de comportamento. O ciclo de login e lobby ainda precisa de uma interface injetável em `EosBridge`/`EosLobbies` para os testes locais.

## Arquivos alterados pelas correções

- Nativo e build: `android/jni/eos_bridge.cpp`, `android/jni/CMakeLists.txt`, `android/build.gradle`
- Rede: `core/src/orbital/net/EosBridge.java`, `EosNetProvider.java`, `EosIdentityBridge.java`, `EosLobbies.java`, `FriendsChat.java`, `VoiceChat.java`, `online/BattleRoyaleTeamAssigner.java`
- Jogo e UI: `core/src/orbital/game/BattleRoyaleMode.java`, `game/NovidadesSave.java`, `core/NetServer.java`, `ClientLauncher.java`, `ui/Friends.java`, `ui/dialogs/BattleRoyalePreSetupDialog.java`, `ui/fragments/HudFragment.java`, `service/CloudSyncService.java`
- Plataforma: `android/src/orbital/android/AndroidLauncher.java`, `PlayGamesService.java`, `PlayGamesCloudSave.java`, `desktop/src/orbital/desktop/DesktopLauncher.java`
- Textos e docs: `core/assets/bundles/bundle.properties`, `bundle_pt_BR.properties`, `bundle_pt_PT.properties`, `docs/EOS_CONTACT_CHAT.md`
- Testes: `tests/src/test/java/EosAuthQueueTest.java`, `EosLobbyTest.java`

Esses arquivos já tinham alterações não commitadas de outro trabalho em andamento; o `git diff` mistura as duas coisas.

## Situação por achado

Legenda da coluna Verificação: CONFIRMADO = reproduzido no código por um segundo agente; PLAUSIVEL = depende de comportamento do SDK ou servidor; REFUTADO = não procede. Situação "Parcial" significa que parte do achado segue na lista do que falta; "Não tratado" significa que nenhuma frente mexeu nele.

### Transporte P2P

| ID | Severidade | Verificação | Situação | Achado | Arquivo |
|---|---|---|---|---|---|
| p2p-transporte-01 | critico | CONFIRMADO | Corrigido | Pump do EOS preso a Trigger.draw: nao roda no menu nem enquanto o cliente esta conectando | `core/src/orbital/net/EosNetProvider.java` |
| p2p-transporte-02 | alto | CONFIRMADO | Corrigido | Host nunca detecta saida/queda de cliente EOS: jogador fantasma, conexao vazada e reentrada chutada com idInUse | `android/jni/eos_bridge.cpp` |
| p2p-transporte-03 | alto | CONFIRMADO | Corrigido | Sem fragmentacao e retorno de envio ignorado: pacotes acima de 1170 bytes (inclusive confiaveis) somem em silencio | `core/src/orbital/net/EosNetProvider.java` |
| p2p-transporte-04 | alto | CONFIRMADO | Corrigido | Excecoes ao tratar pacotes EOS nao sao capturadas: um pacote ruim derruba host ou cliente | `core/src/orbital/net/EosNetProvider.java` |
| p2p-transporte-05 | alto | CONFIRMADO | Corrigido | Chamadas ao SDK EOS fora da thread do jogo (voz e streams assincronos), contra a propria invariante do projeto | `android/src/orbital/android/AndroidLauncher.java` |
| p2p-transporte-06 | medio | CONFIRMADO | Corrigido | connectClient EOS nao tem handshake nem verificacao de login/alcance; falha vira timeout generico de 30 s | `core/src/orbital/net/EosNetProvider.java` |
| p2p-transporte-07 | medio | PLAUSIVEL | Corrigido | close()/closeServer fecham a conexao P2P logo apos enfileirar o kick, que pode ser descartado | `core/src/orbital/net/EosNetProvider.java` |
| p2p-transporte-08 | medio | CONFIRMADO | Corrigido | Aceite de conexao filtrado apenas no socket OrbitalP2P: chat e voz em sockets proprios nao sao aceitos | `android/jni/eos_bridge.cpp` |
| p2p-transporte-09 | alto | CONFIRMADO | Corrigido | Login EOS Connect nao trata primeiro acesso (EOS_InvalidUser/ContinuanceToken) nem expiracao de token: sem PUID nao ha P2P | `android/jni/eos_bridge.cpp` |
| p2p-transporte-10 | baixo | PLAUSIVEL | Não tratado | Ciclo de vida: shutdown/re-init do SDK e estado do provider nao sao consistentes | `core/src/orbital/net/EosBridge.java` |

### Ponte nativa (JNI) e build

| ID | Severidade | Verificação | Situação | Achado | Arquivo |
|---|---|---|---|---|---|
| jni-nativo-01 | critico | CONFIRMADO | Corrigido | Build de release atual contém a ponte STUB em arm64/x86_64: EOS fica inerte no APK/AAB de release | `android/jni/CMakeLists.txt` |
| jni-nativo-02 | alto | CONFIRMADO | Corrigido | EOS_Connect_Login sem EOS_Connect_CreateUser: conta nova nunca recebe PUID | `android/jni/eos_bridge.cpp` |
| jni-nativo-03 | alto | CONFIRMADO | Corrigido | Com a lib stub carregada (ou nativeInit falhando), o auth code do Play Games fica na fila para sempre e o CloudSync nunca recebe o ID token | `core/src/orbital/net/EosIdentityBridge.java` |
| jni-nativo-04 | alto | PLAUSIVEL | Corrigido | Pedidos de conexão nos sockets de chat e voz nunca são aceitos: o listener filtra só "OrbitalP2P" | `android/jni/eos_bridge.cpp` |
| jni-nativo-05 | alto | CONFIRMADO | Corrigido | Thread de captura de voz chama EOS_P2P_SendPacket fora da thread do jogo | `android/src/orbital/android/AndroidLauncher.java` |
| jni-nativo-06 | alto | PLAUSIVEL | Pendente | Client secret vazio em EOS_Platform_Create no Android: login Connect provavelmente rejeitado | `android/src/orbital/android/AndroidLauncher.java` |
| jni-nativo-07 | baixo | REFUTADO | Refutado | EOS_Shutdown seguido de nova EOS_Initialize no mesmo processo: o mecanismo de "generation/re-init" é comportamento indefinido | `android/jni/eos_bridge.cpp` |
| jni-nativo-08 | medio | CONFIRMADO | Corrigido | Sem notificação de conexão fechada/interrompida nem de expiração de autenticação | `android/jni/eos_bridge.cpp` |
| jni-nativo-09 | medio | CONFIRMADO | Corrigido | Pacotes acima de EOS_P2P_MAX_PACKET_SIZE (1170 bytes) são descartados em silêncio | `core/src/orbital/net/EosNetProvider.java` |
| jni-nativo-10 | medio | CONFIRMADO | Corrigido | Toda solicitação de conexão P2P é aceita, e pacotes de qualquer PUID são processados | `android/jni/eos_bridge.cpp` |
| jni-nativo-11 | baixo | CONFIRMADO | Não tratado | Desktop não tem ponte nativa nem EosNetProvider: a configuração EOS do DesktopLauncher é inerte | `desktop/src/orbital/desktop/DesktopLauncher.java` |
| jni-nativo-12 | baixo | CONFIRMADO | Parcial | Falhas nativas sem diagnóstico; estado global de lobby compartilhado entre operações | `android/jni/eos_bridge.cpp` |

### Identidade e autenticação EOS

| ID | Severidade | Verificação | Situação | Achado | Arquivo |
|---|---|---|---|---|---|
| identidade-auth-01 | critico | CONFIRMADO | Corrigido | Jogador novo nunca obtém PUID: EOS_InvalidUser não é tratado e EOS_Connect_CreateUser não existe | `android/jni/eos_bridge.cpp` |
| identidade-auth-02 | critico | PLAUSIVEL | Pendente | Client secret do EOS é sempre vazio no Android; a plataforma/Connect login provavelmente não autentica | `android/src/orbital/android/AndroidLauncher.java` |
| identidade-auth-03 | alto | CONFIRMADO | Corrigido | Sem tratamento de expiração do token Connect (AuthExpiration / LoginStatusChanged) | `android/jni/eos_bridge.cpp` |
| identidade-auth-04 | medio | CONFIRMADO | Corrigido | Auth code fica preso na fila para sempre quando a plataforma EOS não inicializa (inclui ABIs 32-bit com stub), desligando também o CloudSync | `core/src/orbital/net/EosIdentityBridge.java` |
| identidade-auth-05 | medio | CONFIRMADO | Corrigido | Falha transitória na troca de token não tem retry/backoff e deixa a sessão sem identidade | `core/src/orbital/net/EosIdentityBridge.java` |
| identidade-auth-06 | medio | CONFIRMADO | Corrigido | Resultado do Connect_Login é inferido por polling do PUID: relogin/troca de conta reporta sucesso falso e mantém PUID antigo | `core/src/orbital/net/EosIdentityBridge.java` |
| identidade-auth-07 | medio | CONFIRMADO | Corrigido | Diálogo de lobby trava em 'faça login' após falha do Play Games ou após um login bem-sucedido | `core/src/orbital/ui/dialogs/BattleRoyalePreSetupDialog.java` |
| identidade-auth-08 | baixo | CONFIRMADO | Não tratado | Desktop não tem nenhum caminho de identidade EOS; configuração -Dorbital.eos.* é código morto | `desktop/src/orbital/desktop/DesktopLauncher.java` |
| identidade-auth-09 | baixo | PLAUSIVEL | Corrigido | DisplayName enviado ao Connect_Login pode exceder 32 caracteres e conter marcação de cor | `android/src/orbital/android/AndroidLauncher.java` |
| identidade-auth-10 | baixo | CONFIRMADO | Corrigido | Fila de auth code usa campos estáticos sem sincronização entre a thread principal do Android e a thread do jogo | `core/src/orbital/net/EosIdentityBridge.java` |

### Lobbies, chat e voz

| ID | Severidade | Verificação | Situação | Achado | Arquivo |
|---|---|---|---|---|---|
| lobbies-social-01 | alto | CONFIRMADO | Corrigido | Histórico de chat em uma única String nas settings: passar de 64 KB faz o Arc apagar settings.bin e falhar todo save (acionável por peer remoto) | `core/src/orbital/net/FriendsChat.java` |
| lobbies-social-02 | alto | PLAUSIVEL | Corrigido | Chat e voz usam sockets que ninguém aceita: AddNotifyPeerConnectionRequest está filtrado em "OrbitalP2P" | `android/jni/eos_bridge.cpp` |
| lobbies-social-03 | medio | CONFIRMADO | Corrigido | Thread de captura de voz chama nativeSendPacket fora da thread do jogo (EOS SDK não é thread-safe) | `android/src/orbital/android/AndroidLauncher.java` |
| lobbies-social-04 | alto | CONFIRMADO | Corrigido | PUID de amigo só é capturado no host; clientes nunca conseguem chat/voz P2P e mensagens recebidas ficam invisíveis | `core/src/orbital/net/EosLobbyRoster.java` |
| lobbies-social-05 | medio | CONFIRMADO | Corrigido | Cliente nunca sai do lobby e não há nenhuma notificação de lobby (membro saiu, lobby fechado); estado nativo fica obsoleto | `core/src/orbital/net/EosNetProvider.java` |
| lobbies-social-06 | medio | PLAUSIVEL | Corrigido | Mensagem é marcada como entregue quando SendPacket apenas enfileira; sem ACK, mensagens para amigo offline se perdem | `core/src/orbital/net/FriendsChat.java` |
| lobbies-social-07 | medio | CONFIRMADO | Corrigido | Fallback do chat privado para o chat público do servidor: vaza a mensagem, executa comandos e pode kickar/blacklistar o remetente no flush | `core/src/orbital/net/FriendsChat.java` |
| lobbies-social-08 | medio | CONFIRMADO | Corrigido | Host aceita P2P de qualquer PUID: lobby não é porta de entrada e limite de membros não vale para a partida | `core/src/orbital/net/EosNetProvider.java` |
| lobbies-social-09 | medio | CONFIRMADO | Corrigido | Nenhuma detecção de queda da conexão P2P: jogador que some vira fantasma no host | `android/jni/eos_bridge.cpp` |
| lobbies-social-10 | medio | CONFIRMADO | Corrigido | Entrar por ID sem login: overlay "conectando" fica preso e signInRequested trava novas tentativas | `core/src/orbital/ui/dialogs/BattleRoyalePreSetupDialog.java` |
| lobbies-social-11 | medio | CONFIRMADO | Corrigido | IDs de mensagem são contadores locais por remetente: reação/resposta atingem a mensagem errada e mensagens legítimas são descartadas como duplicata | `core/src/orbital/net/FriendsChat.java` |
| lobbies-social-12 | medio | CONFIRMADO | Corrigido | Recepção de voz: aceita áudio de qualquer PUID sem mute/consentimento, grava arquivo e cria Sound por frame na thread de render | `core/src/orbital/net/VoiceChat.java` |
| lobbies-social-13 | medio | CONFIRMADO | Corrigido | Identidade por nome: o primeiro jogador com o mesmo nick vira o PUID permanente do amigo | `core/src/orbital/ui/Friends.java` |
| lobbies-social-14 | baixo | CONFIRMADO | Corrigido | Falha ao abrir o servidor deixa lobby órfão e mensagens usam "@chave\n"+texto que o Label não traduz | `core/src/orbital/ui/dialogs/BattleRoyalePreSetupDialog.java` |
| lobbies-social-15 | baixo | CONFIRMADO | Corrigido | Divergências entre docs/EOS_CONTACT_CHAT.md, testes e a implementação | `docs/EOS_CONTACT_CHAT.md` |

### Google Play Games e CloudSync

| ID | Severidade | Verificação | Situação | Achado | Arquivo |
|---|---|---|---|---|---|
| play-games-01 | medio | CONFIRMADO | Corrigido | Download da nuvem renova o mtime local e faz conteudo antigo ser reenviado como 'mais novo' (perda da configuracao mais recente de outro aparelho) | `android/src/orbital/android/PlayGamesCloudSave.java` |
| play-games-02 | alto | CONFIRMADO | Corrigido | Entrar em lobby: tela de 'conectando' em tela cheia nunca e fechada quando o login Play Games falha, e cancelado ou o login EOS expira (jogo travado) | `core/src/orbital/ui/dialogs/BattleRoyalePreSetupDialog.java` |
| play-games-03 | baixo | CONFIRMADO | Corrigido | Upload pedido durante o cooldown de 2 s fica 'pending' para sempre; upload que falha nao e reenviado | `android/src/orbital/android/PlayGamesCloudSave.java` |
| play-games-04 | medio | CONFIRMADO | Corrigido | Qualquer erro ao abrir o snapshot no sync e tratado como 'nao existe save na nuvem' e dispara upload cego; sync roda uma unica vez por processo | `android/src/orbital/android/PlayGamesCloudSave.java` |
| play-games-05 | medio | CONFIRMADO | Corrigido | Estado de autenticacao nunca e revalidado: falha silenciosa no start bloqueia multiplayer, e logout/troca de conta nao e percebida | `android/src/orbital/android/PlayGamesService.java` |
| play-games-06 | baixo | CONFIRMADO | Parcial | Dados locais nao sao separados por conta Google: conquistas, configuracao Novidades e amigos de uma conta vazam para a outra | `android/src/orbital/android/PlayGamesService.java` |
| play-games-07 | medio | CONFIRMADO | Parcial | CloudSync: alterar/remover amigo marca dirty mas envia o payload antigo; amigo removido volta pela uniao no proximo bootstrap | `core/src/orbital/service/CloudSyncService.java` |
| play-games-08 | baixo | CONFIRMADO | Corrigido | ID token do Google expira (cerca de 1 h) e o /sync feito no pause falha com 401 sem nova tentativa; a renovacao refaz o login EOS Connect inteiro | `core/src/orbital/service/CloudSyncService.java` |
| play-games-09 | baixo | CONFIRMADO | Parcial | CloudSync (Cloudflare/Supabase) fica mudo quando a flag EOS esta desligada: o auth code so e pedido com EOS ligado | `android/src/orbital/android/PlayGamesService.java` |
| play-games-10 | baixo | CONFIRMADO | Pendente | Lacuna funcional: progresso de campanha, estatisticas e quase todas as conquistas nao sao salvos no Google | `android/src/orbital/android/PlayGamesService.java` |
| play-games-11 | baixo | CONFIRMADO | Corrigido | Estado de PlayGamesCloudSave/PlayGamesService e acessado da thread principal do Android e da thread GL sem sincronizacao | `android/src/orbital/android/PlayGamesCloudSave.java` |
| play-games-12 | baixo | PLAUSIVEL | Corrigido | resolve(): snapshot devolvido por resolveConflict e ignorado e o arquivo e reaberto; ramo praticamente morto com a politica automatica | `android/src/orbital/android/PlayGamesCloudSave.java` |
| play-games-13 | baixo | CONFIRMADO | Corrigido | Falha de requestServerSideAccess so gera log; o fluxo de lobby espera 15 s e mostra erro generico | `android/src/orbital/android/PlayGamesService.java` |
| play-games-14 | baixo | CONFIRMADO | Não tratado | Testes do Play Games so verificam strings no codigo-fonte; nenhuma logica de cloud save/sign-in e exercitada | `tests/src/test/java/PlayGamesSignInTest.java` |

### Segurança e confiança

| ID | Severidade | Verificação | Situação | Achado | Arquivo |
|---|---|---|---|---|---|
| seguranca-confianca-01 | alto | CONFIRMADO | Corrigido | Pacote malformado via EOS derruba o host (e o cliente): dispatch sem try/catch | `core/src/orbital/net/EosNetProvider.java` |
| seguranca-confianca-02 | alto | CONFIRMADO | Corrigido | Chat recebido de qualquer PUID pode estourar o limite de 64 KB do Core.settings e impedir a gravação das configurações | `core/src/orbital/net/FriendsChat.java` |
| seguranca-confianca-03 | alto | CONFIRMADO | Corrigido | Voz: áudio de qualquer PUID é tocado sem consentimento, com escrita em disco e Sound nunca liberado por pacote | `core/src/orbital/net/VoiceChat.java` |
| seguranca-confianca-04 | medio | CONFIRMADO | Parcial | Conexões P2P são aceitas de qualquer PUID, sem checar lobby, e todo host local fica exposto via EOS | `android/jni/eos_bridge.cpp` |
| seguranca-confianca-05 | alto | CONFIRMADO | Corrigido | PUID do amigo é capturado por nome de exibição: impersonação redireciona chat/voz, e mensagens privadas na fila vão para o chat público | `core/src/orbital/ui/Friends.java` |
| seguranca-confianca-06 | alto | PLAUSIVEL | Parcial | Login EOS Connect incompleto: sem CreateUser para contas novas, sem renovação de token e com client secret vazio | `android/jni/eos_bridge.cpp` |
| seguranca-confianca-07 | baixo | CONFIRMADO | Corrigido | UUID do jogador não é derivado do PUID no caminho EOS: qualquer peer pode alegar o uuid de outro | `core/src/orbital/core/NetServer.java` |
| seguranca-confianca-08 | medio | CONFIRMADO | Não tratado | Worker: relay /events e /event sem autenticação, com rate limit contornável pelo parâmetro room e mapa de salas sem limite | `deploy/cloudflare/worker.js` |
| seguranca-confianca-09 | medio | PLAUSIVEL | Corrigido | Chat e voz enviados em sockets que o receptor nunca aceita (só OrbitalP2P tem AcceptConnection) | `android/jni/eos_bridge.cpp` |
| seguranca-confianca-10 | baixo | CONFIRMADO | Parcial | Estado do CloudSync em cache não é vinculado à conta: troca de conta envia amigos/nome do usuário anterior para a nova conta | `core/src/orbital/service/CloudSyncService.java` |
| seguranca-confianca-11 | baixo | CONFIRMADO | Não tratado | Build de release do CI sai sem EOS/CloudSync: workflow não fornece local.properties nem o AAR do SDK | `.github/workflows/release-aab.yml` |

### Lacunas de fluxo (crítico de completude, sem segunda verificação)

| ID | Severidade | Verificação | Situação | Achado | Arquivo |
|---|---|---|---|---|---|
| lacuna-01 | critico | — | Corrigido | Hospedar BR pelo lobby EOS: NetServer.update fecha o servidor (e sai do lobby) 5 ticks depois, porque o host e aberto com o jogo ainda no menu | `core/src/orbital/core/NetServer.java` |
| lacuna-02 | medio | — | Corrigido | Convidado sai do lobby EOS no instante em que comeca a conectar (JoinDialog.connect -> net.reset -> closeServer -> EosLobbies.leave) | `core/src/orbital/ui/dialogs/JoinDialog.java` |
| lacuna-03 | alto | — | Corrigido | BR hospedado: host local nao ocupa slot no BattleRoyaleTeamAssigner, primeiro convidado cai no time do host e toma a nave dele; slots nunca sao reiniciados e a partida fica pausada esperando N remotos | `core/src/orbital/net/online/BattleRoyaleTeamAssigner.java` |
| lacuna-04 | alto | — | Corrigido | Android em background: SDK nunca recebe SetApplicationStatus/SetNetworkStatus e nada e bombeado; o proprio fluxo obriga o host a sair do app para compartilhar o ID | `android/jni/eos_bridge.cpp` |
| lacuna-05 | medio | — | Corrigido | ID do lobby aparece uma unica vez num dialogo de texto: nao da para copiar nem rever depois | `core/src/orbital/ui/dialogs/EosLobbyInviteDialog.java` |
| lacuna-06 | medio | — | Corrigido | Convidado do BR nunca recebe battleStarted=true: coleta de modulos fica desativada no cliente | `core/src/orbital/input/LootInput.java` |
| lacuna-07 | medio | — | Corrigido | Chave da conversa muda quando o PUID do amigo e capturado: historico e fila pendente ficam orfaos em "name:<nome>"; exportar sem PUID sempre falha | `core/src/orbital/ui/Friends.java` |
| lacuna-08 | baixo | — | Corrigido | Testes EOS verificam apenas texto do codigo-fonte e sao pulados em silencio; um deles fixa justamente a linha que derruba o lobby | `tests/src/test/java/EosLobbyTest.java` |
| lacuna-09 | baixo | — | Parcial | Voz: no desktop o microfone e capturado e descartado (sem ponte EOS); no Android o primeiro toque so pede permissao e nada retoma | `desktop/src/orbital/desktop/DesktopLauncher.java` |
