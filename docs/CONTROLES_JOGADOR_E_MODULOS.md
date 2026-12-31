# Controles do jogador e módulos dorsais — análise, implementação e manual

## Módulos e encaixes na versão 3.0.5

Nos layouts ARM e x86, toque ou clique em qualquer ponto do cartão para selecionar o encaixe. Os botões internos executam as ações indicadas. Durante o combate, confira a carga do escudo junto aos indicadores de líquido e munição. A animação mostra quando o escudo está ativo e o impacto tem um efeito diferente para cada tipo.

**Tipo:** relatório de implementação
**Data:** 11 de novembro de 2026 · **revisão 12 de novembro de 2026:** §3.11 registra o
dimensionamento atual do menu de módulos/encaixes no Android e revoga três medidas do §3.8.
**Revisão 13 de novembro de 2026:** células, numeração e mira passam a valer **por grupo de
módulos idênticos**, com o selo "×N" nas células com mais de uma cópia (§3.5 e §3.6).
**Atualização em 1º de dezembro de 2026:** no Android fora da Batalha Real o HUD compacto
substitui o clássico — a faixa de módulos só abre ao tocar a unidade no modo Novidades, e o
martelo do canto superior abre o catálogo de construções; desktop e 8x8 mantêm o HUD clássico.
Armas de mesmo tipo de tiro também passaram a formar um grupo combinado 2x2 com tiers
selecionáveis (§3.5).
**Atualização em 7 de dezembro de 2026:** a carga das unidades passou a ser identificada pelo
nome do minério + T, com o grau vindo da quantidade minerada; o HUD mostra a carga da unidade
selecionada e cada grau tem valor próprio (1/2/4/8/16/32) num ledger separado do setor (§3.16).
**Atualização em 7 de dezembro de 2026:** o campo de asteroide Gier voltou como destino da
expedição, com o gerador e a malha originais (§3.17).
**Atualização em 8 de dezembro de 2026:** cada botão de ícone do HUD ganhou um sinônimo curto
embaixo do ícone — PESQ (pesquisa), FIXA (câmera fixa), MOVER, MENU, MENUS, PAUSA, CHAT, CONSTR
(construções) e CANC — via `HudFragment.addNamedButton`, que mantém o ícone, o estilo e o nome de
cada botão (§4.2).
**Atualização em 8 de dezembro de 2026 (2):** construções pagáveis e nunca construídas, módulos
de nível 1 e evoluções disponíveis ganharam o selo NEW dourado piscando lento (`Styles.newBadge`);
no catálogo compacto, o bloco impagável fica cinza até os recursos bastarem.
**Atualização em 8 de dezembro de 2026 (3):** minérios são desenhados a 72% do tile, deixando o
piso do setor aparecer entre os pedaços; todo piso sólido gerado em Quatia vira grama (líquidos
permanecem); o vazio da expedição em Gier é o piso de estrelas, com o fundo `sprites/space.png`
aproximado (`backgroundScl = 0.3`).
**Atualização em 8 de dezembro de 2026 (4):** a expedição não tem mais chão: o vazio é
transparente (mostra o fundo de estrelas) e só existem ilhas de pedra separadas umas das outras,
cada uma com um veio de minério moteado no centro conforme o tipo de rocha; as muralhas internas
e os passes de minério por ruído foram removidos.
**Atualização em 8 de dezembro de 2026 (5):** o contorno de cada ilha ganhou paredes de pedra
(com brechas e sem muros em lascas minúsculas), e a expedição abre já no zoom que mostra o
setor inteiro (`renderer.setScale(renderer.minScale())`).
**Atualização em 8 de dezembro de 2026 (6):** a launch pad legada foi ativada (visível sem
pesquisa, nome “Expedição”), a primeira construção dela é gratuita — reembolso único ao concluir,
com selo GRÁTIS verde no lugar do NEW — e tocar nela construída lança a expedição para Gier
(`ExpeditionClock.launchExpedition`), em vez de escolher destino de itens.
**Atualização em 8 de dezembro de 2026 (7):** tocar numa área vazia depois de colocar
construções confirma os planos pendentes e manda a unidade do jogador até o plano mais próximo
(`MobileInput.buildNearestPlan` + `TestFeaturesMoveControl.orderToNearestPlan`); toques sobre
unidades, construções ou enquanto ainda está colocando mantêm o comportamento anterior.
**Atualização em 8 de dezembro de 2026 (8):** o cabeçalho do catálogo compacto ganhou o botão
“i” (`construction-info`), que abre o menu de informações das construções no estilo do menu de
módulos — lista por categoria, clique abre o detalhe com o painel de informações do jogo, custo
e botão Colocar (`ConstructionInfoDialog`).
**Atualização em 8 de dezembro de 2026 (9):** cada cartão do catálogo compacto ganhou o botão
“i” no canto inferior direito (tocar abre o detalhe daquela construção direto), e os cartões
cresceram (mínimo 132/124) para acomodar o botão sem cobrir o ícone.
**Atualização em 8 de dezembro de 2026 (10):** o botão PAUSA da barra de colocação do HUD
compacto virou **OK** (`compact-ok`): ele desmarca a construção sem cancelar os planos e manda
a unidade construir o plano mais próximo (`MobileInput.deselectAndBuild`); o pause continua
apenas no layout clássico.
**Atualização em 8 de dezembro de 2026 (11):** o toque que seleciona a unidade do jogador agora
acerta só o retângulo desenhado do sprite, rotacionado com ela
(`TestFeaturesMoveControl.withinSprite`), sem o halo generoso mínimo de 17+6 unidades de mundo.
**Atualização em 8 de dezembro de 2026 (12):** os botões do painel da unidade ganharam nome
curto embaixo do ícone — MOVER e MINA no cabeçalho do painel compacto, ADD e MODS nas células
de ação da barra de módulos (`HudFragment`).
**Atualização em 8 de dezembro de 2026 (13):** recolher a carga empacota minérios em artefatos tipados
(25 por artefato) com fila de pesquisa temporizada que sobe módulos da categoria
(`ExpeditionClock`); a Broca Planetária virou colhedora — ligada, recarrega as reservas dos
veios próximos (`OreReserves.restore`); a primeira Batalha Real terminada do dia paga
recompensa diária garantida de itens.
**Atualização em 8 de dezembro de 2026 (14):** o nível do artefato empacotado é o nível T do
minério (`OreTier` da pilha coletada): pesquisar um artefato T3 sobe os módulos da categoria em
3 níveis (o cargueiro paga bens × nível), e a tela da expedição mostra o desdobramento por nível.
**Atualização em 8 de dezembro de 2026 (15):** a quantidade de minério equivalente a um artefato
passou a ser por nível T — 15/25/40/65/100/160 para T1–T6 (`ExpeditionClock.artifactCosts`) —
com o empacotamento gastando a pilha do maior nível viável para baixo; recompensas de
cargueiro/reciclagem ficaram abaixo do custo para nunca renderem lucro em minério.
**Atualização em 8 de dezembro de 2026 (16):** levantamento executado dos minérios por
categoria de módulo (`ModuleOreSurveyTest`, detalhe em `LEVANTAMENTO_MINERIOS_MODULOS.md`):
silício é o gargalo universal (31 blocos), cobre domina armas em volume, grafite alimenta
14 armas — o mapeamento de artefatos foi corrigido (grafite/metavidro→arma; carvão e demais
sem uso em módulos ficam crus), e o gap de suprimento de Gier (sem silício/grafite hoje)
ficou registrado como próximo passo.
**Atualização em 9 de dezembro de 2026 (17):** os minérios da expedição viraram três
petrônios — Vermelho (armas), Verde (suporte) e Amarelo (brocas) — com borda piscante na cor
de cada um e rótulo “Yellow T3” perto do jogador; recolher refina cada variante nos minérios
que a categoria consome, e os demais minérios não aparecem mais em Gier.
**Atualização em 9 de dezembro de 2026 (18):** correção do atlas — sprites novos em
`assets-raw` só entram no jogo após rodar `:tools:pack` uma vez, porque o `assembleDebug`
pula o empacotamento quando já existem sprites empacotados (`hasSprites()`); sem isso os
veios de petrônio apareciam só com a borda piscando, sem o minério desenhado.
**Atualização em 9 de dezembro de 2026 (19):** correção visual dos petrônios — as três
variantes voltaram a usar o desenho original do petrônio (cópias exatas dos sprites, sem
recolorir); o que muda por variante é só a borda colorida piscante e o rótulo de proximidade.
**Atualização em 9 de dezembro de 2026 (20):** a borda dos petrônios agora pisca igual à dos
módulos dropados do multiplayer — desenho por frame em camada alta (`PetronioRenderer` em
`Trigger.draw`, pulso `0.55 + 0.35·sin(Time.time·0.07 + pos)`, aditivo), porque o desenho do
piso é cacheado e congelava o alfa. Rótulo “Yellow T6” aparece uma vez só, no tile mais perto
do jogador; o preenchimento de fundo ficou dentro do tile para não lavar o sprite original.
**Atualização em 9 de dezembro de 2026 (21):** revisão do efeito dos petrônios — saiu o
preenchimento e a borda dupla (efeito grande demais); ficou uma única borda fina logo fora do
sprite, e o pulso agora é unificado para o disco inteiro (a fase por tile dos drops virava um
mosaico claro/escuro estático, sem piscar perceptível). Verificado no aparelho: brilho médio
do veio oscilando ~45% entre frames a 1,5s de distância.
**Atualização em 9 de dezembro de 2026 (22):** pulso dos petrônios mais lento (respiração
em vez de piscada rápida) e bordas nunca desenhadas sobre construções — o núcleo nasce no
centro do veio, e a borda aditiva por cima dele fazia o núcleo parecer piscar junto.
**Atualização em 15 de dezembro de 2026 (23):** toque, câmera e nave (§3.20) — uma construção só
responde ao toque nos próprios tiles (`InputHandler.tapBuilding`); arrastar o mapa é 1:1 desde o
primeiro pixel, a pinça dá zoom na hora ancorado entre os dedos, há inércia curta, a roda dá zoom
para o cursor e a câmera seguidora não briga com o arrasto manual; controlar/soltar a nave e o modo
de movimento ficam só na linha **NAVE** do tablet de comando, agora nos dois layouts.
**Escopo:** controles de toque para Android, controle físico (gamepad), teclas numéricas dos
módulos, escolha de arma para atirar e regra de mira automática/manual.
**Rótulos:** **[FATO]** = verificado no código, com arquivo/linha; **[IMPLEMENTADO]** = entregue
nesta sessão, com teste; **[DECISÃO]** = escolha de design tomada aqui; **[PENDÊNCIA]** = aberto.

