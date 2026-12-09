# Dark Nebula (Hades' Star) testado no aparelho — ideias equivalentes para o Orbital

**Tipo:** relatório de pesquisa (teste em dispositivo via adb, 192.168.4.8:5556)
**Data:** 8 de dezembro de 2026
**Fonte:** sessão existente no emulador (conta `Petersongta4`), Play Store oficial
(`com.ParallelSpace.Cerberus2`, Parallel Space). Telas vistas em primeira mão:
sistema inicial (Estrela Amarela) em grade hexagonal de setores; estação de
Transmissão de Carga, Estaleiro, Estação de Pesquisa, Sensores (curto alcance e de
Estrelas Vermelhas nível 2); janela **Produção** (estações com custo/tempo/limite
0/1 e naves com capacidade de frota 4/4, custo e “melhorar modelo”); **Estação de
Pesquisa** com fila de 8 artefatos; detalhe da Mineradora (velocidade, setores de
mineração, velocidade/capacidade de hidrogênio, nichos de módulo); economia em
créditos, hidrogênio (custos de salto 25+/50+/100+ nos botões) e cristais (216);
objetivo guiado no topo (“Ocupe sua estação de pesquisa • Selecione seu Cargueiro”);
exploração de setor desconhecido por 1.500 créditos. O salto para uma Estrela
Vermelha não chegou a ser completado no teste (seleção de setor/estação disputou
o toque); o modo foi coberto pela descrição oficial e guias.

## O que o jogo é, em uma frase por sistema

- **Estrela Amarela (casa):** sistema fixo seu, ninguém saqueia offline; planetas
  geram **envios (shipments)** recorrentes que cargueiros entregam por créditos;
  mineradoras coletam hidrogênio de campos de asteroides em **padrões** definidos;
  planetas sobem de nível (rendimento/valor/período/armazenamento) com upgrade em
  1 clique na janela da Estrela Amarela, que também lista planetas e gráficos de
  renda/despesa de 2 semanas.
- **Estrelas Vermelhas:** incursões cooperativas contra tempo — a estrela entra em
  supernova em ~10 min; naves Cerberus (NPC) guardam planetas com **artefatos por
  tipo** (Cargueiro/Minerador/Combate/Arma/Escudo…). Sair com artefatos custa
  hidrogênio crescente (tirar mais custa mais); ficar para trás na supernova perde
  a nave. Artefatos voltam para a **Estação de Pesquisa**, que os pesquisa um a um
  em fila (8 slots): nível mais alto = mais recompensa e módulos mais raros;
  excesso/nível baixo **recicla em renda diária** na hora. **Estrelas Vermelhas
  Sombrias** = versão difícil (3 jogadores, inimigos reforçados, artefatos +100%,
  temporadas/placares).
- **Estrelas Azuis:** arena PvP de ~3 min, 5 jogadores, 1 encouraçado cada, estrela
  colapsando; renda diária **garantida mesmo perdendo**; nave nunca se perde.
- **Estrelas Brancas:** guerra de Corporações de 5 dias, assíncrona (dá para jogar
  em sessões curtas), com **Máquina do Tempo** para prever o resultado antes de
  comprometer a frota, bônus para o azarão (underdog) e recompensas de corporação
  inteira (bônus temporário de artefatos renovável com vitória).
- **Estrelas Quânticas:** campo gigante da corporação inteira contra bases Cerberus.
- **Naves e módulos:** 3 classes — Cargueiro (transporte), Mineradora (hidrogênio),
  Encouraçado (combate totalmente personalizável). Mais de 60 módulos de
  arma/escudo/drone/foguete/suporte, pesquisáveis e aprimoráveis; cada nível novo
  de Estrela Vermelha destrava módulos desejáveis. Modelos de nave sobem de nível
  com créditos. Manifesto de design do Dark Nebula: todo módulo aprimorável deve
  valer a pena, e cada módulo poderoso tem um **contragolpe** claro.

## Equivalências com o que o Orbital já tem

| Dark Nebula | Orbital (já existe) |
|---|---|
| Estrela Amarela / planetas com envios | Setores de Quatia com produção/exportação (`SectorInfo`, pads de lançamento com destino) |
| Mineração por padrões com mineradoras | `MinerAI` + ordens de mineração por mineral (tablet/barra compacta) |
| Estrela Vermelha (incursão cronometrada, extrair e sair) | Expedição em Gier (30 min em tempo real, carga no núcleo, campo regenerado) |
| Estrela Azul (arena curta, recompensa diária garantida) | Battle Royale 1x1–8x8 |
| Estrelas Brancas / Corporações | Esquadrões (EOS) + setores de esquadrão em Quatia, invasões de setor |
| Pesquisa de artefatos/módulos com fila e níveis | `ModuleLevels` (níveis 1–10 com timer) + pesquisa de módulos |
| Evolução de construções/naves | `BuildingLevels` + evolução de fábricas (cadeias de unidades) |
| Janela da Estrela Amarela (planetas, gráficos) | `PlanetDialog` (stats por setor: produção, ondas, recursos) |
| Objetivo guiado no topo | Objetivos do mapa (`MapObjectives`) + avisos de melhoria pagável no HUD |

## Ideias equivalentes, priorizadas

### 1. Artefatos tipados da expedição + fila de pesquisa (fit alto)

