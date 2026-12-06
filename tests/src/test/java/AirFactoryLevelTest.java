import orbital.content.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.environment.*;
import orbital.world.blocks.units.*;
import orbital.world.meta.*;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** The air factory is the only visible unit factory and grows in size as it levels up. */
class AirFactoryLevelTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void onlyAirFactoryLineIsVisible(){
        for(Block block : content.blocks()){
            if(block == null || block.category != Category.units) continue;
            //only the base air factory is buildable; the grown variants are level-up only
            assertEquals(block.name.equals("air-factory"), block.buildVisibility != BuildVisibility.hidden, block.name);
        }
    }

    @Test
    void levelingGrowsTheFactory(){
        Tiles tiles = new Tiles(20, 20);
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();
        for(Tile tile : tiles) tile.setFloor((Floor)Blocks.stone);
        world.tile(2, 2).setBlock(Blocks.coreShard, Team.sharded, 0);
        Tile spot = world.tile(10, 10);
        spot.setBlock(Blocks.airFactory, Team.sharded, 0);
        world.endMapLoad();

        for(Item item : content.items()) Team.sharded.core().items.add(item, 100000);

        UnitFactory.UnitFactoryBuild build = (UnitFactory.UnitFactoryBuild)spot.build;
        assertEquals(1, build.level);
        assertSame(Blocks.airFactory, build.block);

        //a blocker inside the future 5x5 ring prevents growing, but not the 3x3 level 2
        world.tile(12, 10).setBlock(Blocks.repairPoint, Team.sharded, 0);
        assertTrue(build.canLevelUp());
        build.levelUp();
        assertEquals(2, build.level);
        assertSame(Blocks.airFactory, spot.build.block);
        assertFalse(build.canLevelUp(), "no room to grow into 5x5 while the ring is occupied");

        //free the ring and the factory grows into the 5x5 variant at the same center
        world.tile(12, 10).setBlock(Blocks.air, Team.derelict, 0);
        build = (UnitFactory.UnitFactoryBuild)spot.build;
        assertTrue(build.canLevelUp());
        build.levelUp();
        //growing swaps the building object: re-fetch it before asserting
        assertSame(Blocks.airFactoryL3, spot.build.block);
        build = (UnitFactory.UnitFactoryBuild)spot.build;
        assertEquals(3, build.level);
        assertEquals(5, build.block.size);
        assertSame(spot.build, world.tile(8, 8).build);
        assertSame(spot.build, world.tile(12, 12).build);
    }
}
