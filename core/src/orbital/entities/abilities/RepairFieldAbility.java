package orbital.entities.abilities;

import arc.*;
import arc.audio.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.entities.*;
import orbital.gen.*;
import orbital.graphics.*;

import java.util.*;

import static orbital.Vars.*;

public class RepairFieldAbility extends Ability{
    public float amount = 1, reload = 100, range = 60, healPercent = 0f;
    public Effect healEffect = Fx.heal;
    public Effect activeEffect = Fx.healWaveDynamic;
    public Sound sound = Sounds.healWave;
    public float soundVolume = 0.5f;
    public boolean parentizeEffects = false;
    /** Multiplies healing to units of the same type by this amount. */
    public float sameTypeHealMult = 1f;
    /** Maximum number of units healed. */
    public int maxTargets = -1;

    /** If true, this ability will consider missing hp, number of targets, cooldowns...etc. */
    public boolean smartHeal = false;
    /** If a damaged unit health % is lower than this heal it as soon as possible. Values close to 1f will likely waste healing potential. */
    public float smartHealPercent = 0f;
    /** A multiplier on potential healing efficiency. High values -> efficient aoe healing. Low values -> efficient single target healing. */
    public float smartHealStrength = 1f;
    /** If all damaged units havent been hurt for at least this amount of time, force healing them, regardless of thresholds. */
    public float smartDowntime = 60f * 8f;
    /** How often to check for healing when at least 1 damaged unit is found. */
    public float smartInterval = 20f;
    /** Random initial reload multiplier to check for damaged units. Useful for desyncing healer timers once. */
    public float randDesync = -1f;
    /**
     * When true only flying units are healed. A dorsal repair module belongs to an air hull,
     * so the carrier's own field heals the wing it flies with.
     */
    public boolean airOnly = false;
    /** When true damaged allied constructions in range are repaired in the same pulse. */
    public boolean buildings = false;
    /** Looped field sound, copied from a regen projector; none for pulse healers. */
    public Sound ambientLoop = Sounds.none;
    public float ambientLoopVolume = 0.05f;
    /** Faded running strength: 1 while a pulse lands, 0 while the field waits. */
    public float warmup;
    /** RepairTower-style visuals, optional: expanding ring, spinning square and additive glow. */
    public float anchorX, anchorY;
    public @Nullable TextureRegion glowRegion;
    public Color circleColor = Pal.heal;
    public float circleStroke = 3f, squareRad = 3f, visualRange = 0f, glowMag = 0.5f, glowScl = 8f;
    protected float totalProgress;

    /** Sets the module's hull-local dock so the field visuals sit on the module, not the hull centre. */
    public void setAnchor(float x, float y){
        anchorX = x;
        anchorY = y;
    }

    @Override
    public float feedback(){
        return warmup;
    }

    @Override
    public float cooldownFraction(){
        return reload <= 0f ? -1f : Mathf.clamp(healTimer / reload);
    }

    //a high capacity is needed to account for t1 spam in custom gamemodes, but set too high it becomes expensive
    protected static Seq<Unit> targets = new Seq<>(50);
    protected static Seq<Building> buildingTargets = new Seq<>(20);
    protected float healTimer, downTimer;
    protected float healthMissing, sumMaxHealth, sumTypeMult, healthChange;
    protected boolean hasHealed, healNow, pulsed;

    public RepairFieldAbility(){}

    public RepairFieldAbility(float amount, float reload, float range){
        this.amount = amount;
        this.reload = reload;
        this.range = range;
    }
    public RepairFieldAbility(float amount, float reload, float range, float healPercent){
        this.amount = amount;
        this.reload = reload;
        this.range = range;
        this.healPercent = healPercent;
    }

    @Override
    public void addStats(Table t){
        super.addStats(t);
        t.add(Core.bundle.format("bullet.range", Strings.autoFixed(range / tilesize, 2)));
        t.row();
        t.add(abilityStat("firingrate", Strings.autoFixed(60f / reload, 2)));
        t.row();
        if(amount > 0){
            t.add(Core.bundle.format("bullet.healamount", Strings.autoFixed(amount, 2)) + "[lightgray] ~ []" + abilityStat("repairspeed", Strings.autoFixed(amount * 60f / reload, 2)));
            t.row();
        }
        if(healPercent > 0f){
            t.row();
            t.add(Core.bundle.format("bullet.healpercent", Strings.autoFixed(healPercent, 2)) + "[lightgray] ~ []" + abilityStat("repairspeed", Strings.autoFixed(healPercent * 60f / reload, 2) + "%"));
        }
        if(sameTypeHealMult != 1f){
            t.row();
            t.add(abilityStat("sametypehealmultiplier", (sameTypeHealMult < 1f ? "[negstat]" : "") + Strings.autoFixed(sameTypeHealMult * 100f, 2)));
        }
        if(maxTargets > 0){
            t.row();
            t.add(abilityStat("maxtargets", maxTargets));
        }
    }

