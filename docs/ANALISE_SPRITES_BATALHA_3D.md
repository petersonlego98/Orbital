# Análise dos sprites 2D para modelagem 3D da batalha

> **Nota (21/12/2026):** esta análise partiu dos sprites brutos de
> `core/assets-raw/sprites`. A fonte pedida é o atlas empacotado em
> `core/assets/sprites`; a análise desse atlas está em
> [ANALISE_ATLAS_SPRITES_3D.md](ANALISE_ATLAS_SPRITES_3D.md). As medidas das
> peças e dos modelos 3D deste documento continuam válidas.

**Pedido (21/12/2026):** analisar os sprites 2D que servem de referência para criar
modelos 3D e melhorar as batalhas 3D.

**Escopo:** os sprites 2D que a batalha espacial 3D (`SpaceBattleRenderer` /
`SpaceBattle`) usa ou que são candidatos diretos a ela. Nenhum código de jogo nem
asset foi alterado. Tudo o que está medido abaixo sai de
`python tools/analise_sprites_3d.py`, que relê os PNGs e os cabeçalhos `.o3d`.

**Imagens de apoio** (em `docs/imagens/analise_sprites_3d/`):

- `prancha_sprites.png` — os 8 sprites principais recortados e ampliados.
- `prancha_modelos_atuais.png` — os renders de conferência dos modelos 3D que já existem.
- `referencias/<nome>.png` — cada sprite no seu recorte, ampliado em 1024×1024 sobre
  fundo neutro, pronto para servir de imagem de entrada de um gerador 3D.

---

## 1. Resumo em sete achados

1. **A batalha 3D usa só 6 sprites 2D como origem de modelo:** o casco `oct` (e duas
   variantes de textura) e cinco torres — `malign`, `foreshadow`, `disperse`,
   `swarmer` e `segment`. Todo o resto (portal, artefato, ruína, drone, rochas) não
   tem sprite 2D.
2. **Os sprites são vistas de topo ortográficas.** Eles dão planta, paleta e
   simetria, mas não dão altura, lateral, traseira nem base. Qualquer modelo 3D
   precisa inventar esses dados — e o que foi inventado até agora é a principal
   fraqueza.
3. **As torres atuais são quase placas.** Medido nos `.o3d`: `foreshadow` tem 7,1%
   de altura em relação à planta, `disperse` 21,3% e `malign` 29,1%. No campo de
   batalha a `foreshadow` mede 3,04 de comprimento e apenas **0,22 de altura**.
4. **A paleta é fechada e minúscula:** 4 ou 5 cores chapadas por sprite, sempre em
   pares claro/escuro de mesma área (luz pintada da esquerda para a direita). O
   shader ilumina essa textura de novo — o resultado é sombreamento duplo.
5. **A textura é projeção de cima.** As paredes laterais herdam a cor do texel de
   borda (`textura_estendida`), por isso o casco do Oct parece um bloco esticado em
   vez de uma nave com laterais próprias.
6. **O 2D tem peças articuladas que o 3D não reproduz.** `malign` é montada com 5
   partes que se movem (boca, frente, trás, meio, espinha) e `disperse` com 3
   (lado, meio, lâmina). No 3D cada torre é uma malha única que gira inteira.
7. **O drone inimigo não tem sprite 2D.** É um modelo de conceito externo, sem
   textura (só tint), enquanto o resto da batalha usa sprites do jogo. É o elemento
   que mais destoa do conjunto.

---

## 2. Como a batalha 3D transforma sprite em modelo

O caminho, lido no código:

| Etapa | Arquivo | O que faz |
|---|---|---|
| Sprite 2D | `core/assets-raw/sprites/...` | arte de topo, 4–5 cores |
| Extrusão ou Tripo | `tools/sprites_para_3d.py`, `tools/tripo_para_sprite.py` | gera malha, deita o modelo (frente = topo do sprite), estica X/Y até a caixa do sprite, aplica o sprite projetado de cima e a cor da borda estendida |
| Conversão | `tools/modelos_para_jogo.py` | reduz triângulos, grava `.o3d` (posição, UV, normal, oclusão) e o PNG da textura |
| Jogo | `Models3D` / `Model3D` | carrega `.o3d`; `sprite(nome)` usa o PNG do sprite como textura pixelada; `variant` reaproveita a malha com outro PNG; `plain` usa textura branca e cor por tint |
| Batalha | `SpaceBattleRenderer` | desenha o Oct com `Kind.oct.size = 11`; cada torre é posicionada no topo do casco (`topAt`) e escalada por `gun.size × 0,8 × 11` |

