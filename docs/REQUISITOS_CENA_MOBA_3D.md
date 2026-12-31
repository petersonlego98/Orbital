# Requisitos — cena 3D do modo MOBA (tema do jogo, formação, colisão, animação, tiros, torres e Núcleo)

> Em PowerShell, defina `$env:ORBITAL_ADB_DEVICE` com o endereço e a porta do aparelho de teste.

**Tipo:** levantamento de requisitos visuais e de formação
**Status:** R1 a R6 **implementados e validados em testes em 23/12/2026**; decisões do Péterson registradas na §5 e o que foi feito (com divergências) na §7. Falta a validação visual no aparelho.
**Data:** 22 de dezembro de 2026 (requisitos) / 23 de dezembro de 2026 (implementação)
**Fontes principais:** `core/src/orbital/graphics/g3d/MobaSceneRenderer.java`, `GroundUnitRenderer.java`, `GroundUnits3D.java`, `Models3D.java`, `Fx3D.java`, `VoyageGround.java`, `core/src/orbital/game/moba/MobaMatch.java`, `MobaRoster.java`, `MobaMode.java`, `MobaRuntime.java`, `core/src/orbital/ui/dialogs/MobaDialog.java`, `core/src/orbital/content/Blocks.java`, `tools/sprites_para_3d.py`, `docs/RELATORIO_MODO_MOBA.md`.

---

## 1. Objetivo

A cena 3D do MOBA ja roda e mostra a partida (camera orbital, chao por cores, estruturas em blocos e unidades com os modelos Tripo). Falta ela **parecer o jogo** e **dar sensacao de movimento e combate**. Este documento registra os seis requisitos pedidos pelo Péterson:

1. **R1** — usar os tiles e sprites 2D do jogo no ambiente (tema igual ao do jogo);
2. **R2** — minions andando em fila;
3. **R3** — nenhuma unidade colidindo com outra nem com torres e Núcleo;
4. **R4** — animacao das unidades para dar sensacao de movimento;
5. **R5** — tiros de cada unidade;
6. **R6** — torres usando as torres que ja existem no jogo e Núcleo como modelo 3D do nucleo com um `foreshadow` no topo.

### Fora do escopo

- Balanceamento (vida, dano, ouro, xp, tempos de respawn, ondas, itens, habilidades).
- Controles de jogador, loja, HUD de habilidades e rede (continuam na lista de pendências do `RELATORIO_MODO_MOBA.md` §6).
- Substituir o motor de regras por fisica do mundo real. O motor continua sem graficos e deterministico por semente; so ganha as regras de formacao (R2), colisao (R3) e eventos de disparo (R5) descritas aqui.
- Novos assets de terceiros: tudo sai dos sprites/modelos que o jogo ja tem, ou de modelos gerados deles pelas ferramentas do projeto.

---

## 2. Estado atual (conferido no codigo)

