package orbital.ui;

import arc.*;
import arc.graphics.g3d.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.util.*;
import orbital.content.*;
import orbital.type.*;
import orbital.ui.ClickTutorial.*;
import orbital.ui.dialogs.*;

import static orbital.Vars.*;

/**
 * First visit to the star map from the main menu: a {@link ClickTutorial} that shows where to tap
 * to reach Quatia's starting sector.
 * <ol>
 *     <li>the Quatia button of the planet list (done when Quatia is in view, list or sphere tap);</li>
 *     <li>the starting sector on the globe, projected to the screen every frame (done on tapping it);</li>
 *     <li>the launch button of the sector panel (done on tapping it or when the load starts).</li>
 * </ol>
 * Started by {@link PlanetDialog#show()}; flag {@code orbital.clicktut.starmap-quatia}.
 * Closing the map with Back interrupts it without the flag, so it comes back next time.
 */
public final class StarMapTutorial{
    public static final String id = "starmap-quatia";
    /** {@link Element#name} of the launch/go button of the selected-sector panel. */
    public static final String launchButtonName = "starmap-sector-launch";

    private static final Vec2 screenPos = new Vec2();
    private static final Vec3 normal = new Vec3(), toCam = new Vec3(), projected = new Vec3();
    private static boolean hooked;

    private StarMapTutorial(){
    }

    /** {@link Element#name} of a planet's button in the star map's planet list. */
    public static String planetButtonName(Planet planet){
        return "starmap-planet-" + planet.name;
    }

    /** Called right after the star map is shown; starts the tutorial on the first visit from the menu. */
    public static void onShow(PlanetDialog dialog){
        if(headless || dialog == null) return;
        //one frame later: whoever opened the map may open another dialog on top right after
        //(ExpeditionClock.leaveSector shows the map, then the expedition dialog over it)
        Core.app.post(() -> begin(dialog));
    }

    private static void begin(PlanetDialog dialog){
        try{
            if(headless || dialog == null || dialog != ui.planet || !dialog.isShown()) return;
            //the map must be what the player looks at, not covered by another dialog
            if(ClickTutorial.topDialog() != dialog){ Log.info("[starmap-tutorial] not started: another dialog is on top"); return; }
            if(dialog.mode != PlanetDialog.Mode.look){ Log.info("[starmap-tutorial] not started: map mode @", dialog.mode); return; }
            //only the first trip from the main menu; never inside a match or on a client
            if(!state.isMenu() || state.rules.sector != null || net.client()){ Log.info("[starmap-tutorial] not started: not opened from the menu"); return; }
            //a battle royale room coach still waiting (hidden) for its room gives the slot back
            orbital.game.BattleRoyaleRoomTutorial.yieldPending();
            if(ClickTutorial.seen(id) || ClickTutorial.active()){ Log.info("[starmap-tutorial] not started: seen=@ otherRunning=@", ClickTutorial.seen(id), ClickTutorial.active()); return; }

            Planet quatia = Planets.qatia;
            if(quatia == null || quatia.sectors.isEmpty()) return;

            //a player who already has a base on Quatia knows the way
            if(!MenuTutorial.replayRequested() && quatia.sectors.contains(Sector::hasBase)){
                Log.info("[starmap-tutorial] not needed: the player already has a base on Quatia");
                ClickTutorial.markSeen(id);
                return;
            }

            hook();

            boolean started = ClickTutorial.create(id)
                .onFinish(done -> {
                    if(done && launchStarted()) Events.fire(orbital.game.EventType.FunnelEvent.tutorialCompleted);
                })
                //the launch resets the world: keep the run so the last step can close it (and set the flag)
                .keepOnReset()
                .steps(
                    Step.named(() -> ui.planet, planetButtonName(quatia), "tutorial.starmap.planet")
                        .when(StarMapTutorial::mapOpen)
                        //no tap shortcut: a touch that drags off the button (or scrolls the list) is no click;
                        //the real click ends the step through viewPlanet
                        .tap(false)
                        .done(() -> onQuatia() || launchStarted()),

                    Step.screen(StarMapTutorial::sectorScreen, "tutorial.starmap.sector")
                        .owner(() -> ui.planet)
                        .radius(30f)
                        .timeout(12f)
                        .when(StarMapTutorial::onQuatiaOrRestart)
                        .done(StarMapTutorial::launchStarted),

                    Step.named(() -> ui.planet, launchButtonName, "tutorial.starmap.launch")
                        .timeout(12f)
                        .when(StarMapTutorial::onQuatiaOrRestart)
                        .done(StarMapTutorial::launchStarted)
                ).start();

            if(started){
                Events.fire(orbital.game.EventType.FunnelEvent.tutorialStarted);
                //the old text-only first-open hint says the same thing: the coach replaces it
                Core.settings.put("orbital.starmap-hint-done", true);
            }
        }catch(Throwable t){
            Log.err("[starmap-tutorial] could not start", t);
        }
    }

    private static void hook(){
        if(hooked || ui.planet == null) return;
        hooked = true;
        //Back (or anything but a launch) closes the map: interrupt without the flag
        ui.planet.hidden(() -> {
            if(ClickTutorial.active(id) && !launchStarted()){
                ClickTutorial.stop();
            }
        });
    }

    static boolean mapOpen(){
        return ui.planet != null && ui.planet.isShown() && ui.planet.mode == PlanetDialog.Mode.look;
    }

    /**
     * Shows steps 2 and 3 only on Quatia. If the player went back to the system view (or another
     * planet) meanwhile, the run starts over at the Quatia button (the flag is not set yet).
     */
    static boolean onQuatiaOrRestart(){
        if(!mapOpen()) return false;
        if(onQuatia()) return true;
        if(ClickTutorial.active(id) && !launchStarted() && ui.planet.state.otherCamPos == null){
            ClickTutorial.stop();
            onShow(ui.planet);
        }
        return false;
    }

    static boolean onQuatia(){
        return ui.planet != null && !ui.planet.state.systemView && ui.planet.state.planet == Planets.qatia;
    }

    /** A sector load is under way (launch button, double tap on the sector...) or the game already runs. */
    static boolean launchStarted(){
        return (ui.loadfrag != null && ui.loadfrag.shown()) || !state.isMenu();
    }

    /** Quatia's starting sector (the tutorial sector of HintsFragment's campaign hints). */
    static @Nullable Sector target(){
        Planet quatia = Planets.qatia;
        if(quatia == null || quatia.sectors.isEmpty()) return null;
        return quatia.sectors.get(Math.min(quatia.startSector, quatia.sectors.size - 1));
    }

    /** Stage position of the starting sector on the globe, or null while it is not visible. */
    static @Nullable Vec2 sectorScreen(){
        PlanetDialog dialog = ui.planet;
        Planet quatia = Planets.qatia;
        if(dialog == null || quatia == null || !onQuatia() || dialog.state.otherCamPos != null) return null;

        Sector sector = target();
        if(sector == null) return null;

        Camera3D cam = dialog.planets.cam;
        //on the far side of the globe: turn the camera towards it instead of pointing at nothing
        quatia.lookAt(sector, normal).nor();
        toCam.set(cam.position).sub(quatia.position);
        if(normal.dot(toCam) < quatia.radius * 1.02f){
            dialog.lookAt(sector, 0.08f);
            return null;
        }

        Vec3 p = quatia.project(sector, cam, projected);
        return screenPos.set(p.x, p.y);
    }
}
