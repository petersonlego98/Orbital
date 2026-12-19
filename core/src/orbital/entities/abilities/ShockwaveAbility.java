package orbital.entities.abilities;

import arc.audio.*;
import arc.graphics.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.entities.Effect;
import orbital.gen.*;
import orbital.graphics.*;

/**
 * Unit analogue of {@link orbital.world.blocks.defense.ShockwaveTower}.
 *
 * <p>Created by {@link orbital.entities.units.SupportMount} when a shockwave-tower module is
 * installed. It clears enemy bullets around the carrier with the block's real range, reload,
 * damage and falloff, with the same wave and hit effects.</p>
 */
public class ShockwaveAbility extends Ability{
    public float range = 110f, reload = 90f, bulletDamage = 160f, falloffCount = 20f, shake = 2f;
    public Sound shootSound;
    public Color waveColor = Pal.accent;
    public Effect hitEffect = Fx.hitSquaresColor, waveEffect = Fx.pointShockwave;

    protected final Seq<Bullet> targets = new Seq<>();
    protected float reloadCounter, heat;

    public ShockwaveAbility(){}

    public ShockwaveAbility(float range, float reload, float bulletDamage, float falloffCount,
                            Sound shootSound, Color waveColor, Effect hitEffect, Effect waveEffect, float shake){
        this.range = range;
        this.reload = reload;
        this.bulletDamage = bulletDamage;
        this.falloffCount = Math.max(falloffCount, 0.001f);
        this.shootSound = shootSound;
        this.waveColor = waveColor;
        this.hitEffect = hitEffect;
        this.waveEffect = waveEffect;
        this.shake = shake;
    }

    @Override
    public float cooldownFraction(){
        return reload <= 0f ? -1f : Mathf.clamp(reloadCounter / reload);
    }

    @Override
    public void update(Unit unit){
        heat = Mathf.clamp(heat - Time.delta / Math.max(reload, 1f));

        if((reloadCounter += Time.delta) < reload) return;

        targets.clear();
        Groups.bullet.intersect(unit.x - range, unit.y - range, range * 2f, range * 2f, b -> {
            if(b.team != unit.team && b.type != null && b.type.hittable && b.within(unit.x, unit.y, range + 1f)){
                targets.add(b);
            }
        });

        if(targets.size == 0) return;

        reloadCounter = 0f;
        heat = 1f;
        waveEffect.at(unit.x, unit.y, range, waveColor);
        if(shootSound != null) shootSound.at(unit.x, unit.y, 1f + Mathf.range(0.15f), 1f);
        if(shake > 0f) Effect.shake(shake, shake, unit);

        float waveDamage = Math.min(bulletDamage, bulletDamage * falloffCount / targets.size);
        for(Bullet target : targets){
            if(!target.isAdded()) continue;
            if(target.damage() > waveDamage){
                target.damage(target.damage() - waveDamage);
            }else{
                target.remove();
            }
            hitEffect.at(target.x, target.y, waveColor);
        }
    }
}
