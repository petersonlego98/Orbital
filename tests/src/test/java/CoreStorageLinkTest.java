import arc.util.io.*;
import orbital.content.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.io.*;
import orbital.world.*;
import orbital.world.blocks.liquid.LiquidRouter.*;
import orbital.world.blocks.storage.CoreBlock.*;
import orbital.world.blocks.storage.StorageBlock.*;
import org.junit.jupiter.api.*;

import java.io.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Containers, vaults and liquid tanks placed next to a core join its storage: capacity, sharing, removal and saves. */
public class CoreStorageLinkTest{
    static final float eps = 0.5f;

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach
    void map(){
        logic.reset();
        world.resize(48, 48);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
    }

    @Test
    void containersAddItemCapacityIncludingLevels(){
        CoreBuild core = (CoreBuild)place(Blocks.coreShard, 10, 10);
        assertEquals(4000, core.storageCapacity);

        StorageBuild container = (StorageBuild)place(Blocks.container, 12, 10);
        assertSame(core, container.linkedCore);
        assertSame(core.items, container.items);
        assertEquals(4000 + 300, core.storageCapacity);

        //building levels raise the shared capacity, and what the core accepts matches what it keeps
        container.setLevel(100);
        int containerCap = Math.round(300 * BuildingLevels.capacityMultiplier(100));
        assertEquals(4000 + containerCap, core.storageCapacity);
        core.setLevel(50);
        int coreCap = Math.round(4000 * BuildingLevels.capacityMultiplier(50));
        assertEquals(coreCap + containerCap, core.storageCapacity);
        //without incineration, what the core accepts matches what it keeps (the level used to be applied twice)
        boolean incinerates = state.rules.coreIncinerates;
        state.rules.coreIncinerates = false;
        assertEquals(core.storageCapacity, core.getMaximumAccepted(Items.copper));
        assertEquals(core.storageCapacity, container.getMaximumAccepted(Items.copper));
        state.rules.coreIncinerates = incinerates;

        core.items.add(Items.copper, core.storageCapacity);
        world.tile(12, 10).remove();
        assertEquals(coreCap, core.storageCapacity);
        assertEquals(coreCap, core.items.get(Items.copper), "items are capped when a storage leaves");
    }

    @Test
    void tankRaisesLiquidCapacityAndSharesLiquids(){
        CoreBuild core = (CoreBuild)place(Blocks.coreShard, 10, 10);
        assertNotNull(core.liquids, "cores store liquids");
        assertEquals(1000f, core.liquidStorageCapacity, eps);

        LiquidRouterBuild tank = (LiquidRouterBuild)place(Blocks.liquidTank, 7, 10);
        assertSame(core, tank.linkedCore);
        assertSame(core.liquids, tank.liquids);
        assertEquals(1000f + 1800f, core.liquidStorageCapacity, eps);
        assertEquals(core.liquidStorageCapacity, tank.liquidCapacity(), eps);

        //a conduit pointing into the tank fills the core
        Building conduit = place(Blocks.conduit, 5, 10);
        conduit.liquids.add(Liquids.water, 10f);
        conduit.moveLiquidForward(false, Liquids.water);
        assertTrue(core.liquids.get(Liquids.water) > 0f, "liquid sent into the tank must reach the core");

        //the tank's level is part of the shared capacity
        tank.setLevel(100);
        assertEquals(1000f + 1800f * BuildingLevels.capacityMultiplier(100), core.liquidStorageCapacity, eps);
    }

    @Test
    void consumersDrawFromALinkedTank(){
        CoreBuild core = (CoreBuild)place(Blocks.coreShard, 10, 10);
        LiquidRouterBuild tank = (LiquidRouterBuild)place(Blocks.liquidTank, 7, 10);
        Building router = place(Blocks.liquidRouter, 7, 12);
        assertNull(((LiquidRouterBuild)router).linkedCore, "plain liquid routers do not join the core");

        core.handleLiquid(null, Liquids.water, 500f);
        float before = core.liquids.get(Liquids.water) + router.liquids.get(Liquids.water);
        for(int i = 0; i < 10; i++) tank.updateTile();

        assertTrue(router.liquids.get(Liquids.water) > 50f, "neighbours are filled from the core's liquid, not only up to its fill ratio");
        assertEquals(before, core.liquids.get(Liquids.water) + router.liquids.get(Liquids.water), 0.01f, "liquid is moved, not created");
    }

    @Test
    void removingATankLowersCapacityAndClamps(){
        CoreBuild core = (CoreBuild)place(Blocks.coreShard, 10, 10);
        place(Blocks.liquidTank, 7, 10);
        core.handleLiquid(null, Liquids.water, 2500f);
        assertEquals(2500f, core.liquids.get(Liquids.water), eps);

        world.tile(7, 10).remove();
        assertEquals(1000f, core.liquidStorageCapacity, eps);
        assertEquals(1000f, core.liquids.get(Liquids.water), eps);
        assertFalse(core.acceptLiquid(null, Liquids.water), "a full core refuses more liquid");
    }