| Item | Hoje | Onde |
|---|---|---|
| Chao | Quads coloridos por tipo (`laneColor`/`jungleColor`/`baseBlue`/`baseRed`, xadrez por linha); parede e um bloco de cor com 1,6 de altura. Nenhuma textura ou sprite. | `MobaSceneRenderer.drawGround` / `colorFor` |
| Paredes | Blocos de cor (`wallTop`/`wallSide`). No setor real (`MobaRuntime`) a parede e o bloco `stoneWall`. | `MobaSceneRenderer.drawGround`, `MobaMode.generate` |
| Minions | `spawnWave` cria 3 melee + 3 ranged (+ cerco a cada 3 ondas, + super com inibidor caido) **no mesmo `p`** (`baseP = 1,0` azul / `L - 1,0` vermelho) e so espalha em `lateral = ((index % 6) - 2,5) * 0,45 ± 0,1`. Saem lado a lado e amontoados, nao em fila. | `MobaMatch.spawnWave` / `spawnMinion` |
| Colisao | Nao existe. Entidades tem `x, y, radius` (campeao 1,2; minion 0,8; acampamento 0,9; monstro 2,2; reforco 2,0; torre 1,8; inibidor 2,2; Nucleo 3,0), mas nada impede duas unidades no mesmo ponto nem uma unidade dentro de torre/Nucleo. O motor so para por alcance de alvo/estrutura. | `MobaMatch.Entity`, `update` |
| Animacao | `GroundUnitRenderer.drawModel` desenha a malha unica Tripo (corpo + contorno) parada; a unidade so translada e rotaciona. A versao por pecas (`draw(cam, unit, transform, aimYaw, aimBlend, recoil)`, `poseLegs`) existe, mas usa os modelos por sprite, nao os Tripo. | `GroundUnitRenderer.java` |
| Tiros | Dano instantaneo em `dealDamage`; nenhum projetil no motor nem na cena. `MobaRoster` guarda `damage`, `range` e `interval`. | `MobaMatch.dealDamage`, `MobaRoster` |
| Torres / inibidor / Nucleo | `drawStructures` desenha caixas coloridas por time com topo claro. No mundo viram blocos de parede (`copperWall`, `titaniumWall`, `surgeWall`, `plastaniumWall`, `phaseWall`). | `MobaSceneRenderer.drawStructures`, `MobaRuntime.blockFor` |
| Assets 3D de blocos disponiveis | Modelos de sprite do jogo em `core/assets/models/*.o3d`: `foreshadow`, `spectre`, `swarmer`, `segment`, `disperse`, `malign` (via `Models3D.sprite(nome)`). **Nao existe modelo 3D de nucleo** (`core-*`). | `core/assets/models/`, `Models3D.java` |
| Sprites 2D do setor | O setor real usa `Blocks.metalFloor` (rota), `Blocks.grass` (selva), `Blocks.metalFloorDamaged` (base) e `Blocks.stoneWall` (parede). Ha texturas `models/floor-*.png` usadas por `VoyageGround` (ex.: `floor-grass.png`, `floor-stone.png`), mas **nao** ha `floor-metal-floor*.png`. | `MobaMode.generate`, `VoyageGround.java` |

---

## 3. Requisitos

### R1 — Ambiente com os tiles e sprites 2D do jogo

**Problema:** o chao e as paredes sao cores chapadas; a cena nao lembra o cenario 2D do Orbital.

**Requisito:** rota, selva, base e paredes devem ser desenhadas com os sprites 2D do jogo, com a mesma leitura de tema do setor real:

- rota = sprite/tile de `metalFloor` (`metal-floor`);
- selva = sprite/tile de `grass` (`grass`);
- base = sprite/tile de `metalFloorDamaged` (`metal-floor-damaged`), com o time legivel (azul/vermelho);
- parede = sprite de `stoneWall` (`stone-wall`), mantendo a altura/volume atual (bloco extrudado texturizado ou parede com o sprite do jogo, nao um retangulo de cor);
- poco/fonte e marcadores podem continuar como marcas de cor, desde que discretos sobre o piso texturizado.

**Como (sugestao):** duas opcoes compativeis com o que ja existe:

1. **Texturas de piso tileaveis** `core/assets/models/floor-metal-floor.png` e `floor-metal-floor-damaged.png` geradas dos sprites 2D (mesmo caminho de `floor-grass.png`), desenhadas com um shader de chao proprio (como `ground3d`, de `VoyageGround`) ou com `VertexBatch3D` + textura e coordenadas UV repetidas por tile;
2. **Regioes do atlas** (`sprites.aatls`) desenhadas como quads texturizados por tile.

Para as paredes, usar o sprite `stone-wall` do atlas (ou gerar `models/stone-wall.o3d`/`.png` com `tools/sprites_para_3d.py`) e mante-lo alinhado a grade de tiles.

**Criterio de aceite:**

- na cena, rota, selva, base e parede sao reconheciveis pelos sprites do jogo, sem cores chapadas no piso;
- tiles repetem sem emenda visivel e na escala do tile do jogo (8 unidades de mundo = 1 tile);
- nenhum asset novo de terceiros; regras de licenca do projeto (`tools/asset_license_rules.json`) continuam passando;
- desempenho estavel no aparelho alvo (sem queda perceptivel de fps em relacao a cena atual).

---

