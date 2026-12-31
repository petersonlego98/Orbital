# Relatório de Auditoria de Refatoração — Dezembro de 2026

**Data:** 2026-12-12 · **Escopo:** repositório inteiro (HEAD `b8f7766918` + WIP local
não commitado: 71 arquivos modificados, 4 novos)
**Método:** varredura quantitativa (tamanho de arquivos/métodos, contagem de
`TODO`/`catch`, versões duplicadas, segredos) + leitura dirigida dos caminhos de
maior custo de erro (updater, pathfinding, save/mod loading, drills, input, UI
do Orbital, Vulkan e `build.gradle`), com verificação de referências antes de
marcar qualquer código como candidato a remoção. **Nenhum código foi alterado**
por esta auditoria — é proposta, não changelog.

**Carga assumida:** 1 jogador no desktop/Android, mods locais confiáveis e
servidor dedicado mantido pelo próprio host em LAN. Os achados não foram
julgados como se o jogo fosse um MMO público.

**Lacunas:** build e testes não foram executados (rodar escreveria arquivos
gerados: `version.properties`, serviços de anotação e o DLL SIMD); os 984
arquivos de `core/src` não foram lidos linha a linha; assets binários, o código
Arc e a maior parte do código anterior ao fork não foram auditados em
profundidade; multiplayer e Android não foram testados em dispositivo real.

> Complementa `docs/RELATORIO_REFATORACAO_CODIGO_MORTO.md` (2026-11-10), que
> cobre código morto nos arquivos próprios do Orbital e o backend Vulkan não
> ligado. Este relatório não repete aquela lista: cobre riscos e dívida de
> refatoração no repositório como um todo, incluindo o WIP atual.

---

## Resumo

| # | Sev. | Achado | Onde |
|---|------|--------|------|
| F1 | Alta | Updater baixa/executa jar do upstream, sem conferir integridade | `net/BeControl.java` |
| F2 | Alta | Mapa de pathfinding acessado por 2 threads sem proteção; crash engolido | `ai/ControlPathfinder.java` |
| F3 | Média | `Blocks.load()`/`UnitTypes.load()` com milhares de linhas | `content/Blocks.java`, `content/UnitTypes.java` |
| F4 | Média | Versões de dependência duplicadas no `build.gradle` | `build.gradle`, `android/build.gradle` |
| F5 | Média | Classes de UI gigantes (construção + estado + eventos) | `HudFragment`, `PlanetDialog`, `InputHandler` |
| F6 | Média | `TestNewFeaturesMode` mistura 5 trabalhos numa classe | `game/TestNewFeaturesMode.java` |
| F7 | Média | `catch` vazios no carregamento escondem a causa do erro | `io/SaveVersion.java`, `mod/ContentParser.java` |
| F8 | Média | Estado global em `Vars` força `forkEvery = 1` nos testes | `Vars.java`, `build.gradle:615` |
| F9 | Baixa | Overrides da `InterplanetaryDrill` divergem da classe pai | `world/blocks/production/*Drill.java` |
| F10 | Baixa | Backend Vulkan paralelo e não ligado (decisão pendente) | `desktop/.../vulkan/` |
| F11 | Baixa | File logger imprime stack trace a cada log se o disco falhar | `Vars.java:493-499` |
| F12 | Baixa | 350 TODOs, vários são dúvidas sobre bug, não melhorias | `core/src` (160 arquivos) |
| F13 | Baixa | `ServerControl` concentra console, comandos e ciclo de vida | `server/.../ServerControl.java` |

---

## 1. Must fix (bug, segurança, perda silenciosa de dados)

### F1 — Updater automático roda jar de outro repositório, sem conferir integridade

- **Status:** ✅ Resolvido em 2026-12-12 — `BeControl.active()` retorna `false`
  (o Orbital não publica builds bleeding-edge). Isso desliga os dois caminhos de
  uma vez: o timer automático em `init()` e o botão `@be.check` em
  `MenuFragment.java:121`, ambos gated por `active()`. Verificado com
  `:core:compileJava` (exit 0). O restante da classe fica dormente, sem
  chamadores externos além desses dois.
- **Onde:** `core/src/orbital/net/BeControl.java:34,66,75,112-118,148-164`
- **O que é:** Em build `bleeding-edge`, o jogo consulta releases, baixa um
  `.jar` (`Orbital-BE-Desktop`/`Orbital-BE-Server`) e o executa via
  `java -jar` (linha 114); no servidor, o jar baixado substitui o executável
  atual (`dest.copyTo(source)`, linha 162) e o processo sai com código 2.
- **Problema:** A consulta aponta para `Anuken/OrbitalBuilds` (linha 66), o
  repositório upstream — não para o Orbital (`petersonlego98/Orbital`). Quem
  aceitar o update recebe o jar do projeto errado. Mesmo corrigindo o
  repositório, o jar baixado roda sem nenhuma conferência de checksum/assinatura.
- **Caso concreto:** Usuário em build bleeding-edge aceita o diálogo de update →
  o jogo fecha e o próximo processo já é outro binário, baixado sem verificação.
- **Correção mínima:** Apontar para o repositório de builds do Orbital **ou**
  desligar o `active()` (linha 34) no fork — uma linha. Se o updater ficar,
  conferir o SHA-256 do asset antes de executar/copiar.
- **Se não corrigir:** Todo usuário bleeding-edge está a um clique de rodar um
  binário que não é o Orbital.

### F2 — `ControlPathfinder` compartilha mapa entre threads sem sincronização e engole o crash

- **Status:** ✅ Resolvido em 2026-12-12 — novo `fieldsLock` em
  `ControlPathfinder.java` guardando todos os acessos estruturais a
  `fields (LongMap)` e `FieldCache.fields (IntMap)`: `get`/`put`/`remove` da
  thread principal e da thread de pathfinding, `addFlowCluster` inteiro via
  wrapper `addFlowClusterLocked`, snapshot de `eachValue` antes de
  `updateFields`. Os `catch (Exception ignored)` em volta dos `fields.get`
  (antigas linhas 1209/1325) foram removidos — o lock torna o acesso seguro;
  leitura de conteúdo `int[]` fora do lock é segura (arrays nunca são
  substituídos, só mutados no lugar). Verificado com `:core:compileJava`
  (exit 0); nenhum teste referencia `ControlPathfinder` diretamente.
  Resíduo conhecido: o desenho de debug (`showDebug`, linha ~344) ainda itera
  `cache.fields` na main thread com catch vazio — só roda com debug ligado.
