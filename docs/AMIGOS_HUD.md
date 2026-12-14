# Botão Amigos no HUD (ARM + x86)

Spec fechada (pedido do Peterson, 13/dez/2026). Fonte da verdade da feature.

## 1. O pedido, item a item

| # | Pedido | Como foi fechado |
|---|---|---|
| 1 | Botão no HUD do **ARM e do x86** | Mesmo widget nos dois layouts: no clássico (x86) entra na coluna da esquerda do `wavesMain`; no compacto (ARM) entra na coluna do status, embaixo do botão Construir. Um widget só, dois lugares |
| 2 | Estado da conexão e presença | O botão mostra `Amigos · sem conexão` quando não há sessão EOS, partida em rede nem amigos visíveis online. Com conexão, a contagem fica verde se houver amigos online e azul quando for zero. |
| 3 | Abre um **menu recolhível no mesmo tema do botão** | Painel logo abaixo do botão, com o mesmo esquema de cores do estado atual (verde/azul): moldura do tema, bolinhas e palavras coloridas pelo status |
| 4 | Lista de amigos | O jogo salva a lista em `friends.txt` e mantém uma cópia nas configurações. O botão ✕ pede confirmação antes de remover um amigo. |
| 5 | Indicador: **bolinha verde + palavra "Online"**, ou **bolinha azul + "Offline"** | Cada linha: círculo preenchido (verde/azul) + nome + palavra colorida idêntica |
| 6 | **Vagas por nível** | Vale apenas o maior nível concluído de um microprocessador da equipe. O limite é de 2 vagas por nível, com mínimo de 2 e máximo de 200. Dois microprocessadores nos níveis 2 e 3 dão 6 vagas. |
| 7 | Documentar antes de implementar | Este arquivo |

## 2. Definições

- **Amigo**: um nome (texto livre, sem cor). Não precisa estar online nem ter sido visto antes.
- **Online**: o nome bate (sem cor, sem diferenciar maiúsculas) com um jogador em `Groups.player` que **não é você**.
- **Offline**: todo o resto — incluindo ninguém conectado além de você.
- **Evolução** — A construção de outro microprocessador do mesmo nível não aumenta o limite. Se o melhor for destruído, a lista é preservada e o limite para novas adições acompanha o maior nível restante.

## 3. Persistência e limites

- Lista em `Core.settings` (chave `orbital-friends`, nomes separados por quebra de linha), duplicados ignorados (case-insensitive), vazios ignorados.
- Adicionar além do teto: nada é salvo; toast com o limite atual e quantas vagas existem.
- A lista **não** é por save: é do jogador (settings), vale em qualquer mundo/modo.

### 3.1 Onde a lista fica salva (dez/2026)

Três cópias, da mais importante para a mais opcional:

| Onde | O quê | Quando grava |
|---|---|---|
| **Arquivo do próprio app** `friends.txt` na pasta de dados (ao lado de `friends-chat.txt`) | Cópia principal, funciona 100% offline. Escrita atômica (`friends.txt.tmp` + rename); arquivo truncado/corrompido é recusado e o jogo cai no `.tmp` completo ou nas settings | Em todo `Friends.save` (adicionar, remover, favoritar, vincular PUID, visto por último) |
| `Core.settings` (`orbital-friends` + `orbital-friends-removed`) | Espelho / migração. Builds antigos continuam lendo as 4 primeiras colunas | Junto com o arquivo |
| **Play Games Saved Games**, snapshot próprio `orbital-friends` (Android, só logado) | Cópia na conta Google, mesclada entre aparelhos | Só quando a lista foi **editada** (flag `orbital-friends-cloud-dirty`), no `pause` do app. Leitura no login e no máximo 1x a cada 15 min no `resume` |

- **Ordem de leitura na abertura**: `friends.txt` → `friends.txt.tmp` → settings (migra e cria o arquivo). Se o arquivo existe e é válido, ele vence e as settings são realinhadas.
- **Formato** (arquivo e payload do Play Games, texto UTF-8): linha `#orbital-friends<TAB>1`, uma linha `F<TAB>nome<TAB>puid<TAB>lastSeen<TAB>favorito<TAB>favoritoEm<TAB>adicionadoEm` por amigo, uma linha `R<TAB>chave<TAB>removidoEm` por remoção (chave `p:<puid>` ou `n:<nome minúsculo>`) e a linha final `#end<TAB>nAmigos<TAB>nRemoções`.
- **Merge** (`Friends.merge`, puro e determinístico, o mesmo para conflito de snapshot): união por PUID (ou por nome quando um lado ainda não tem PUID); remoção deixa *tombstone* com hora e vence qualquer cópia adicionada antes dela (amigo removido não volta de outro aparelho; re-adicionar depois vence); favorito = último toggle vence; `lastSeen` = o mais novo; mesclar duas vezes não muda nada. Tetos: 200 amigos, 200 tombstones, payload ≤ 64 KB (tombstones mais antigos saem primeiro).
- **Barato**: "visto por último" sozinho **não** marca a lista como suja nem causa upload; o upload só acontece se a lista mesclada for estruturalmente diferente da que já está na nuvem; o snapshot nem é criado enquanto não há o que enviar. Sem login Play Games, no desktop ou sem rede, tudo continua só local, sem erro (a flag suja fica guardada para o próximo login).
- **Troca de conta Play Games** no mesmo aparelho: edições pendentes da conta anterior não são enviadas para a nova; a lista local é mantida e recebe a lista da conta nova.
- **"Apagar dados"** (Configurações → Dados): apaga as settings e tudo na pasta de dados, então `friends.txt` some junto com os saves — mesma política dos saves, sem exceção. A cópia do Play Games não é apagada e volta no próximo login.
- **Cloudflare/Supabase (`CloudSyncService`) está ligado** (`CloudSyncService.enabled = true`): com `orbital.service.cloudflare/supabase=true` no build, o app faz `/bootstrap` ao abrir e `/sync` ao pausar quando algo mudou. O Worker e as Edge Functions gravam na mesma tabela `player_states` do Supabase, e a lista remota é unida à local. Para desligar: `-Dorbital.cloudsync.enabled=false` ou mudar o default para `false`. O Worker de **troca de token** do login EOS (`orbital.eos.tokenExchangeUrl`, flag `orbital.service.eos`) é outra coisa e não depende desse switch.
- Depende do Play Console: **Saved Games habilitado** no projeto de Play Games Services (o mesmo requisito do snapshot `orbital-novidades`).

