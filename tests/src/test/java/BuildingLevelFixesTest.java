import arc.math.Mathf;
import arc.util.Time;
import orbital.content.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.defense.*;
import orbital.world.blocks.defense.turrets.*;
import orbital.world.blocks.production.Drill;
import orbital.world.blocks.production.InterplanetaryDrill;
import orbital.world.blocks.units.UnitCargoLoader;
import orbital.world.meta.Stat;
import orbital.world.meta.StatValues;
import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.Files;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Verifies the level fixes for drills, turrets, shields, crafters and the info menus. */
public class BuildingLevelFixesTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach
    void map(){
        world.resize(32, 32);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
    }

    @Test
    void statScalesFollowTheBlocksThatActuallyScale(){
        int level = BuildingLevels.maxLevel;

        assertEquals(BuildingLevels.speedMultiplier(level), BuildingLevels.statScales(Blocks.mechanicalDrill, level).get(Stat.drillSpeed), 0.0001f);
        assertEquals(1f, BuildingLevels.statScales(Blocks.duo, level).get(Stat.drillSpeed), 0.0001f);

        assertEquals(BuildingLevels.capacityMultiplier(level), BuildingLevels.statScales(Blocks.duo, level).get(Stat.ammoCapacity), 0.0001f);

        assertEquals(BuildingLevels.healthMultiplier(level), BuildingLevels.statScales(Blocks.forceProjector, level).get(Stat.shieldHealth), 0.0001f);
        assertEquals(BuildingLevels.healthMultiplier(level), BuildingLevels.statScales(Blocks.shieldedWall, level).get(Stat.shieldHealth), 0.0001f);

        assertEquals(BuildingLevels.damageMultiplier(level), BuildingLevels.statScales(Blocks.shockwaveTower, level).get(Stat.damage), 0.0001f);
        assertEquals(BuildingLevels.damageMultiplier(level), BuildingLevels.statScales(Blocks.segment, level).get(Stat.damage), 0.0001f);
        assertEquals(BuildingLevels.damageMultiplier(level), BuildingLevels.statScales(Blocks.parallax, level).get(Stat.damage), 0.0001f);

        assertEquals(BuildingLevels.speedMultiplier(level), BuildingLevels.statScales(Blocks.segment, level).get(Stat.reload), 0.0001f);
        assertEquals(BuildingLevels.speedMultiplier(level), BuildingLevels.statScales(Blocks.shockwaveTower, level).get(Stat.reload), 0.0001f);
        assertEquals(BuildingLevels.speedMultiplier(level), BuildingLevels.statScales(Blocks.massDriver, level).get(Stat.reload), 0.0001f);
        assertEquals(BuildingLevels.speedMultiplier(level), BuildingLevels.statScales(Blocks.payloadMassDriver, level).get(Stat.reload), 0.0001f);

        assertEquals(BuildingLevels.rangeMultiplier(level), BuildingLevels.statScales(Blocks.duo, level).get(Stat.shootRange), 0.0001f);
        assertEquals(BuildingLevels.rangeMultiplier(level), BuildingLevels.statScales(Blocks.parallax, level).get(Stat.shootRange), 0.0001f);
        assertEquals(1f, BuildingLevels.statScales(Blocks.forceProjector, level).get(Stat.range), 0.0001f);
        assertEquals(1f, BuildingLevels.statScales(Blocks.shockwaveTower, level).get(Stat.range), 0.0001f);

        assertEquals(1f / BuildingLevels.speedMultiplier(level), BuildingLevels.statScales(Blocks.graphitePress, level).get(Stat.productionTime), 0.0001f);
        assertEquals(1f / BuildingLevels.speedMultiplier(level), BuildingLevels.statScales(Blocks.separator, level).get(Stat.productionTime), 0.0001f);
        assertEquals(1f, BuildingLevels.statScales(Blocks.duo, level).get(Stat.productionTime), 0.0001f);

        assertEquals(1f, BuildingLevels.statScales(Blocks.conveyor, level).get(Stat.damage), 0.0001f);
        assertEquals(1f, BuildingLevels.statScales(Blocks.conveyor, level).get(Stat.shieldHealth), 0.0001f);
    }

    @Test
    void drillMiningSpeedGrowsWithLevel(){
        Tile tile = world.tile(10, 10);
        tile.setFloor(Blocks.stone.asFloor());
        tile.setOverlay(Blocks.oreCopper);
        tile.setBlock(Blocks.mechanicalDrill, Team.sharded);
        Drill.DrillBuild drill = (Drill.DrillBuild)tile.build;
        drill.onProximityUpdate();
        assertNotNull(drill.dominantItem, "the drill must see the copper ore");

        Time.setDeltaProvider(() -> 1f);
        drill.efficiency = 1f;
        drill.warmup = 1f;
        drill.updateTile();
        float base = drill.lastDrillSpeed;
        assertTrue(base > 0f, "the drill must report a mining speed");

        drill.setLevel(BuildingLevels.maxLevel);
        drill.efficiency = 1f;
        drill.warmup = 1f;
        drill.updateTile();
        assertEquals(base * BuildingLevels.speedMultiplier(BuildingLevels.maxLevel), drill.lastDrillSpeed, base * 0.01f,
            "level 100 must mine faster by the level speed multiplier");
    }

    @Test
    void turretAmmoCapacityGrowsWithLevel(){
        Building duo = place(Blocks.duo, 10, 10);
        ItemTurret.ItemTurretBuild turret = (ItemTurret.ItemTurretBuild)duo;
        int base = turret.maxAmmo();

        duo.setLevel(BuildingLevels.maxLevel);

        assertEquals(Mathf.round(base * BuildingLevels.capacityMultiplier(BuildingLevels.maxLevel)), turret.maxAmmo());
        assertTrue(turret.maxAmmo() > base);
    }

    @Test
    void shieldHealthGrowsWithLevel(){
        Building projector = place(Blocks.forceProjector, 10, 10);
        ForceProjector.ForceBuild force = (ForceProjector.ForceBuild)projector;
        float baseForce = force.shieldHealth();
        projector.setLevel(BuildingLevels.maxLevel);
        assertEquals(baseForce * BuildingLevels.healthMultiplier(BuildingLevels.maxLevel), force.shieldHealth(), 0.5f);

        Building wall = place(Blocks.shieldedWall, 20, 20);
        ShieldWall.ShieldWallBuild shieldWall = (ShieldWall.ShieldWallBuild)wall;
        float baseWall = shieldWall.shieldHealth();
        wall.setLevel(BuildingLevels.maxLevel);
        assertEquals(baseWall * BuildingLevels.healthMultiplier(BuildingLevels.maxLevel), shieldWall.shieldHealth(), 0.5f);
    }

    @Test
    void pointDefenseAndTractorBeamRangeGrowWithLevel(){
        Building segment = place(Blocks.segment, 10, 10);
        PointDefenseTurret.PointDefenseBuild pd = (PointDefenseTurret.PointDefenseBuild)segment;
        float basePd = pd.range();
        segment.setLevel(BuildingLevels.maxLevel);
        assertEquals(basePd * BuildingLevels.rangeMultiplier(BuildingLevels.maxLevel), pd.range(), 0.5f);

        Building parallax = place(Blocks.parallax, 20, 20);
        TractorBeamTurret.TractorBeamBuild tb = (TractorBeamTurret.TractorBeamBuild)parallax;
        float baseTb = tb.range();
        parallax.setLevel(BuildingLevels.maxLevel);
        assertEquals(baseTb * BuildingLevels.rangeMultiplier(BuildingLevels.maxLevel), tb.range(), 0.5f);
    }

    @Test
    void interplanetaryDrillShowsRestorationForThePreviewedLevel() throws Exception{
        InterplanetaryDrill drill = (InterplanetaryDrill)Blocks.interplanetaryAccelerator;
        assertEquals(10, drill.restoration(1));
        assertEquals(1010, drill.restoration(BuildingLevels.maxLevel));

        assertEquals(1f, BuildingLevels.statScales(drill, BuildingLevels.maxLevel).get(Stat.recharge), 0.0001f,
            "the restoration is computed for the level and must not be scaled again");

        try{
            StatValues.statLevel = BuildingLevels.maxLevel;
            assertEquals(1010, drill.previewRestoration(), "the info must show the level 100 restoration (1010)");
            boolean hasRecharge = false;
            for(var map : drill.computeStats().toMap().values()){
                if(map.containsKey(Stat.recharge)) hasRecharge = true;
            }
            assertTrue(hasRecharge, "the restoration stat must be shown in the info");
        }finally{
            StatValues.statLevel = 1;
        }

        boolean otherHasRecharge = false;
        for(var map : Blocks.duo.computeStats().toMap().values()){
            if(map.containsKey(Stat.recharge)) otherHasRecharge = true;
        }
        assertFalse(otherHasRecharge, "other blocks must not show the drill restoration stat");

        String source = read("core/src/orbital/world/blocks/production/InterplanetaryDrill.java");
        assertTrue(source.contains("Stat.recharge"), "the drill must add the recharge stat");
        assertTrue(source.contains("StatValues.statLevel"), "the stat must read the previewed level");
    }

    @Test
    void shockMineScalesTheDamageNumberNotTheTendrils() throws Exception{
        String shockMine = read("core/src/orbital/world/blocks/defense/ShockMine.java");
        assertTrue(shockMine.contains("label.name = \"scale-last\""), "the damage sentence must scale its last number");
        assertTrue(shockMine.contains("BuildingLevels.damageMultiplier(level)"), "the lightning damage must scale with level");

        String info = read("core/src/orbital/ui/dialogs/ContentInfoDialog.java");
        assertTrue(info.contains("scale-last"), "the info dialog must honor the scale-last marker");

        String construction = read("core/src/orbital/ui/dialogs/ConstructionInfoDialog.java");
        assertTrue(construction.contains("BuildingLevels.statScales"), "the construction info must show scaled stats");

        String placement = read("core/src/orbital/ui/fragments/PlacementFragment.java");
        assertTrue(placement.contains("showBlock(displayBlock)"), "the in-game block info must use the scaled route");
    }

    @Test
    void unitCargoCapacityAndDroneSpeedGrowWithLevel(){
        Building point = place(Blocks.unitCargoUnloadPoint, 10, 10);
        int basePoint = point.scaledItemCapacity();
        assertEquals(100, basePoint, "the unload point base capacity");
        point.setLevel(BuildingLevels.maxLevel);
        assertEquals(Mathf.round(100 * BuildingLevels.capacityMultiplier(BuildingLevels.maxLevel)), point.scaledItemCapacity());
        assertTrue(point.scaledItemCapacity() > basePoint, "a higher level unload point must hold more items");

        Building loader = place(Blocks.unitCargoLoader, 16, 16);
        UnitCargoLoader.UnitTransportSourceBuild cargo = (UnitCargoLoader.UnitTransportSourceBuild)loader;
        int baseLoader = loader.scaledItemCapacity();

        boolean oldCap = state.rules.disableUnitCap;
        state.rules.disableUnitCap = true;
        try{
            Time.setDeltaProvider(() -> 1f);
            cargo.efficiency = 1f; //the loader needs power, but the test has no grid
            cargo.buildProgress = 0f;
            cargo.updateTile();
            float baseStep = cargo.buildProgress;
            assertTrue(baseStep > 0f, "the loader must make drone construction progress");

            loader.setLevel(BuildingLevels.maxLevel);
            cargo.efficiency = 1f;
            cargo.buildProgress = 0f;
            cargo.updateTile();
            assertEquals(baseStep * BuildingLevels.speedMultiplier(BuildingLevels.maxLevel), cargo.buildProgress, baseStep * 0.01f,
                "a higher level loader must build its drones faster");
        }finally{
            state.rules.disableUnitCap = oldCap;
        }

        assertTrue(loader.scaledItemCapacity() > baseLoader, "a higher level loader must hold more items");
    }

    private static Building place(Block block, int x, int y){
        Tile tile = world.tile(x, y);
        tile.setBlock(block, Team.sharded);
        return tile.build;
    }

    private static File source(String relative){
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return file;
        }
        return null;
    }

    private static String read(String relative) throws Exception{
        File src = source(relative);
        assumeTrue(src != null, "source not reachable from this working directory");
        return Files.readString(src.toPath());
    }
}
