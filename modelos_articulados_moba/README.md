# Modelos 3D Articulados do MOBA 5v5

O MOBA 5v5 agora usa a **arquitetura procedural articulada em camadas** (`GroundUnitRenderer.draw(...)`), igual ao jogo 2D:
- **Mech:** corpo + base + uma perna espelhada animada por seno + armas com rotação e recuo.
- **Tank:** esteiras animadas pela distância percorrida + chassi + armas/torre com mira e recuo independentes.
- **Legs:** corpo + até 5 peças por perna (pé, perna, base da perna, junta, junta da base) com ciclo alternado de passada + armas.
- **Hover:** corpo + armas com mira e recuo.

Atualmente todas as 21 unidades já funcionam com as peças 3D extrudadas dos sprites em `core/assets/models/units3d.json`.

## Como adicionar modelos 3D novos de alta resolução

Quando quiser substituir as peças extrudadas por modelos criados no Tripo/Blender, coloque os arquivos `.glb`/`.obj` (ou `.o3d` convertidos) dentro de uma subpasta por unidade:

```
modelos_articulados_moba/
  <unidade>/
    body.glb       # corpo principal / torre
    base.glb       # (mech / algumas legs) base do quadril
    leg.glb        # (mech / legs) segmento da perna (uma única peça, espelhada por código)
    leg-base.glb   # (legs) segmento inferior da perna
    joint.glb      # (legs) junta do joelho
    foot.glb       # (legs) pé
    treads.glb     # (tank) par de esteiras
    weapon-*.glb   # armas separadas (opcional)
```

## Unidades do elenco do MOBA 5v5

| Grupo | Tipo | Unidades | Peças necessárias |
|---|---|---|---|
| T1 (tropas) | `mech` | `dagger`, `mace`*, `nova`, `crawler` | `body`, `base`, `leg` |
| T1 (tropas) | `tank` | `stell` | `body`, `treads` |
| T1 (tropas) | `legs` | `merui` | `body`, `leg`, `leg-base` |
| T1 (super) | `hover` | `elude` | `body` |
| T2 (selva) | `mech` | `mace`, `pulsar` | `body`, `base`, `leg` |
| T2 (selva) | `tank` | `locus` | `body`, `treads` |
| T2 (selva) | `legs` | `atrax`, `cleroi` | `body`, `leg`, `leg-base` (`joint`, `foot` p/ `atrax`) |
| T4 (campeões) | `tank` | `vanquish` | `body`, `treads` |
| T4 (campeões) | `legs` | `arkyid`, `tecta` | `body`, `leg`, `leg-base`, `foot` |
| T4 (campeões) | `mech` | `vela`, `scepter` | `body`, `base`, `leg` |
| T5 (monstros) | `mech` | `reign` | `body`, `base`, `leg` |
| T5 (monstros) | `tank` | `conquer` | `body`, `treads` |
| T5 (monstros) | `legs` | `corvus`, `toxopid`, `collaris` | `body`, `leg`, `leg-base` (+ `joint`, `foot` em `corvus`/`toxopid`) |

**Padrão de orientação e escala:**
- Frente da unidade voltada para `-Z` (ou `+Y` no Blender antes de exportar em glTF Y-up).
- Pivô centralizado na origem `(0, 0, 0)` com a base apoiada em `Y = 0`.
- Segmentos de perna (`leg`, `leg-base`) alinhados ao eixo `X` para permitir esticar entre âncora, junta e pé.