---

## 1. O que foi pedido e o que foi entregue

| Pedido | Estado | Onde |
|---|---|---|
| Analisar e documentar a implementação | **[IMPLEMENTADO]** | este documento |
| Controles para o usuário no Android, com direção analógica | **[IMPLEMENTADO]** | `orbital.ui.AnalogStick`, `orbital.input.MobileInput` |
| Manter o controle original | **[IMPLEMENTADO]** | `MobileInput.updateMovement` (caminho antigo intacto) |
| Não ter delay ao mexer o mapa | **[IMPLEMENTADO]** | direção direta + câmera com caixa morta |
| Poder usar controles (gamepad) | **[IMPLEMENTADO]** | `orbital.input.ControllerInput`, bindings novas |
| Teclas de número para escolher o módulo | **[IMPLEMENTADO]** | `Binding.moduleToggle01..10`, `InputHandler.selectModule` |
| Escolher qual arma usar para atirar | **[IMPLEMENTADO]** | seleção por módulo (`WeaponsComp.selectModule`) |
| Clicar no módulo escolhido deixa só ele atirando | **[IMPLEMENTADO]** | seleção pelo toque na faixa (`HudFragment.turretCell`) |
| Mira automática ou manual | **[IMPLEMENTADO]** | `WeaponsComp.autoAimModules`, `TurretLoadoutDialog` |
| Só módulos de suporte automáticos, exceto wave e tsunami | **[IMPLEMENTADO]** | `SupportMount.autoTarget`, `LiquidSupportAbility` |

---

## 2. Como o controle funcionava antes (linha de base)

### 2.1 Android

**[FATO]** `MobileInput` (`core/src/orbital/input/MobileInput.java`) é o manipulador de toque.
O movimento da unidade não vinha de nenhum botão: em `updateMovement` (linha ~1115, antes desta
sessão) a unidade **perseguia o centro da câmera**:

```java
targetPos.set(Core.camera.position);
...
movement.set(targetPos).sub(player).limit(speed);
movement.setAngle(Mathf.slerp(movement.angle(), unit.vel.angle(), 0.05f));
unit.movePref(movement);
```

O cursor/dedo movia a câmera em `pan()` e a unidade corria atrás dela. A câmera em si era
imediata (`Core.camera.position.x -= deltaX`, 1:1 com o dedo).

**[DECISÃO]** O "delay" que o jogador sente não estava na câmera: era a **indireção** entre o
dedo e a nave. O dedo move a câmera, a câmera define um alvo, e a unidade só então acelera
atrás desse alvo (`limit(speed)` + suavização de direção pelo `slerp`). Em toques curtos, a
nave chega depois. Some com o toque e o atraso permanente.

### 2.2 Armas e módulos

**[FATO]** `WeaponsComp.controlWeapons()` (`core/src/orbital/entities/comp/WeaponsComp.java`)
ligava **todas** as armas controláveis de uma vez, com um único `player.shooting`:

```java
void controlWeapons(boolean rotate, boolean shoot){
    for(WeaponMount mount : mounts){
        if(mount.weapon.controllable){
            mount.rotate = rotate;
            mount.shoot = shoot;
        }
    }
}
```

**[FATO]** `MobileInput.updateMovement` mirana com `unit.aim(Core.input.mouseWorldX(), ...)`
(mira manual no cursor) ou, com a configuração `autotarget`, escolhia **um** alvo para a
unidade inteira (`Units.closestTarget`) e apontava tudo nele. Não existia seleção por arma.

**[FATO]** Módulos de suporte (`SupportMount`) rodam habilidades próprias (`RepairFieldAbility`,
`StatusFieldAbility`, `ForceFieldAbility`, `PointDefenseAbility`, `TractorAbility`,
`MassDriverAbility`) e têm apenas um `active` binário, alternado pela faixa do HUD.

**[FATO]** `LiquidSupportAbility` (`wave`/`tsunami`) buscava sozinho o inimigo mais próximo e
jorrava líquido nele — ou seja, já era automático.

**[FATO]** As teclas numéricas (`num1`..`num0`) já pertenciam ao menu de construção
(`Binding.blockSelect01..10`, `PlacementFragment.gridUpdate`) e aos grupos de controle
(`DesktopInput`, só em `commandMode`).

---

## 3. O que foi implementado

### 3.1 Direção analógica (Android)

**Arquivo novo:** `core/src/orbital/ui/AnalogStick.java` — anel arrastável com knob. O knob é
normalizado: meia inclinação = meia velocidade. Segurar fora do anel ainda dirige (o vetor é
grampo no aro), e soltar zera.

**`MobileInput`** ganhou estes membros públicos:

| Membro | Papel |
|---|---|
| `analogVector` | vetor local do stick, escrito pelo widget |
| `analogActive` | true enquanto há dedo com inclinação |
| `syncAnalog()` | chamado pelo widget a cada down/drag/up |
| `directSteering()` | true quando o stick ou o gamepad está dirigindo |
| `directVector(Vec2)` | vetor de direção (stick, senão gamepad) |
| `followCameraBox(Posc)` | câmera com caixa morta em volta da unidade |

**`updateMovement`** agora tem dois caminhos:

```java
boolean direct = directSteering();
if(direct){
    directVector(directVec);
    float tilt = Math.min(directVec.len(), 1f);
    movement.set(directVec).setLength(speed * tilt);   // sem suavização, sem etapa intermediária
    followCameraBox(unit);
}else{
    //caminho original: arrasta o mapa, a unidade persegue o centro da câmera
    movement.set(targetPos).sub(player).limit(speed);
    movement.setAngle(Mathf.slerp(movement.angle(), unit.vel.angle(), 0.05f));
    ...
}
```

**[DECISÃO]** Por que os dois caminhos em vez de substituir:
- o pedido foi **manter o controle original**;
- o caminho antigo continua sendo o que o codigo de arrastar (`pan`) alimenta, então arrastar
  o mapa com outro dedo continua funcionando enquanto o stick dirige;
- `pan()` não precisou de nenhuma mudança: ele já era imediato. O que mudou é que a **unidade
  já depende do dedo direto**, não da câmera.

**[DECISÃO]** Câmera com caixa morta (`followCameraBox`): quando a unidade sai de um retângulo
de 28% da largura/altura da câmera, a câmera a segue (`lerp 0.25`); dentro da caixa, a câmera
não se move. Assim a nave nunca sai da tela e o jogador que arrasta o mapa com o outro dedo
nunca é puxado de volta.

**[FATO]** O stick é criado em `HudFragment.build` (canto inferior direito), visível só em
`mobile`, com `shown()`, fora de menu/editor e com jogador vivo:
`t.visible(() -> mobile && shown() && !state.isMenu() && !state.isEditor() && !player.dead())`.

### 3.2 Controle físico (gamepad)

**Arquivo novo:** `core/src/orbital/input/ControllerInput.java`.

**[FATO]** `arc.input.KeyCode` (jar `arc-core`, pacote `arc.input`) expõe tanto os nomes no
estilo Xbox (`controllerA`, `controllerLStickXAxis`, `controllerdPadUp`, ...) quanto os no
estilo PlayStation (`buttonA`, `buttonR2`, ...), e `arc.Input` tem `axis(KeyCode)` e
`keyDown(KeyCode)`. Um `KeyBind` rebindable aceita **uma** tecla só, então o helper lê todas
as grafias e devolve zero quando nada está pressionado — o estado normal sem controle.

| Método | Significado |
|---|---|
| `firing()` | qualquer tecla de disparo (A / RT / RB, nas duas grafias) |
| `moveX()/moveY()` | analógico esquerdo + d-pad como reserva |
| `moving()` | se há direção |
| `aim()/aimX()/aimY()` | analógico direito, com zona morta de 0.15 |
| `movement(Vec2)` | escrita direta no vetor, sem alocar |

**Onde entra:**
- `MobileInput.updateMovement`: eixo esquerdo entra no mesmo caminho do stick analógico
  (`directSteering()`); analógico direito define o ponto de mira a `max(unit.range(), 80)` de
  distância; a tecla de face dispara (`player.shooting`).
- `MobileInput.update` (bloco de pan por eixos): o eixo do controle é somado ao de WASD quando
  a unidade não está sendo dirigida por ele.
- `Binding.controllerFire` (`KeyCode.controllerA`, categoria `gamepad`): declarado para o
  diálogo de teclas mostrar que o controle existe, embora o disparo seja lido por
  `ControllerInput.firing()`.
- `InputHandler.reset()` e nada mais: o controle não guarda estado.

### 3.3 Teclas de número e escolha do módulo que atira

**`Binding`** ganhou `moduleToggle01..10` = `num1..num0`, categoria `modules`.

**[DECISÃO]** Conflito com o menu de construção: as mesmas teclas numéricas selecionam blocos.
A resolução é por prioridade, em `InputHandler.update()`:

```java
if(state.isGame() && !player.dead() && !commandMode && !Core.scene.hasKeyboard()
&& !Core.scene.hasField() && !Core.scene.hasDialog() && !locked()
&& !(player.isBuilder() && !TestNewFeaturesMode.active() && ui.hudfrag.shown())){
    ... // as teclas numéricas escolhem o módulo que atira
}
```

Ou seja: **o menu de construção tem prioridade** (quebrá-lo seria pior). As teclas numéricas
dos módulos ficam livres exatamente onde o menu de blocos está escondido — o ambiente de teste
de módulos (`TestNewFeaturesMode.active()`) e qualquer jogador que não seja construtor. No
toque, as células numeradas da faixa fazem o mesmo gesto (ver 3.5).

### 3.4 Escolher o módulo: só o escolhido atira

**[DECISÃO]** O pedido do dono: *clicar no número ou no módulo escolhido deixa ele selecionado
para ser o único a atirar*. Antes o gesto ligava/desligava cada módulo sozinho, e o jogador
tinha de desligar todos os outros para sobrar um. Agora o gesto **seleciona**: o módulo
escolhido atira e os outros ficam montados e calados.

**`WeaponsComp`** (estado novo, `transient`, nunca serializado nem sincronizado):

