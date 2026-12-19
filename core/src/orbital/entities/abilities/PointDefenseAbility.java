package orbital.entities.abilities;

import arc.audio.Sound;
import arc.graphics.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.entities.Effect;
import orbital.entities.Units;
import orbital.gen.*;
import orbital.graphics.*;

/**
 * Unit analogue of {@link orbital.world.blocks.defense.turrets.PointDefenseTurret}.
 *
 * <p>Shoots down the closest enemy bullet in range with the block's real
 * {@code range}, {@code bulletDamage} and {@code reload}. Created by
 * {@link orbital.entities.units.SupportMount} when a {@code segment} support module
 * is installed; it is never serialized and lives only in the mount.</p>
 *
 * <p>The block's turret turns toward its target and fires its muzzle spark with the
 * shot sound; the module copies both so the head tracks the interception the same way.</p>
 */
public class PointDefenseAbility extends Ability implements AimingModule{
    public float range = 60f, reload = 8f, bulletDamage = 11f;
    public Color color = Color.white;
    public Effect beamEffect = Fx.pointBeam;
    public Effect hitEffect = Fx.pointHit;
    /** muzzle spark and shot sound, copied from the block so a module fires like it does. */
    public Effect shootEffect = Fx.none;
    public Sound shootSound = Sounds.none;

    /** how fast the module's turret turns toward its target, in degrees per tick. */
    public float rotateSpeed = 20f;
    /** hull-local dock of the module, in world units. */
    public float anchorX, anchorY;
    /** current aim, relative to the hull, in degrees. */
    public float rotation = 90f;
    /** 0..1 tracking strength, fading between and outside interceptions. */
    protected float strength;

    protected @Nullable Bullet target;
    protected float reloadCounter = 0f, retimer = 0f;

    /** How often to re-acquire the closest hittable enemy bullet. */
    public float retargetTime = 5f;

    public PointDefenseAbility(float range, float bulletDamage, float reload){
        this.range = range;
        this.bulletDamage = bulletDamage;
        this.reload = reload;
    }

    @Override
    public void anchor(float anchorX, float anchorY){
        this.anchorX = anchorX;
        this.anchorY = anchorY;
    }

    @Override
    public float rotation(){
        return rotation;
    }

    @Override
    public float moduleX(Unit unit){
        return ModuleDock.worldX(unit, anchorX, anchorY);
    }

    @Override
    public float moduleY(Unit unit){
        return ModuleDock.worldY(unit, anchorX, anchorY);
    }

    @Override
    public float feedback(){
        return strength;
    }

    @Override
    public float cooldownFraction(){
        return reload <= 0f ? -1f : Mathf.clamp(reloadCounter / reload);
    }

    @Override
    public void update(Unit unit){
        float dockX = moduleX(unit), dockY = moduleY(unit);

        //drop dead, offscreen, friendly or unhittable bullets
        if(target != null && (!target.isAdded() || target.team == unit.team
            || !target.within(dockX, dockY, range) || target.type == null || !target.type.hittable)){
            target = null;
        }

        retimer += Time.delta;
        if(retimer >= retargetTime){
            retimer = 0f;
            //linear scan: the group's spatial tree is only rebuilt by the logic loop, so
            //intersect() misses freshly created bullets
            float best = Float.MAX_VALUE;
            for(Bullet b : Groups.bullet){
                if(b.team == unit.team || b.type == null || !b.type.hittable) continue;
                float d = b.dst2(dockX, dockY);
                if(d < best && d < range * range){
                    target = b;
                    best = d;
                }
            }
        }

        if(target == null){
            strength = Mathf.lerpDelta(strength, 0f, 0.1f);
            return;
        }

        //the head tracks the bullet the way the block's turret does
        strength = Mathf.lerpDelta(strength, 1f, 0.1f);
        rotation = ModuleDock.turn(rotation, ModuleDock.aimAt(unit, dockX, dockY, target.x, target.y),
            rotateSpeed, Time.delta);

        reloadCounter += Time.delta;
        if(reloadCounter >= reload){
            float realDamage = bulletDamage;
            if(target.damage() > realDamage){
                target.damage(target.damage() - realDamage);
            }else{
                target.remove();
            }

            beamEffect.at(dockX, dockY, ModuleDock.worldAngle(unit, rotation), color, new Vec2().set(target));
            hitEffect.at(target.x, target.y, color);
            //the block's muzzle feedback: spark and shot sound at the carrier
            if(shootEffect != Fx.none) shootEffect.at(dockX, dockY, ModuleDock.worldAngle(unit, rotation), color);
            if(shootSound != Sounds.none) shootSound.at(dockX, dockY, Mathf.random(0.9f, 1.1f));
            reloadCounter = 0f;
        }
    }
}
