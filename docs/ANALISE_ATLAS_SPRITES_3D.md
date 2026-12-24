# Análise dos sprites 2D do jogo (atlas `core/assets/sprites`) para modelagem 3D

**Pedido (21/12/2026):** analisar os sprites 2D do jogo que estão em
`core/assets/sprites` para usá-los na criação de modelos 3D da batalha.

**Fonte:** `core/assets/sprites/sprites.aatls` e as páginas `sprites.png` a
`sprites5.png` — o atlas empacotado que o jogo carrega em execução. Tudo o que
está medido abaixo sai de `python tools/analise_atlas_sprites.py`, que lê o
formato binário AATLS e recorta as regiões das páginas. Nenhum asset foi alterado.

**Imagens de apoio** (em `docs/imagens/analise_atlas_3d/`):

- `prancha_batalha.png` — as 8 peças da batalha 3D recortadas do atlas.
- `prancha_unidades_aereas.png` — as 20 unidades aéreas.
- `prancha_torres.png` — as 28 torres.
- `prancha_misseis.png` — projéteis e mísseis.
- `prancha_categorias.png` — amostra das famílias do atlas.
- `referencias/<nome>.png` — recorte em 1024×1024 sobre fundo neutro, pronto
  para servir de imagem de entrada de um gerador 3D.

---

## 1. Resumo

1. **O atlas tem 5.620 regiões em 5 páginas**, com 5.529 nomes únicos e 91 nomes
   repetidos (só `ore-*` e `sector-*`, em duas páginas cada).
2. **O atlas não é igual aos sprites brutos de `assets-raw/sprites`.** Ele traz a
   arte final que o jogo desenha: contorno escuro e suavização vindos de
   `assets-raw/sprites_out/generated`. O `oct`, por exemplo, tem 336×364 e **66
   cores** no atlas, contra 330×358 e 5 cores no bruto. Para modelar, o recorte
   do atlas é a referência fiel.
3. **As peças da batalha 3D estão todas lá**, com as camadas: `malign` ocupa 25
   regiões (incluindo 12 `-outline`/`-heat`), `disperse` 15 (7 camadas),
   `foreshadow` 4, `swarmer` 3 e `segment` 3.
4. **Há material de sobra para melhorar a batalha:** 20 unidades aéreas (60 com
   as três variantes de time), 28 torres, 16 sprites de projéteis/mísseis e dois
   candidatos a inimigo fora do conjunto atual (`terminus-broodmother`, 512×512,
   e `assembly-drone`).
5. **`sprites2.png` está 97,3% ocupada.** O atlas está no limite: sprite novo
   exige página nova ou substituição.
6. **Os projéteis simples são silhuetas de uma cor** (`missile-large`,
   `mine-bullet`, `large-bomb`, `bullet`, `shell` e os `-back`) — o jogo os tinge
   em execução. São os mais baratos de virar modelo 3D com `plain` + tint.

---

## 2. Estrutura da pasta

| Arquivo | Tamanho | Regiões | Ocupação | Conteúdo |
|---|---|---|---|---|
| `sprites.aatls` | 182 KB | — | — | índice binário das regiões (formato AATLS v0) |
| `sprites.png` | 4096×4096 | 2.017 | 85,5% | blocos, unidades grandes, torres, ambiente |
| `sprites2.png` | 2048×2048 | 2.082 | **97,3%** | blocos, efeitos, itens, UI |
| `sprites3.png` | 4096×2048 | 389 | 54,0% | torres grandes (`malign-preview`, `disperse-preview`…), unidades |
| `sprites4.png` | 4096×4096 | 426 | 55,6% | destroços (`*-wreck*`) e arte grande |
| `sprites5.png` | 2048×2048 | 706 | 80,5% | demais blocos e UI |

Fora do atlas: `fallback/` (mesmo esquema em 12 páginas, para aparelhos sem
suporte), `planets/` (`erekir.png`, `serpulo.png`) e PNGs soltos de fundo/efeito
(`space.png`, `clouds.png`, `caustics.png`, `fog.png`, `noise.png`, `rays.png`,
`logo.png`, `block_colors.png` etc.).

