# Triagem de TODOs — Dezembro de 2026

**Data:** 2026-12-12 · **Escopo:** `core/src` · **Método:** inventário completo
(344 linhas com `TODO` em 160 arquivos) + leitura do contexto dos candidatos a
bug. Nenhum código foi alterado por esta triagem — é fila de decisão, não
changelog. Complementa o achado F12 de `docs/RELATORIO_AUDITORIA_REFATORACAO_2026-12.md`.

Concentração dos 344: `ErekirPlanetGenerator.java` (21), `ControlPathfinder.java`
(20), `Blocks.java` (14), `BuildingComp.java` (14), `RtsAI.java` (9),
`ErekirTechTree.java` (9), `InputHandler.java` (9), `UnitType.java` (8),
`PlanetDialog.java` (8). Os ~294 restantes são, em sua maioria, pedidos de
melhoria/futura funcionalidade — não foram listados um a um aqui; o que segue
são os 50 que mencionam bug, crash, thread, lentidão extrema ou gambiarra,
reclassificados à mão em 4 tiers.

---

## Tier 1 — Bug concreto ou crash plausível (tratar primeiro)

| # | Onde | Caso concreto | Ação sugerida |
|---|------|---------------|---------------|
| T1 | `ai/ControlPathfinder.java:440` | A checagem `clusterIndex >= dim2.length` está **comentada fora** com a dúvida "how can index out of bounds happen?" — se acontecer, `dim2[clusterIndex]` (linha 443) explode | Issue + teste que force índice inválido; decidir se restaura a guarda |
| T2 | `ai/ControlPathfinder.java:929` | `curWeights` nulo tratado com `continue` silencioso e comentário "serious problem!" — ninguém sabe por que a fronteira alcança cluster sem pesos | Issue: reproduzir com log quando ocorrer antes do `continue` |
| T3 | `ai/ControlPathfinder.java:462,850,1050` | Clusters nulos "for thread visibility reasons?", cluster index inválido "(TODO: how?)", nó não encontrado em "invalid state??" — família da mesma dúvida de T1/T2 | Mesma issue de T1/T2 (pathfinding); o lock do F2 cobriu os mapas `fields`, **não** o array `clusters` |
| T4 | `entities/comp/BuildingComp.java:1025` | Reação entre líquidos usa `liquids.current()` — errado para blocos multi-líquido e causa reações indesejadas (ex.: hidrogênio + slag em pump), marcado `!IMPORTANT!` | Issue + teste de pump com dois líquidos reativos |
| T5 | `entities/units/AIController.java:160` | "this may be buggy, figure out if it's the cause of the issue" — suspeito conhecido, causa não confirmada | Issue: confirmar/refutar com cenário reproduzível |
| T6 | `logic/LExecutor.java:1383`, `logic/QueryType.java:6`, `logic/LStatements.java:33` | Query de balas (`bullet`) desativada por referência obsoleta do pooling — processors não enxergam balas vivas | Issue de design: reconectar ou remover o tipo da query |
| T7 | `world/Tile.java:174` | `drawx()/drawy()` "misleading and buggy for non-center tiles" — quem chama em tile não-central desenha no lugar errado | Auditar chamadores; corrigir ou renomear/deprecar |
| T8 | `world/blocks/environment/Floor.java:324` | "currently broken for dynamically edited floor tiles" | Issue: reproduzir com editor de mapa trocando piso em tempo de execução |
| T9 | `world/blocks/payloads/PayloadLoader.java:188`, `PayloadUnloader.java:88` | "potential crash here" / "tile is null may crash" | Issue: guardar nulo ou reproduzir o crash |
| T10 | `editor/MapProcessorsDialog.java:94` | Bug nomeado: renomear dentro do diálogo não reflete na lista | Correção pequena e isolada |
| T11 | `game/Objectives.java:28` | "broken for multi tech nodes" | Issue: cenário com objetivo multi-nó |
| T12 | `service/GameService.java:494` | Conquista `survive10WavesNoBlocks` com exceção permanente para o setor 263 ("uniquely broken") — gambiarra assumida | Decidir: corrigir o setor 263 ou manter a exceção documentada |
| T13 | `type/CellLiquid.java:75` | "looks somewhat buggy when outputs are occurring" (células de líquido) | Issue: reproduzir visualmente/comportamentalmente |
| T14 | `graphics/g3d/MeshBuilder.java:87` | "NOT thread safe, but in practice it should never cause a problem" — suposição não verificada | Confirmar chamadores/threads ou sincronizar |
| T15 | `world/blocks/liquid/LiquidJunction.java:8` | "should leak!" — junção não vaza líquido como deveria (comportamento faltando) | Decidir se vazar é o comportamento desejado e implementar |
| T16 | `world/blocks/power/PowerGraph.java:193` | "TODO how would it even be null" — checagem de nulo que o autor não entende | Entender e remover a checagem ou documentar o invariante |
| T17 | `ai/ControlPathfinder.java:1277` (ver Tier 2) | — | — |

