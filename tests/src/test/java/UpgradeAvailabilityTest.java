import arc.struct.Seq;
import orbital.content.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.environment.*;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** The HUD upgrade notice lists what the core can actually pay for. */
class UpgradeAvailabilityTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void listsOnlyAffordableUpgrades(){
        Tiles tiles = new Tiles(20, 20);
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();
        for(Tile tile : tiles) tile.setFloor((Floor)Blocks.stone);
        world.tile(2, 2).setBlock(Blocks.coreShard, Team.sharded, 0);
        world.tile(10, 10).setBlock(Blocks.airFactory, Team.sharded, 0);
        world.tile(10, 16).setBlock(Blocks.airFactory, Team.sharded, 0);
        world.endMapLoad();

        //empty core: nothing is affordable
        assertEquals(0, UpgradeAvailability.collect(Team.sharded).size);

        for(Item item : content.items()) Team.sharded.core().items.add(item, 100000);

        Seq<UpgradeAvailability.Option> options = UpgradeAvailability.collect(Team.sharded);
        assertTrue(options.contains(o -> o.name.equals(Blocks.airFactory.localizedName)),
            "the air factory's next level must be listed once its cost is in the core");
        assertEquals(1, options.count(o -> o.name.equals(Blocks.airFactory.localizedName)),
            "several factories of the same block are listed once");
    }

    @Test
    void aBuildingGroupIsListedWhenTheSharedCostCanBePaid(){
        Groups.build.clear();
        Tiles tiles = new Tiles(20, 20);
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();
        for(Tile tile : tiles) tile.setFloor((Floor)Blocks.stone);
        world.tile(2, 2).setBlock(Blocks.coreShard, Team.sharded, 0);
        world.tile(8, 8).setBlock(Blocks.duo, Team.sharded, 0);
        world.tile(10, 8).setBlock(Blocks.duo, Team.sharded, 0);
        world.tile(12, 8).setBlock(Blocks.duo, Team.sharded, 0);
        world.endMapLoad();

        Building core = Team.sharded.core();
        try{
            core.items.clear();
            ItemStack[] unit = BuildingLevels.upgradeCost(Blocks.duo, 2);
            for(ItemStack stack : unit) core.items.add(stack.item, stack.amount - 1);

            //the duo is also a module type; only the placed-building entry matters here
            assertFalse(UpgradeAvailability.collect(Team.sharded).contains(o -> !o.module && o.name.equals(Blocks.duo.localizedName)),
                "just under the shared cost cannot evolve the group");

            //the group pays one shared cost, not one per copy: a single copy's worth lists it
            for(ItemStack stack : unit) core.items.add(stack.item, 1);
            Seq<UpgradeAvailability.Option> options = UpgradeAvailability.collect(Team.sharded);
            assertEquals(1, options.count(o -> !o.module && o.name.equals(Blocks.duo.localizedName)),
                "the whole group is affordable: one entry for the block type");
        }finally{
            //leave no stocked core behind for the other tests of this class
            core.items.clear();
            world.tile(2, 2).remove();
        }
    }
}
