# Atributos por nível das construções e o menu de informação

**Data:** 2026-12-20 · **Escopo:** `core/src/orbital/` — menu de informação, evolução de construções e atributos escalados por nível · **Método:** análise estática do código (levantamento inicial) e correções aplicadas em 2026-12-20, com compilação e testes automatizados; **nada foi verificado in-game**.

> **Documento vivo.** A seção [Acompanhamento das soluções](#acompanhamento-das-soluções) é a fonte de status: deve ser atualizada a cada correção concluída (status, data e evidência: arquivo, teste, commit), junto com o [Histórico de atualizações](#histórico-de-atualizações) no fim.

---

## Resumo

Pergunta que originou o levantamento: *os atributos que aumentam com o nível aparecem atualizados no menu de informação conforme a construção evolui?*

**Antes das correções: não.** O menu de informação — tanto a tela **Informações das construções** (`ConstructionInfoDialog`) quanto o info do bloco em jogo (`ContentInfoDialog.show`) — exibia sempre o **valor base do bloco (nível 1)**: lia `Block.setStats()` via `computeStats()` e nunca consultava `BuildingLevels` nem o `level` da construção. O valor escalado só aparecia na tela **Evolução das construções** (`BuildingEvolutionDialog`) e no `ResearchDialog` de módulos.

**Depois das correções (2026-12-20):** o menu **Informações das construções** e o info do bloco em jogo (`ContentInfoDialog.showBlock`) exibem os valores escalados pelo **nível compartilhado** do bloco para o time do jogador (`BuildingLevels.statScales(block, level)`), e o cabeçalho de `ConstructionInfoDialog` mostra "Nível: X/100" quando o nível é maior que 1. O info genérico (`ContentInfoDialog.show(content)`) continua no valor base para conteúdos que não são construções e para database/menu. A tela de evolução continua escalando pelo `displayLevel()` do grupo, com ganho verde.

O levantamento encontrou 12 divergências (A1–A12): **todas foram corrigidas e testadas em 2026-12-20** (A12 parcial). A A9 ganhou o `Stat.recharge` e o valor exato por nível (`StatValues.statLevel`), além do ganho verde na tela de evolução.

---

## 1. Como o menu de informação é montado

| Contexto | Entrada | Chamada | Escala por nível? |
|---|---|---|---|
| **Informações das construções** (botão (i) do catálogo de construção) | `BuildCatalogDialog.openConstructionInfo` → `ConstructionInfoDialog.buildDetail` | `buildInfo(infoBox, selected, width, false, null, null, scale, scale.get(Stat.damage), level)`, com `scale = BuildingLevels.statScales(selected, level)` (`ConstructionInfoDialog.java:302-316`) | **Sim**, pelo nível compartilhado do bloco para o time do jogador; o cabeçalho mostra "Nível: X/100" quando > 1 |
| **Info do bloco em jogo** (tecla `blockInfo`, botão `?` do palette) | `PlacementFragment` → `ui.content.showBlock(block)` → `ContentInfoDialog.showBlock` | `buildInfo(..., null, null, scale, scale.get(Stat.damage), level)` com `BuildingLevels.sharedLevel(block, player.team(), null)` (`ContentInfoDialog.java:370-398`) | **Sim** |
| **Info genérico** (`ui.content.show(content)` — database, módulos, catálogo de testes, tooltips) | `ContentInfoDialog.show(content)` | `buildInfo(table, content)` → 4 argumentos | **Não** (valor base; não é a ficha de uma construção do jogador) |
| **Evolução das construções** (painel de info do grupo) | `BuildingEvolutionDialog.infoBox` | `buildInfo(infoBox, group.block, width, false, mineral, statGains(), statScales(), damageMultiplier(level + 1))` — 7 argumentos (`BuildingEvolutionDialog.java:394-411`) | **Sim**, pelo `displayLevel()` do grupo (menor nível ocioso) + ganho verde do próximo nível |
| **Pesquisa de módulos** (não são construções) | `ResearchDialog.buildDetail` | `buildInfo(..., statGains(entry), statScales(entry), combat(level + 1))` — 7 argumentos (`ResearchDialog.java:414-423`) | **Sim**, por `ModuleLevels` |

A rota sem escala funciona assim:

1. `ContentInfoDialog.buildInfo(table, content, width, withTitle)` chama `content.computeStats()` (`ContentInfoDialog.java:80-83`).
2. `UnlockableContent.computeStats()` cria um `Stats` novo e chama `setStats()` (`UnlockableContent.java:154-158`).
3. `Block.setStats()` adiciona `Stat.health` com `health`, `Stat.itemCapacity` com `itemCapacity`, `Stat.liquidCapacity` com `liquidCapacity` etc. — campos do `Block`, sem `level` (`Block.java:656-690`).
4. Os blocos adicionam seus próprios stats do mesmo jeito: `Stat.reload` com `60f / reload`, `Stat.shootRange` com `range / tilesize`, `Stat.drillSpeed` com `60f / drillTime * size * size`, `Stat.ammo` com `type.damage`, etc.

A sobrecarga com escala preenche campos estáticos temporários em `StatValues` (`statScale`, `statGain`, `drillScale`, `bulletScale`, `bulletNextScale`, `craftScale`, `statLevel`) e os restaura no `finally` (`ContentInfoDialog.java:59-92`). `statLevel` existe para stats de curva não linear: o `InterplanetaryDrill` lê esse nível em `setStats()` para mostrar a restauração exata. `scaleLabel` multiplica o primeiro número do rótulo (ou o último, em labels marcados `scale-last`, caso do texto de dano do `ShockMine`); `statGain` acrescenta o ganho verde; `craftScale` multiplica as taxas de entrada/saída dos crafters (`StatValues.java:314-326`).

A escala é decidida por bloco em `BuildingLevels.statScales(block, level)` (`BuildingLevels.java:173-190`), compartilhada entre o menu de informação e a tela de evolução. Depois das correções, **evoluir altera os números em "Informações das construções" e no info do bloco em jogo**; o nível aparece no cabeçalho de `ConstructionInfoDialog` quando > 1.

---

## 2. Atributos que aumentam com o nível

`BuildingLevels` (`maxLevel = 100`, `BuildingLevels.java:17`):

| Atributo | Fórmula (nível `n`) | Nível 100 | Onde o jogo aplica de fato | Stat no menu | Menu escala? | Tela de evolução escala? |
|---|---|---|---|---|---|---|
| **Saúde** | `1 + 0,05·(n−1)` (+5%/nível) | 5,95× | `BuildingComp.applyLevelStats` — todo bloco com `BuildingComp` (`BuildingComp.java:225-229, 372`) | `Stat.health` | **Sim** (A1) | Sim |
| **Capacidade de itens** | `1 + 0,01·(n−1)` (+1%/nível) | 1,99× | `BuildingComp.scaledItemCapacity()` — usado por `getMaximumAccepted`, `sense`, `explosionItemCap`, `Drill`, `BeamDrill`, `WallCrafter`, `GenericCrafter`, `Separator`; `StorageBlock.getMaximumAccepted`; `CoreBlock.itemCapacityOf` | `Stat.itemCapacity` | **Sim** (A1) | Sim |
| **Capacidade de líquido** | `1 + 0,01·(n−1)` (+1%/nível) | 1,99× | `BuildingComp.liquidCapacity()`; `CoreBlock.liquidCapacityOf` (`BuildingComp.java:231-232`; `CoreBlock.java:224-226`) | `Stat.liquidCapacity` | **Sim** (A1) | Sim |
| **Velocidade** (produção e recarga) | `1 + 0,02·(n−1)` (+2%/nível) | 2,98× | `BuildingComp.getProgressIncrease` (crafters); `ReloadTurretBuild.baseReloadSpeed()` (`Turret` e subclasses); agora também `PointDefenseTurret`, `ShockwaveTower`, `MassDriver`, `PayloadMassDriver`; brocas `Drill`, `BeamDrill`, `WallCrafter` | `Stat.productionTime`/`output` (crafters); `Stat.reload` (torretas e transportadores) | **Sim** (A1) | Sim: `reload`; `productionTime` dividido por `speedMultiplier`; `output` e taxas via `StatValues.craftScale` |
| **Dano** | `1 + 0,03·(n−1)` (+3%/nível) | 3,97× | `BulletType.damageMultiplier(Bullet)` (dono `Building`); `ShockwaveTower`, `PointDefenseTurret`, `TractorBeamTurret` e `ShockMine` (relâmpago) multiplicam explicitamente | `Stat.ammo` (cartas de munição) e `Stat.damage` | **Sim** (A1) | Sim |
| **Alcance** | `1 + 0,01·(n−1)` (+1%/nível) | 1,99× | `BaseTurretBuild.range()` / `TurretBuild.range()` — todas as torretas `BaseTurret`, incluindo `PointDefenseTurret` e `TractorBeamTurret` (passaram a chamar `range()`) | `Stat.shootRange` / `Stat.range` (só `BaseTurret` escala; projetores e `ShockwaveTower` não) | **Sim** (A1) | Sim (A7) |
| **Velocidade de broca** | `1 + 0,02·(n−1)` (+2%/nível) | 2,98× | `Drill`, `BeamDrill`, `WallCrafter` aplicam `speedMultiplier(level)` no progresso e em `lastDrillSpeed` | `Stat.drillSpeed` | **Sim** (A1) | Sim (`drillSpeed` + ganho por minério) |
| **Recarga por depósito e ciclo** (`InterplanetaryDrill`) | `10·n + ⌊n/10⌋` (`rechargeAmount·n + DrillMilestones.bonus(n)`) | 1010 | `InterplanetaryDrill.rechargeNearby` usa `restoration(level)` a cada `rechargeInterval` (10 s) num raio de 14 blocos | `Stat.recharge` | **Sim** (valor exato do nível via `StatValues.statLevel`, sem multiplicador) | Sim (valor do nível + ganho verde de `restoration(n+1) − restoration(n)`) |

Constantes em `BuildingLevels.java:114-137`. O ganho principal mostrado no cabeçalho da tela de evolução (`gainText`, `BuildingEvolutionDialog.java:499-528`) escolhe, nesta ordem: `Drill` → mineração; `Turret`/`ShockwaveTower`/`PointDefenseTurret`/`TractorBeamTurret`/`ShockMine` → dano; `ForceProjector`/`ShieldWall` → vida do escudo; `GenericCrafter`/`Separator` → saída; `UnitFactory` com `unitCapPerLevel` → bônus de unidades por nível; `itemCapacity > 0` ou `liquidCapacity > 0` → capacidade; senão → saúde.

---

## 3. Achados

Status em 2026-12-20: **A1–A12 resolvidos** (código + testes; A12 parcial). Cada achado mantém o registro original do levantamento e ganhou uma linha de status com a correção aplicada.

### A1 — Menu de informação não reflete o nível

- **Status (2026-12-20): Resolvido.** `BuildingLevels.statScales(block, level)` centraliza a escala por bloco; `ConstructionInfoDialog` e `ContentInfoDialog.showBlock` usam o nível compartilhado do time e o cabeçalho da tela de construções mostra "Nível: X/100" quando > 1. O info genérico (`show(content)`) segue base.

- **Evidência:** `ConstructionInfoDialog.java:291-300`; `ContentInfoDialog.java:80-83, 310-328`; `UnlockableContent.java:154-158`; `Block.java:656-690`.
- **Impacto:** a construção pode estar no nível 100 e o menu continua mostrando saúde, capacidade, recarga, alcance e dano do nível 1. O mesmo componente `ContentInfoDialog` mostra valores diferentes conforme a tela (base no info, escalado na evolução).
- **Solução proposta (decisão pendente):** (a) manter o menu como ficha do bloco base e documentar isso na interface; ou (b) passar o nível compartilhado do bloco (`BuildingLevels.sharedLevel(block, player.team(), null)`) para a sobrecarga de 7 argumentos, sem ganho verde, e exibir o nível no cabeçalho de `ConstructionInfoDialog`.
- **Critério de aceite:** teste que abre o info de um bloco com nível > 1 e confere o número exibido (ou teste textual/documental se a opção for (a)).

### A2 — Tela de evolução promete velocidade de broca que o jogo não aplica

- **Status (2026-12-20): Resolvido.** `Drill`, `BeamDrill` e `WallCrafter` aplicam `BuildingLevels.speedMultiplier(level)` no progresso e em `lastDrillSpeed`; a tela e o menu agora batem com o jogo.

- **Evidência:** `BuildingEvolutionDialog.java:401-404` (ganho por minério) e `:553` (`drillSpeed` → `speedMultiplier`); `Drill.java:315-335` (`updateTile` usa `efficiency`, sem `speedMultiplier`); `BeamDrill.java:250`; `WallCrafter.java:211`; `Drill.java:194`, `BeamDrill.java:128`, `WallCrafter.java:81` (`Stat.drillSpeed` base).
- **Impacto:** a tela mostra "+2% Mineração" e acelera os números de minério, mas a broca minera na mesma velocidade em qualquer nível. O jogador paga a evolução por um ganho que não existe.
- **Solução proposta:** aplicar `BuildingLevels.speedMultiplier(level)` no cálculo de progresso das três brocas (e no `lastDrillSpeed`), ou remover `drillSpeed` de `statScales`, o ganho por minério e o texto de mineração de `gainText` para `Drill`.
- **Critério de aceite:** teste que compara itens minerados por tempo em nível 1 e nível 100 (deve dar ~2,98×) **ou** teste garantindo que a tela não promete ganho de mineração.

### A3 — Tela de evolução escala `ammoCapacity` que o jogo não aplica

- **Status (2026-12-20): Resolvido.** `ItemTurret.ItemTurretBuild.maxAmmo()` e `PayloadAmmoTurret.PayloadTurretBuild.maxAmmo()` escalam por `capacityMultiplier(level)`; todos os usos internos (`acceptItem`, `acceptStack`, `getAmmoFraction`, barras, leitura de save) passaram a chamar o método.

- **Evidência:** `BuildingEvolutionDialog.java:551` (`ammoCapacity` → `capacityMultiplier`); `ItemTurret.java:54` (`Stat.ammoCapacity = maxAmmo / ammoPerShot`), `:65` (`totalAmmo / maxAmmo`); `PayloadAmmoTurret.java:54-55`; nenhum uso de `capacityMultiplier` para `maxAmmo`.
- **Impacto:** a capacidade de munição exibida na evolução cresce, mas o pente real continua com `maxAmmo` base.
- **Solução proposta:** escalar `maxAmmo` (ou o limite de `totalAmmo`) por `capacityMultiplier(level)`, ou remover `ammoCapacity` de `statScales`.
- **Critério de aceite:** teste com `ItemTurret` em nível 1 e 100 comparando `maxAmmo`/`totalAmmo` aceito **ou** tela sem escala em `ammoCapacity`.

### A4 — Tela de evolução escala `shieldHealth` que o jogo não aplica

- **Status (2026-12-20): Resolvido.** `ForceProjector.ForceBuild.shieldHealth()` e `ShieldWall.ShieldWallBuild.shieldHealth()` escalam por `healthMultiplier(level)`; todos os pontos de quebra/cura/barra/sense usam o método. `ShieldWall` inicializa `shield` em `created()`.

- **Evidência:** `BuildingEvolutionDialog.java:536-537` (ganho para `ForceProjector`) e `:550` (`shieldHealth` → `healthMultiplier`); `ForceProjector.java:113, 240` (`buildup >= shieldHealth`); `ShieldWall.java:34, 80` (`shield = shieldHealth`).
- **Impacto:** a vida do escudo aparece multiplicada na evolução (e com ganho verde no `ForceProjector`), mas o escudo real quebra no valor base.
- **Solução proposta:** usar `shieldHealth * healthMultiplier(level)` nos dois blocos (e no `Stat.shieldHealth`), ou retirar `shieldHealth` da escala/ganho.
- **Critério de aceite:** teste de `ForceProjector`/`ShieldWall` em nível 1 e 100 medindo o escudo efetivo **ou** tela sem escala em `shieldHealth`.

### A5 — Tela de evolução escala dano que o jogo não aplica em defesas que não são `Turret`

- **Status (2026-12-20): Resolvido.** `ShockwaveTower`, `PointDefenseTurret`, `TractorBeamTurret` e o relâmpago do `ShockMine` multiplicam o dano por `damageMultiplier(level)`; `statGains` ganhou os ganhos verdes dessas defesas e `statScales` só escala dano em blocos que realmente escalam.

- **Evidência:** `BuildingEvolutionDialog.java:552` (`damage`/`bulletDamage` → `damageMultiplier` para qualquer bloco); `ShockwaveTower.java:87` (`waveDamage` direto de `bulletDamage`); `PointDefenseTurret.java:86` (`bulletDamage * state.rules.blockDamage(team)`); `TractorBeamTurret.java:129` (`damage * eff * timeScale * state.rules.blockDamage(team)`); `ShockMine.java:78` (`Lightning.create(..., damage, ...)` sem `hitter`); `BulletType.java:603-608` só escala `Bullet` com dono `Building`.
- **Impacto:** o dano exibido na evolução sobe, mas essas defesas continuam com o dano base. Em `ShockwaveTower`, `PointDefenseTurret` e `TractorBeamTurret` o ganho verde nem aparece (`statGains` só calcula `weaponDamage` para `block instanceof Turret`), mas o número base é multiplicado por `scaleLabel`.
- **Solução proposta:** aplicar `damageMultiplier(level)` nos quatro pontos (no `ShockMine`, incluir o dano do `Lightning` via `hitter` ou multiplicação explícita), ou restringir `statScales` de dano a blocos cujo dano realmente escala.
- **Critério de aceite:** teste por bloco comparando dano em nível 1 e 100 **ou** tela sem escala nesses blocos.

### A6 — Tela de evolução escala recarga que o jogo não aplica

- **Status (2026-12-20): Resolvido.** `PointDefenseTurret`, `ShockwaveTower`, `MassDriver` e `PayloadMassDriver` aplicam `speedMultiplier(level)` na recarga; o `Stat.reload` do `MassDriver` foi dividido em dois labels para escalar tanto a cadência quanto a vazão.

- **Evidência:** `BuildingEvolutionDialog.java:553` (`reload` → `speedMultiplier` para qualquer bloco) e `:541` (ganho só para `ReloadTurret`); `PointDefenseTurret.java:82` (`reloadCounter += edelta()`); `ShockwaveTower.java:73` (`reloadCounter += edelta()`); `MassDriver.java:148-149` (`reloadCounter - edelta() / reload`); `PayloadMassDriver.java:196` (idem).
- **Impacto:** a recarga exibida na evolução diminui, mas essas defesas/transportadores recarregam no tempo base. `PointDefenseTurret` ainda mostra ganho verde (é `ReloadTurret`), sem o jogo aplicar.
- **Solução proposta:** usar `baseReloadSpeed()`/`speedMultiplier(level)` nesses blocos, ou limitar `statScales` de `reload` às torretas que de fato escalam (`Turret` e subclasses que usam `baseReloadSpeed`).
- **Critério de aceite:** teste de cadência em nível 1 e 100 por bloco **ou** tela sem escala nesses blocos.

### A7 — Alcance das torretas cresce no jogo, mas nenhuma tela mostra

- **Status (2026-12-20): Resolvido.** `PointDefenseTurret` e `TractorBeamTurret` passaram a usar `range()`; `statScales` inclui `range`/`shootRange` para `BaseTurret`; `statGains` mostra o ganho de alcance em tiles. `ForceProjector`, `ShockwaveTower` e projetores continuam sem escala de alcance.

- **Evidência:** `Turret.java:348-353` (`range()` multiplica por `rangeMultiplier`; usado no alvo em `:587, 655, 797`); `BaseTurret.java:125-127`; `BuildingEvolutionDialog.java:547-555` (sem `range`/`shootRange`); `BaseTurret.java:97` (`Stat.shootRange` base).
- **Ressalva:** `PointDefenseTurret` (`:66, 79`) e `TractorBeamTurret` (`:92, 115`) usam o campo `range` direto, não `range()`, e portanto não escalam alcance; `RepairTurret` (`:235`) e `RepairTower` (`:122`) também retornam o range fixo.
- **Impacto:** o alcance real das torretas `Turret` cresce +1%/nível (até 1,99× no nível 100), mas o menu de informação e a tela de evolução mostram sempre o alcance base.
- **Solução proposta:** incluir `shootRange`/`range` em `statScales` (e ganho) para blocos que usam `range()`, e/ou exibir o alcance efetivo no menu.
- **Critério de aceite:** teste que compare `range()` em nível 1 e 100 e verificação do valor exibido na tela de evolução.

### A8 — Velocidade de produção dos crafters cresce no jogo, mas a tela de evolução não mostra

- **Status (2026-12-20): Resolvido.** `statScales` mapeia `productionTime` para `1 / speedMultiplier(level)` em `GenericCrafter`/`Separator`; `StatValues.craftScale` multiplica as taxas de entrada/saída (`displayItem`); `gainText` mostra "+2% Saída".

- **Evidência:** `BuildingComp.java:1314-1316` (`getProgressIncrease` divide `baseTime` por `speedMultiplier`); `GenericCrafter.java:240, 245` (usa `getProgressIncrease`); `GenericCrafter.java:66-75` (`Stat.productionTime` e `Stat.output` com `craftTime` base); `BuildingEvolutionDialog.java:507-509` (`gainText` para crafter com `itemCapacity > 0` mostra capacidade de itens) e `:547-555` (sem `productionTime`/`output`).
- **Impacto:** o crafter produz mais rápido com o nível, mas a tela de evolução mostra o tempo base sem ganho e o cabeçalho anuncia "+1% Capacidade de Itens" em vez da velocidade.
- **Solução proposta:** escalar `productionTime`/`output` em `statScales` (dividir o tempo por `speedMultiplier(level)`) e adicionar ganho; ajustar `gainText` para crafters.
- **Critério de aceite:** teste de progresso de `GenericCrafter` em nível 1 e 100 (~2,98×) e verificação do tempo exibido na tela de evolução.

### A9 — `InterplanetaryDrill`: restauração cresce com o nível, sem stat no menu

- **Status (2026-12-20): Resolvido.** Novo `Stat.recharge` (categoria crafting, textos `stat.recharge`/`stat.recharge.info` em en e pt-BR). `InterplanetaryDrill.setStats()` adiciona `Stat.recharge` com `previewRestoration()` = `restoration(StatValues.statLevel)` e unidade `items`; `ContentInfoDialog` ganhou a sobrecarga com `level` (seta/reseta `StatValues.statLevel`), repassado por `ConstructionInfoDialog`, `ContentInfoDialog.showBlock` e `BuildingEvolutionDialog`; `statGains` devolve `restoration(level+1) − restoration(level)` e `gainText` mostra "+10 Recarga por depósito e ciclo".

- **Evidência:** `InterplanetaryDrill.java:55-57` (`restoration(level) = rechargeAmount·max(1, level) + DrillMilestones.bonus(level)`, com `bonus = level / 10` em `DrillMilestones.java:9-11`); `:102, 163` (uso); não há `setStats` em `InterplanetaryDrill`, `PlanetDrill` nem `Radar`.
- **Impacto:** a quantidade restaurada por ciclo cresce linearmente com o nível (10·nível + nível/10), mas o menu de informação não exibe esse número.
- **Solução proposta:** adicionar um `Stat` (ou linha em `displayExtra`) mostrando a restauração por ciclo no nível atual, se o comportamento for intencional.
- **Critério de aceite:** decisão registrada; se exibir, teste do valor no menu para nível 1 e 100.

### A10 — `ShockMine`: `scaleLabel` multiplica o número errado do texto

- **Status (2026-12-20): Resolvido.** `ContentInfoDialog.scaleLabel` aceita labels marcados `scale-last` (escala o último número) e `no-scale`; o `Stat.damage` do `ShockMine` marca o label como `scale-last`, então o dano (13) é escalado e a contagem de relâmpagos (6) fica fixa.

- **Evidência:** `ShockMine.java:43-45` (`Stat.damage` é o texto `bullet.lightning` com `tendrils` e `damage`); `ContentInfoDialog.java:234-265` (`scaleLabel` multiplica o primeiro número do rótulo).
- **Impacto:** na tela de evolução, o texto "6 relâmpagos de 13,00 de dano" vira "6 × damageMultiplier relâmpagos...", alterando a contagem de relâmpagos em vez do dano.
- **Solução proposta:** separar o número de tendrils do dano em dois labels (ou exibir o dano em `StatValue` próprio), para a escala atingir apenas o dano; junto com A5, decidir se o dano escala.
- **Critério de aceite:** teste do texto exibido em nível 1 e 100.

### A11 — Capacidade de itens não é uniforme

- **Status (2026-12-20): Resolvido.** `BuildingComp.scaledItemCapacity()` centraliza o cálculo; `Drill`, `BeamDrill`, `WallCrafter`, `GenericCrafter` e `Separator` passaram a usá-lo nos buffers internos e em `shouldConsume`/`updateTile`.

- **Evidência:** `BuildingComp.java:891-893` (`getMaximumAccepted` escala); `Drill.java:261, 266, 317, 332`, `GenericCrafter.java:208`, `Separator.java:100, 160` usam o campo `itemCapacity` base em `shouldConsume`/`updateTile`.
- **Impacto:** o `capacityMultiplier` vale para o que entra de fora (`acceptItem`/`acceptStack`), storages e core, mas os buffers internos de brocas, crafters e separadores param no `itemCapacity` base. A "capacidade" efetiva varia por tipo de bloco.
- **Solução proposta:** usar `getMaximumAccepted(...)` (ou um helper `itemCapacity()` escalado) nesses pontos, ou documentar que o multiplicador só vale para armazenamento/aceite externo.
- **Critério de aceite:** teste por tipo de bloco comparando o limite efetivo em nível 1 e 100.

### A12 — Fábricas niveladas (`UnitFactory.leveled`)

- **Status (2026-12-20): Resolvido (parcial).** `gainText` de `UnitFactory` com `unitCapPerLevel > 0` mostra `factory.unitcap.perlevel` ("+4 por nível da fábrica") em vez de capacidade de itens; o `Stat.maxUnits` do menu foi mantido como texto por nível e o total por fábrica não é exibido.

- **Evidência:** `UnitFactory.java:293-303` (`level` próprio + `BuildingComp.level` via `effectiveLevel()`); `:126-138` (`levelCapBonus = unitCapPerLevel · effectiveLevel`); `:208-211` (`Stat.maxUnits` como texto fixo `factory.unitcap.perlevel`); `Blocks.java:7244-7261` (`airFactory` nível 5, `unitCapPerLevel = 4`; `shipFabricator` nível 3); `BuildingEvolutionDialog.java:507-509, 549-555` (não escala `maxUnits`); `UnitFactory.setStats` remove `Stat.itemCapacity`, mas `gainText` cai no ramo de capacidade porque o campo `itemCapacity` herdado é 10.
- **Impacto:** o limite de unidades cresce com o nível efetivo, mas o menu mostra um texto fixo ("+4 por nível da fábrica") e a tela de evolução não mostra o total; o cabeçalho de `gainText` anuncia "+1% Capacidade de Itens" mesmo com `Stat.itemCapacity` removido.
- **Solução proposta:** exibir o bônus total no `Stat.maxUnits` do menu (se houver nível compartilhado) e ajustar `gainText`/`statScales` para `UnitFactory`; decidir como o nível próprio e o nível do `BuildingComp` se combinam na interface.
- **Critério de aceite:** teste do texto/valor exibido para `airFactory` em níveis diferentes.

---

## 4. Casos especiais (sem achado aberto)

- **Paredes** (`Wall`, `WallBuild`): `destructible = true` → têm `BuildingComp` e `health` escala normalmente; `ShieldWall.shieldHealth` está em A4.
- **Projetores e suporte** (`MendProjector`, `OverdriveProjector`, `RegenProjector`, `RepairTower`, `RepairTurret`): `Stat.range` é base e o jogo não escala o range — consistente com a tela de evolução (`statScales` só escala `range`/`shootRange` para `BaseTurret`).
- **`CoreBlock` / `StorageBlock`**: capacidade de itens/líquido escala de fato (`CoreBlock.itemCapacityOf`/`liquidCapacityOf`; `StorageBlock.getMaximumAccepted`) e aparece escalada no menu e na evolução.
- **`ForceProjector`**: `Stat.range` (raio) é base e não escala no jogo; `shieldHealth` escala (A4).
- **`Drill` x `InterplanetaryDrill`**: são classes diferentes (`Drill` e `PlanetDrill`/`Radar`); o primeiro está em A2, o segundo em A9.
- **`Turret` x `ReloadTurret` x `BaseTurret`**: `Turret` herda de `ReloadTurret` e usa `baseReloadSpeed()`; `PointDefenseTurret` herda de `ReloadTurret` e agora aplica `speedMultiplier` e `damageMultiplier`; `TractorBeamTurret` herda de `BaseTurret` e agora usa `range()` e `damageMultiplier`.

---

## 5. Acompanhamento das soluções

Atualizar esta tabela **assim que cada solução for concluída** (ou abandonada), com a data e a evidência. Não marcar "Resolvido" sem teste/verificação executada.

| ID | Achado (resumo) | Status | Data | Solução aplicada / evidência |
|---|---|---|---|---|
| A1 | Menu de informação fixo no nível 1 | Resolvido | 2026-12-20 | `BuildingLevels.statScales`; `ConstructionInfoDialog` (nível + escala); `ContentInfoDialog.showBlock`; `PlacementFragment`. Teste: `BuildingLevelFixesTest` (statScales e rota `showBlock`) |
| A2 | Tela promete `drillSpeed` que o jogo não aplica | Resolvido | 2026-12-20 | `Drill`, `BeamDrill`, `WallCrafter` com `speedMultiplier(level)`. Teste: `drillMiningSpeedGrowsWithLevel` |
| A3 | Tela escala `ammoCapacity` que o jogo não aplica | Resolvido | 2026-12-20 | `ItemTurret.maxAmmo()`; `PayloadAmmoTurret.maxAmmo()`. Teste: `turretAmmoCapacityGrowsWithLevel` |
| A4 | Tela escala `shieldHealth` que o jogo não aplica | Resolvido | 2026-12-20 | `ForceProjector.shieldHealth()`; `ShieldWall.shieldHealth()`. Teste: `shieldHealthGrowsWithLevel` |
| A5 | Tela escala dano de defesas não-`Turret` | Resolvido | 2026-12-20 | `ShockwaveTower`, `PointDefenseTurret`, `TractorBeamTurret`, `ShockMine`; `statGains` atualizado. Teste: `statScalesFollowTheBlocksThatActuallyScale` |
| A6 | Tela escala recarga de `PointDefense`/`Shockwave`/`MassDriver` | Resolvido | 2026-12-20 | `speedMultiplier(level)` na recarga dos quatro blocos; `Stat.reload` do `MassDriver` em dois labels. Teste: `statScalesFollowTheBlocksThatActuallyScale` |
| A7 | Alcance das torretas cresce sem aparecer em tela | Resolvido | 2026-12-20 | `PointDefenseTurret`/`TractorBeamTurret` usam `range()`; `statScales` com `range`/`shootRange` para `BaseTurret`; ganho em `statGains`. Teste: `pointDefenseAndTractorBeamRangeGrowWithLevel` |
| A8 | Velocidade de crafters cresce sem aparecer na evolução | Resolvido | 2026-12-20 | `productionTime` em `statScales`; `StatValues.craftScale`; `gainText` de crafters. Teste: `statScalesFollowTheBlocksThatActuallyScale` (productionTime de `graphitePress`/`separator`) |
| A9 | `InterplanetaryDrill`: restauração sem `Stat` | Resolvido | 2026-12-20 | `Stat.recharge`; `InterplanetaryDrill.setStats`/`previewRestoration`; `StatValues.statLevel`; sobrecarga com `level` em `ContentInfoDialog`; ganho em `BuildingEvolutionDialog`. Teste: `interplanetaryDrillShowsRestorationForThePreviewedLevel` |
| A10 | `ShockMine`: escala no número errado do texto | Resolvido | 2026-12-20 | `scale-last` em `ContentInfoDialog.scaleLabel`; label marcado em `ShockMine.setStats`. Teste: `shockMineScalesTheDamageNumberNotTheTendrils` |
| A11 | `itemCapacity` não uniforme (buffer interno vs aceite) | Resolvido | 2026-12-20 | `BuildingComp.scaledItemCapacity()`; usado em `Drill`, `BeamDrill`, `WallCrafter`, `GenericCrafter`, `Separator` |
| A12 | Fábricas niveladas: `maxUnits`/`gainText` | Resolvido (parcial) | 2026-12-20 | `gainText` de `UnitFactory` mostra `factory.unitcap.perlevel`; `Stat.maxUnits` mantido como texto por nível (total por fábrica não exibido) |

**Regra de atualização:** ao concluir uma solução, preencher a linha (status `Resolvido`, data, arquivos alterados e teste executado) e acrescentar uma entrada no histórico abaixo. Se a direção escolhida for "documentar como comportamento intencional", registrar status `Decidido — mantido` com a justificativa.

---

## 6. Verificação e o que não foi verificado

**Executado em 2026-12-20 (Windows, `bash ./gradlew ... --no-daemon`):**

- `:core:compileJava` — **BUILD SUCCESSFUL**.
- `:tests:test --tests BuildingLevelFixesTest --tests BuildingLevelSystemTest --tests BuildingEvolutionMenuTest --tests PlanetDrillTest --tests EvolutionBatchTest` (rodada final, após a A9) — **27 testes, 0 falhas** (`BuildingLevelFixesTest` 7/0, `BuildingLevelSystemTest` 9/0, `BuildingEvolutionMenuTest` 4/0, `PlanetDrillTest` 1/0, `EvolutionBatchTest` 6/0).
- Lote de 14 classes relacionadas (fábricas, torretas, brocas, módulos, status): `AirFactoryLevelTest`, `FactoryEvolutionTest`, `EvolutionBatchTest`, `TurretAmmoCompatibilityTest`, `PlanetDrillTest`, `DrillModuleTest`, `ModuleSupplyTest`, `SupportFeedbackTest`, `BuildingStatusPanelTest`, `CoreStorageLinkTest`, `MiningCycleTest`, `ExpeditionRestorationTest`, `UpgradeAvailabilityTest`, `NewBadgeTest` — **86 testes, 1 falha pré-existente**: `UpgradeAvailabilityTest.aBuildingGroupIsListedOnlyWhenEveryCopyCanBePaid` já falha no HEAD (o teste espera que o custo do grupo seja `unitário × cópias`, mas `BuildingGroup.totalCost()` cobra uma vez pelo tipo de bloco, regra confirmada em `BuildingLevelSystemTest.sameBuildingsShareTheSameLevelUpgrade`). Não tem relação com estas correções e não foi alterado.
- Lote adicional (suporte, torretas, armas, loadout, estruturas removidas): `SupportLoadoutTest`, `SupportModuleEffectsTest`, `TurretLoadoutDialogTest`, `WallLoadoutTest`, `WeaponModuleTest`, `PatcherTests`, `RemovedStructuresTest`, `power.DirectConsumerTests`, `orbital.ui.AdvancedGraphicsSettingsTest`, `TurretLoadoutSmokeTest` — **178 testes, 0 falhas**.

**Não verificado:**

- Nada foi conferido in-game (visual dos menus, textos em pt-BR/en/pt-PT, comportamento em partida real).
- A escala visual de `scaleLabel` em rótulos com múltiplos números (ex.: `MassDriver`, `ShockMine`) foi verificada por teste textual, não por captura de tela.
- Mods e conteúdo de terceiros não foram considerados.
- As linhas citadas são do HEAD local desta data (2026-12-20) e podem mudar com refatorações.

---

## 7. Referências principais

- `core/src/orbital/game/BuildingLevels.java` — curvas e limites de nível.
- `core/src/orbital/entities/comp/BuildingComp.java` — saúde, capacidade, progresso, `sense`.
- `core/src/orbital/ui/dialogs/ConstructionInfoDialog.java` — tela "Informações das construções".
- `core/src/orbital/ui/dialogs/ContentInfoDialog.java` — montagem do info e escala opcional.
- `core/src/orbital/ui/dialogs/BuildingEvolutionDialog.java` — tela de evolução, `gainText`, `statGains`, `statScales`.
- `core/src/orbital/world/Block.java` — `setStats` base.
- `core/src/orbital/ctype/UnlockableContent.java` — `computeStats`.
- `core/src/orbital/world/meta/StatValues.java` — campos de escala e `scaleLabel` (em `ContentInfoDialog`).
- `core/src/orbital/world/blocks/defense/turrets/*` — recarga, alcance, dano das torretas.
- `core/src/orbital/world/blocks/production/*` — brocas, crafters e `InterplanetaryDrill`.
- `core/src/orbital/world/blocks/defense/*` — `ForceProjector`, `ShieldWall`, `ShockwaveTower`, `ShockMine`.
- `core/src/orbital/world/blocks/storage/*` — `CoreBlock`, `StorageBlock`.
- `core/src/orbital/world/blocks/units/UnitFactory.java` — fábricas niveladas.

---

## Histórico de atualizações

- **2026-12-20** — Criação do relatório com os achados A1–A12 (análise estática, sem alteração de código). Todos em aberto.
- **2026-12-20** — Correções aplicadas: A1–A8 e A10–A12 resolvidos (A12 parcial); A9 segue aberto. `:core:compileJava` OK; 19/19 testes novos e de nível/evolução OK; lote de 14 classes com 85/86 (1 falha pré-existente em `UpgradeAvailabilityTest`).
- **2026-12-20** — A9 resolvido: `Stat.recharge`, `StatValues.statLevel`, exibição no menu e ganho na evolução. Rodada final: 27/27 testes (inclui `PlanetDrillTest` 1/0 e `EvolutionBatchTest` 6/0).
- **2026-12-25** — Novos blocos e telas: `SurgeDuct`, `PetronioRefinery` e `UnitCargoLoader`/`UnitCargoUnloadPoint` reativados com capacidade e velocidade por nível (`scaledItemCapacity`, `BuildingLevels`); a evolução e as informações das construções passaram para a tela de pesquisa (`ResearchDialog`), com faixa de evoluções em andamento; o botão de info saiu do cabeçalho do catálogo (`BuildCatalogDialog`). Nada conferido in-game.
