# Relatorio — modelos 3D das unidades terrestres

Unidades terrestres do Orbital modeladas a partir dos sprites 2D originais, sem
acrescentar cor, luz, textura ou detalhe que nao exista no sprite. Todo o pipeline
e o mesmo dos modelos que ja estao no jogo (`tools/sprites_para_3d.py` ->
`tools/modelos_para_jogo.py` -> `core/assets/models/*.o3d`).

Ferramentas: `tools/unidades_terrestres_dados.py` (fonte unica dos dados lidos do
`UnitTypes.java`), `tools/analise_unidades_terrestres.py` (inventario e paletas),
`tools/unidades_terrestres_3d.py` (extrusao no Blender), `tools/gerar_catalogo_unidades.py`
(`core/assets/models/units3d.json`), `tools/conferir_unidades_3d.py` e
`tools/conferir_composicao_unidades.py` (validacao).

## 1. Inventario: 28 unidades terrestres, 122 sprites, 119 pecas

Foram excluidas as unidades aereas (`flying`), navais (`WaterMovec`/`WaterCrawlc`) e
os blocos/drones de montagem. A tabela abaixo traz a paleta medida no sprite do corpo
(percentual sobre os pixels opacos; a paleta completa por sprite esta em
`out/unidades_terrestres/paletas.csv` e `inventario.md`).

