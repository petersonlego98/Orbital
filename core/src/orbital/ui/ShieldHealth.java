package orbital.ui;

import arc.graphics.Color;
import arc.math.Mathf;
import arc.util.Nullable;
import orbital.entities.abilities.*;
import orbital.entities.units.SupportMount;
import orbital.gen.Unit;
import orbital.type.HadesShield;

/** Live reading for a single ship. Negative shield values are recharge debt. */
public final class ShieldHealth{
    private float current, maximum;
    private Color color = TechUI.accent;
    private int shown, limit;
    private String text = "0/0";

    public boolean read(@Nullable Unit unit){
        current = maximum = 0f;
        color = TechUI.accent;
        if(unit == null || unit.dead) return false;

        // Mounts can be toggled or have their ability replaced after an upgrade.
        if(unit.supportMounts != null){
            for(SupportMount mount : unit.supportMounts){
                if(mount != null && mount.active && read(unit, mount.ability)) return true;
            }
        }
        if(unit.abilities != null){
            for(Ability ability : unit.abilities){
                if(read(unit, ability)) return true;
            }
        }
        return false;
    }

    private boolean read(Unit unit, Ability ability){
        if(ability instanceof HadesShieldAbility field){
            if(field.kind == HadesShield.motion) return false; // passive damage reduction
            boolean separate = field.kind == HadesShield.blast || field.kind == HadesShield.ally;
            return set(separate ? field.pool() : unit.shield, field.scaledMax(unit), field.kind.color);
        }
        if(ability instanceof ForceFieldAbility field){
            return set(unit.shield, field.scaledMax(unit), TechUI.accent);
        }
        if(ability instanceof ShieldArcAbility arc){
            return set(arc.data, arc.scaledMax(unit), arc.color == null ? TechUI.accent : arc.color);
        }
        return false;
    }

    private boolean set(float value, float capacity, Color tint){
        if(capacity <= 0f || !Float.isFinite(capacity) || !Float.isFinite(value)) return false;
        maximum = capacity;
        current = Mathf.clamp(value, 0f, maximum);
        color = tint;
        return true;
    }

    public float fraction(){
        return maximum > 0f ? current / maximum : 0f;
    }

    public Color color(){
        return color;
    }

    public String amount(){
        int value = Mathf.ceil(current), cap = Mathf.ceil(maximum);
        if(shown != value || limit != cap){
            shown = value;
            limit = cap;
            text = value + "/" + cap;
        }
        return text;
    }
}