```java
public transient ObjectSet<Weapon> disarmedModules = new ObjectSet<>();
public transient @Nullable Weapon selectedModule;
public transient ObjectSet<Weapon> autoAimModules = new ObjectSet<>();
```

| Método | Comportamento |
|---|---|
| `moduleCount()` | quantos módulos há, na ordem da faixa: armas (inclusive as fixas do casco), depois suportes |
| `moduleName(int)` | nome do módulo na posição |
| `moduleFires(int)` | true quando a posição é um módulo de arma — os que atiram |
| `selectedModule()` | a arma que o piloto escolheu, ou `null` quando todas atiram |
| `moduleSelected(int)` | true quando a posição é a escolhida |
| `selectModule(int)` | **o gesto**: escolhe a arma (só ela atira); a mesma posição de novo solta a escolha |
| `moduleActive(int)` | atira agora? arma: não está em `disarmedModules`; suporte: `SupportMount.active` |
| `toggleModule(int)` | arma: delega para `selectModule`; suporte: liga/desliga sem desmontar |
| `moduleAuto(int)` / `setModuleAuto(int, boolean)` | modo de mira do módulo |
| `weaponAimsSelf(Weapon)` / `setWeaponAimsSelf(...)` | idem, por arma (usado pelo diálogo) |
| `weaponDisarmed(Weapon)` | arma calada (não escolhida) |
| `releaseSelection()` | solta a escolha: todos os módulos de arma voltam a atirar |
| `applyDisarmed(WeaponMount)` | **o gate**: `mount.shoot = false` |

**Regras:**
- escolher uma arma silencia as outras (entram em `disarmedModules`) e arma a escolhida;
- escolher a mesma posição de novo solta a escolha — volta o estado inicial, todos atiram;
- um módulo calado **continua montado**: mantém slot, área dorsal, categoria, orçamento e
  continua acompanhando a mira; só não dispara;
- módulo de suporte não atira: neles o mesmo gesto continua ligando/desligando o efeito;
- a escolha morre com a arma (`removeWeapon`) e com o casco (`setupWeapons`,
  `InputHandler.reset()`).

**[FATO]** O gate roda dentro de `WeaponsComp.update()`, antes de `mount.weapon.update(...)`:

```java
for(WeaponMount mount : mounts){
    applyDisarmed(mount);                    // módulo não escolhido nunca dispara
    if(!moduleHasAmmo(mount)) continue;
    int shots = mount.totalShots;
    mount.weapon.update(self(), mount);
    if(mount.totalShots > shots) spendAmmo(mount.weapon);
}
```

Como é o último ponto antes da arma rodar, nenhum caminho — controlador do jogador, IA, mira
manual ou alvo automático — consegue disparar por um módulo não escolhido. O módulo calado
**continua montado**: mantém slot, área dorsal, categoria e rotação.

**Ciclo de vida:** `setupWeapons` limpa os três estados (casco novo, seleção nova),
`removeWeapon` limpa a arma escolhida dos três e, se ela era a escolhida, solta a seleção
(módulo removido não deixa o casco calado atrás de si), e `InputHandler.reset()` solta a
seleção no início de cada rodada.

### 3.5 Faixa do HUD: números e escolha por toque

`rebuildTurretBar` numera as células na mesma ordem das teclas. A numeração é **por grupo de
módulos idênticos** (13/11): dois Duo montados são um grupo, ocupam uma célula e um número só.
Depois dessa revisão, armas do mesmo tipo de tiro também viraram um **grupo combinado** de slot
2x2 com um ou mais tiers ativos; ele ocupa uma célula, um número e um custo dorsal só.

```java
int index = 0;
for(Weapon group : unit.moduleGroups()){
    int moduleIndex = index++;
    WeaponMount mount = unit.representativeMountOf(group);
    if(mount == null) continue;
    int copies = unit.moduleCopies(group);
    modules.add(turretCell(unit, mount, moduleIndex, copies)).size(cellSize).pad(cellPad)
        .tooltip(turretTooltip(unit, moduleIndex, group, copies));
}
for(SupportMount mount : unit.supportMounts) ... supportCell(unit, mount, index++) ...
```

- `moduleBadge` desenha o número no canto da célula (1..9, depois 0).
- `turretCell` ganhou um selo "×N" no canto quando o grupo tem mais de uma cópia: cada cópia
  alimenta o pool do casco, então o número diz quantas instâncias a célula representa.
- `turretCell` ganhou `cell.clicked(() -> selectModule(unit, index))` — tocar **escolhe** o
  módulo: a partir daí ele é o único a atirar e os outros ficam cinza (borda e ícone
  acinzentados, fundo escuro). A escolha leva uma estrela no canto do ícone e borda da cor de
  destaque com espessura maior. Tocar a mesma célula de novo solta a escolha e todos os módulos
  voltam a atirar juntos. O realce do módulo no casco foi substituído por esse gesto, porque
  escolher o que atira era o pedido.
- `supportCell` continua alternando o efeito pelo mesmo caminho (`selectModule`, que delega
  para `toggleModule` nas posições de suporte), agora também com o badge numérico.
- Placas de armadura (`wallCell`) não são numeradas nem alternáveis: uma placa defende enquanto
  está montada.
- O rótulo do número vem de `moduleKeyName(index)` = `(index + 1) % 10`, então a 10ª célula é
  "0", igual à tecla.
- As células se repintam a cada frame (`cell.update`), então a estrela e o cinza acompanham a
  escolha feita pelo teclado sem reconstruir a faixa.

**[DECISÃO]** O canto inferior esquerdo é da faixa de módulos no toque. O botão **Comando**
(`MobileInput.buildUI`) ficava nesse canto e a faixa passava por cima dele (`padLeft` de 175
unidades), o que espremia as duas coisas. Agora a faixa ocupa o canto e o botão de comando é
uma coluna **acima** dela: `MobileInput` mede a altura da faixa com
`HudFragment.moduleBarHeight()` e abre um `spacerY` desse tamanho acima do fundo preto do
inset. Sem faixa na tela (casco sem encaixes), a altura medida é 0 e o botão volta ao canto.

### 3.8 Menu de módulos: quatro cartões por linha e altura limitada

> **Nota de 12/11/2026:** este parágrafo é o registro da sessão de 11/11. As medidas de
> largura, de legenda e de `cardMetrics()` aqui descritas foram **revistas**; o estado atual e o
> motivo estão no §3.11. O histórico fica para não perder a cronologia dos diagnósticos.

**[DECISÃO]** Dois problemas de encaixe no Android, ambos corrigidos em
`TurretLoadoutDialog`, e ambos medidos com um probe de layout de janela real
(`ORBITAL_PROBE=1`, hoje removido):

1. **Cartões.** O card media 295/`Scl.scl(1)` unidades e a contagem de colunas escalava a
   largura do trilho duas vezes (`slotWidth() * Scl.scl(1f)`), o que roubava uma coluna e
   deixava só 3 por linha. Agora o card é `max(84/`Scl.scl(1)`, catalogueWidth()/4 - 8)` e
   `columns()` devolve **4** no toque: os quatro preenchem a linha, então o nome do módulo e o
   tipo de tiro têm espaço e não quebam no meio da palavra. `catalogueWidth()` subtrai o trilho
   **com o que a barra de rolagem dele toma** e sem escalar — trilho e palco estão nas mesmas
   unidades, e escalar o trilho aqui cobrava a largura duas vezes.
2. **Altura.** Um menu mais alto que a tela é cortado nas duas pontas: some o título em cima e
   os encaixes em baixo. O conteúdo agora tem `maxHeight(altura da cena - margens -
   Scl.scl(140))`, o trilho de encaixes rolha na própria coluna (`columns.pane`) em vez de
   empurrar o menu, e o menu abre no começo (`pane.setScrollYForce(0)` em `show`) — o offset
   guardado era do loadout anterior e escondia o nome do casco e o orçamento.

**O trilho continuou desalinhado depois disso**, e o probe mostrou por quê: o `ScrollPane`
do trilho media `slotWidth()` e a barra de rolagem vertical tomava ~24 unidades da área
útil, então a área ficava menor que o conteúdo do trilho (340) e o `ScrollPane`
**centralizava** o widget dentro da área (`slots` aparecia em `x=-11` e vazava dos dois
lados). Agora o painel mede `slotWidth() + railScrollWidth()` (a largura da barra vem do
`ScrollPaneStyle.vScroll`) e a tabela do painel é alinhada à esquerda: medido, `slots` fica
em `x=0, w=340`, com as caixas de 104 e as fileiras de 330 dentro da coluna.

As legendas das caixas de encaixe também não cabiam: `width(boxSize - 12)` com
`fontScale(1)` no toque quebrava "Sobrecarga" no meio ("Sobrecar ga"). Agora a legenda é
`width(boxSize - 6)` com `fontScale(0.6)` no toque, e o nome quebra entre palavras.
`cardMetrics()` passou a medir a colina do catálogo pelo `list.getWidth()` (o painel já
desenhado) em vez de calcular pela largura do palco: no Android os dois números não são iguais, e
um card calculado pelo palco grande demais era cortado na quarta coluna.

### 3.9 O menu que fugia da tela no Android

**[FATO]** `BaseDialog` herda de `arc.scene.ui.Dialog`, e o `Dialog.act()` chama
**`centerWindow()` todo frame** (enquanto `center && !isMovable && sem ações`). O
`centerWindow()` centraliza a caixa entre `Core.scene.marginLeft/Right/Top/Bottom`. No Android
essas margens são as barras do sistema, e um diálogo que **preenche a tela** centrado contra
elas é empurrado para cima por metade do inset — o título e as primeiras linhas saem por cima
da tela. É o "menu desalinhado" das fotos: o mesmo menu, deslocado.

**[DECISÃO]** `BaseDialog` agora liga `setCentered(false)` e sobrescreve `centerWindow()` para
`setPosition(0, 0)`: um diálogo que preenche o palco já está onde deve estar, e a margem do
sistema não pode deslocá-lo. Vale para todos os diálogos do jogo (todos passam por
`BaseDialog`).

### 3.10 Mira automática não aponta para o mouse

**[FATO]** O usuário relatou nos dois sistemas: com a mira automática ligada, a arma aponta para
onde o mouse está. A ordem real de um frame é: entidades primeiro (a arma automática escolhe o
alvo e mira nele) e **o manipulador de entrada escreve a mira do piloto depois**, todo frame
(`DesktopInput.updateMovement` / `MobileInput`). Um módulo automático que herdasse essa escrita
ficaria apontando para o mouse sempre que não tivesse alvo próprio — e esse ponto de mira é o
que um **laser contínuo desenha** (`PointLaserBulletType` usa `b.aimX/aimY`) e do que uma
bala com `scaleLife` mede a vida.