## Tier 2 — Performance nomeada como extrema

| # | Onde | Caso concreto | Ação sugerida |
|---|------|---------------|---------------|
| P1 | `ai/ControlPathfinder.java:1277` | "raycast spam = extremely slow" + integração de flowfield em loop na thread principal (`getPathResult`) | Medir (profiler) antes de otimizar |
| P2 | `ai/RtsAI.java:328` | "extremely slow especially with many squads" | Medir com N squads; otimizar o caminho quente |
| P3 | `editor/data/MapAssetsDialog.java:216` | "packs twice (bad)" — exportação de assets roda 2× | Eliminar a segunda passada |
| P4 | `ui/CoreItemsDisplay.java:45` | "leaks garbage" (alocação por frame/update) | Reusar o objeto alocado |
| P5 | `graphics/ParticleRenderer.java:45` | Buffer `addBuffer` dimensionado maior que o necessário ("should be smaller than data") | Dimensionar pelo limite real de partículas/frame |

## Tier 3 — Gambiarra/design consciente (funciona, mas frágil)

| # | Onde | Nota |
|---|------|------|
| G1 | `entities/comp/BuildingComp.java:491` | Lógica de rotação de líquidos marcada "hacky" |
| G2 | `world/blocks/liquid/ArmoredConduit.java:24` | Checagem de proximidade "super hacky solution" (conduíte-através-de-junção) |
| G3 | `type/UnitType.java:1700` | `Draw.scl(scl)` é "hack for neoplasm turrets" |
| G4 | `ui/builder/UiDslParser.java:53` | "hack: everything before the row ordinal is a node type" |
| G5 | `mod/ContentParser.java:279` | "this is kinda bad" (sem detalhe — reler o trecho antes de agir) |
| G6 | `core/NetServer.java:925` | "this is terrible" (sem detalhe — reler antes de agir) |
| G7 | `core/Control.java:210` | "sounds pretty bad due to conflict" (sem detalhe) |
| G8 | `world/Block.java:1320` | Exigir dependência de líquido é má ideia de design (bombear só quando precisa) — decisão de balanceamento, não bug |
| G9 | `graphics/g3d/PlanetRenderer.java:74` | `cam.up.set(...)` comentado como "broken" — câmera do planeta com up quebrado/desativado |

## Tier 4 — Cosmético, vago ou morto (apagar o comentário ou o código junto)

| # | Onde | Nota |
|---|------|------|
| C1 | `ui/fragments/HudFragment.java` (agora em `buildClassicIndicators`) | `//TODO DEBUG: rate table` + bloco `if(false)` inteiro — debug desligado morando no HUD; candidato a remoção (decisão separada, não feita na extração do F5) |
| C2 | `ai/Pathfinder.java:473` | "TODO wrong docs" — corrigir ou apagar a doc |
| C3 | `ui/Styles.java:30` | Nomes de estilos "inconsistent and not descriptive" — cosmético |
| C4 | `maps/planet/ErekirPlanetGenerator.java:176,194` | `//TODO bad` / "may overwrite floor…look bad" — vagos demais para agir; pedem decisão do autor ou deleção |
| C5 | `graphics/g3d/PlanetRenderer.java:112`, `world/blocks/payloads/PayloadDeconstructor.java:86`, `world/blocks/production/GenericCrafter.java:258` | "will look bad" / "looks really bad" / "may look bad, revert if so" — gosto visual, não bug |
| C6 | `ui/builder/UiTreeBuilder.java:331` | "icons are a fallback (TODO: bad idea?)" — dúvida antiga de design |
| C7 | `core/Control.java:55` | "not sure where else to put this" (campo `lastDamagedCore`) — organização, não bug |

---

## O que fazer com esta lista

1. **Tier 1 → issues** (T1–T3 numa issue só de pathfinding; T4 é o mais
   importante dos demais). Cada uma com cenário reproduzível antes de mexer.
2. **Tier 2 → medir antes de otimizar** (P1/P2 precisam de número; P3/P4/P5 são
   correções pequenas e seguras).
3. **Tier 3 → só ao tocar no arquivo**: cada gambiarra já está marcada no lugar
   certo; reescrever sem necessidade é risco sem ganho.
4. **Tier 4 → apagar** o comentário (ou o bloco `if(false)` de C1, com a
   verificação de compilação de sempre) na próxima vez que o arquivo for tocado.

Os ~294 TODOs restantes (melhorias futuras) ficam como estão: estão no lugar,
custam só leitura, e viram issue quando a feature for pedida de verdade.
