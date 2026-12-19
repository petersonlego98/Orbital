package orbital.game;

import android.util.Log;
import arc.*;
import orbital.content.*;
import orbital.core.GameState;
import orbital.type.Sector;
import orbital.ui.fragments.WelcomeFragment;
import static orbital.Vars.*;

/** Test APK only. Leave all confirmation and cancellation to touch input. */
final class FreightUiCheckpoint{
    static void open(Rules rules, Sector from, Sector to, boolean full){
        var command = world.tile(20, 20).build;
        Events.run(EventType.Trigger.update, new Runnable(){
            boolean opened;
            int previous = -1, target = -1;
            boolean resumeAfterSend;

            public void run(){
                if(WelcomeFragment.showing()) return;
                if(!opened){
                    opened = true;
                    state.rules = rules;
                    state.set(GameState.State.paused);
                    Team.sharded.core().storageCapacity = full ? 950 : 1000;
                    resumeAfterSend = from.info.freight == null;
                    command.tapped();
                }
                if(!state.isGame() || Team.sharded.core() == null) return;
                int stock = Team.sharded.core().items.get(Items.copper);
                if(resumeAfterSend && from.info.freight != null){
                    resumeAfterSend = false;
                    state.set(GameState.State.playing);
                }
                if(previous != stock || target != to.info.items.get(Items.copper)){
                    target = to.info.items.get(Items.copper);
                    previous = stock;
                    Log.i("OrbitalFreightTest", "UI " + stock + "/" + (from.info.freight == null ? 0 : from.info.freight.amount)
                        + "/" + to.info.items.get(Items.copper) + " fuel=" + FreightFuel.available(from.info, System.currentTimeMillis()) + " global=" + GlobalInventory.items().get(Items.copper));
                }
            }
        });
    }
}