**[FATO]** Medido com teste de frame real (`AutoAimAimingTest`): o módulo automático fica a 3°
do inimigo e a 114° do mouse — a rotação já era a do alvo. O que estava errado era o **ponto de
mira herdado**.

**[IMPLEMENTADO]** `WeaponsComp.aim(x, y, clearTarget)` não escreve mais `mount.aimX/aimY` de um
mount que escolhe o próprio alvo (`mountSelfTargets`): a mão do piloto é entrada de mira de
módulo manual. Um módulo automático mantém a mira que já tinha (o alvo, quando achou) e sem
alvo não passa a seguir o cursor.

### 3.11 Cuidado permanente: o menu de módulos e encaixes no Android (12/11/2026)

**[FATO]** Três rodadas de screenshots do mesmo menu ("Torres da unidade") no Android, todas
com o mesmo sintoma (texto de descrição cortado à direita, primeiro card cortado à esquerda,
quarto card sob o trilho). A causa dominante, confirmada no bytecode do `arc-core`, é de
**unidade de medida**:

| Onde | Unidade |
|---|---|
| `Core.graphics.getWidth()`, `pane.getWidth()`, `list.getWidth()` | **pixel bruto** da cena (`UI.resize` → `scene.resize(largura, altura)` sem divisão) |
| `Cell.width()`, `.size()`, `.pad()` | **unidade de célula**: `Cell.scl(v)` é `Scl.scl(v)`, aplicado no layout |

Passar um pixel bruto direto para `Cell.width()` **escala duas vezes**. Medido no dispositivo:
`boxSize = 104` no código vira ~127 px na tela e `.width(360)` do trilho vira ~430 px
(`Scl ≈ 1,2`); os cards saíam ~20% maiores que o painel, a tabela de conteúdo ficava mais
larga que a tela e o diálogo era cortado dos dois lados.

**[DECISÃO]** Regra a seguir em qualquer mudança desse menu, **somente no Android**:

1. **Converter antes de usar.** `cataloguePaneWidth()` devolve unidades de célula:
   largura bruta do painel (ou estimativa) **dividida por `Scl.scl(1f)`**. `catalogueWidth()`
   (estimativa antes do primeiro layout) subtrai da tela o trilho **já escalado**
   (`Scl.scl(slotWidth() + railScrollWidth() + 48f)`). `textWidth()`, `cardMetrics()` e
   `lockedLine()` consomem esse valor sem aplicar Scl de novo.
2. **Texto longo sempre com largura explícita.** `Cell.wrap()` chama
   `Label.setWrap(true, false)` (`wrapFit = false`); nesse modo `getPrefWidth()` devolve a
   **largura da linha única** e um parágrafo sem `.width()` infla a tabela além do painel.
   `Cell.width(w)` define `minWidth = maxWidth = scl(w)` e o layout limita coluna **e** ator.
   Para centralizar o texto de um label com wrap, usar `labelAlign(Align.center)` — o
   `.center()` da célula só posiciona o ator.
3. **Medir depois do layout.** `show()` e o `Core.app.post()` reconstróem antes do primeiro
   layout, quando `pane.getWidth()` ainda é 0. O `act()` (somente `mobile`, campo
   `builtForPaneWidth`) reconstrói uma vez quando a largura real aparece, e de novo em rotação
   ou tela dividida. Sem isso, a estimativa da tela inteira "gruda" e os cards nunca cabem.
4. **Não escalar o que já é célula.** O trilho de encaixes (`slotWidth()`, `boxSize`,
   `railScrollWidth()` nas larguras de célula) já é internamente consistente: **não mexer nele**
   para corrigir o catálogo. Foi restrição explícita desta sessão.
5. **Windows intacto.** No desktop `cardWidth = 168f` é fixo — por isso o defeito nunca
   apareceu lá — e `columns()` foi mantido com a fórmula original. A única mudança visível no
   Windows é a tradução. Não "aproveitar" para ajustar a geometria do desktop.

**[IMPLEMENTADO]** Arquivos desta rodada: `core/src/orbital/ui/dialogs/TurretLoadoutDialog.java`
(conversão de unidades, `act()`, larguras dos textos e cards) e
`core/assets/bundles/bundle_pt_BR.properties` (`weapon.module.available`, `weapon.module.hint`,
`weapon.module.noavailable`, que apareciam em inglês). O Android fica com **4 cards por linha**;
o desktop segue com colunas dinâmicas.

**[FATO]** Receita de verificação usada, a repetir em qualquer mudança desse menu:
`./gradlew :android:assembleDebug` → conferir o **tamanho** do APK (~86,7 MB; um daemon que
morre no `packageDebug` deixou um APK parcial de 7 MB com saída enganosa) →
`apksigner verify` → `javap` na classe para confirmar a divisão por Scl → `unzip -p` no bundle
para confirmar as traduções dentro do APK. Apagar o APK anterior antes de recompilar; se o
`packageDebug` travar no `zip-cache`, `./gradlew --stop`, remover o intermediário e reconstruir
com `--no-daemon`. O aceite final é **screenshot no dispositivo**: layout de UI não é coberto
pela suíte de testes headless.

### 3.6 Mira automática x manual

**[DECISÃO]** Dono da mira, por módulo:

| Tipo de módulo | Padrão | Quem escolhe o alvo |
|---|---|---|
| Arma/módulo de casco | **manual** | o jogador aponta, o módulo atira lá |
| Arma/módulo em automático | automático | o próprio módulo, dentro do seu alcance e filtros de projétil |
| Módulo de suporte | **automático** | a Ability do módulo |
| `wave` / `tsunami` | **manual** | o piloto: só jorra enquanto a nave está atirando, na direção da mira |

**Implementação da arma automática:** o bloco de auto-mira foi extraído de `Weapon.update`
para `Weapon.updateAutoTarget(unit, mount, mountX, mountY)` e a condição ficou:

```java
if(!controllable && autoTarget || unit.mountSelfTargets(mount)){
    updateAutoTarget(unit, mount, mountX, mountY);
}
```

**[FATO]** `mountSelfTargets` vive em `WeaponsComp` e consulta `autoAimModules`. O bloco
extraído preserva o `retarget`/`targetSwitchInterval`, o `checkTarget`, o `Predict.intercept`
e a observação original de que "estado de tiro não é afetado" — só o alvo passa a ser do
módulo.

**[FATO]** `WeaponsComp.aim(x, y, clearTarget)` não zera mais `mount.target` de um módulo
automático: sem isso, a mira do piloto (chamada todo frame) jogaria fora o alvo que o módulo
acabou de achar e ele re-buscaria a cada frame.

**[FATO]** O único lugar onde o estado do piloto é aplicado é `InputHandler.update()` (teclas)
e a faixa do HUD (toque); o próprio dialog `TurretLoadoutDialog.rebuildInstalled` tem um botão
por arma instalada (`Icon.filter` = automático, `Icon.move` = manual, estado `checked`).  

**A identidade de módulo** é `WeaponsComp.sameModule()`:

| Caso | Identidade |
|---|---|
| Módulo de torre (`TurretWeapon`) | o próprio bloco (`turret`) — dois Duo montados são o mesmo módulo |
| Módulo de arma de casco (`WeaponModules`) | a arma de origem (`dorsalSourceWeapon`) no mesmo casco de origem |
| Arma nativa do casco | nunca entra em grupo: cada montagem é seu próprio suporte |

`setWeaponAimsSelf(weapon, auto)` e `setModuleAuto(index, auto)` aplicam o modo a **todas** as
cópias iguais montadas (`WeaponsComp.sameModules`); `weaponAimsSelf`/`mountSelfTargets` continuam
por montagem, e `Weapon.update` lê o conjunto já populado — assim todas as cópias giram para o
próprio alvo. Armas **diferentes** seguem independentes — mudar uma não muda a outra.

**Tudo isso agora é coberto por `AutoAimAimingTest.everyIdenticalModuleFollowsTheAimModeTogether`.**

### 3.7 `wave` e `tsunami` manuais

**`SupportMount.autoTarget`** (novo, `boolean`, padrão `true`): o construtor aplica
`this.autoTarget = category != SupportModuleCategory.liquid;` — a categoria líquida nasce
manual, as outras nascem automáticas.

**[FATO]** A Ability tem sua própria cópia do modo (`LiquidSupportAbility.autoTarget`), e
`SupportMount.setAutoTarget(boolean)` atualiza as duas juntas — nunca uma sem a outra. Sem
isso, alternar a mira no diálogo mudaria a linha do loadout e não o jato.
`WeaponsComp.setModuleAuto` chama esse método, não o campo.

**`LiquidSupportAbility`** (novo `autoTarget`, padrão `false` no campo, espelhando o módulo):

```java
boolean manual = !autoTarget;
if(manual && !unit.isShooting()){ target = null; drawing = false; return; }
...
if(manual){
    aimX = unit.aimX(); aimY = unit.aimY();     // a mira da nave
    target = null;
}else{
    Unit enemy = Units.closestEnemy(...);        // o comportamento antigo
    ...
}
float dst = clamp(unit.dst(aimX, aimY), 4f, range);
float life = bullet.speed > 0.01f ? dst / bullet.speed / bullet.lifetime : 1f;
bullet.create(unit, unit.team, mx, my, angle, 1f, life);
```

Ou seja, no modo manual o jato:
1. só sai enquanto a nave está atirando (`unit.isShooting()`, que o
   `controlWeapons` do piloto ou a IA alimentam);
2. aponta para onde a nave aponta;
3. nunca passa do alcance do módulo — e a vida do projétil é escalada pela distância, então o
   jato para onde o piloto mirou em vez de viajar o alcance inteiro;
4. a metade de suporte (apagar fogo de aliados, status em área) também só roda quando a nave
   está atirando.

O desenho do traço entre disparos (`draw`) passa a usar o ponto mirado no modo manual.

---

### 3.12 Rota por paradas no modo Novidades (06/12/2026)

**[IMPLEMENTADO]** `core/src/orbital/input/TestFeaturesMoveControl.java` passou de um destino
único para uma **rota com até 15 paradas**. O gesto é: tocar a nave → **Mover** → tocar cada
parada → **Mover** outra vez para despachar. A dica no topo mostra
`Distância X · Ys · paradas N/15` enquanto se escolhe a próxima parada.

