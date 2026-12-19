import orbital.content.Blocks;
import orbital.content.Items;
import orbital.engine.world.OreReserves;
import orbital.io.SaveIO;
import orbital.type.ItemRarity;
import orbital.world.blocks.environment.Floor;
import orbital.world.Tile;
import orbital.world.Tiles;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** New Quatia minerals and their finite deposits. */
class QuatiaResourcesTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void fissileMatterAndDormantCystAreMineable(){
        assertSame(Items.fissileMatter, Blocks.oreFissileMatter.itemDrop);
        assertSame(Items.dormantCyst, Blocks.oreDormantCyst.itemDrop);
        assertFalse(Items.fissileMatter.hidden);
        assertFalse(Items.dormantCyst.hidden);
        assertTrue(Items.universalItems.contains(Items.fissileMatter));
        assertTrue(Items.universalItems.contains(Items.dormantCyst));
        assertSame(ItemRarity.legendary, ItemRarity.of(Blocks.oreFissileMatter));
        assertSame(ItemRarity.legendary, ItemRarity.of(Blocks.oreDormantCyst));
    }

    @Test
    void depositsRunOut(){
        Tiles tiles = new Tiles(16, 16);
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();
        for(Tile tile : tiles) tile.setFloor((Floor)Blocks.stone);
        Tile ore = world.tile(5, 5);
        ore.setOverlay(Blocks.oreCopper);
        world.endMapLoad();

        int reserve = OreReserves.remaining(ore);
        assertEquals(ItemRarity.common.reserve(), reserve);
        assertEquals(10, OreReserves.consume(ore, 10));
        assertEquals(reserve - 10, OreReserves.remaining(ore));

        OreReserves.consume(ore, reserve);
        assertSame(Blocks.air, ore.overlay());
        assertEquals(0, OreReserves.remaining(ore));
        assertEquals(0, OreReserves.consume(ore, 5));
    }

    @Test
    void restoreTopsUpToTheFreshReserve(){
        Tiles tiles = new Tiles(16, 16);
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();
        for(Tile tile : tiles) tile.setFloor((Floor)Blocks.stone);
        Tile ore = world.tile(5, 5);
        ore.setOverlay(Blocks.oreCopper);
        world.endMapLoad();

        int reserve = OreReserves.remaining(ore);
        OreReserves.consume(ore, 10);
        assertEquals(3, OreReserves.restore(ore, 3));
        assertEquals(reserve - 7, OreReserves.remaining(ore));

        //never above the fresh reserve, and dead tiles stay dead
        assertEquals(7, OreReserves.restore(ore, 999));
        assertEquals(reserve, OreReserves.remaining(ore));
        assertEquals(0, OreReserves.restore(ore, 5));
        assertEquals(0, OreReserves.restore(world.tile(6, 6), 5));
    }

    @Test
    void restoreUsesTheDepositsRealLimitInsteadOfRarity(){
        Tiles tiles = new Tiles(16, 16);
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();
        for(Tile tile : tiles) tile.setFloor((Floor)Blocks.stone);
        Tile ore = world.tile(5, 5);
        //Gier-style graded deposit: a small actual reserve, not the common-rarity 400.
        OreReserves.setReserve(ore, Blocks.orePetronioRed, 10, 30);
        world.endMapLoad();

        assertEquals(30, OreReserves.capacity(ore));
        assertEquals(10, OreReserves.remaining(ore));
        assertEquals(20, OreReserves.space(ore));

        OreReserves.consume(ore, 4);
        assertEquals(6, OreReserves.remaining(ore));
        assertEquals(24, OreReserves.space(ore));
        assertEquals(24, OreReserves.restore(ore, 999));
        assertEquals(30, OreReserves.remaining(ore));
        assertEquals(0, OreReserves.restore(ore, 999));

        //A tile whose extraData was seeded directly also has no assumed reserve above it.
        Tile seeded = world.tile(6, 5);
        seeded.setOverlay(Blocks.orePetronioGreen);
        seeded.extraData = 20;
        OreReserves.consume(seeded, 5);
        assertEquals(15, OreReserves.remaining(seeded));
        assertEquals(5, OreReserves.restore(seeded, 999));
        assertEquals(20, OreReserves.remaining(seeded));
    }

    @Test
    void customDepositLimitsSurviveSaveLoad(){
        Tiles tiles = new Tiles(16, 16);
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();
        for(Tile tile : tiles) tile.setFloor((Floor)Blocks.stone);
        Tile ore = world.tile(5, 5);
        OreReserves.setReserve(ore, Blocks.orePetronioRed, 12, 30);
        world.endMapLoad();

        SaveIO.write(saveDirectory.child("ore-limit.msav"));
        logic.reset();
        SaveIO.load(saveDirectory.child("ore-limit.msav"));
        Tile loaded = world.tile(5, 5);
        assertEquals(30, OreReserves.capacity(loaded));
        assertEquals(12, OreReserves.remaining(loaded));
        assertEquals(18, OreReserves.space(loaded));
    }

    @Test
    void remainingSumsOnlyTheRequestedOre(){
        Tiles tiles = new Tiles(16, 16);
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();
        for(Tile tile : tiles) tile.setFloor((Floor)Blocks.stone);
        Tile copperA = world.tile(5, 5), copperB = world.tile(6, 5), scrap = world.tile(7, 5);
        copperA.setOverlay(Blocks.oreCopper);
        copperB.setOverlay(Blocks.oreCopper);
        scrap.setOverlay(Blocks.oreScrap);
        world.endMapLoad();

        var all = new arc.struct.Seq<orbital.world.Tile>(new orbital.world.Tile[]{copperA, copperB, scrap});
        int each = ItemRarity.common.reserve();
        assertEquals(each * 2, OreReserves.remaining(all, Items.copper));
        assertEquals(each, OreReserves.remaining(all, Items.scrap));

        OreReserves.consume(copperA, each);
        assertEquals(each, OreReserves.remaining(all, Items.copper));
    }
}
