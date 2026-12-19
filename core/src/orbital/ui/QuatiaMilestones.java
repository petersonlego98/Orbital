package orbital.ui;

import arc.Core;
import arc.util.Strings;
import orbital.content.Planets;
import orbital.game.ExpeditionClock;
import orbital.game.TestNewFeaturesMode;
import orbital.game.EventType.FunnelEvent;
import orbital.ui.fragments.HintsFragment;
import static orbital.Vars.*;

/** Local tutorial progress, independent of the optional metrics report. */
public final class QuatiaMilestones{
    private static final String oreKey = "quatia-tutorial-mined";
    private static final String deliveredKey = "quatia-tutorial-delivered";

    private QuatiaMilestones(){}

    private static boolean tracking(){
        return HintsFragment.inFirstQuatiaSector() && !net.active() && !TestNewFeaturesMode.active()
            && !Core.settings.getBool("orbital.campaign-tutorial-done") && !delivered();
    }

    /** Called only by the pilot's mining cycle, after the actual transfer. */
    public static void mined(int produced, boolean credited){
        if(produced <= 0) return;
        arc.Events.fire(FunnelEvent.extraction);
        if(credited) arc.Events.fire(FunnelEvent.automation);
        if(!tracking()) return;
        if(!extracted()) Core.settings.put(oreKey, true);
        if(credited) Core.settings.put(deliveredKey, true);
    }

    public static boolean extracted(){
        return Core.settings.getBool(oreKey);
    }

    public static boolean delivered(){
        return Core.settings.getBool(deliveredKey);
    }

    public static void reset(){
        Core.settings.remove(oreKey);
        Core.settings.remove(deliveredKey);
    }

    public static String nextGoal(){
        String goal = Core.bundle.get(Planets.gier.unlocked() ? "quatia.explore" : "quatia.discover");
        long remaining = ExpeditionClock.artifactRemainingMillis();
        return goal + "\n" + (remaining > 0 ? Core.bundle.format("quatia.research", Strings.formatMillis(remaining))
            : Core.bundle.get("quatia.research.empty"));
    }
}