| Unidade | Linha | Tipo | T | hitSize | Vida | Armadura | Sprites (camadas) | Cores do corpo |
|---|---|---|---:|---:|---:|---:|---|---|
| **dagger** | Serpulo / assalto | mech | 1 | 8 | 150 | 0 | dagger-leg, dagger-base, dagger, large-weapon | `#565666` 29.8% · `#989aa4` 29.6% · `#b0b9c0` 11.3% · `#ffa664` 5.5% · `#6e7080` 5.0% |
| **mace** | Serpulo / assalto | mech | 2 | 10 | 550 | 4 | mace-leg, mace-base, mace, flamethrower | `#989aa4` 28.8% · `#565666` 24.6% · `#b0b9c0` 11.0% · `#6e7080` 9.3% · `#ffa664` 8.1% |
| **fortress** | Serpulo / assalto | mech | 3 | 13 | 900 | 9 | fortress-leg, fortress-base, fortress, artillery | `#989aa4` 23.2% · `#b0b9c0` 17.7% · `#565666` 17.4% · `#6e7080` 12.7% · `#ffa664` 7.0% |
| **scepter** | Serpulo / assalto | mech | 4 | 22 | 9000 | 20 | scepter-leg, scepter-base, scepter, scepter-weapon, scepter-mount | `#6c6f7e` 29.5% · `#9798a3` 15.6% · `#b0b9c0` 12.5% · `#565666` 11.9% · `#ffa566` 8.8% |
| **reign** | Serpulo / assalto | mech | 5 | 30 | 24000 | 30 | reign-leg, reign-base, reign, reign-weapon | `#6c6f7e` 29.4% · `#9798a3` 21.9% · `#b0b9c0` 12.6% · `#565666` 10.1% · `#cf6a53` 6.0% |
| **nova** | Serpulo / apoio | mech | 1 | 8 | 200 | 1 | nova-leg, nova-base, nova, heal-weapon | `#565666` 27.6% · `#989aa4` 13.4% · `#6e7080` 10.6% · `#b0b9c0` 10.3% · `#84f490` 8.6% |
| **pulsar** | Serpulo / apoio | mech | 2 | 11 | 320 | 4 | pulsar-leg, pulsar-base, pulsar, heal-shotgun-weapon | `#565666` 24.7% · `#6e7080` 13.6% · `#b0b9c0` 11.7% · `#989aa4` 11.5% · `#62ae7e` 5.2% |
| **quasar** | Serpulo / apoio | mech | 3 | 13 | 640 | 9 | quasar-leg, quasar-base, quasar, beam-weapon | `#b0b9c0` 21.7% · `#565666` 21.6% · `#989aa4` 11.9% · `#6e7080` 8.8% · `#84f490` 8.0% |
| **vela** | Serpulo / apoio | mech | 4 | 24 | 8200 | 16 | vela-leg, vela-base, vela | `#6c6f7e` 29.3% · `#b0b9c0` 24.2% · `#565666` 10.7% · `#9798a3` 9.7% · `#62ae7e` 4.7% |
| **corvus** | Serpulo / apoio | legs | 5 | 29 | 18000 | 14 | corvus-foot, corvus-leg, corvus-leg-base, corvus-joint, corvus-joint-base, corvus-base, corvus | `#6c6f7e` 27.0% · `#b0b9c0` 24.7% · `#565666` 10.7% · `#9798a3` 9.5% · `#84f490` 6.3% |
| **crawler** | Serpulo / biologico | mech | 1 | 8 | 150 | 0 | crawler-leg, crawler-base, crawler | `#b0b9c0` 26.9% · `#565666` 26.5% · `#bf92f8` 12.5% · `#989aa4` 11.5% · `#6e7080` 8.8% |
| **atrax** | Serpulo / biologico | legs | 2 | 13 | 600 | 3 | atrax-foot, atrax-leg, atrax-leg-base, atrax-joint, atrax-base, atrax, atrax-weapon | `#565666` 19.6% · `#6e7080` 19.4% · `#989aa4` 12.8% · `#b0b9c0` 12.6% · `#bf92f8` 11.1% |
| **spiroct** | Serpulo / biologico | legs | 3 | 15 | 1000 | 9 | spiroct-foot, spiroct-leg, spiroct-leg-base, spiroct-joint, spiroct, spiroct-weapon, mount-purple-weapon | `#b0b9c0` 16.4% · `#989aa4` 16.0% · `#6e7080` 15.6% · `#565666` 14.4% · `#bf92f8` 10.1% |
| **arkyid** | Serpulo / biologico | legs | 4 | 23 | 8000 | 14 | arkyid-foot, arkyid-leg, arkyid-leg-base, arkyid-joint-base, arkyid, spiroct-weapon, large-purple-mount | `#6c6f7e` 26.4% · `#9798a3` 14.9% · `#565666` 12.4% · `#bf92f8` 11.6% · `#b0b9c0` 9.9% |
| **toxopid** | Serpulo / biologico | legs | 5 | 26 | 22000 | 22 | toxopid-foot, toxopid-leg, toxopid-leg-base, toxopid-joint-base, toxopid, large-purple-mount, toxopid-cannon | `#6c6f7e` 23.2% · `#b0b9c0` 17.3% · `#565666` 12.6% · `#9798a3` 9.4% · `#bf92f8` 7.8% |
| **stell** | Erekir / tanque | tank | 1 | 12 | 850 | 6 | stell-treads, stell, stell-weapon | `#2d2f39` 24.7% · `#989aa4` 18.7% · `#4a4b53` 16.0% · `#6e7080` 9.8% · `#fdb380` 4.8% |
| **locus** | Erekir / tanque | tank | 2 | 18 | 2100 | 8 | locus-treads, locus, locus-weapon | `#2d2f39` 22.0% · `#4a4b53` 20.6% · `#989aa4` 20.3% · `#6e7080` 10.0% · `#bc5452` 4.2% |
| **precept** | Erekir / tanque | tank | 3 | 24 | 5000 | 11 | precept-treads, precept, precept-weapon | `#989aa4` 22.5% · `#4a4b53` 21.8% · `#2d2f39` 15.0% · `#fdb380` 7.9% · `#bc5452` 7.3% |
| **vanquish** | Erekir / tanque | tank | 4 | 28 | 11000 | 20 | vanquish-treads, vanquish, vanquish-weapon, vanquish-point-weapon | `#989aa4` 30.6% · `#4a4b53` 17.8% · `#6e7080` 12.8% · `#2d2f39` 11.6% · `#fdb380` 6.8% |
| **conquer** | Erekir / tanque | tank | 5 | 46 | 22000 | 26 | conquer-treads, conquer, conquer-weapon | `#4a4b53` 24.3% · `#989aa4` 22.7% · `#2d2f39` 11.9% · `#6e7080` 8.5% · `#fdb380` 7.0% |
| **merui** | Erekir / mecha | legs | 1 | 9 | 680 | 4 | merui-leg, merui-leg-base, merui, merui-weapon | `#2d2f39` 25.6% · `#4a4b53` 14.9% · `#989aa4` 14.5% · `#6e7080` 8.1% · `#d0efff` 7.1% |
| **cleroi** | Erekir / mecha | legs | 2 | 14 | 1100 | 5 | cleroi-leg, cleroi-leg-base, cleroi, cleroi-weapon, cleroi-point-defense | `#4a4b53` 23.6% · `#989aa4` 16.5% · `#2d2f39` 15.8% · `#6e7080` 7.3% · `#d0efff` 7.0% |
| **anthicus** | Erekir / mecha | legs | 3 | 21 | 2700 | 7 | anthicus-leg, anthicus-leg-base, anthicus, anthicus-weapon | `#4a4b53` 21.4% · `#989aa4` 16.1% · `#2d2f39` 11.9% · `#8ca8e8` 10.5% · `#d0efff` 9.4% |
| **tecta** | Erekir / mecha | legs | 4 | 30 | 6500 | 5 | tecta-foot, tecta-leg, tecta-leg-base, tecta, tecta-weapon | `#989aa4` 25.7% · `#4a4b53` 23.9% · `#6e7080` 10.2% · `#2d2f39` 10.1% · `#d0efff` 6.7% |
| **collaris** | Erekir / mecha | legs | 5 | 44 | 18000 | 9 | collaris-leg, collaris-leg-base, collaris-joint-base, collaris, collaris-weapon | `#4a4b53` 29.3% · `#989aa4` 20.1% · `#6e7080` 10.9% · `#2d2f39` 9.3% · `#d0efff` 7.9% |
| **elude** | Erekir / hover | hover | 1 | 11 | 600 | 1 | elude, elude-weapon | `#2d2f39` 20.1% · `#989aa4` 19.0% · `#4a4b53` 18.8% · `#bf92f8` 7.0% · `#6e7080` 6.9% |
| **renale** | Erekir / neoplasma | crawl | 0 | 9 | 500 | 2 | renale-segment0, renale-segment1, renale-segment2 | `#3a2828` 77.2% · `#52453f` 18.7% · `#4c3e39` 2.1% · `#3c2b2a` 1.6% · `#4f413c` 0.5% |
| **latum** | Erekir / neoplasma | crawl | 0 | 48 | 20000 | 12 | latum-segment0, latum-segment1, latum-segment2, latum-segment3 | `#3a2828` 63.3% · `#52453f` 20.6% · `#736c66` 10.4% · `#3c2b2a` 1.5% · `#4f413c` 1.2% |