**[DECISÃO]** Planeje as paradas antes de confirmar **Mover**. Depois do despacho, a rota fica travada e a nave visita as paradas na ordem escolhida.

**[FATO]** São alvos válidos **módulos caídos, unidades aliadas, construções, minérios e líquidos**:
`destinationFor` devolve o centro do alvo ou `null` para terreno vazio. No toque com **MOVER**
armado, o terreno vazio também serve: a nave voa até o ponto tocado, e uma construção tocada é o
destino, não abre o próprio painel. Só um toque fora do mapa mostra `testfeatures.move.invalid`. A prévia de tempo e distância
só aparece com o cursor sobre um alvo válido.

**[FATO]** A mira (`Lines.circle` + quatro traços) desenhada em `HudFragment` ficou exclusiva do
modo de câmera fixa (`FixedCameraControl`); o seletor de paradas do Novidades usa apenas a dica
de texto, deixando a mira livre para outra função.

**[FATO]** `MobileInput.updateMovement` e `DesktopInput.updateMovement` chamam o mesmo
`TestFeaturesMoveControl.steer(...)`; a rota vale no toque e com mouse, e o WASD/gamepad não
desviam uma nave já despachada. A ordem de mineração chama `cancelMove()`, que descarta a rota.

**[FATO]** O tempo exibido não é `distância / velocidade`. `routeSeconds` percorre a física real
do movimento em passos de 1/60 s: aceleração (`moveAt`, limitada a `accel * |movimento| * dt`),
arrasto (`vel * (1 - drag * dt)`), suavização da direção (`Mathf.slerp(..., 0.05f)`) e, em cascos
não onmidirecionais, a rotação por `rotateSpeed`. Soma o trecho até a parada sob o cursor e todas
as paradas já planejadas. O resultado é cacheado por 0,2 s porque a dica é lida a cada quadro.
Pressuposto: velocidade, piso e status não mudam durante a viagem; colisões e efeitos externos
não entram na conta.

**[DECISÃO — PENDÊNCIA]** **Custo de movimento não implementado.** Não há consumo de item,
energia ou qualquer outro recurso ao despachar a rota; `paradas N/15` é apenas o limite de
planejamento. A economia de movimento e o custo de entrada em expedições ficam para a etapa que
depende de persistência/autoridade de servidor (Plano C). Implementar um custo agora exigiria
sincronizar saldo entre cliente e servidor e mudaria o equilíbrio das partidas locais.

**[FATO]** `Renderer.minScale()` agora desce até `sectorFitScale(...)`, a escala em que as duas
bordas do setor cabem na tela (em 256×256 no celular, ~0,35 — antes o piso era 1,5, ou 0,5 com o
slider de ampliação no máximo). Nessa escala máxima, `OreMapRenderer` substitui o terreno por um
mapa das jazidas: jazidas contíguas do mesmo mineral viram um bloco com a cor do item, borda mais
escura e o nome do mineral no centro; rótulos sobrepostos são suprimidos. Cutscenes mantêm o limite
próprio (`minZoom`).

**[FATO]** Contratos em `TestFeaturesMoveControlTest`: ordem das paradas, travamento após
partida, limite de 15, cancelamento, tempo de chegada igual à física (teste com passo
independente) e soma do tempo das paradas extras.

---

### 3.13 Setores abertos pelo Mapa Estelar

**[FATO]** Em setores (`state.rules.sector != null`) o controle por câmera foi desligado: arrastar
o mapa só move a câmera, a unidade mantém a posição (`MobileInput.updateMovement`). O
acompanhamento automático da câmera também fica fora (`followCameraBox` no toque, `lerpDelta` no
desktop, e o ramo `detach-camera`).

**[FATO]** O toque duplo que possui uma nave ou **`Call.buildingControlSelect` no núcleo** — que
limpa a unidade atual e pede um respawn — foi desligado nesses setores, no toque e no desktop.
As partidas sem setor (Novidades, Batalha Real, sandbox) mantêm o comportamento anterior.

**[FATO]** O mapa de Quatia agora abre **somente os setores entregues aos esquadrões** — um setor
para cada grupo de até 4 jogadores (`SquadSectorRegistry.quatiaOpen`). Fora de esquadrão, fica
livre apenas o setor inicial (`openSectors = 1`); os demais aparecem trancados e `playSelected()`
recusa o lançamento. O setor do jogador e o setor já aberto são exceções.

**[FATO]** Ao abrir o Mapa Estelar, o planeta agora continua centralizando o setor do jogador
(`PlanetDialog.focusSector` + reaplicação em `act()`), mesmo enquanto a vitrine de setores novos
ou a rotação do planeta tentarem desviar a câmera. Um arrasto manual cancela essa centralização.

**[FATO]** Um toque simples na nave do jogador passou a selecioná-la e abrir a **barra de módulos
inferior** também em setor (antes só no Novidades). É a mesma barra: Mover, minar e módulos
montados; arrastar o mapa continua sem mover a nave.

**[FATO]** No diálogo do setor em tela estreita, o botão **Árvore Tecnológica** passou para uma
linha própria com `colspan(2).center()`, centralizado abaixo de **Voltar** / **Ver o Sistema**,
em vez de ficar preso à coluna direita e estourar a borda.

---

### 3.14 Ordem de mineração por mineral (06/12/2026)

**[FATO]** Toda casca controlável com capacidade de mina recebe
`UnitCommand.mineCommand` (`type/UnitType.java`): o comando não depende de o
casco voar ou impulsionar, para que o pedido de mina esteja disponível mesmo em
unidades de apoio.

**[FATO]** O diálogo `ui/dialogs/MiningOrderDialog.java` é compartilhado pelo
tablet de comando (`UnitCommandTablet`, desktop/x86) e pela faixa compacta de
módulos do Android. Ele lista os minérios que a unidade selecionada pode minerar
filtrando `canMine(item)`, capacidade de piso/muralha (`mineFloor`,
`mineWalls`) e existência de pose (`ItemUnitStance`); a opção **todos os
minerais** passa `null` ao consumidor. O número de colunas segue a largura útil
da tela (2 a 8) e, quando nada é minerável, o diálogo mostra `@none.found`.

**[FATO]** A ordem de mineração cancela a rota pendente do Novidades
(`TestFeaturesMoveControl.cancelMove()`, ver 3.12): uma nave não pode manter o
planejamento de deslocamento e o alvo de mina ao mesmo tempo.

**[FATO]** Os depósitos agora são finitos (`engine/world/OreReserves.java`,
raridade em `type/ItemRarity.java`); a unidade desenha o restante do depósito sob
o feixe e a perfuratriz montada mina a área real do bloco
(`entities/comp/MinerComp.java`, `entities/abilities/MiningModuleAbility.java`).

### 3.15 Preferência de layout da interface e aviso de melhorias (06/12/2026)

**[FATO]** `core/UiLayoutPreference.java` guarda a chave `uilayout` com quatro
valores: `auto` (detecção do launcher por ABI), `arm` (**Vertical**, toque),
`landscape` (**Horizontal**, toque) e `x86` (**Desktop**). `apply()` roda em
`Vars.loadSettings()` antes de `Vars.mobile` ser resolvido e define
`Vars.desktopUI`/`Vars.testMobile`.

**[FATO]** Vertical e Horizontal usam a mesma interface de toque e **trocam na hora**:
a tela gira e o HUD se reorganiza (`HudFragment.compactWide()` segue o formato real da
tela). Entrar ou sair do Desktop **exige reinício**; até lá a tela não gira
(`requiresRestart`), para a interface antiga nunca aparecer na orientação da nova.

| | Vertical | Horizontal |
|---|---|---|
| CONSTR / PESQ / CANC / OK | empilhados à esquerda, pesquisa no canto de baixo | uma linha no canto superior direito |
| Recursos do núcleo | canto superior direito, empilhados | na mesma linha das ações |
| Analógico | polegar direito | polegar esquerdo, com o tablet de comando no direito |
| Barra de módulos | faixa na largura toda | entre o analógico e o tablet |
| Catálogo de construções | categorias em cima dos blocos | categorias em coluna ao lado |
| Módulos da unidade | encaixes e catálogo em telas separadas | lado a lado |
| Menu principal | duas linhas de botões | uma linha |

A Batalha Real 8x8 continua sempre em paisagem com o HUD próprio. Depois de girar,
`AndroidLauncher.onConfigurationChanged` esconde de novo a barra de navegação. A opção
fica em Configurações → Gráficos Avançados (`setting.uilayout.*` nos bundles).

**[FATO]** A escala de DPI passou a ser automática mandatória (`Vars.java`): o
valor manual antigo não prevalece, e o fallback fixo só aparece quando não há
provedor DPI (testes headless).

**[FATO]** O topo central do HUD mostra as melhorias pagáveis agora
(`game/UpgradeAvailability.java`, `ui/fragments/HudFragment.java`): prédios
evoluíveis (com `UnitFactoryBuild.canLevelUp()` ou custo de `BuildingLevels`) e
módulos/pesquisas que cabem no núcleo. Com até duas opções, elas aparecem com
ícone e nome; acima disso, só o contador por tipo (`upgrade.available.modules`,
`upgrade.available.buildings` ou `upgrade.available.total`). A lista é
reconstruída só quando a assinatura muda, com throttling de 0,5 s; no HUD
compacto ela desce abaixo dos cantos para não cobrir status e leituras do núcleo.

### 3.16 Grau da carga minerada: nome do minério + T (07/12/2026)

**[DECISÃO]** A carga que a unidade carrega deixa de ser um número solto e passa a ser
identificada por **nome do minério + T + o nível**: "Cobre T3". O nível (T1 a T6) vem da
**quantidade minerada** — quanto mais a unidade minerou, maior o grau. O estoque do setor
continua numérico (as unidades físicas não mudam), mas o grau agora tem **valor próprio**:
ele precifica o minério num ledger separado, que a expedição usará para decidir o valor de
cada minério no setor. Nenhum item novo foi criado.

**[DECISÃO]** Valores por nível (escolha do dono): **T1=1, T2=2, T3=4, T4=8, T5=16, T6=32**
— dobra a cada nível. O valor depende **só do T**, não do mineral: cobre T3 e titânio T3
valem o mesmo multiplicador; o que diferencia é a quantidade e o tipo no estoque.

