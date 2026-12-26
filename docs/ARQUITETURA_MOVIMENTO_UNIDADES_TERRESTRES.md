# Arquitetura de Movimento das Unidades Terrestres

O movimento das unidades terrestres no Orbital **não usa spritesheet com frames desenhados à mão**. Ele é baseado em **animação procedural**, montando poucos sprites estáticos em camadas dentro de [`UnitType.draw(Unit)`](../core/src/orbital/type/UnitType.java#L1630).

---

## Visão geral do pipeline

```mermaid
flowchart TD
    A["UnitType.draw(unit)"] --> B["Sombra"]
    B --> C{"Tipo de locomoção"}
    C -->|Mechc| D["drawMech(): perna espelhada + base + corpo (seno de walkTime)"]
    C -->|Tankc| E["drawTank(): 18 frames procedurais de esteira (treadTime) + corpo"]
    C -->|Legsc| F["drawLegs(): pé, perna, base da perna e juntas (cinemática no LegsComp)"]
    D --> G["Outline gerado automaticamente e célula do time"]
    E --> G
    F --> G
    G --> H["Armas, DrawPart, módulos dorsais e efeitos"]
```

---

## 1. Mech (ex.: `dagger`, `mace`, `scepter`, `reign`)

- **Sprites base (3 peças estáticas):** `<nome>.png` (corpo), `<nome>-base.png` e `<nome>-leg.png`.
- **Uma única perna desenhada duas vezes espelhada:** não existe desenho de "frame de passo".
- **Como funciona:**
  - [`MechComp`](../core/src/orbital/entities/comp/MechComp.java#L15) acumula a distância percorrida em `walkTime` ([`MechComp.java#L20-L29`](../core/src/orbital/entities/comp/MechComp.java#L20-L29)).
  - [`drawMech(Mechc)`](../core/src/orbital/type/UnitType.java#L2354) posiciona cada perna a partir do **seno de `walkTime`**, esticando/encolhendo o sprite e escurecendo a perna de trás para dar profundidade.
  - O corpo também balança lateralmente e para frente com a mesma função periódica.
- **Resultado:** a cadência da passada acompanha automaticamente a velocidade real da unidade.

---

## 2. Tank (esteiras — ex.: `stell`, `locus`, `vanquish`, `conquer`)

- **Frames gerados por código no carregamento:** existe um único sprite `<nome>-treads.png`.
- **Fatiamento e deslocamento:** no carregamento ([`UnitType.java#L1322-L1324`](../core/src/orbital/type/UnitType.java#L1322-L1324)), o jogo fatia as faixas da esteira (`treadRects`) e gera **`treadFrames = 18`** frames deslocando o padrão continuamente, simulando a esteira rolando.
- **Na renderização:**
  - [`TankComp`](../core/src/orbital/entities/comp/TankComp.java#L28) acumula a distância percorrida em `treadTime` ([`TankComp.java#L110`](../core/src/orbital/entities/comp/TankComp.java#L110)).
  - [`drawTank()`](../core/src/orbital/type/UnitType.java#L2217) seleciona o frame `(int)unit.treadTime() % treadFrames`, espelha para os dois lados e desenha o corpo por cima.

---

## 3. Legs (aranhas / multi-pernas — ex.: `atrax`, `arkyid`, `toxopid`, `merui`, `cleroi`, `tecta`, `collaris`)

- **Montagem por peças (até 5 sprites por perna):** pé, perna, base da perna, junta e junta da base.
- **Cinemática simples sem frames:**
  - [`LegsComp`](../core/src/orbital/entities/comp/LegsComp.java#L23) mantém o pé plantado no chão até que o corpo se afaste além do limite; nesse instante o pé é movido para a frente (passo discreto).
  - [`drawLegs()`](../core/src/orbital/type/UnitType.java#L2239) estica os segmentos entre os pontos calculados (âncora, junta e pé).

---

## Camadas adicionais por cima da locomoção

Independente do tipo de locomoção, [`UnitType.draw(Unit)`](../core/src/orbital/type/UnitType.java#L1630) compõe camadas separadas:

1. **Sombra** projetada sob a unidade.
2. **Outline** gerado automaticamente em volta do conjunto.
3. **Célula colorida do time** (`cellRegion`).
4. **Armas** (cada uma com sprite, montagem, recuo e rotação próprios).
5. **Partes animadas (`DrawPart`)** para detalhes mecânicos, brilho e calor.
6. **Módulos dorsais** (específicos do Orbital) e **efeitos** (fumaça, faíscas, status).

---

## Vantagem e limitação

- **Baixo custo de arte:** um artista desenha poucas peças estáticas por unidade (corpo, base, uma perna ou esteira), e o código sintetiza todo o movimento.
- **Estética característica:** por nascer de fórmulas geométricas e peças rígidas, o movimento tem aquele caráter mecânico/rígido típico do Mindustry.

---

## Relação com o modo MOBA 5v5 (3D)

No modo MOBA 5v5 ([`MobaSceneRenderer.java`](../core/src/orbital/graphics/g3d/MobaSceneRenderer.java)), os modelos 3D completos gerados no Tripo são malha única (sem articulação de pernas), então a locomoção também é procedural, mas aplicada ao corpo inteiro por meio de `animate()` (interpolação de posição, fase contínua, inclinação em curva, transferência lateral de peso, *squash* de impacto, arfagem de aceleração/frenagem e poeira na pisada).