Observacoes:

- `elude` e a unica excecao de classificacao: o codigo o marca `flying = true;
  hovering = true`, mas o `@EntityDef` e `ElevationMovec` e a documentacao o trata
  como unidade terrestre flutuante; ficou incluido como `kind = "hover"`.
- `renale` e `latum` sao `hidden = true` (neoplasma) e nao tem tier (tier 0).
- `vela` e `corvus` nao tem `weaponRegion` (so o `-heat`), `crawler` tambem nao:
  `weapons = []` no catalogo, exatamente como no codigo.
- `merui-weapon.png` e 2x3 totalmente transparente: nao gera modelo (ficou fora
  da lista de sprites uteis, dai 119 pecas para 122 referencias).

## 2. Regras de fidelidade aplicadas

- Cada peca e a extrusao fiel do sprite (um quad por pixel, paredes com a cor do
  texel da borda), sem suavizacao, sem arredondamento de silhueta e sem cor extra.
  A textura e o proprio sprite original; nada e pintado por cima.
- Material **sem luz** (`Model3D.unlit` + `shaders/unit3d.vert/.frag`: cor =
  textura x tint, alfa). O sol, sombra, brilho e rim do `model3d.frag` ficam
  desligados para nao alterar a paleta original.
- Onde o sprite tem 4 ou 5 cores chapadas, o modelo tem exatamente essas cores; o
  contorno e o antialias que existem no PNG original sao preservados como estao.
- A separacao de pecas moveis segue o `UnitType.draw`/`Weapon.draw`:
  mech = leg (x2 espelhada), base, corpo, armas; tanque = esteiras, corpo, armas;
  legs = pes, ossos das pernas, juntas, base, corpo, armas; crawl = segmentos;
  hover = corpo, armas.
