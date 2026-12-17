import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.entities.abilities.*;
import orbital.entities.units.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.ui.dialogs.TurretLoadoutDialog;
import orbital.world.*;
import orbital.world.blocks.environment.*;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Storage modules: container and vault (cargo bay), liquid container and liquid tank (liquid
 * bay). Any unit carries one of each, the cargo bay raises the real item capacity, and the
 * liquid bay pumps from allied liquid blocks, feeds the hull pool and unloads into consumers.
 */
class StorageModuleTest{
    static final Team team = Team.sharded;

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @AfterEach
    void restore(){
        Time.setDeltaProvider(() -> 1f);
    }

    @Test
    void storageBlocksAreTheirOwnCategories(){
        assertEquals(SupportModuleCategory.cargo, SupportModuleCategory.of(Blocks.container));
        assertEquals(SupportModuleCategory.cargo, SupportModuleCategory.of(Blocks.vault));
        assertEquals(SupportModuleCategory.tank, SupportModuleCategory.of(Blocks.liquidContainer));
        assertEquals(SupportModuleCategory.tank, SupportModuleCategory.of(Blocks.liquidTank));
        assertTrue(SupportModuleCategory.cargo.internal());
        //the blocks stay buildable: the module is a copy carried in the hull
        assertFalse(Blocks.container.isHidden());
        assertFalse(Blocks.liquidTank.isHidden());
    }

    @Test
    void everyUnitCarriesOneCargoAndOneLiquidBay(){
        for(UnitType type : content.units()){
            if(type.internal) continue;
            Unit unit = type.create(team);
            assertNotNull(unit.mountSupport(Blocks.container), type.name + " must take a cargo bay");
            assertNotNull(unit.mountSupport(Blocks.liquidTank), type.name + " must take a liquid bay");
            assertNull(unit.mountSupport(Blocks.vault), type.name + ": one cargo bay per hull");
            assertNull(unit.mountSupport(Blocks.liquidContainer), type.name + ": one liquid bay per hull");
            assertTrue(TurretLoadoutDialog.supportCatalogEligible(Blocks.vault, type), type.name + " lists the vault");
        }
    }

    @Test
    void baysDoNotBlockDorsalModules(){
        Unit unit = UnitTypes.quad.create(team);
        assertNotNull(unit.mountSupport(Blocks.vault));
        assertNotNull(unit.mountSupport(Blocks.liquidTank));
        //every anchor category stays installable with both bays inside the hull
        assertNotNull(unit.mountSupport(Blocks.forceProjector));
        assertNotNull(unit.mountSupport(Blocks.mender));
    }

    @Test
    void cargoBayRaisesItemCapacityAndClampsOnRemoval(){
        Unit unit = UnitTypes.mono.create(team);
        int base = unit.itemCapacity();
        assertEquals(UnitTypes.mono.itemCapacity, base);

        SupportMount bay = unit.mountSupport(Blocks.container);
        assertNotNull(bay);
        int bonus = StorageModuleAbility.itemBonus(Blocks.container, ModuleLevels.level(Blocks.container.name));
        assertTrue(bonus > 0);
        assertEquals(base + bonus, unit.itemCapacity(), "mining, pickup and deposit all read itemCapacity()");
        assertEquals(base + bonus, unit.maxAccepted(Items.copper));

        unit.addItem(Items.copper, base + bonus);
        assertEquals(base + bonus, unit.stack().amount);
        //switching the bay off never drops the cargo
        bay.setActive(unit, false);
        assertEquals(base + bonus, unit.itemCapacity());

        assertTrue(unit.removeSupportMount(bay));
        assertEquals(base, unit.itemCapacity());
        assertEquals(base, unit.stack().amount, "the stack is clamped to the smaller hold, never kept over it");

        SupportMount vault = unit.mountSupport(Blocks.vault);
        assertNotNull(vault);
        assertTrue(unit.itemCapacity() > base + bonus, "the vault holds more than the container");
    }

