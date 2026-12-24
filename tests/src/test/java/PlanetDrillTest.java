import orbital.content.Blocks;
import orbital.content.Items;
import orbital.game.Team;
import orbital.gen.*;
import orbital.world.*;
import orbital.world.blocks.production.InterplanetaryDrill;
import orbital.world.blocks.production.PlanetDrill;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Verifies the planetary drill discovers the ores present in the sector. */
class PlanetDrillTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void drillIsRegisteredAndScanningFindsSectorOres(){
        assertNotNull(Blocks.interplanetaryAccelerator, "planet drill must be registered");
        assertTrue(Blocks.interplanetaryAccelerator instanceof InterplanetaryDrill, "the drill keeps the accelerator visuals");
        assertTrue(Blocks.interplanetaryAccelerator.fogRadius > 0, "it must reveal the sector via fog");

        InterplanetaryDrill drillBlock = (InterplanetaryDrill)Blocks.interplanetaryAccelerator;
        //headless tests have no atlas/audio, so only the block contract is checked here
        assertEquals(0.85f, drillBlock.lightningSoundVolume, 0.0001f);
        assertTrue(drillBlock.lightRadius > 0, "it must emit light");

        //a fresh map with a known coal patch
        Tiles tiles = new Tiles(64, 64);
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();
        for(Tile t : tiles) t.setFloor((orbital.world.blocks.environment.Floor)Blocks.stone);
        for(int y = 10; y < 20; y++){
            for(int x = 10; x < 20; x++) tiles.getn(x, y).setFloor((orbital.world.blocks.environment.Floor)Blocks.orePetronio);
        }
        world.endMapLoad();
        orbital.engine.world.SectorResources.invalidate();

        Tile drillTile = world.tile(32, 32);
        drillTile.setBlock(Blocks.interplanetaryAccelerator, Team.sharded);
        Building drill = drillTile.build;
        assertNotNull(drill, "drill building must be created");
        assertTrue(drill instanceof PlanetDrill.PlanetDrillBuild);

        ((PlanetDrill.PlanetDrillBuild)drill).performScan();

        PlanetDrill.PlanetDrillBuild b = (PlanetDrill.PlanetDrillBuild)drill;
        assertTrue(b.scanned, "scan must be marked complete");
        assertTrue(b.foundItems.contains(Items.petronio), "the Petrônio in the sector must be discovered");

        int depositsBefore = 0;
        for(Tile tile : tiles) if(tile.overlay().itemDrop != null) depositsBefore++;
        ((InterplanetaryDrill.InterplanetaryDrillBuild)b).rechargeNearby();
        int depositsAfter = 0;
        for(Tile tile : tiles) if(tile.overlay().itemDrop != null) depositsAfter++;
        assertEquals(depositsBefore + 1, depositsAfter, "one new mineable deposit must be generated per cycle");
        boolean hasMineableReserve = false;
        for(Tile tile : tiles){
            if(tile.overlay().itemDrop != null && orbital.engine.world.OreReserves.remaining(tile) > 0){
                hasMineableReserve = true;
                break;
            }
        }
        assertTrue(hasMineableReserve, "generated deposits must have a mineable reserve");
    }
}
