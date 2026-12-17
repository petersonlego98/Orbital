import arc.struct.*;
import orbital.content.*;
import orbital.entities.abilities.*;
import orbital.entities.units.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.io.*;
import orbital.type.*;
import orbital.world.blocks.defense.turrets.*;
import org.junit.jupiter.api.*;

import java.io.*;
import java.nio.charset.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** The modules installed on units survive closing and reopening a sector, whatever their kind. */
public class UnitModulesSaveTest{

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

    static Unit spawn(UnitType type){
        Unit unit = type.create(Team.sharded);
        unit.set(100f, 100f);
        unit.add();
        return unit;
    }

    static Unit reload(Unit unit){
        int id = unit.id;
        SaveIO.write(saveDirectory.child("unit-modules.msav"));
        logic.reset();
        assertNull(Groups.unit.getByID(id));
        SaveIO.load(saveDirectory.child("unit-modules.msav"));
        Unit loaded = Groups.unit.getByID(id);
        assertNotNull(loaded);
        assertNotSame(unit, loaded);
        return loaded;
    }

    @Test
    void cargoBayAndItsItemsSurviveEverySave(){
        Unit unit = spawn(UnitTypes.beta);
        assertNotNull(unit.mountSupport(Blocks.container));
        int capacity = unit.itemCapacity();
        assertTrue(capacity > UnitTypes.beta.itemCapacity);
        unit.addItem(Items.silicon, capacity);

        for(int cycle = 0; cycle < 3; cycle++){
            unit = reload(unit);
            assertEquals(1, unit.supportMounts.length, "cycle " + cycle);
            assertEquals(capacity, unit.itemCapacity(), "cycle " + cycle);
            unit.update();
            assertEquals(capacity, unit.stack().amount, "the items in the bay are not cut, cycle " + cycle);
        }
    }

    @Test
    void liquidBayKeepsItsLiquidAndSwitch(){
        Unit unit = spawn(UnitTypes.mono);
        SupportMount mount = unit.mountSupport(Blocks.liquidTank);
        StorageModuleAbility bay = (StorageModuleAbility)mount.ability;
        bay.liquid = Liquids.slag;
        bay.liquidAmount = 123.5f;
        mount.setActive(unit, false);

        Unit loaded = reload(unit);
        SupportMount back = loaded.supportMounts[0];
        assertSame(Blocks.liquidTank, back.block);
        assertFalse(back.active);
        assertSame(Liquids.slag, ((StorageModuleAbility)back.ability).liquid);
        assertEquals(123.5f, ((StorageModuleAbility)back.ability).liquidAmount, 0.01f);
    }

    @Test
    void everyUnitKeepsWhateverItCanCarry(){
        Seq<Unit> units = new Seq<>();
        Seq<String> expected = new Seq<>();
        //three hulls per type: what is mounted first takes the space, so each kind gets its turn
        for(int first = 0; first < 3; first++){
            for(UnitType type : content.units()){
                if(type.internal) continue;
                Unit unit = spawn(type);
                for(int step = 0; step < 3; step++) mountKind(unit, (first + step) % 3);
                unit.shield = 7f;
                units.add(unit);
                expected.add(describe(unit));
            }
        }
        for(String kind : new String[]{"group ", "wall ", "support ", "duo"}){
            assertTrue(expected.contains(s -> s.contains(kind)), "no hull under test carries: " + kind);
        }

        SaveIO.write(saveDirectory.child("unit-modules.msav"));
        logic.reset();
        SaveIO.load(saveDirectory.child("unit-modules.msav"));
        for(int i = 0; i < units.size; i++){
            Unit loaded = Groups.unit.getByID(units.get(i).id);
            assertNotNull(loaded, units.get(i).type.name);
            assertEquals(expected.get(i), describe(loaded), units.get(i).type.name);
            assertEquals(7f, loaded.shield, 0.01f, "reloading never recharges a shield");
        }
    }