## 4. Arquivos

| Arquivo | Mudança |
|---|---|
| `core/src/orbital/ui/Friends.java` (novo) | Load/save, teto por micro, contagem online, match de nomes — helpers puros testáveis. Arquivo `friends.txt`, merge com tombstones e payload da nuvem (§3.1) |
| `android/src/orbital/android/PlayGamesFriendsSave.java` | Snapshot `orbital-friends` no Play Games Saved Games (leitura no login, envio no pause quando editada, conflito resolvido por merge) |
| `tests/.../FriendsPersistenceTest.java` | Merge (união, tombstone, favorito, idempotência, entrada corrompida, tetos) e round-trip do arquivo local |
| `core/src/orbital/ui/fragments/HudFragment.java` | Widget (botão + painel recolhível) nos layouts clássico e compacto; rebuild por assinatura (lista+online+vagas) |
| `core/assets/bundles/bundle*.properties` | Textos (en/pt_BR/pt_PT) |
| `tests/.../TestNewFeaturesModeTest.java` | Helpers puros: teto, match online, contagem |

## 4.1 Revisão de 14/dez/2026 (HUD, emojis e presença)

Substitui o que as seções acima dizem nos pontos abaixo.

- **Rótulo do botão** — Sem conexão, aparece `Amigos · sem conexão`. Com conexão, a lista vazia mostra `Amigos` e a lista preenchida mostra `Amigos: <n> online`.
- **Vagas** — Com a lista cheia, o painel indica o nível necessário para adicionar o próximo amigo. Ao atingir 200 amigos, mostra o limite máximo.
- **Presença**: `Friends.connectedNames()` não inclui o jogador local. Amigo **com PUID vinculado** só conta como online pelo PUID no lobby EOS atual; o casamento por nome vale apenas para amigo ainda sem PUID (nome não é identidade).
- **Remover**: o ✕ pede confirmação (`ui.showConfirm`) e fica afastado da estrela.
- **Painel**: largura fixa limitada à tela; lista de amigos e conversa em `ScrollPane` com altura máxima relativa à tela. A conversa mostra todo o histórico guardado (50 mensagens por amigo) e abre no fim. Ao ler mensagens anteriores, você mantém sua posição. Volte ao fim para acompanhar as novas mensagens automaticamente. Em telas estreitas (ou Android) Voz/Mudo/Exportar vão para uma segunda linha.
- **Sem congelar ao digitar**: a área de mensagens é uma tabela própria, atualizada por assinatura (`refreshFriendsMessages`) mesmo com um campo de texto em foco; só a reconstrução do painel inteiro espera o foco sair, e o rascunho digitado sobrevive a ela. Responder e reagir não reconstroem o painel.
- **Mensagens**: tocar numa mensagem mostra Responder + reações só nela (antes cada linha reservava a altura dos botões invisíveis).
- **Emojis**: o manifesto do atlas é lido por `EmojiAtlas.parseManifest` (puro, testado em `EmojiAtlasManifestTest`); as regiões usam o construtor em pixels e filtro linear. Sem figura no atlas, o emoji cai para o shortcode (`Friends.emojiFallback`) em textos, selos e botões de reação. O campo de chat aceita emojis (`setOnlyFontChars(false)`), tem um seletor em grade com rolagem própria (`ChatEmojiPicker`) e uma prévia do que está sendo digitado (a fonte bitmap desenha emoji como espaço em branco dentro do campo).
- **Voz**: o botão é habilitado/desabilitado a cada frame, fica vermelho com "Gravando" enquanto `VoiceChat.capturing()`, a captura é encerrada se o painel for reconstruído ou fechado, e uma linha curta explica quando está desabilitado (sem EOS ID vinculado / sem captura no aparelho). O topo do painel mostra "<amigo> falando" enquanto chegam quadros de voz.
- **Sem EOS**: quando `EosBridge` não está disponível o painel mostra "Chat online indisponível neste aparelho" e o aviso de mensagem guardada deixa de prometer entrega.

## 5. Fora de escopo (decidido)
- Sem rede nova: o status vem da lista de jogadores que o cliente já conhece; nada é enviado a ninguém.
- Sem Steam friends API: a lista é manual, por nome digitado.
- O botão não substitui a lista de jogadores (Admins/banir continuam no fragmento de jogadores existente).
