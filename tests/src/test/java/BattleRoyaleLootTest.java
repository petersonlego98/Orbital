import arc.math.*;
import arc.struct.ObjectSet;
import orbital.content.UnitTypes;
import orbital.content.WeaponModules;
import orbital.entities.units.SupportMount;
import orbital.entities.units.WeaponMount;
import orbital.type.Weapon;
import orbital.game.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.world.*;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Contrato do loot 8x8: cobertura de categorias, aleatoriedade, loot periódico e ciclo instalar/soltar. */
class BattleRoyaleLootTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach
    void map(){
        Tiles tiles = new Tiles(BattleRoyaleMode.mapWidth(), BattleRoyaleMode.mapHeight());
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();
        BattleRoyaleMode.generate(tiles);
        world.endMapLoad();
        state.rules = Gamemode.battleRoyale.apply(new Rules());
        BattleRoyaleLoot.reset();
    }

    @AfterEach
    void clear(){
        BattleRoyaleLoot.reset();
    }

    @Test
    void spawnPlacesFourModulesInEveryRegionAndCoversEveryCategory(){
        BattleRoyaleLoot.spawn();

        assertEquals(32, BattleRoyaleLoot.all().size, "4 drops per region x 8 regions");

        ObjectSet<ModuleDropKind> kinds = new ObjectSet<>();
        for(DroppedModule drop : BattleRoyaleLoot.all()){
            kinds.add(drop.kind);
            assertTrue(insideSomeRegion(drop), "every drop must sit inside a team pocket");
            assertFalse(drop.name().isEmpty(), "the world label needs a name");
            assertFalse(drop.type().isEmpty(), "the world label needs a type");
            assertFalse(BattleRoyaleMode.excludedKind(drop.kind), "no drill or logistics module drops in this mode");
        }
        int allowed = 0;
        for(ModuleDropKind kind : ModuleDropKind.values()){
            if(!BattleRoyaleMode.excludedKind(kind)) allowed++;
        }
        assertEquals(allowed, kinds.size, "every category allowed in this mode must drop somewhere");
    }

    @Test
    void periodicSpawnNeverDropsMiningOrTransport(){
        for(int i = 0; i < 200; i++){
            BattleRoyaleLoot.spawnRandomOne();
        }
        assertTrue(BattleRoyaleLoot.all().size > 0);
        for(DroppedModule drop : BattleRoyaleLoot.all()){
            assertFalse(BattleRoyaleMode.excludedKind(drop.kind), "no drill or logistics module drops in this mode");
        }
    }

    @Test
    void miningIsOffOnlyInBattleRoyale(){
        assertTrue(BattleRoyaleMode.miningDisabled());
        state.rules = new Rules();
        assertFalse(BattleRoyaleMode.miningDisabled(), "other modes keep mining");
    }

    @Test
    void spawnIsDeterministicForAnExplicitSeed(){
        BattleRoyaleLoot.spawn(new Rand(123));
        String first = signature();

        BattleRoyaleLoot.reset();
        BattleRoyaleLoot.spawn(new Rand(123));
        assertEquals(first, signature(), "an explicit seed must reproduce the same loot");
    }

    @Test
    void initialLootIsRandomPerMatch(){
        BattleRoyaleLoot.spawn();
        String first = signature();

        BattleRoyaleLoot.reset();
        BattleRoyaleLoot.spawn();
        assertNotEquals(first, signature(), "different matches must not drop the same modules in the same spots");
    }

    @Test
    void periodicSpawnAddsOneModuleAnywhere(){
        BattleRoyaleLoot.spawn(new Rand(5));
        int before = BattleRoyaleLoot.all().size;

        BattleRoyaleLoot.spawnRandomOne();
        assertEquals(before + 1, BattleRoyaleLoot.all().size);

        DroppedModule last = BattleRoyaleLoot.all().get(BattleRoyaleLoot.all().size - 1);
        assertTrue(last.x >= 0f && last.x <= world.width() * tilesize);
        assertTrue(last.y >= 0f && last.y <= world.height() * tilesize);
    }

    @Test
    void dropMarkersAreDrawnAfterTheBloomComposite(){
        //inside bullet..effect the module sprite was blown out to a single white colour
        assertTrue(LootRenderer.markerLayer > Layer.effect + 0.02f,
            "drop icons must keep their artwork outside the bloom band");
    }

    @Test
    void hitTestFindsTheDropUnderTheCursor(){
        BattleRoyaleLoot.spawn();
        DroppedModule drop = BattleRoyaleLoot.all().first();

        assertSame(drop, BattleRoyaleLoot.findAt(drop.x, drop.y, 14f));
        //far outside the sector: +1000 can land on a neighbouring region's drop
        assertNull(BattleRoyaleLoot.findAt(drop.x + 100000f, drop.y + 100000f, 14f));
    }

    @Test
    void installedModuleCanBeDroppedBackOnTheFloor(){
        BattleRoyaleLoot.spawn();
        DroppedModule repair = BattleRoyaleLoot.all().find(d -> d.kind == ModuleDropKind.repair);
        assertNotNull(repair, "every region has a repair module");

        //antumbra has an anchor for every support category and can target flying units
        Unit unit = UnitTypes.antumbra.spawn(Team.sharded, repair.x, repair.y);
        assertTrue(repair.canInstall(unit));
        assertTrue(repair.install(unit));

        int afterInstall = BattleRoyaleLoot.all().size;
        SupportMount[] mounts = unit.supportMounts;
        assertEquals(1, mounts.length);

        BattleRoyaleLoot.dropSupport(unit, mounts[0]);
        assertEquals(0, unit.supportMounts.length);
        assertEquals(afterInstall + 1, BattleRoyaleLoot.all().size, "the X button must leave a new drop");
    }

    @Test
    void repairAndForceModulesMountOnTheModeHull(){
        //the hull's own shield and repair field are stripped in this mode, so they must not
        //keep claiming the categories of the modules that replace them
        Unit unit = BattleRoyaleMode.hull().spawn(Team.sharded, 0f, 0f);
        for(String name : new String[]{"mender", "force-projector"}){
            DroppedModule drop = DroppedModule.fromBlock(content.block(name), unit.x, unit.y);
            assertNotNull(drop, name);
            assertTrue(drop.canInstall(unit), name + " must be installable on the mode hull");
            assertTrue(drop.install(unit), name + " must mount on the mode hull");
        }
        assertEquals(2, unit.supportMounts.length);
    }

    @Test
    void mountedWeaponSurvivesAClientSyncOfTheSameHull(){
        Unit unit = BattleRoyaleMode.hull().spawn(Team.sharded, 0f, 0f);
        DroppedModule duo = DroppedModule.fromBlock(content.block("duo"), unit.x, unit.y);
        assertNotNull(duo);
        assertTrue(duo.install(unit));
        assertEquals(1, unit.mountedTurrets());

        //afterSync() runs setType(sameType) on every client snapshot
        unit.setType(unit.type);
        assertEquals(1, unit.mountedTurrets(), "a client sync must not wipe a module mounted from a pickup");
        assertTrue(BattleRoyaleLoot.loadout(unit).startsWith("t,"), "the host's loadout must list the turret");
    }

    @Test
    void aSecondTierOfAMountedGroupStaysOnTheFloor(){
        //a second group with the same shot key shared the first one's tier switches, so the
        //picked tier never fired although the drop was gone
        Unit unit = BattleRoyaleMode.hull().spawn(Team.sharded, 0f, 0f);
        WeaponModules.Definition first = null, second = null;
        for(WeaponModules.Group group : WeaponModules.groups()){
            if(group.tierCount() < 2 || !unit.canMountGroup(group)) continue;
            for(WeaponModules.Definition tier : group.tiers){
                if(tier == null) continue;
                if(first == null) first = tier;
                else if(second == null) second = tier;
            }
            break;
        }
        Assumptions.assumeTrue(first != null && second != null, "no combined module with two tiers fits the mode hull");

        assertTrue(DroppedModule.fromDefinition(first, 0f, 0f).install(unit));
        DroppedModule again = DroppedModule.fromDefinition(second, 0f, 0f);
        assertFalse(again.canInstall(unit), "the mounted group already offers that tier");
        assertFalse(again.install(unit));
        assertEquals(1, unit.groupedMounts.length);
    }

    @Test
    void pilotSwitchesReachTheHostCopy(){
        Unit unit = BattleRoyaleMode.hull().spawn(Team.sharded, 0f, 0f);
        assertTrue(DroppedModule.fromBlock(content.block("duo"), unit.x, unit.y).install(unit));
        Weapon duo = null;
        for(WeaponMount mount : unit.mounts){
            if(mount.weapon instanceof orbital.type.TurretWeapon) duo = mount.weapon;
        }
        assertNotNull(duo);

        unit.autoAimModules.add(duo);
        unit.disarmedModules.add(duo);
        String state = BattleRoyaleLoot.pilotState(unit);

        unit.autoAimModules.clear();
        unit.disarmedModules.clear();
        assertTrue(BattleRoyaleLoot.applyPilotState(unit, state));
        assertTrue(unit.autoAimModules.contains(duo), "the host must see the pilot's aim mode");
        assertTrue(unit.disarmedModules.contains(duo), "the host must see the module the pilot switched off");
        assertFalse(BattleRoyaleLoot.applyPilotState(unit, "0::"), "a state for other mounts is ignored");
    }

    private static boolean insideSomeRegion(DroppedModule drop){
        for(int i = 0; i < BattleRoyaleMode.teams().length; i++){
            float[] centre = BattleRoyaleMode.regionCenter(i);
            if(Mathf.within(drop.x, drop.y, centre[0], centre[1], 10f * tilesize)) return true;
        }
        return false;
    }

    private static String signature(){
        StringBuilder out = new StringBuilder();
        for(DroppedModule drop : BattleRoyaleLoot.all()){
            out.append(drop.kind).append(':').append((int)drop.x).append(',').append((int)drop.y).append(';');
        }
        return out.toString();
    }
}