    @Test
    void multipleStoragesShareOneModule(){
        CoreBuild core = (CoreBuild)place(Blocks.coreShard, 10, 10);
        LiquidRouterBuild tank = (LiquidRouterBuild)place(Blocks.liquidTank, 7, 10);
        LiquidRouterBuild container = (LiquidRouterBuild)place(Blocks.liquidContainer, 12, 10);
        LiquidRouterBuild reinforced = (LiquidRouterBuild)place(Blocks.reinforcedLiquidContainer, 10, 12);
        place(Blocks.vault, 10, 7);

        assertSame(core.liquids, tank.liquids);
        assertSame(core.liquids, container.liquids);
        assertNull(reinforced.linkedCore, "reinforced liquid storage does not increase core capacity");
        assertEquals(1000f + 1800f + 700f, core.liquidStorageCapacity, eps);
        assertEquals(4000 + 1000, core.storageCapacity);

        tank.handleLiquid(null, Liquids.oil, 100f);
        container.handleLiquid(null, Liquids.water, 50f);
        assertEquals(100f, core.liquids.get(Liquids.oil), eps);
        assertEquals(50f, core.liquids.get(Liquids.water), eps);
    }

    @Test
    void chainedContainersAddItemCapacityWithoutEachTouchingTheCore(){
        CoreBuild core = (CoreBuild)place(Blocks.coreShard, 10, 10);
        StorageBuild first = (StorageBuild)place(Blocks.container, 12, 10);
        StorageBuild second = (StorageBuild)place(Blocks.container, 14, 10);
        StorageBuild third = (StorageBuild)place(Blocks.vault, 17, 10);
        assertSame(core, first.linkedCore);
        assertSame(core, second.linkedCore, "a container next to another container joins the core chain");
        assertSame(core, third.linkedCore, "a vault next to the chain joins too");
        assertSame(core.items, third.items);
        assertEquals(4000 + 300 + 300 + 1000, core.storageCapacity);

        //removing the middle copy detaches the rest of the chain and lowers the capacity
        world.tile(12, 10).remove();
        core.onProximityUpdate();
        assertNull(second.linkedCore);
        assertNull(third.linkedCore);
        assertEquals(4000, core.storageCapacity);
    }

    @Test
    void chainedTanksAddLiquidCapacityWithoutEachTouchingTheCore(){
        CoreBuild core = (CoreBuild)place(Blocks.coreShard, 10, 10);
        LiquidRouterBuild tank = (LiquidRouterBuild)place(Blocks.liquidTank, 7, 10);
        LiquidRouterBuild container = (LiquidRouterBuild)place(Blocks.liquidContainer, 4, 10);
        assertSame(core, tank.linkedCore);
        assertSame(core, container.linkedCore, "a tank next to another tank joins the core chain");
        assertSame(core.liquids, container.liquids);
        assertEquals(1000f + 1800f + 700f, core.liquidStorageCapacity, eps);

        world.tile(7, 10).remove();
        core.onProximityUpdate();
        assertNull(container.linkedCore);
        assertEquals(1000f, core.liquidStorageCapacity, eps);
    }

    @Test
    void contentsOfAnUnlinkedTankMergeOnce(){
        LiquidRouterBuild tank = (LiquidRouterBuild)place(Blocks.liquidTank, 7, 10);
        tank.liquids.add(Liquids.water, 300f);

        CoreBuild core = (CoreBuild)place(Blocks.coreShard, 10, 10);
        assertSame(core, tank.linkedCore);
        assertEquals(300f, core.liquids.get(Liquids.water), eps);

        //further proximity updates must not merge again
        core.onProximityUpdate();
        tank.onProximityUpdate();
        assertEquals(300f, core.liquids.get(Liquids.water), eps);
    }

    @Test
    void oldSaveTankContentsAreKeptAndNewSaveCopiesAreNot() throws IOException{
        //revision 0 predates liquid linking: what the tank held is its own and is merged
        LiquidRouterBuild old = (LiquidRouterBuild)place(Blocks.liquidTank, 7, 10);
        old.liquids.add(Liquids.water, 400f);
        old.read(emptyReads(), (byte)0);
        assertTrue(old.mergeOnLink);

        //revision 1 written while linked: the liquids are a copy of the core's and are dropped on link
        LiquidRouterBuild copy = (LiquidRouterBuild)place(Blocks.liquidTank, 13, 10);
        copy.liquids.add(Liquids.water, 900f);
        copy.read(new Reads(new DataInputStream(new ByteArrayInputStream(new byte[]{1}))), (byte)1);
        assertFalse(copy.mergeOnLink);

        CoreBuild core = (CoreBuild)place(Blocks.coreShard, 10, 10);
        assertSame(core, old.linkedCore);
        assertSame(core, copy.linkedCore);
        assertEquals(400f, core.liquids.get(Liquids.water), eps);
    }

