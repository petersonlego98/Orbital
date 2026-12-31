import arc.Core;
import arc.Events;
import arc.math.Angles;
import arc.util.Time;
import orbital.content.Blocks;
import orbital.core.GameState.*;
import orbital.game.EventType.Trigger;
import orbital.game.Gamemode;
import orbital.game.Rules;
import orbital.game.Team;
import orbital.game.moba.*;
import orbital.game.moba.MobaMatch.*;
import orbital.gen.Groups;
import orbital.gen.Unit;
import orbital.type.UnitType;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Integracao do modo MOBA com o mundo: setor gerado a partir de MobaMap e runtime que roda a partida. */
class MobaRuntimeTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @AfterEach
    void cleanup(){
        MobaRuntime.stop();
        Groups.unit.clear();
        Time.setDeltaProvider(() -> 1f);
        logic.reset();
    }

    private static void loadMobaWorld(Rules rules){
        logic.reset();
        state.rules = rules;
        world.loadGenerator(MobaMap.size, MobaMap.size, MobaMode::generate);
        state.set(State.playing);
    }

    @Test
    void setorMobaGeraAsTresRotasASelvaEAsParedes(){
        loadMobaWorld(Gamemode.moba.apply(new Rules()));
        MobaMap map = MobaMap.standard();
        assertEquals(MobaMap.size, world.width());
        assertEquals(MobaMap.size, world.height());

        //uma amostra de cada tipo de tile bate com a grade do mapa
        for(int x = 0; x < MobaMap.size; x += 3){
            for(int y = 0; y < MobaMap.size; y += 3){
                MobaMap.Tile kind = map.tileAt(x, y);
                orbital.world.Tile tile = world.tile(x, y);
                if(kind == MobaMap.Tile.wall){
                    assertTrue(tile.block().isStatic(), "parede em " + x + "," + y);
                }else{
                    assertFalse(tile.block().isStatic(), "piso livre em " + x + "," + y);
                    assertFalse(tile.block().solid, "piso livre em " + x + "," + y);
                }
                if(kind == MobaMap.Tile.lane) assertEquals(Blocks.metalFloor, tile.floor());
                if(kind == MobaMap.Tile.jungle) assertEquals(Blocks.grass, tile.floor());
                if(kind == MobaMap.Tile.base) assertEquals(Blocks.metalFloorDamaged, tile.floor());
            }
        }
        //os centros das rotas sao piso de rota e a base e piso de base
        float[] mid = map.lanes[1].at(map.lanes[1].length * 0.5f);
        assertEquals(Blocks.metalFloor, world.tile((int)mid[0], (int)mid[1]).floor());
        float[] core = MobaMap.corePos(0);
        assertEquals(Blocks.metalFloorDamaged, world.tile((int)core[0], (int)core[1]).floor());
        //nenhum minerio: o modo nao tem mineracao
        for(orbital.world.Tile tile : world.tiles){
            assertTrue(tile.overlay() == Blocks.air, "sem sobreposicao em " + tile.x + "," + tile.y);
        }
    }

    @Test
    void runtimeEspelhaCampeoesEstruturasEPartidaNoMundo(){
        loadMobaWorld(Gamemode.moba.apply(new Rules()));
        MobaRuntime.install();
        assertTrue(MobaRuntime.active());
        Time.setDeltaProvider(() -> 1f);

        MobaMatch match = MobaRuntime.begin(42L);
        assertSame(match, MobaRuntime.match());
        assertNotNull(match);

        //5 campeoes por time, cada um com o tipo de unidade do elenco
        for(int slot = 0; slot < 5; slot++){
            Champion blue = match.champion(0, slot), red = match.champion(1, slot);
            assertNotNull(spawned(blue.unit, Team.sharded), "azul " + blue.unit);
            assertNotNull(spawned(red.unit, Team.crux), "vermelho " + red.unit);
        }
        //os acampamentos neutros usam as unidades T2 e os covis as unidades T5
        assertNotNull(spawned("cleroi", Team.derelict));
        assertNotNull(spawned("mace", Team.derelict));
        for(MobaRoster.MonsterDef def : MobaRoster.monsters) assertNotNull(spawned(def.unit, Team.derelict), "monstro " + def.unit);
        //cada unidade do mundo fica na posicao do motor (tile x 8)
        Champion first = match.champion(0, 0);
        Unit body = bodyOf(first);
        assertEquals(first.x * MobaMap.tileSize, body.x, 0.5f);
        assertEquals(first.y * MobaMap.tileSize, body.y, 0.5f);

        //o nexus fica sobre um tile solido (o nucleo com a torre de reparo e desenhado pelo HUD,
        //um bloco de nucleo de verdade faria o jogador renascer na partida)
        Structure coreBlue = match.core(0);
        orbital.world.Tile coreTile = world.tile((int)coreBlue.x, (int)coreBlue.y);
        assertEquals(Blocks.phaseWall, coreTile.block());
        assertEquals(Team.sharded, coreTile.team());
        //saindo do nucleo, nas tres lanes: spectre, depois salvo, depois swarmer
        //tier 1 e a externa (swarmer), tier 2 o meio (salvo), tier 3 a interna (spectre)
        orbital.world.Block[] towerBlocks = {Blocks.swarmer, Blocks.salvo, Blocks.spectre};
        float[] towerRanges = {240f / 8f, 190f / 8f, 260f / 8f};
        for(int team = 0; team < 2; team++){
            for(int lane = 0; lane < 3; lane++){
                for(int tier = 1; tier <= 3; tier++){
                    Structure tower = match.structure(team, lane, "tower", tier);
                    assertNotNull(tower, "torre " + team + "/" + lane + "/" + tier);
                    orbital.world.Tile tile = world.tile((int)tower.x, (int)tower.y);
                    assertEquals(towerBlocks[tier - 1], tile.block(),
                        "bloco da torre tier " + tier + " lane " + lane + " time " + team);
                    assertEquals(team == 0 ? Team.sharded : Team.crux, tile.team());
                    assertEquals(towerRanges[tier - 1], tower.range, 0.001f,
                        "alcance real do 2D da torre tier " + tier);
                }
            }
        }
        Structure towerRed = match.structure(1, 1, "tower", 1);

        //a partida avanca com o tempo do quadro: depois de alguns segundos a primeira onda existe no mundo
        //the world runs the bodies with the game physics: rules step + unit update per frame
        for(int i = 0; i < 60 * 8; i++) step();
        assertTrue(match.waveNumber >= 1, "primeira onda aos 5 s");
        assertTrue(match.aliveMinions(0) > 0);
        Minion minion = null;
        for(Minion m : match.minions) if(m.alive && m.team == 0){ minion = m; break; }
        assertNotNull(minion);
        Unit minionUnit = bodyOf(minion);
        assertEquals(minion.unit, minionUnit.type.name);
        assertEquals(Team.sharded, minionUnit.team);
        assertEquals(minion.x * MobaMap.tileSize, minionUnit.x, 1.5f);

        //estrutura destruida some do mundo
        match.dealDamage(towerRed, 1_000_000f, match.champion(0, 0));
        assertFalse(towerRed.alive);
        for(int i = 0; i < 10; i++) step();
        assertNotEquals(Blocks.swarmer, world.tile((int)towerRed.x, (int)towerRed.y).block(),
            "torre destruida sai do mundo");

        //unidade morta sai do mundo
        Unit victim = bodyOf(first);
        assertNotNull(victim);
        match.dealDamage(first, 1_000_000f, match.champion(1, 0));
        assertFalse(first.alive);
        for(int i = 0; i < 10; i++) step();
        assertTrue(!victim.isAdded() || victim.dead, "unidade do campeao abatido removida do mundo");

        //monstro T5 abatido vira reforco de rota espelhado no mundo
        Monster monster = match.monsters.get(0);
        String monsterUnit = monster.def.unit;
        match.dealDamage(monster, 1_000_000f, match.champion(0, 1));
        assertFalse(monster.alive);
        assertEquals(1, match.capturedCount(0));
        assertTrue(match.deployReinforcement(0, 1));
        Reinforcement reinf = match.reinforcements.get(0);
        assertEquals(monsterUnit, reinf.unit);
        for(int i = 0; i < 10; i++) step();
        Unit reinfBody = spawned(reinf.unit, Team.sharded);
        assertNotNull(reinfBody, "reforco " + reinf.unit + " espelhado no mundo");
        assertEquals(reinf.x * MobaMap.tileSize, reinfBody.x, 1.5f);

        //parar o runtime limpa o que colocou
        MobaRuntime.stop();
        assertNull(MobaRuntime.match());
        assertEquals(Blocks.air, world.tile((int)coreBlue.x, (int)coreBlue.y).block());
        assertNull(spawned("arkyid", Team.sharded));
        assertNull(spawned("cleroi", Team.derelict));
    }

    @Test
    void runtimeNaoAgeForaDoModoMoba(){
        loadMobaWorld(Gamemode.survival.apply(new Rules()));
        MobaRuntime.install();
        assertFalse(MobaRuntime.active());
        MobaRuntime.begin(1L);
        int units = Groups.unit.size();
        //sem o modo moba o runtime nao age: nem avanca o motor nem mexe nas unidades
        //(o update do mundo nao roda aqui: em regras de sobrevivencia o limite de unidades mataria os corpos)
        for(int i = 0; i < 120; i++) MobaRuntime.update();
        assertEquals(0f, MobaRuntime.match().time, 0.001f, "fora do modo moba o motor nao avanca");
        assertEquals(units, Groups.unit.size());
    }

    @Test
    void runtimeAdotaAPartidaArmadaPeloHud(){
        loadMobaWorld(Gamemode.moba.apply(new Rules()));
        MobaRuntime.install();
        assertTrue(MobaRuntime.active());

        //the HUD arms the session match (with the player's champion) before loading the sector
        MobaMatch armed = MobaMode.newMatch(7L);
        armed.champion(0, 2).human = true;
        MobaRuntime.expect(armed, null);
        Events.fire(Trigger.newGame);

        assertSame(armed, MobaRuntime.match(), "o setor abre na partida armada, nao numa nova");
        assertNull(MobaRuntime.room());
        assertTrue(armed.champion(0, 2).human);
        assertNotNull(spawned("vela", Team.sharded), "campeao do jogador espelhado no mundo");
        assertTrue(spawned("vela", Team.sharded).team == Team.sharded);
    }

    @Test
    void cascoEncaraADirecaoDoMovimentoENaoADirecaoParada(){
        //andando, o casco encara para onde a unidade anda (oeste, sul, diagonal de formacao),
        //nao a tangente da rota nem o nucleo inimigo: e isso que evita andar de lado
        assertEquals(180f, MobaRuntime.hullFacing(true, -1f, 0f, 45f), 0.001f);
        assertEquals(270f, MobaRuntime.hullFacing(true, 0f, -1f, 45f), 0.001f); //sul, em [0, 360)
        assertEquals(135f, MobaRuntime.hullFacing(true, -1f, 1f, 0f), 0.001f);
        //parado (atirando ou esperando), vale a direcao parada: alvo, rota ou nucleo
        assertEquals(45f, MobaRuntime.hullFacing(false, -1f, 0f, 45f), 0.001f);
        assertEquals(45f, MobaRuntime.hullFacing(true, 0f, 0f, 45f), 0.001f);
    }

    @Test
    void campeaoDoJogadorViraParaOndeAnda(){
        loadMobaWorld(Gamemode.moba.apply(new Rules()));
        MobaRuntime.install();
        Time.setDeltaProvider(() -> 1f);
        MobaMatch match = MobaRuntime.begin(42L);

        //campeao do jogador no meio da selva, mandado andar para oeste (de volta para a base):
        //o casco tem que virar para oeste, nao ficar encarando o nucleo inimigo a nordeste
        Champion player = match.champion(0, 2);
        player.human = true;
        player.x = 60f;
        player.y = 180f;
        assertTrue(MobaControl.submit(match, player, MobaCommand.move(-1f, 0f)));
        for(int i = 0; i < 60 * 3; i++) step();

        assertTrue(player.x < 55f, "o campeao andou para oeste: " + player.x);
        Unit body = bodyOf(player);
        assertNotNull(body);
        assertTrue(Angles.angleDist(body.rotation, 180f) < 25f,
            "casco virado para oeste, nao para o nucleo: " + body.rotation);

        //parado, o campeao mantem a ultima direcao que andou em vez de virar de volta
        //para o nucleo inimigo (o lado especifico para onde ele sempre virava)
        assertTrue(MobaControl.submit(match, player, MobaCommand.move(0f, 0f)));
        for(int i = 0; i < 60 * 3; i++) step();
        assertTrue(Angles.angleDist(body.rotation, 180f) < 25f,
            "parado continua virado para oeste: " + body.rotation);
    }

    @Test
    void controlesDoHudFuncionamSemAlvoSelecionado(){
        MobaMatch match = MobaMode.newMatch(42L);
        match.botsEnabled = false;
        Champion player = match.champion(0, 2);
        Champion enemy = match.champion(1, 2);
        player.human = true;
        player.x = 144f;
        player.y = 144f;
        enemy.x = 144f + player.range * 0.5f;
        enemy.y = 144f;
        enemy.hp = enemy.maxHp;

        //ataque basico sem alvo tocado: mira no inimigo mais proximo no alcance
        assertTrue(MobaControl.submit(match, player, MobaCommand.use(MobaCommand.Action.attack, 0, 0)),
            "ataque com auto-alvo");
        assertTrue(player.cooldown > 0f && player.aiming, "atirou no inimigo proximo");

        //aprender a skill e conjurar o Q tambem sem alvo selecionado
        player.skillPoints = 1;
        assertTrue(MobaControl.submit(match, player, MobaCommand.use(MobaCommand.Action.learn, 0, 0)));
        assertEquals(1, player.abilityRank[0]);
        float enemyHp = enemy.hp;
        assertTrue(MobaControl.submit(match, player, MobaCommand.use(MobaCommand.Action.cast, 0, 0)),
            "Q com auto-alvo");
        assertTrue(enemy.hp < enemyHp, "Q acertou o inimigo proximo");

        //regen cura ao longo do tempo e entra em recarga (inimigo longe, senao ele mata o jogador parado)
        enemy.x = 250f;
        enemy.y = 250f;
        player.x = 60f;
        player.y = 180f;
        player.hp = player.maxHp * 0.5f;
        assertTrue(MobaControl.submit(match, player, MobaCommand.use(MobaCommand.Action.regen, 0, 0)));
        assertTrue(player.regenCd > 0f);
        float hpBefore = player.hp;
        for(int i = 0; i < 30 * 5; i++) match.update(MobaMatch.stepSeconds);
        assertTrue(player.hp > hpBefore, "regen curou: " + hpBefore + " -> " + player.hp);
        assertFalse(MobaControl.submit(match, player, MobaCommand.use(MobaCommand.Action.regen, 0, 0)),
            "regen em recarga nao repete");

        //spell avanca na direcao pedida e entra em recarga
        player.x = 60f;
        player.y = 180f;
        assertTrue(MobaControl.submit(match, player, MobaCommand.spell(1f, 0f)));
        assertTrue(player.x > 62f, "avancou para leste: " + player.x);
        assertTrue(player.spellCd > 0f);
        assertFalse(MobaControl.submit(match, player, MobaCommand.spell(1f, 0f)), "spell em recarga");

        //recall canaliza, dano interrompe, canal completo volta a fonte
        assertTrue(MobaControl.submit(match, player, MobaCommand.use(MobaCommand.Action.recall, 0, 0)));
        assertTrue(player.recallTime > 0f);
        match.dealDamage(player, 10f, enemy);
        assertEquals(0f, player.recallTime, 0.001f, "dano interrompe o recall");
        assertTrue(MobaControl.submit(match, player, MobaCommand.use(MobaCommand.Action.recall, 0, 0)));
        for(int i = 0; i < 30 * 6 && !match.atFountain(player); i++) match.update(MobaMatch.stepSeconds);
        assertTrue(match.atFountain(player), "recall levou de volta a fonte");
    }


    @Test
    void fidelidadeTotalUsaFichaRealArmaduraFlatESalvasDasTorres(){
        MobaMatch match = MobaMode.newMatch(42L);
        match.botsEnabled = false;

        //campeoes com vida, armadura, alcance e armas reais do 2D, nao valores por papel
        Champion vanquish = match.champion(0, 0);
        Champion arkyid = match.champion(0, 1);
        Champion vela = match.champion(0, 2);
        Champion scepter = match.champion(0, 3);
        Champion tecta = match.champion(0, 4);
        assertEquals(11000f, vanquish.maxHp, 0.001f);
        assertEquals(20f, vanquish.armor, 0.001f);
        assertEquals(128f / 8f, vanquish.range, 0.001f);
        assertEquals(5, vanquish.weapons.length, "canhao principal mais quatro mounts secundarios");
        assertEquals(8000f, arkyid.maxHp, 0.001f);
        assertEquals(14f, arkyid.armor, 0.001f);
        assertEquals(140f / 8f, arkyid.range, 0.001f);
        assertEquals(55f / 8f, arkyid.engageRange, 0.001f, "aproxima ate o alcance do sap");
        assertEquals(8, arkyid.weapons.length, "tres pares de sap mais o par de artilharia");
        assertEquals(8200f, vela.maxHp, 0.001f);
        assertEquals(16f, vela.armor, 0.001f);
        assertEquals(180f / 8f, vela.range, 0.001f);
        assertEquals(3, vela.weapons.length, "laser continuo mais dois feixes de reparo");
        assertEquals(9000f, scepter.maxHp, 0.001f);
        assertEquals(20f, scepter.armor, 0.001f);
        assertEquals(216f / 8f, scepter.range, 0.001f);
        assertEquals(6, scepter.weapons.length, "arma principal espelhada mais quatro mounts secundarios");
        assertEquals(6500f, tecta.maxHp, 0.001f);
        assertEquals(5f, tecta.armor, 0.001f);
        assertEquals(231f / 8f, tecta.range, 0.001f);
        assertEquals(2, tecta.weapons.length);

        //torres com ficha e salva reais: swarmer 4 misseis, salvo 4 tiros, spectre rapido e perfurante
        Structure swarmer = match.structure(1, 1, "tower", 1);
        Structure salvo = match.structure(1, 1, "tower", 2);
        Structure spectre = match.structure(1, 1, "tower", 3);
        assertEquals(1200f, swarmer.maxHp, 0.001f);
        assertEquals(240f / 8f, swarmer.range, 0.001f);
        assertEquals(4, swarmer.weapons[0].shots);
        assertEquals(60f * 4f / 7f / 60f, swarmer.weapons[0].reload, 0.001f);
        assertEquals(45f, swarmer.weapons[0].bullet.splash, 0.001f);
        assertEquals(960f, salvo.maxHp, 0.001f);
        assertEquals(190f / 8f, salvo.range, 0.001f);
        assertEquals(4, salvo.weapons[0].shots);
        assertEquals(29f / 60f, salvo.weapons[0].reload, 0.001f);
        assertEquals(2560f, spectre.maxHp, 0.001f);
        assertEquals(260f / 8f, spectre.range, 0.001f);
        assertEquals(7f / 60f, spectre.weapons[0].reload, 0.001f);
        assertEquals(2, spectre.weapons[0].bullet.pierceCap);
        assertEquals(500f, match.structure(1, 1, "inhibitor", 0).maxHp, 0.001f);
        assertEquals(6000f, match.core(1).maxHp, 0.001f);

        //armadura flat real: max(dano x 0,1, dano - armadura)
        Champion enemyTecta = match.champion(1, 4);
        enemyTecta.hp = enemyTecta.maxHp;
        enemyTecta.shield = 0f;
        enemyTecta.fieldShield = 0f;
        assertEquals(95f, match.dealDamage(enemyTecta, 100f, vela), 0.001f);
        assertEquals(enemyTecta.maxHp - 95f, enemyTecta.hp, 0.001f);
        assertEquals(0.4f, match.dealDamage(enemyTecta, 4f, vela), 0.001f,
            "dano menor que a armadura ainda passa 10%");

        //crawler se suicida com a explosao real em vez de atacar corpo a corpo
        MobaStats.Unit crawler = MobaStats.unit("crawler");
        assertNotNull(crawler);
        assertEquals(MobaStats.Kind.suicide, crawler.weapons[0].kind);
        assertEquals(80f, crawler.weapons[0].bullet.splash, 0.001f);
        assertEquals(44f / 8f, crawler.weapons[0].bullet.splashRadius, 0.001f);

        //a torre externa dispara salvas de misseis com som e impacto enfileirados para o runtime
        vela.human = true;
        vela.x = swarmer.x - 20f;
        vela.y = swarmer.y;
        vela.hp = vela.maxHp;
        int shotsBefore = match.shotsFired;
        for(int i = 0; i < 60; i++) match.update(MobaMatch.stepSeconds);
        assertTrue(match.shotsFired - shotsBefore >= 8,
            "duas salvas do swarmer em dois segundos: " + (match.shotsFired - shotsBefore));
        int missileSounds = 0, hitEvents = 0;
        for(MobaMatch.FxEvent event : match.fxEvents){
            if(event.type == MobaMatch.FxEvent.shoot && "shootMissile".equals(event.sound)) missileSounds++;
            if(event.type == MobaMatch.FxEvent.hit) hitEvents++;
        }
        assertTrue(missileSounds >= 8, "som real do swarmer enfileirado: " + missileSounds);
        assertTrue(hitEvents >= 1, "impacto enfileirado para efeito e som");
        assertTrue(vela.hp < vela.maxHp, "misseis com trajetoria acertaram o campeao");
        assertTrue(vela.hasStatus(MobaStats.Status.blasted), "splash do blast compound aplicou blasted");
    }

    @Test
    void ondasUsamFichaRealPorVariante(){
        MobaMatch match = MobaMode.newMatch(42L);
        match.botsEnabled = false;
        for(int i = 0; i < 30 * 9; i++) match.update(MobaMatch.stepSeconds);

        //dagger nao e crawler e stell nao e nova: cada variante sai com a propria ficha
        assertTrue(hasMinion(match, "dagger", 150f), "dagger com 150 de vida");
        assertTrue(hasMinion(match, "crawler", 150f), "crawler com 150 de vida");
        assertTrue(hasMinion(match, "stell", 850f), "stell com 850 de vida");
        assertTrue(hasMinion(match, "nova", 200f), "nova com 200 de vida");
    }

    private static boolean hasMinion(MobaMatch match, String unit, float maxHp){
        for(Minion minion : match.minions){
            if(minion.alive && unit.equals(minion.unit)
                && minion.stats.health == maxHp && Math.abs(minion.maxHp - maxHp * minion.damageMult) < 0.01f) return true;
        }
        return false;
    }

    private static void step(){
        MobaRuntime.update();
        Groups.unit.update();
    }

    private static Unit spawned(String unitName, Team team){
        UnitType type = content.unit(unitName);
        if(type == null) return null;
        for(Unit u : Groups.unit){
            if(u.type == type && u.team == team) return u;
        }
        return null;
    }

    private static Unit bodyOf(Entity e){
        UnitType type = content.unit(e.unit);
        Unit best = null;
        float bestD = Float.MAX_VALUE;
        for(Unit u : Groups.unit){
            if(u.type != type) continue;
            float d = Math.abs(u.x - e.x * MobaMap.tileSize) + Math.abs(u.y - e.y * MobaMap.tileSize);
            if(d < bestD){
                bestD = d;
                best = u;
            }
        }
        return best;
    }
}
