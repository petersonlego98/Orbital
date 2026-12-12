package orbital.game;

import arc.*;
import arc.math.*;
import orbital.world.*;

import static orbital.Vars.*;

/** Persisted toggles of the Novidades (test-features) mode: performance overlay, always-active buildings and build multiplier. */
public final class TestFeaturePrefs{
    /** Setting: show the performance overlay while the Novidades mode is active. On by default. */
    public static final String perfOverlayKey = "testfeatures.perfoverlay";
    /** Setting: keep every player building running without waiting for local power or demand. Off by default. */
    public static final String alwaysActiveKey = "testfeatures.alwaysactive";
    /** Setting: how many structures one manual build click places in a row, 1..9. Default 1. */
    public static final String buildMultiplierKey = "testfeatures.buildmult";

    /** @return whether the performance overlay is shown while the Novidades mode runs. */
    public static boolean perfOverlayEnabled(){
        return Core.settings.getBool(perfOverlayKey, true);
    }

    /** Persists the performance-overlay toggle. */
    public static void setPerfOverlay(boolean enabled){
        Core.settings.put(perfOverlayKey, enabled);
        Core.settings.manualSave();
    }

    /** @return whether player buildings must stay running without local supply/demand gating. */
    public static boolean alwaysActiveEnabled(){
        return Core.settings.getBool(alwaysActiveKey, false);
    }

    /**
     * Flips the "keep buildings running" toggle. In an active session it updates the team rule
     * immediately and wakes buildings that had fallen asleep; on the menu it only persists the
     * value for the next visit.
     */
    public static void setAlwaysActive(boolean enabled){
        Core.settings.put(alwaysActiveKey, enabled);
        Core.settings.manualSave();
        if(!TestNewFeaturesMode.active()) return;

        if(player != null && player.team() != null){
            player.team().rules().cheat = enabled;
        }
        if(enabled){
            for(Tile tile : world.tiles){
                if(tile.build != null) tile.build.noSleep();
            }
        }
    }

    /** @return how many structures one manual click places, clamped to 1..9. */
    public static int buildMultiplier(){
        return Mathf.clamp(Core.settings.getInt(buildMultiplierKey, 1), 1, 9);
    }

    /** Persists the build multiplier (1..9). */
    public static void setBuildMultiplier(int multiplier){
        Core.settings.putInt(buildMultiplierKey, Mathf.clamp(multiplier, 1, 9));
        Core.settings.manualSave();
    }
}
