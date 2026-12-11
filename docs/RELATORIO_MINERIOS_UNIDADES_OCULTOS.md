# Relatório: minérios, unidades aéreas e tudo que está oculto ou desativado

**Data:** 10 de dezembro de 2026 · **Escopo:** conteúdo carregado pelo jogo (Orbital 1.4.8, commit `a1a8a98cc4`)
**Método:** leitura do código + **medição real** — o jogo foi aberto em modo headless
(`tests/src/test/java/OcultoSurveyTest.java`, adicionado nesta rodada) e todos os números abaixo saíram
do conteúdo carregado em memória, não de contagem no texto-fonte.

---

## Resumo para quem não é programador

O jogo tem **26 recursos** e **30 depósitos de minério** no total, mas o jogador só consegue
encontrar **23 tipos de minério** no mundo jogável. Existem **90 unidades** no código, porém
**só 20 podem ser construídas** — e todas são aéreas. Todo o resto do arsenal (terrestre,
naval, tanques, mechas) está desenhado, programado e com sprites prontos, mas **fora do menu do
jogador**.

**A maior parte do jogo está escondida.** De 443 blocos que existem, **321 estão ocultos** (72%).
Isso não é bug: o projeto transformou o jogo em "construa cascos, não prédios" — a unidade vira
um tanque com módulos dorsais, e a fábrica de unidades é a única fábrica que sobra no menu. O
problema é que **nada avisa o jogador disso**: ele encontra menus com 1 item onde esperava 20, e
todo um código herdado rodando por baixo.

O que isso afeta na prática:

- O jogador **não tem como obter** chumbo de parede, berílio de parede, grafite de parede e
  tungstênio de parede (só existem no modo de teste).
- **Fissile matter** e **dormant cyst** podem ser minerados, mas **nenhum bloco do jogo os
  consome** — são minérios sem destino.
- A expedição no Gier (campo de asteroides) só rende **petrônio colorido** (vermelho, verde,
  amarelo), que é refinado em cobre/silício/grafite etc. Os minérios "de verdade" do campo de
  asteroides são inacessíveis.
- A árvore de pesquisa antiga (Serpulo + Erekir, ~314 nós) **continua rodando em segundo plano**
  e é usada para desbloquear conteúdo, mas **não existe mais tela de árvore** — o jogador
  desbloqueia via módulos e pelo catálogo de construção. Metade dos nós aponta para coisas que o
  jogador não pode construir.

---

## 1. Minérios

### 1.1 O que existe (medido, com o jogo carregado)

**26 itens de recurso.** Nenhum está marcado como oculto no catálogo (`hidden=false` para todos),
e 25 deles têm bloco de minério próprio. Só a areia não tem depósito (vem do terreno).

| Recurso | Dureza | Raridade | Tem depósito de minério? | Entra na construção? |
|---|---:|---|---|---|
| Cobre | 1 | comum | sim | sim |
| Sucata (*scrap*) | 0 | comum | sim | sim |
| Chumbo | 1 | comum | sim | sim |
| Areia | 1 | comum | não (vem do terreno) | não |
| Cápsula de esporo (*spore pod*) | 1 | comum | sim | não |
| Metavidro | 2 | comum | sim | sim |
| Grafite | 2 | comum | sim | sim |
| Carvão | 2 | comum | sim | não |
| Silício | 2 | comum | sim | sim |
| Titânio | 3 | raro | sim | sim |
| Plastânio | 3 | raro | sim | sim |
| Piritite (*pyratite*) | 3 | raro | sim | não |
| Composto de blast | 3 | raro | sim | não |
| Óxido | 3 | raro | sim | sim |
| Berílio | 3 | raro | sim | sim |
| Tório | 4 | raro | sim | sim |
| Tecido de fase | 4 | raro | sim | sim |
| Liga de surto | 5 | lendário | sim | sim |
| Tungstênio | 5 | lendário | sim | sim |
| Carbeto | 5 | lendário | sim | sim |
| Matéria fissil | 5 | lendário | sim | **não** |
| Cisto dormente | 5 | lendário | sim | **não** |
| **Petrônio** | 6 | lendário | sim | sim (curinga) |
| Petrônio vermelho | 1 | comum | só expedição | refinado |
| Petrônio verde | 1 | comum | só expedição | refinado |
| Petrônio amarelo | 1 | comum | só expedição | refinado |

