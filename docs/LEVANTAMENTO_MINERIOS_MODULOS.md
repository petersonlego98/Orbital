# Levantamento de minérios por categoria de módulo (armas, suporte, broca)

**Tipo:** relatório de levantamento (executado sobre o código, 8 de dezembro de 2026)
**Método:** `ModuleOreSurveyTest` (lança a aplicação headless e imprime as tabelas
abaixo a partir dos dados reais de conteúdo). Categorias = mesma classificação da
tela de pesquisa de módulos (`ResearchDialog.collectEntries`): **arma** (torres e
módulos sem categoria de suporte), **suporte**, **broca** (mineração), **casco**
(armadura, bônus). Três lentes por minério: blocos que usam (:unidade), soma dos
requisitos de pesquisa-base e custo total de upgrade até o nível máximo
(`ModuleLevels.cost` somado dos níveis 2→10) — a terceira é a que manda no jogo.

## 1. Totais medidos

### Arma — 26 blocos (torres)

| Minério | Blocos | Pesquisa (base) | Construção | Upgrade até L10 |
|---|---:|---:|---:|---:|
| cobre | 14 | 161.050 | 4.095 | **3.985.989** |
| silício | 14 | 143.200 | 4.265 | **3.544.200** |
| grafite | 14 | 88.400 | 2.789 | 2.187.900 |
| berílio | 5 | 61.200 | 2.050 | 1.514.700 |
| liga de surto | 5 | 47.300 | 1.375 | 1.170.675 |
| carbeto | 4 | 36.400 | 990 | 900.900 |
| chumbo | 6 | 33.170 | 990 | 820.959 |
| tório | 5 | 32.300 | 900 | 799.425 |
| tungstênio | 4 | 30.100 | 950 | 744.975 |
| metavidro | 3 | 28.700 | 745 | 710.325 |
| titânio | 6 | 18.800 | 550 | 465.300 |
| tecido de fase | 2 | 18.200 | 500 | 450.450 |
| plastânio | 4 | 17.400 | 500 | 430.650 |
| óxido | 6 | 13.630 | 480 | 337.344 |

### Suporte — 13 blocos

| Minério | Blocos | Pesquisa (base) | Construção | Upgrade até L10 |
|---|---:|---:|---:|---:|
| silício | 12 | 39.300 | 1.165 | **972.675** |
| chumbo | 7 | 23.200 | 685 | **574.200** |
| titânio | 7 | 19.200 | 580 | 475.200 |
| tungstênio | 3 | 7.800 | 240 | 193.050 |
| tório | 3 | 6.700 | 210 | 165.825 |
| liga de surto | 2 | 5.600 | 170 | 138.600 |
| plastânio | 3 | 5.400 | 170 | 133.650 |
| grafite | 2 | 4.500 | 140 | 111.375 |
| cobre | 3 | 3.100 | 105 | 76.725 |
| berílio | 1 | 2.600 | 80 | 64.350 |
| óxido | 2 | 2.100 | 70 | 51.975 |
| tecido de fase | 1 | 1.200 | 40 | 29.700 |

### Broca (mineração) — 8 blocos-drill

| Minério | Blocos | Pesquisa (base) | Construção | Upgrade até L10 |
|---|---:|---:|---:|---:|
| silício | 5 | 16.400 | 560 | **405.900** |
| tungstênio | 2 | 10.400 | 320 | 257.400 |
| tório | 2 | 7.600 | 225 | 188.100 |
| berílio | 3 | 4.510 | 230 | 111.624 |
| cobre | 4 | 3.610 | 130 | 89.349 |
| grafite | 3 | 2.100 | 100 | 51.975 |
| titânio | 2 | 2.100 | 70 | 51.975 |
| óxido | 2 | 800 | 45 | 19.800 |

### Casco (bônus) — 12 placas

Tudo pequeno e diluído: o maior é tório (34.650 até L10 em 2 blocos), seguido de
tecido de fase (32.175), liga de surto (25.740), berílio (24.750) e tungstênio
(22.275). Cada placa consome principalmente o próprio minério homônimo.

### Armas nativas (sem bloco) — 12 grupos