### R2 — Minions andando em fila

**Problema:** todos os minions da onda nascem no mesmo `p`, lado a lado e sobrepostos, e avancam grudados.

**Requisito:**

- cada onda sai em **coluna**, um minion atras do outro, na mesma linha central da rota (`lateral` ≈ 0, no maximo um desvio pequeno e fixo);
- ordem da frente para tras: melee, ranged, cerco, super (o cerco/super protegem a retaguarda, como no genero);
- espacamento minimo entre centros consecutivos na rota (sugestao: `0,6` tile, ou seja, 4,8 unidades de mundo; ajustar ao raio do maior minion, 0,8 tile);
- a fila se mantem enquanto avancam: o de tras nao ultrapassa o da frente e para atras quando o da frente para para atacar;
- o time vermelho e o espelho exato (o `p` decresce a partir da base vermelha);
- reforcos (unidade unica) e campeoes nao entram na fila.

**Como (sugestao):** em `MobaMatch.spawnWave`, passar `p` por indice (`baseP + i * spacing` no azul, `baseP - i * spacing` no vermelho) e `lateral = 0` (ou `±0,15` alternado); em `thinkMinion`, limitar o avanco para manter uma distancia minima do minion aliado a frente na mesma rota (gap de fila). Verificar espaco na base: 10 minions × 0,6 = 6 tiles, cabe entre o `baseP` e o Nucleo (raio 3,0) — conferir na rota do meio (comprimento 73,54).

**Criterio de aceite:**

- teste no motor: numa onda completa, para cada time/rota, o `p` dos minions e estritamente crescente (azul) ou decrescente (vermelho) com diferenca ≥ espacamento;
- nenhum par de minions aliados da mesma rota mais proximo que o espacamento minimo durante o avanco;
- a partida completa com bots (semente 42) continua terminando.

---

### R3 — Unidades nao colidem entre si nem com torres e Núcleo

**Problema:** nao ha colisao: unidades se atravessam e passam por cima de torres e Núcleo.

**Requisito:**

- **unidade × unidade:** a distancia entre centros de duas unidades quaisquer (aliadas ou inimigas: minions, campeoes, acampamentos, monstros, reforcos) nunca fica abaixo da soma dos raios; a separacao e suave (empurrao) e deterministica, sem tremor;
- **unidade × estrutura:** torre, inibidor e Núcleo sao obstaculos com o raio que ja existe no motor (torre 1,8; inibidor 2,2; Nucleo 3,0 tiles). Nenhuma unidade entra nesse raio; quem vai atacar para na borda e ataca de la (alcance continua valendo);
- **prioridades:** a estrutura nunca e empurrada; campeoes e monstros tem peso maior que minions (um minion nao empurra um campeao para dentro de uma torre); unidade sem para onde ir simplesmente espera;
- **determinismo:** a resolucao usa ordem fixa (por `id`) e o resultado continua reproduzivel pela semente;
- vale tambem para as paredes do mapa (mesma regra de obstaculo), para nao atravessar muro.

**Nota de arquitetura (decidir na implementacao):** hoje `x, y` sao derivados de `p` e `lateral` por `map.walkerPos` (`placeOnLane`). A colisao pode ser resolvida (a) em `p`/`lateral` (fila + limite de aproximacao das estruturas pela rota), mais simples e compativel com o resto do motor, ou (b) em `x, y` livres com `p` recalculado como progresso. A opcao (a) tende a ser suficiente e menos invasiva; a (b) da mais liberdade para campeoes contornarem. Registrar a escolha no relatorio.

**Criterio de aceite:**

- teste no motor: depois de simular com bots, todo par de unidades tem distancia ≥ soma dos raios − ε, e nenhuma unidade fica dentro do raio de torre/inibidor/Nucleo/parede;
- nenhuma unidade fica presa sem conseguir atacar (sem deadlock): a partida com bots termina;
- visualmente, na cena, os modelos nao se atravessam.

---

### R4 — Animacao das unidades

**Problema:** as unidades deslizam paradas, sem sensacao de movimento.

