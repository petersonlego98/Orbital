# Escaneamento Espacial — Micro-Processador + Monitor Lógico

Spec fechada (pedido do Peterson, 13/dez/2026). Este documento é a fonte da verdade da feature:
tudo que foi pedido está aqui, mapeado pra implementação. Nada de detalhe se perde entre sessões.

## 1. O pedido, item a item

| # | Pedido | Como foi fechado |
|---|---|---|
| 1 | Micro-processador mantém o **mesmo menu** (o de lógica atual), com **tema Matrix verde** | O botão novo entra no `buildConfiguration` do micro-processador, ao lado do lápis do editor de lógica. O diálogo de escaneamento nasce com tema verde Matrix (preto + verde neon, fonte outline). O editor de lógica em si **não** é re-tematizado — o isolamento é proposital: o funcionamento real do processador (código/executor) fica isolado, intocado |
| 2 | Botão escrito **"ESCANEAR ÁREA ESPACIAL"** | Botão principal do diálogo, com esse texto |
| 3 | Ao clicar, aparece um **modelo do planeta atual desenhado só com riscos** | Wireframe desenhado por código no diálogo: círculo, elipses de latitude/longitude, arco do terminador (dia/noite), pontos dos setores — só linhas, nada de sprite preenchido |
| 4 | **Tempo de carregamento de 30 minutos** | Contagem em tempo real (relógio), persiste em save; fechar o diálogo não pausa |
| 5 | Ao terminar, revela **um setor** e o **nome de outro jogador online aleatório, de preferência o primeiro a se conectar** | **Dados reais (pedido de 15/dez/2026, "ainda não funciona real")**: o setor é um dos 6 setores **não capturados mais próximos** onde dá para pousar (mesmas regras do mapa do planeta; se o mapa não libera nenhum, como em Quatia no modo solo, os não capturados mais próximos, marcados como "não é possível pousar"); cada novo escaneamento passa para o próximo (`scanCount`). O resultado mostra nome/número, distância em setores, recursos (minérios e líquidos: os registrados se o setor já foi visitado; nos setores procedurais de Quatia, gerados fora do mundo com o próprio gerador do setor; senão "desconhecidos"), ameaça, base inimiga, hordas (ou "desconhecidas") e se dá para pousar, com botão **VER NO MAPA**. Jogador = primeiro conectado que não é você; se ele saiu, aparece "(desconectado)". Sem ninguém online: "nenhum outro jogador online" (nunca um nome inventado). Sem setor válido: avisa que nenhum foi encontrado |
| 6 | Enquanto carrega: **"ESPERANDO RECEBIMENTO DE SINAL — quer esperar ou enviar sinal?"** | Mensagem + dois botões: **ESPERAR** (segue os 30min) e **ENVIAR SINAL** (rajada: conclusão em 60s a partir do clique) |
| 7 | Pra funcionar, precisa **construir o micro-processador E o monitor lógico** | Pré-requisito checado na abertura do diálogo: micro-processador (o próprio bloco) + qualquer `logic-display`/`large-logic-display` do mesmo time construído e válido |
| 8 | O mesmo menu aparece **simplificado no monitor lógico** | Monitor (diálogo de configuração dele) mostra resumo: estado, % e, ao concluir, setor+jogador. Na tela do mundo, o display desenha moldura verde + barra de progresso do escaneamento enquanto ativo |
| 9 | Na tela do jogador, aparece com **toda a qualidade** | Diálogo completo (item 3) aberto pelo botão do micro-processador |
| 10 | **Se fechar o monitor/diálogo, continua ligado** | O estado vive no build do micro-processador (não no diálogo): tempo continua correndo com o diálogo fechado, persiste no save, e o progresso/simplificado segue visível no monitor |

## 2. Máquina de estados (por micro-processador)

```
OCIOSO ──[ESCANEAR]──> ESCANEANDO ──[tempo completa]──> REVELADO
                        │  ▲                              │
                        │  └──[ENVIAR SINAL] acelera p/ 60s
                        └──[CANCELAR]──> OCIOSO
REVELADO ──[ESCANEAR NOVAMENTE]──> ESCANEANDO (novo alvo)
```