Custo sintético de `ModuleLevels.cost(null, …)`: cobre 15.768 e chumbo 7.884 no
total até o L10 de todos os grupos — dois orders de grandeza abaixo das torres.

### Brocas construíveis (fora de módulos)

**Zero.** Nesta fork toda broca de minério é módulo dorsal (`moduleOnly`); não
existe `Drill` construível fora das categorias acima.

## 2. Universais e exclusivos

- **Silício é o gargalo nº1 do jogo de módulos**: 31 blocos (14 arma + 12 suporte
  + 5 broca), topo em suporte e broca, nº2 em arma. Quem não tem silício não sobe
  quase nada.
- **Cobre** é o nº1 de arma em volume (14 blocos), mas irrelevante em suporte e
  broca; é a “moeda geral” via armas nativas (que só usam cobre+chumbo).
- **Grafite** aparece em 14 blocos de arma (empatado em largura com cobre/silício)
  mas em quantidades pequenas por bloco — é minério de *largura*, não de volume.
- **Carvão não aparece em nenhuma categoria** (zero blocos de módulo o usam);
  seu papel é construção civil/combustível, não módulos.
- Exclusivos por categoria: **suporte** nunca toca cobre em volume (só 3 blocos,
  76k) nem carvão; **broca** nunca usa chumbo, metavidro, plastânio, tecido de
  fase ou liga de surto; **arma** é a única consumidora séria de carbeto e
  metavidro.

## 3. Nosso mapeamento atual de artefatos vs. demanda medida

| Minério | Tipo hoje | Demanda medida | Veredito |
|---|---|---|---|
| cobre | cargueiro | nº1 arma (14 blocos) | manter (moeda geral/logística) |
| chumbo | cargueiro | nº2 suporte, base das nativas | manter |
| petrônio | cargueiro | — (curinga) | manter |
| carvão | mineração | **zero em módulos** | **remover (fica cru)** |
| grafite | mineração | arma: 14 blocos (maior largura) | **mover para arma** |
| silício | mineração | nº1 suporte e broca; nº2 arma | manter (broca é o gargalo) |
| metavidro | mineração | arma nº10 (710k) | mover para arma |
| titânio | combate | suporte nº3 | manter |
| tungstênio | combate | broca nº2, suporte/arma altos | manter (broca poderia brigar) |
| óxido, carbeto | combate | arma/suporte menores | manter |
| tório | arma | arma nº8, broca nº3 | manter |
| liga de surto etc. | arma | arma sempre presente | manter |
| berílio | escudo | arma nº4, broca nº4, casco presente | manter (transversal_casco) |
| plastânio, tecido de fase | escudo | casco baixo; arma/suporte médios | manter (volume pequeno) |

Aplicado nesta rodada: **grafite → arma**, **metavidro → arma**, **carvão sai do
empacotamento** (fica recurso cru). O resto do mapeamento resistiu à medição.

## 4. O gap de suprimento (o achado mais importante)

Demanda ≠ oferta em Gier: os veios centrais de hoje só dropam **cobre, tório e
berílio** (titânio só em ilha de pedra, que o sorteio atual quase nunca gera;
chumbo, de ilha de gelo com chance 0, nunca). Ou seja:

- **Silício** (nº1 em suporte/broca) e **grafite** (14 blocos de arma) **não são
  farmáveis na expedição** — os artefatos Mineração/Arma de maior valor não têm
  fonte lá dentro.
- Recomendação de adaptação (próxima rodada, se aprovada): adicionar à Gier um
  tipo de ilha rochosa/silicática que drope **silício** (e uma fonte de grafite),
  espelhando a distribuição deles (artefato certo na estrela certa). Sem isso, o
  mapeamento correto não se paga em jogo.

## 5. Reprodução

`tests/src/test/java/ModuleOreSurveyTest.java` — imprime as tabelas acima a cada
execução (`:tests:test --tests "*ModuleOreSurveyTest"`, procurar `SURVEY-` na
saída). Totais de upgrade somam `ModuleLevels.cost(block, L)` para L=2..10
(inclui o multiplicador 1+(L−1)·0,35 da pesquisa de módulos).
