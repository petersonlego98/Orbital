package orbital.game;

import orbital.content.Items;
import orbital.type.ItemSeq;
import orbital.world.blocks.storage.CoreBlock.CoreBuild;

import static orbital.Vars.*;

/** Petronio rewards paid whenever a wave is survived. */
public final class WaveRewards{
    public static final int petronioPerWave = 10;

    private WaveRewards(){
    }

    /** Grants the reward for {@code waves} cleared at once; returns the total amount granted. */
    public static int grant(int waves){
        int total = Math.max(0, waves) * petronioPerWave;
        if(total <= 0) return 0;

        int added = 0;
        if(state != null && state.isGame() && state.rules != null && state.rules.defaultTeam != null){
            CoreBuild core = state.rules.defaultTeam.core();
            if(core != null){
                int space = Math.max(0, core.storageCapacity - core.items.get(Items.petronio));
                int toCore = Math.min(total, space);
                if(toCore > 0){
                    core.items.add(Items.petronio, toCore);
                    added += toCore;
                }
            }
        }

        if(added < total){
            ItemSeq rest = new ItemSeq();
            rest.add(Items.petronio, total - added);
            GlobalInventory.add(rest);
            added = total;
        }

        if(ui != null){
            ui.showInfoToast("Recompensa de wave: +" + total + " Petrônio", 3f);
        }
        return added;
    }
}