    @Test
    void liquidsSurviveSaveLoadWithoutDuplication(){
        CoreBuild core = (CoreBuild)place(Blocks.coreShard, 10, 10);
        place(Blocks.liquidTank, 7, 10);
        place(Blocks.liquidContainer, 12, 10);
        core.handleLiquid(null, Liquids.water, 2000f);
        core.handleLiquid(null, Liquids.oil, 300f);

        for(int cycle = 0; cycle < 3; cycle++){
            SaveIO.write(saveDirectory.child("core-liquids.msav"));
            logic.reset();
            SaveIO.load(saveDirectory.child("core-liquids.msav"));

            CoreBuild loaded = Team.sharded.core();
            assertNotNull(loaded);
            assertEquals(1000f + 1800f + 700f, loaded.liquidStorageCapacity, eps, "cycle " + cycle);
            assertEquals(2000f, loaded.liquids.get(Liquids.water), eps, "water must not be lost or doubled, cycle " + cycle);
            assertEquals(300f, loaded.liquids.get(Liquids.oil), eps, "cycle " + cycle);
            assertSame(loaded.liquids, world.build(7, 10).liquids);
            assertSame(loaded.liquids, world.build(12, 10).liquids);
        }
    }

    @Test
    void coreUpgradeKeepsLiquidsAndRelinksTanks(){
        CoreBuild core = (CoreBuild)place(Blocks.coreShard, 10, 10);
        LiquidRouterBuild tank = (LiquidRouterBuild)place(Blocks.liquidTank, 7, 10);
        core.handleLiquid(null, Liquids.water, 2000f);
        state.rules.infiniteResources = true;

        Tile tile = world.tile(10, 10);
        Blocks.coreFoundation.beforePlaceBegan(tile, Blocks.coreShard);
        Blocks.coreFoundation.placeBegan(tile, Blocks.coreShard, null);

        CoreBuild upgraded = (CoreBuild)tile.build;
        assertSame(Blocks.coreFoundation, upgraded.block);
        assertSame(upgraded, tank.linkedCore);
        assertSame(upgraded.liquids, tank.liquids);
        assertEquals(2500f + 1800f, upgraded.liquidStorageCapacity, eps);
        assertEquals(2000f, upgraded.liquids.get(Liquids.water), eps);
        state.rules.infiniteResources = false;
    }

    @Test
    void removingOneOfSeveralCoresDoesNotDuplicateLiquid(){
        CoreBuild first = (CoreBuild)place(Blocks.coreShard, 10, 10);
        CoreBuild second = (CoreBuild)place(Blocks.coreShard, 30, 30);
        LiquidRouterBuild tank = (LiquidRouterBuild)place(Blocks.liquidTank, 7, 10);
        assertSame(first.liquids, second.liquids, "cores of a team share their liquids");
        assertEquals(1000f + 1000f + 1800f, second.liquidStorageCapacity, eps);

        first.handleLiquid(null, Liquids.water, 3000f);
        world.tile(10, 10).remove();

        assertNull(tank.linkedCore);
        assertNotSame(second.liquids, tank.liquids);
        assertEquals(1000f, second.liquidStorageCapacity, eps);
        float total = second.liquids.get(Liquids.water) + tank.liquids.get(Liquids.water);
        assertTrue(total <= 3000f + eps, "liquid must not be duplicated, total " + total);
        assertTrue(tank.liquids.get(Liquids.water) <= 1800f + eps);

        //rebuilding a core next to it merges the tank's share back
        float tankShare = tank.liquids.get(Liquids.water);
        float before = second.liquids.get(Liquids.water);
        place(Blocks.coreShard, 10, 10);
        assertSame(second.liquids, tank.liquids);
        assertEquals(Math.min(before + tankShare, second.liquidStorageCapacity), second.liquids.get(Liquids.water), eps);
    }

    @Test
    void destroyedTankOnlyLosesItsShare(){
        CoreBuild core = (CoreBuild)place(Blocks.coreShard, 10, 10);
        LiquidRouterBuild tank = (LiquidRouterBuild)place(Blocks.liquidTank, 7, 10);
        core.handleLiquid(null, Liquids.water, 2800f);

        tank.kill();
        assertEquals(1000f, core.liquidStorageCapacity, eps);
        assertTrue(core.liquids.get(Liquids.water) <= 1000f + eps);
        assertTrue(core.liquids.get(Liquids.water) > 0f);
    }

    private static Reads emptyReads(){
        return new Reads(new DataInputStream(new ByteArrayInputStream(new byte[0])));
    }

    private static Building place(Block block, int x, int y){
        Tile tile = world.tile(x, y);
        tile.setBlock(block, Team.sharded);
        return tile.build;
    }
}