    @Override
    public void update(Unit unit){
        healTimer += Time.delta;
        downTimer = smartHeal && healthChange >= healthMissing && healthMissing > 0f ? downTimer + Time.delta : 0f;

        if(healTimer >= reload){
            targets.clear();
            buildingTargets.clear();
            hasHealed = healNow = false;
            healthChange = healthMissing;
            healthMissing = sumMaxHealth = sumTypeMult = 0f;

            boolean limitTargets = maxTargets >= 0;
            float healPercentMult = healPercent / 100f;

            Units.nearby(unit.team, unit.x, unit.y, range, other -> {
                //check for 2 more targets just in case
                if(limitTargets && targets.size >= maxTargets + 2) return;

                if(airOnly && !other.isFlying()) return;

                if(other.damaged()){
                    targets.add(other);
                    if(smartHeal){
                        float maxHealth = other.maxHealth();
                        healthMissing += maxHealth - other.health();
                        sumMaxHealth += maxHealth;
                        sumTypeMult += unit.type == other.type ? sameTypeHealMult : 1f;
                        if(other.healthf() < smartHealPercent) healNow = true;
                    }
                }
            });
            int targetCount = targets.size;

            if(buildings){
                Units.nearbyBuildings(unit.x, unit.y, range, other -> {
                    if(limitTargets && targets.size + buildingTargets.size >= maxTargets + 2) return;
                    if(other.team != unit.team || !other.damaged() || other.isHealSuppressed()) return;

                    buildingTargets.add(other);
                    if(smartHeal){
                        float maxHealth = other.maxHealth();
                        healthMissing += maxHealth - other.health();
                        sumMaxHealth += maxHealth;
                        sumTypeMult += 1f;
                        if(other.healthf() < smartHealPercent) healNow = true;
                    }
                });
            }
            int buildingCount = buildingTargets.size;
            int totalCount = targetCount + buildingCount;

            //mixed approach, care both about groups and single low hp units
            float ratio = amount + healPercentMult * sumMaxHealth * (sumTypeMult / Math.max(totalCount, 1));
            float requiredHeals = (healthMissing * 0.7f + healthMissing / (limitTargets ? Math.max(maxTargets, 1) : Math.max(totalCount, 1)) * 0.3f) / smartHealStrength / ratio;

            if(requiredHeals >= 1f || !smartHeal || healNow || downTimer >= smartDowntime){

                //sort closest if number of targets is limited
                if(limitTargets){
                    boolean isSameType = sameTypeHealMult < 1f;
                    targets.sort(u -> u.dst2(unit.x, unit.y) + (isSameType && u.type() == unit.type ? 6400f : 0f));
                    buildingTargets.sort(b -> b.dst2(unit.x, unit.y));
                }

                int len = limitTargets ? Math.min(targetCount, maxTargets) : targetCount;
                for(int i = 0; i < len; i++){
                    Unit other = targets.get(i);
                    if(other.damaged()){
                        float maxHealth = other.maxHealth();
                        float healMult = unit.type == other.type ? sameTypeHealMult : 1f;
                        other.heal((amount + healPercentMult * maxHealth) * healMult);
                        healEffect.at(other, parentizeEffects);
                        hasHealed = true;
                    }
                }

                int remaining = limitTargets ? Math.max(maxTargets - len, 0) : buildingCount;
                int buildingLen = Math.min(buildingCount, remaining);
                for(int i = 0; i < buildingLen; i++){
                    Building other = buildingTargets.get(i);
                    if(other.damaged() && !other.isHealSuppressed()){
                        other.heal(amount + healPercentMult * other.maxHealth());
                        other.recentlyHealed();
                        healEffect.at(other, parentizeEffects);
                        hasHealed = true;
                    }
                }

                if(hasHealed){
                    healTimer = 0f;
                    activeEffect.at(unit, range);
                    sound.at(unit, 1f + Mathf.range(0.1f), soundVolume);
                    pulsed = true;
                }

            //increase how often this checks if there are damaged units but still below the healing threshold
            }else if(smartHeal && targetCount > 0){
                healTimer = reload >= (2f * smartInterval) ? reload - smartInterval : smartInterval;
            }else if(randDesync > 0){
                healTimer = Mathf.random(randDesync) * reload;
            }else{
                healTimer = 0;
            }
        }

        //fade the field warmup with the last pulse, and loop the block's ambient sound while it runs
        warmup = Mathf.lerpDelta(warmup, pulsed ? 1f : 0f, 0.08f);
        pulsed = false;
        if(control != null && ambientLoop != Sounds.none){
            control.sound.loop(ambientLoop, unit, ambientLoopVolume * warmup);
        }
    }

    /** RepairTower-style field visuals: expanding ring, spinning square and additive glow. */
    @Override
    public void draw(Unit unit){
        if(visualRange <= 0f || warmup <= 0.01f) return;

        float wx = ModuleDock.worldX(unit, anchorX, anchorY);
        float wy = ModuleDock.worldY(unit, anchorX, anchorY);
        totalProgress += Time.delta;

        Draw.z(Layer.effect);
        float mod = totalProgress % 1f;
        Draw.color(circleColor);
        Lines.stroke(circleStroke * (1f - mod) * warmup);
        Lines.circle(wx, wy, visualRange * mod);
        Draw.color(Pal.heal);
        Fill.square(wx, wy, squareRad * warmup, Time.time / 0.8f);
        Draw.reset();

        if(glowRegion != null && glowRegion.found()){
            Drawf.additive(glowRegion,
                Tmp.c1.set(circleColor).a(warmup * (1f - glowMag + Mathf.absin(Time.time, glowScl, glowMag))),
                wx, wy, 0f, Layer.blockAdditive);
        }
    }
}