- **Onde:** `core/src/orbital/ai/ControlPathfinder.java:126-130,1205-1211` (20 TODOs no arquivo)
- **O que é:** O `LongMap<FieldCache> fields` é lido/escrito pela thread de
  pathfinding enquanto a thread principal também o acessa; o próprio código
  registra `TODO: very dangerous usage` (linha 126).
- **Problema:** Um `remove()` numa thread cruzando com `fields.get()` na outra
  lança exceção, que é engolida em silêncio (linha 1209: `rare crash due to
  remove() elsewhere`) com fallback para cache velho (`request.oldCache`).
- **Caso concreto:** Em mapa grande com muitas unidades, um pedido de caminho usa
  um flow field removido/atrasado — a unidade anda para o destino errado ou
  para, sem nenhum log ligando o sintoma à causa.
- **Correção mínima:** Confinar o acesso a `fields` a uma única thread,
  enfileirando pedidos pelo mesmo padrão que o arquivo já usa nos campos
  marcados `MAIN THREAD ONLY` (linhas 121-132). Não exige reescrever o A*.
- **Se não corrigir:** Crash raro e caminho errado continuam sem rastro para
  diagnóstico.

---

## 2. Should fix (risco de regressão, lentidão real, duplicação)

### F3 — `Blocks.load()` e `UnitTypes.load()` são métodos de milhares de linhas

- **Status:** ✅ Resolvido em 2026-12-12 — quebra mecânica pelas regiões já
  existentes nos dois `load()`: `Blocks.load()` virou 17 chamadas
  (`loadEnvironment` … `loadLogic`, na mesma ordem, seguidas das 7 chamadas
  `hide*`/`setup*` de sempre) e `UnitTypes.load()` virou 16 chamadas
  (`loadGroundAttack` … `loadEclipseHeralds`), com os corpos movidos verbatim
  para métodos `private static` logo abaixo de cada `load()`. Nenhum local
  atravessava regiões (únicos: `wallHealthMultiplier` em `defense`,
  `coreFleeRange` em `erekir-core` — ambos contidos). Verificado por diff
  (só entram headers/chamadas, só saem marcadores `//region`/`//endregion`),
  `:core:compileJava` e testes: `TestNewFeaturesModeTest` (26) e
  `DataAssetTests` (4) verdes; `ApplicationTests` 90/96 — as 6 falhas
  (`twilightLanding`, `emberDunes`, `frostfall`, `slagWorks`, `theLongDusk`,
  `terminus`: time inimigo esperado `malis`, obtido `crux`) são pré-existentes
  do WIP em `SectorPresets.java`/`Planets.java`, idênticas antes e depois do
  split. Resíduo: `loadTurrets()` continua um método de ~3.000 linhas (a
  região `turrets` não tem subseções marcadas) — quebra futura por grupo de
  torretas se/quando for mexida.
- **Onde:** `content/Blocks.java:190` (arquivo ~7.000 linhas);
  `content/UnitTypes.java:128` (arquivo ~4.800 linhas)
- **Problema:** Todo o conteúdo do jogo nasce numa função só (incluindo, no fim
  de `load()`, `hideModuleOnlyTurrets()`/`hideSupportModules()` — ver
  `docs/CATALOGO_VALORES_CONSTRUCAO_MODULOS.md`). Conflito de merge é questão de
  tempo: `Blocks.java` está entre os arquivos do WIP atual. Um erro numa linha
  quebra o carregamento inteiro e o diff de qualquer mudança mistura dezenas de
  blocos não relacionados.
- **Correção mínima:** Quebrar por planeta/categoria (`loadSerpulo()`,
  `loadErekir()`, `loadOrbitalBlocks()` etc.) chamados pelo `load()` atual, sem
  alterar nenhuma definição — só mover linhas.
- **Se não corrigir:** Cada PR de conteúdo novo conflita com qualquer outro e a
  revisão fica impraticável.

### F4 — Versões de dependência repetidas em vários pontos do build

- **Status:** ✅ Resolvido em 2026-12-12 — constantes únicas no `ext{}` da raiz
  (`lwjglVersion = '3.4.3'`, `lz4Version = '1.12.0'`, `junitVersion = '5.7.1'`
  em `build.gradle:48-50`, mesmo padrão de `steamworksVersion`/`rhinoVersion`);
  as 12 ocorrências literais viraram `$lwjglVersion`/`$lz4Version`/
  `$junitVersion` (6 LWJGL no `build.gradle` raiz, lz4 na raiz ×2 +
  `android/build.gradle:207`, JUnit ×3). A versão do plugin Kotlin
  (`2.3.20` ×2, linhas 31–32) ficou literal de propósito: o bloco `plugins{}`
  é avaliado antes do `ext{}` e não aceita variável — são duas linhas
  adjacentes que precisam casar. Verificado com dry-run de `:tests:test` +
  `:android:assembleDebug` e resolução real de dependências
  (`:desktop`, `:tests`, `:android`): LWJGL 3.4.3, lz4 1.12.0 e JUnit 5.7.1
  resolvidos idênticos aos de antes.
- **Onde:** `build.gradle` (727 linhas): LWJGL `3.4.3` ×6 (linhas 278, 282-284,
  601-602), lz4 `1.12.0` ×2 na raiz (linhas 520, 584) + 1 em
  `android/build.gradle`, Kotlin `2.3.20` ×2 (linhas 31-32), Java 17 ×6
- **Problema:** Caso concreto: subir o LWJGL só em `desktop` e esquecer
  `tests` faz a suíte Vulkan rodar com binário diferente do que embarca no
  jogo — "passa no teste, falha no jogo" (ou o inverso). O mesmo vale para a
  versão de compressão de saves (lz4) entre desktop e Android.
- **Correção mínima:** Constantes únicas no `ext{}` da raiz (`lwjglVersion`,
  `lz4Version`, `kotlinVersion`); os módulos consomem a constante. O
  `buildParticleSimdNative` (~120 linhas embutidas no mesmo arquivo) pode virar
  script incluído (`apply from:`) quando o arquivo for tocado de novo.
- **Se não corrigir:** Divergência silenciosa entre o que é testado e o que é
  distribuído.

### F5 — Classes de UI/HUD gigantes misturam construção, estado e eventos

