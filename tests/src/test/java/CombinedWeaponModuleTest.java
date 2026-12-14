import arc.struct.Seq;
import orbital.content.*;
import orbital.entities.units.GroupedWeaponMount;
import orbital.entities.units.WeaponMount;
import orbital.game.DroppedModule;
import orbital.game.Team;
import orbital.gen.Unit;
import orbital.type.Weapon;
import orbital.world.*;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Contrato dos modulos de arma combinados por tipo de tiro, com niveis T ativaveis. */
class CombinedWeaponModuleTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach
    void map(){
        world.resize(64, 64);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
    }

    @Test
    void catalogGroupsWeaponsByShotType(){
        Seq<String> keys = new Seq<>();
        for(WeaponModules.Group group : WeaponModules.groups()){
            assertNotNull(group.name);
            assertTrue(group.tierCount() > 0, group.key + " has no tier");
            keys.add(group.key);
        }
        Seq<String> unique = new Seq<>();
        for(String key : keys) if(!unique.contains(key)) unique.add(key);
        assertEquals(unique.size, keys.size, "one module per shot type");
    }

    @Test
    void oneSlotAndFixedCostForTheWholeGroup(){
        Unit unit = UnitTypes.quad.create(Team.sharded);
        WeaponModules.Group group = WeaponModules.groups().find(g -> g.key.equals("laser"));
        assertNotNull(group, "laser group exists");

        float before = unit.loadoutCost();
        int slotsBefore = unit.mountedTurrets();
        GroupedWeaponMount mounted = unit.mountGroup(group);
        assertNotNull(mounted, "quad has a free dorsal slot");
        assertEquals(1, unit.groupedMounts.length);
        assertEquals(group.tierCount(), countTierWeapons(unit));
        assertEquals(before + group.cost, unit.loadoutCost(), 0.001f, "the group costs one slot");
        assertEquals(slotsBefore + 1, unit.mountedTurrets(), "tier copies are one module");
        assertEquals(1, unit.moduleGroups().size, "the HUD shows a single cell");

        assertTrue(unit.removeGroup(mounted));
        assertEquals(0, unit.groupedMounts.length);
        assertEquals(before, unit.loadoutCost(), 0.001f);
    }

    @Test
    void aLegacyDefinitionIsNotAdvertisedWhereItsGroupCannotFit(){
        //mono's only slot is 1x1; the definition's own footprint is 1x1 too, but installing it
        //builds a 2x2 combined module. canMountWeaponModule must answer for what will be mounted,
        //or drops keep being picked up by an install that always fails (BattleRoyaleLoot).
        Unit light = UnitTypes.mono.create(Team.sharded);
        WeaponModules.Definition definition = groupedDefinition(1);
        assumeTrue(definition != null, "no 1x1 definition of a combined module in this content set");

        assertFalse(light.canMountWeaponModule(definition));
        assertNull(light.mountWeaponModule(definition));
        assertFalse(light.canMountWeaponModuleAt(definition, 0));
        DroppedModule drop = DroppedModule.fromDefinition(definition, 0f, 0f);
        assertNotNull(drop);
        assertFalse(drop.canInstall(light));
    }

    @Test
    void aLegacyDefinitionInstallsWhereItsGroupFits(){
        Unit quad = UnitTypes.quad.create(Team.sharded);
        WeaponModules.Definition definition = groupedDefinition(0);
        assumeTrue(definition != null, "no definition of a combined module in this content set");

        assertTrue(quad.canMountWeaponModule(definition));
        Weapon weapon = quad.mountWeaponModule(definition);
        assertNotNull(weapon, "a grouped definition must install through its combined module");
        assertEquals(1, quad.groupedMounts.length);
        assertEquals(definition.tier, weapon.groupTier);
        assertEquals(1, quad.moduleGroups().size);
    }

    /** @return a definition that really maps to a combined module, with the requested footprint. */
    private static WeaponModules.Definition groupedDefinition(int size){
        for(WeaponModules.Definition definition : WeaponModules.all()){
            if((size == 0 || definition.size == size) && WeaponModules.groupFor(definition) != null) return definition;
        }
        return null;
    }

    @Test
    void inactiveTierNeverFires(){
        Unit unit = UnitTypes.quad.create(Team.sharded);
        WeaponModules.Group group = WeaponModules.groups().find(g -> g.tierCount() >= 2);
        GroupedWeaponMount mounted = unit.mountGroup(group);
        assertNotNull(mounted);

        int activeTier = -1;
        for(int i = 0; i < 5; i++){
            if(mounted.tiers[i] != null){ activeTier = i; break; }
        }
        mounted.active[activeTier] = false;
        WeaponMount tierMount = mounted.tiers[activeTier];
        tierMount.shoot = true;
        unit.applyDisarmed(tierMount);
        assertFalse(tierMount.shoot, "a switched-off tier is silenced");
    }

    @Test
    void aTierFollowsTheSwitchesOfItsOwnGroup(){
        Unit unit = UnitTypes.quad.create(Team.sharded);
        WeaponModules.Group group = WeaponModules.groups().find(g -> g.tierCount() >= 1);
        GroupedWeaponMount first = unit.mountGroup(group);
        GroupedWeaponMount second = unit.mountGroup(group);
        assumeTrue(first != null && second != null, "quad cannot carry the same group twice");

        int tier = -1;
        for(int i = 0; i < 5; i++){
            if(second.tiers[i] != null){ tier = i; break; }
        }
        first.active[tier] = false;
        second.active[tier] = true;
        WeaponMount mount = second.tiers[tier];
        mount.shoot = true;
        unit.applyDisarmed(mount);
        assertTrue(mount.shoot, "a tier switched on in its own group fires, whatever another group with the same key says");
    }

    @Test
    void legacyModuleKeepsItsTier(){
        Unit unit = UnitTypes.quad.create(Team.sharded);
        WeaponModules.Definition legacy = WeaponModules.all().find(d -> d.tier == 2);
        assertNotNull(legacy);
        Weapon weapon = unit.mountWeaponModule(legacy);
        assertNotNull(weapon);
        assertEquals(1, unit.groupedMounts.length, "legacy mount becomes a combined module");
        GroupedWeaponMount combined = unit.groupedMounts[0];
        assertTrue(combined.active[legacy.tier - 1], "the original tier stays active");
        assertEquals(1, combined.activeCount());
    }

    private static int countTierWeapons(Unit unit){
        int count = 0;
        for(WeaponMount mount : unit.mounts){
            if(mount.weapon.groupKey != null) count++;
        }
        return count;
    }
}
