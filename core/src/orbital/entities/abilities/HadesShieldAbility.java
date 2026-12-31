package orbital.entities.abilities;

import arc.audio.*;
import arc.func.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.entities.*;
import orbital.entities.units.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.consumers.ConsumeLiquidBase;

import static orbital.Vars.*;

/**
 * Dorsal force-field module with a specialized shield.
 *
 * <p>Every copy of the force-projector block ({@code force-projector-<kind>}) mounts this
 * ability with its {@link HadesShield kind}. The kind decides both the effect and the drawing:
 * the base class supplies the shared parameters (radius, capacity, regeneration, coolant) while
 * each kind runs its own rules and draws its own silhouette in {@link #draw(Unit)}.</p>
 *
 * <ul>
 *   <li>{@link HadesShield#alpha} - temporary immunity: absorbs everything while the window is
 *       open, then goes on cooldown before coming back full.</li>
 *   <li>{@link HadesShield#impulse} - only while the hull moves: absorbs bullets, grants +50%
 *       speed and burns nearby enemies with continuous area damage; collapses when stopped.</li>
 *   <li>{@link HadesShield#regenerating} - always on; only refills after a quiet period without
 *       taking damage.</li>
 *   <li>{@link HadesShield#omega} - holds its charge until depleted, then rebuilds after a
 *       cooldown; no passive refill while partially damaged.</li>
 *   <li>{@link HadesShield#blast} - own pool that absorbs only area damage for the carrier and
 *       allies in range; direct fire goes straight through.</li>
 *   <li>{@link HadesShield#mirror} - reflects a share of every absorbed hit as area damage to
 *       enemies in range.</li>
 *   <li>{@link HadesShield#ally} - own pool that absorbs damage taken by other friendly units in
 *       range; the activating hull itself is not protected.</li>
 *   <li>{@link HadesShield#motion} - passive: absorbs a fixed share of all damage while moving.</li>
 * </ul>
 */
public class HadesShieldAbility extends ForceFieldAbility{
    /** Variant mounted on this ship. */
    public final HadesShield kind;

    /** Own pool for the kinds that must not touch the shared {@code unit.shield} (blast, ally). */
    protected float pool;
    /** Ticks since the last absorbed hit (regenerating delay). */
    protected float hitTimer;
    /** Phase timer of timed shields (alpha active window/cooldown, omega cooldown). */
    protected float cycleTimer;
    /** True while a timed shield is off/rebuilding. */
    protected boolean cooling;
    /** Last observed unit.shield, used to detect damage absorbed by the shared pool. */
    protected float lastShield;
    /** Reflected damage accumulated for the current tick (mirror). */
    protected float pendingReflect;
    /** Hull carrying this ability; set on creation/update for the area hooks. */
    protected transient Unit owner;

    public static final float alphaCooldownSeconds = 20f, omegaCooldownSeconds = 8f;

    /** Maximum length of the active window, in ticks. */
    public float activeTime = 60f * 12f;
    /** Cooldown after an Alpha window expires or is depleted, in ticks. */
    public float cooldownTime = 60f * alphaCooldownSeconds;
    /** Omega rebuild cooldown, in ticks. */
    public float omegaCooldown = 60f * omegaCooldownSeconds;
    /** Quiet time before the Regenerating Shield starts refilling, in ticks. */
    public float regenDelay = 60f * 6f;
    /** Fixed share of incoming damage absorbed by the Motion Shield while moving. */
    public float absorbPct = 0.4f;
    /** Share of absorbed damage mirrored back by the Mirror Shield. */
    public float reflectPct = 0.6f;
    /** Radius of the Impulse/Mirror area effect (world units). */
    public float auraRadius;
    /** Area damage per second dealt by the Impulse Shield around the hull. */
    public float auraDps = 45f;

    /** Hull speed above which the hull counts as moving (Impulse and Motion shields). */
    public static final float moveThreshold = 0.05f;

