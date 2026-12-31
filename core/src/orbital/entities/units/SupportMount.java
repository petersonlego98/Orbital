package orbital.entities.units;

import orbital.content.*;
import orbital.entities.abilities.*;
import orbital.entities.abilities.AimingModule;
import orbital.game.ModuleLevels;
import orbital.gen.Unit;
import orbital.type.*;
import orbital.world.Block;
import orbital.world.blocks.defense.*;
import orbital.world.blocks.defense.turrets.*;
import orbital.world.blocks.distribution.MassDriver;
import orbital.world.blocks.production.*;
import orbital.world.blocks.units.RepairTower;
import orbital.world.blocks.units.RepairTurret;

import arc.math.Mathf;
import arc.util.Time;

import static orbital.Vars.tilesize;

/**
 * Runtime-only dorsal support module: its physical anchor plus the gameplay effect it drives.
 *
 * <p>The effect is recreated from the mounted block's real parameters and never synchronized.
 * {@link orbital.game.UnitModulesSave} saves which block is mounted and its switches.</p>
 *
 * <p>{@link #visualScale} is a drawing-only multiplier. {@link #footprint()} still reports the
 * full, unscaled block footprint used by every compatibility and overlap check.</p>
 *
 * <p>{@link #active} gates the effect only. A deactivated module stays mounted, keeps its
 * anchor, keeps occupying its category and still blocks a second module of that type; the
 * bottom HUD toggles it without touching the loadout, budget or serialization.</p>
 */
public class SupportMount{
    public final Block block;
    public final SupportModuleCategory category;
    public final int anchorIndex;
    /** hull-local position, in world units */
    public final float x, y;
    /** visual-only sprite scale, in (0, 1]; resolved from the hull and its anchor at mount time */
    public final float visualScale;

    /**
     * Whether the effect picks its own target. True for every support module except the
     * liquid jets ({@code wave} and {@code tsunami}): those are piloted weapons, so the jet
     * fires only while the hull is firing and toward the hull's aim point (mouse on desktop,
     * tap/stick aim on mobile), exactly like the rest of the pilot's fire control.
     *
     * <p>The liquid category therefore starts on manual targeting; every other category starts
     * on auto-targeting, because a dorsal module reproduces the block it comes from and the
     * block acts on its own. The pilot can still switch the aim mode to automatic from the
     * loadout dialog, and then the effect picks its own target inside its range and filters.</p>
     *
     * <p>Toggleable from the loadout dialog while the module stays installed; it never
     * changes {@link #active}, the anchor or the footprint.</p>
     */
    public boolean autoTarget = true;

    /** Gameplay effect driven each frame. Transient by ownership, never written to saves or sync. */
    public transient Ability ability;

    /**
     * Drill modules only ({@link MiningModuleAbility}): rotator spin accumulated while the
     * carrier's laser actually cuts, and the warmup fade of the heat/glow sprites. Both are
     * drawing-only state, transient like the ability itself.
     */
    public transient float drillSpin, drillWarmup;

    /**
     * Generic running strength 0..1 reported by the ability (beam pulling, field pulsing,
     * jet firing, shield up...). Drives the hull sprite warmups; transient like the ability.
     */
    public transient float feedbackWarmup;

    /**
     * Whether the effect is running. Toggled from the bottom HUD; the mount stays installed,
     * keeps its anchor and keeps occupying its category.
     */
    public boolean active = true;

    /** @return whether this module has a meaningful on/off control (active weapons and launchers). */
    public boolean toggleable(){
        return category == SupportModuleCategory.liquid
            || category == SupportModuleCategory.pointDefense
            || category == SupportModuleCategory.transport
            || category == SupportModuleCategory.tractor;
    }

    /** @return whether this module has a reload/cooldown bar to show. */
    public boolean hasCooldown(){
        return ability != null && ability.cooldownFraction() >= 0f;
    }

    /** @return reload progress in 0..1, or 0 when the module has no cooldown. */
    public float cooldownFraction(){
        float fraction = ability == null ? -1f : ability.cooldownFraction();
        return fraction < 0f ? 0f : Mathf.clamp(fraction);
    }

    public SupportMount(Block block, SupportModuleCategory category, int anchorIndex, float x, float y){
        this(block, category, anchorIndex, x, y, 1f);
    }

