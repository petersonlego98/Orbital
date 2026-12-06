import orbital.content.*;
import orbital.entities.abilities.*;
import orbital.entities.units.SupportMount;
import orbital.game.Team;
import orbital.gen.Unit;
import orbital.world.blocks.defense.*;
import orbital.world.blocks.defense.turrets.*;
import orbital.world.blocks.distribution.MassDriver;
import orbital.world.blocks.units.*;
import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static orbital.Vars.*;

/**
 * Feedback parity between a support module and its source block: every module carries the
 * block's own shot/loop sounds, muzzle and hit effects, and the warmup that drives the hull
 * sprite overlays - the same feedback pass the drill modules received.
 */
class SupportFeedbackTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void everyModuleCopiesItsBlockSoundsAndEffects(){
        Unit unit = UnitTypes.quad.create(Team.sharded);
        SupportMount mount;

        mount = unit.mountSupport(Blocks.segment);
        assertNotNull(mount, "quad carries the point-defense anchor");
        PointDefenseAbility pda = (PointDefenseAbility) mount.ability;
        PointDefenseTurret segment = (PointDefenseTurret) Blocks.segment;
        assertSame(segment.shootSound, pda.shootSound, "segment keeps its shot sound");
        assertSame(segment.shootEffect, pda.shootEffect, "segment keeps its muzzle spark");
        assertTrue(unit.removeSupportMount(mount));

        mount = unit.mountSupport(Blocks.parallax);
        assertNotNull(mount, "quad carries the tractor anchor");
        TractorAbility ta = (TractorAbility) mount.ability;
        TractorBeamTurret parallax = (TractorBeamTurret) Blocks.parallax;
        assertSame(parallax.shootSound, ta.pullSound, "parallax loops its beam sound");
        assertSame(parallax.laser, ta.laser, "parallax keeps its laser sprite");
        assertTrue(unit.removeSupportMount(mount));

        mount = unit.mountSupport(Blocks.repairPoint);
        assertNotNull(mount, "quad carries the repair anchor");
        RepairBeamAbility rba = (RepairBeamAbility) mount.ability;
        RepairTurret repairPoint = (RepairTurret) Blocks.repairPoint;
        assertSame(repairPoint.ambientSound, rba.beamSound, "repair-point loops its beam sound");
        assertTrue(rba.beamSoundVolume > 0f, "the block's beam volume travels with the module");
        assertSame(repairPoint.laser, rba.laser, "repair-point keeps its beam sprites");
        assertTrue(unit.removeSupportMount(mount));

        mount = unit.mountSupport(Blocks.overdriveProjector);
        assertNotNull(mount, "quad carries the overdrive anchor");
        StatusFieldAbility sfa = (StatusFieldAbility) mount.ability;
        OverdriveProjector overdrive = (OverdriveProjector) Blocks.overdriveProjector;
        assertSame(overdrive.ambientSound, sfa.ambientLoop, "overdrive loops its circuit hum");
        assertTrue(unit.removeSupportMount(mount));

        mount = unit.mountSupport(Blocks.forceProjector);
        assertNotNull(mount, "quad carries the force anchor");
        ForceFieldAbility ffa = (ForceFieldAbility) mount.ability;
        ForceProjector force = (ForceProjector) Blocks.forceProjector;
        assertSame(force.ambientSound, ffa.ambientLoop, "force-projector loops its shield hum");
        assertTrue(unit.removeSupportMount(mount));

        mount = unit.mountSupport(Blocks.massDriver);
        assertNotNull(mount, "quad carries the transport anchor");
        MassDriverAbility mda = (MassDriverAbility) mount.ability;
        MassDriver driver = (MassDriver) Blocks.massDriver;
        assertSame(driver.shootSound, mda.shootSound, "mass-driver keeps its launch sound");
        assertSame(driver.shootEffect, mda.shootEffect, "mass-driver keeps its launch effect");
        assertSame(driver.receiveEffect, mda.receiveEffect, "mass-driver keeps its catch effect");
        assertTrue(mda.shake > 0f, "launching shakes the carrier like the block");
        assertTrue(unit.removeSupportMount(mount));

        mount = unit.mountSupport(Blocks.wave);
        assertNotNull(mount, "quad carries the liquid anchor");
        LiquidSupportAbility lsa = (LiquidSupportAbility) mount.ability;
        LiquidTurret wave = (LiquidTurret) Blocks.wave;
        assertSame(wave.loopSound, lsa.loopSound, "wave loops its spray sound");
        assertSame(wave.shootEffect, lsa.shootEffect, "wave keeps its muzzle effect");
        assertTrue(unit.removeSupportMount(mount));
    }

    @Test
    void repairTowerModuleCarriesItsFieldVisuals(){
        Unit unit = UnitTypes.quad.create(Team.sharded);
        SupportMount tower = unit.mountSupport(Blocks.unitRepairTower);
        assertNotNull(tower);
        RepairFieldAbility field = (RepairFieldAbility) tower.ability;
        RepairTower repairTower = (RepairTower) Blocks.unitRepairTower;
        assertEquals(repairTower.range, field.visualRange, 0.001f);
        assertSame(repairTower.glow, field.glowRegion, "the tower's glow sprite travels with the module");
        assertTrue(field.circleStroke > 0f && field.squareRad > 0f, "ring and square parameters are copied");
        unit.removeSupportMount(tower);
    }

    /** The hull sprite must read the ability warmup and draw the block's active overlays. */
    @Test
    void hullSpritesUseTheAbilityWarmup() throws Exception{
        File root = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && root != null && !new File(root, "core/src").isDirectory(); i++){
            root = root.getParentFile();
        }
        assumeTrue(root != null && new File(root, "core/src").isDirectory(), "core source not reachable");

        String mount = Files.readString(new File(root, "core/src/orbital/entities/units/SupportMount.java").toPath());
        assertTrue(mount.contains("ability.feedback()"), "the mount samples the ability's running strength");
        assertTrue(mount.contains("feedbackWarmup"), "the warmup survives between ticks");

        String type = Files.readString(new File(root, "core/src/orbital/type/UnitType.java").toPath());
        assertTrue(type.contains("mend.topRegion"), "the mender's top glows while healing");
        assertTrue(type.contains("drive.topRegion"), "the overdrive top glows while boosting");
        assertTrue(type.contains("force.topRegion"), "the shield top glows under stress");

        String beam = Files.readString(new File(root, "core/src/orbital/entities/abilities/RepairBeamAbility.java").toPath());
        assertTrue(beam.contains("control.sound.loop(beamSound"), "the repair beam loops its sound while healing");
        assertTrue(beam.contains("Drawf.laser(laser"), "the repair beam draws the block's laser layers");

        String driver = Files.readString(new File(root, "core/src/orbital/entities/abilities/MassDriverAbility.java").toPath());
        assertTrue(driver.contains("Effect.shake(shake"), "launching plays the block's shake");
        assertTrue(driver.contains("receiveSound.at"), "the catch plays the block's receive sound");
    }
}
