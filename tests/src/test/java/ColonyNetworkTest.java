import arc.*;
import orbital.content.*;
import orbital.game.*;
import orbital.type.*;
import org.junit.jupiter.api.*;
import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class ColonyNetworkTest{
    @BeforeAll static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test void lunarLandingsHaveACoreAndLocalCommandSite(){
        var oldRules = state.rules;
        try{
            for(int id = 0; id < 2; id++){
                Sector sector = Planets.lumen.sectors.get(id);
                state.rules = new Rules();
                state.rules.sector = sector;
                int size = sector.planet.generator.getSectorSize(sector);
                world.loadGenerator(size, size, tiles -> sector.planet.generator.generate(tiles, sector, new orbital.world.WorldParams()));
                assertNotNull(world.tile(size / 2, size / 2).build);
                var site = world.tile(size / 2 + 8, size / 2);
                assertEquals(id == 0, Blocks.colonyCommand.canPlaceOn(site, state.rules.defaultTeam, 0));
                assertFalse(Blocks.orbitalCommand.canPlaceOn(site, state.rules.defaultTeam, 0));
            }
        }finally{
            state.rules = oldRules;
        }
    }

    @Test void transportSurvivesReloadAndWaitsForSpace(){
        if(Core.assets == null) Core.assets = new arc.assets.AssetManager();
        Saves saves = new Saves();
        Sector a = Planets.lumen.sectors.get(0), b = Planets.lumen.sectors.get(1);
        var oldRules = state.rules;
        boolean known = Planets.lumen.unlocked();
        var oldA = a.info;
        var oldB = b.info;
        var saveA = a.save;
        var saveB = b.save;
        try{
            Planets.lumen.unlock();
            assertTrue(LunarContent.open(b));
            assertFalse(LunarContent.open(Planets.lumen.sectors.get(2)));
            state.rules = new Rules();
            state.rules.sector = a;
            a.save = saves.new SaveSlot(saveDirectory.child("lunar-a.msav"));
            b.save = saves.new SaveSlot(saveDirectory.child("lunar-b.msav"));
            a.info = new SectorInfo();
            b.info = new SectorInfo();
            a.info.colonyHub = true;
            a.info.storageCapacity = b.info.storageCapacity = 1000;
            a.info.items.add(Items.copper, 600);
            assertTrue(FreightNetwork.send(a, b, Items.copper, 550, 200));
            assertFalse(FreightNetwork.send(a, b, Items.copper, 1, 0));
            a.loadInfo();
            assertEquals(400, a.info.freight.amount);
            assertEquals(200, a.info.items.get(Items.copper));
            b.info.items.add(Items.copper, 800);
            a.info.freight.arrival = 1;
            a.saveInfo();
            FreightNetwork.deliver(a, 2);
            assertNotNull(a.info.freight);
            b.info.items.set(Items.copper, 0);
            FreightNetwork.deliver(a, 2);
            a.loadInfo();
            b.loadInfo();
            FreightNetwork.deliver(a, 2);
            assertNull(a.info.freight);
            assertEquals(400, b.info.items.get(Items.copper));
        }finally{
            a.info = oldA;
            b.info = oldB;
            a.save = saveA;
            b.save = saveB;
            a.saveInfo();
            b.saveInfo();
            state.rules = oldRules;
            if(!known) Planets.lumen.clearUnlock();
        }
    }
}