    @Test
    void gainsScaleWithModuleLevel(){
        assertTrue(StorageModuleAbility.itemBonus(Blocks.vault, 5) > StorageModuleAbility.itemBonus(Blocks.vault, 1));
        assertTrue(StorageModuleAbility.liquidCapacity(Blocks.liquidTank, 10) > StorageModuleAbility.liquidCapacity(Blocks.liquidTank, 1));
        assertEquals(0, StorageModuleAbility.itemBonus(Blocks.liquidTank, 1));
        assertEquals(0f, StorageModuleAbility.liquidCapacity(Blocks.container, 1));
        assertTrue(StorageModuleAbility.liquidCapacity(Blocks.liquidTank, 1) > StorageModuleAbility.liquidCapacity(Blocks.liquidContainer, 1));

        StorageModuleAbility bay = new StorageModuleAbility(Blocks.liquidTank);
        bay.liquid = Liquids.water;
        bay.liquidAmount = bay.liquidCapacity;
        StorageModuleAbility next = new StorageModuleAbility(Blocks.liquidTank);
        next.applyLevel(4);
        next.takeContents(bay);
        assertEquals(bay.liquidAmount, next.liquidAmount, 0.001f, "a level-up keeps the liquid carried");
    }

    @Test
    void liquidBayFillsFromTanksAndUnloadsIntoConsumers(){
        world.resize(40, 40);
        world.beginMapLoad();
        world.tiles.fill();
        for(Tile tile : world.tiles) tile.setFloor((Floor)Blocks.stone);
        world.endMapLoad();
        Time.setDeltaProvider(() -> 10f);

        world.tile(10, 10).setBlock(Blocks.liquidTank, team, 0);
        Building tank = world.tile(10, 10).build;
        tank.liquids.add(Liquids.water, 1000f);

        Unit unit = UnitTypes.mono.create(team);
        unit.set(tank.x + 16f, tank.y);
        SupportMount mount = unit.mountSupport(Blocks.liquidTank);
        assertNotNull(mount);
        StorageModuleAbility bay = (StorageModuleAbility)mount.ability;

        for(int i = 0; i < 40; i++){
            Time.update();
            mount.update(unit);
        }
        assertSame(Liquids.water, bay.liquid);
        assertEquals(bay.liquidCapacity, bay.liquidAmount, 0.01f, "the bay fills up from the allied tank");
        assertEquals(1000f - bay.liquidCapacity, tank.liquids.get(Liquids.water), 0.01f, "the tank gives exactly what the bay took");

        //fly away from the tank to a water consumer
        world.tile(30, 30).setBlock(Blocks.cultivator, team, 0);
        Building farm = world.tile(30, 30).build;
        unit.set(farm.x + 12f, farm.y);
        float carried = bay.liquidAmount;
        for(int i = 0; i < 40; i++){
            Time.update();
            mount.update(unit);
        }
        float delivered = farm.liquids.get(Liquids.water);
        assertTrue(delivered > 0f, "the bay unloads into a building that uses the liquid");
        assertEquals(carried, delivered + bay.liquidAmount, 0.01f, "no liquid is created or lost on the way");
    }

    @Test
    void liquidBayFeedsTheHullLiquidModules(){
        Unit unit = UnitTypes.quad.create(team);
        //far from any building, so only the hull pool can take the liquid
        unit.set(-4000f, -4000f);
        assertNotNull(unit.mountSupport(Blocks.wave));
        ModuleSupply supply = unit.moduleSupply();
        assertTrue(supply.usesLiquid());
        supply.liquid = Liquids.water;
        supply.liquidAmount = 0f;

        SupportMount mount = unit.mountSupport(Blocks.liquidContainer);
        StorageModuleAbility bay = (StorageModuleAbility)mount.ability;
        bay.liquid = Liquids.water;
        bay.liquidAmount = bay.liquidCapacity;
        supply.liquidAmount = 0f;

        Time.setDeltaProvider(() -> 10f);
        for(int i = 0; i < 5; i++){
            Time.update();
            mount.update(unit);
        }
        assertTrue(supply.liquidAmount > 0f, "the wave jet is fed from the liquid bay");
        assertTrue(bay.liquidAmount < bay.liquidCapacity);
    }
}