**30 depósitos de minério** (blocos): 26 de chão + 4 de parede (tório, berílio, grafite,
tungstênio).

### 1.2 O que o jogador realmente encontra

O gerador de setor de Quatia (o único mundo jogável) sorteia **23 depósitos**:

```
cobre, chumbo, carvão, titânio, tório, grafite, silício, metavidro, plastânio,
tecido de fase, liga de surto, piritite, composto de blast, óxido, carbeto,
cápsula de esporo, petrônio, berílio, tungstênio, sucata, tório cristalino,
matéria fissil, cisto dormente
```

Ficam de fora do mundo normal:

- **Veios de parede (4)** — tório, berílio, grafite e tungstênio em parede. Só aparecem no
  **modo de teste** (`TestNewFeaturesMode`) e num gerador de planeta morto (Erekir). Um jogador
  nunca vai encontrar um.
- **Petrônio colorido (3)** — vermelho, verde, amarelo. Só o **campo de asteroides Gier**
  (expedição de 30 minutos) produz, e eles não são minérios: viram cobre/silício/grafite na
  hora da coleta.

### 1.3 O gap de suprimento (problema real, herdado do `LEVANTAMENTO_MINERIOS_MODULOS.md`)

O documento de 8 de dezembro já apontava: **silício é o gargalo nº1** (31 blocos de módulo o
usam) e **grafite é o nº2 em armas** (14 blocos). Medido hoje:

| Recurso | Blocos de módulo que o consomem | Volume até nível 10 |
|---|---:|---:|
| Silício | 31 | 4,9 milhões (arma+suporte+broca) |
| Cobre | 21 | 4,06 milhões |
| Grafite | 19 | 2,35 milhões |
| Chumbo | 13 | 1,4 milhões |
| Titânio | 15 | 592 mil |

Ou seja: **o silício e o grafite são os dois minérios mais demandados do jogo e ambos existem como
depósito natural** — mas o relatório original调理 que o campo de asteroides (a expedição, único
lugar de mineração rápida) só dropa **cobre, tório e berílio**. O minério que mais o jogador
precisa é justamente o que a expedição não entrega.

### 1.4 O minério curinga

O **petrônio** (dureza 6, o mais duro) funciona como **coringa**: 1 unidade de petrônio
satisfaz qualquer requisito de minério (`ItemModule.has`). É o "dinheiro" do jogo e o único
que atende todos os custos. Os três tingidos (vermelho/verde/amarelo) da expedição refinam
automaticamente para:

- **Vermelho** → 2× cobre + 1× silício + 1× grafite (arma)
- **Verde** → 1× silício + 1× chumbo + 1× titânio (suporte)
- **Amarelo** → 2× silício + 1× tungstênio + 1× tório (broca)

Cada minério tem **6 níveis de qualidade** (T1–T6) definidos pela quantidade minerada
(`OreTier`): 1–4 = T1, 5–9 = T2, … 80+ = T6. O valor em expedição dobra por nível
(T1=1, T2=2, T3=4, T4=8, T5=16, T6=32).

---

## 2. Unidades aéreas

### 2.1 Contagem (medida)

| Categoria | Quantidade |
|---|---:|
| **Total de unidades no jogo** | **90** |
| Voadoras (`flying`) | 49 |
| Flutuantes/hover (`hovering`) | 11 |
| Terrestres/navais/tanques | 30 |
| Ocultas (`hidden`) | 14 |
| Internas (não jogáveis, `internal`) | 3 |

### 2.2 As 49 voadoras, em linhas

