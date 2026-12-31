package orbital.entities.comp;

import arc.util.*;
import orbital.*;
import orbital.annotations.Annotations.*;
import orbital.content.*;
import orbital.entities.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.type.*;

@Component
abstract class ShieldComp implements Healthc, Posc{
    @Import float health, hitTime, x, y, healthMultiplier, armorOverride;
    @Import boolean dead;
    @Import Team team;
    @Import UnitType type;

    /** Absorbs health damage. */
    float shield;
    /** Subtracts an amount from damage. No need to save. */
    transient float armor;
    /** Shield opacity. */
    transient float shieldAlpha = 0f;

    @Replace
    @Override
    public void damage(float amount){
        //apply armor and scaling effects
        rawDamage(Damage.applyArmor(amount, armorOverride >= 0f ? armorOverride : armor) / healthMultiplier / Vars.state.rules.unitHealth(team));
    }

    @Replace
    @Override
    public void damagePierce(float amount, boolean withEffect){
        float pre = hitTime;

        rawDamage(amount / healthMultiplier / Vars.state.rules.unitHealth(team));

        if(!withEffect){
            hitTime = pre;
        }
    }

    @Replace
    @Override
    public void damageArmorMult(float amount, float armorMult, boolean withEffect){
        float pre = hitTime;

        rawDamage(Damage.applyArmor(amount, armorOverride >= 0f ? armorOverride * armorMult : armor * armorMult) / healthMultiplier / Vars.state.rules.unitHealth(team));

        if(!withEffect){
            hitTime = pre;
        }
    }

    protected void rawDamage(float amount){
        //dorsal shields that absorb part of the hit before the shared pool (motion, ally)
        amount = orbital.entities.abilities.HadesShieldAbility.absorbDirect(self(), amount);
        if(amount <= 0f){
            hitTime = 1f;
            return;
        }

        boolean hadShields = shield > 0.0001f;

        if(Float.isNaN(health)) health = 0f;

        if(hadShields){
            shieldAlpha = 1f;
        }

        float shieldDamage = Math.min(Math.max(shield, 0), amount);
        shield -= shieldDamage;
        hitTime = 1f;
        amount -= shieldDamage;

        if(amount > 0 && type.killable){
            health -= amount;
            if(health <= 0 && !dead){
                kill();
            }

            if(hadShields && shield <= 0.0001f){
                Fx.unitShieldBreak.at(x, y, 0, type.shieldColor(self()), this);
            }
        }
    }

    @Override
    public void update(){
        shieldAlpha -= Time.delta / 15f;
        if(shieldAlpha < 0) shieldAlpha = 0f;
    }
}
