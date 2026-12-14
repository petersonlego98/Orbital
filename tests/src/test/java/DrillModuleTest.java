import orbital.game.Team;
import orbital.content.*;
import orbital.entities.units.SupportMount;
import orbital.game.ModuleDropKind;
import orbital.gen.Unit;
import orbital.type.SupportModuleCategory;
import orbital.world.Block;
import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.jupiter.api.Assertions.*;

/** Contrato das brocas como módulos dorsais: uma por casco, com bônus de velocidade e alcance. */
class DrillModuleTest{
    private static final String[] drillNames = {
        "mechanical-drill", "pneumatic-drill", "laser-drill", "blast-drill",
        "plasma-bore", "large-plasma-bore", "impact-drill", "eruption-drill"
    };

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void everyOreDrillIsAMiningModuleAndCannotBeBuilt(){
        for(String name : drillNames){
            Block drill = content.block(name);
            assertNotNull(drill, name);
            assertEquals(SupportModuleCategory.mining, SupportModuleCategory.of(drill), name);
            assertTrue(drill.moduleOnly, name + " must stay in the module catalogue");
            assertTrue(drill.isHidden(), name + " must not be buildable");
        }
    }

    @Test
    void scanningAndSandDrillsAreNotMiningModules(){
        assertNull(SupportModuleCategory.of(Blocks.interplanetaryAccelerator));
        assertNull(SupportModuleCategory.of(Blocks.cliffCrusher));
        assertNull(SupportModuleCategory.of(Blocks.largeCliffCrusher));
    }

    @Test
    void mountingADrillAddsSpeedAndSetsTheLaserArea(){
        Unit unit = UnitTypes.quad.create(Team.sharded);
        assertEquals(0f, unit.miningSpeedBonus(), 0.0001f);
        assertEquals(0f, unit.miningRangeBonus(), 0.0001f);
        assertNull(unit.miningDrill(), "no drill means the laser mines a single tile");

        SupportMount mount = unit.mountSupport(Blocks.mechanicalDrill);
        assertNotNull(mount, "quad has a mining anchor");
        assertTrue(unit.miningSpeedBonus() > 0f, "a drill adds speed to the laser");
        assertTrue(unit.miningRangeBonus() > 0f, "a drill must actually reach further");
        assertSame(Blocks.mechanicalDrill, unit.miningDrill(), "the laser uses the drill's footprint");

        mount.setActive(unit, false);
        assertEquals(0f, unit.miningSpeedBonus(), 0.0001f, "a deactivated drill adds no speed");
        assertEquals(0f, unit.miningRangeBonus(), 0.0001f);
        assertNull(unit.miningDrill(), "a deactivated drill mines a single tile");
    }

    @Test
    void onlyOneDrillFitsPerHull(){
        Unit unit = UnitTypes.quad.create(Team.sharded);
        assertNotNull(unit.mountSupport(Blocks.mechanicalDrill));
        assertFalse(unit.canMountSupport(Blocks.laserDrill), "mining is one exclusive category");
        assertNull(unit.mountSupport(Blocks.laserDrill));
    }

    @Test
    void higherTierDrillsGiveBiggerBonuses(){
        Unit small = UnitTypes.quad.create(Team.sharded);
        small.mountSupport(Blocks.mechanicalDrill);
        Unit capital = UnitTypes.oct.create(Team.sharded);
        capital.mountSupport(Blocks.eruptionDrill);

        assertTrue(capital.miningSpeedBonus() > small.miningSpeedBonus());
        assertTrue(capital.miningRangeBonus() > small.miningRangeBonus());
        assertTrue(capital.miningDrill().size > small.miningDrill().size,
            "a bigger drill gives the laser a bigger mining area");
    }

    @Test
    void miningModulesDropInBattleRoyale(){
        assertEquals(ModuleDropKind.mining, ModuleDropKind.of(SupportModuleCategory.mining));
    }

    @Test
    void theLaserMinesTheDrillFootprintLikeABlock() throws Exception{
        File src = null;
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null && src == null; i++, dir = dir.getParentFile()){
            File candidate = new File(dir, "core/src/orbital/entities/comp/MinerComp.java");
            if(candidate.isFile()) src = candidate;
        }
        assumeTrue(src != null, "MinerComp source not reachable from this working directory");
        String text = Files.readString(src.toPath());

        assertTrue(text.contains("getLinkedTilesAs(drill, tempTiles)"),
            "the laser must count ore over the drill block's footprint");
        assertTrue(text.contains("type.mineSpeed + this.<Unit>self().miningSpeedBonus()"),
            "drill speed must be added to the laser, not multiplied");
        assertTrue(text.contains("mineTimer += rate * area"),
            "the timer must count every tile of the drilled area");
        assertTrue(text.contains("int possible = Math.min((int)(mineTimer / delay), 64)"),
            "a cycle produces the items of the whole mined area");
        assertTrue(text.contains("int produced = Math.min(possible, direct + unit.maxAccepted(item))"),
            "a cycle never cuts more than the core and the hull can hold");
    }

    /** A working drill must show the block's own feedback: sprite animation, sound and effects. */
    @Test
    void aWorkingDrillPlaysItsBlockEffects() throws Exception{
        File root = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && root != null && !new File(root, "core/src").isDirectory(); i++){
            root = root.getParentFile();
        }
        assumeTrue(root != null && new File(root, "core/src").isDirectory(), "core source not reachable");

        String ability = Files.readString(new File(root, "core/src/orbital/entities/abilities/MiningModuleAbility.java").toPath());
        assertTrue(ability.contains("drill.updateEffect.at("), "drilling dust while the laser cuts");
        assertTrue(ability.contains("control.sound.loop(drill.ambientSound"), "the block's ambient sound loops while mining");

        String miner = Files.readString(new File(root, "core/src/orbital/entities/comp/MinerComp.java").toPath());
        assertTrue(miner.contains("d.drillEffect.at("), "the cycle completion plays the block's burst effect");
        assertTrue(miner.contains("Effect.shake(b.shake"), "impact drills shake the screen");
        assertTrue(miner.contains("b.drillSound.at("), "impact drills play their burst sound");

        String mount = Files.readString(new File(root, "core/src/orbital/entities/units/SupportMount.java").toPath());
        assertTrue(mount.contains("drillWarmup = Mathf.lerpDelta"), "the glow follows the mining state");
        assertTrue(mount.contains("drillSpin += Time.delta"), "the bit spin accumulates while mining");

        String type = Files.readString(new File(root, "core/src/orbital/type/UnitType.java").toPath());
        assertTrue(type.contains("Draw.rect(drill.rotatorRegion, wx, wy, scale, scaleY, mount.drillSpin * drill.rotateSpeed)"),
            "the drill bit is drawn spinning on the hull");
        assertTrue(type.contains("Draw.rect(drill.topRegion, wx, wy, scale, scaleY, hull)"),
            "the drill's top overlay is drawn on the hull");
        assertTrue(type.contains("Draw.rect(drill.itemRegion, wx, wy, scale, scaleY, hull)"),
            "the mined item is shown in the hopper");
        assertTrue(type.contains("beam.glowRegion.found() && mount.drillWarmup > 0.01f"),
            "beam bores pulse their heat glow while mining");
    }
}
