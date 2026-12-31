package orbital.entities.abilities;

import arc.math.*;
import arc.util.Time;
import orbital.gen.Unit;

/** Short visual history owned by one mounted projector. Never writes gameplay state. */
public final class ShieldImpact{
    public static final float duration = 24f;
    public static final class Pulse{
        public float age = duration, angle, reach, radius;
    }

    // Two overlapping waves at most, even when a blast hits a whole squadron.
    public final Pulse[] pulses = {new Pulse(), new Pulse()};
    private float charge;

    public ShieldImpact(Unit unit){
        charge = unit.shield;
    }

    public void update(ForceFieldAbility field, Unit unit){
        for(Pulse p : pulses) p.age = Math.min(duration, p.age + Time.delta);
        // Direct hits spend the shared pool outside the projectile interceptors.
        if(charge > 0f && unit.shield < charge){
            hit(field, unit, unit.x, unit.y);
        }
    }

    /** Sample after interception, regeneration and timed shutdowns, so none is counted twice. */
    public void sample(Unit unit){
        charge = unit.shield;
    }

    public void hit(ForceFieldAbility field, Unit unit, float x, float y){
        Pulse a = pulses[0], b = pulses[1];
        if(Math.min(a.age, b.age) < 5f) return;
        Pulse p = a.age >= b.age ? a : b;
        p.age = 0f;
        // Keep the radius at contact even when the last hit breaks the field.
        p.radius = field.radius * Math.max(0.25f, field.feedback());
        p.reach = Mathf.dst(unit.x, unit.y, x, y);
        p.angle = p.reach > 0.01f ? Angles.angle(unit.x, unit.y, x, y)
            : unit.vel.len() > HadesShieldAbility.moveThreshold ? unit.vel.angle() : unit.rotation;
    }
}