    /** Registry of the area shields (blast/ally) whose hooks run from other units' damage. */
    private static final Seq<HadesShieldAbility> fieldShields = new Seq<>();

    //static parameters for the bullet consumers (lambdas must not capture)
    private static HadesShieldAbility paramAbility;
    private static Unit paramUnit;
    private static float paramRad;
    private static Unit allyTarget;
    private static float allyReach;
    private static HadesShieldAbility allyAbility;
    private static Unit allyCarrier;

    private static final Cons<Bullet> absorbConsumer = b -> {
        HadesShieldAbility a = paramAbility;
        Unit u = paramUnit;
        if(a == null || u == null || b.absorbed || b.team == u.team || !b.type.absorbable) return;
        if(u.shield <= 0f) return;
        if(!Intersector.isInRegularPolygon(a.sides, u.x, u.y, paramRad, a.rotation, b.x(), b.y())) return;

        float dmg = b.type().shieldDamage(b);
        if(dmg > 0f && a.impact != null) a.impact.hit(a, u, b.x, b.y);
        a.onAbsorb(u, dmg);
        b.absorb();
        Fx.absorb.at(b);
        a.hitSound.at(b.x, b.y, 1f + Mathf.range(0.1f), a.hitSoundVolume);
    };

    private static final Cons<Bullet> allyConsumer = b -> {
        HadesShieldAbility a = paramAbility;
        Unit carrier = paramUnit;
        Unit other = allyTarget;
        if(a == null || carrier == null || other == null || a.pool <= 0f) return;
        if(b.absorbed || b.team == carrier.team || !b.type.absorbable) return;
        if(!b.within(other.x, other.y, allyReach)) return;

        float dmg = b.type().shieldDamage(b);
        a.pool = Math.max(0f, a.pool - dmg);
        if(dmg > 0f && a.impact != null) a.impact.hit(a, carrier, other.x, other.y);
        a.alpha = 1f;
        b.absorb();
        Fx.absorb.at(b);
        a.hitSound.at(b.x, b.y, 1f + Mathf.range(0.1f), a.hitSoundVolume);
    };

    private static final Cons<Unit> allyFinder = other -> {
        HadesShieldAbility a = allyAbility;
        Unit carrier = allyCarrier;
        if(a == null || carrier == null || a.pool <= 0f) return;
        if(other == null || other == carrier || other.dead || !other.isValid()) return;
        if(!other.within(carrier, a.radius)) return;

        float reach = Math.max(other.hitSize * 1.25f, 12f);
        allyTarget = other;
        allyReach = reach;
        paramAbility = a;
        paramUnit = carrier;
        Groups.bullet.intersect(other.x - reach, other.y - reach, reach * 2f, reach * 2f, allyConsumer);
    };

    public HadesShieldAbility(float radius, float regen, float max, float cooldown, int sides, float rotation, HadesShield kind){
        super(radius, regen, max, cooldown, sides, rotation);
        this.kind = kind;
        auraRadius = switch(kind){
            case impulse -> radius * 0.75f;
            case mirror -> radius;
            case blast -> radius * 1.1f;
            case ally -> radius;
            default -> radius;
        };
    }

    /** @return the current charge of the own pool (blast/ally); 0 for the other kinds. */
    public float pool(){
        return pool;
    }