    public SupportMount(Block block, SupportModuleCategory category, int anchorIndex, float x, float y, float visualScale){
        this.block = block;
        this.category = category;
        this.anchorIndex = anchorIndex;
        this.x = x;
        this.y = y;
        this.visualScale = visualScale > 0f ? Math.min(1f, visualScale) : 1f;
        //every module aims by itself, except the liquid jets: wave and tsunami are piloted
        //weapons, so the pilot's fire control is their trigger (see LiquidSupportAbility).
        //An AI hull has no fire control, so those modules keep their own target there and
        //never sit dead on a wave ship.
        this.autoTarget = category != SupportModuleCategory.liquid;
        this.ability = createAbility(block);
        applyModuleLevel(block);
        //the effect keeps its own copy of the aim mode, so both start on the same value
        if(ability instanceof LiquidSupportAbility liquid) liquid.autoTarget = this.autoTarget;
        //a module that aims like its block needs to know where it sits on the hull, or its
        //turret would turn around the carrier's centre and its shot would leave from there
        if(ability instanceof AimingModule aim) aim.anchor(x, y);
        //field-visual modules anchor their ring/glow to the dock instead of the hull centre
        if(ability instanceof RepairFieldAbility field) field.setAnchor(x, y);
    }

    /** Applies the module level to this mount's own ability; never writes shared content. */
    private void applyModuleLevel(Block block){
        int level = ModuleLevels.level(block.name);
        float combat = ModuleLevels.combat(level);
        float capacity = ModuleLevels.capacity(level);
        float tempo = ModuleLevels.tempo(level);

        if(ability instanceof RepairFieldAbility a){
            a.amount *= combat;
            a.reload /= tempo;
        }else if(ability instanceof RepairBeamAbility a){
            a.repairSpeed *= combat;
            a.retargetTime /= tempo;
        }else if(ability instanceof ShockwaveAbility a){
            a.bulletDamage *= combat;
            a.reload /= tempo;
        }else if(ability instanceof TractorAbility a){
            a.damage *= combat;
        }else if(ability instanceof PointDefenseAbility a){
            a.bulletDamage *= combat;
            a.reload /= tempo;
        }else if(ability instanceof MassDriverAbility a){
            a.launchMax = Math.max(1, Mathf.round(a.launchMax * capacity));
            a.reload /= tempo;
        }else if(ability instanceof StatusFieldAbility a){
            a.duration *= tempo;
            a.reload /= tempo;
        }else if(ability instanceof ForceFieldAbility a){
            a.max *= combat;
        }else if(ability instanceof StorageModuleAbility a){
            //item and liquid capacity grow with the storage curve, like every module buffer
            a.applyLevel(level);
        }
    }

    /** Rebuilds this mount's ability so a finished level-up takes effect immediately. */
    public void refreshAbility(){
        Ability previous = ability;
        ability = createAbility(block);
        applyModuleLevel(block);
        //a level-up rebuilds the effect: a liquid bay keeps what it was carrying
        if(ability instanceof StorageModuleAbility storage && previous instanceof StorageModuleAbility old){
            storage.takeContents(old);
        }
        if(ability instanceof LiquidSupportAbility liquid) liquid.autoTarget = this.autoTarget;
        if(ability instanceof AimingModule aim) aim.anchor(x, y);
        if(ability instanceof RepairFieldAbility field) field.setAnchor(x, y);
    }

    /** @return the square physical footprint side length, in world units. Never scaled. */
    public float footprint(){
        return DorsalGeometry.footprint(block.size);
    }

    /** Native sprite side in atlas pixels, with a deterministic fallback for headless runs. */
    public float regionPx(){
        if(block.region != null && block.region.found()){
            return Math.max(1f, Math.max(block.region.width, block.region.height));
        }
        return Math.max(1f, block.size * TurretSlot.pxTile);
    }

    /** @return the drawn sprite width in world units, at the game's standard sprite scale. */
    public float visualWidth(){
        return regionPx() * visualScale / DorsalGeometry.pixelsPerWorldUnit();
    }