- **Status:** ✅ Resolvido em 2026-12-12 (41 fatias, ver abaixo) — fatia 1: as 5 inscrições de eventos
  (`WaveEvent`, `SectorCaptureEvent`, `SectorLoseEvent`, `SectorInvasionEvent`,
  `ResetEvent`) saíram do topo de `HudFragment.build()` para o método novo
  `registerEvents()` (mesmo padrão de `buildMoveHint`/`buildUpgradeNotice`),
  chamado logo após `loadFavorites()` — ordem de inscrição idêntica.
  Fatia 2: os overlays do layout clássico (tabelas `paused`,
  `pause-disabled`, gutters laterais e `waiting` — bloco contíguo de 48
  linhas) saíram para `buildClassicOverlays(classicLayer)`, chamado no mesmo
  ponto logo após criar o `classicLayer` — ordem de adição/desenho
  preservada. Fatia 3: o bloco minimap+position (57 linhas: minimapa,
  coordenadas e botões de pesquisa/fixed-camera) saiu para
  `buildMinimapSection(classicLayer)` — **movido, não removido**; nomes de
  elementos (`minimap/position`, `minimap`, `position`, `research-pinned`
  etc.) preservados. Verificado com `:core:compileJava` e testes verdes:
  `CompactHudButtonsTest` (4), `BattleRoyaleHudTest` (4) nas três fatias.
  (Na rodada da fatia 3, `BuildMenuPreferenceTest` ficou 9/10: 1 falha
  pré-existente do WIP — o teste espera o literal antigo com
  `Category.distribution` em `BuildCatalogDialog.java`, mas o WIP removeu
  `distribution` do filtro ao tornar distribuição construível de novo; sem
  relação com esta fatia.) Fatia 4: o menu superior esquerdo (bloco contíguo
  de 218 linhas: faixa de botões mobile, atalhos de teclado, stack
  waves/editor e painel de test-features) saiu para
  `buildTopLeftMenu(classicLayer)`, chamado no mesmo ponto (após
  `ui.hints.build(parent)`) — locais `wavesMain`/`editorMain` confinados ao
  bloco, nenhum `return` no nível do fill. Com isso `HudFragment.build()`
  caiu de ~610 para 236 linhas. Verificado com `:core:compileJava` e testes
  verdes: `CompactHudButtonsTest` (4), `BattleRoyaleHudTest` (4),
  `TestNewFeaturesModeTest` (26). Fatia 5: o bloco core info (79 linhas:
  itens do núcleo, aviso de ataque ao núcleo — incluindo as inscrições
  `Trigger.teamCoreDamage`/`ResetEvent` do `coreAttackTime` —, barra do boss
  e texto central do HUD) saiu para `buildCoreInfoSection(classicLayer)`,
  chamado no mesmo ponto. Com isso `HudFragment.build()` caiu para 158
  linhas (só a cola entre seções + indicadores finais). Verificado com
  `:core:compileJava` e os mesmos testes verdes. Fatia 6 (fecha o
  `HudFragment.build()`): os indicadores finais contíguos (spawner warning,
  saving, tabela DEBUG sob `if(false)`, loadout dorsal, analog stick,
  twin-stick — 121 linhas) saíram para `buildClassicIndicators(classicLayer)`.
  O corpo do `build()` ficou com 38 linhas: só a cola entre as seções, na
  ordem original. Fatia 7 (`SettingsMenuDialog`): a seção `graphics` do
  `addSettings()` (132 linhas: UI padding/scale, bloom, fps cap, opacidades,
  toggles) saiu para `addGraphicsSettings()`, chamado no mesmo ponto.
  Verificado com `:core:compileJava` e testes verdes:
  `AdvancedGraphicsSettingsTest` (22), `OrbitalEngineSettingsTest` (3).
  Restam, nas outras classes, as demais seções do `addSettings()`
  (constructions/sound/game/advancedgraphics/dev) e os painéis de
  `PlanetDialog`/`InputHandler`. Fatia 8 (`SettingsMenuDialog`): a seção
  `advancedgraphics` (118 linhas: layout de UI ARM/x86, resolução/janela,
  opção de renderer, workers e toggles paralelos do engine, calibração) saiu
  para `addAdvancedGraphicsSettings()`, chamado no mesmo ponto. Verificado
  com `:core:compileJava` e testes verdes: `AdvancedGraphicsSettingsTest`
  (22), `OrbitalEngineSettingsTest` (3), `WindowResolutionTest` (6),
  `RendererPreferenceTest` (6). Fatia 9 (fecha o `SettingsMenuDialog`):
  as quatro seções restantes do `addSettings()` (`constructions`, `sound`,
  `game`, `dev`) saíram para `addConstructionSettings()`/
  `addSoundSettings()`/`addGameSettings()`/`addDevSettings()`, na ordem
  original — o corpo do `addSettings()` ficou com 13 linhas (só as 6
  chamadas). Verificado com `:core:compileJava` e testes verdes:
  `AdvancedGraphicsSettingsTest` (22), `OrbitalEngineSettingsTest` (3),
  `ControlsMenuTest` (4), `TestNewFeaturesModeTest` (26). Fatia 10
  (`PlanetDialog`): os três listeners de input do construtor (drag de
  órbita, scroll de zoom, gestos pinch/tap — 77 linhas) saíram para
  `registerInputListeners()`, chamado no mesmo ponto. Verificado com
  `:core:compileJava` e testes verdes: `PlanetDialogChromeTest` (2),
  `StarMapSectorTest` (3), `StarMapFocusTest` (1). (Na mesma rodada,
  `SectorInputTest` ficou 3/4: 1 falha pré-existente do WIP — o teste
  espera um literal de guarda em `MobileInput.java` que a reescrita do WIP
  removeu; sem relação com esta fatia.) Fatia 11 (`PlanetDialog`): o bloco
  de preparação do `show()` (restauração do planeta, fallback se
  não-selecionável, reset de modo/seleção/zoom, anúncio de presets novos e
  foco no setor atual — 54 linhas) saiu para `prepareShow()`, chamado entre
  a guarda de multiplayer e o `super.show()`; o `show()` ficou com a guarda
  + chamada + retorno. Verificado com `:core:compileJava` e testes verdes:
  `PlanetDialogChromeTest` (2), `StarMapSectorTest` (3), `StarMapFocusTest`
  (1). Fatia 12 (`PlanetDialog`): o título do setor selecionado no
  `updateSelected()` (82 linhas: nome, botão de renomear e o diálogo
  seletor de ícone) saiu para `addSectorTitle(stable, sector)`, chamado no
  mesmo ponto. Verificado com `:core:compileJava` e os mesmos testes
  verdes. Fatia 13 (`PlanetDialog`): as ações do setor selecionado no
  `updateSelected()` (botão de stats, link de submissão e botão
  launch/resume/select com `locked`/`noCandidate` — 25 linhas) saíram para
  `addSectorActions(stable, sector, locked)`. Verificado com
  `:core:compileJava` e os mesmos testes verdes. Fatia 14 (`PlanetDialog`):
  o miolo do `updateSelected()` (objetivos de setor bloqueado ou ameaça,
  cadeia survived/vulnerável/base-inimiga e tabela de recursos guardados —
  32 linhas) saiu para `addSectorStatus(stable, sector, locked)`; o
  `updateSelected()` ficou com 32 linhas (guarda de nulo, título, status,
  ações, pack/posicionamento). Verificado com `:core:compileJava` e os
  mesmos testes verdes. Fatia 15 (`PlanetDialog`): no `showStats()`, o
  bloco final (grade de recursos guardados + ledger de valores de minério
  — 38 linhas) saiu para `addStoredAndOreValues(c, sector)`. Correção de
  mapa: `addResourceIcons()` já é um método de 12 linhas, nada a fatiar
  ali. Verificado com `:core:compileJava` e os mesmos testes verdes.
  Restam `setup()`/`act()` do `PlanetDialog` e o `InputHandler`.
  Fatia 16 (`PlanetDialog`): o rótulo do setor sob o mouse no `act()`
  (posicionamento + texto bloqueado/selecionável — 28 linhas) saiu para
  `updateHoverLabel()`, chamado no mesmo ponto. Verificado com
  `:core:compileJava` e os mesmos testes verdes. Fatia 17 (`PlanetDialog`):
  a transição de câmera no `act()` (slerp do `otherCamPos` com anúncio do
  novo setor ao concluir + fade-in do `sectorTop` — 22 linhas) saiu para
  `updateCameraTransition()`. Fatia 18 (`PlanetDialog`): o showcase de
  presets novos no `act()` (bloco `if(showing())` — temporizador, câmera no
  preset, anúncio e avanço da fila — 19 linhas) saiu para
  `updatePresetShowcase()`. Verificado com `:core:compileJava` e os mesmos
  testes verdes. Fatia 19 (`PlanetDialog`): o picking de hover no `act()`
  (cadeia grid/landable que define `hovered`/`selected` por frame + regra
  que esconde setor fechado de Quatia — 20 linhas) saiu para
  `updateHoverSelection()`; o `act()` ficou com 22 linhas (só chamadas +
  foco de lançamento/setor + lerp final de zoom/uiAlpha). Verificado com
  `:core:compileJava` e os mesmos testes verdes. Fatia 20 (`PlanetDialog`,
  desvio de plano justificado): ao reler o `setup()`, o próximo alvo limpo
  era o vizinho `rebuildList()` — a linha de setor da lista de
  notificações/busca (30 linhas: cabeçalho com ícone/nome, `addSurvivedInfo`
  e clique-que-foca) saiu para `addSectorListEntry(con, sec)`, chamada no
  loop do `readd`. O `setup()` (Element anônimo na stack) ficou para uma
  fatia dedicada mais cuidadosa. Verificado com `:core:compileJava` e os
  mesmos testes verdes. Fatia 21 (`PlanetDialog`): a tabela de seleção de
  planeta/sistema do `setup()` (35 linhas: scroll pane, botões por planeta
  agrupados por sistema solar, botão de dificuldade oculto) saiu para
  `buildPlanetSelectionTable()`, chamado **inline como quarto argumento**
  do `stack(...)` — a ordem de avaliação dos argumentos preserva a ordem
  de construção (mainView → info text → buttons → planet selection →
  expandTable); retorno `Element` porque `.visible()` o produz. Verificado
  com `:core:compileJava` e os mesmos testes verdes. Fatia 22 (`PlanetDialog`):
  o `Element` anônimo principal do `setup()` (97 linhas: listener de gestos
  tap/toque com edição de ataque debug, `act` de scroll-focus/debug e `draw`
  do planeta) saiu para `buildMainView()`, chamado inline como primeiro
  argumento do `stack(...)` (`mainView = buildMainView()`) — ordem de
  construção preservada, `PlanetDialog.this` implícito mantido (mesma
  classe). O `setup()` ficou com 29 linhas. Verificado com
  `:core:compileJava` e os mesmos testes verdes. Fatia 23 (`PlanetDialog`,
  fecha o diálogo): os dois micro-trechos restantes — tabela de info-text
  do `setup()` (chamada inline no `stack(...)` como `buildInfoText()`) e o
  foco de lançamento/setor do `act()` (`updateFocus()`) — extraídos nos
  mesmos moldes. Não restam blocos inline relevantes no `PlanetDialog`.
  Verificado com `:core:compileJava` e os mesmos testes verdes. Fatia 24
  (`InputHandler`, abertura): no `drawCommanded()`, o bloco de edifícios
  comandados por unidades aéreas (14 linhas) saiu para
  `drawCommandedBuildings(flying, lineLimit, alpha)`. Mapeamento prévio: 147
  métodos, o maior com 113 linhas (`drawCommanded`) — a dívida ali é de
  responsabilidades misturadas, não de um método-monstro; as fatias seguem
  seções delimitadas dentro dos métodos grandes, sem tocar na máquina de
  estados de placement compartilhada com `DesktopInput`/`MobileInput`.
  Verificado com `:core:compileJava` e testes verdes:
  `UnitCommandTabletTest` (6), `ModuleControlTest` (15). Fatia 25
  (`InputHandler`): o hexágono de seleção da unidade no `drawCommanded()`
  (17 linhas: `Fill.lightInner` + `Lines.poly`) saiu para
  `drawUnitHexagon(unit, color, sides)`. Verificado com `:core:compileJava`
  e os mesmos testes verdes. Fatia 26 (`InputHandler`): a linha de alvo do
  `CommandAI` no `drawCommanded()` (18 linhas: linha de mira limitada,
  quadrado no destino e marcador de payload de entrada válido/inválido)
  saiu para `drawCommandTarget(unit, ai, cmd, color, lineLimit, alpha)` —
  só o desenho; a atribuição de `lastPos` e o `continue` por tipo voador
  ficaram no chamador, preservando a semântica do loop. Verificado com
  `:core:compileJava` e os mesmos testes verdes. Fatia 27 (`InputHandler`):
  a fila de comandos + ícones de payload em loop no `drawCommanded()` (29
  linhas, os dois `if`s do segundo bloco `CommandAI`) saíram para
  `drawCommandQueue(unit, ai, lastPos, color, lineLimit, alpha)`, que
  retorna o `lastPos` atualizado para o chamador reatribuir. Com isso o
  loop por unidade do `drawCommanded()` ficou só com chamadas
  (target/hexagon/queue) e o método fecha só com `drawCommandedBuildings`
  + `Draw.reset()`. Verificado com `:core:compileJava` e os mesmos testes
  verdes. Fatia 28 (`InputHandler`): no `update()`, o bloco de hotkeys de
  módulo dorsal (19 linhas: teclas numéricas escolhem o módulo da barra
  inferior que atira sozinho, só quando nada mais é dono das teclas e o
  toggle está ligado) saiu para `updateModuleHotkeys()`, chamado no mesmo
  ponto. Verificado com `:core:compileJava` e testes verdes:
  `UnitCommandTabletTest` (6), `ModuleControlTest` (15), `ControlsMenuTest`
  (4). Fatia 29 (`InputHandler`): no `update()`, a sincronização de build
  plans do builder (24 linhas: cópia `lastPlans` ↔ planos da unidade na
  troca de casco, atualização de `lastUnit`, reconstrução da
  `playerPlanTree` e `player.typing`) saiu para `syncPlayerPlans()`.
  Verificado com `:core:compileJava` e os mesmos testes verdes. Fatia 30
  (`InputHandler`): no `update()`, o auto-controle pós-respawn (17 linhas:
  timer de troca, retomada do tipo controlado anterior com throttle
  anti-spam) saiu para `updateAutoControl()`; o `update()` ficou com 39
  linhas. Verificado com `:core:compileJava` e os mesmos testes verdes.
  Fatia 31 (`InputHandler`, fecha o `update()`): os dois grupos restantes
  saíram — topo (spectating/cutscene/cooldown/pruning, 13 linhas) para
  `updateCameraAndCooldowns()` e sync de selecionado (morto/building/
  locked/`selectedBlock`/`wasShooting`, 17 linhas) para
  `syncSelectionState()`. O corpo do `update()` ficou com 11 linhas: só as
  5 chamadas na ordem original. Verificado com `:core:compileJava` e os
  mesmos testes verdes. Fatia 32 (`InputHandler`): no `commandUnits()`, a
  formação em lote final (30 linhas: agrupar unidades enfileiradas por
  camada de física e calcular a formação ao redor do alvo) saiu para
  `assignFormations(targetAsVec, unitCount)`, chamado sob o mesmo
  `if(finalBatch)`. Verificado com `:core:compileJava` (após trocar a
  referência interna `unitIds.length` pelo parâmetro `unitCount`) e testes
  verdes: `UnitCommandTabletTest` (6), `ModuleControlTest` (15),
  `ControlsMenuTest` (4). Fatia 33 (`InputHandler`): o loop por unidade do
  `commandUnits()` (32 linhas: fallback implícito de movimento, comando de
  alvo/posição em fila ou direto, limpeza de grupo e `toAdd.add`) saiu para
  `commandOneUnit(unit, player, teamTarget, posTarget, queueCommand, toAdd)`
  retornando se houve alvo inimigo comandado; o `commandUnits()` ficou com
  39 linhas (validação, loop de delegação, formação final e FX local).
  Verificado com `:core:compileJava` e os mesmos testes verdes. Resta o
  restante do `InputHandler` no F5. Fatia 34 (`InputHandler`): no
  `unitControl()`, a transferência de dock da unidade anterior (12 linhas:
  herdar `dockedType` do predecessor spawnado por núcleo ou docado, e
  despawná-lo se aplicável) saiu para
  `transferDockedType(unit, before)`. Verificado com `:core:compileJava`
  e testes verdes: `ModuleControlTest` (15), `UnitCommandTabletTest` (6).
  Fatia 35 (`InputHandler`): no `unitClear()`, a resolução do tipo docado
  (9 linhas: `dockedType` atual ou aproximação pelo `unitType` do melhor
  núcleo) saiu para `resolveDockedType(player)`. Verificado com
  `:core:compileJava` e os mesmos testes verdes. Fatia 36 (`InputHandler`):
  no `drawOtherBuildPlans()`, a reconstrução da árvore de preview quando
  suja (12 linhas: reter `animScale` dos planos via `sameQuadPlanFinder` e
  refazer o `fill`) saiu para `refreshPreviewPlanTree(player, plans)`.
  Verificado com `:core:compileJava` e testes verdes: `ModuleControlTest`
  (15), `UnitCommandTabletTest` (6) — a rodada incluiu
  `BuildMenuPreferenceTest` (9/10, mesma falha pré-existente do WIP).
  Resta o restante do `InputHandler` no F5. Fatia 37 (`InputHandler`): o
  corpo do lambda de interseção do `drawOtherBuildPlans()` (9 linhas:
  guarda de plano nulo/pronto/em-construção, detecção de overlap sob o
  mouse e desenho do plano alheio) saiu para
  `drawPreviewPlan(player, plan, current)`, chamado pelo
  `previewPlanTree.intersect(...)` — os campos
  `overlappingPlan`/`overlappingPlayer` continuam os mesmos.
  Verificado com `:core:compileJava` e os mesmos testes verdes. Fatia 38
  (`InputHandler`): no `commandLocalMine()`, a busca do minério (21 linhas:
  item pedido direto ou varredura do presente mais próximo, com fallback
  para wall ore) saiu para `findLocalOre(unit, item)` retornando o `Tile`
  — o `chosen` local era descartado após a busca. Verificado com
  `:core:compileJava` e testes verdes: `UniversalMiningTest` (2),
  `ModuleControlTest` (15), `UnitCommandTabletTest` (6). Fatia 39
  (`InputHandler`): no `drawBreakSelection()`, os loops de planos
  enfileirados para quebra (15 linhas: planos da unidade do jogador e, se
  `useSelectPlans`, os da seleção, filtrados por sobreposição com o
  `Tmp.r1` da área) saíram para `drawQueuedBreaking(useSelectPlans)`.
  Verificado com `:core:compileJava` e os mesmos testes verdes. Fatia 40
  (`InputHandler`): no `drawSelection()`, o texto de dimensões
  (21 linhas: fonte outline com escala/zeta trocados e restauração, label
  `WxH (area)` ao lado do mouse) saiu para
  `drawSelectionText(result, col2, x1, y1)`, chamado dentro do mesmo
  `if(withText)`. Verificado com `:core:compileJava` e os mesmos testes
  verdes. Fatia 41 (`InputHandler`) e avaliação de encerramento: no
  `removeSelection()`, os loops de remoção de planos enfileirados
  (20 linhas: planos da unidade e, com flush, os da seleção, filtrados
  pelo `Tmp.r1` da área) saíram para `removeQueuedPlans(flush)`. Leitura
  dos demais métodos grandes restantes (`createPlanLists` já tem 13
  linhas; desenho de seleção/plans e placement são de propósito único no
  estilo upstream) concluiu que não há outra fronteira limpa de valor
  proporcional — o restante do `InputHandler` fica como está, com os
  métodos nomeados por responsabilidade. Verificado com
  `:core:compileJava` e testes verdes: `ModuleControlTest` (15),
  `UnitCommandTabletTest` (6).