**Requisito:** dar sensacao de movimento mantendo o modelo Tripo (`unit3d-*`), sem voltar aos modelos por sprite:

- **em movimento:** oscilacao de passo (bob vertical e leve balanco lateral) na cadencia proporcional a velocidade real; inclinacao leve na curva; para tanques, rolagem/afundamento sutil do chassi; para hover, flutuacao mais lenta e suave; para unidades de pernas, alternancia de inclinacao/bob que lembre a passada;
- **parada:** pose neutra, sem oscilacao (no maximo um respiro muito discreto);
- **atacando:** recuo/coice no momento do disparo (ligado ao evento de tiro de R5);
- **sem custo de motor:** a animacao e do render (tempo global + `id` da entidade + velocidade), nao muda posicao/hp/regras;
- opcional: poeira/rastro discreto ao andar e faisca curta no disparo, via `Fx3D`.

**Como (sugestao):** estender `MobaSceneRenderer.drawUnits`/`GroundUnitRenderer` com um metodo que recebe o estado de animacao (velocidade, tempo, recuo) e aplica transformacoes no `Mat3D` antes de `drawModel`; a velocidade vem de `(x, y)` atual contra a posicao do quadro anterior (ou do proprio motor, `speed` quando se move).

**Criterio de aceite:**

- unidade parada fica estavel; em movimento oscila de forma visivel e coerente com a direcao;
- tipos diferentes (mech, tank, hover, crawl) tem animacoes distintas, ainda que sutis;
- o recuo aparece junto com o tiro;
- sem impacto perceptivel de desempenho.

---

### R5 — Tiros de cada unidade

**Problema:** o dano e instantaneo e invisivel; nao ha projetil, feixe ou recuo.

**Requisito:**

- toda unidade que ataca — minions T1, creeps T2, campeoes T4, monstros T5, reforcos e torres — mostra um **tiro** ao atacar;
- o tiro sai do ponto da arma/cano da unidade (offset por unidade, na frente do modelo, na direcao do alvo), nao do centro;
- o **tipo** do tiro segue a arma nativa da unidade no jogo (`content.unit(unit).weapons` → `Weapon.bullet`, `BulletType.sprite`, ex.: `laser`, `point-laser`), com uma tabela curada de reserva em `MobaRoster` para unidades cuja arma nao tenha sprite adequado;
- armas de energia/feixe usam `Fx3D.beam`; balas, misseis e obuses usam sprite de projetil (regiao do atlas ou modelo sprite) com trajetoria ate o alvo;
- a cadencia visual acompanha `interval` e o alcance `range` (o projetil leva um tempo curto compativel com a distancia, chegando junto com o dano);
- **fonte da verdade do dano continua no motor:** o motor registra o disparo (atacante, alvo, origem, tipo, tempo) e a cena so desenha; o dano continua sendo aplicado por `dealDamage` como hoje (a menos que o Péterson decida por dano no impacto — ver §5);
- torres tambem atiram (torre: 160 de dano, alcance 7,5, intervalo 1,0 s) com o tiro da torre escolhida em R6.

**Criterio de aceite:**

- teste de cobertura: toda unidade usada em `MobaRoster` (T1, T2, T4, T5) tem tiro definido (arma nativa ou regra padrao) — falha o teste se surgir unidade sem tiro;
- na cena, o tiro sai da origem e direcao corretas; nao ha tiro quando a unidade nao ataca;
- partida com bots roda sem erro e sem excesso de particulas (limite por quadro).

---

### R6 — Torres e Núcleo com assets do jogo

**Problema:** torres, inibidor e Núcleo sao caixas coloridas.

**Requisito — torres e inibidor:**

- usar as **torres que ja existem no jogo** (blocos de `Blocks.java`), com o modelo/sprite do jogo, em vez das caixas;
- o projeto ja tem modelos 3D de sprite de algumas torres (`Models3D.sprite`): `swarmer`, `spectre`, `foreshadow`, `segment`, `disperse`, `malign`; qualquer outro bloco pode virar sprite 2D do atlas;
- mapeamento por tier (sugestao, a confirmar em §5): torre 1 = `swarmer`, torre 2 = `spectre`, torre 3 = `foreshadow`; inibidor = bloco/torre do jogo com destaque de time;
- o time precisa ser legivel a distancia (tinta/anel/faixa azul ou vermelha), preservando o desenho do sprite;
- a torre gira para o alvo e recua ao atirar (R5);
- o `MobaRuntime.blockFor` continua coerente com o bloco escolhido para o espelho no mundo.