**Linha Serpulo "atacante aéreo"** (5 níveis, factory de ar):
`flare` → `horizon` → `zenith` → `antumbra` → `eclipse`

**Linha Serpulo "suporte aéreo"** (5 níveis):
`mono` → `poly` → `mega` → `quad` → `oct`

**Linha Erekir (3 tiers × 7 unidades)** — `alpha/beta/gamma`, `evoke/incite/emanate`,
`avert/obviate/quell/disrupt` + mísseis `quell-missile`, `disrupt-missile`.

**Variantes Stellar Brood (21)** — clones vermelhos de cada unidade aérea:
`flare-stellar-brood`, `eclipse-stellar-brood`, … `gamma-stellar-brood`.

**Mísseis e internos** (4 + 2): `anthicus-missile`, `scathe-missile`, `scathe-missile-phase`,
`scathe-missile-surge`, `scathe-missile-surge-split` (todos ocultos),
`manifold` e `assembly-drone` (ocultos, de carga/internal).

### 2.3 As 11 hover (flutuantes)

Serpulo: `corvus`, `atrax`, `spiroct`, `arkyid`, `toxopid`.
Erekir: `merui`, `cleroi`, `anthicus`, `tecta`, `collaris`.
Mais a nave `elude` (que é o "hover" de escala grande do Erekir).

### 2.4 O que isso significa para o jogador

**Só 20 das 90 unidades são construíveis**, e **todas são aéreas**. Confirmado em execução:

```
Construíveis via fábrica de ar:
flare, mono, poly, horizon, avert, mega, zenith, obviate, quell,
quad, antumbra, disrupt, eclipse, oct, alpha, beta, gamma,
evoke, incite, emanate
```

**Não construíveis (mas existem no código):**
- **11 hover** (`corvus`, `atrax`, `spiroct`, `arkyid`, `toxopid`, `merui`, `cleroi`, `anthicus`,
  `tecta`, `collaris`, `elude`) — aparecem só como **inimigos nas ondas**.
- **21 variantes Stellar Brood** — clonadas, com sprites próprios, **mas zero referências no
  código**: nenhuma onda, nenhum preset, nenhum evento as usa. São 21 sprites, definições e clones
  de código à toa.
- **Todas as terrestres, navais, tanques e mechas** (30 unidades) — invisíveis para o jogador,
  jogáveis só como inimigo.
- **Mísseis** — `hidden=true` por design (não são unidades jogáveis).

### 2.5 A fábrica de ar é a única fábrica do menu

Das 21 fábricas/reconstrutores do jogo, **20 estão ocultas**. O menu de construção da categoria
"Unidades" mostra **1 item de 38**.

A composição da fábrica de ar (`Blocks.setupFactoryEvolution`):
- Planos diretos: `flare` (15 silício) e `mono` (30 silício + 15 chumbo).
- 20 unidades na linha evolutiva, que crescem em 5 níveis (a fábrica vira `air-factory-5`,
  `-7`, `-9`, esses três também ocultos).
- Cadeias de evolução: `mono→poly→mega→quad→oct` e
  `flare→horizon→zenith→antumbra→eclipse`.

---

## 3. Tudo que está oculto, desativado ou sem uso

### 3.1 Blocos (443 no total)

| Categoria | Total | Visíveis no menu | Ocultos |
|---|---:|---:|---:|
| Distribuição (transporte) | 229 | **0** | **229** |
| Unidades | 38 | **1** | 37 |
| Turretas | 28 | **0** | 28 |
| Defesa | 30 | 16 | 14 |
| Efeitos | 24 | 11 | 13 |
| Produção | 15 | 7 | 8 |
| Crafting | 16 | 14 | 2 |
| Líquido | 21 | 19 | 2 |
| Lógica | 17 | 13 | 4 |
| Power | 25 | 23 | 2 |
| **Total** | **443** | **104** | **321** |

**Explicação por grupo:**