- Escala: 4 px de sprite = 1 unidade de mundo (`Draw.scl = 1/scale_marker`), entao
  os deslocamentos de arma do `UnitTypes.java` (em unidades de mundo) foram
  multiplicados por 4 no catalogo. As armas espelhadas sao desenhadas com
  `x -> -x`, giro `-> -giro` e sprite invertido, igual ao `copy.flip()` do
  `UnitType.init`.
- Orcamento de triangulos por numero de pixels opacos da peca: ate 1200 px = 6000
  triangulos; ate 3000 = 7000; ate 6000 = 8000; ate 12000 = 10000; ate 20000 =
  12000; acima = 16000. Peças grandes com degradacao de cor no DECIMATE subiram o
  limite: `vela` 14000, `corvus` 16000, `vanquish` 16000, `tecta` 12000.

## 3. Plano de conversao (executado)

1. Ler o `UnitTypes.java` e extrair, por unidade: tipo, tier, hitSize, vida,
   armadura, velocidade, sprites de cada camada, armas (sprite, x, y, espelho,
   rotacao, `baseRotation`, `top`) e parametros de perna/segmento.
2. Medir a paleta de cada sprite e conferir a composicao 2D contra os icones
   `unit-<nome>-full` do atlas (bateu em todas; toxopid difere so pelas laminas
   animadas de `RegionPart`, que nao sao sprite estatico).
3. Extrair cada peca no Blender (`Camada` + `alturas` + `criar_objeto(..., "fiel")`)
   e exportar `core/assets/models/unit-<sprite>.o3d` + `.png` (textura estendida,
   mesmo tamanho do sprite). Prefixo `unit-` para nao colidir com os modelos que ja
   existiam (`toxopid-leg*`, `spectre`, `disperse`, `segment`...).
4. Gerar `core/assets/models/units3d.json` com todas as pecas, offsets em pixels,
   parametros de perna e segmentos.
5. Conferir cada peca (vista de topo x sprite) e a unidade montada na pose de
   repouso (2D x 3D), com as metricas da secao 5.

## 4. Integracao no jogo

- `orbital.graphics.g3d.GroundUnits3D`: le o catalogo (`models/units3d.json`), sem
  precisar de GL. `GroundUnits3D.get("dagger")` devolve a unidade com pecas e armas.
- `orbital.graphics.g3d.GroundUnitRenderer`: monta a unidade na cena 3D com a mesma
  pose do 2D (pernas pelo `resetLegs`, armas com `baseRotation`, espelho e recuo).
  `place()` posiciona no mundo; `draw(cam, unit, transform)` desenha em repouso e
  `draw(cam, unit, transform, aimYaw, aimBlend, recoil)` aponta as armas giratorias.
- `Model3D.unlit` + `Models3D.unit(nome)`: carrega o modelo com o shader sem luz
  `shaders/unit3d.vert/.frag`.
- Teste `tests/src/test/java/orbital/graphics/g3d/GroundUnits3DTest.java`: confere
  as 28 unidades, os 119 modelos (arquivo, cabecalho, triangulos, textura no
  tamanho do sprite), os offsets de arma e a ausencia de calculo de luz no shader.
- Modelo unico melhorado (Tripo 3D): `Unit.tripo` no catalogo, `Models3D.unit3d` /
  `unit3dOutline`, `GroundUnitRenderer.drawModel` e os assets `unit3d-*` — ver §9.

## 5. Validacao

### 5.1 Peca isolada x sprite (vista de topo, 1 px = 1 px)

`out/unidades_terrestres/conferencia.csv`: 119 modelos, 533,626 triangulos,
IoU medio **0.9999**. A maioria das pecas tem IoU 1.0000 e cor 1.0000.
As unicas abaixo de 0.999 sao as grandes que passam pelo DECIMATE:

| Peca | Tris | IoU | Cor | Fora (px) | Falta (px) |
|---|---:|---:|---:|---:|---:|
| unit-conquer | 16000 | 0.9966 | 0.9811 | 125 | 0 |
| unit-tecta | 12000 | 0.9985 | 0.9867 | 17 | 0 |
| unit-vanquish | 15998 | 0.9991 | 0.9981 | 16 | 0 |
| unit-precept | 10000 | 0.9992 | 0.9976 | 8 | 0 |
| unit-collaris | 16000 | 0.9996 | 0.994 | 11 | 0 |
| unit-vela | 14000 | 0.9997 | 0.9991 | 4 | 0 |