**Requisito — Núcleo:**

- o Núcleo deve ser um **modelo 3D do nucleo** do jogo (bloco `core-*`: `core-shard`, `core-foundation`, `core-nucleus`, `core-bastion`, `core-citadel`, `core-acropolis`). **Hoje nao existe `core-*.o3d` em `core/assets/models/`** — gerar a partir do sprite 2D com `tools/sprites_para_3d.py` (mesmo caminho dos modelos de torre) ou modelar;
- no topo do Núcleo, montar um **`foreshadow`** (o modelo `foreshadow.o3d` ja existe e ja e usado como arma no `ArachnusRenderer`), como coroa/torre do Núcleo, com a cor do time e brilho;
- ajustar o footprint usado por R3 e `unitTop` (barras de vida) ao novo tamanho.

**Criterio de aceite:**

- na cena, torres, inibidor e Núcleo sao reconheciveis como assets do jogo (nao caixas), com time legivel a distancia;
- o `foreshadow` aparece montado no topo do Núcleo dos dois times;
- os arquivos novos (`core-*.o3d`, `.png` se houver) entram nas regras de licenca do projeto e no teste de assets 3D;
- o Núcleo e as torres continuam respeitando o footprint de R3.

---

## 4. Validacao

- **Motor:** testes em `MobaMatchTest` para R2 (fila), R3 (colisao) e cobertura de R5 (tiro por unidade); `partidaCompletaComBotsTermina` (semente 42) continua passando; `MobaRuntimeTest` e `orbital.graphics.g3d.*` sem regressao.
- **Render (partes puras):** helpers de orientacao/escala/offset de tiro testaveis sem OpenGL.
- **Visual:** compilar `:android:assembleDebug`, instalar no aparelho `$env:ORBITAL_ADB_DEVICE` (`adb -s $env:ORBITAL_ADB_DEVICE install -r android/build/outputs/apk/debug/android-debug.apk`) — e no aparelho USB quando conectado, conforme `docs/ARTEFATOS_ANDROID.md` — abrir o modo MOBA e conferir R1 a R6 na tela.
- **Registro:** atualizar `docs/RELATORIO_MODO_MOBA.md` §6 a cada requisito concluido, dizendo o que foi feito e o que foi medido.

---

## 5. Duvidas a confirmar com o Péterson — **respondidas em 23/12/2026**

Respostas do Péterson: "1 sim, 2 core-fundation, 3 tinta, 4 bloqueio rigido pois todas as unidades atiram entao nem precisam colidir com empurrao, 5 quando o projetil chega, 6 sim".

1. **`foreshadow` no topo do Núcleo:** **sim** — o modelo `foreshadow` montado como coroa no topo do modelo do Núcleo, com a cor do time e brilho pulsante.
2. **Modelo do Núcleo:** **`core-foundation`** — modelo 3D gerado do sprite desse bloco (`core-foundation.o3d` + `.png`, nas regras de licença).
3. **Torres:** mapeamento por tier `swarmer` → `spectre` → `foreshadow`, inibidor = `foreshadow` maior; time marcado por **tinta** multiplicada sobre o modelo cinza.
4. **Colisao:** **bloqueio rigido**, sem empurrao — como todas as unidades atiram, elas nao precisam se empurrar; param atras/ao lado e contornam.
5. **Tiros:** o dano passa a ser aplicado **quando o projetil chega** (projetil real no motor).
6. **Fila:** **sim** — espacamento confirmado (ver divergencia em §7.3) e ordem melee → ranged → cerco → super.

---

## 6. Ordem sugerida de implementacao

