package orbital.world.blocks.defense;

import orbital.Vars;
import orbital.entities.abilities.HadesShieldAbility;
import orbital.type.*;
import orbital.world.meta.*;

/**
 * A force projector specialized for a ship shield.
 *
 * <p>It is a regular {@link ForceProjector} for recipes and the loadout catalogue; the
 * {@link #kind} tells {@link orbital.entities.units.SupportMount} to build the matching
 * {@link orbital.entities.abilities.HadesShieldAbility} instead of the plain force field.</p>
 *
 * <p>Each copy owns its sprite ({@code force-projector-<kind>}), drawn by
 * {@code tools/gerar_icones_escudos.py} with the shield's colour and emblem. The block-icon
 * generator turns it into the matching {@code block-force-projector-<kind>-ui} icon, so the
 * loadout catalogue shows a distinct icon instead of the shared projector.</p>
 */
public class HadesShieldProjector extends ForceProjector{
    public final HadesShield kind;

    public HadesShieldProjector(String name, HadesShield kind){
        super(name);
        this.kind = kind;
    }

    /** These modules never use a building's power, phase boost or overheat timer. */
    @Override
    public void setStats(){
        stats.add(Stat.size, "@x@", size, size);
        if(kind == HadesShield.motion) return;

        stats.add(Stat.range, radius / Vars.tilesize, StatUnit.blocks);
        stats.add(Stat.shieldHealth, shieldHealth, StatUnit.none);
        switch(kind){
            case alpha -> stats.add(Stat.cooldownTime, HadesShieldAbility.alphaCooldownSeconds, StatUnit.seconds);
            case omega -> stats.add(Stat.cooldownTime, HadesShieldAbility.omegaCooldownSeconds, StatUnit.seconds);
            default -> stats.add(Stat.regenerationRate, cooldownNormal * 60f, StatUnit.perSecond);
        }
    }
}