**[FATO]** `core/type/OreTier.java` é a fonte única do grau e do valor: `of(amount)` devolve
T1–T6 (faixas 1–4, 5–9, 10–19, 20–39, 40–79, 80+), `label(item, amount)` monta o rótulo
("Cobre T3"), `range(tier)` descreve a faixa e `value(tier)`/`valueOf(amount)` devolvem
1/2/4/8/16/32.

**[FATO]** `core/type/UnitType.java` (`drawItems`) escreve o rótulo no lugar do número que
ficava acima da unidade: antes `unit.stack.amount + ""`, agora
`OreTier.label(unit.item(), unit.stack.amount)`.

**[FATO]** `core/ui/fragments/HudFragment.java` (`addCargoTable`) mostra a carga da unidade
selecionada — ícone, nome, T e a quantidade exata — no HUD clássico (abaixo da caixa de
ondas) e no HUD compacto do Android (abaixo da caixa de status). A dica `hud.cargo.tip`
explica que o grau vem da quantidade minerada e que no setor tudo vira número.

**[FATO]** O estoque segue numérico: `GlobalInventory`, `SectorInfo.items` e o `ItemModule`
do núcleo guardam contagens por item, sem variante de grau. O valor vive em
`SectorInfo.oreValues` (`ObjectIntMap<Item>`), persistido junto com a ficha do setor: cada
corte de mineração soma `quantidade × OreTier.value(T)` ao mineral correspondente
(`MinerComp.update` → `handleOreValue`, protegido por `!net.client()` para não contar duas
vezes em rede). O painel de estatísticas do setor mostra o valor acumulado por mineral
(`PlanetDialog.showStats`, chave `sectors.oreValues`).

### 3.17 Retorno do campo de asteroide Gier (07/12/2026)

**[DECISÃO]** O campo de asteroide voltou a ser o destino da expedição de 30 minutos. Quatia
continua com todos os setores jogáveis diretamente; **Gier** é o único setor de expedição e só
pode ser entrado com o relógio ativo. A implementação foi recuperada do histórico (commit que
removeu o planeta único) e adaptada: Gier orbitava Erekir, que não existe mais, e agora orbita
o sol.

**[FATO]** `core/content/Planets.java` registra `Planets.gier` com o helper original
`makeAsteroid`: `AsteroidGenerator`, um setor, malha de rocha com 7 fragmentos, `min=25`,
`max=35`, `carbonChance=0.6`, `berylChance=0.1`, mapa de 500×500. O planeta é visível,
acessível e sempre desbloqueado no mapa estelar.

**[FATO]** `core/game/ExpeditionClock.java` aponta `sector()` para `Planets.gier.sectors.first()`;
`isExpedition(sector)` volta a valer só para esse setor (o `false` de 22/11 existia para liberar
o setor 0 de Quatia) e `inExpedition()` compara apenas o setor atual, porque o jogador também
entra em Gier pelo mapa estelar. A retirada forçada anuncia Gier e devolve o mapa estelar para
Gier. O HUD de expedição (`HudFragment.addExpeditionTable`) e a tela `ExpeditionDialog` voltam
a operar sobre esse setor. O menu do Android ganhou o botão **Expedição** na célula livre do
centro (`MenuFragment.buildMobile`) — sem ele não havia como iniciar o relógio no aparelho. O
HUD compacto também recebeu `addExpeditionTable`, então o prazo e o botão de recolher carga
aparecem no Android (antes só existiam no HUD clássico).

### 3.18 Todo asteroide com minério e céu de espaço (08/12/2026)

**[DECISÃO]** Nenhum asteroide de Gier fica vazio: grandes e pequenos mantêm a geração original,
mas todos passam a carregar minério. O piso do setor continua como era; o que muda é o céu, que
deixa de desenhar o planeta Gier e passa a mostrar espaço profundo.

**[FATO]** `core/maps/planet/AsteroidGenerator.java` mantém a geração original de minério
(`ore`, `oreAround`, `wallOre`, titânio). Depois dela, `ensureEveryAsteroidHasOre` varre as ilhas
de piso rochoso por conectividade e deposita **um** patch em cada ilha que ficou sem minério —
isso cobre os fragmentos que o ruído destaca sem transformar o asteroide num tapete de minério.
O mineral segue o tipo de rocha: cobre em ferric/crateras, tório em carbono, berílio em beryllic,
titânio em pedra e chumbo em gelo.

**[FATO]** O bloco `state.rules.planetBackground` foi removido do gerador. Com ele, o céu do
setor desenhava a própria malha de asteroide do planeta; sem ele, resta o fundo estrelado.

**[FATO]** `tests/src/test/java/AsteroidFieldTest.java` gera o mapa de 500×500 em headless,
faz uma varredura por componentes conectados de piso rochoso e falha se qualquer ilha ficar sem
minério; também verifica que `planetBackground` é nulo.

### 3.19 Módulos de armazenamento e fábrica que explica por que parou (15/12/2026)

**[FATO]** Duas novas categorias de suporte, no fim de `SupportModuleCategory` (nada é salvo por
ordinal): `cargo` (`container`, `vault`) e `tank` (`liquid-container`, `liquid-tank`). São
**internas** (`internal()`): ficam dentro do casco, sem âncora dorsal, sem desenho no casco e fora
das checagens de silhueta e sobreposição. Por isso **toda unidade** leva um compartimento de cada,
inclusive mono, flare e poly, que não têm âncoras de suporte. Os blocos continuam construíveis
(não são `moduleOnly`); `ResearchDialog` e `UpgradeAvailability` os incluem por `isStorage` para
subir o nível do módulo.

**[FATO]** Carga: `StorageModuleAbility.itemBonus` = 20% do `itemCapacity` do bloco ×
`ModuleLevels.capacity(nível)` (contêiner +60, cofre +200 no nível 1). Entra em
`UnitComp.itemCapacity()` via `WeaponsComp.storageItemBonus()`, o número que mineração, coleta,
depósito, sensor de lógica e `CargoAI` já usam. Conta mesmo com o módulo desligado. Ao remover,
`removeSupportMount` corta a pilha para a nova capacidade (o excesso some; nada é duplicado).

**[DECISÃO]** Líquido: o compartimento guarda 25% do `liquidCapacity` do bloco × nível (175 no
contêiner de líquido, 450 no tanque). A cada 10 ticks, ligado e no servidor/jogo local:
1) abastece o pool de líquido do casco (`ModuleSupply`) se for o mesmo líquido, mantendo `wave`,
`tsunami` e refrigerantes; 2) descarrega na construção aliada mais próxima que **consome** esse
líquido (alcance 92/108); 3) enche a partir da construção aliada que **produz ou guarda** líquido
sem consumi-lo (tanque, contêiner, roteador, cano, bomba). Uma linha da cor do líquido mostra a
mangueira. O núcleo guarda líquido e também serve de fonte.

**[FATO]** Os módulos de todas as unidades (torres, armas combinadas, paredes, suportes e
compartimentos, com o líquido guardado) são salvos com o setor pelo bloco extra `unit-modules`
(`game/UnitModulesSave`, JSON por nome e id da unidade). Versões sem esse bloco o ignoram e abrem o
save; um módulo que não existe mais é descartado e os outros ficam.

**[PENDÊNCIA]** Unidades transportadas como carga (dentro de outra unidade ou construção) voltam sem
módulos, e não há pacote de rede para módulos de suporte (etapa A2): num cliente de multiplayer o
bônus de carga não vale no servidor.

**[FATO]** `UnitFactory` mostra no painel e no `display` o motivo de estar parada
(`stallReason`): sem plano, nada pesquisado, banida, atraso do mapa, limite `x/y`, saída
bloqueada, desligada, sem energia ou itens faltando com quantidades. O limite por tipo agora é
núcleos + `unitCapPerLevel` (4) × nível de cada fábrica aérea (`UnitFactory.levelCapBonus`).
Unidades voadoras saem por cima de bloco sólido ou de outra fábrica na frente da saída
(`UnitBlock.moveOutPayload`), e a evolução da linha não destrói unidades acima do limite.
A `ship-fabricator` nivelada (oculta) ficou configurável: antes voltava sempre ao plano 0.

---

## 4. Como o jogador usa

| Ação | Toque (Android) | Teclado/mouse | Controle físico |
|---|---|---|---|
| Mover a nave | tocar a nave → **MOVER** → tocar o destino (setores e Novidades); arrastar o mapa nos outros modos; stick analógico só na Batalha Real 8x8 | WASD | analógico esquerdo / d-pad |
| Assumir / soltar a nave | tocar a unidade aliada → **CONTROLAR**; sem nave, **CONTROLAR** no canto inferior esquerdo; tocar a própria nave → **SOLTAR** | tablet → linha **NAVE** → **CONTROLAR** / **SOLTAR** (ou Ctrl+clique para assumir) | — |
| Ordenar rota (Novidades e setores) | tocar a nave → **MOVER** → tocar o destino | tablet → **NAVE** → **MOVER** → clicar o destino | — |
| Ordenar mineral da mina | faixa da unidade → **Minar** → escolher minério ou "todos" | pelo tablet de comando | — |
| Trocar layout da interface | Configurações → Gráficos → **Layout da UI** → reiniciar | igual | — |
| Mover o mapa | arrastar em qualquer lugar (1:1, com inércia curta) | segurar o botão de pan e arrastar (1:1) / setas | — |
| Afastar até ver o setor inteiro | pinça (ancorada entre os dedos) / scroll | scroll (para o cursor) | — |
| Voltar a câmera para a nave | **CENTRAR** no canto inferior esquerdo ou na faixa da nave | **CENTRAR** ou WASD | — |
| Escolher o módulo que atira | tocar a célula numerada da faixa (estrela) | tecla numérica do módulo | — |
| Voltar a atirar com todos | tocar a mesma célula / tecla outra vez | idem | — |
| Mira manual | arrastar no mapa / mirar e tocar | mouse | analógico direito |
| Disparar | toque longo no mapa | botão esquerdo | A / RT / RB |
| Mira automática | alternar no diálogo de módulos ou no diálogo da arma | idem | — |
| Comando de unidades | botão **Comando**, acima da faixa de módulos | idem | — |
| Liga/desliga suporte | tocar a célula numerada | tecla numérica | — |

