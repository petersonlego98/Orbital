# Battle Royale 8x8 multiplayer

O modo Battle Royale usa o mapa 8x8 e aceita **1 a 8 participantes**: cada número escolhido é um participante (`squadSize = 1`), não um time fixo, e as vagas vazias podem ser preenchidas por IAs (`fillWithBots`). Há dois caminhos online: o servidor dedicado (`host-br`), que usa a pilha ArcNet já existente (conexão, mundo e autoridade de input) sem relay Cloudflare, e a partida hospedada pelo menu com lobby EOS sobre P2P/relay.

## Subir o servidor

No PC que vai hospedar:

```bash
# com as flags autoritativas (recomendado)
java -Dorbital.authoritative=1 -Dorbital.eventlog=1 -jar server.jar
```

No console do servidor:

```
host-br
```

O comando `host-br` carrega o mapa Battle Royale com grade de 8 bolsos (512×512 na partida de 8), **8 regiões de spawn e 8 times por padrão**, sem núcleos, aplica regras sem IA e mantém a partida **pausada até todas as vagas serem ocupadas** (8 nesse comando). O 9º jogador é recusado. Na partida hospedada pelo menu, a contagem vem do pré-setup (1–8) e a espera é por essa contagem; o modo com bots não usa lobby e preenche as vagas com IAs.

O tamanho do setor acompanha a quantidade de jogadores (`game/BattleRoyaleMode.java`, `mapWidth()`/`mapHeight()`): cada bolso mantém 128×256 tiles, e o mapa é montado como `colunas × linhas` desses bolsos. Assim, 1 jogador carrega 128×256 tiles, 2 carregam 256×256, 4 carregam 256×512 e 8 continuam em 512×512. No início da partida, o servidor registra no log o número de participantes, a largura/altura em tiles e a divisão de bolsos (`[battle-royale] @ players, @x@ tile sector (@x@ pockets)`).

## Entrar na partida

No `host-br`, cada jogador usa **Juntar-se ao Jogo** no menu e informa o IP do servidor; no caminho do lobby EOS, entra pelo ID do lobby e conecta em `eos:<puid>` do dono, sem IP. O slot é atribuído pela ordem de conexão (um dos oito: `sharded`, `crux`, `malis`, `green`, `blue`, `neoplastic`, `Team 7`, `Team 8` — em uma partida de N jogadores, apenas os N primeiros são usados). Reconectar com o mesmo UUID devolve o mesmo slot.

## Regras

- `canGameOver = false` → a vitória padrão por núcleos é desligada; `BattleRoyaleMode` decide o vencedor: **último time com unidades vivas**.
- `pvp = true` → nenhum time é tratado como IA pelo motor.
- `rtsAi = false` e `infiniteResources = false` para os times da partida sem bots (no modo com bots, os times de IA recebem recursos infinitos).
- O mapa é gerado no servidor e enviado aos clientes; todos jogam o mesmo terreno (seed fixa `20261120`).

## Diferença do modo local

O botão do menu **Battle Royale 8x8** agora abre o `BattleRoyalePreSetupDialog`: escolhe-se de 1 a 8 participantes e, em seguida, **preencher vagas com bots** (partida local, sem lobby), **esperar jogadores reais** (cria lobby EOS e hospeda a partida com `BattleRoyaleMode.startHostedMatch`) ou **entrar com ID do lobby**. O comando `host-br` continua disponível no servidor dedicado para a variante ArcNet de 8 jogadores.
