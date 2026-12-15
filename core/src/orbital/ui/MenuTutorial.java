package orbital.ui;

import arc.*;
import arc.scene.*;
import arc.util.*;
import orbital.content.*;
import orbital.game.BattleRoyaleTutorial;
import orbital.game.EventType.*;
import orbital.type.*;
import orbital.ui.ClickTutorial.*;

import static orbital.Vars.*;

/**
 * Main menu "tap here" highlights, built on {@link ClickTutorial}: where to tap to reach the two
 * guided flows that already exist.
 * <ol>
 *     <li>{@link #battleId}: the Battle Royale button, while {@link BattleRoyaleTutorial#setupId}
 *     was never seen.</li>
 *     <li>{@link #starmapId}: the Star Map button, while {@link StarMapTutorial#id} was never seen and
 *     the player has no base on Quatia. Only on a later visit to the menu than the one where the
 *     first highlight ended.</li>
 * </ol>
 * Mobile: one step on the button of the grid. Desktop: "Jogar", then the item of its submenu.
 * Shown only while the menu is what the player looks at (no dialog, no loading screen); covered,
 * it stops without the flag and comes back once the menu is free again. Tapping the button (or
 * "Pular") sets only the flag of that highlight.
 */
public final class MenuTutorial{
    public static final String battleId = "menu-battleroyale", starmapId = "menu-starmap";
    /** {@link Element#name} of the menu buttons (both layouts). */
    public static final String
        playName = "menu-play",
        battleName = "menu-battleroyale",
        starmapName = "menu-starmap";

    /** Menu-visible seconds before a highlight starts (lets the menu settle after loading). */
    private static final float startDelay = 1f;
    /** Highlights started in one visit at most (a run whose targets never show must not loop). */
    private static final int maxAttempts = 5;

    private static boolean installed;
    /** A highlight ended (seen) during this visit to the menu: the next one waits for another visit. */
    private static boolean endedThisVisit;
    private static int attempts;
    private static float idleTime, lostTime;

    private MenuTutorial(){
    }

    /** Hooks the per-frame check. Safe to call many times. */
    public static void install(){
        if(installed || headless) return;
        installed = true;
        Events.run(Trigger.update, MenuTutorial::update);
    }

    /**
     * A menu button that runs an action was pressed; call before the action, so the highlight is
     * over before the flow it leads to starts its own tutorial (only one runs at a time).
     * @param name {@link Element#name} of the button, or null.
     */
    public static void pressed(@Nullable String name){
        try{
            if(ClickTutorial.active(battleId)){
                if(battleName.equals(name)){
                    finish(battleId);
                }else{
                    ClickTutorial.stop();
                }
            }else if(ClickTutorial.active(starmapId)){
                if(starmapName.equals(name)){
                    finish(starmapId);
                }else{
                    ClickTutorial.stop();
                }
            }
        }catch(Throwable t){
            Log.err("[menu-tutorial] press failed", t);
        }
    }

    private static void finish(String id){
        ClickTutorial.markSeen(id);
        endedThisVisit = true;
        ClickTutorial.stop();
    }

    private static boolean running(){
        return ClickTutorial.active(battleId) || ClickTutorial.active(starmapId);
    }

    private static void update(){
        if(headless || ui == null || Core.scene == null || Core.settings == null || state == null) return;

        try{
            if(!state.isMenu()){
                //a match (or the editor's world) counts as leaving the menu: the next visit is a new one
                endedThisVisit = false;
                attempts = 0;
                idleTime = 0f;
                return;
            }

            boolean loading = ui.loadfrag != null && ui.loadfrag.shown();
            //the welcome screen covers the menu: highlight a button only once the menu is revealed
            boolean free = !loading && ClickTutorial.topDialog() == null && !orbital.ui.fragments.WelcomeFragment.showing();

            if(running()){
                if(!free){
                    //a dialog or the loading screen took over: give the slot back, try again later
                    ClickTutorial.stop();
                    idleTime = 0f;
                    return;
                }
                //desktop: the submenu was closed (or another one opened) under the second step
                if(!mobile && ClickTutorial.stepIndex() == 1){
                    String target = ClickTutorial.active(battleId) ? battleName : starmapName;
                    if(!ClickTutorial.usable(find(target))){
                        lostTime += Core.graphics.getDeltaTime();
                        if(lostTime > 0.6f){
                            lostTime = 0f;
                            ClickTutorial.stop();
                        }
                    }else{
                        lostTime = 0f;
                    }
                }
                return;
            }

            if(!free || ClickTutorial.active() || endedThisVisit || attempts >= maxAttempts){
                idleTime = 0f;
                return;
            }

            idleTime += Core.graphics.getDeltaTime();
            if(idleTime < startDelay) return;
            idleTime = 0f;

            String id = pick();
            if(id == null) return;
            String target = id.equals(battleId) ? battleName : starmapName;
            //the menu layout is not built (or not shown) yet
            if(!ClickTutorial.usable(find(mobile ? target : playName)) && !ClickTutorial.usable(find(target))) return;

            String key = id.equals(battleId) ? "tutorial.menu.battle" : "tutorial.menu.starmap";
            Step[] steps = mobile
                //tap(false): a touch that slides off the button must not count; the real click ends it via pressed()
                ? new Step[]{Step.named(target, key).tap(false)}
                : new Step[]{
                    //"Jogar" opens the submenu; done once the item is there (also if it already was)
                    Step.named(playName, "tutorial.menu.play")
                        .tap(false)
                        .done(() -> ClickTutorial.usable(find(target))),
                    Step.named(target, key).tap(false)
                };

            lostTime = 0f;
            boolean started = ClickTutorial.create(id)
                .onFinish(completed -> endedThisVisit = true)
                .steps(steps)
                .start();
            if(started) attempts++;
        }catch(Throwable t){
            Log.err("[menu-tutorial] check failed", t);
        }
    }

    /** @return the highlight to show now, or null when none is due. */
    private static @Nullable String pick(){
        if(!ClickTutorial.seen(battleId) && !ClickTutorial.seen(BattleRoyaleTutorial.setupId)){
            return battleId;
        }
        if(!ClickTutorial.seen(starmapId) && !ClickTutorial.seen(StarMapTutorial.id) && !hasQuatiaBase()){
            return starmapId;
        }
        return null;
    }

    private static boolean hasQuatiaBase(){
        Planet quatia = Planets.qatia;
        return !replayRequested() && quatia != null && quatia.sectors.contains(Sector::hasBase);
    }

    /** @return whether the player asked to see every tutorial again, even the ones a veteran skips. */
    public static boolean replayRequested(){
        return Core.settings != null && Core.settings.getBool(replayKey, false);
    }

    /** Forgets every "seen" flag, so each click tutorial shows once more ("Rever tutorial" in the settings). */
    public static void replayAll(){
        ClickTutorial.stop();
        for(String id : new String[]{battleId, starmapId, StarMapTutorial.id,
            BattleRoyaleTutorial.setupId, BattleRoyaleTutorial.matchId,
            orbital.game.BattleRoyaleRoomTutorial.hostId, orbital.game.BattleRoyaleRoomTutorial.joinId}){
            ClickTutorial.reset(id);
        }
        Core.settings.put(replayKey, true);
    }

    private static final String replayKey = ClickTutorial.settingPrefix + "replay";

    private static @Nullable Element find(String name){
        return Core.scene.find(e -> name.equals(e.name) && ClickTutorial.usable(e));
    }
}