    /** @return the drawn sprite width as a fraction of this hull's drawn width. */
    public float visualWidthFraction(UnitType type){
        if(type == null) return 1f;
        float hullPx = (float)Math.sqrt(type.spriteArea());
        return hullPx > 0f ? regionPx() * visualScale / hullPx : 1f;
    }

    /**
     * Turns the effect on/off while keeping the module installed. Deactivating releases the
     * shared shield pool; reactivating reinitializes it from the block's real parameters.
     * A no-op when the state is unchanged, so a HUD click is safe to repeat.
     */
    public void setActive(Unit unit, boolean value){
        if(active == value) return;

        active = value;
        if(active){
            created(unit);
        }else{
            removed(unit);
        }
    }

    /** Initializes shared unit state owned by this effect (for example a shield pool). */
    public void created(Unit unit){
        if(active && ability != null && unit != null){
            ability.created(unit);
            if(ability instanceof ForceFieldAbility field) field.impact = new ShieldImpact(unit);
        }
    }

    /**
     * Switches the module between aiming by itself and being piloted, keeping it installed.
     * The effect follows the flag: the liquid jet of {@code wave} and {@code tsunami} reads
     * its own copy, so both are updated here - never one without the other.
     */
    public void setAutoTarget(boolean value){
        autoTarget = value;
        if(ability instanceof LiquidSupportAbility liquid) liquid.autoTarget = value;
    }

    /** Ticks the effect. Called from the unit's per-frame update, alongside weapon mounts. */
    public void update(Unit unit){
        //drill modules animate with the carrier's laser: the bit spins and the heat glow
        //follows the mining state, exactly like DrillBuild/BeamDrillBuild warmup
        if(active && ability instanceof MiningModuleAbility && unit != null){
            boolean mining = unit.mining();
            drillWarmup = Mathf.lerpDelta(drillWarmup, mining ? 1f : 0f, 0.1f);
            if(mining) drillSpin += Time.delta;
        }
        if(active && ability != null && unit != null){
            feedbackWarmup = Mathf.lerpDelta(feedbackWarmup, ability.feedback(), 0.1f);
            ForceFieldAbility field = ability instanceof ForceFieldAbility projector ? projector : null;
            ShieldImpact impact = field == null ? null : field.impact;
            if(impact != null) impact.update(field, unit);
            ability.update(unit);
            if(impact != null) impact.sample(unit);
        }else if(ability != null){
            feedbackWarmup = Mathf.lerpDelta(feedbackWarmup, 0f, 0.1f);
        }
    }

    /** Draws the effect with the same convention as native abilities. */
    public void draw(Unit unit){
        if(active && ability != null && unit != null){
            ability.draw(unit);
            if(ability instanceof ForceFieldAbility field && field.impact != null){
                orbital.graphics.ShieldImpactDraw.draw(field, unit);
            }
        }
    }

    /** Releases shared unit state when the module is removed or deactivated. */
    public void removed(Unit unit){
        if(!(ability instanceof ForceFieldAbility) || unit == null) return;

        //unit.shield is shared state: never clear a pool owned by a native ability or by
        //another active installed force module.
        if(orbital.game.BattleRoyaleMode.nativeSupport(unit.type, SupportModuleCategory.force)) return;
        if(unit.supportMounts != null){
            for(SupportMount other : unit.supportMounts){
                if(other != null && other != this && other.active && other.ability instanceof ForceFieldAbility) return;
            }
        }
        unit.shield = 0f;
    }