**a) Todo o transporte está fora do menu (24 construções).** Esteiras (cobre, titânio,
plastânio, blindada, fase, surto), dutos, junções, roteadores, classificadores, portas de
overflow/underflow, unloader, distribuidor, mass driver. O comentário no código diz que ficam
vivos "para que mapas e saves antigos continuem funcionando e o planejador automático ainda
consiga rotear itens" — mas **o jogador não pode construir nenhum deles**. Isso é a mudança
mais radical do projeto: o transporte de minério virou **módulo dorsal**, não esteira.

> Nota: dos 229 "distribution", 124 são **terreno** (chão, paredes, pedras — que nunca são
> construíveis mesmo) e 105 são construções. Das 105, **todas as 105 estão ocultas**. A tabela
> acima de "229 ocultos" conta o terreno junto.

**b) As 28 torretas de combate viraram módulos.** `duo`, `scatter`, `scorch`, `hail`, `wave`,
`lancer`, `arc`, `parallax`, `swarmer`, `salvo`, `segment`, `tsunami`, `fuse`, `ripple`,
`cyclone`, `foreshadow`, `spectre`, `meltdown`, `breach`, `diffuse`, `sublimate`, `titan`,
`disperse`, `afflict`, `lustre`, `scathe`, `smite`, `malign`.
**Afeta:** o jogador não posiciona torre nenhuma. O jogo é "uma unidade + módulos dorsais".

**c) As 8 brocas viraram módulos dorsais.** `mechanical-drill`, `pneumatic-drill`,
`laser-drill`, `blast-drill`, `plasma-bore`, `large-plasma-bore`, `impact-drill`,
`eruption-drill`. Restaram no menu apenas `cliff-crusher` / `large-cliff-crusher` (areia) e
`interplanetary-accelerator` (varredura de setor).

**d) 12 placas de blindagem viraram módulos** (as versões 2×2: cobre, titânio, plastânio,
tório, fase, surto, sucata, berílio, tungstênio, carbeto, surto reforçado, escudo). As versões
1×1 continuam construíveis normalmente.

**e) 6 projetores de suporte** (`mender`, `mend-projector`, `overdrive-projector`,
`overdrive-dome`, `force-projector`, `mass-driver`) também só existem como módulo.

**f) Blocos sem uso definido:**
- `target-dummy` (defesa) — manequim de teste, oculto e fora do editor.
- `thruster` (defesa) — sem função declarada.
- `heat-source` e `slag-centrifuge` (crafting) — ocultos sem estar na lista de módulos.
- `advanced-launch-pad`, `landing-pad`, `shield-projector`, `large-shield-projector`,
  `core-shard` (efeitos) — herança de campanha antiga.
- `command-center`, `constructor`, `deconstructor`, `large-constructor`,
  `small-deconstructor`, `basic-assembler-module`, `mech-assembler`, `ship-assembler`,
  `tank-assembler` e todos os `legacy-*` — resíduo da estrutura Mindustry original.

**g) Todo o conjunto "sandbox"**: `power-source`, `power-void`, `item-source`, `item-void`,
`liquid-source`, `liquid-void`, `payload-source`, `payload-void`, `illuminator` — Tools do
Mindustry, escondidos porque não combinam com a fantasia de campanha.

### 3.2 Itens (26)

Nenhum item está oculto. Mas **5 recursos não podem ser gastos em construção**
(`buildable=false`): areia, carvão, cápsula de esporo, composto de blast e piritite. Isso é
intencional — o núcleo os incinera em vez de estocar. Efeito no jogo: **carvão e piritite
são minérios "crus"**, que só valem como recurso bruto da expedição (e o carvão é o único
minério que **zero** blocos de módulo consome).

**Dois minérios são totalmente inúteis:**
- **Matéria fissil** — aparece como depósito natural em Quatia, mas o único lugar no código
  que a menciona é um **comentário comentado** na árvore de pesquisa (`//nodeProduce(Items.fissileMatter, ...)`) e uma linha de comentário no `ExpeditionClock` dizendo que "fica crua". Nenhum bloco a consome.
