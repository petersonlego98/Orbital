# Dark Nebula — artefatos: recursos, valores e espaço de porão

**Tipo:** relatório de pesquisa (web + teste em dispositivo)
**Data:** 8 de dezembro de 2026
**Fontes:** wiki oficial do Hades' Star (páginas Artifacts, Transport, Spaceships,
Dark Nebula Prepping), changelog Dark Nebula (2023-10-18) e telas do jogo no
emulador 192.168.4.8:5556 (Estrela Amarela, janela Produção, Estação de Pesquisa).

## 1. O que é um artefato

Objetos encontrados em **planetas moribundos** de Estrelas Vermelhas e trazidos
de volta à Estrela Amarela pelo Cargueiro. Existem seis tipos:

| Tipo | Cor | Módulos que desbloqueia | Reforça (Orbital) |
|---|---|---|---|
| Transport | amarela | economia de envios (Trade) | Cargueiro (logística) |
| Miner | roxa | mineração (Mining) | Mineração |
| Weapon | vermelha | armas | Arma |
| Shield | azul | escudos | Escudo |
| Combat | verde | suporte/combate | Combate |
| Drone | laranja | drones | Combate (suporte) |

O **nível do artefato é o nível da Estrela Vermelha** de onde ele veio (RS1…RS12).
Cada planeta moribundo guarda até **4 artefatos** (os 4 pontinhos coloridos sobre
o planeta), um de cada tipo sorteado — o balanceamento oficial presume limpar um
setor de planeta e extrair os 4.

## 2. Quanto cada artefato vale (tabela completa L1–L12)

Os **mesmos valores valem para qualquer tipo** — o que muda por tipo é o blueprint
que ele concede (§4). Valores da wiki; bônus multiplicam tudo (§5).

| Nível | Ton (espaço) | Tempo de carga | Salvamento (créditos imediatos) | Pesquisa (tempo) | Pesquisa (créd.) | Pesquisa (XP) | Blueprints |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 1 | 6s | 120 | 20min | 200 | 100 | 1 |
| 2 | 2 | 10s | 160 | 20min | 250 | 250 | 2 |
| 3 | 2 | 20s | 500 | 1h | 800 | 500 | 3 |
| 4 | 3 | 1min | 600 | 2h | 1.000 | 750 | 6 |
| 5 | 4 | 1min | 800 | 3h | 1.500 | 1.000 | 10 |
| 6 | 5 | 1min | 1.000 | 3h | 2.000 | 1.250 | 10 |
| 7 | 6 | 1min | 1.250 | 3h | 2.500 | 1.500 | 10 |
| 8 | 7 | 1min | 1.500 | 3h | 3.000 | 2.000 | 10 |
| 9 | 8 | 1min | 2.000 | 3h | 4.000 | 2.500 | 10 |
| 10 | 20 | 1min | 2.500 | 3h | 5.000 | 3.000 | 10 |
| 11 | 40 | 1min | 3.000 | 3h | 6.000 | 3.500 | 10 |
| 12 | 50 | 1min | 3.500 | 3h | 7.000 | 4.000 | 10 |

Leitura rápida:

- **Pesquisar sempre rende mais que salvar** (créditos + XP + blueprints), mas
  demora: T1/T2 = 20min, T3 = 1h, T4 = 2h, T5+ = 3h. Salvar é o “preciso de
  crédito agora” e rende ~55–65% dos créditos da pesquisa.
- A curva de **toneladas** é suave até T9 (1,2,2,3,4,5,6,7,8) e explode em
  T10–T12 (20, 40, 50) — o salto de porão é o gargalo do endgame, não a pesquisa.
- **Tempo de carga** (6s→1min) é a janela de vulnerabilidade do Cargueiro no
  planeta: artefato alto = 1 minuto parado carregando enquanto a estrela morre.

## 3. Quanto espaço cada um consome da nave

A unidade é **tonelada de porão**. Artefato e envios (shipments) dividem o mesmo
porão; não existe “1 slot por item” no Dark Nebula.

### Porão base do Cargueiro por nível de modelo (Dark Nebula)

| Nível do Cargueiro | Porão base (ton) | Custo de produção | Custo do modelo | Tempo de upgrade | Hidrogênio |
|---:|---:|---:|---:|---:|---:|
| 1 | 1 | 250 | — | imediato | 2/100UA |
| 2 | 2 | 1.000 | 2.000 | 2min | 3,6/100UA |
| 3 | 3 | 5.000 | 60.000 | 1 dia | 5,2/100UA |
| 4 | 4 | 100.000 | 300.000 | 3 dias | 6,8/100UA |
| 5 | 6 | 200.000 | 1.000.000 | 7 dias | 10/100UA |
| 6 | 18 | 800.000 | 7.000.000 | 10 dias | 24/100UA |
| 7 | 60 | 2.000.000 | 31.500.000 | 10 dias | 50/100UA |

### Módulo Extensão de Baía de Carga (Cargo Bay Extension)

Soma **toneladas** ao porão (níveis 1–15): **+1, +2, +3, +4, +5, +6, +7, +9, +11,
+13, +16, +18, +22, +26, +40**, ao custo de mais hidrogênio por distância
(1,6 → 30/100UA). Blueprints desse módulo vêm de artefatos de Transporte ≥ L1 —
ou seja, o porão cresce pesquisando os próprios artefatos.

### Exemplos práticos (base sem extensão)