    /**
     * Builds the unit-scale analogue of a projector block's effect.
     *
     * <p>The original blocks affect buildings and require power/items. Units have neither,
     * so the equivalent area abilities are used instead, with the block's own range, reload,
     * strength, boost multiplier, shield health and shield radius. Phase-fabric boosts are
     * intentionally not applied, since units have no item/power inventory.</p>
     *
     * <p>The repair modules heal <b>flying</b> units and damaged allied <b>buildings</b>:
     * a dorsal repair field belongs to an air hull, so it serves the wing the carrier flies
     * with, while still patching the base it is defending.</p>
     */
    private static Ability createAbility(Block block){
        if(SupportModuleCategory.isStorage(block)){
            //container/vault: item capacity; liquid-container/liquid-tank: a liquid bay
            return new StorageModuleAbility(block);
        }

        if(block instanceof MendProjector mend){
            //block: heals buildings for healPercent% of max health every reload ticks
            //unit analogue: the same percentage over allied air units and constructions
            RepairFieldAbility field = new RepairFieldAbility(0f, mend.reload, mend.range, mend.healPercent);
            field.airOnly = true;
            field.buildings = true;
            //the block's pulse sound, copied with its real volume
            field.sound = mend.mendSound;
            field.soundVolume = mend.mendSoundVolume;
            return field;
        }

        if(block instanceof RepairTurret repair){
            //block: repairs the closest unit at repairSpeed hp per tick inside repairRadius,
            //with a beam of beamWidth; a repair-turret also accepts coolant and heals faster,
            //so the module draws that coolant from the hull pool the same way
            RepairBeamAbility beam = new RepairBeamAbility(repair.repairRadius, repair.repairSpeed, repair.beamWidth);
            beam.airOnly = true;
            beam.buildings = true;
            beam.coolant = ModuleSupplies.coolant(repair);
            beam.coolantMultiplier = repair.acceptCoolant ? repair.coolantMultiplier : 0f;
            //the block's beam sound, coolant spark and two-layer laser, copied so the module
            //repairs with the same feedback as the turret
            beam.beamSound = repair.ambientSound;
            beam.beamSoundVolume = repair.ambientSoundVolume;
            beam.coolEffect = repair.coolEffect;
            beam.laser = repair.laser;
            beam.laserEnd = repair.laserEnd;
            beam.laserTop = repair.laserTop;
            beam.laserTopEnd = repair.laserTopEnd;
            beam.laserTopColor = repair.laserTopColor;
            beam.pulseRadius = repair.pulseRadius;
            beam.pulseStroke = repair.pulseStroke;
            beam.muzzleLength = repair.length;
            //the block's beam is aimed, not a turning turret, so the module's turret tracks
            //about as fast as the beam can be re-pointed
            beam.rotateSpeed = 45f;
            return beam;
        }

        if(block instanceof RegenProjector regen){
            //block: heals buildings for healPercent% of max health every frame inside range
            //unit analogue: the same percentage per frame over allied air units and constructions
            RepairFieldAbility field = new RepairFieldAbility(0f, 1f, regen.range * tilesize, regen.healPercent);
            field.airOnly = true;
            field.buildings = true;
            field.activeEffect = regen.effect;
            //the block loops its regen hum while running; the module keeps the same loop
            field.ambientLoop = regen.ambientSound;
            field.ambientLoopVolume = regen.ambientSoundVolume;
            return field;
        }

        if(block instanceof ShockwaveTower shock){
            //block: clears enemy bullets in an area with damage falloff by target count
            //unit analogue: the same pulse centred on the carrier
            return new ShockwaveAbility(shock.range, shock.reload, shock.bulletDamage, shock.falloffCount,
                shock.shootSound, shock.waveColor, shock.hitEffect, shock.waveEffect, shock.shake);
        }

        if(block instanceof RepairTower tower){
            //block: heals every damaged unit in range by healAmount per tick
            //unit analogue: the same field, refreshed every tick, over flying units and buildings
            RepairFieldAbility field = new RepairFieldAbility(tower.healAmount, 1f, tower.range);
            field.airOnly = true;
            field.buildings = true;
            //the tower's ring, spinning square and additive glow travel with the module
            field.glowRegion = tower.glow;
            field.circleColor = tower.circleColor;
            field.circleStroke = tower.circleStroke;
            field.squareRad = tower.squareRad;
            field.visualRange = tower.range;
            field.glowMag = tower.glowMag;
            field.glowScl = tower.glowScl;
            return field;
        }

        if(block instanceof TractorBeamTurret tractor){
            //block: pulls the closest enemy air unit with force + proximity bonus,
            //damaging it continuously; the same profile, centred on the carrier
            TractorAbility pull = new TractorAbility(tractor.range, tractor.force, tractor.scaledForce, tractor.damage);
            //the block's turret turns at rotateSpeed, so the module's does too
            pull.rotateSpeed = tractor.rotateSpeed;
            //the block loops its beam sound while pulling and draws the textured laser
            pull.pullSound = tractor.shootSound;
            pull.pullSoundVolume = tractor.shootSoundVolume;
            pull.laser = tractor.laser;
            pull.laserStart = tractor.laserStart;
            pull.laserEnd = tractor.laserEnd;
            pull.laserColor = tractor.laserColor;
            return pull;
        }

        if(block instanceof PointDefenseTurret point){
            //block: shoots down the closest hittable enemy bullet every reload ticks
            //with bulletDamage; the same interception, around the carrier
            PointDefenseAbility pd = new PointDefenseAbility(point.range, point.bulletDamage, point.reload);
            //the block's muzzle spark and shot sound fire with every interception
            pd.shootEffect = point.shootEffect;
            pd.shootSound = point.shootSound;
            pd.rotateSpeed = point.rotateSpeed;
            return pd;
        }

        if(block instanceof LiquidTurret liquid){
            //block: sprays a liquid jet at enemies and extinguishes fires; unit analogue:
            //the same jet from the carrier, fed by the hull's chosen liquid
            return LiquidSupportAbility.from(liquid);
        }

        if(block instanceof MassDriver driver){
            //block: launches up to itemCapacity items within range to a linked building;
            //unit analogue: auto-targeting logistics to buildings or allied units
            MassDriverAbility ability = new MassDriverAbility(driver.range, driver.reload, driver.itemCapacity);
            //the block's launch/receive feedback: muzzle effects, sounds, target effect and shake
            ability.shootEffect = driver.shootEffect;
            ability.smokeEffect = driver.smokeEffect;
            ability.receiveEffect = driver.receiveEffect;
            ability.shootSound = driver.shootSound;
            ability.receiveSound = driver.receiveSound;
            ability.shootSoundVolume = driver.shootSoundVolume;
            ability.shake = driver.shake;
            return ability;
        }

        if(block instanceof OverdriveProjector drive){
            //block: applyBoost(speedBoost) to nearby buildings
            //unit analogue: a timed status with the same speed multiplier, applied in the same
            //range and reload; the dome differs by its 2.5x boost and 200-unit range
            StatusEffect status = SupportEffects.forBlock(block);
            if(status == null){
                //modded/renamed projector fallback: no dedicated effect to refresh
                status = StatusEffects.overclock;
            }else{
                //refresh at mount time: JSON patches from mods can change speedBoost after
                //base content was created, so the load-time default may be stale
                status.speedMultiplier = drive.speedBoost;
            }
            StatusFieldAbility field = new StatusFieldAbility(status, drive.reload + 1f, drive.reload, drive.range);
            //the projector loops its circuit hum while boosting; the module keeps the same loop
            field.ambientLoop = drive.ambientSound;
            field.ambientLoopVolume = drive.ambientSoundVolume;
            return field;
        }

        if(block instanceof ForceProjector force){
            //block: polygonal shield with shieldHealth, cooldownNormal regen/tick, radius and sides
            //unit analogue: ForceFieldAbility; cooldown is derived as the time to regen the full pool
            float regen = Math.max(force.cooldownNormal, 0.01f);
            //The ship shield variant determines both the rules and the drawn silhouette.
            ForceFieldAbility field = force instanceof HadesShieldProjector shield
                ? new HadesShieldAbility(force.radius, regen, force.shieldHealth,
                    force.shieldHealth / regen, force.sides, force.shieldRotation, shield.kind)
                : new ForceFieldAbility(force.radius, regen, force.shieldHealth,
                    force.shieldHealth / regen, force.sides, force.shieldRotation);
            //the block's optional coolant shortens shield buildup: copy the same consumer and
            //the liquid-regeneration multiplier so the module can draw it from the hull pool
            field.coolant = ModuleSupplies.coolant(force);
            field.coolantMultiplier = force.cooldownLiquid;
            //the block hums while the shield is up; the module loops the same sound
            field.ambientLoop = force.ambientSound;
            field.ambientLoopVolume = force.ambientSoundVolume;
            return field;
        }

        if(block instanceof Drill || block instanceof BeamDrill){
            //block: drills ore from the ground; the unit already has universal mining, so the
            //module carries over the drill's tier as a speed/range bonus instead of a tier gate
            return new MiningModuleAbility(block);
        }

        return null;
    }
}