    /** @return the maximum of the own pool for this hull (blast/ally). */
    public float poolMax(Unit unit){
        return scaledMax(unit);
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    public void created(Unit unit){
        owner = unit;
        alpha = 0f;
        radiusScale = 0f;
        hitTimer = 0f;
        cycleTimer = 0f;
        cooling = false;
        pendingReflect = 0f;

        switch(kind){
            case blast, ally -> {
                pool = scaledMax(unit);
                if(!fieldShields.contains(this, true)) fieldShields.add(this);
            }
            case motion -> unit.shield = 0f;
            case impulse -> {
                unit.shield = 0f;
                wasBroken = true;
            }
            case alpha -> {
                unit.shield = scaledMax(unit);
                lastShield = unit.shield;
                cooling = false;
                cycleTimer = activeTime;
                wasBroken = false;
            }
            case omega -> {
                unit.shield = scaledMax(unit);
                lastShield = unit.shield;
                wasBroken = false;
            }
            default -> {
                //regenerating, mirror
                unit.shield = scaledMax(unit);
                lastShield = unit.shield;
                wasBroken = false;
            }
        }
    }

    @Override
    public void update(Unit unit){
        owner = unit;
        if((kind == HadesShield.blast || kind == HadesShield.ally) && !fieldShields.contains(this, true)){
            fieldShields.add(this);
        }

        float delta = Time.delta;
        alpha = Math.max(alpha - delta / 10f, 0f);

        switch(kind){
            case alpha -> updateAlpha(unit, delta);
            case impulse -> updateImpulse(unit, delta);
            case regenerating -> updateRegenerating(unit, delta);
            case omega -> updateOmega(unit, delta);
            case blast -> updateBlast(unit, delta);
            case mirror -> updateMirror(unit, delta);
            case ally -> updateAlly(unit, delta);
            case motion -> updateMotion(unit, delta);
        }
    }

    // ------------------------------------------------------------------ per-kind rules

    private void updateAlpha(Unit unit, float delta){
        if(!cooling){
            if(unit.shield <= 0f){
                //depleted early: break feedback, then the cooldown runs before immunity returns
                if(!wasBroken){
                    Fx.shieldBreak.at(unit.x, unit.y, radius, kind.color, this);
                    breakSound.at(unit.x, unit.y);
                }
                unit.shield = 0f;
                cooling = true;
                cycleTimer = cooldownTime;
                wasBroken = true;
                radiusScale = 0f;
                return;
            }
            cycleTimer -= delta;
            if(cycleTimer <= 0f){
                //the immunity window ended on its own
                unit.shield = 0f;
                cooling = true;
                cycleTimer = cooldownTime;
                wasBroken = true;
                radiusScale = 0f;
                return;
            }
            radiusScale = Mathf.lerpDelta(radiusScale, 1f, 0.06f);
            absorbBullets(unit);
            loopHum(unit);
            wasBroken = false;
        }else{
            cycleTimer -= delta;
            radiusScale = Mathf.lerpDelta(radiusScale, 0f, 0.1f);
            if(cycleTimer <= 0f){
                cooling = false;
                unit.shield = scaledMax(unit);
                lastShield = unit.shield;
                cycleTimer = activeTime;
                wasBroken = false;
                radiusScale = 0.3f;
            }
        }
    }

    private void updateOmega(Unit unit, float delta){
        if(unit.shield > 0f){
            cooling = false;
            wasBroken = false;
            radiusScale = Mathf.lerpDelta(radiusScale, 1f, 0.06f);
            absorbBullets(unit);
            loopHum(unit);
            //holds its charge until depleted: no passive refill while partially damaged
            lastShield = unit.shield;
            return;
        }

        if(!wasBroken){
            Fx.shieldBreak.at(unit.x, unit.y, radius, kind.color, this);
            breakSound.at(unit.x, unit.y);
            wasBroken = true;
            cooling = true;
            cycleTimer = omegaCooldown;
        }
        radiusScale = Mathf.lerpDelta(radiusScale, 0f, 0.1f);
        if(cooling){
            cycleTimer -= delta;
            if(cycleTimer <= 0f){
                cooling = false;
                unit.shield = scaledMax(unit);
                lastShield = unit.shield;
                wasBroken = false;
                radiusScale = 0.35f;
            }
        }
    }

    private void updateRegenerating(Unit unit, float delta){
        float maxShield = scaledMax(unit);

        //any drop of the shared pool (direct hit or absorbed bullet) restarts the quiet period
        if(unit.shield < lastShield - 0.0001f){
            hitTimer = 0f;
        }

        if(unit.shield <= 0f && !wasBroken){
            Fx.shieldBreak.at(unit.x, unit.y, radius, kind.color, this);
            breakSound.at(unit.x, unit.y);
        }

        hitTimer += delta;
        if(hitTimer >= regenDelay && unit.shield < maxShield){
            float mult = coolantBoost(unit);
            unit.shield = Math.min(maxShield, unit.shield + delta * regen * mult);
        }
        wasBroken = unit.shield <= 0f;

        if(unit.shield > 0f){
            radiusScale = Mathf.lerpDelta(radiusScale, 1f, 0.06f);
            absorbBullets(unit);
            loopHum(unit);
        }else{
            radiusScale = Mathf.lerpDelta(radiusScale, 0f, 0.1f);
        }
        lastShield = unit.shield;
    }

    private void updateImpulse(Unit unit, float delta){
        //only runs while the hull is moving: the field collapses when it stops
        if(!isMoving(unit)){
            if(unit.shield > 0f) unit.shield = 0f;
            wasBroken = true;
            radiusScale = Mathf.lerpDelta(radiusScale, 0f, 0.1f);
            return;
        }

        float maxShield = scaledMax(unit);
        if(unit.shield <= 0f && !wasBroken){
            Fx.shieldBreak.at(unit.x, unit.y, radius, kind.color, this);
            breakSound.at(unit.x, unit.y);
        }
        if(unit.shield < maxShield){
            float mult = coolantBoost(unit);
            unit.shield = Math.min(maxShield, unit.shield + delta * regen * mult);
        }
        wasBroken = unit.shield <= 0f;

        if(unit.shield > 0f){
            radiusScale = Mathf.lerpDelta(radiusScale, 1f, 0.06f);
            absorbBullets(unit);
            //the impulse grants +50% speed while the field is up
            unit.apply(SupportEffects.impulseBoost, 4f);
            //continuous area damage around the hull, scaled by frame time
            float dmg = auraDps * delta / 60f;
            if(dmg > 0f){
                Damage.damage(unit.team, unit.x, unit.y, auraRadius, dmg, false, true, false);
            }
            loopHum(unit);
        }else{
            radiusScale = Mathf.lerpDelta(radiusScale, 0f, 0.1f);
        }
        lastShield = unit.shield;
    }

    private void updateMirror(Unit unit, float delta){
        float maxShield = scaledMax(unit);

        //damage that reached the shared pool directly (not through the bullet consumer)
        if(unit.shield < lastShield - 0.0001f){
            pendingReflect += (lastShield - unit.shield) * reflectPct;
        }

        if(unit.shield <= 0f && !wasBroken){
            Fx.shieldBreak.at(unit.x, unit.y, radius, kind.color, this);
            breakSound.at(unit.x, unit.y);
            unit.shield -= cooldown * regen;
        }

        if(unit.shield < maxShield){
            float mult = coolantBoost(unit);
            unit.shield = Math.min(maxShield, unit.shield + delta * regen * mult);
        }
        wasBroken = unit.shield <= 0f;

        if(unit.shield > 0f){
            radiusScale = Mathf.lerpDelta(radiusScale, 1f, 0.06f);
            absorbBullets(unit);
            loopHum(unit);
        }else{
            radiusScale = Mathf.lerpDelta(radiusScale, 0f, 0.1f);
        }
        lastShield = unit.shield;

        if(pendingReflect > 0.0001f){
            Damage.damage(unit.team, unit.x, unit.y, auraRadius, pendingReflect, false, true, false);
            pendingReflect = 0f;
            alpha = 1f;
        }
    }

    private void updateBlast(Unit unit, float delta){
        float maxPool = scaledMax(unit);
        if(pool < maxPool){
            pool = Math.min(maxPool, pool + delta * regen);
        }
        radiusScale = Mathf.lerpDelta(radiusScale, pool > 0f ? 1f : 0f, 0.08f);
        loopHum(unit);
    }

    private void updateAlly(Unit unit, float delta){
        float maxPool = scaledMax(unit);
        if(pool < maxPool){
            pool = Math.min(maxPool, pool + delta * regen);
        }
        radiusScale = Mathf.lerpDelta(radiusScale, pool > 0f ? 1f : 0f, 0.08f);
        if(pool <= 0f) return;

        //shield every other friendly unit in the area from enemy bullets
        allyAbility = this;
        allyCarrier = unit;
        Units.nearby(unit.team, unit.x, unit.y, radius, allyFinder);
        loopHum(unit);
    }

    private void updateMotion(Unit unit, float delta){
        //passive: no pool, only the fixed damage share while moving (see absorbDirect)
        radiusScale = Mathf.lerpDelta(radiusScale, isMoving(unit) ? 1f : 0f, 0.1f);
        if(isMoving(unit)) loopHum(unit);
    }

    // ------------------------------------------------------------------ helpers

    private static boolean isMoving(Unit unit){
        return unit.vel.len() > moveThreshold;
    }

    private void loopHum(Unit unit){
        if(ambientLoop != null && ambientLoop != Sounds.none && control != null){
            control.sound.loop(ambientLoop, unit, ambientLoopVolume * radiusScale);
        }
    }

    /** Replicates the base coolant rule: a good coolant speeds up the refill and is spent. */
    private float coolantBoost(Unit unit){
        float regenMultiplier = 1f;
        ModuleSupply supply = unit.moduleSupply();
        if(coolant != null && supply != null){
            float efficiency = supply.useLiquid(coolant, Time.delta);
            if(efficiency > 0f && supply.liquid != null){
                float boosted = coolantMultiplier * (1f + (supply.liquid.heatCapacity - 0.4f) * 0.9f);
                regenMultiplier = 1f + (boosted - 1f) * efficiency;
            }
        }
        return regenMultiplier;
    }

    private boolean absorbsBullets(){
        return switch(kind){
            case alpha, impulse, regenerating, omega, mirror -> true;
            default -> false;
        };
    }

    private void absorbBullets(Unit unit){
        if(!absorbsBullets()) return;
        float rad = radiusScale * radius;
        if(rad <= 0.01f) return;

        paramAbility = this;
        paramUnit = unit;
        paramRad = rad;
        Groups.bullet.intersect(unit.x - rad, unit.y - rad, rad * 2f, rad * 2f, absorbConsumer);
    }

    private void onAbsorb(Unit unit, float dmg){
        switch(kind){
            case mirror -> {
                pendingReflect += dmg * reflectPct;
                unit.shield -= dmg;
            }
            case regenerating -> {
                hitTimer = 0f;
                unit.shield -= dmg;
            }
            default -> unit.shield -= dmg;
        }
        alpha = 1f;
    }

    /** Spends the own pool (blast/ally) and returns the damage that passed through. */
    private float takePool(float amount, float x, float y){
        float absorbed = Math.min(pool, amount);
        if(absorbed <= 0f) return amount;
        pool -= absorbed;
        if(impact != null) impact.hit(this, owner, x, y);
        alpha = 1f;
        return amount - absorbed;
    }

    private boolean isLive(){
        if(owner == null || owner.dead || !owner.isAdded()) return false;
        SupportMount[] mounts = owner.supportMounts;
        if(mounts != null){
            for(SupportMount m : mounts){
                if(m != null && m.ability == this && m.active) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ damage hooks

    /**
     * Called by the unit's damage path before the shared shield pool. Own Motion Shields absorb
     * their fixed share while moving, and an allied Ally Shield absorbs damage taken by other
     * friendly units inside its area (never its own carrier).
     *
     * @return the damage that still has to be applied.
     */
    public static float absorbDirect(Unit target, float amount){
        if(target == null || amount <= 0f) return amount;
        float remaining = amount;

        if(target.supportMounts != null){
            for(SupportMount m : target.supportMounts){
                if(m == null || !m.active) continue;
                if(m.ability instanceof HadesShieldAbility h && h.kind == HadesShield.motion){
                    remaining = h.absorbMotion(target, remaining);
                    if(remaining <= 0f) return 0f;
                }
            }
        }

        return absorbAllyDirect(target, remaining);
    }

    /**
     * Called by area damage ({@code Damage.damage}) before the hit reaches the unit. Blast
     * Shields (own or allied covering the target) absorb only this kind of damage.
     *
     * @return the damage that still has to be applied.
     */
    public static float absorbArea(Unit target, float amount){
        return target == null ? amount : absorbArea(target, amount, target.x, target.y);
    }

    public static float absorbArea(Unit target, float amount, float x, float y){
        if(target == null || amount <= 0f) return amount;
        float remaining = amount;

        //the carrier's own blast shield covers itself
        if(target.supportMounts != null){
            for(SupportMount m : target.supportMounts){
                if(m == null || !m.active) continue;
                if(m.ability instanceof HadesShieldAbility h && h.kind == HadesShield.blast && h.pool > 0f){
                    remaining = h.takePool(remaining, x, y);
                    if(remaining <= 0f) return 0f;
                }
            }
        }

        if(fieldShields.isEmpty()) return remaining;
        for(int i = fieldShields.size - 1; i >= 0; i--){
            HadesShieldAbility h = fieldShields.get(i);
            if(h == null || !h.isLive()){
                fieldShields.remove(i);
                continue;
            }
            if(h.kind != HadesShield.blast || h.pool <= 0f) continue;
            Unit carrier = h.owner;
            if(carrier == target || carrier.team != target.team) continue;
            if(!target.within(carrier, h.radius)) continue;

            remaining = h.takePool(remaining, x, y);
            if(remaining <= 0f) return 0f;
        }
        return remaining;
    }

    private static float absorbAllyDirect(Unit target, float amount){
        if(fieldShields.isEmpty()) return amount;
        float remaining = amount;
        for(int i = fieldShields.size - 1; i >= 0; i--){
            HadesShieldAbility h = fieldShields.get(i);
            if(h == null || !h.isLive()){
                fieldShields.remove(i);
                continue;
            }
            if(h.kind != HadesShield.ally || h.pool <= 0f) continue;
            Unit carrier = h.owner;
            //the activating hull is never covered by its own Ally Shield
            if(carrier == target) continue;
            if(carrier.team != target.team || !target.within(carrier, h.radius)) continue;

            remaining = h.takePool(remaining, target.x, target.y);
            if(remaining <= 0f) return 0f;
        }
        return remaining;
    }

    private float absorbMotion(Unit unit, float amount){
        if(!isMoving(unit)) return amount;
        float absorbed = amount * absorbPct;
        if(absorbed > 0f){
            alpha = 1f;
            if(impact != null) impact.hit(this, unit, unit.x, unit.y);
        }
        return amount - absorbed;
    }

    // ------------------------------------------------------------------ bars / death

    @Override
    public void displayBars(Unit unit, Table bars){
        if(kind == HadesShield.blast || kind == HadesShield.ally){
            bars.add(new Bar("stat.shieldhealth", kind.color, () -> scaledMax(unit) > 0f ? pool / scaledMax(unit) : 0f)).row();
        }else if(kind == HadesShield.motion){
            //passive percentage: no pool to show
        }else{
            super.displayBars(unit, bars);
        }
    }

    @Override
    public void death(Unit unit){
        boolean up = (kind == HadesShield.blast || kind == HadesShield.ally) ? pool > 0f
            : kind == HadesShield.motion ? false : unit.shield > 0f;
        if(up && !wasBroken){
            Fx.shieldBreak.at(unit.x, unit.y, radius, kind.color, sides);
            breakSound.at(unit.x, unit.y);
        }
    }

    @Override
    public void draw(Unit unit){
        if(radiusScale <= 0.01f) return;
        float remaining = switch(kind){
            case alpha -> activeTime > 0f ? cycleTimer / activeTime : 0f;
            case regenerating -> unit.shield / Math.max(1f, scaledMax(unit));
            default -> 0f;
        };
        ShipShieldDraw.draw(this, unit, Mathf.clamp(alpha), remaining);
    }
}
