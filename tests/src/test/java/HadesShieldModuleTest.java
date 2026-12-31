import arc.util.*;
import orbital.content.*;
import orbital.entities.*;
import orbital.entities.abilities.*;
import orbital.entities.bullet.*;
import orbital.entities.units.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.ui.dialogs.TurretLoadoutDialog;
import orbital.world.*;
import orbital.world.blocks.defense.*;
import orbital.world.meta.Stat;
import org.junit.jupiter.api.*;

import java.nio.file.*;
import java.util.HashSet;
import java.util.Properties;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Specialized force-projector modules for ships.
 *
 * <p>Every copy must be listed as a force module, mount its own {@link HadesShieldAbility} and
 * behave like the shield it reproduces: alpha immunity with cooldown, impulse only while moving,
 * regenerating after a quiet period, omega holding its charge, blast absorbing only area damage,
 * mirror reflecting absorbed damage, ally protecting the wing (not the carrier) and motion
 * absorbing a fixed share while moving.</p>
 */
public class HadesShieldModuleTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach
    void map(){
        world.resize(96, 96);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
    }

    /**
     * Spawns a live unit. The headless rules have no core, so the unit-cap check in {@code add()}
     * flags the fresh hull as dead; healing it puts it back in the same state a real battle uses.
     */
    private static Unit spawnAlive(UnitType type, Team team, float x, float y){
        Unit unit = type.spawn(team, x, y);
        unit.heal();
        return unit;
    }

    /** a heavy hull with a force anchor */
    private static Unit carrier(){
        Unit unit = spawnAlive(UnitTypes.quad, Team.sharded, 384f, 384f);
        state.teams.updateTeamStats();
        return unit;
    }

    private static Unit allyOf(Unit carrier, float offsetX){
        Unit ally = spawnAlive(UnitTypes.mono, Team.sharded, carrier.x + offsetX, carrier.y);
        state.teams.updateTeamStats();
        return ally;
    }

    private static Unit enemyOf(Unit carrier, float offsetX){
        Unit enemy = spawnAlive(UnitTypes.mono, Team.crux, carrier.x + offsetX, carrier.y);
        state.teams.updateTeamStats();
        return enemy;
    }

    private static Block blockOf(HadesShield kind){
        return content.block(kind.blockName());
    }

    private static void tick(SupportMount mount, Unit unit, float ticks){
        float delta = Time.delta;
        try{
            Time.delta = ticks;
            mount.update(unit);
        }finally{
            Time.delta = delta;
        }
    }

    private static void tickN(SupportMount mount, Unit unit, int ticks){
        for(int i = 0; i < ticks; i++) tick(mount, unit, 1f);
    }

    /** a stationary enemy bullet sitting inside the shield polygon */
    private static Bullet enemyBullet(Unit target, float offsetX){
        Bullet b = Bullets.placeholder.create(null, Team.crux, target.x + offsetX, target.y, 0f, 0f, 1f);
        Groups.bullet.updatePhysics();
        return b;
    }

    private static boolean hasBullet(Bullet b){
        return Groups.bullet.contains(x -> x == b);
    }

    private static void cleanup(Unit... units){
        for(Unit u : units){
            if(u != null) u.remove();
        }
        state.teams.updateTeamStats();
        Groups.unit.update();
    }

    @Test
    void eachShieldMovesAndHasItsOwnImpactGeometry(){
        var shapes = new HashSet<java.util.List<Float>>();
        try(var probe = new ShieldDrawProbe()){
            for(HadesShield kind : HadesShield.values()){
                Unit unit = carrier();
                try{
                    unit.vel.set(2f, 0f);
                    SupportMount mount = unit.mountSupport(blockOf(kind));
                    var field = (HadesShieldAbility)mount.ability;
                    tickN(mount, unit, 60);
                    // Use the same radius, time and contact point for every variant.
                    field.radius = 90f;
                    assertNotEquals(probe.frame(field, unit, 0f, false), probe.frame(field, unit, 30f, false), kind.name());
                    field.impact.hit(field, unit, unit.x + 45f, unit.y);
                    var pulse = field.impact.pulses[0];
                    pulse.radius = 90f;
                    pulse.age = 5f;
                    var initial = probe.frame(field, unit, 30f, true);
                    assertTrue(shapes.add(initial), kind.name());
                    pulse.age = 16f;
                    assertNotEquals(initial, probe.frame(field, unit, 30f, true), kind.name());
                }finally{
                    cleanup(unit);
                }
            }
        }
    }

    @Test
    void directHitsTriggerOnePulseAndRechargeDoesNotRetriggerIt(){
        for(Block block : new Block[]{Blocks.forceProjector, Blocks.forceProjectorAlpha,
            Blocks.forceProjectorImpulse, Blocks.forceProjectorOmega, Blocks.forceProjectorRegenerating, Blocks.forceProjectorMirror}){
            Unit unit = carrier();
            try{
                SupportMount mount = unit.mountSupport(block);
                ForceFieldAbility field = (ForceFieldAbility)mount.ability;
                unit.vel.set(2f, 0f);
                tickN(mount, unit, 60);
                ShieldImpact.Pulse[] pulses = field.impact.pulses;
                assertEquals(ShieldImpact.duration, pulses[0].age, block.name);
                unit.damagePierce(10f);
                tick(mount, unit, 1f);
                assertEquals(0f, pulses[0].age, block.name);
                assertTrue(pulses[0].radius > field.radius * 0.9f);
                tickN(mount, unit, 25);
                assertEquals(ShieldImpact.duration, pulses[0].age);
                assertEquals(ShieldImpact.duration, pulses[1].age);
                unit.vel.setZero();
                tickN(mount, unit, 2);
                assertEquals(ShieldImpact.duration, pulses[0].age, "stopping is not a hit");
            }finally{
                cleanup(unit);
            }
        }
    }

    @Test
    void blastUsesExplosionOriginAndBoundsSimultaneousPulses(){
        Unit unit = carrier();
        try{
            SupportMount mount = unit.mountSupport(Blocks.forceProjectorBlast);
            HadesShieldAbility field = (HadesShieldAbility)mount.ability;
            tickN(mount, unit, 30);
            unit.damage(20f);
            tick(mount, unit, 1f);
            assertEquals(ShieldImpact.duration, field.impact.pulses[0].age);
            for(int i = 0; i < 15; i++){
                HadesShieldAbility.absorbArea(unit, 1f, unit.x, unit.y + 40f);
            }
            assertEquals(90f, field.impact.pulses[0].angle, 0.1f);
            assertEquals(ShieldImpact.duration, field.impact.pulses[1].age);
            assertEquals(field.scaledMax(unit) - 15f, field.pool(), 0.001f);
            tickN(mount, unit, 6);
            HadesShieldAbility.absorbArea(unit, 1f, unit.x + 40f, unit.y);
            assertEquals(0f, field.impact.pulses[1].age);
            assertEquals(0f, field.impact.pulses[1].angle, 0.1f);
        }finally{
            cleanup(unit);
        }
    }

    @Test
    void copiesAreListedAsForceModules(){
        for(HadesShield kind : HadesShield.values()){
            Block block = blockOf(kind);
            assertNotNull(block, kind.blockName() + " must exist");
            assertTrue(block instanceof HadesShieldProjector, kind.blockName() + " is a force-projector copy");
            assertEquals(kind, ((HadesShieldProjector)block).kind);
            assertEquals(SupportModuleCategory.force, SupportModuleCategory.of(block), kind.blockName() + " must be a force module");
            assertTrue(block.moduleOnly, kind.blockName() + " must stay in the module catalogue");
            assertEquals(ModuleTiers.of(Blocks.forceProjector), ModuleTiers.of(block), kind.blockName() + " follows the force projector tier");
            assertNotNull(block.localizedName);
            assertTrue(TurretLoadoutDialog.supportCatalogEligible(block, UnitTypes.quad),
                kind.blockName() + " must be offered on a hull with a force anchor");
        }
    }

    @Test
    void shieldNamesAndDescriptionsAreDistinctInEachLanguage() throws Exception{
        for(String file : new String[]{"bundles/bundle.properties", "bundles/bundle_pt_BR.properties", "bundles/bundle_pt_PT.properties"}){
            Properties bundle = new Properties();
            try(var reader = Files.newBufferedReader(Path.of(file))){
                bundle.load(reader);
            }
            var names = new HashSet<String>();
            var descriptions = new HashSet<String>();
            for(HadesShield kind : HadesShield.values()){
                String key = "block." + kind.blockName();
                String name = bundle.getProperty(key + ".name", "").strip();
                String description = bundle.getProperty(key + ".description", "").strip();
                assertTrue(!name.isBlank() && names.add(name), "missing or repeated name for " + key + " in " + file);
                assertTrue(!description.isBlank() && descriptions.add(description),
                    "missing or repeated description for " + key + " in " + file);
                assertFalse(description.contains("Visual:"), "art notes in " + key + " in " + file);
            }
        }
    }

    @Test
    void infoShowsShipShieldStatsWithoutBuildingBoosts(){
        for(HadesShield kind : HadesShield.values()){
            var stats = blockOf(kind).computeStats().toMap();
            var function = stats.get(Stat.shieldHealth.category);
            assertFalse(stats.containsKey(Stat.powerUse.category), kind.name());
            if(kind == HadesShield.motion){
                assertNull(function, "a passive damage reduction has no pool, radius or recharge");
                continue;
            }
            boolean timed = kind == HadesShield.alpha || kind == HadesShield.omega;
            assertTrue(function.containsKey(Stat.shieldHealth), kind.name());
            assertTrue(function.containsKey(Stat.range), kind.name());
            assertEquals(timed, function.containsKey(Stat.cooldownTime), kind.name());
            assertEquals(!timed, function.containsKey(Stat.regenerationRate), kind.name());
        }
    }

    @Test
    void eachCopyHasItsOwnIconSprite(){
        for(HadesShield kind : HadesShield.values()){
            Block block = blockOf(kind);
            assertTrue(block.fullOverride == null || block.fullOverride.isEmpty(),
                kind.blockName() + " must not reuse the force-projector icon override");
            assertTrue(Files.exists(Path.of("../assets-raw/sprites/blocks/defense/" + kind.blockName() + ".png")),
                kind.blockName() + " must have its own sprite");
        }
    }

    @Test
    void eachCopyMountsItsOwnShield(){
        for(HadesShield kind : HadesShield.values()){
            Unit unit = carrier();
            try{
                SupportMount mount = unit.mountSupport(blockOf(kind));
                assertNotNull(mount, kind.blockName() + " must mount on quad");
                assertTrue(mount.ability instanceof HadesShieldAbility, kind.blockName() + " must build a HadesShieldAbility");
                assertEquals(kind, ((HadesShieldAbility)mount.ability).kind);
                assertTrue(mount.ability instanceof ForceFieldAbility, kind.blockName() + " stays a force field module");
                //one force module per hull: the copies compete with the original
                assertNull(unit.mountSupport(Blocks.forceProjector), "a hull carries one force module at a time");
            }finally{
                cleanup(unit);
            }
        }
    }

    @Test
    void alphaIsTemporaryImmunityWithCooldown(){
        Unit unit = carrier();
        try{
            SupportMount mount = unit.mountSupport(blockOf(HadesShield.alpha));
            assertNotNull(mount);
            HadesShieldAbility ability = (HadesShieldAbility)mount.ability;
            tickN(mount, unit, 40);
            float full = ability.scaledMax(unit);
            assertEquals(full, unit.shield, 0.01f, "alpha starts with its immunity pool full");

            Bullet b = enemyBullet(unit, 20f);
            tick(mount, unit, 1f);
            assertFalse(hasBullet(b), "alpha absorbs bullets while the window is open");
            assertTrue(unit.shield < full, "absorbing spends the immunity pool");

            //depleted early: cooldown runs with the field down
            unit.shield = 0f;
            tick(mount, unit, 1f);
            tickN(mount, unit, 60);
            assertEquals(0f, unit.shield, 0.001f, "alpha stays down during its cooldown");

            //cooldown ends: the immunity comes back full
            tickN(mount, unit, (int)ability.cooldownTime + 2);
            assertEquals(full, unit.shield, 0.01f, "alpha returns full after the cooldown");
        }finally{
            cleanup(unit);
        }
    }

    @Test
    void alphaWindowExpiresOnItsOwn(){
        Unit unit = carrier();
        try{
            SupportMount mount = unit.mountSupport(blockOf(HadesShield.alpha));
            HadesShieldAbility ability = (HadesShieldAbility)mount.ability;
            tickN(mount, unit, (int)ability.activeTime + 2);
            assertEquals(0f, unit.shield, 0.001f, "the immunity window must expire even without damage");
        }finally{
            cleanup(unit);
        }
    }

    @Test
    void omegaHoldsItsChargeUntilDepleted(){
        Unit unit = carrier();
        try{
            SupportMount mount = unit.mountSupport(blockOf(HadesShield.omega));
            HadesShieldAbility ability = (HadesShieldAbility)mount.ability;
            tick(mount, unit, 1f);
            float full = ability.scaledMax(unit);

            unit.shield = full * 0.5f;
            tickN(mount, unit, 30);
            assertEquals(full * 0.5f, unit.shield, 0.01f, "omega holds its charge while partially damaged");

            unit.shield = 0f;
            tick(mount, unit, 1f);
            tickN(mount, unit, 30);
            assertEquals(0f, unit.shield, 0.001f, "omega rebuilds only after its cooldown");
            tickN(mount, unit, (int)ability.omegaCooldown + 2);
            assertEquals(full, unit.shield, 0.01f, "omega returns full after the cooldown");
        }finally{
            cleanup(unit);
        }
    }

    @Test
    void regeneratingWaitsForAQuietPeriod(){
        Unit unit = carrier();
        try{
            SupportMount mount = unit.mountSupport(blockOf(HadesShield.regenerating));
            HadesShieldAbility ability = (HadesShieldAbility)mount.ability;
            tick(mount, unit, 1f);
            float full = ability.scaledMax(unit);

            unit.shield = full * 0.5f;
            tickN(mount, unit, 30);
            assertEquals(full * 0.5f, unit.shield, 0.01f, "regenerating must wait before refilling");

            tickN(mount, unit, (int)ability.regenDelay + 30);
            assertTrue(unit.shield > full * 0.5f, "regenerating refills after the quiet period");
        }finally{
            cleanup(unit);
        }
    }

    @Test
    void impulseOnlyRunsWhileMoving(){
        Unit unit = carrier();
        Unit enemy = enemyOf(unit, 40f);
        try{
            SupportMount mount = unit.mountSupport(blockOf(HadesShield.impulse));
            HadesShieldAbility ability = (HadesShieldAbility)mount.ability;

            tickN(mount, unit, 10);
            assertEquals(0f, unit.shield, 0.001f, "impulse is off while the hull is still");
            assertTrue(ability.feedback() < 0.05f, "impulse field stays closed while stopped");

            float enemyHealth = enemy.health;
            unit.vel.set(2f, 0f);
            tickN(mount, unit, 60);
            assertTrue(unit.shield > 0f, "impulse fills while the hull moves");
            assertTrue(unit.hasEffect(SupportEffects.impulseBoost), "impulse grants its speed boost");
            assertTrue(ability.feedback() > 0.5f, "impulse field opens while moving");
            assertTrue(enemy.health < enemyHealth, "impulse burns enemies in range");

            unit.vel.setZero();
            tickN(mount, unit, 5);
            assertEquals(0f, unit.shield, 0.001f, "impulse collapses when the hull stops");
        }finally{
            cleanup(enemy, unit);
        }
    }

    @Test
    void blastAbsorbsOnlyAreaDamage(){
        Unit unit = carrier();
        Unit ally = allyOf(unit, 40f);
        Bullet bullet = null;
        try{
            SupportMount mount = unit.mountSupport(blockOf(HadesShield.blast));
            HadesShieldAbility ability = (HadesShieldAbility)mount.ability;
            tickN(mount, unit, 5);
            assertEquals(0f, unit.shield, 0.001f, "blast uses its own pool, not the shared hull shield");

            float pool0 = ability.pool();
            float hpUnit = unit.health, hpAlly = ally.health;
            Damage.damage(Team.crux, unit.x, unit.y, 60f, 200f, false, true, false);
            assertEquals(hpUnit, unit.health, 0.01f, "blast absorbs area damage on the carrier");
            assertEquals(hpAlly, ally.health, 0.01f, "blast absorbs area damage on the ally in range");
            assertTrue(ability.pool() < pool0, "absorbing area damage spends the blast pool");

            float poolAfter = ability.pool();
            unit.damage(100f);
            assertTrue(unit.health < hpUnit, "blast does not absorb direct damage");
            assertEquals(poolAfter, ability.pool(), 0.01f, "direct damage does not spend the blast pool");

            //bullets are direct fire: the blast field does not intercept them
            bullet = enemyBullet(unit, 20f);
            tick(mount, unit, 1f);
            assertTrue(hasBullet(bullet), "blast must not absorb bullets");
        }finally{
            if(bullet != null) bullet.remove();
            cleanup(ally, unit);
        }
    }

    @Test
    void mirrorReflectsAbsorbedDamage(){
        Unit unit = carrier();
        Unit enemy = enemyOf(unit, 50f);
        try{
            SupportMount mount = unit.mountSupport(blockOf(HadesShield.mirror));
            HadesShieldAbility ability = (HadesShieldAbility)mount.ability;
            tickN(mount, unit, 40);
            float full = ability.scaledMax(unit);

            float hpEnemy = enemy.health;
            Bullet b = enemyBullet(unit, 20f);
            tick(mount, unit, 1f);
            assertFalse(hasBullet(b), "mirror absorbs the bullet");
            assertEquals(0f, ability.impact.pulses[0].age);
            assertEquals(20f, ability.impact.pulses[0].reach, 0.1f);
            assertTrue(unit.shield < full, "mirror spends its pool");
            assertTrue(enemy.health < hpEnemy, "mirror reflects absorbed bullet damage to enemies in range");

            float hpEnemy2 = enemy.health;
            unit.damage(40f);
            tick(mount, unit, 1f);
            assertTrue(enemy.health < hpEnemy2, "mirror reflects damage taken by the pool");
        }finally{
            cleanup(enemy, unit);
        }
    }

    @Test
    void allyShieldProtectsAlliesButNotTheCarrier(){
        Unit unit = carrier();
        Unit ally = allyOf(unit, 50f);
        try{
            SupportMount mount = unit.mountSupport(blockOf(HadesShield.ally));
            HadesShieldAbility ability = (HadesShieldAbility)mount.ability;
            tickN(mount, unit, 40);
            assertEquals(0f, unit.shield, 0.001f, "ally shield keeps its own pool");

            float pool0 = ability.pool();
            float hpAlly = ally.health, hpUnit = unit.health;

            ally.damage(100f);
            assertEquals(50f, ability.impact.pulses[0].reach, 0.1f);
            assertEquals(hpAlly, ally.health, 0.01f, "the ally in range is protected");
            assertTrue(ability.pool() < pool0, "protecting the ally spends the ally pool");

            float pool1 = ability.pool();
            unit.damage(100f);
            assertTrue(unit.health < hpUnit, "the carrier is not protected by its own Ally Shield");
            assertEquals(pool1, ability.pool(), 0.01f, "the carrier hit does not spend the ally pool");

            Bullet b = Bullets.placeholder.create(null, Team.crux, ally.x, ally.y, 0f, 0f, 1f);
            Groups.bullet.updatePhysics();
            float pool2 = ability.pool();
            tick(mount, unit, 1f);
            assertFalse(hasBullet(b), "the ally shield absorbs bullets around the ally");
            assertTrue(ability.pool() < pool2, "absorbing the bullet spends the ally pool");
        }finally{
            cleanup(ally, unit);
        }
    }

    @Test
    void motionShieldAbsorbsAFixedShareWhileMoving(){
        Unit unit = carrier();
        try{
            SupportMount mount = unit.mountSupport(blockOf(HadesShield.motion));
            HadesShieldAbility ability = (HadesShieldAbility)mount.ability;
            tickN(mount, unit, 2);
            assertEquals(0f, unit.shield, 0.001f, "motion shield is passive: no shared pool");
            assertTrue(ability.feedback() < 0.05f, "motion field is closed while stopped");

            float hp0 = unit.health;
            unit.damage(200f);
            float stillLoss = hp0 - unit.health;
            assertEquals(ShieldImpact.duration, ability.impact.pulses[0].age);
            assertTrue(stillLoss > 0f, "a stopped hull takes the full hit");

            unit.health = unit.maxHealth;
            unit.vel.set(2f, 0f);
            tickN(mount, unit, 30);
            assertTrue(ability.feedback() > 0.5f, "motion field opens while moving");
            float hp1 = unit.health;
            unit.damage(200f);
            float moveLoss = hp1 - unit.health;
            assertEquals(0f, ability.impact.pulses[0].age);
            assertTrue(moveLoss < stillLoss, "motion shield absorbs part of the hit while moving");
            assertEquals(stillLoss * (1f - ability.absorbPct), moveLoss, 0.5f, "the absorbed share is fixed");
        }finally{
            cleanup(unit);
        }
    }
}
