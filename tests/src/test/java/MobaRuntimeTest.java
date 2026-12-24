import arc.Core;
import arc.util.Time;
import orbital.content.Blocks;
import orbital.core.GameState.*;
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

        //estruturas viram blocos de parede com a cor do time
        Structure coreBlue = match.core(0);
        orbital.world.Tile coreTile = world.tile((int)coreBlue.x, (int)coreBlue.y);
        assertEquals(Blocks.phaseWall, coreTile.block());
        assertEquals(Team.sharded, coreTile.team());
        Structure towerRed = match.structure(1, 1, "tower", 1);
        orbital.world.Tile towerTile = world.tile((int)towerRed.x, (int)towerRed.y);
        assertEquals(Blocks.copperWall, towerTile.block());
        assertEquals(Team.crux, towerTile.team());

        //a partida avanca com o tempo do quadro: depois de alguns segundos a primeira onda existe no mundo
        for(int i = 0; i < 60 * 8; i++) MobaRuntime.update();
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
        for(int i = 0; i < 10; i++) MobaRuntime.update();
        assertFalse(world.tile((int)towerRed.x, (int)towerRed.y).block().isStatic() && world.tile((int)towerRed.x, (int)towerRed.y).block() == Blocks.copperWall);

        //unidade morta sai do mundo
        Unit victim = bodyOf(first);
        assertNotNull(victim);
        match.dealDamage(first, 1_000_000f, match.champion(1, 0));
        assertFalse(first.alive);
        for(int i = 0; i < 10; i++) MobaRuntime.update();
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
        for(int i = 0; i < 10; i++) MobaRuntime.update();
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
        for(int i = 0; i < 120; i++) MobaRuntime.update();
        assertEquals(0f, MobaRuntime.match().time, 0.001f, "fora do modo moba o motor nao avanca");
        assertEquals(units, Groups.unit.size());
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