Convenções que o modelo precisa respeitar (`Model3D` e `modelos_para_jogo.py`):

- centrado na origem, **maior lado = 1**;
- **+Y para cima**, **frente da nave para −Z**;
- o sprite 2D aponta para cima, então o topo do sprite = proa;
- o shader (`model3d.frag`) aplica sol, sombra, até 4 luzes e **glow nos texels
  saturados** ("lamps and energy lines are the saturated texels of the sprites").

Posição das cinco torres no casco, calculada por `SpaceBattle.Turret` (slot em px
do sprite, 358 px = comprimento do Oct):

| Torre | Slot 2D (x, y) | x, z no modelo | Comprimento no campo | Altura hoje |
|---|---|---|---|---|
| `disperse` | 0, 33,5 | 0, −0,385 | 2,95 | 0,63 |
| `foreshadow` | 26,25, 0 | +0,293, −0,011 | 3,04 | **0,22** |
| `swarmer` | −14,73, 14,73 | −0,165, −0,176 | 1,37 | 0,48 |
| `segment` | 23,92, −23,92 | +0,267, +0,256 | 1,37 | 0,37 |
| `malign` | −29,5, −10 | −0,330, +0,101 | 3,93 | 1,15 |

No sprite, y maior = mais à frente (a `disperse` fica na proa; `malign` e `segment`
ficam atrás).

---

## 3. Ficha dos oito sprites principais

![Prancha dos sprites](imagens/analise_sprites_3d/prancha_sprites.png)

Medidas de `tools/analise_sprites_3d.py`. "Simetria" é o IoU da silhueta com o
espelho horizontal; "cores" conta só pixels opacos.

| Sprite | Tela | Recorte (L×A) | L/A | Cobertura | Simetria | Cores | Papel na batalha |
|---|---|---|---|---|---|---|---|
| `units/oct.png` | 400×400 | 330×358 | 0,922 | 0,43 | 1,00 | 5 | casco do jogador e do RemoteOct |
| `units/oct-stellar-brood.png` | 400×400 | 334×362 | 0,923 | 0,46 | 1,00 | 8 | textura do boss (`oct-brood`) |
| `units/oct-eclipse-herald.png` | 400×400 | 332×360 | 0,922 | 0,45 | 1,00 | 4 | variante de textura do mesmo casco |
| `blocks/turrets/foreshadow.png` | 128×128 | 118×119 | 0,992 | 0,56 | 1,00 | 4 | torre montada |
| `blocks/turrets/swarmer.png` | 64×64 | 56×56 | 1,000 | 0,65 | 1,00 | 5 | torre montada |
| `blocks/defense/segment.png` | 64×64 | 44×46 | 0,957 | 0,32 | 1,00 | 4 | torre montada |
| `blocks/turrets/malign/malign-preview.png` | 160×160 | 150×147 | 1,020 | 0,65 | 1,00 | 4 | torre montada (composta) |
| `blocks/turrets/disperse/disperse-preview.png` | 128×128 | 106×117 | 0,906 | 0,51 | 1,00 | 4 | torre montada (composta) |

Todas as silhuetas são **espelhadas com precisão** (simetria 1,00). Metade do
trabalho de modelagem pode ser feita modelando um lado e espelhando.

As três variantes do Oct têm a mesma silhueta: IoU 0,951 (`stellar-brood`) e 0,974
(`eclipse-herald`) contra `oct`. Não precisam de malha nova — é só textura, como o
jogo já faz com `Models3D.variant("oct", "oct-brood")`.

### 3.1 Paleta (hex, área e função sugerida)

