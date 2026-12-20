package orbital.ui.dialogs;

import android.util.Log;
import orbital.content.Items;
import orbital.core.GameState;
import orbital.game.*;
import orbital.game.metrics.FunnelTracker;
import static orbital.Vars.*;

/** Isolated test APK only. Exercise the same contract and transport paths used by the UI. */
final class ReviewCheckpoint{
    static void run(String step){
        try{
            if("create".equals(step)){
                var fixture = new StabilityWorld();
                fixture.setup();
                state.set(GameState.State.playing);
                var board = new ContractBoard(fixture.from, world.tile(56, 10).build);
                var offer = LocalContract.supply;
                long now = System.currentTimeMillis();
                check(board.accept(offer, now), "accept");
                check(board.deliver(offer, 100, now), "partial");
                check(!FunnelTracker.recorded(EventType.FunnelEvent.contractCompleted), "early completion");
                check(board.deliver(offer, 200, now), "complete");
                check(board.claim(offer) && !board.claim(offer), "claim once");
                fixture.from.info.freightFuel = FreightFuel.capacity;
                for(int i = 0; i < 2; i++){
                    check(FreightNetwork.send(fixture.from, fixture.to, Items.copper, 10, 0), "send");
                    FreightNetwork.deliver(fixture.from, fixture.from.info.freight.arrival);
                    check(fixture.from.info.freight == null, "delivery");
                    check(FunnelTracker.recorded(EventType.FunnelEvent.routeRepeated) == (i == 1), "repeat");
                }
                check(Team.sharded.core().items.get(Items.copper) == 680 &&
                    Team.sharded.core().items.get(Items.lead) == 75 &&
                    fixture.to.info.items.get(Items.copper) == 120, "stock");
            }
            String report = FunnelTracker.report();
            for(String key : new String[]{"contractAccepted", "contractCompleted", "contractClaimed", "routeRepeated", "delivered"}){
                check(report.contains("." + key + " = "), key);
            }
            Log.i("ReviewTest", "PASS " + step + " " + report);
        }catch(Throwable error){
            Log.e("ReviewTest", "FAIL " + step, error);
        }
    }

    private static void check(boolean condition, String name){
        if(!condition) throw new IllegalStateException(name);
    }
}