Hoje Gier devolve recursos brutos ao inventário global. Equivalência direta com a
Estrela Vermelha: certos veios centrais de Gier dropam **artefatos por tipo**
(hoje dá para mapear: cobre→Cargueiro/logística, titânio→Arma, tório→Combate,
berílio→Escudo, e o resto→Minerador) em vez de item cru. Artefato vai para uma
**fila de pesquisa** (8 slots, um por vez, temporizada como os níveis de módulo):
concluído, concede bônus permanente pequeno (ex.: +x% de velocidade de construção
do tipo, +capacidade do núcleo, desconto de custo de módulo da categoria) **ou**
desbloqueia nível de módulo; artefato repetido/barato **recicla** na hora em itens
do inventário global (o “aumentar renda diária” deles). Custo de saída da
expedição escala com artefatos carregados (versão Orbital: cada artefato ocupa
espaço do núcleo que não vira recurso comum — já parcialmente verdade pelo dreno
da carga). Toca: `ExpeditionClock.collectCargo`, novo item-content de artefatos,
`ModuleLevels`, fila em settings (espelho de `ModuleLevels`).

### 2. Janela “Visão de Quatia” (planetas em 1 clique + gráficos)

Espelho da janela da Estrela Amarela: lista dos setores com base (produção,
exportação/importação já calculadas em `SectorInfo`), gráfico simples de
produção × consumo por item nas últimas janelas (`ExportStat.means` já existe) e
**upgrade em 1 clique** das alavancas que já existem (capacidade de armazenamento
do setor, multiplicador de construção). Nenhum sistema novo de economia — só
expor o que o `Universe` já simula offline (produção fora do setor já acumula em
`info.items` quando o setor tem base).

### 3. Recompensa diária garantida + placar no Battle Royale (Estrela Azul)

BR já é o equivalente estrutural (arena, cascos aéreos, loadout de módulos). O que
falta é o laço: **renda diária garantida por participar** (ex.: primeira partida
do dia paga artefato/itens mesmo perdendo), partidas curtas com teto de duração
explícito e **temporada/placar** simples por vitórias (como os placares da
Estrela Vermelha Sombria). Toca: `BattleRoyaleMode` (recompensa de fim de partida
para o inventário global), timestamp diário em settings.

### 4. Padrões de mineração reutilizáveis (mineradoras delas)

Lá, o jogador desenha um **padrão** de setores de mineração e a mineradora o repete
sozinha com retorno automático de carga. Equivalente Orbital barato: salvar a
sequência de ordens de mineração do `MinerAI` como padrão nomeado por unidade
(ordens: mineral alvo → ponto de entrega), executando em loop até cancelar.
Reaproveita `MiningOrderDialog` + ordens atuais; só falta a fila persistente.

### 5. “Colhedora de Estrela” — reabastecer veios (fit com o nosso finite ore)

A Colhedora deles gera campos temporários de hidrogênio perto dos sensores. No
Orbital, um bloco de Quatia (“Reativador de Veios”) que, a cada ciclo, **repõe
parte da reserva dos depósitos finitos próximos** (`OreTier`/saldo por tile já
existem) usando energia — dá uso novo à rede de energia fora do combate e segura
a frustração de veios eternos/exauridos. Toca: bloco novo simples + tick em
`SectorInfo.update` ou no `Universe`.

### 6. Máquina do Tempo da invasão (prévia de resultado, Estrela Branca)

O PlanetDialog já mostra ameaça/ondas do setor; falta a **prévia honesta**: botão
“Simular” que estima a próxima onda vs. defesas atuais (soma de DPS/HP dos blocos
do save via `SectorInfo`/entidades) e mostra veredito provável (segura / cai em
N ondas) sem jogar. Estimativa, não simulação completa — barata e muito útil para
decidir reforçar ou abandonar. Somado ao bônus de “azarão” (recompensa maior ao
recuperar setor muito ameaçado), fecha o laço assíncrono de guerra de esquadrões.

### 7. Objetivo guiado em cadeia para jogador novo

Eles mantêm um banner de objetivo sempre visível (“Ocupe sua estação de pesquisa
• Selecione seu Cargueiro”). O Orbital já tem `MapObjectives` e avisos de melhoria
pagável; o equivalente é uma **cadeia curta e fixa** no HUD (construir o pad grátis
→ abrir a expedição → coletar 1 artefato → pesquisar 1 módulo → lançar ao BR),
avançando por eventos que já existem (`BlockBuildEndEvent`, `ExpeditionClock`,
`ModuleLevels`). Custo baixo, ganho alto de onboarding mobile.

### O que **não** copiar

- Cristais/IAP e grind de anos (crítica recorrente nas avaliações: níveis 13–15
  “ridículos”); a economia do Orbital deve continuar tempo-de-jogo, não tempo-real
  com atalho pago.
- Janelas de 5 dias que punem quem dorme (o próprio Dark Nebula redesenhou as
  Estrelas Brancas para assíncrono — seguir o redesenho, não o original).
- Gating de modo por pertencer a corporação (Estrelas Brancas) como parede de
  conteúdo; esquadrão no Orbital deve acelerar, não trancar.

## Ordem sugerida de implementação

1. **Artefatos tipados + fila de pesquisa** (dá destino permanente ao loot de Gier
   e fecha o laço expedição→progressão que módulos/evolução já pedem).
2. **Colhedora/reativador de veios** (pequeno, joga com o sistema de reservas).
3. **Visão de Quatia** (só expõe dados existentes; ajuda a base inteira).
4. **Recompensa diária do BR** (retém jogador leve com custo quase zero).
5. **Padrões de mineração** e **cadeia de objetivos** (qualidade de vida).
6. **Prévia de invasão (Máquina do Tempo)** por último (estimativa sempre será
   aproximada; precisa de telemetria de defesa decente para não mentir).