1. **R1 — ambiente texturizado** (base visual; independente das regras);
2. **R6 — torres e Núcleo** (precisa gerar `core-*.o3d` e decidir o mapeamento das torres);
3. **R2 + R3 — fila e colisao** (mexem no motor; fazer juntos e com testes novos);
4. **R4 — animacao** (so render, usa a velocidade de R3/R2);
5. **R5 — tiros** (eventos de disparo no motor + desenho na cena; depende de R6 para o tiro das torres).

---

## 7. Implementacao e validacao (23/12/2026)

### 7.1 Arquivos tocados

| Arquivo | O que mudou |
|---|---|
| `core/assets/models/floor-metal-floor.png`, `floor-metal-floor-damaged.png`, `floor-stone-wall.png` | Atlas de piso 8x8 de 32 px gerados dos sprites 2D do jogo (rota, base, parede), no mesmo formato de `floor-grass.png`. |
| `core/assets/models/core-foundation.o3d`, `core-foundation.png` | Modelo 3D do bloco `core-foundation` (sprite extrudado) para o Núcleo. |
| `tools/asset_license_rules.json` | Regras de licenca de `core-foundation.o3d` e `core-foundation.png` (auditoria: 647 linhas, OK). |
| `core/src/orbital/graphics/g3d/MobaSceneRenderer.java` | Reescrito: chao/paredes texturizados, estruturas do jogo com tinta do time, Núcleo + `foreshadow`, animacao procedural, tiros, recuo. |
| `core/src/orbital/graphics/g3d/MobaShots.java` | Tabela curada da aparencia do tiro por unidade (T1, T2, T4, T5), torre por tier e reserva. |
| `core/src/orbital/game/moba/MobaMap.java` | `walkerPos` com normal suave nas curvas (`cornerBlend = 3f`), `Lane.lateralOf`, `fountainSlot` (5 lugares no poco), 6 covis em 3 pares espelhados. |
| `core/src/orbital/game/moba/MobaMatch.java` | Fila de saida da onda (`PendingWave` + `updateSpawnQueue`), bloqueio rigido (`laneMove`, `freeMove`, `blocked`, `freeLaneProgress`, `blockerLimit`, `closeInOnStructure`, `lateralLimit`), projeteis (`Projectile`, `attack`, `projectileSpeed`, `updateProjectiles`), caca de monstro pelos bots. |
| `core/src/orbital/ui/dialogs/MobaDialog.java` | `hidden()` descarta a cena (`scene3d.dispose()`), liberando texturas e lotes. |
| `tests/.../MobaMatchTest.java` | 16 testes (3 novos: fila, colisao, tiro/dano na chegada; os antigos ajustados a 6 covis, 13 estruturas por time e fila). |
| `tests/.../MobaLaneGeometryTest.java` | 3 testes novos da geometria das rotas. |
| `tests/.../MobaRenderMathTest.java` | 5 testes novos da matematica do render (`angleDelta`, `recoil`, `facing`). |
| `docs/REQUISITOS_CENA_MOBA_3D.md` | **24/12/2026:** R4 reforcado — pose de passada por tipo em `MobaSceneRenderer.animate` (mech, legs, tank, crawl, hover), inclinacao na curva (`lean` pela velocidade angular do `facing`), respiro discreto parado, escala do bob pelo tamanho da unidade, passo detectado com janela de 0,2 s (o motor roda a 30 Hz fixo, entao em telas mais rapidas a unidade nao "para" entre passos) e poeira nos pes ao andar (`drawDust`, `Fx3D.smoke`, 1 puff por passo ou 2 para tanque, nenhum para hover). Testes novos: `unidadeParadaFicaEstavel`, `unidadeAndandoOscilaDeFormaDiferentePorTipo`, `hoverFlutuaParadoEMaisForteAndando`, `curvaInclinaELeveERecuoPuxaOPitch` em `MobaRenderMathTest`. |

### 7.2 O que foi feito, por requisito