### Formato do `sprites.aatls`

Lido do leitor do Arc (`TextureAtlasData`) e conferido byte a byte:

- `AATLS` (5 bytes) + versão `0` (1 byte);
- por página: 1 byte de controle de fim de arquivo, nome (UTF-8 com tamanho
  `short`), largura e altura (`short`), filtro mínimo e máximo (1 byte cada),
  wrap U e V (1 byte cada), número de regiões (`int`);
- por região: nome (UTF-8), `left`, `top`, `width`, `height` (`short` cada);
  opcionalmente 4 `short` de offset e 4 de tamanho original; opcionalmente
  splits e pads (4 `short` cada).

No atlas atual: filtros **nearest/nearest** (0/0) e wrap **clamp** (1/1) em todas
as páginas. As coordenadas são pixels com origem no canto superior esquerdo. A
região é o recorte do sprite com uma margem transparente do empacotador; o campo
`orig` guarda a tela original (ex.: `oct`: região 338×374, `orig` 400×400, offset
31,13, recorte real 336×364).

---

## 3. Inventário por categoria

Classificação aproximada pelos nomes (o atlas não guarda categoria):

| Categoria | Regiões | Exemplos |
|---|---|---|
| Demais sprites do mundo (blocos, unidades, ambiente, UI) | 2.018 | `advanced-launch-pad`, `assembly-drone`, `white-tree` |
| Piso metálico | 1.033 | `metal-floor`, `metal-floor-2-edge` |
| Ícone de bloco (UI) | 671 | `block-malign-full`, `block-foreshadow-full` |
| Destroço | 330 | `oct-wreck0..2`, `*-wreck*` |
| Runa | 220 | `rune-overlay`, `rune-overlay-crux*` |
| Ícone de unidade (UI) | 220 | `unit-oct-full`, `unit-oct-ui` |
| Minério | 180 | `ore-beryllium1..3` |
| Célula | 106 | `oct-cell`, `*-cell` |
| Fluido | 100 | `fluid-gas-0..` |
| Piso colorido | 96 | `colored-floor-*` |
| Contorno | 95 | `*-outline` |
| Camada superior | 78 | `*-top` |
| Brilho (`heat`) | 78 | `malign-mouth-heat`, `foreshadow-heat` |
| Personagem (UI) | 66 | `character-overlay*` |
| Item | 56 | `item-beryllium`, `item-coal` |
| Rachadura | 56 | `cracks-1-0` |
| Setor | 50 | `sector-aegis` |
| Tile de lógica | 49 | `tile-logic-display*` |
| Status | 40 | `status-burning`, `status-shielded` |
| Líquido | 33 | `liquid-container`, `liquid-router` |
| Botão (UI) | 26 | `button-disabled` |
| Prévia composta | 19 | `malign-preview`, `disperse-preview` |
| **Total** | **5.620** | |

Duplicados (91): só `ore-*` (minérios) e `sector-*` (setores), presentes em
`sprites.png` e `sprites2.png` — o mesmo nome existe nas duas páginas.

---

## 4. O que o atlas tem para a batalha 3D

![Peças da batalha no atlas](imagens/analise_atlas_3d/prancha_batalha.png)

### 4.1 Peças em uso hoje

| Região no atlas | Página | Região (L×A) | Original | Recorte real | Cores |
|---|---|---|---|---|---|
| `oct` | sprites.png | 338×374 | 400×400 | 336×364 | 66 |
| `oct-stellar-brood` | sprites.png | 342×378 | 400×400 | 340×368 | 66 |
| `oct-eclipse-herald` | sprites.png | 340×376 | 400×400 | 338×366 | 26 |
| `foreshadow` | sprites.png | 128×130 | 130×130 | 126×127 | 43 |
| `swarmer` | sprites.png | 66×66 | — | 64×64 | 55 |
| `segment` | sprites.png | 54×56 | 66×66 | 52×54 | 44 |
| `malign-preview` | sprites3.png | 160×158 | 162×162 | 158×155 | 50 |
| `disperse-preview` | sprites3.png | 116×128 | 130×130 | 114×125 | 49 |