Cada sprite é feito de **dois ou três materiais**, cada um com um tom claro e um
tom escuro de mesma área (a luz pintada). As cores saturadas são as que o shader
trata como lâmpada.

| Sprite | Cores (hex, % dos pixels opacos) | Leitura |
|---|---|---|
| `oct` | `#b0bac0` 35,6% · `#6e7080` 34,6% · `#989aa4` 20,8% · `#84f491` 4,8% · `#62ae7f` 4,2% | casco claro/escuro/médio + verde das lâmpadas (9,0%) |
| `oct-stellar-brood` | `#b71d2f` 33,4% · `#70111d` 32,1% · `#991827` 22,5% · `#ff4834` 4,9% · `#d42137` 4,6% (+3 tons de contorno) | vermelho inteiro; `#ff4834` é o ponto quente |
| `oct-eclipse-herald` | `#03050a` 47,2% · `#4a5876` 31,8% · `#374158` 18,4% · `#04060b` 2,6% | quase preto + azul aço; sem cor de lâmpada |
| `foreshadow` | `#7b7b7b` 38,8% · `#4d4e58` 38,8% · `#d99f6b` 11,2% · `#f3e979` 11,2% | cinza + faixas amarelo/laranja (22,4%) |
| `swarmer` | `#da6b68` 22,7% · `#feb380` 22,7% · `#4d4e58` 22,2% · `#7b7b7b` 22,2% · `#2c2d38` 10,2% | cinza + coral/areia + contorno escuro |
| `segment` | `#c1c3d4` 39,9% · `#f4f4f4` 39,9% · `#bc5452` 10,1% · `#feb380` 10,1% | branco/gelo + duas faixas quentes |
| `malign` | `#4a4b53` 35,8% · `#6e7080` 35,8% · `#bb68c3` 14,2% · `#ffcbdd` 14,2% | chumbo + rosa/roxo (28,4%) |
| `disperse` | `#4a4b53` 36,8% · `#6e7080` 36,8% · `#869cbe` 13,2% · `#ffffff` 13,2% | chumbo + azul aço/branco (26,4%) |

A coincidência de área entre o tom claro e o escuro é a prova de que a sombra é
**pintada**, não calculada: em `foreshadow`, `swarmer`, `segment`, `malign` e
`disperse` os pares têm exatamente a mesma contagem de pixels (ex.: 3568/3568 em
`foreshadow`).

### 3.2 Forma (perfil de largura, em % da largura máxima)

O perfil descreve a silhueta de cima para baixo (topo = frente):

- **`oct`** — losango assimétrico: bico de 5% no topo, pescoço de 26%, ombros a
  61% (27% do comprimento), asas a 83% (45%), **largura máxima 100% a 55%**,
  depois 92% → 77% → 70% → 35% → cauda de 22%. É um casco largo com proa estreita
  e cauda curta e grossa.
- **`foreshadow`** — tridente: 31% no topo, 78% em 18–27%, máximo 100% em 45–55%,
  59–63% no terço final, base de 8%. Três canos paralelos apontando para cima.
- **`swarmer`** — bloco quase quadrado: 32% no topo, 100% de 18% a 73%, 64% e 46%
  no pé. Corpo maciço com três dentes na frente.
- **`segment`** — cunha: 23% no topo, alarga devagar até 64% e depois **100% na
  base** (73–100%). Ponta estreita, base larga.
- **`malign`** — estrela: 24% no topo, 85–96% em 18–36%, máximo 100% em 45%,
  83–92% em 64–82%, pé de 20–32%. Corpo central com braços laterais.
- **`disperse`** — garra: 26% no topo, 62–74% até 36%, 94–98% em 45–55%, 96% em
  73–82%, base de 9%. Três garras abertas para a frente.

### 3.3 Camadas e brilho (`heat`)

Sprites de apoio que existem junto das torres e que o modelo 3D ainda não usa:

- **`malign`** — 16 PNGs: `main`, `mouth`, `end`, `front-l/r`, `back-l/r`, `mid`,
  `spine-l/r` e cinco `*-heat` (boca, frente, trás, meio, espinha). No 2D
  (`Blocks.java`, `DrawTurret`) as partes se movem: `mouth` recua 8 px; `front`
  abre 33° e desloca 10 px; `back` gira 10°; `mid` recua 9,5 px; a espinha gira.
  O `heat` cobre 10% do corpo.
- **`disperse`** — 8 PNGs: `mid`, `blade-l/r`, `side-l/r`, `preview` e dois
  `*-heat`. No 2D: `mid` recua 1,5 px, `blade` abre 8° e desloca 1,5 px, `side`
  desloca 1,75 px. O `heat` cobre **36,6% do corpo** (as lâminas).
- **`foreshadow`** — `foreshadow-heat.png`: três faixas no topo, 16,9% do corpo.
- **`swarmer`** e **`segment`** — arquivo único, sem camadas.

Os `*-heat` são brancos semitransparentes (alpha 0,3–0,68). São a máscara pronta
de onde o 3D deveria ter emissivo (bocas, lâminas), em vez de descobrir isso pela
saturação da cor.

---

## 4. Os modelos 3D atuais, medidos

![Modelos atuais](imagens/analise_sprites_3d/prancha_modelos_atuais.png)

Cabeçalhos de `core/assets/models/*.o3d`:

| Modelo | Triângulos | Planta (X × Z) | Altura / planta | Textura | Tamanho no arquivo |
|---|---|---|---|---|---|
| `oct` | 20.000 | 0,922 × 1,000 | **0,350** | 400×400 (sprite) | 820 KB |
| `malign` | 5.000 | 1,000 × 0,980 | 0,291 | 160×160 (sprite) | 205 KB |
| `foreshadow` | 4.999 | 0,991 × 1,000 | **0,071** | 128×128 (sprite) | 205 KB |
| `disperse` | 5.000 | 0,906 × 1,000 | 0,213 | 128×128 (sprite) | 205 KB |
| `swarmer` | 3.000 | 1,000 × 1,000 | 0,350 | 64×64 (sprite) | 123 KB |
| `segment` | 2.246 | 0,957 × 1,000 | 0,271 | 64×64 (sprite) | 92 KB |
| `drone` | 3.999 | 1,000 × 0,592 | 0,449 | nenhuma | 164 KB |
| `portal` | 24.000 | 1,000 × 0,389 | 0,985 | 1024×1024 | 984 KB |
| `artifact` | 14.000 | — | — | nenhuma | 574 KB |
| `ruin` | 30.000 | — | — | nenhuma | 1.230 KB |
| `rock` / `rock-low` | 5.120 / 1.280 | — | — | nenhuma | 210 / 52 KB |
| `shard` / `sphere` | 80 / 1.280 | — | — | nenhuma | 3 / 52 KB |

Origem de cada um (`tools/modelos_para_jogo.py`): `oct`, `malign`, `foreshadow`,
`swarmer`, `portal`, `artifact`, `ruin` e `drone` vêm de malhas Tripo; `disperse` e
`segment` vêm da extrusão de pixel de `sprites_para_3d.py`; rochas, estilhaço e
esfera são procedurais.

O que isso mostra:

- **`foreshadow` é uma placa de 7%** — no campo, 3,04 de comprimento por 0,22 de
  altura. `disperse` (21%) e `malign` (29%) também estão achatadas para torres que
  deveriam ter cano, corpo e base.
- **O Oct tem volume aceitável** (35% da planta), mas 20.000 triângulos é quatro
  vezes uma torre de 5.000 e o mesmo porte de um portal; a silhueta em bloco vem
  da textura projetada de cima, não da malha.
- **A resolução de textura é a do sprite**: 358 px de comprimento no Oct; nas
  torres, 150 px no `malign`, 118 no `foreshadow`, 106 no `disperse`, 56 no
  `swarmer` e 44 no `segment`. Acima disso o jogo só interpola (filtro nearest de
  perto, mipmap de longe).
- **O `drone` é o único sem textura** e sem sprite de origem: é pintado só pelo
  tint (`droneTint`), por isso tem aparência de massa lisa comparado ao Oct.