- **R1 — ambiente texturizado.** `MobaSceneRenderer.drawGround` usa um `VertexBatch3D` texturizado (1 coordenada de textura) e quatro atlas: rota `floor-metal-floor`, selva `floor-grass`, base `floor-metal-floor-damaged` (tingida de azul ou vermelho conforme a base mais proxima), parede `floor-stone-wall` (topo em altura 1,6 e faces laterais so nos lados que tocam tile mais baixo). Cada tile do mapa recebe uma celula 32 px do atlas escolhida por hash deterministico de `(x, y)` (o piso nao pisca entre quadros) e cobre exatamente 1 tile = 8 unidades de mundo. Poco e placas sob as entidades continuam como discos de cor discretos no piso (`drawMarks`).
- **R2 — fila.** `spawnWave` deixou de criar os minions de uma vez: cada onda vira uma `PendingWave` (lista na ordem melee → ranged → cerco → super) e `updateSpawnQueue` solta um minion por vez quando o anterior ja andou `fileSpacing` tiles a frente e o ponto de saida esta livre (`blocked`). Todos saem com `lateral = 0`. O teste `ondaSaiEmFilaNaLinhaDaRota` confere que a primeira onda sai inteira (6 por rota e por time = 36) e que a fila se mantem.
- **R3 — bloqueio rigido.** Sem empurrao: nenhuma unidade entra em outra nem no raio de torre/inibidor/Núcleo (raio + raio + folga de 0,25 tile). Nas rotas, `laneMove` tenta avancar, senao desvia de lado ate `lateralLimit(e) = 2,2 + raio + 0,3` tile (cerca de 3,3 para minions e 3,7 para campeoes), testando os dois lados e desempatando pela paridade do `id`; quando para na borda de uma estrutura inimiga e fica fora de alcance, `closeInOnStructure` aproxima de lado. Fora das rotas (campeoes, selva) `freeMove` contorna o obstaculo mais proximo seguindo pela tangente (`avoidDir`/`avoidTime`, 0,5 s de compromisso) e, se cercado, gira a direcao em passos de 35 graus ate achar saida. `walkerPos` arredonda a linha lateral nas curvas (`cornerBlend = 3f`, smoothstep entre a normal do segmento que chega e a do que sai), o que acabou com o salto que prendia os minions no canto da rota de cima. `fountainSlot` espalha os 5 campeoes no poco e `freeLaneProgress` acha o primeiro ponto livre da rota no nascimento.
- **R4 — animacao.** `drawUnits` mede a velocidade real por quadro (`x, y` contra o quadro anterior), acumula `phase` proporcional ao deslocamento e suaviza `moving` (0 parado, 1 andando). Por tipo de unidade (`GroundUnits3D.Unit.kind`): `mech` oscila em bob e rola de lado a lado; `legs` sobe em `|sin|` e rola; `tank` balanca devagar no pitch e no roll; `crawl` serpenteia em yaw; `hover` (usado pelo `elude`) flutua sempre, mais forte andando. O disparo aplica um recuo que empurra o modelo para tras ao longo da direcao (`recoil`, 0,28 s, queda quadratica) e inclina o pitch. A direcao (`facing`) mira o alvo enquanto `aiming`, segue a tangente da rota para tropas/reforcos, o centro do mapa para selva e o Núcleo inimigo para campeoes, com giro suavizado por `angleDelta`.
- **R5 — tiros.** O motor ganhou `Projectile` (dono, alvo, unidade, tipo, tier, origem, posicao, velocidade, dano, tempo). `attack` cria o projetil (cooldown do atacante comeca ali) e `updateProjectiles` avanca o projetil a cada passo e chama `dealDamage` **so quando ele alcanca o alvo** (ou descarta se o alvo morreu, se passou de 5 s ou se o alvo e um Núcleo ainda protegido). Velocidade por tipo: estrutura 16, campeao 14, minion 12, reforco e acampamento 11, monstro 10 tiles/s. Limite de 600 projeteis simultaneos; `shotsFired` conta os disparos. Na cena, `drawShots` desenha cada projetil como rastro (`Fx3D.beam`) + brilho na ponta, feixe mais largo e brilhante para armas de energia (`MobaShots.Style.beam`), clarão na boca do cano nos primeiros 0,09 s e um pulso de brilho na coroa de cada Núcleo.
- **R6 — torres e Núcleo.** Torres por tier: 1 = `swarmer`, 2 = `spectre`, 3 = `foreshadow`; inibidor = `foreshadow` maior; Núcleo = `core-foundation` com footprint de 6 tiles (escala 48) e um `foreshadow` montado no topo (escala 24, esticado 6x em Y). Todos desenhados sem luz e tingidos pela cor do time (azul `0.60, 0.80, 1.00`; vermelho `1.00, 0.58, 0.52`). Torres e inibidor giram para o alvo e recuam ao atirar. `towerTop`, `inhibitorTop` e `coreTop` (21,5) alimentam as barras de vida. `MobaRuntime.blockFor` nao mudou: o espelho no setor real continua com os blocos do jogo.