Camadas disponíveis no atlas para as torres compostas:

- **`malign`** — 25 regiões: `malign-main`, `mouth`, `end`, `front-l/r`, `back-l/r`,
  `mid`, `spine-l/r`, os `-outline` de cada uma, os `-heat` de `mouth`, `front`,
  `back`, `mid` e `spine`, o `-preview` composto e os ícones `block-malign-full/ui`.
- **`disperse`** — 15 regiões: `mid`, `blade-l/r`, `side-l/r`, os `-outline`
  correspondentes, `blade-heat` e `mid-heat`, o `-preview` e os ícones.
- **`foreshadow`** — 4: sprite, `foreshadow-heat` e os dois ícones.
- **`swarmer`** — 3: sprite e os dois ícones.
- **`segment`** — 3: sprite e os dois ícones.

Para o casco, além dos três sprites principais: `oct-cell` (214×328), os
destroços `oct-wreck0..2` e `oct-stellar-brood-wreck0..2`, e os ícones
`unit-oct-full/ui`.

### 4.2 Candidatos a inimigo (unidades aéreas)

As 20 unidades aéreas base, cada uma com as variantes `-eclipse-herald` e
`-stellar-brood` (60 sprites):

![Unidades aéreas](imagens/analise_atlas_3d/prancha_unidades_aereas.png)

| Unidade | Recorte | Cores | | Unidade | Recorte | Cores |
|---|---|---|---|---|---|---|
| `mono` | 38×38 | 40 | | `mega` | 90×85 | 61 |
| `flare` | 46×45 | 42 | | `zenith` | 112×107 | 57 |
| `poly` | 50×55 | 54 | | `obviate` | 84×53 | 59 |
| `alpha` | 44×33 | 36 | | `quell` | 152×143 | 63 |
| `beta` | 52×42 | 51 | | `quad` | 208×200 | 66 |
| `gamma` | 60×57 | 60 | | `antumbra` | 216×237 | 70 |
| `evoke` | 52×51 | 49 | | `disrupt` | 225×233 | 64 |
| `incite` | 54×62 | 57 | | `eclipse` | 316×317 | 75 |
| `emanate` | 76×79 | 62 | | `oct` | 336×364 | 66 |
| `horizon` | 72×59 | 52 | | | | |
| `avert` | 88×88 | 63 | | | | |

Outros candidatos no atlas: `assembly-drone` (44×48, 48 cores) — o drone que já
existe no jogo 2D; `orbital-fragment` (78×70); `terminus-broodmother` (512×492,
3.059 cores) — arte pintada, não pixel art, tamanho de chefe; `dummy` (52×52).

### 4.3 Torres

![Torres](imagens/analise_atlas_3d/prancha_torres.png)

As 28 torres estão no atlas; nas compostas foi usado o `-preview`. As cinco que
a batalha já monta: `malign` (158×155), `disperse` (114×125), `foreshadow`
(126×127), `swarmer` (64×64) e `segment` (52×54). As outras 23 vão de `duo`
(32×33) a `smite` (154×153) — a lista completa está na prancha e no
`out/analise_atlas/catalogo.csv`.

### 4.4 Projéteis e mísseis

![Projéteis](imagens/analise_atlas_3d/prancha_misseis.png)

- **Silhuetas de 1 cor** (o jogo tinge em execução): `missile-large` (38×41) e
  `-back` (46×53); `missile` (20×18) e `-back` (20×28); `large-bomb` (38×38) e
  `-back` (64×64); `mine-bullet` (32×32) e `-back` (42×42) — a munição da
  `disperse`; `bullet` (20×28) e `-back` (20×40); `shell` (20×20) e `-back` (20×32).
- **Coloridos** (mísseis de unidade): `scathe-missile` (52×89), `disrupt-missile`
  (35×47), `quell-missile` (29×40), `anthicus-missile` (26×27).