### 5.2 Unidade montada 2D x 3D (pose de repouso)

`out/unidades_terrestres/composicao.csv`, paineis em `out/unidades_terrestres/composicao/`.
O 2D de referencia e desenhado por mapeamento inverso continuo, com a mesma ordem
do `UnitType.draw`/`Weapon.draw`; o 3D e rasterizado com z-buffer por altura.

- IoU medio **0.9891** (minimo 0.9515, quasar; maximo 1.0000 em nova,
  crawler, atrax, locus, toxopid, elude).
- Concordancia de cor (diferenca maxima por canal <= 8/255) media **0.9399**.
- As diferencas que restam estao nas emendas entre pecas e nas pecas giradas ou
  redimensionadas (pernas e armas), onde o texel de fronteira cai de um lado ou de
  outro; nao ha troca de paleta nem peca faltando. Os paineis lado a lado confirmam
  visualmente: corpo, base, pernas e armas coincidem com o 2D.

| Unidade | IoU | Cor | Fora (px) | Falta (px) |
|---|---:|---:|---:|---:|
| dagger | 0.9843 | 0.949 | 14 | 6 |
| mace | 0.965 | 0.8995 | 76 | 4 |
| fortress | 0.9859 | 0.9316 | 42 | 26 |
| scepter | 0.9944 | 0.961 | 58 | 14 |
| reign | 0.9849 | 0.9703 | 208 | 126 |
| nova | 1.0 | 1.0 | 0 | 0 |
| pulsar | 0.9662 | 0.9287 | 70 | 10 |
| quasar | 0.9515 | 0.8388 | 142 | 40 |
| vela | 0.9977 | 0.9983 | 28 | 0 |
| corvus | 0.9972 | 0.9347 | 65 | 20 |
| crawler | 1.0 | 1.0 | 0 | 0 |
| atrax | 1.0 | 0.9897 | 0 | 0 |
| spiroct | 0.9939 | 0.9521 | 58 | 24 |
| arkyid | 0.9959 | 0.9297 | 110 | 52 |
| toxopid | 1.0 | 0.9364 | 4 | 0 |
| stell | 0.979 | 0.9672 | 46 | 18 |
| locus | 1.0 | 0.9994 | 0 | 0 |
| precept | 0.9895 | 0.9615 | 61 | 60 |
| vanquish | 0.9919 | 0.873 | 72 | 75 |
| conquer | 0.9936 | 0.8859 | 128 | 144 |
| merui | 0.9879 | 0.8572 | 26 | 12 |
| cleroi | 0.9989 | 0.9351 | 8 | 0 |
| anthicus | 0.9927 | 0.8945 | 102 | 6 |
| tecta | 0.9997 | 0.9537 | 7 | 0 |
| collaris | 0.9979 | 0.9111 | 85 | 35 |
| elude | 1.0 | 0.9655 | 0 | 0 |
| renale | 0.9585 | 0.9228 | 66 | 16 |
| latum | 0.9877 | 0.9716 | 386 | 372 |

### 5.3 Compilacao e teste

- `./gradlew :core:compileJava` -> EXIT=0.
- `./gradlew :tests:test --tests "orbital.graphics.g3d.GroundUnits3DTest"` -> 4
  testes, 0 falhas.

## 6. Como reproduzir

```
py -3.11 tools/analise_unidades_terrestres.py
/d/Blender/blender.exe --background --factory-startup --python-exit-code 1 --python tools/unidades_terrestres_3d.py -- todas
py -3.11 tools/gerar_catalogo_unidades.py
py -3.11 tools/conferir_unidades_3d.py
py -3.11 tools/conferir_composicao_unidades.py
```

## 7. Pasta `modelos_tripo/` — modelos para melhorar no Tripo 3D

Além dos `.o3d` leves do jogo, a raiz do projeto ganhou `modelos_tripo/` com as 28 unidades
montadas na pose de repouso e exportadas para edição no Tripo 3D:

- `tools/unidades_terrestres_tripo.py` (Blender) lê `units3d.json` + `sprites_separados/`,
  reaproveita as peças de `out/unidades3d/<sprite>/*.blend` (refazendo pelo sprite se faltar),
  aplica as mesmas regras de pose do `GroundUnitRenderer`/`conferir_composicao_unidades.py`,
  junta as peças numa malha só, triangula, reduz ao teto de 16.000 triângulos por unidade
  (DECIMATE COLLAPSE; o toxopid para em 24.737 porque a malha de paredes finas não colapsa
  mais), recalcula as normais e grava em `modelos_tripo/unidades/<nome>/`: `<nome>.glb`
  (malha única + atlas embutido), `<nome>.blend`, `<nome>-textura.png`, `<nome>-sprite.png`,
  `<nome>-vista.png` e `<nome>-topo.png`.
- **Atlas**: os sprites da unidade (corpo, base, pernas, armas…) são estendidos pela cor da
  borda, empacotados com 2 px de folga (64×128 a 512×512) e as UVs de cada peça são
  remapeadas para a célula dela antes da junção.
- **Convenção do GLB**: +Y para cima, frente em +Z, 1 unidade = 32 px (no jogo 4 px = 1
  unidade de mundo); material PBR sem brilho (roughness 1, metallic 0, specular 0,
  `KHR_materials_specular`), sem animação nem hierarquia.
- **Conferência**: cada GLB é reimportado numa cena limpa e precisa ter 1 malha, 1 material,
  1 textura do tamanho do atlas, triângulos e medidas iguais aos gravados e UVs em 0..1
  (coluna `confere` = `ok` em `modelos_tripo/indice.csv`). Checagem extra fora do Blender
  (JSON do GLB): 28/28 com 1 nó, 1 malha, 1 material, 1 textura PNG embutida, sem URIs
  externas.
- **Resultado**: 28 unidades, 377.650 triângulos, 31,8 MB de GLB, 172 arquivos (68 MB com os
  `.blend`). Menor: crawler (3.394 tris, 219 KB); maiores: toxopid (24.737 tris, 2,6 MB) e
  conquer/collaris/latum (16 mil tris, atlas 512×512). As vistas de cima batem com as
  pranchas de `out/unidades_terrestres/composicao/` (ex.: corvus e dagger conferidos a olho).
- `modelos_tripo/README.md` traz a tabela das 28 unidades, a convenção e as observações de
  pose (pernas na pose `resetLegs`, neoplasmas alinhados, `vela`/`corvus` sem arma com
  sprite). O jogo não usa esta pasta: continua com `core/assets/models/unit-*.o3d`.

```
/d/Blender/blender.exe --background --factory-startup --python-exit-code 1 --python tools/unidades_terrestres_tripo.py -- todas
```

## 8. `modelos_tripo/melhorados/` — cores restauradas e contorno preto

Os 28 GLBs atualizados no Tripo 3D (`modelos_tripo/unidades/<nome>.glb.glb`: 21 remalhados pelo
Tripo, com textura 512×512 + normal map 2048×2048, e 7 reexportações do modelo original com o
atlas intacto) passaram por um passe de melhoria em `tools/melhorar_unidades_tripo.py` (Blender),
que grava `modelos_tripo/melhorados/<nome>/<nome>.glb` + `.blend`, `-textura.png`, `-vista.png`
e `-topo.png`, mais `modelos_tripo/melhorados/indice.csv` e cinco pranchas.

- **Cores (paleta 2D)**: a paleta de cada unidade é extraída dos sprites originais (cores
  dominantes com alfa > 200, fundidas enquanto ΔE < 4 em Lab, cobertura 97 %, até 28 cores). Cada
  pixel da textura do Tripo é levado à cor mais próxima da paleta em Lab com peso 0,35 na
  luminosidade, e recebe de volta parte do sombreamento original (razão de luminância limitada a
  0,74–1,26, expoente 0,45). **21 unidades recoloridas**; **7 mantidas com a textura original**
  (≥ 85 % dos pixels já na paleta): dagger, fortress, corvus, crawler, conquer, collaris, elude.
- **Contorno preto**: casca invertida (*inverted hull*) feita por *voxel remesh* da malha do corpo
  (voxel 0,009), suavizada, empurrada 0,012 ao longo das normais, faces invertidas, triangulada e
  reduzida a ≤ 5.000 triângulos. Material preto sem luz (`KHR_materials_unlit`,
  `baseColorFactor [0,0,0,1]`, `doubleSided` ausente → backface culling). O empurrão simples ao
  longo das normais foi descartado: a malha do Tripo tem vértices duplicados, arestas
  não-manifold e cascas sobrepostas (mace: 7.949 arestas não-manifold), e gerava salpicos pretos.
