package orbital.entities.abilities;

import arc.*;
import arc.audio.*;
import arc.graphics.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.content.*;
import orbital.entities.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;

import static orbital.Vars.*;

public class StatusFieldAbility extends Ability{
    public StatusEffect effect;
    public float duration = 60, reload = 100, range = 20;
    public boolean onShoot = false;
    public Effect applyEffect = Fx.none;
    public Effect activeEffect = Fx.overdriveWave;
    /** Looped field sound, copied from the projector block; none when silent. */
    public Sound ambientLoop = Sounds.none;
    public float ambientLoopVolume = 0.05f;
    /** Faded running strength for the sound loop and the hull sprite warmup. */
    public float warmup;
    public float effectX, effectY;
    public boolean parentizeEffects, effectSizeParam = true;
    public Color color = Pal.accent;

    protected float timer;

    StatusFieldAbility(){}

    public StatusFieldAbility(StatusEffect effect, float duration, float reload, float range){
        this.duration = duration;
        this.reload = reload;
        this.range = range;
        this.effect = effect;
    }

    @Override
    public void addStats(Table t){
        super.addStats(t);
        t.add(Core.bundle.format("bullet.range", Strings.autoFixed(range / tilesize, 2)));
        t.row();
        t.add(abilityStat("firingrate", Strings.autoFixed(60f / reload, 2)));
        t.row();
        t.add((effect.hasEmoji() ? effect.emoji() : "") + "[stat]" + effect.localizedName);
    }

    @Override
    public float feedback(){
        return warmup;
    }

    @Override
    public float cooldownFraction(){
        return reload <= 0f ? -1f : Mathf.clamp(timer / reload);
    }

    @Override
    public void update(Unit unit){
        timer += Time.delta;

        if(timer >= reload && (!onShoot || unit.isShooting)){
            Units.nearby(unit.team, unit.x, unit.y, range, other -> {
                other.apply(effect, duration);
                applyEffect.at(other, parentizeEffects);
            });

            float x = unit.x + Angles.trnsx(unit.rotation, effectY, effectX), y = unit.y + Angles.trnsy(unit.rotation, effectY, effectX);
            activeEffect.at(x, y, effectSizeParam ? range : unit.rotation, color, parentizeEffects ? unit : null);

            warmup = Mathf.lerpDelta(warmup, 1f, 0.08f);
            timer = 0f;
        }else{
            warmup = Mathf.lerpDelta(warmup, 0f, 0.08f);
        }

        if(control != null && ambientLoop != Sounds.none){
            control.sound.loop(ambientLoop, unit, ambientLoopVolume * warmup);
        }
    }
}