A batalha 3D hoje não tem modelo de projétil: desenha tudo como partícula
(`Fx3D.glow` / `Fx3D.star` em `SpaceBattleRenderer`). O atlas dá silhueta pronta
para os seis formatos simples e para os quatro mísseis coloridos.

---

## 5. Pranchas e recortes

- `prancha_batalha.png` — 8 peças da batalha.
- `prancha_unidades_aereas.png` — 20 unidades aéreas.
- `prancha_torres.png` — 28 torres.
- `prancha_misseis.png` — 16 projéteis/mísseis.
- `prancha_categorias.png` — amostra de 16 famílias (bloco, item, status, runa,
  setor, piso, fluido, minério, rachadura, personagem, botão, árvore, chefe, drone).
- `referencias/` — `oct`, `oct-stellar-brood`, `oct-eclipse-herald`,
  `foreshadow`, `swarmer`, `segment`, `malign`, `disperse` e `assembly-drone`,
  cada um em 1024×1024 com o recorte do atlas sobre fundo neutro.

---

## 6. Recomendações para criar os modelos 3D

1. **Use o recorte do atlas como imagem de referência**, não o PNG de
   `assets-raw/sprites`: é o desenho que o jogo mostra, com o contorno e a
   suavização do pipeline. Os arquivos em `referencias/` já saem assim.
2. **Torres primeiro.** `malign`, `disperse` e `foreshadow` são as peças mais
   achatadas hoje; o atlas tem a planta, as camadas (`-outline` e `-heat`) e a
   prévia composta. Para separar as peças móveis, use os nomes das camadas como
   máscara: `malign` (`mouth`, `front`, `back`, `mid`, `spine`) e `disperse`
   (`mid`, `blade`, `side`).
3. **Inimigos:** `assembly-drone` é o drone que o jogo 2D já tem e resolve a
   lacuna do drone sem sprite; as unidades pequenas (`flare`, `mono`, `poly`,
   `alpha`) servem para inimigos comuns; `terminus-broodmother` é o maior sprite
   de unidade do atlas, mas é arte pintada (3.059 cores) e destoa da pixel art do
   resto — decisão de arte.
4. **Projéteis:** os seis formatos de silhueta de 1 cor são os mais fáceis —
   malha simples + `Models3D.plain` com tint por arma, como o Oct já faz com o
   `drone`. Os quatro mísseis coloridos já têm paleta pronta.
5. **Orçamento do atlas:** `sprites2.png` está em 97,3%. Qualquer sprite novo
   exige página nova ou substituição — se os modelos 3D não forem para o atlas
   (e não são, ficam em `core/assets/models`), isso não é problema; o aviso vale
   para sprites 2D novos.
6. **O que o atlas não tem:** modelo de portal, artefato, ruína nem rochas —
   essas peças da batalha 3D continuam sem referência 2D no jogo (as rochas são
   procedurais e o resto veio de modelos Tripo).

---

## 7. O que não foi verificado

- **Não abri o jogo**; a leitura do atlas é do arquivo (`sprites.aatls` e
  páginas). A conferência visual foi feita nas pranchas geradas.
- **A classificação por categoria é aproximada** (regras por nome): o formato do
  atlas não guarda categoria. Os 2.018 "demais sprites do mundo" misturam
  blocos, unidades, ambiente e UI.
- **Não olhei os 5.620 recortes um a um**; as pranchas cobrem as peças da
  batalha, as 20 unidades aéreas, as 28 torres, os 16 projéteis e uma amostra de
  categorias. O `catalogo.csv` traz todos os nomes, posições e tamanhos.

---

## 8. Como reproduzir

```bash
python tools/analise_atlas_sprites.py
```

Relê `sprites.aatls` e as páginas, reimprime as tabelas e regrava as pranchas,
as referências e `out/analise_atlas/catalogo.csv`. O script só lê o atlas; a
única escrita é em `docs/imagens/analise_atlas_3d/` e `out/analise_atlas/`.