No HUD clássico (desktop e Batalha Real/8x8), a faixa de módulos fica no canto inferior
esquerdo, acima dos botões de construção; no HUD compacto do Android fora da Batalha Real ela
só aparece ao tocar a unidade no modo Novidades. Para cada módulo ela mostra: ícone, número,
barra de recarga (arma) ou estado ativo/inativo (suporte). O módulo escolhido leva a estrela e
a borda acesa; os demais módulos de arma ficam cinza enquanto existe uma escolha. O menu de
módulos mostra o catálogo com **quatro cartões por linha** no toque e cabe inteiro na tela, com
o trilho de encaixes rolando na própria coluna. No HUD compacto, o martelo do canto superior
esquerdo abre o catálogo de construções (`BuildCatalogDialog`), com filtros por categoria.

### 4.1 Onde ficam as opções no menu

**Configurações → Controles** (`KeybindDialog`) tem duas partes:

1. **Controles do Orbital** — dois interruptores no topo (trabalham só com toque). O stick
   de movimento não tem interruptor: existe só na Batalha Real 8x8, onde é o único jeito de voar.
   - **Teclas numéricas dos módulos** (`module-hotkeys`): liga/desliga as teclas `num1..num0`.
   - **Controle de jogo** (`gamepad`): chave geral; desligada, nenhuma tecla ou eixo de
     controle chega ao jogo (`ControllerInput.enabled()`).
2. **As teclas rebindable**, agora com duas categorias novas: **Módulos**
   (`moduleToggle01..10`, as teclas numéricas) e **Controle de jogo** (`controller_fire`, o
   botão que atira). A lista aparece no Android também — antes ela estava escondida em
   `SettingsMenuDialog.rebuildMenu` quando `!mobile || keyboard`.

**[FATO]** A chave de fogo do controle é rebindable e continua sendo lida junto de todas as
grafias do Arc (`ControllerInput.firing()` testa `Binding.controllerFire` antes dos
`KeyCode` brutos), então mudar no menu tem efeito.

---

### 3.20 Toque, câmera e controle da nave (15/12/2026)

**Toque em construção.** **[FATO]** A causa do "não clico na construção e ela responde clicando no
mapa" estava em `InputHandler`: (1) `nearbyConfigurable()` procurava a construção configurável mais
próxima num quadrado de 9×9 tiles em volta do toque — e o centro da busca estava errado, porque
passava coordenadas de **mundo** para `tileX()`, que converte coordenadas de **tela**; (2)
`buildingAtVisual()` aceitava o toque até 1 tile fora da área da construção (7 tiles na broca
planetária); (3) `tileTapped(null)` caía nesse fallback em qualquer toque no vazio. Agora o teste de
acerto é um só, `InputHandler.tapBuilding(worldx, worldy)` (tiles da própria construção, sem margem,
`CameraGestures.onFootprint`), e a resposta continua em `InputHandler.tileTapped(build)` — `null`
fecha os painéis. Um toque no vazio com painel aberto só fecha o painel; sem painel, o mapa faz o de
sempre. Com uma ordem armada no tablet, o toque é do tablet (`MobileInput.tap` não abre construção
por baixo). No layout x86 com tela de toque (BlueStacks), a construção responde ao **soltar** o dedo
(`DesktopInput.tap`), não ao encostar — arrastar o mapa começando em cima dela não abre mais o painel.

**Atraso.** **[FATO]** O `GestureDetector` do Arc dispara o toque no soltar, sem esperar um segundo
toque, e o toque longo (0,3 s) não engole o toque curto (retorna `false`). As fontes de atraso eram:

| Fonte | Antes | Depois |
|---|---|---|
| Arrasto do mapa | os primeiros 20 px do dedo (quadrado de toque) eram descartados, o mapa ficava 20 px atrás do dedo o arrasto todo | 1:1 desde o ponto do toque (`InputHandler.dragDelta`) |
| Zoom por pinça / roda | suavização do `Renderer` (lerp 0,1 por quadro, ~0,5 s até 95%) | aplicado no mesmo quadro (`Renderer.setScaleImmediate`) |
| Câmera seguindo a nave no stick (§3.1) | lerp 0,25 por quadro ao sair da caixa | move exatamente o excesso (`CameraGestures.followBox`) |
| Câmera da Batalha Real | lerp 0,25 por quadro até a nave | travada na nave enquanto o stick dirige |
| Stick analógico | sem zona morta nem rampa (linear) | sem mudança |

O controle original "a nave persegue o centro da câmera" (§2.1) continua como estava para quem
desliga o stick.

**Câmera.** Pinça ancorada no ponto entre os dedos e que também move o mapa com os dois dedos
(`InputHandler.pinch`); passar de dois dedos para um não pula (`pinchStop` reinicia a medida do
arrasto); inércia leve: 60% da velocidade do dedo, decaimento com constante de 0,1 s, parada abaixo
de 8 unidades/s, limitada a 2,5 telas/s, e qualquer toque novo a para na hora; a câmera fica sobre o
mapa com ¼ de tela de margem (`clampCamera`); os limites de zoom são os do `Renderer` (o mínimo mostra
o setor inteiro). Arrastar ou pinçar marca `cameraHeld`: a câmera seguidora não puxa de volta até o
stick ser tocado de novo, o botão **CENTRAR** ser usado, ou a nave sair da tela sem outro dedo no mapa.
Nos setores do Mapa Estelar a câmera segue a nave só enquanto o stick dirige. No desktop/x86: roda dá
zoom para o cursor (e solta a câmera da nave, como um arrasto; WASD volta a seguir), o botão de pan
agarra o mapa 1:1, as setas andam a mesma fração da tela em qualquer zoom, e a pinça do BlueStacks usa
o mesmo código do Android. A opção "câmera suave" continua valendo para o seguir da nave no desktop.

**Controle da nave no tablet.** Inventário das entradas antes: FIXA e MOVER ao lado do minimapa
(clássico); CONTROLAR e MOVER no cabeçalho da faixa de módulos (compacto); botão Mover no cabeçalho
do painel do Novidades; "Assumir controle" no painel do Novidades; botão de controle por grupo no
tablet; Ctrl+clique (desktop); stick só no HUD clássico; interruptor do stick só no menu Controles.
Agora o tablet de comando aparece nos **dois** layouts e tem, mesmo recolhido, a linha **NAVE**
(`UnitCommandTablet.updateShipBar`), só com os botões que valem no momento (alvo de toque 52×62):

| Botão | Faz | Aparece quando |
|---|---|---|
| CONTROLAR | assume a unidade selecionada no mapa (faixa aberta) ou, sem nave, a que espera no núcleo / a mais próxima; no Novidades captura a nave mais próxima, boss incluído | há candidata |
| SOLTAR | `Call.unitClear`: a nave volta para a IA e o jogador renasce no núcleo | pilota uma nave que não nasceu do núcleo |
| MOVER | arma a rota da própria nave (toque no destino); com câmera fixa e aliado selecionado, a ordem de mover dele | Novidades/setores, ou câmera fixa com seleção |
| FIXA | liga/desliga a câmera fixa | fora do Novidades |
| ANALÓG | mostra/oculta o stick (mesma chave do menu Controles) | toque, fora do Novidades |
| CENTRAR | volta a câmera para a nave e reativa o seguir | jogador vivo |

Saíram do resto do HUD: FIXA/MOVER do minimapa, CONTROLAR da faixa compacta, o Mover do cabeçalho do
Novidades e "Assumir controle" do painel do Novidades. A faixa compacta mantém MOVER só para unidade
aliada selecionada (ordem de unidade, não da nave) e MINA. O Ctrl+clique continua como atalho de
teclado. O stick saiu da camada clássica: aparece no canto inferior direito nos dois layouts enquanto
há nave pilotada, e a pilha da direita (tablet + painel do Novidades) sobe 156 unidades para não
cobri-lo; com a faixa compacta de módulos aberta, stick e pilha sobem acima dela.

---

## 5. Testes

**Arquivo novo:** `tests/src/test/java/AutoAimAimingTest.java` (3 testes, todos passando): dirige
o pipeline na ordem real de um frame — armas primeiro, `unit.aim(mouse)` depois — e prova que o
módulo automático mira no próprio alvo (3° do inimigo, 114° do mouse), que o manual continua
seguindo o piloto e que o automático mantém a mira quando o alvo desaparece.

**Arquivo novo:** `tests/src/test/java/ControlsMenuTest.java` (4 testes, todos passando).

| Teste | O que prova |
|---|---|
| `controlSwitchLabelsExist` | título, hint, os 3 interruptores (nome + tooltip), as 2 categorias novas e as 11 teclas existem nos bundles EN e pt-BR |
| `everyModuleKeyHasALabel` | as 10 teclas de módulo estão rotuladas uma a uma |
| `theAnalogSwitchIsReadByDefault` | os 3 interruptores nascem ligados e são lidos por chave, sem forçar valor no settings |
| `theGamepadSwitchGatesEveryControllerRead` | com a chave do controle desligada, `firing()`, `moveX/moveY`, `moving()` e `aim()` ficam neutros |

**Arquivo novo:** `tests/src/test/java/ModuleControlTest.java` (15 testes, todos passando).

| Teste | O que prova |
|---|---|
| `moduleNumberingCountsWeaponsBeforeSupportModules` | a numeração segue a ordem da faixa: armas primeiro, suportes depois |
| `aSingleModuleFiresPickedOrReleased` | com um módulo só, escolher e soltar não muda o que se vê: ele atira nos dois casos |
| `aPickedModuleIsTheOnlyOneThatFires` | escolher um módulo deixa só ele atirando; os outros ficam montados e calados |
| `aPickedModuleStaysMountedAndKeepsTracking` | o módulo calado não é desmontado, ainda acompanha a mira e nunca dispara |
| `pickingAnotherModuleMovesTheFireControl` | uma segunda escolha passa o tiro para outro módulo |
| `pickingTheSameModuleAgainLetsEveryModuleFire` | a mesma posição de novo solta a escolha: todos atiram juntos |
| `removingThePickedModuleLetsTheRestFireAgain` | o módulo escolhido não sobrevive à arma; os demais voltam a atirar |
| `aSupportModuleIsSwitchedNotPicked` | suporte continua em liga/desliga e nunca vira o módulo que atira |
| `removingAModuleDropsItsPilotSelection` | remover o módulo limpa a seleção e os modos do piloto |
| `aManualModuleWaitsForThePilotAndAutoAimsOnItsOwn` | manual não busca alvo nem atira sozinho; automático busca e atira |
| `anAutomaticModuleKeepsItsTargetWhileThePilotAimsElsewhere` | a mira do piloto não destrói o alvo do módulo automático |
| `thePilotSelectionBelongsToTheUnit` | casco novo nasce sem escolha e manual, seja o que for |
| `supportModulesAreAutomaticExceptTheLiquidJets` | suporte automático; `wave` manual; trocar mira não desliga |
| `theLiquidJetWaitsForTheHullToFire` | o jato de `wave` só sai com a nave atirando, paga a piscina e segue a mira |
| `indexOutOfRangeIsRefused` | índice fora da faixa é recusado em todos os métodos |