| Cargueiro | O que cabe |
|---:|---|
| L1 (1t) | 1 artefato T1 |
| L2 (2t) | 1×T2 ou 2×T1 |
| L3 (3t) | 3×T1, 1×T2+1×T1, 1×T4 |
| L5 (6t) | 1×T7 sozinho (6t), ou 2×T3+T2 (2+2+2), ou 6×T1 |
| L6 (18t) | 1×T10 **não cabe** (20t) — precisa da Extensão; 2×T9 (8+8) cabe, sobram 2t |
| L7 (60t) | 1×T12 (50t) com 10t de sobra; ou 30×T2 |

Dicas oficiais da comunidade confirmam a leitura: “dois Cargueiros de duas
toneladas até a RS3” e “dois artefatos L2 pesam quatro toneladas combinadas”.

## 4. Blueprints por tipo e nível (o que cada artefato desbloqueia)

Artefato concede blueprints de **todos os módulos do tipo até o seu nível**
(ex.: artefato de Arma L4 rende blueprints de todos os módulos de arma ≤ L4).
Desbloqueios novos por nível — Transporte: L1 Cargo Bay Extension · L2 Shipment
Computer · L3 Rush, Cargo Repair · L4 Trade Burst, Stealth · L5 Shipment Drone ·
L6 Red Star Life Extender · L7 Relic Drone · L8 Dispatch · L9 Cargo Rocket.
Minerador: L2 Mining Boost · L3 Hydrogen Replicator, Artifact Boost · L4 Remote
Mining, Genesis · L5 Enrich · L6 Crunch · L7 Hydrogen Upload · L8 Hydrogen
Rocket · L9 Blast Drone. Arma: L2 Laser · L3 Mass Battery · L4 Battery · L5 Dual
Laser · L6 Barrage · L8 Dart Launcher · L9 Chain Ray · L11 Rocket Launcher · L12
Pulse. Escudo: L2 Alpha Shield · L3 Impulse Shield · L4 Regenerating Shield ·
L5 Omega Shield · L6 Blast Shield · L7 Mirror Shield · L8 Ally Shield · L10
Motion Shield. Combate: L2 EMP · L3 Solitude · L4 Fortify · L5 Teleport, Weapon
Amplifier · L6 Destiny, Barrier · L7 Vengeance, Delta Rocket · L8 Leap, Bond ·
L9 Suspend · L10 Omega Rocket · L11 Remote Bomb. Drone: L5 Decoy Drone · L6
Repair Drone · L7 Rocket Drone · L8 Laser Turret · L10 Chain Ray Turret · L11
Delta Drones · L12 Drone Squad.

Pesquisar o **módulo** com blueprints é uma segunda fila na Estação de Pesquisa
(custo em créditos + tempo por nível do módulo; segundo slot de pesquisa de
módulos destrava ~RS5). Blueprints **não são gastos** ao aprimorar — são um
portão de desbloqueio, não moeda.

## 5. Bônus que multiplicam os valores

- **Estrela Vermelha Sombria (Dark Red):** +100% em tudo (artefatos valem o dobro).
- **Corporação:** bônus de corporação sobre artefatos.
- **Módulo Artifact Boost** (Minerador, desbloqueado por artefato Minerador L3).
- **Starter Pack 2:** +40% **só nos blueprints** (não pega créditos/XP).
- Na tela de fila vista no aparelho, artefatos RS1 aparecem com selo **+50%** e
  custo de **10 cristais** para enfileirar — um impulso pago opcional sobre o
  valor base da tabela; o restante da tela de fila (8 slots, pesquisa automática
  um por vez, artefato não descarrega com fila cheia) foi confirmado na própria
  janela de ajuda do jogo.

## 6. O que isso sugere para os nossos artefatos do Orbital

Nossa equivalência atual (`ExpeditionClock`): custo em minério por nível
15/25/40/65/100/160 e recompensa +T níveis de módulo. Comparando com os números
reais acima, três ajustes naturais se desenham:

1. **Espaço de porão**: hoje o artefato não ocupa nada no núcleo — abstração
   aceitável, mas se um dia a coleta em Gier passar a ter limite de carga, a
   curva de toneladas deles (1,2,2,3,4,5,6,7,8,20,40,50) é a régua pronta:
   artefato T10+ seria o “item grande” que força escolher o que levar na retirada.
2. **Tempo de pesquisa por nível**: hoje 60s flat; deles é 20min/20min/1h/2h/3h…
   Uma escada comprimida (ex.: 30s/1min/2min/4min/8min/15min por T) daria peso
   de progressão aos Hs altos sem travar a sessão.
3. **Valor de salvamento/reciclagem**: nossa reciclagem por nível já segue a
   ideia; a tabela deles dá a proporção sã: salvar rende ~55–65% dos créditos de
   pesquisar — nossas taxas atuais estão abaixo disso, o que é seguro.

## Fontes

- Wiki Hades' Star — Artifacts (tabela Comprehensive Overview; wikitext bruto)
- Wiki — Spaceships / Transport (porão base DN por nível; tabela pré-DN só para
  contraste), Transport Modules (Cargo Bay Extension), Dark Nebula Prepping
- Blog oficial — Dark Nebula upgrade guide e changelog (2023-10-18)
- Sessão no aparelho: Produção (estações/naves), Estação de Pesquisa (fila,
  artefatos RS1 com +50%/10 cristais), Mineradora (0/20 de hidrogênio), objetivos
  guiados e exploração de setor (1.500 créditos)