---

## 5. Problemas medidos (o que a análise pede para resolver)

| # | Problema | Evidência | Efeito na batalha |
|---|---|---|---|
| P1 | Torres achatadas | `foreshadow` 0,071; `disperse` 0,213; `malign` 0,291 de altura/planta | de cima parecem certas; de lado e em perspectiva viram placas |
| P2 | Luz pintada + luz dinâmica | pares claro/escuro com a mesma área (ex.: 3568/3568) e shader com sol/sombra/luzes | sombreamento duplo; o lado "escuro" do sprite não acompanha a direção do sol |
| P3 | Textura projetada de cima | UV = (x, z) do modelo; `textura_estendida` espalha a cor da borda | laterais e traseira ficam com listras esticadas da borda |
| P4 | Sprite só dá a planta | nenhum dos 8 sprites mostra lateral, base ou traseira | tudo o que é vertical é invenção; sem referência, cada peça "chuta" uma altura |
| P5 | Peças móveis ignoradas | `malign` tem 5 partes animadas no 2D; `disperse` tem 3; o 3D é malha única | perde-se o recuo, a abertura das garras e a leitura de "torre viva" |
| P6 | Inimigo sem sprite | `drone` não tem PNG em `assets-raw/sprites`; `SpaceBattleRenderer` usa `Models3D.plain("drone")` | o drone destoa do resto; e `brood` é só o Oct repintado |
| P7 | Emissivo improvisado | o shader acha as lâmpadas por saturação; os `*-heat` existem e não são usados | lâmpadas do Oct (`#84f491`) e faixas de `malign`/`disperse` brilham igual, sem hierarquia |
| P8 | Armadilha de caminho | `segment.png` está em `blocks/defense/`, não em `blocks/turrets/`; `malign`/`disperse` só têm o composto em `*-preview.png` | scripts que procuram em `turrets/` não acham o `segment` |

Fora do escopo dos sprites, mas visível no mesmo inventário: `ruin` (30k tris) e
`portal` (24k) são os modelos mais pesados da cena; o Oct (20k) vem logo atrás.

---

## 6. O que o sprite 2D não informa (e precisa ser decidido na modelagem)

1. **Altura de cada material.** O sprite tem 2–3 níveis de cor; o script de
   extrusão usa isso como degraus (0,06 da largura por nível, mais chanfro e
   crista). É uma heurística, não a altura real.
2. **Lateral e base.** A borda do sprite é o único contorno disponível. Sem
   decisão de arte, a lateral vira uma parede vertical da cor da borda.
3. **Traseira.** Nenhuma das peças mostra a parte de baixo; para o Oct, que é
   visto de cima e de lado, a barriga (motores) não tem referência.
4. **Escala absoluta.** O sprite não diz quantos pixels valem uma unidade; isso
   vem do jogo: 32 px = 1 unidade no extrusor e `Kind.oct.size = 11` na arena.
5. **Quais partes giram.** Isso está no código 2D (`RegionPart` em `Blocks.java`),
   não na imagem — e é a informação que transforma um sprite em um modelo
   articulado.

---

## 7. Recomendações de modelagem (especificação por peça)

São sugestões; a única parte medida é o que já está nas tabelas acima.

### Regras comuns

- **Eixos e origem:** maior lado = 1, centrado, +Y para cima, frente em −Z (já é a
  convenção de `Model3D`). O topo do sprite é a frente.
- **Simetria:** modelar metade em X e espelhar (todos os sprites têm simetria 1,00).
- **Pivô:** no centro da planta (é o centro do bloco 2D e o ponto em torno do qual
  `turretTransform` gira). Para as peças móveis, pivô próprio na base de cada uma.
- **Textura:** o sprite continua sendo a fonte de cor, mas em duas camadas:
  1. **albedo** — achatar cada par claro/escuro para o tom médio (remove a luz
     pintada; o shader aplica a luz da cena);
  2. **emissivo** — usar o `*-heat` como máscara (ou a cor saturada, como o shader
     já faz).
  As UVs laterais precisam ser próprias; a projeção de cima só serve para o topo.