- **Onde:** `ui/fragments/HudFragment.java:342` (`build()` ~610 linhas; arquivo
  3.089 linhas, 221 `if`s); `ui/dialogs/PlanetDialog.java` (1.572 linhas, 170
  `if`s); `input/InputHandler.java` (2.798 linhas, 338 `if`s);
  `ui/dialogs/SettingsMenuDialog.java` (1.233 linhas)
- **Problema:** Mudar um botão do HUD exige ler/arriscar ~600 linhas de `build()`
  e testar qualquer pedaço exige montar a tela inteira. O custo aparece como
  regressão "sem relação" (ex.: botão que some depois de mexer no painel vizinho).
- **Correção mínima:** Extrair um painel por vez, pela tarefa — seguindo o
  padrão que o próprio arquivo já usa em métodos separados como
  `buildUpgradeNotice()` (`HudFragment.java:1021`). Não reescrever de uma vez.
- **Se não corrigir:** O custo por mudança de UI continua subindo e os testes de
  tela (§ `tests/`, ex. `CompactHudButtonsTest`) viram o único freio.

### F6 — `TestNewFeaturesMode` mistura cinco trabalhos numa classe

- **Status:** ✅ Resolvido em 2026-12-12 (4 fatias):
  1. *Toggles* → classe nova `TestFeaturePrefs.java` (chaves e comportamento
     idênticos); chamadores em `TestNewFeaturesMode` (2), `HudFragment` (11),
     `PerformanceFragment` (1).
  2. *Geração de terreno/minérios* → classe nova `SandboxTerrain.java`
     (~340 linhas movidas: `paintBiomes` + floors, corpos líquidos,
     `paintFloorBlob`, camadas fixa/diária de minérios, walls/wall ores,
     `isProtected`, constantes `showcaseSeed`/`groundOres`/`wallOres` e a API
     pública `oreBlocks`/`dailyOreSeed`/`placeFixedOreLayers`/
     `placeDailyOreLayers`); `generateFourPlayerSector` fica na classe antiga
     e chama a nova via métodos package-private. Chamadores de teste
     atualizados para `SandboxTerrain.*`.
  3. *Ferramentas de construção* → classe nova `EnemyBuildTool.java` (~190
     linhas: estado `enemyTeam`/`enemyBlock`/`enemyRemoving`/`playerBuildBlock`,
     chave `enemyBuildMenuKey`, `enemyTeams`/`enemyBlocks`,
     `armPlayerBuildBlock`/`togglePlayerBuildBlock`/`queuePlayerBuild`,
     `armEnemyBlock`/`disarmStructureTools`/`placeEnemyBuilding`/
     `removeEnemyBuilding`/`clearEnemyBuildings`). Dependências que ficam na
     classe antiga (`active()`, `playerUnit()`) são chamadas qualificadas.
     Qualificadores atualizados em `NovidadesSave`, `SettingsMenuDialog`,
     `TestFeaturesCatalogDialog`, `HudFragment` (~25 pontos) e nos testes
     `TestModeBuildTest`/`TestNewFeaturesModeTest`.
  4. *Waves* → classe nova `WaveSetup.java` (constantes `waveSpacing`/
     `waveDifficulty`, campo `wavesStarted`, `beginWaves`/
     `configureWaveRules`/`airWaveGroups`). Qualificadores atualizados em
     `NovidadesSave`, `ModuleTestSetupDialog`, `HintsFragment`, `HudFragment`
     e testes. `selectedType`/`setupOpen` ficaram deliberadamente na classe
     de sessão: são estado do menu de setup, junto de `openSetup`/
     `selectUnit`/`spawnMono`, que também ficaram.
  Verificado com `:core:compileJava` e testes verdes a cada fatia:
  `TestNewFeaturesModeTest` (26), `TestModeBuildTest` (11),
  `NovidadesSaveTest` (8), `CompactHudButtonsTest` (4), `PlanetDrillTest` (1).
  A classe original caiu de 1.293 para ~637 linhas (bootstrap de sessão,
  geração do setor 4-jogadores, spawn/seleção de casco e o cluster morto
  `generateShowcase` abaixo).
  **Resíduo removido:** o cluster morto `generateShowcase` + helpers
  exclusivos (`paintAlienPatches`, `decorate`, `boulderFor`, `placeVents`,
  `clearProtectedAreas`/`clearArea`, ~197 linhas, sem chamador no
  repositório) foi apagado em 2026-12-12; a classe ficou com ~440 linhas.
  Verificado com `:core:compileJava` e `TestNewFeaturesModeTest` (26) +
  `TestModeBuildTest` (11) verdes.