    static void mountKind(Unit unit, int kind){
        if(kind == 0){
            unit.mountSupport(Blocks.vault);
            unit.mountSupport(Blocks.liquidContainer);
            unit.mountSupport(Blocks.forceProjector);
            unit.mountSupport(Blocks.wave);
        }else if(kind == 1){
            unit.mountWall(Blocks.titaniumWallLarge);
            unit.mountTurret((Turret)Blocks.duo);
        }else{
            GroupedWeaponMount mount = null;
            for(WeaponModules.Group group : WeaponModules.groups()){
                if(mount == null && group.tierCount() > 1) mount = unit.mountGroup(group);
            }
            if(mount == null) return;
            for(int i = 0; i < 5; i++){
                if(mount.active[i]){
                    mount.active[i] = false;
                    break;
                }
            }
        }
    }

    @Test
    void removedHullWeaponStaysRemoved(){
        Unit unit = spawn(UnitTypes.mono);
        Seq<WeaponMount> own = new Seq<>(unit.mounts).select(m -> m.weapon.removable);
        assertTrue(own.size > 0, "the mono is built with a removable weapon");
        for(WeaponMount mount : own) assertTrue(unit.removeWeapon(mount.weapon));
        int left = unit.mounts.length;

        assertEquals(left, reload(unit).mounts.length);
    }

    /** Taking out the first turret leaves two whose ammo would not be accepted in that order. */
    @Test
    void turretsComeBackEvenIfTheAmmoRuleWouldRefuseThem(){
        Unit unit = spawn(UnitTypes.eclipse);
        int before = unit.mountedTurrets();
        int slot = 0;
        for(Turret turret : new Turret[]{(Turret)Blocks.duo, (Turret)Blocks.hail, (Turret)Blocks.scatter}){
            while(slot < unit.type.turretSlots.size && unit.restoreTurret(turret, slot) == null) slot++;
        }
        assertEquals(before + 3, unit.mountedTurrets());
        assertEquals(describe(unit), describe(reload(unit)));
    }

    @Test
    void brokenOrUnknownEntriesNeverStopALoad() throws IOException{
        Unit unit = spawn(UnitTypes.beta);
        UnitModulesSave save = new UnitModulesSave();
        String missing = "{version: 1, units: [{id: " + unit.id + ", type: beta, supports: [{block: not-a-block}, {block: container, anchor: -1, active: true}],"
            + " weapons: [{turret: gone, slot: 0}, {group: gone, slot: 99}, {}]}, {id: 99999, type: beta}, 4]}";
        for(String text : new String[]{"", "not json {", "[]", "{}", "{units: 3}", missing}){
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            ByteArrayInputStream in = new ByteArrayInputStream(bytes);
            save.read(new DataInputStream(in), bytes.length);
            assertEquals(0, in.available(), "the chunk is always consumed whole");
        }
        assertEquals(1, unit.supportMounts.length, "the module that still exists is installed");
        assertSame(Blocks.container, unit.supportMounts[0].block);
    }

    static String describe(Unit unit){
        StringBuilder out = new StringBuilder();
        for(WeaponMount mount : unit.mounts){
            if(mount.weapon.groupKey == null) out.append("weapon ").append(mount.weapon.name).append('@').append(mount.weapon.slotIndex).append('\n');
        }
        for(GroupedWeaponMount group : unit.groupedMounts){
            out.append("group ").append(group.group.key).append('@').append(group.slot).append(java.util.Arrays.toString(group.active)).append('\n');
        }
        for(WallMount mount : unit.wallMounts) out.append("wall ").append(mount.block.name).append('@').append(mount.slotIndex).append(mount.wallColor).append('\n');
        for(SupportMount mount : unit.supportMounts){
            out.append("support ").append(mount.block.name).append('@').append(mount.anchorIndex).append(mount.active).append(mount.autoTarget).append('\n');
        }
        return out.append(unit.itemCapacity()).toString();
    }
}