- **Orçamento:** manter as torres entre 2k e 5k triângulos (o que já está lá) e o
  Oct em até 20k, a menos que se pague com redução de outra peça.

### Por peça

| Peça | Altura-alvo (altura/planta) | Peças separadas | Observação |
|---|---|---|---|
| `oct` | 0,30–0,35 (hoje 0,35) | casco + (opcional) motores | manter a planta 0,922 × 1,000; o problema é leitura, não altura: proa de 5%, ombros a 61%, asas a 100% em 55% do comprimento |
| `foreshadow` | **0,25–0,35** (hoje 0,07) | corpo + 3 canos | é a peça mais achatada; 16,9% do corpo é `heat` (bocas) |
| `malign` | 0,30–0,40 (hoje 0,29) | corpo (`main`/`end`), boca (`mouth`), 4 asas (`front`/`back`), `mid`, espinha | 5 partes animadas no 2D; o `heat` é 10% |
| `disperse` | **0,30–0,40** (hoje 0,21) | corpo (`mid`), 2 garras (`blade`), 2 laterais (`side`) | o `heat` é 36,6% do corpo: as lâminas são a leitura principal |
| `swarmer` | 0,30–0,35 (hoje 0,35) | peça única | já está no alvo |
| `segment` | 0,25–0,30 (hoje 0,27) | peça única | já está no alvo |
| `drone` | 0,35–0,45 (hoje 0,45) | peça única | decidir se ganha textura/sprite 2D; hoje é só tint |
| `oct-brood` | — | reusa a malha do `oct` | só troca a textura (`oct-stellar-brood`), como já acontece |

### Prioridade sugerida para "melhorar as batalhas 3D"

1. **Dar volume às torres** — `foreshadow` (0,22 de altura no campo), `disperse` e
   `malign`. É o ganho visual mais direto e não exige sprite novo: a planta e a
   paleta já estão medidas aqui.
2. **Separar as partes móveis** de `malign` e `disperse` e animar recuo/abertura
   com os mesmos deslocamentos do 2D (`moveY`, `moveRot` em `Blocks.java`).
3. **Trocar a textura projetada por albedo + emissivo** nas peças que já existem
   (remove a luz pintada e usa os `*-heat`).
4. **Dar identidade ao drone** — ou um sprite 2D novo (as unidades aéreas do jogo
   têm 5 cores e silhueta simétrica, mesmo padrão), ou uma textura de paleta
   fechada para ele.
5. **Revisar o orçamento** de `ruin` (30k) e `portal` (24k) se o objetivo for
   desempenho, não só aparência.

---

## 8. Candidatos 2D para inimigos (fora do escopo atual)

Se a ideia for substituir o drone de conceito externo por algo coerente com o
jogo, as unidades aéreas 2D são o conjunto natural: todas têm 5 cores, silhueta
simétrica e tamanhos de 48×48 (`mono`, `flare`) a 400×400 (`oct`). `assembly-drone`
(52×55, recorte 38×42) é o sprite de drone que já existe no jogo. A escolha é de
produto — esta análise só registra que o material existe.

---

## 9. O que não foi verificado

- **Não abri o jogo** para comparar as peças em tela; a aparência em jogo foi
  inferida do código (`SpaceBattleRenderer`, `SpaceBattle`, `Model3D`) e dos
  renders de conferência que já estavam em `out/`.
- **Não medi desempenho** (quadros por segundo, custo de desenho); os números de
  triângulos e tamanho de arquivo são do cabeçalho `.o3d`, não de medição em
  execução.
- **Não avaliei** as outras 23 torres 2D nem as demais unidades aéreas, porque a
  batalha 3D não as usa hoje.

---

## 10. Como reproduzir

```bash
python tools/analise_sprites_3d.py
```

Relê os sprites e os `.o3d`, reimprime as tabelas e regrava as pranchas, as
referências e `out/analise_sprites/medicoes.csv`. O script só lê os assets do
jogo; a única escrita é em `docs/imagens/analise_sprites_3d/` e `out/analise_sprites/`.