- **Onde:** `game/TestNewFeaturesMode.java` (1.293 linhas, ~70 métodos): geração
  de mundo (`paintBiomes`, `placeOreFields`, `scatterWallOres`…), ondas
  (`beginWaves`, `airWaveGroups`), ferramenta de construção inimiga
  (`placeEnemyBuilding`, `clearEnemyBuildings`), overlay/toggles de performance
  (`setPerfOverlay`, `setAlwaysActive`, `setBuildMultiplier`) e diálogo de setup
  (`openSetup`, `selectUnit`).
- **Problema:** Qualquer feature nova da sandbox toca a mesma classe e conflita
  com as outras quatro áreas; os toggles de performance (que afetam o jogo
  inteiro) moram no mesmo arquivo da pintura de biomas.
- **Correção mínima:** Extrair por tarefa ao tocar nos pontos: `OrePlacement`,
  `WaveSetup`, `EnemyBuildTool`, `PerfOverlay`. O arquivo está no WIP atual —
  extrair enquanto está aberto custa menos que depois.
- **Se não corrigir:** A sandbox vira o arquivo mais conflitado do repositório.

### F7 — `catch` vazios no carregamento escondem a causa do erro

- **Status:** ✅ Pontos nomeados resolvidos em 2026-12-12 —
  `SaveVersion.readDataPatches` agora loga aviso com o planeta padrão +
  `Log.err(e)` ao falhar ao ler o planeta das regras do save (comportamento
  inalterado: mantém o planeta padrão); `ContentParser.resolve()` loga a
  causa (`Failed to load class '<base>': <e>`, via `warn()` com contexto de
  arquivo/mod) quando os dois classloaders falham, antes de cair para o
  tipo padrão/erro existente. Verificado com `:core:compileJava` e testes
  verdes: `DataAssetTests` (4), `PatcherTests` (34), `TestNewFeaturesModeTest`
  (26). **Resta fora desta correção:** os demais ~45 `catch ignored`/vazios
  do `core` não foram auditados um a um — muitos são intencionais (ex.:
  `Schematics.java:593`, categorias opcionais com comentário); tratar caso a
  caso ao tocar nesses caminhos, não em lote.