- **Corpo**: Principled fosco (roughness 1, metallic 0, specular 0, culling), textura PNG sem
  interpolação; os mapas normais do Tripo não entram no GLB.
- **Orientação**: frente em −Y no Blender (= +Z no glTF), como antes; 24 unidades giradas +90° em
  Z e 4 giradas −90° (dagger, arkyid, spiroct, toxopid), detectadas comparando a silhueta da
  vista de cima com a composição 2D.
- **Conferência**: reimportação no Blender pelo próprio script (1 malha, 2 materiais, 1 textura do
  tamanho certo, triângulos = corpo + contorno) → `confere = ok` nas 28 linhas do `indice.csv`.
  Fora do Blender: 28/28 com 1 nó, 1 malha, 2 primitivas, material do corpo com
  `baseColorTexture` + `KHR_materials_specular`, contorno com `KHR_materials_unlit` +
  `baseColorFactor [0,0,0,1]` + `doubleSided` ausente, sem normal map, 1 imagem PNG; volume
  assinado do corpo > 0 e do contorno < 0 (faces invertidas) nas 28.
- **Resultado**: 617.679 triângulos de corpo + 133.454 de contorno = 751.133; GLBs de 719 KB
  (crawler) a 2,0 MB (collaris), 41,2 MB no total; lote completo em ~2,6 min.
- **Pranchas** em `modelos_tripo/melhorados/`: `prancha-antes-vista.png`,
  `prancha-depois-vista.png`, `prancha-depois-topo.png`, `prancha-comparativo.png` (antes | depois
  com luz) e `prancha-cores.png` (antes | depois em cor pura, sem luz); geradas por
  `tools/pranchas_melhorados.py`. Os renders "antes" normalizados ficam em
  `out/unidades_terrestres/tripo_novos/antes_norm/`, os de cor pura em `.../unlit/` e o log em
  `.../melhorar.log`.
- **Observação**: o render com luz dos modelos melhorados é ~10–25 % mais escuro que o "antes"
  porque o material do GLB é fosco (sem o brilho do roughness 0,5 e o normal map do Tripo); a
  saturação sobe e a cor bate com o sprite — é o que a prancha de cor pura mostra. Ver §9 para a
  integração no jogo.

```
/d/Blender/blender.exe --background --factory-startup --python-exit-code 1 --python tools/melhorar_unidades_tripo.py -- todas
py -3.11 tools/pranchas_melhorados.py
```

## 9. Integração dos modelos melhorados no jogo (aprovada em 22/12/2026)

Os 28 modelos de `modelos_tripo/melhorados/` viraram assets do jogo e entraram no catálogo e no
renderizador 3D. O desenho por partes (`unit-*.o3d`, com pontaria de arma e recuo) continua
intacto; o modelo único é um segundo caminho, para o visual melhorado.

- **Conversão** — `tools/unidades_tripo_para_jogo.py` (Blender) abre
  `modelos_tripo/melhorados/<nome>/<nome>.blend`, separa as faces pelo material (corpo ×
  contorno), passa para as coordenadas do jogo (`(-x, z, y)` do Blender: frente em −Z, +Y para
  cima), normaliza pela caixa união (lado maior = 1) e grava em `core/assets/models/`:
  `unit3d-<nome>.o3d` (corpo), `unit3d-<nome>-contorno.o3d` (casca invertida) e
  `unit3d-<nome>.png` (cópia da textura restaurada). Os dois `.o3d` compartilham a mesma
  meia-extensão no cabeçalho, então a mesma matriz encaixa o contorno em volta do corpo.
  O `.o3d` é o formato de `modelos_para_jogo.py` (O3D1, 14 bytes por vértice, sem índices); a
  oclusão vai neutra (127) porque as unidades usam o shader sem luz. O script confere cada
  arquivo escrito (assinatura, contagem de vértices, tamanho, meia-extensão) e grava
  `out/unidades_tripo_jogo/indice.csv`; lote completo em ~15 s.
