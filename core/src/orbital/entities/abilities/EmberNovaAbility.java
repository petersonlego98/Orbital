package orbital.entities.abilities;

import arc.Core;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.Vars;
import orbital.content.*;
import orbital.entities.*;
import orbital.entities.bullet.*;
import orbital.gen.*;
import orbital.graphics.*;

/**
 * Boss nova: charges up visibly (expanding ember ring telegraph), then bursts
 * a rotating ring of bullets in all directions. Fires only when an enemy is
 * close enough to matter, so the telegraph always reads as a real threat.
 */
public class EmberNovaAbility extends Ability{
    public float reload = 660f, range = 320f;
    public int bulletCount = 28;
    public float damage = 60f;
    public BulletType bullet;
    public Color color = Color.valueOf("ff7a3c");
    public Effect waveEffect = Fx.pointShockwave;

    protected float counter, volley;

    public EmberNovaAbility(){}

    public EmberNovaAbility(BulletType bullet){
        this.bullet = bullet;
    }

    @Override
    public void addStats(Table t){
        super.addStats(t);
        t.add(abilityStat("reload", Strings.autoFixed(reload / 60f, 1) + "s"));
        t.row();
        t.add(Core.bundle.format("bullet.damage", (int)damage));
    }

    @Override
    public void update(Unit unit){
        counter += Time.delta;
        if(counter < reload || Vars.net.client() || bullet == null) return;

        //do not waste the nova when nothing is in range
        boolean[] found = {false};
        Units.nearbyEnemies(unit.team, unit.x, unit.y, range, e -> { if(e.type.targetable(e, unit.team)) found[0] = true; });
        if(!found[0]) return;

        counter = 0f;
        float offset = volley++ * 13f;
        for(int i = 0; i < bulletCount; i++){
            bullet.create(unit, unit.team, unit.x, unit.y, offset + i * 360f / bulletCount);
        }
        waveEffect.at(unit.x, unit.y, range * 0.55f, color);
        Sounds.shootEclipse.at(unit.x, unit.y, 0.7f, 0.8f);
        Effect.shake(5f, 5f, unit);
    }

    @Override
    public void draw(Unit unit){
        //telegraph: ember ring grows during the last third of the charge
        float charge = counter / reload;
        if(charge < 0.66f || Vars.headless) return;
        float grow = (charge - 0.66f) / 0.34f;
        float radius = 18f + grow * range * 0.55f;
        float alpha = grow * 0.8f;
        Draw.blend(Blending.additive);
        Draw.color(color, alpha);
        Lines.stroke(3f + grow * 5f);
        Lines.circle(unit.x, unit.y, radius);
        Draw.color(Color.valueOf("ffd9a0"), alpha * 0.7f);
        Lines.stroke(1.5f);
        Lines.circle(unit.x, unit.y, radius * 0.72f);
        Draw.blend();
    }
}