- **Onde:** `io/SaveVersion.java:560-563`; `mod/ContentParser.java:1446`;
  totais no `core`: 47 `catch … ignored`, 17 blocos vazios
- **Problema:** (a) Se o JSON de regras do save está corrompido ou é de versão
  mais nova, o catch vazio troca o planeta para Quatia em silêncio — o save
  abre no planeta errado sem aviso. (b) No `ContentParser`, uma classe de mod
  que falha no `Class.forName` de fallback (linha 1446) some calada e o erro
  reaparece longe, como `NullPointerException` sem contexto.
- **Correção mínima:** Nos dois pontos, trocar o catch vazio por log com
  contexto (nome do save/mod + exceção). Não muda comportamento além do log.
- **Se não corrigir:** Suporte a bug de save/mod continua sendo adivinhação.

### F8 — Estado global mutável em `Vars` força reinício de JVM por teste

- **Onde:** `Vars.java` (89 campos `public static` mutáveis + 50 `final`,
  importado via `import static orbital.Vars.*` em dezenas de arquivos);
  `build.gradle:614-615` (`forkEvery = 1` — *"fork every test so mods don't
  interact with each other"*)
- **Problema:** Cada um dos 130 arquivos de teste paga um boot de JVM novo
  porque o estado global vaza entre testes. É o custo de suíte mais lento do
  projeto, pago toda rodada.
- **Correção mínima:** Sem big-bang: regra daqui pra frente — código novo do
  Orbital não ganha campo em `Vars`; dependência nova entra por
  parâmetro/construtor. O `forkEvery` sai quando o estado parar de vazar, não
  antes.
- **Se não corrigir:** Tempo de suíte continua crescendo com cada teste novo.

---

## 3. Nice to have

### F9 — Overrides da `InterplanetaryDrill` divergem da classe pai

- **Status:** ✅ Resolvido em 2026-12-12 — template method na pai:
  `drillToggleText()` agora delega a `drillStateText()` (hook novo; `null` =
  rótulo padrão activate/deactivate) e `drillToggle()` chama o hook novo
  `onDrillToggled()` após inverter `active`. A filha só sobrescreve os hooks
  (`drillStateText` com cooldown/running, `onDrillToggled` reiniciando
  `activeTimer`) — comportamento idêntico nos dois drills. `drillCanToggle`,
  `addDrillStatus` e `revealValue` continuam overrides pelos hooks já
  existentes. Verificado com `:core:compileJava` e testes direcionados verdes:
  `PlanetDrillTest`, `NewBadgeTest.planetaryDrillReactivatesAndBattleRoyalePaysDaily`,
  `AdvancedGraphicsSettingsTest.planetDrillPopupKeepsIconsBesideNames`.
- **Onde:** `world/blocks/production/PlanetDrill.java:85,90,95,105` vs
  `InterplanetaryDrill.java:77,86,91,103` (ambos no WIP atual: +100/+152 linhas)
- **Problema:** `drillToggleText`/`drillCanToggle`/`drillToggle` divergem
  apenas pela lógica de cooldown, reimplementada na filha. Se a pai ganhar um
  status/texto novo, a filha não ganha — em silêncio. (Verificado: `performScan`
  já chama `super` corretamente; o problema é só nesses overrides.)
- **Correção mínima:** Template method na pai — a filha responde só o cooldown
  (`cooldownSeconds()`/`cooldownEndsAt`) e a pai monta texto e status.

### F10 — Backend Vulkan paralelo, não ligado: decisão pendente

- **Status:** ✅ Decidido em 2026-12-12: **congelar como experimental** —
  manter o código, não ligar nem remover. O congelamento ficou explícito no
  javadoc de `VulkanBackend` (desktop): não ligar `rendererWired()` nem
  remover a opção nas configurações até o defeito de renderização em jogo
  real (registrado em 2026-11-10: retângulos coloridos numa máquina com
  Vulkan) ser reproduzido/corrigido numa máquina Vulkan-capable e as suítes
  com janela passarem lá. A UI já é honesta nesse interim: mostra
  available/unavailable pela sonda de hardware e o launcher resolve para
  OpenGL com log. Verificado com `:desktop:compileJava` (exit 0; comentário
  apenas, sem mudança de comportamento).
- **Onde:** `desktop/src/orbital/desktop/vulkan/gl/VulkanGL20.java` (2.978
  linhas) implementa o contrato `GL20` em paralelo ao backend OpenGL do Arc;
  `VulkanBackend.java:47` — `rendererWired()` retorna constante `false`
  (confirmado por `VulkanBackendSelectionTest.java:57`), logo a preferência
  "vulkan" nas configurações nunca ativa o backend; sem ICD Vulkan,
  `build.gradle:624-631` faz as suítes se pularem sozinhas.
- **Problema:** Toda mudança na API de desenho precisa existir em dois lugares,
  e um dos caminhos roda quase sem rede de segurança. Detalhes em
  `RELATORIO_REFATORACAO_CODIGO_MORTO.md` §3.
- **Correção:** Decisão explícita: promover a padrão e aposentar o outro
  caminho, ou congelar como experimental. Manter os dois "por garantia" é o
  custo permanente.

### F11 — File logger imprime stack trace por linha quando a escrita falha

- **Status:** ✅ Resolvido em 2026-12-12 — na primeira `IOException` ao escrever
  em `last_log.txt`, o handler marca `failed`, restaura o `Log.logger`
  anterior e emite um único aviso `err` ("Failed to write log file, disabling
  file logger: …") pelo handler restaurado, em vez de `printStackTrace()` por
  linha. Verificado com `:core:compileJava` (exit 0); não há teste para o
  file logger.
- **Onde:** `Vars.java:493-499` (captura `IOException` do `last_log.txt` e faz
  `e.printStackTrace()`)
- **Problema:** Com disco cheio ou pasta sem permissão, cada linha de log vira
  um stack trace no stderr, inundando a saída e escondendo o erro original.
- **Correção mínima:** Na primeira falha, desligar o file logger e emitir um
  aviso único.

### F12 — 350 TODOs, e vários são dúvidas sobre bug — não backlog

- **Status:** ✅ Triagem concluída em 2026-12-12 em
  `docs/TRIAGEM_TODOS_2026-12.md` (344 TODOs em `core/src`/160 arquivos,
  classificados em 4 tiers: 16 de bug concreto/crash plausível — destaque
  para a família `ControlPathfinder` T1–T3, cuja guarda de índice está
  comentada fora, e o `!IMPORTANT!` de reações de líquido em
  `BuildingComp.java:1025` —, 5 de performance nomeada, 9 de gambiarra
  consciente e o restante cosmético/melhorias futuras). Nenhum código foi
  alterado; os itens viram issues/decisões nas próximas rodadas.
- **Onde:** 160 arquivos com TODO no `core/src`; concentração:
  `maps/planet/ErekirPlanetGenerator.java` (21), `ai/ControlPathfinder.java`
  (20), `content/Blocks.java` e `entities/comp/BuildingComp.java` (14 cada)
- **Problema:** Exemplos que são pergunta aberta de bug, não melhoria:
  *"how can index out of bounds happen?"*, *"what if clusters are null for
  thread visibility reasons?"* (`ControlPathfinder.java:435,457`). TODO de
  dúvida apodrece junto com o código que ele questiona.
- **Correção mínima:** Uma triagem: dúvida/thread/crash → issue com caso
  concreto; melhoria futura → issue ou deleção. Sem tocar no código.

### F13 — `ServerControl` concentra console, comandos e ciclo de vida

- **Status:** ✅ Resolvido em 2026-12-12 (6 fatias) — fatia 1: `registerCommands()`
  (~900 linhas, 38 comandos) quebrada em 6 métodos temáticos no mesmo
  arquivo, na ordem de registro idêntica (`registerLifecycleCommands`,
  `registerHostCommands`, `registerAssetCommands`, `registerGameCommands`,
  `registerModerationCommands`, `registerPlayerCommands`), com
  `mods.eachClass(...)` mantido ao final de `registerCommands()`. Sem
  variáveis locais atravessando grupos (verificado). Verificado por diff
  (só entram chamadas/headers; nenhuma linha de comando mudou),
  `:server:compileJava` e `:server:dist` verdes; não há testes que
  exercitem o `ServerControl`. Fatia 2: o console de terminal saiu para a
  classe nova `ServerConsole.java` (campos `hasTerminal`/`lineReader`/
  `suggested`, `init()` chamado no mesmo ponto do `setup()` — depois de
  `registerCommands()`, para o completer conhecer os comandos —, o laço
  `inputLoop()` no lugar do campo `serverInput` e `handleCommandString`
  verbatim). Pontos religados: logger com redraw do prompt, thread
  "Server Controls", comando `yes` e entrada por socket. Verificado com
  `:server:compileJava` e `:server:dist`. Fatia 3: o ciclo de vida saiu
  para a classe nova `ServerLifecycle.java` (campos `lastMode`/
  `inGameOverWait`/`lastTask`, `onGameOver` — a guarda `!inGameOverWait`
  migrou do ponto de registro para dentro do método —, `play`/
  `cancelPlayTask` verbatim). Pontos religados: restauração de `lastMode`
  no `setup()`, registro do `GameOverEvent`, comando `host` (persiste
  `lastServerMode`), comando `gameover` e os 3 `cancelPlayTask()` dos
  comandos stop/host. Verificado com `:server:compileJava` (após corrigir
  imports de `Packets`/`WorldReloader`/`MapException`) e `:server:dist`.
  Fatia 4: o logger do servidor (atribuição do `logger` com redraw do
  prompt/file/socket + `formatter`, 35 linhas) saiu do `setup()` para
  `installLogger()`, chamado no mesmo ponto. O `setup()` caiu para ~217
  linhas. Fatia 5: o primeiro bloco contíguo de eventos do `setup()`
  (GameOver/WorldLoad/autosave+autopause no `Trigger.update`/socketConfig/
  Reset/Play — 72 linhas) saiu para `registerGameEvents()`, chamado no mesmo
  ponto; o `setup()` caiu para 146 linhas. Verificado com
  `:server:compileJava` e `:server:dist` nas duas fatias. Fatia 6 (fecha o
  `setup()`): as três extrações mecânicas restantes — `runStartupCommands(args)`
  (post de auto-save/startup commands), `initRulesFile()` (diretório de mapas
  customizados + criação/migração do `rules.hjson`) e `registerLoadEvents()`
  (`ServerLoadEvent`/`DataPatchLoadEvent`) — deixando o corpo do `setup()`
  com 70 linhas, só a cola entre as chamadas na ordem original. Verificado
  com `:server:compileJava` e `:server:dist`.
- **Onde:** `server/src/orbital/server/ServerControl.java` (1.524 linhas);
  mesmo padrão em `service/GameService.java:118` (`registerEvents` ~470 linhas)
- **Problema:** Servidor dedicado é uso menos frequente no projeto, por isso o
  achado fica por último; ainda assim, qualquer comando novo mexe no arquivo do
  ciclo de vida do servidor.
- **Correção mínima:** Extrair grupos de comandos em classes próprias ao tocar
  no servidor — não antes.

---

## Veredito e ordem sugerida

A base está saudável: cobertura de testes boa nas features do Orbital, nenhum
segredo commitado encontrado na varredura, zips locais corretamente ignorados
pelo git. A dívida que importa é curta:

1. **F1 + F2** — risco imediato (binário errado executado; crash sem rastro).
2. **Enquanto o WIP está aberto:** F9 (drills), F6 (`TestNewFeaturesMode`) e
   F3 (`Blocks.load()`) — são os arquivos em edição agora; extrair neles custa
   uma fração do custo depois do merge.
3. **Constantes de versão (F4)** na próxima vez que qualquer versão for subir.
4. **F10** é decisão, não código: sem ela, ~3.000 linhas ficam em manutenção
   dupla.

**Lean:** -0 linhas seguras sem decisão sobre F1/F10; desligando o updater
(F1, ~190 linhas) e resolvendo o backend Vulkan (F10, ~2.978 linhas):
**-3.100+ linhas possíveis**, sem contar a redução de conflitos de F3/F5/F6.