O harness dirige o pipeline na ordem real: controlador → `applyDisarmed` →
`weapon.update`. Ele arma os mounts controláveis a cada frame (o que o controlador do jogador
faz em jogo, com `controlWeapons`) e repõe o alvo a cada chamada, para que uma corrida longa
não fique sem munição nem sem inimigo.

Regressão verificada, suíte por suíte: `ModuleControlTest` (15), `ControlsMenuTest` (4),
`TurretModuleShootingTest` (3), `TurretLoadoutSmokeTest` (7), `TurretLoadoutDialogTest` (7),
`WeaponModuleTest` (8), `ModuleSupplyTest` (17), `WallLoadoutTest` (22),
`TurretAmmoCompatibilityTest` (6), `TestNewFeaturesModeTest` (11), `SupportLoadoutTest` (43) e
`SupportModuleEffectsTest` (24). O APK de depuração
compila: `.\gradlew.bat :android:assembleDebug` → `android/build/outputs/apk/debug/android-debug.apk`.

**[FATO]** Os testes de líquido de `SupportModuleEffectsTest` e `SupportLoadoutTest` foram
atualizados: como `wave` agora é pilotado, eles ligam o estado de tiro do casco
(`unit.isShooting(true)`) antes de ticar o módulo, que é exatamente o que o piloto e a IA
escrevem em jogo.

**[FATO]** 35 falhas de `ApplicationTests` (saves `load*Save`, validade de setores legados de
Serpulo/Erekir e `buildingDestruction`) são **pré-existentes** nesta árvore: estão listadas em
`build/failures-baseline.txt` (produzido antes desta sessão, onde `buildingDestruction` já
faltava na lista, mas a contagem de 35 do relatório é a mesma de hoje) e não têm relação com os
controles. `DiagnoseSupportModulesTest.java` (arquivo de diagnóstico de outra sessão, sem
commit) também não compilava; recebeu o mínimo para compilar (import de `Units`, `contains`
com predicado).

---

## 6. Ondas de diff (resumo por arquivo)

| Arquivo | Mudança |
|---|---|
| `core/src/orbital/input/Binding.java` | `moduleToggle01..10`, `controllerFire` |
| `core/src/orbital/input/ControllerInput.java` | **novo** — leitura de gamepad |
| `core/src/orbital/input/MobileInput.java` | stick, direção direta, câmera com caixa morta, gamepad |
| `core/src/orbital/input/InputHandler.java` | teclas numéricas dos módulos, `selectModule` (e `toggleModule` como atalho), reset |
| `core/src/orbital/entities/comp/WeaponsComp.java` | `disarmedModules`, `selectedModule`, `autoAimModules`, API de módulos, gate, `aim` sem limpar alvo automático |
| `core/src/orbital/type/Weapon.java` | `updateAutoTarget` extraído; condição estendida |
| `core/src/orbital/entities/units/SupportMount.java` | `autoTarget` |
| `core/src/orbital/entities/abilities/LiquidSupportAbility.java` | modo manual de `wave`/`tsunami` |
| `core/src/orbital/ui/AnalogStick.java` | **novo** — widget do stick |
| `core/src/orbital/ui/fragments/HudFragment.java` | stick, badges, escolha por toque (estrela), tooltips |
| `core/src/orbital/ui/dialogs/TurretLoadoutDialog.java` | botão de mira por arma instalada |
| `core/assets/bundles/bundle*.properties` | `module.toggle`, `module.select`, `module.hint.key`, `module.hint.select`, `module.hud.selected/silent/all`, `module.aim.*` |
| `core/src/orbital/ui/dialogs/KeybindDialog.java` | seção "Controles do Orbital" com os 2 interruptores; `moduleHotkeysKey`, `controllerKey` |
| `core/src/orbital/ui/dialogs/SettingsMenuDialog.java` | Controles visível no Android também |
| `tests/src/test/java/ControlsMenuTest.java` | **novo** — rótulos dos bundles e a chave do gamepad |
| `core/assets/bundles/bundle*.properties` | `module.toggle`, `module.hint.key`, `module.aim.*`, `controls.orbital.*`, `setting.module-hotkeys/gamepad`, `category.modules/gamepad`, `keybind.module_toggle_*`, `keybind.controller_fire` |
| `tests/src/test/java/ModuleControlTest.java` | **novo** |
| `tests/src/test/java/SupportModuleEffectsTest.java` | testes de líquido passam a ligar o tiro do casco |
| `tests/src/test/java/SupportLoadoutTest.java` | idem |
| `tests/src/test/java/DiagnoseSupportModulesTest.java` | correção mínima de compilação (import e `contains` com predicado) |

---

## 7. Pendências e decisões em aberto

1. **[PENDÊNCIA] Persistência da seleção.** A escolha do módulo que atira e o modo de mira são
   do piloto e da unidade, e morrem com os dois (`transient`, sem save e sem rede). Persistir
   loadout é tarefa da etapa A2 de `PLANO_ETAPAS_MODULOS.md`.
2. **[DECISÃO] Volta ao "todos atiram".** Como um casco nasce sem escolha, esgotar as opções
   não travaria o jogador: tocar/teclar a mesma posição solta a escolha e todos os módulos
   voltam a atirar juntos. Foi a resposta do dono à pergunta "e quando clicar de novo?".
2. **[PENDÊNCIA] Mais de 10 módulos.** Os `Binding` cobrem 10 (`num1..num0`); acima disso as
   células ficam sem tecla (o toque continua funcionando).
3. **[DECISÃO] Gatilho do jato líquido manual.** Um casco **com armas** só jorra enquanto
   está atirando (`unit.isShooting()`); um casco **sem arma alguma** não tem gatilho de fogo
   para segurar, então o módulo volta a agir sozinho — evita módulo morto (`hasWeapons()`).
   A metade de suporte (apagar aliados, status em área) nunca espera o gatilho.
4. **[DECISÃO] IA e multiplayer.** Numa partida em rede, só o piloto local vê sua seleção:
   `disarmedModules`/`autoAimModules` são estado local, sem pacote nem save.
5. **[PENDÊNCIA] Gamepad no Android:** `ControllerInput` lê os `KeyCode` que o Arc entrega;
   se um controle específico não reportar os eixos (`controllerLStickXAxis`), o d-pad e as
   teclas de face continuam funcionando. Validar em aparelho real.
6. **[PENDÊNCIA] Aim do gamepad** é um ponto a `max(unit.range(), 80)` da unidade; um alcance
   por arma ficaria melhor, mas depende da UI de mira.

---

## 8. Nota sobre a convivência com outras sessões

**[FATO]** Esta árvore recebeu trabalho paralelo nas mesmas áreas (módulos de suporte que
miram como o bloco, com `AimingModule`/`ModuleDock`, e testes novos em
`SupportModuleEffectsTest`). Onde as duas visões se cruzaram, a regra pedida pelo dono do
projeto foi mantida e os testes do outro lado ajustados com comentário:

- `wave`/`tsunami` continuam sendo a exceção pilotada entre os módulos de suporte
  (`SupportMount.autoTarget = category != liquid`).
- Os testes da outra sessão que assumiam `wave` automático foram reescritos para a regra
  pilotada (`liquidJetWaitsForThePilotWhileTheSupportHalfRuns`,
  `supportModulesDefaultToAutoTargetLikeTheirBlocks`,
  `turretModulesAimLikeTheirBlock`), mantendo a verificação da máquina de rotação/mira.

---

## 9. Atualização de 25/12/2026

- **Catálogo de construções com botão CONSTRUIR** (`BuildCatalogDialog`): tocar num
  card só seleciona (moldura accent) e mostra a barra de prévia com custo + botão
  **CONSTRUIR**; só o botão arma o bloco e fecha o catálogo. O botão de info do
  cabeçalho saiu: o info da construção abre pelo card (`ConstructionInfoDialog.showBlock`)
  e Voltar retorna ao catálogo.
- **Menu flutuante de posicionamento** (`InputHandler` / `DesktopInput` / `MobileInput`):
  CANC / MOVER / GIRAR / CONSTRUIR junto à prévia. No toque (touchscreen) tocar o chão
  deixa os planos pendentes e CONSTRUIR confirma; segurar MOVER arrasta os planos no
  mapa. No mouse o release continua confirmando. O painel de dicas de construção do
  desktop (`DesktopInput.showHint`) foi removido.
- **Pesquisa e evolução:** `ResearchDialog` alterna entre **Módulos** e **Evolução** no
  topo; a lista/detalhe de evolução (`BuildingEvolutionDialog.embed`) e as
  **Informações das construções** (`ConstructionInfoDialog`) são hospedadas na tela de
  pesquisa, com faixa das evoluções em andamento (`building.level.evolving.none` quando
  vazia).
- **Ordens automáticas** (`UnitOrders`): **ataque automático** (a unidade persegue o
  inimigo mais próximo; sem inimigo, fica armada esperando), **defesa automática**
  ampliada para cascos de cura ou com arma montada (`isDefender`) e **alerta de dano**
  (`reportAllyDamage` em `UnitDamageEvent` / `BuildDamageEvent`) para os defensores
  irem atrás de quem atacou. Ataque e defesa se excluem.
- **Novos blocos e logística:** Duto de Surge (50 itens/s, criofluido, aceita qualquer
  lado, sobre escória), Refinaria de Petrônio (10 petrônio → minérios; escória + todos
  os líquidos/gases; sobre lago de escória e gás da estrela), carga de unidade
  (`UnitCargoLoader` / `UnitCargoUnloadPoint`) de volta ao catálogo, Terminal
  intersetorial e Matriz de exportação; carga escolhida nas launch pads
  (`LaunchCargoDialog`).
- **Testes:** `PlacementMenuTest` (5), `BuildCatalogConfirmTest` (2),
  `DesktopHintsRemovedTest` (2), `UnitOrdersAutomationTest`, `BuildingPopupPlacementTest`
  (4), `LaunchPadCargoTest` (5).
