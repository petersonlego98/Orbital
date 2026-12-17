import arc.Core;
import arc.Events;
import orbital.content.*;
import orbital.game.*;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.world.*;
import orbital.world.blocks.ConstructBlock.*;
import orbital.world.blocks.environment.Floor;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** The Expedition pad (legacy launch pad) opens Gier by itself and the first one is really free. */
class ExpeditionPadTest{
    static final String padFreeKey = "expedition-pad-free-used";

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    static void flatWorld(int size){
        world.tiles = new Tiles(size, size);
        world.beginMapLoad();
        world.tiles.fill();
        for(Tile tile : world.tiles) tile.setFloor((Floor)Blocks.stone);
        world.endMapLoad();
    }

    @Test
    void buildingTheExpeditionPadAloneOpensGier(){
        var previous = state.rules;
        boolean known = Planets.krios0.unlocked(), gier = Planets.gier.unlocked(), gargantua = Planets.gargantua.unlocked();
        boolean freeUsed = ExpeditionClock.padFreeUsed();
        try{
            state.rules = new Rules();
            Planets.gier.clearUnlock();
            Planets.gargantua.clearUnlock();
            Planets.krios0.clearUnlock();
            Core.settings.put(padFreeKey, false);
            flatWorld(20);
            state.rules.sector = Planets.qatia.sectors.first();
            Team team = state.rules.defaultTeam;

            assertFalse(ExpeditionClock.checkAccess(), "nothing built yet: Gier stays closed");

            Tile pad = world.tile(10, 10);
            pad.setBlock(Blocks.launchPad, team, 0);
            Events.fire(new BlockBuildEndEvent(pad, null, team, false, null));
            assertTrue(Planets.gier.unlocked(), "finishing the Expedition pad must open Gier");
            assertTrue(LaunchPadProgression.visible(Planets.gier));
            assertTrue(ExpeditionClock.checkAccess());
            assertFalse(Planets.krios0.unlocked(), "Krios still belongs to the advanced pad");
            assertFalse(Planets.gargantua.unlocked(), "Gargantua still belongs to the advanced pad");

            //an old save with the pad already standing opens Gier when the sector loads
            Planets.gier.clearUnlock();
            LaunchPadProgression.onSectorLoad();
            assertTrue(Planets.gier.unlocked());

            //menu and planet map: a pad finished in an older version spent the free pad flag
            Planets.gier.clearUnlock();
            pad.setAir();
            Core.settings.put(padFreeKey, true);
            assertTrue(ExpeditionClock.checkAccess());
            assertTrue(Planets.gier.unlocked());
        }finally{
            state.rules = previous;
            Core.settings.put(padFreeKey, freeUsed);
            if(!known) Planets.krios0.clearUnlock();
            if(!gier) Planets.gier.clearUnlock();
            if(!gargantua) Planets.gargantua.clearUnlock();
        }
    }

    @Test
    void theFirstPadIsBuiltWithoutResources(){
        var previous = state.rules;
        boolean freeUsed = ExpeditionClock.padFreeUsed();
        try{
            state.rules = new Rules();
            Core.settings.put(padFreeKey, false);
            flatWorld(40);
            Team team = state.rules.defaultTeam;

            assertTrue(ExpeditionClock.freePad(Blocks.launchPad, team));
            assertFalse(ExpeditionClock.freePad(Blocks.advancedLaunchPad, team), "only the Expedition pad is free");
            assertFalse(ExpeditionClock.freePad(Blocks.launchPad, Team.crux), "only for the player's team");

            world.tile(5, 5).setBlock(Blocks.coreShard, team, 0);
            Building core = world.tile(5, 5).build;
            core.items.clear();
            int stash = GlobalInventory.items().total;

            Build.beginPlace(null, Blocks.launchPad, team, 20, 20, 0, null);
            assertTrue(world.tile(20, 20).build instanceof ConstructBuild, "the free pad must start with an empty core");
            ConstructBuild site = (ConstructBuild)world.tile(20, 20).build;
            Unit builder = UnitTypes.alpha.create(team);
            for(int i = 0; i < 200 && world.tile(20, 20).build instanceof ConstructBuild; i++){
                site.construct(builder, core, 0.05f, null);
            }

            assertSame(Blocks.launchPad, world.tile(20, 20).block(), "the free pad must finish with an empty core");
            assertEquals(0, core.items.total(), "no refund: nothing was charged");
            assertEquals(stash, GlobalInventory.items().total, "the global stash is not charged either");
            assertTrue(ExpeditionClock.padFreeUsed(), "finishing it spends the free pad");
            assertFalse(ExpeditionClock.freePad(Blocks.launchPad, team), "the next pad costs its price");
        }finally{
            state.rules = previous;
            Core.settings.put(padFreeKey, freeUsed);
        }
    }
}