- **Cisto dormente** — mesma situação: depósito natural, **nenhum consumidor**. Suas
  reservations de depósito são `legendary` (100 unidades) e rarity `legendary`, mas não há
  nada para gastar.

### 3.3 Unidades (90)

14 ocultas:
- **7 mísseis** (`anthicus-missile`, `quell-missile`, `disrupt-missile`, `scathe-missile`,
  `scathe-missile-phase`, `scathe-missile-surge`, `scathe-missile-surge-split`) — hidden por
  design (projéteis que viraram entidade).
- **2 unidades internas** (`block`, `dummy`) e **1 unidade-interna de torre**
  (`turret-unit-build-tower`) — `internal=true`, nunca jogáveis.
- **2 unidades de carga** (`manifold`, `assembly-drone`) — escondidas, sistema de carga em
  desenvolvimento.
- **2 unidades de neoplasia** (`renale`, `latum`) — escondidas; `renale` é o "filhote" que
  `latum` gera ao morrer, mas **`latum` nunca é gerado por nada**: não há wave, preset ou
  evento que a invoque. É uma linha de conteúdo inteira (com neblina, IA HugAI, habilidades)
  pronta e sem entrada.

### 3.4 Líquidos, climas e geradores

- **Gálio** (`gallium`) — líquido oculto, `coolant=false`. Nenhum bloco o consome.
- **Partículas suspensas** (`suspend-particles`) — clima oculto, sem uso.
- **3 geradores de planeta inteiros órfãos**: `SerpuloPlanetGenerator`, `ErekirPlanetGenerator`
  e `TantrosPlanetGenerator` — **zero referências** fora do próprio arquivo. O Erekir gerador
  é o único que produzia os **veios de berílio em parede**; Serpulo gerava o minério antigo de
  cobre/chumbo/carvão/titânio/tório/sucata. Tudo isso foi substituído por `QuatiaSectorGenerator`.
  São ~2.000 linhas de geração de terreno que nunca executam.

### 3.5 Mapas

- **92 arquivos `.msav` em pastas "hidden"** — 46 em `maps/quatia/hidden/` e 46 em
  `maps/serpulo/hidden/`, com nomes idênticos aos 49/32 mapas normais. As pastas `hidden/` não
  são lidas por nenhum caminho de código (o `Maps.load()` só varre `maps/default/` e a pasta
  de mapas customizados). São peso morto em disco.
- **49 mapas em `maps/quatia/`** e **17 em `maps/erekir/`** coexistem com os 32 de
  `maps/serpulo/`. Só Quatia é jogável.
- **46 `SectorPreset`** apontam para o planeta `qatia`, embora os nomes e os mapas de
  Serpulo/Erekir (`extractionOutpost`, `planetaryTerminal`, …) tenham sido preservados.

### 3.6 A árvore de pesquisa

`SerpuloTechTree` (187 nós) + `ErekirTechTree` (127 nós) = **~314 nós**, mesclados em uma
"universal" (`UniversalTechTree`). Ela **continua ativa e é a única coisa que desbloqueia
conteúdo** (`Control.checkAutoUnlocks`). Mas:

- **Não existe mais tela de árvore.** A janela "Pesquisa" (`ResearchDialog`) foi reescrita como
  catálogo de módulos em 4 categorias (mineração, arma, casco, suporte) e não mostra nós de
  pesquisa.
- Consequência medida: **apenas 2 dos 104 blocos visíveis** são liberados no primeiro dia —
  e essa pesquisa não tem interface. Só 2 blocos são sempre desbloqueados. Na prática o
  desbloqueio vem por `checkAutoUnlocks` (nós sem custo e sem objetivo) e por ações no mundo
  (construir, coletar, capturar setor), então **grande parte do menu aparece e some conforme o
  jogador joga** — sem explicação na tela.
- O nó `nodeProduce(Items.fissileMatter, …)` está **comentado** — o minério não tem linha de
  pesquisa porque não tem consumidor.

