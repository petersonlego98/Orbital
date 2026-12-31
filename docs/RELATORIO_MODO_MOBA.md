# Relatorio — modo MOBA 5v5

> Em PowerShell, defina `$env:ORBITAL_ADB_DEVICE` com o endereço e a porta do aparelho de teste.

O [plano de melhorias do MOBA 5x5](PLANO_MELHORIAS_MOBA_5X5.md) organiza as pendências da seção 6 e os testes de desempenho, jogabilidade e rede.

> **Atualização de 25/12/2026:** o mapa passou de 72×72 para **288×288 tiles** e os
> alcances/velocidades deixaram de ser fixos por papel — agora vêm das armas reais do
> jogo 2D (`MobaRanges`). Os números das seções 1–5 são os da primeira versão; o que
> mudou está resumido na [seção 7](#7-atualização-de-25122026).

Modo de jogo 5v5 com a identidade do Orbital: times azul e vermelho, mapa simetrico de
tres rotas com selva neutra, ondas de tropas, torres, inibidor, Núcleo, ouro, experiencia,
niveis, habilidades, loja, monstros da selva e reforcos de rota. Nenhum nome, mapa ou
arte de terceiros foi usado.

O elenco segue o tier das unidades terrestres do catalogo 3D (`units3d.json`):

| Tier | Papel no MOBA |
|---|---|
| T1 | tropas das rotas (minions) |
| T2 | acampamentos da selva (creeps) |
| T4 | os 5 campeoes que o jogador pode usar (um por funcao) |
| T5 | os 5 monstros da selva, que viram reforco de rota para quem os domina |

T0 (renale, latum) e T3 ficam fora do modo.

Codigo novo em `core/src/orbital/game/moba/` (e cena/HUD em `graphics/g3d` e `ui`):

| Arquivo | Papel |
|---|---|
| `MobaMap.java` | Layout do mapa (72x72 tiles, 8 unidades de mundo por tile): 3 rotas, bases, 26 estruturas, 4 acampamentos da selva, 5 covis de monstros, grade de tiles e simetria. |
| `MobaRoster.java` | Dados por tier: campeoes T4 (5 funcoes), tropas T1 (com variantes), estruturas, acampamentos T2 em bando, monstros T5 e 8 itens da loja. |
| `MobaMatch.java` | Motor de regras sem graficos: ondas, movimento nas rotas, alvos, dano, abates, assistencias, ultimo golpe, ouro, xp, niveis, habilidades, itens, acampamentos em bando, monstros, captura e envio de reforcos, respawn e vitoria. Deterministico por semente. |
| `MobaMode.java` | `rulesName = "moba"`, preset de regras, mapa "MOBA 5v5" e gerador do setor (`generate`). |
| `MobaRuntime.java` | Roda a partida dentro do mundo: hooks de inicio/update, espelha campeoes, tropas, acampamentos, monstros e reforcos no setor. |
| `graphics/g3d/MobaSceneRenderer.java` | Cena 3D do modo: camera orbital, chao por tiles, marcas, estruturas em blocos e unidades desenhadas com `GroundUnitRenderer` / `GroundUnits3D`. |
| `ui/dialogs/MobaDialog.java` | Dialogo em tela cheia com a cena 3D, HUD (placar, selva, pausa, feed, cartoes dos 5 campeoes do azul, controles) e painel de resultado. |

Integracao com o resto do jogo:

- `Gamemode.moba` adicionado **no fim** do enum (ordinal 7): os ordinais 0..6 de
  survival, sandbox, attack, pvp, editor, testFeatures e battleRoyale nao mudaram
  (ha teste guardando isso).
- `Rules.mode()` reconhece `modeName = "moba"` e devolve `Gamemode.moba`.
- Entrada no menu desktop (`MenuFragment.desktopButtons`) com `mode.moba.name`,
  abrindo `MobaDialog`.
- Chaves `mode.moba.name` e `mode.moba.description`, e as chaves do HUD (`moba.controls`,
  `moba.again`, `moba.blue.wins`, `moba.red.wins`, `moba.draw`, `moba.result`,
  `moba.score`, `moba.jungle`, `moba.paused`) em `bundle.properties` e
  `bundle_pt_BR.properties`.
- Nenhum outro modo foi alterado: `BattleRoyaleModeTest` e `TestNewFeaturesModeTest`
  continuam passando.

## 1. Mapa

- Tamanho 72x72 tiles (576x576 unidades de mundo), base azul em (10, 10) e vermelha
  em (62, 62). Simetria por rotacao de 180 graus em torno do centro: tile (x, y)
  espelha em (71-x, 71-y); a rota de cima espelha na de baixo e a do meio em si mesma;
  cada estrutura e cada acampamento tem um gemeo espelhado. `MobaMap.isSymmetric()`
  confere tiles, pontos das tres rotas, as 26 estruturas, os 4 acampamentos e os 5 covis.
- Rotas (comprimento em tiles): topo 104, meio 73,54, base 104. Todas comecam no
  Núcleo azul e terminam no Núcleo vermelho.
- Estruturas por time: 9 torres (3 por rota: externa, media e interna), 3 inibiroes
  (um por rota, antes da base) e 1 Núcleo, num total de 26. Na rota, saindo da base:
  inibidor (14% do comprimento), torre 3 (22%), torre 2 (31%), torre 1 (40%). O time
  vermelho usa as mesmas fracoes a partir da propria base.
- Poço (zona de cura e renascimento): atras do Núcleo, em (5,5; 5,5) e (66,5; 66,5),
  raio 6,5 tiles.
- Selva: 4 acampamentos neutros espelhados, 2 por metade (um grande e um pequeno por
  lado), com respawn de 70 s e 60 s.
- Covis de monstros T5: 6 pontos, tres pares espelhados — (22, 46) com (50, 26),
  (31, 18) com (41, 54) e (32, 41) com (40, 31) — todos na selva e fora das rotas.
  O covil central em (36, 36) foi retirado: fica sobre a rota do meio e, com bloqueio
  rigido, fecharia a passagem. `MobaMap.isSymmetric()` confere tambem que cada covil
  tem um gemeo espelhado.
- Grade de tiles: 1380 de rota, 2448 de selva, 472 de base e 884 de parede.

## 2. Elenco por tier

Cada entidade de combate e uma unidade terrestre do catalogo 3D (`units3d.json`); o campo
`unit` guarda o nome para o renderizador 3D.

- **Campeoes (T4, um por funcao):** tanque `vanquish` (topo), lutador `arkyid` (selva),
  mago `vela` (meio), atirador `scepter` (inferior) e suporte `tecta` (inferior). Os dois
  times comecam com os mesmos cinco. Os atributos base por funcao sao os mesmos de antes
  (vida 720/630/520/540/570, dano 52/62/68/66/46, armadura 42/32/22/24/27, alcance
  1,8/1,9/6,5/6,2/5,5) e o tier soma +12 de vida, +2 de dano, +1,5 de armadura e +0,03 de
  velocidade por nivel.
- **Tropas (T1):** cada tipo de tropa sorteia variantes T1 em sequencia
  (`MinionDef.unitFor`): corpo a corpo `{dagger, crawler}` (480 vida, 28 dano, 20 ouro,
  35 xp), a distancia `{stell, nova}` (300, 24, 18, 30), cerco `{merui}` (850, 55, 45, 60)
  e super `{elude}` (1900, 80, 60, 90). As seis unidades T1 aparecem nas ondas.
- **Acampamentos (T2, em bando):** cada acampamento e um bando de creeps T2 que divide o
  ponto e renasce junto. Grande: `cleroi` 700 vida / 40 dano / 20 armadura / 45 ouro /
  70 xp, `atrax` 450 / 24 / 12 / 25 / 40 e `locus` 400 / 22 / 15 / 20 / 30 (total 1550 de
  vida, 90 de ouro, 140 de xp; respawn 70 s). Pequeno: `mace` 380 / 16 / 6 / 25 / 40 e
  `pulsar` 300 / 14 / 4 / 20 / 30 (total 680 de vida, 45 de ouro, 70 de xp; respawn 60 s).
  Os membros ficam em circulo ao redor do ponto (raio 1,1 tile).
- **Monstros (T5):** os covis usam `reign`, `corvus`, `conquer`, `collaris` e
  `toxopid` em sequencia (`MobaRoster.monsterAt(covil)`); como sao 6 covis para 5
  unidades T5, o sexto (40, 31) reaproveita `reign`. Todos tem os mesmos atributos:
  3000 de vida, 170 de dano, 32 de armadura, alcance 2,4, intervalo 1,15 s,
  velocidade 1,9, 240 de ouro, 280 de xp e respawn de 150 s.
- **Estruturas:** torre 4200 de vida, 160 de dano, 35 de armadura, alcance 7,5; inibidor
  3200 de vida; Núcleo 6500 de vida.

## 3. Regras

- **Ondas**: a primeira aos 5 s, depois a cada 30 s. Cada rota recebe, por time, 3
  tropas corpo a corpo, 3 a distancia e 1 de cerco a cada terceira onda. Depois que o
  inibidor daquela rota cai, a onda do time adversario ganha 1 super tropa. Tropas
  ficam 8% mais fortes a cada 5 min para a partida convergir.
- **Fila**: a onda nao nasce inteira; fica numa fila (`PendingWave`) e cada minion so
  sai quando o anterior andou 1,7 tile (`fileSpacing`) e o ponto de saida esta livre,
  sempre na linha central da rota (`lateral = 0`) e na ordem corpo a corpo → distancia →
  cerco → super. O espacamento de 1,7 tile vem do bloqueio rigido: com raio 0,8, dois
  minions precisam de 1,6 tile entre centros para nao se sobrepor.
- **Movimento**: cada unidade tem um progresso na rota (medido da base azul) e um
  deslocamento lateral. Ela para e ataca quando tem alvo no alcance; senao avanca ate
  a primeira estrutura inimiga viva a frente (margem de 0,8 tile). O Núcleo fica no fim
  da rota. Nas curvas, `MobaMap.walkerPos` mistura suavemente a normal dos dois
  segmentos (`cornerBlend = 3` tiles) para a linha lateral nao saltar.
- **Colisao (bloqueio rigido, sem empurrao)**: nenhuma unidade entra em outra nem no
  raio de torre, inibidor ou Núcleo (folga de 0,25 tile); as paredes tambem bloqueiam.
  Quem anda na rota desvia de lado ate `lateralLimit(e) = 2,2 + raio + 0,3` tiles,
  testando os dois lados e desempatando pela paridade do `id`; quem para na borda de
  uma estrutura e fica fora de alcance se aproxima de lado (`closeInOnStructure`).
  Campeoes e selva andam em `x, y` livres (`freeMove`), contornando o obstaculo mais
  proximo pela tangente com 0,5 s de compromisso (`avoidDir`/`avoidTime`) e girando a
  direcao em passos de 35 graus se estiverem cercados. Campeoes nascem em
  `MobaMap.fountainSlot` e acham o primeiro ponto livre da rota (`freeLaneProgress`).
- **Tiros**: cada ataque cria um `Projectile` no motor (origem, alvo, unidade, tipo,
  velocidade, dano). O projetil voa a 16 (estrutura), 14 (campeao), 12 (minion), 11
  (reforco e acampamento) ou 10 (monstro) tiles por segundo e o dano so e aplicado
  por `dealDamage` quando ele alcanca o alvo; se o alvo morrer antes, o projetil se
  perde. Limite de 600 projeteis simultaneos. O recuo visual do atacante usa
  `lastAttackTime`.
- **Núcleo protegido**: so pode receber dano depois que pelo menos um inibidor do time
  cair. Destruir o Núcleo encerra a partida.
- **Alvos**: tropas miram tropas, campeoes, reforcos e estruturas da mesma rota; torres
  miram primeiro as tropas (e reforcos) e depois os campeoes; campeoes preferem campeoes,
  depois tropas, depois estruturas, depois reforcos e por ultimo acampamentos;
  acampamentos so reagem quando atacados (o bando inteiro agroa junto) e voltam ao normal
  se o campeao se afastar; monstros so agroam quando levam dano.
- **Acampamentos em bando**: cada acampamento e um conjunto de creeps T2 no mesmo ponto
  (`spotIndex`); todos renascem juntos depois do respawn. O ultimo golpe em um creep da
  o ouro e o xp dele ao campeao.
- **Monstros e reforcos**: matar um monstro T5 da o ouro (240) e o xp (280) ao abatedor e
  guarda a captura para o time (`captured[team]`), marcando `monster.capturedBy`. A
  captura vira um reforco de rota via `deployReinforcement(team, lane)`: o reforco nasce
  perto do Núcleo do time (progresso `reinforcementClearance = 5,4` tiles na rota, no
  primeiro ponto livre), com os atributos do monstro, raio 2,0,
  150 de ouro e 120 de xp para quem o destruir. Com `botsEnabled` o motor envia sozinho
  (`autoDeploy` escolhe a rota mais proxima do covil); com `botsEnabled = false` a captura
  espera a camada de controle chamar `deployReinforcement`. O reforco avanca na rota,
  ataca tropas e reforcos inimigos (alcance 7), campeoes (6,5) e estruturas da rota
  (7, so o Núcleo quando vulneravel), e e alvo de torres e tropas inimigas. O monstro
  morto renasce cheio depois de 150 s, sem aggro e sem dono.
- **Dano**: `dano * 100 / (100 + armadura)`; escudo absorve antes da vida. O dano de
  um ataque chega quando o projetil alcanca o alvo (ver "Tiros").
- **Ouro e xp**: ouro passivo de 2 por segundo por campeao; ultimo golpe em tropa da o
  ouro cheio (18 a 60) e o xp cheio ao campeao, aliados a ate 12 tiles ganham 70% do
  xp; abate de campeao da 300 de ouro e 160 + 20 por nivel ao abatedor e 150 de ouro e
  80 + 10 por nivel a cada assistente (quem causou dano nos ultimos 10 s); torre da 250
  de ouro e 150 de xp ao abatedor e 40% disso aos aliados a ate 14 tiles; inibidor da
  150 de ouro e 100 de xp; acampamento da 20 a 45 de ouro e 30 a 70 de xp por creep;
  monstro da 240 de ouro e 280 de xp; reforco destruido da 150 de ouro e 120 de xp.
- **Niveis**: ate o nivel 18; xp para o proximo nivel = 100 + 55*(nivel-1); cada nivel
  da +85 de vida, +7 de dano, +4,5 de armadura e 1 ponto de habilidade.
- **Habilidades**: Q Golpe (dano em alvo unico, recarga 6 s), W Investida (escudo e
  +45% de velocidade por 2,5 s, recarga 14 s), E Barreira (escudo; o suporte cura a si
  e ao aliado mais ferido, recarga 16 s), R Furia (dano em area de 5 tiles, so a partir
  do nivel 6, recarga 90 s). Q, W e E vao ate o rank 5 nos niveis 1, 3, 5, 7 e 9; R vai
  ate o rank 3 nos niveis 6, 11 e 16.
- **Loja**: 8 itens (Lamina de Aco 350, Placas de Casco 400, Nucleo de Blindagem 450,
  Propulsor Leve 500, Cristal Rubro 600, Condensador 650, Reator de Energia 800,
  Nucleo Colossal 1000), 6 espacos, compra so na fonte (o poço) com o campeao vivo.
- **Respawn e cura**: campeao abatido renasce no proprio poço em 6 + 2*nivel segundos
  com vida cheia; no poço cura 12% da vida por segundo; fora de combate (6 s sem dano)
  regenera 1,2% por segundo.
- **Fim**: Núcleo destruido ou limite de 60 min (decide por torres e inibiroes
  derrubados; empate se iguais).
- **Bots**: cada bot sobe habilidades automaticamente, compra na fonte, recua para o
  poço abaixo de 22% de vida e volta ao sair curado, usa as habilidades conforme a
  recarga, avanca com a onda e o lutador limpa os acampamentos da selva; a partir do
  nivel 9 (ou quando nao ha acampamento vivo) ele cacada o monstro T5 vivo mais
  proximo, usando W e E antes de encarar o monstro, e se nao houver mais nada entra na
  rota do meio. Com `botsEnabled` o motor tambem envia os reforcos capturados.
  `botsEnabled = false` congela os campeoes para testes ou para uma camada de controle
  humana.

## 4. Validacao

`tests/src/test/java/orbital/game/moba/MobaMatchTest.java` — 16 testes, 0 falhas
(medido em 23/12/2026):

1. mapa simetrico, 3 rotas com inicio/fim nos Nucleos, 9 torres + 3 inibiroes + 1
   Núcleo por time, ordem inibidor < torre 3 < torre 1 no lado azul, tiles de rota,
   selva, base e parede, 4 acampamentos e 6 covis de monstros (3 pares espelhados, todos
   na selva e fora das rotas, nenhum no centro);
2. o elenco segue os tiers: campeoes = exatamente as 5 unidades T4, uma por funcao e as
   5 funcoes cobertas; variantes das tropas dentro de T1 e cobrindo todas as T1;
   acampamentos cobrindo todas as T2; monstros = todas as T5; nenhuma unidade T0 ou T3
   usada;
3. partida inicia com 5 campeoes T4 por time, 26 estruturas, acampamentos T2 em bando
   (2*bigCamp + 2*smallCamp por covil), 6 monstros T5 vivos e nenhum reforco;
4. ondas saem aos 5 s, azul avanca no sentido crescente, vermelho no decrescente, as
   ondas se atacam e as tropas usam variantes T1 (dagger/crawler/stell/nova);
5. ultimo golpe leva ouro (20) e xp cheio (35); aliado a 12 tiles leva 70% do xp (24,5)
   sem ouro;
6. abate: 300 de ouro para o abatedor, 150 para o assistente, respawn em 8 s no nivel 1
   no proprio poco com vida cheia, nivel 2 e ponto de habilidade ao subir;
7. itens (so na fonte, com ouro e vaga, efeito imediato), pontos de habilidade (Q no
   nivel 1, R so no nivel 6), dano e recarga de habilidade, escudo absorvendo antes da
   vida;
8. Núcleo protegido ate um inibidor cair; derrubar o inibidor do meio libera o Núcleo;
   destruir o Núcleo encerra e da a vitoria ao azul;
9. torre atira na tropa primeiro e so depois no campeao;
10. monstros T5: o covil 4 fica ao lado da rota do meio; sem captura o envio falha;
    dano agroa o monstro, o abate da ouro e a captura, `deployReinforcement` cria o
    reforco com a unidade e a vida do monstro, o reforco avanca e ataca uma tropa
    inimiga a frente, e o monstro renasce depois do respawn sem dono;
11. reforco ataca a torre de cima vermelha, leva tiro da torre e, ao morrer, sai das
    listas;
12. fila da onda: a primeira onda sai inteira (36 minions, 6 por rota e por time),
    todos nascem em `lateral = 0`, na ordem 3 melee e 3 ranged, com intervalo de
    nascimento ≥ `fileSpacing` (1,7 tile), e nenhum par de aliados da mesma rota fica
    mais perto que a soma dos raios enquanto avancam;
13. bloqueio rigido: 90 s de partida com bots (semente 42) sem nenhuma sobreposicao
    entre entidades solidas (folga 0,03 tile) nem unidade dentro de parede, com mais de
    200 tiros disparados e pelo menos 3 ondas;
14. tiros: cobertura de `MobaShots` para as 21 unidades do elenco (T1 6, T2 5, T4 5, T5 5)
    e para as torres dos 3 tiers; a torre atira, o dano so chega quando o projetil
    alcanca o alvo (vida intacta no disparo, dano com armadura na chegada) e o projetil
    sai da lista ao chegar;
15. partida completa com bots (semente 42): `MOBA: 570s simulados (5695 passos),
    vencedor=azul, torres azul=3 vermelho=2, abates azul=14 vermelho=6, onda=19,
    reforcos=2`;
16. regras do modo e ordinais dos modos antigos preservados (0..7).

`tests/src/test/java/orbital/game/moba/MobaLaneGeometryTest.java` — 3 testes, 0 falhas:
`walkerPos` nao salta nas curvas (passo ≤ 2x o passo de progresso em lateral ±2,4),
`lateralOf` inverte `walkerPos` fora da janela da curva (tolerancia 0,15 tile) e o
ponto de `walkerPos` fica dentro da faixa da rota.

`tests/src/test/java/orbital/graphics/g3d/MobaRenderMathTest.java` — 5 testes, 0 falhas:
`angleDelta` (giro mais curto com volta de 360), `recoil` (1 no disparo, 0,25 em metade
do tempo, 0 depois), `facing` de campeao (olha o Núcleo inimigo), de quem mira (olha o
alvo) e de tropa (segue a tangente, invertida no vermelho).

`tests/src/test/java/MobaRuntimeTest.java` — 3 testes, 0 falhas; `orbital.graphics.g3d.*`
— 30 testes (25 antigos + 5 do `MobaRenderMathTest`), 0 falhas. Somados: 16 + 3 + 5 + 3
+ 25 = 52 testes nas suites do modo e do 3D, todos verdes.

Suite completa (`:tests:test`, 23/12/2026): 1348 testes, 3 falhas, 13 pulados — as tres
falhas sao **sem relacao com o MOBA** (`EvolutionBatchTest.
drillBonusMatchesActualRestorationAndRespectsCap`, `FriendCapacityTest.
onlyHighestCompletedFriendlyMicroLevelCounts`, `UpgradeAvailabilityTest.
aBuildingGroupIsListedOnlyWhenEveryCopyCanBePaid`), em codigo de perfuracao/niveis de
construcao/amizades que tem alteracoes locais nao commitadas de outra frente
(`BuildingLevels`, `BuildingComp`, `FriendCapacity`). Nenhum arquivo do MOBA e tocado
por elas; nao foram corrigidas porque estao fora do pedido.

## 5. Execucao dentro do mundo (`MobaRuntime` e setor gerado)

- `MobaMode.map()` registra o mapa "MOBA 5v5" (`world.addMapLoader`) e
  `MobaMode.generate(Tiles)` escreve a grade de `MobaMap` no setor real: 72x72
  tiles, rota = `metalFloor`, selva = `grass`, base = `metalFloorDamaged`, parede =
  `stoneWall`, sem nenhum minerio (overlay sempre `air`).
- `MobaRuntime.install()` liga `Trigger.newGame` (inicia a partida quando o setor e
  do modo), `Trigger.update` (avanca `MobaMatch` em passos fixos de 1/30 s com o
  tempo de quadro, no maximo 8 passos por quadro) e `WorldLoadEvent` (limpa tudo ao
  trocar de mundo). So age quando `rules.modeName == "moba"`; em qualquer outro modo
  `update()` retorna na primeira linha.
- `MobaRuntime.begin(seed)` / `stop()`: inicia e encerra uma partida manualmente
  (testes ou HUD).
- Espelhamento no mundo, a cada 0,05 s:
  - campeoes, tropas, acampamentos, monstros e reforcos viram unidades reais do tipo
    correspondente (`content.unit(entidade.unit)`): azul = `Team.sharded`, vermelho =
    `Team.crux`, acampamentos e monstros = `Team.derelict`, com um `UnitController`
    passivo que nao move nem atira — quem decide e o motor;
  - posicao = coordenadas do mapa x 8; rotacao das tropas e reforcos pela tangente da
    rota, a dos campeoes voltada ao Nucleo inimigo e a de acampamentos e monstros
    voltada ao centro do mapa; vida da unidade acompanha a vida da entidade;
  - estrutura vira bloco de parede na cor do time: torre 1 `copperWall`, torre 2
    `titaniumWall`, torre 3 `surgeWall`, inibidor `plastaniumWall`, Nucleo
    `phaseWall`; ao cair, o bloco volta a `air`; `stop()`/troca de mundo remove
    unidades e blocos.
- Teste `MobaRuntimeTest` (3 testes): o setor gerado bate com a grade do mapa (piso,
  paredes, base, sem minerio); o runtime cria 5 campeoes T4 por time com os tipos certos,
  acampamentos T2 (`cleroi`, `mace`) e os 5 monstros T5 neutros, blocos de estrutura com
  o time certo, posicoes iguais as do motor, ondas aparecendo no mundo, torre destruida
  removendo o bloco, campeao abatido removendo a unidade, monstro abatido virando reforco
  espelhado no mundo e `stop()` limpando tudo; e fora do modo moba o motor nao avanca.

## 6. Cena 3D, HUD e o que ainda falta

Requisitos visuais pedidos pelo Péterson depois da validacao no aparelho (22/12/2026) — tiles e sprites 2D no ambiente, minions em fila, colisao, animacao, tiros, torres do jogo e Núcleo com `foreshadow` — estao em [`docs/REQUISITOS_CENA_MOBA_3D.md`](REQUISITOS_CENA_MOBA_3D.md): R1 a R6, as respostas do Péterson (§5), o que foi feito por requisito, as divergencias e a validacao (§7). **Implementados em 23/12/2026.**

- `MobaSceneRenderer` desenha a partida em 3D: camera orbital (yaw 35, pitch 54,
  distancia 300, fov 46, sobe o fov em tela retrato), sem luz (as texturas sao as
  paletas dos sprites e tem de manter a cor exata).
  - **Ambiente (R1):** chao com `VertexBatch3D` texturizado e quatro atlas 8x8 de 32 px —
    rota `floor-metal-floor`, selva `floor-grass`, base `floor-metal-floor-damaged`
    (tingida de azul/vermelho pelo lado mais proximo) e parede `floor-stone-wall` (topo
    a 1,6 de altura e faces laterais so onde toca tile mais baixo). Cada tile usa uma
    celula escolhida por hash de `(x, y)` e cobre 8 unidades de mundo. Poco e placas sob
    as entidades continuam como discos de cor discretos no piso (`drawMarks`).
  - **Estruturas (R6):** torre 1 `swarmer`, torre 2 `spectre`, torre 3 `foreshadow`,
    inibidor `foreshadow` maior, Núcleo `core-foundation` (footprint de 6 tiles) com um
    `foreshadow` montado no topo; todos tingidos pela cor do time (azul `0.60, 0.80,
    1.00`; vermelho `1.00, 0.58, 0.52`), torres e inibidor giram para o alvo e recuam ao
    atirar. Alturas de topo (`towerTop`, `inhibitorTop`, `coreTop = 21,5`) alimentam as
    barras de vida.
  - **Unidades (R4):** `GroundUnitRenderer.drawModel` com o modelo Tripo e escala
    `2 * raio * tileSize / tamanho do modelo`; animacao procedural por tipo (`mech`,
    `legs`, `tank`, `crawl`, `hover`) com bob, roll, pitch e yaw proporcionais ao
    deslocamento medido por quadro, recuo no disparo (`recoil`, 0,28 s) e giro suavizado
    por `angleDelta`.
  - **Tiros (R5):** cada `Projectile` em voo vira rastro (`Fx3D.beam`) + brilho na ponta
    (feixe mais largo para armas de energia), clarão na boca do cano nos primeiros
    0,09 s e pulso de brilho na coroa de cada Núcleo; cor, tamanho e tipo por unidade em
    `MobaShots` (21 unidades + torres por tier + reserva). O dano e do motor, aplicado
    quando o projetil chega.
  - A orientacao converte o angulo do jogo (0 = +X, frente do modelo em -Z) para o eixo
    Z da cena.
- `MobaDialog` abre em tela cheia pelo menu desktop (`mode.moba.name`): roda a partida em
  passos de 1/30 s (ate 8 por quadro), tem botao de voltar, pausa, placar de torres,
  monstros vivos e reforcos, feed da ultima acao, cartoes dos 5 campeoes do azul (vida,
  ouro, abates/mortes/assistencias, clique segue o campeao), barras de vida projetadas na
  tela (com escudo e nome) e painel de resultado com "Jogar de novo" e "Voltar".
  Controles: WASD/setas movem a camera, Q/E giram, C troca o campeao seguido, F liga ou
  desliga o acompanhamento. `hidden()` descarta a cena (`dispose()`), liberando texturas
  e lotes.
- Ainda falta:
  - validacao visual dos R1 a R6 no aparelho (o APK debug foi compilado e instalado em
    `$env:ORBITAL_ADB_DEVICE`; os testes rodam sem contexto OpenGL);
  - controles de jogador para o campeao (mover, atacar, conjurar, comprar): hoje os
    campeoes sao todos bots; `botsEnabled = false` congela os campeoes e os metodos
    `castAbility`, `buyItem`, `spendSkillPoint`, `deployReinforcement` ja estao prontos
    para essa camada;
  - HUD de loja, habilidades e niveis dentro do dialogo (o motor ja tem as regras);
  - botao do MOBA no menu mobile e sincronizacao em rede.

## 7. Atualização de 25/12/2026

- **Mapa 288×288 tiles** (2.304×2.304 unidades de mundo), o dobro do 72×72 original:
  base azul em (14, 14) e vermelha em (274, 274); torres em 42% / 30% / 18% da rota e
  inibidor em 10%; acampamentos em (80, 148) / (148, 80) e espelhos; covis em (84, 192),
  (120, 68), (124, 168) e espelhos; paredes em blobs de (108, 192) e (76, 116). O
  tamanho maior foi necessário para caber os alcances reais das armas 2D (torre T3 =
  62,5 tiles).
- **Alcances, velocidades e tiros reais:** novo `game/moba/MobaRanges.java` com o
  alcance da arma principal de cada unidade (valor 2D / 8, em tiles), o alcance das
  torres (240/260/500 → 30 / 32,5 / 62,5 tiles), a velocidade de movimento e a
  velocidade dos projéteis. `MobaMatch`, `MobaRoster` e `MobaShots` passaram a ler
  `MobaRanges.of(unit)`, `tower(tier)`, `shotSpeed` e `moveSpeed` no lugar de valores
  fixos por papel (os alcances por papel das seções 3 e 4 não valem mais).
- **Formação e desvio:** as ondas viajam em fila única pela linha central da rota e só
  abrem em linha ao parar para lutar — 3 melee e 3 ranged lado a lado (slots de 1,8
  tile), cerco e super no centro; aliados enfileiram atrás em vez de se empurrar; o
  desvio lateral tem lado comprometido por 0,6 s (sem flip-flop) e, no encontro
  frontal, cada time passa pela sua esquerda.
- **Selva com alcance real:** acampamentos e monstros não curam nem resetam enquanto
  continuam levando dano (4 s sem dano). Antes, um tiro dado de fora do alcance do
  bando era anulado pelo reset de aggro e o jungler ficava parado atirando num alvo
  que voltava a 100% de vida.
- **Projéteis:** `MobaShots` preenche `tx`/`ty` do projétil (antes ficavam em 0,0 e
  todo tiro apontava para a origem do mapa) e usa a velocidade real do projétil 2D.
- **Animação:** pose de passada por tipo em `MobaSceneRenderer.animate` (mech, legs,
  tank, crawl, hover), inclinação na curva, respiro parado e poeira nos pés — detalhes
  em [REQUISITOS_CENA_MOBA_3D.md](REQUISITOS_CENA_MOBA_3D.md) (R4).
- **Fundo do universo:** `MobaSceneRenderer.drawUniverse` desenha o cubemap de estrelas do jogo (`renderer.planets.skybox`, o mesmo das cenas de batalha espacial, viagem e cometa) atrás do setor, a partir da origem com a direção da câmera orbital: o céu gira junto com a cena e o chão cobre o resto. Validado no aparelho `$env:ORBITAL_ADB_DEVICE` em 26/12/2026 (estrelas e nebulosa visíveis ao redor da arena, sem erros no logcat).
- **HUD de combate do MOBA (26/12/2026):** `MobaDialog.MobaHud` substitui o antigo HUD de
  tabelas por um HUD desenhado em pixels: minimapa no canto superior esquerdo (terreno
  gerado de `MobaMap` numa textura, estruturas, campeoes, tropas, acampamentos, monstros e
  a area da camera; toque/arraste move a camera), lista dos 5 aliados com retrato, nivel,
  vida e respawn (toque seleciona o campeao seguido), placar azul/vermelho com abates,
  torres, ouro e tempo no topo, ouro/KDA e botoes de pausa e saida no canto superior
  direito, joystick virtual e painel de vida/XP do campeao seguido embaixo a esquerda,
  botao de ataque com mira, 4 habilidades em arco (Q/W/E/R) com tempo de recarga, pips de
  nivel e toque para conjurar, botoes de recordar/regenerar/feitico, fila dos campeoes
  inimigos e avisos de abate recentes. Suporta multitoque (joystick e habilidades ao mesmo
  tempo) e mantem os controles de teclado (WASD/setas, roda, arrastar, Q/E, C, F, Esc). O
  `MobaSceneRenderer.render` agora desliga o back-face culling ao final (o passe 3D deixava
  o culling ligado e escondia os retangulos 2D do HUD). Validado no aparelho
  `$env:ORBITAL_ADB_DEVICE` em 26/12/2026: minimapa, placar, lista, joystick, botoes, pausa
  ("PAUSADO"), selecao de campeao pela lista, toque no minimapa, arraste no joystick,
  recarga das habilidades e saida funcionando, sem erros no logcat.
- **Testes:** `MobaRenderMathTest` ganhou os testes de pose/curva; `MobaMatchTest`,
  `MobaLaneGeometryTest` e `MobaRuntimeTest` seguem cobrindo regras e geometria com o
  mapa novo.