### 7.3 Divergencias em relacao ao documento (todas deliberadas, exceto onde indicado)

1. **Espacamento da fila: 1,7 tile em vez de 0,6** (confirmado como "sim" na pergunta 6). Com bloqueio rigido e raio 0,8, dois minions precisam de 1,6 tile entre centros para nao se sobrepor; 0,6 os deixaria um dentro do outro. A fila anda com 1,7 tile entre centros.
2. **6 covis de monstro, nao 5.** O covil central em (36, 36) fica exatamente sobre a rota do meio; com bloqueio rigido (monstro de raio 2,2) fecharia a rota. Os covis agora sao tres pares espelhados: (22, 46)/(50, 26) `reign`/`conquer`, (31, 18)/(41, 54) `corvus`/`collaris`, (32, 41)/(40, 31) `toxopid`/`reign` — o sexto covil reaproveita `reign` porque sao 5 unidades T5 para 6 covis. Consequencia: os pares nao tem sempre o mesmo monstro dos dois lados (a simetria do mapa e geometrica).
3. **Tiros sem o sprite nativo da arma.** O tiro e um feixe/brilho com cor e tamanho curados em `MobaShots` (por unidade e por tier de torre), nao o `Weapon.bullet.sprite` do jogo. A tabela cobre todo o elenco (o teste de cobertura falha se faltar unidade).
4. **Dano na chegada muda o balanceamento:** um projetil leva `distancia / velocidade` (ex.: 4,5 tiles a 12 tiles/s = 0,375 s) e se perde se o alvo morrer antes. A partida completa (semente 42) agora termina em 570 s com o azul vencedor (antes: 3600 s no limite, vermelho).
5. **Bots cacam monstro a partir do nivel 9** (ou quando nao ha acampamento vivo), e usam W e E antes de encarar o monstro; sem isso nenhum monstro era capturado em 3600 s e nao saia reforco.
6. **Tinta do time nas estruturas e no piso da base** (azul/vermelho) em vez de anel ou faixa.
7. **Texturas de piso `floor-metal-floor*.png` e `floor-stone-wall.png` geradas** porque o projeto nao tinha esses atlas (so `floor-grass`, entre outros).

### 7.4 Validacao medida em 23/12/2026

- `orbital.game.moba.MobaMatchTest`: 16 testes, 0 falhas. Partida completa (semente 42): `MOBA: 570s simulados (5695 passos), vencedor=azul, torres azul=3 vermelho=2, abates azul=14 vermelho=6, onda=19, reforcos=2`.
- `orbital.game.moba.MobaLaneGeometryTest`: 3 testes, 0 falhas (sem salto nas curvas, `lateralOf` inverte `walkerPos` fora da janela da curva, ponto fica dentro da faixa da rota).
- `orbital.graphics.g3d.MobaRenderMathTest`: 5 testes, 0 falhas (`angleDelta`, `recoil`, `facing` de campeao, de quem mira e de tropa).
- `MobaRuntimeTest`: 3 testes, 0 falhas.
- `orbital.graphics.g3d.*` (demais): 25 testes, 0 falhas.
- Suite completa (`:tests:test`): ver `docs/RELATORIO_MODO_MOBA.md` §4.
- **Nao validado:** a cena na tela (os testes rodam sem contexto OpenGL). O APK debug foi compilado e instalado em `$env:ORBITAL_ADB_DEVICE` para o Péterson conferir R1 a R6 visualmente.