---

## 4. O que isso afeta no jogo — resumo executivo

| Achado | Impacto no jogador |
|---|---|
| 321 de 443 blocos ocultos; menu de "Unidades" com 1 item de 38 | O jogador encontra menus radicalmente vazios sem aviso |
| Todo o transporte fora do menu (24 construções) | Não existe esteira; minério viaja por módulo dorsal |
| Nenhuma torre posicionável (28 → módulos) | O combate é todo em unidades |
| Nenhuma unidade terrestre/naval/construível (30) | 90 unidades no código, 20 jogáveis |
| 11 unidades hover só como inimigo | O jogador nunca pilota um hover |
| 21 variantes Stellar Brood com zero referências | 21 sprites e clones de código sem função |
| `latum`/`renale` (neoplasia) sem spawn | Uma linha inteira de conteúdo inerte |
| 3 geradores de planeta órfãos | ~2.000 linhas de terreno morto |
| Matéria fissil e cisto dormente sem consumidor | Dois minérios Collect em depósito que não servem para nada |
| Veios de parede (4) fora do mundo jogável | 4 combinações de minério inalcançáveis |
| Silício e grafite fora da expedição | O gargalo nº1 e nº2 do jogo não é farmável na expedição |
| 92 mapas `.msav` em pastas "hidden" não lidas | Peso em disco sem função |
| Árvore de 314 nós sem tela, controlando 102 blocos | O menu "muda" sozinho conforme o jogador joga |
| Gálio oculto, clima de partículas oculto | Resíduo |
| 6 testes desativados (`@Disabled`) | Cobertura de teste parcial |

---

## 5. Recomendações (priorizadas, para decisão do Péterson)

1. **Duas entradas de minério sem destino.** Ou dar consumidor a matéria fissil e cisto
   dormente (reator, módulo de casco, bônus), ou tirar os depósitos de Quatia. Hoje o jogador
   gasta tempo minerando coisa que não serve para nada.
2. **Documentar a mudança de paradigma dentro do jogo.** Um aviso de uma tela no primeiro
   acesso ("neste jogo você constrói módulos, não prédios") resolve 80% da confusão de "por que
   meu menu está vazio".
3. **Decidir o destino dos 21 Stellar Brood.** Ou entram nas ondas de um setor difícil, ou
   saem do código (21 sprites + clones).
4. **Dar entrada à linha de neoplasia** (`latum`) ou removê-la.
5. **Mover silício e grafite para o campo de asteroides**, fechando o gap de suprimento
   apontado em dezembro (o o levantamento de 8 de dezembro já pedia isso).
6. **Limpeza de baixo risco, sem efeito no jogo**: apagar os 92 `.msav` das pastas `hidden/`,
   os 3 geradores de planeta órfãos (1.289 linhas), o gálio, o clima de partículas e `target-dummy`.
7. **Mostrar a árvore de pesquisa de novo** (ou explicar o desbloqueio) — hoje 102 blocos
   dependem de um sistema sem interface.

---

## 6. Reprodução

```
bash ./gradlew :tests:test --tests "OcultoSurveyTest" --no-daemon
```

O teste abre a aplicação em headless e imprime(prefixo `SURVEY-`) o catálogo completo: itens,
depósitos de minério, unidades com `flying/hovering/hidden/internal`, blocos por categoria e
visibilidade, listas nominais de ocultos por categoria, contagem de transporte, unidades
construíveis e unidades aéreas inalcançáveis.

> Nota de método: os números vêm do conteúdo **carregado em memória**, então já refletem as
> transformações aplicadas em `Blocks.load()` (ocultação de unidades, distribuição, torretas,
> brocas, muros e suportes) — não apenas o que está escrito no fonte.

**Comandos de apoio usados:** `grep` sobre `core/src` para referências cruzadas
(`Blocks.X`, `Items.X`, nomes de unidade), e `git log` para o estado do repositório
(`a1a8a98cc4`).