- **OCIOSO**: sem `scanStartMillis`. Botão ESCANEAR habilitado só com os dois pré-requisitos.
- **ESCANEANDO**: `scanStartMillis > 0`, alvo ainda não sorteado. Progresso = `(agora − início) / 30min`, clamp 0..1. Com envio de sinal: o restante vira `min(restante, 60s a partir do clique)` via `scanBoostMillis`.
- **REVELADO**: no instante em que o progresso atinge 100% (checado no tick do bloco, então conclui com o diálogo fechado e logo depois de recarregar o save), escolhe e **grava** o alvo: `scanTargetSectorId` (próximo setor da lista de mais próximos não capturados, ou `-2` se não houver nenhum) e `scanTargetPlayer` (primeiro conectado ≠ você; `""` se nenhum). Os dados do setor são lidos ao exibir (`SpaceScan.report`), então ficam atualizados. Fica revelado até novo escaneamento.
- Iniciar e enviar sinal passam por `configure(Boolean)` do bloco (true = escanear, false = sinal), então o servidor também registra. Sem monitor lógico, o botão explica o que falta em vez de não fazer nada.

## 3. Persistência

- Campos novos no `LogicBuild`: `scanStartMillis`, `scanBoostMillis`, `scanTargetSectorId`, `scanTargetPlayer`.
- `write()`/`read()` versionados: `version()` 5 → **6**, campos gravados **no fim** do `write` (depois do accumulator) e lidos só se `revision >= 6` — saves antigos (rev ≤ 5) carregam com scan zerado, sem quebrar.
- Revisão **7**: `scanCount` (escaneamentos concluídos) no fim; saves rev 6 carregam com 0.
- Tempo é **relógio real** (`System.currentTimeMillis()`), como o relógio de expedição: fechar o jogo conta a favor. Relógio andando pra trás (usuário mexeu) é clampado em 0.

## 4. Jogador-alvo (multiplayer)

- Lista: `Groups.player` (ordem de conexão). Alvo = **primeiro conectado que não é o jogador local** — é o "primeiro que se conectar" do pedido; o "aleatório" é o sorteio do setor e o momento da revelação.
- Single-player / ninguém mais online: setor revelado + texto de nenhum sinal. Sem jogador-alvo inventado.
- O escaneamento **não** muda nada de rede: não teleporta ninguém, não notifica o alvo. É só leitura da lista local de jogadores.

## 5. UI

### Diálogo completo (tela do jogador)
- Tema Matrix: fundo preto, painéis verde-escuros, texto verde neon (`#00ff41`), molduras finas verdes, fonte outline.
- Planeta em riscos no topo: círculo + grade (elipses verticais/horizontais achatadas) + arco do terminador + pontos dos setores do planeta atual; durante o scan, uma **linha de varredura** gira conforme o progresso; tremidinha de "rascunho" (traço duplo deslocado) dá o ar de desenho à mão.
- Textos: título `ESCANEAMENTO ESPACIAL`, checklist de pré-requisitos (micro-processador ✓ / monitor lógico ✓ ou ✗), botão principal, e durante o scan a mensagem exata do pedido + botões **ESPERAR** / **ENVIAR SINAL**, barra de progresso e tempo restante (mm:ss).
- Na revelação: setor e jogador em destaque grande, botão **ESCANEAR NOVAMENTE**.

### Monitor lógico (simplificado)
- **O que o monitor mostra primeiro é o status online** (decisão posterior do Peterson): com outros jogadores conectados, `ONLINE <n>` em verde; sozinho, `OFFLINE` em azul.
- No diálogo de configuração do display: status online em destaque + linha de estado do scan (`Escaneando… 43%` / `Sinal recebido: setor X — JogadorY` / `Nenhum escaneamento ativo`).
- No mundo: sobre a tela do display, moldura na cor do status (verde/azul), texto do status desenhado na tela e a barra de progresso do scan embaixo enquanto houver escaneamento ativo no time.

## 6. Arquivos da implementação

| Arquivo | Mudança |
|---|---|
| `core/src/orbital/world/blocks/logic/LogicBlock.java` | Campos de scan no `LogicBuild`, `version()` 6 + write/read, helpers puros (progresso/boost/alvo) testáveis, botão no `buildConfiguration` (só `micro-processor`) |
| `core/src/orbital/ui/dialogs/SpaceScanDialog.java` (novo) | Diálogo Matrix completo + planeta em riscos |
| `core/src/orbital/world/blocks/logic/LogicDisplay.java` | Resumo no `buildConfiguration` + moldura/barra no `draw()` |
| `core/assets/bundles/bundle*.properties` | Textos (en/pt_BR/pt_PT) |
| `tests/.../ApplicationTests.java` ou teste dedicado | Helpers puros: progresso, boost de 60s, escolha do primeiro conectado |

## 7. Fora de escopo (decidido)
- Nada de rede nova: nenhum pacote/sync extra (o estado já viaja no save do bloco; em MP, cada cliente vê o seu micro-processador).
- O editor de lógica (código) continua intacto — scan não lê nem escreve código do usuário.
- Hiper-processador e processador normal: sem escaneamento (o recurso é do **micro**-processador, como pedido).