- **Escala** — o lado maior do modelo (1) corresponde a `max(largura_px, comprimento_px)` do
  modelo montado da primeira geração (`modelos_tripo/indice.csv`), a mesma regra de
  `Part.size()`; as medidas em px do modelo convertido batem com as do sprite montado (ex.:
  dagger 46,0×36,2 contra 46×36; quasar 77,0×58,2 contra 77×58).
- **Catálogo** — `tools/gerar_catalogo_unidades.py` passou a gravar em cada unidade de
  `units3d.json` o campo `tripo` (`model`, `outline`, `w`, `h`) e falha se faltar algum dos três
  arquivos no jogo. Em Java, `GroundUnits3D.Tripo` (com `size()` = `max(w, h)`) e o campo
  `Unit.tripo`.
- **Carga e desenho** — `Models3D.unit3d(nome)` carrega `unit3d-<nome>` com a textura própria,
  filtro linear (a textura é um mapa assado, não pixel art) e `unlit = true`;
  `Models3D.unit3dOutline(nome)` carrega `unit3d-<nome>-contorno` sem textura (1×1 branca) e
  `unlit = true`. `GroundUnitRenderer.drawModel(cam, unit, transform)` posiciona o modelo com o
  chão no fundo do corpo (`extent.y * size`), desenha o corpo com culling desligado (o remesh do
  Tripo tem enrolamento inconsistente) e depois o contorno com `Gl.cullFace(Gl.back)` e tinta
  preta — como a casca está invertida, só sobra a borda que passa da silhueta. O estado de
  culling anterior é restaurado no fim. `draw(cam, unit, transform)` (pose parada) usa o modelo
  único quando existe e cai nas peças quando não existe; `draw(..., aimYaw, aimBlend, recoil)`
  continua nas peças, porque a malha única é assada na pose de repouso (armas não giram).
- **Números** — 56 `.o3d` (28 corpos + 28 contornos) + 28 `.png` em `core/assets/models/`,
  33 MB no total: 617.679 triângulos de corpo + 133.454 de contorno = 751.133. Maiores:
  quasar (31.054 + 4.754 tris, 1,5 MB de `.o3d`) e nova (29.585 + 4.553); menor: crawler
  (3.394 + 5.000, 344 KB). Os 119 modelos por peça e suas texturas continuam iguais.
- **Licenças** — `tools/asset_license_rules.json` ganhou regras com curinga para
  `unit3d-*.o3d`, `unit3d-*.png`, `unit-*.o3d`, `unit-*.png` e `units3d.json`. O
  `py -3.11 tools/audit_assets.py --check` baixou de 340 para 17 arquivos `REVISAR`; os 17
  restantes são anteriores a esta integração (flare-brood, oct-brood, scathe-preview, spectre,
  toxopid-* sem prefixo `unit-`, zenith-brood).
- **Testes** — `tests/src/test/java/orbital/graphics/g3d/GroundUnitsTripoTest.java` (4 testes):
  as 28 unidades com modelo, contorno e textura (arquivos, `ModelGeometry` com contagem esperada
  por unidade, textura PNG potência de dois entre 64 e 512); corpo e contorno com a mesma
  meia-extensão e lado maior 0,5; volume assinado do corpo positivo e do contorno negativo
  (faces invertidas); proporção largura/comprimento do modelo dentro de 5 % da do sprite
  montado. `:tests:test --tests "orbital.graphics.g3d.*"`: 25 testes, 0 falhas. A suíte
  completa foi iniciada e não terminou dentro do limite de 9,5 min do comando (os executores
  do Gradle foram encerrados no meio); na parte que rodou, 3 testes de economia falharam
  (`EvolutionBatchTest.drillBonusMatchesActualRestorationAndRespectsCap`,
  `FriendCapacityTest.onlyHighestCompletedFriendlyMicroLevelCounts`,
  `UpgradeAvailabilityTest.aBuildingGroupIsListedOnlyWhenEveryCopyCanBePaid`) — nenhum toca em
  modelos 3D ou no que foi alterado aqui.

```
/d/Blender/blender.exe --background --factory-startup --python-exit-code 1 --python tools/unidades_tripo_para_jogo.py -- todas
py -3.11 tools/gerar_catalogo_unidades.py
bash ./gradlew :tests:test --tests "orbital.graphics.g3d.*" --no-daemon
```
