package orbital.game;

import arc.*;
import arc.func.*;
import arc.scene.*;
import arc.scene.ui.*;
import arc.struct.*;
import arc.util.*;
import orbital.game.EventType.*;
import orbital.ui.*;
import orbital.ui.ClickTutorial.*;

import static orbital.Vars.*;

/**
 * "Tap here" coach of the online room options of the battle royale pre-setup dialog, built on
 * {@link ClickTutorial}. Separate from the bot match coach ({@link BattleRoyaleTutorial#setupId}),
 * which gives way when one of these starts.
 * <ul>
 *     <li>{@link #hostId}: the first time "Esperar jogadores reais" is chosen - how many players,
 *     "Continuar" (creates the room), then on the invite dialog the copy (and share) button and a
 *     last sentence about the wait. A failed sign-in or room, or the invite closed before the code
 *     was copied, stop it without the flag, so it comes back on the next attempt.</li>
 *     <li>{@link #joinId}: the first time "Entrar com código da sala" is chosen - the code field,
 *     then the join button.</li>
 * </ul>
 */
public final class BattleRoyaleRoomTutorial{
    public static final String hostId = "br-host-room", joinId = "br-join-room";

    /** Element names given to the controls (see the dialogs). */
    public static final String
        playersName = "br-presetup-players",
        codeName = "br-presetup-code",
        joinName = "br-presetup-join",
        inviteCopyName = "br-invite-copy",
        inviteShareName = "br-invite-share";

    /** Seconds the run may wait, with nothing shown, for the room after the dialog closed. */
    private static final float roomTimeout = 120f, menuTimeout = 60f;

    private static boolean installed;
    /** "Continuar" was pressed with "Esperar jogadores reais" (cleared next frame if the dialog stayed open). */
    private static boolean hostConfirmed;
    /** ...and the dialog closed right away: the sign-in, match and room are under way. */
    private static boolean roomUnderWay;
    /** The join button was pressed. */
    private static boolean joinPressed;
    private static boolean inviteSeen, sawGame;
    private static float waitTime, menuTime;
    private static int copyStep = -1;
    private static @Nullable Dialog invite;

    private BattleRoyaleRoomTutorial(){
    }

    /** Hooks the per-frame watchdog. Safe to call many times. */
    public static void install(){
        if(installed || headless) return;
        installed = true;
        Events.run(Trigger.update, BattleRoyaleRoomTutorial::update);
    }

    // ---------------------------------------------------------------- pre-setup dialog hooks

    /** The pre-setup dialog was shown; call before {@link BattleRoyaleTutorial#preSetupShown()}. */
    public static void preSetupShown(){
        if(headless) return;
        install();
        //a run left over from an earlier attempt belongs to that attempt
        if(ClickTutorial.active(hostId) || ClickTutorial.active(joinId)) ClickTutorial.stop();
        clear();
    }

    /** "Preencher vagas com bots" was chosen: drop the room coach, give the bot coach its turn back. */
    public static void botsChosen(){
        if(headless) return;
        try{
            if(ClickTutorial.active(hostId) || ClickTutorial.active(joinId)) ClickTutorial.stop();
            if(!ClickTutorial.active()) BattleRoyaleTutorial.preSetupShown();
        }catch(Throwable t){
            Log.err("[battle-royale] room tutorial failed", t);
        }
    }

    /** "Esperar jogadores reais" was chosen. */
    public static void hostChosen(){
        if(headless) return;
        try{
            if(ClickTutorial.active(joinId)) ClickTutorial.stop();
            if(ClickTutorial.seen(hostId) || ClickTutorial.active(hostId)) return;
            //the bot coach gives way (without its flag: it comes back for a bot match)
            if(ClickTutorial.active(BattleRoyaleTutorial.setupId)) ClickTutorial.stop();
            if(ClickTutorial.active()) return;
            install();
            clear();

            Seq<Step> steps = new Seq<>();
            steps.add(Step.named(playersName, "tutorial.br.host.players")
                .done(() -> roomUnderWay));
            steps.add(Step.named(BattleRoyaleTutorial.confirmName, "tutorial.br.host.confirm")
                .tap(false)
                .done(() -> roomUnderWay));
            copyStep = steps.size;
            steps.add(Step.named(() -> invite, inviteCopyName, "tutorial.br.host.copy")
                .when(BattleRoyaleRoomTutorial::inviteOpen));
            if(platform != null && platform.canShareText()){
                steps.add(Step.named(() -> invite, inviteShareName, "tutorial.br.host.share")
                    .when(BattleRoyaleRoomTutorial::inviteOpen)
                    .done(() -> inviteSeen && !inviteOpen()));
            }
            Boolp waitShown = after(7f);
            steps.add(Step.info("tutorial.br.host.wait",
                () -> !BattleRoyaleMode.waitingForPlayers() || waitShown.get()));

            ClickTutorial.create(hostId)
                //the hosted match loads a world: the run goes on into it
                .keepOnReset()
                .steps(steps.toArray(Step.class))
                .start();
        }catch(Throwable t){
            Log.err("[battle-royale] room tutorial failed", t);
        }
    }

    /** "Entrar com código da sala" was chosen. */
    public static void joinChosen(){
        if(headless) return;
        try{
            if(ClickTutorial.active(hostId)) ClickTutorial.stop();
            if(ClickTutorial.seen(joinId) || ClickTutorial.active(joinId)) return;
            if(ClickTutorial.active(BattleRoyaleTutorial.setupId)) ClickTutorial.stop();
            if(ClickTutorial.active()) return;
            install();
            clear();

            ClickTutorial.create(joinId)
                .steps(
                    Step.named(codeName, "tutorial.br.join.code")
                        .tap(false)
                        .done(BattleRoyaleRoomTutorial::codeTyped),
                    Step.named(joinName, "tutorial.br.join.button")
                        .done(() -> joinPressed)
                ).start();
        }catch(Throwable t){
            Log.err("[battle-royale] room tutorial failed", t);
        }
    }

    /** "Continuar" was pressed; called before the dialog hides. */
    public static void preSetupConfirmed(boolean bots){
        if(bots){
            if(ClickTutorial.active(hostId) || ClickTutorial.active(joinId)) ClickTutorial.stop();
        }else{
            hostConfirmed = true;
        }
    }

    /** The join button was pressed; called before the dialog hides. */
    public static void joinPressed(){
        joinPressed = true;
    }

    /** The pre-setup dialog closed. */
    public static void preSetupHidden(){
        if(ClickTutorial.active(joinId)){
            //pressing the join button was the last step
            if(joinPressed) ClickTutorial.markSeen(joinId);
            ClickTutorial.stop();
        }
        if(ClickTutorial.active(hostId)){
            if(hostConfirmed){
                roomUnderWay = true;
            }else{
                ClickTutorial.stop();
            }
        }
    }

    /** The invite dialog with the room code was shown. */
    public static void inviteShown(Dialog dialog){
        if(headless || !ClickTutorial.active(hostId)) return;
        invite = dialog;
        inviteSeen = true;
        roomUnderWay = true;
    }

    /**
     * The name, sign-in or room failed (or was refused): the hidden host run stops without its
     * flag, so it comes back on the next attempt. Safe to call from paths shared with joining.
     */
    public static void hostFailed(){
        try{
            if(ClickTutorial.active(hostId)) ClickTutorial.stop();
        }catch(Throwable t){
            Log.err("[battle-royale] room tutorial failed", t);
        }
    }

    /**
     * Another flow wants the tutorial slot (e.g. the star map): a host run still waiting, unseen,
     * for its room gives way (without its flag).
     */
    public static void yieldPending(){
        try{
            if(ClickTutorial.active(hostId) && roomUnderWay && !inviteSeen) ClickTutorial.stop();
        }catch(Throwable t){
            Log.err("[battle-royale] room tutorial failed", t);
        }
    }

    // ---------------------------------------------------------------- per frame

    private static void update(){
        if(headless || ui == null || Core.scene == null || state == null) return;
        try{
            //"Continuar" that did not close the dialog (no sign-in available...): no room is coming
            if(!roomUnderWay) hostConfirmed = false;
            //the run is over: do not keep the closed invite dialog alive
            if(!ClickTutorial.active(hostId)) invite = null;
            if(!ClickTutorial.active(hostId) || !roomUnderWay) return;

            boolean loading = ui.loadfrag != null && ui.loadfrag.shown();
            if(state.isGame()) sawGame = true;

            //back in the menu after the match (room failed, match aborted or left)
            if(sawGame && state.isMenu() && !loading){
                if(ClickTutorial.stepIndex() > copyStep) ClickTutorial.markSeen(hostId);
                ClickTutorial.stop();
                return;
            }

            if(!inviteSeen){
                float delta = Core.graphics.getDeltaTime();
                //the player typing the name in the menu is not the room taking long
                if(!(state.isMenu() && !loading && Core.scene.hasDialog())) waitTime += delta;
                //sign-in failed or was cancelled: no callback, only the wait running out
                //(a dialog on top, e.g. the name input or the sign-in notice, does not count: the
                //failures that have a callback stop the run through hostFailed())
                if(state.isMenu() && !loading){
                    if(!Core.scene.hasDialog()) menuTime += delta;
                }else{
                    menuTime = 0f;
                }
                if(menuTime > menuTimeout || waitTime > roomTimeout) ClickTutorial.stop();
                return;
            }

            //the invite was closed before the code was copied: show it again next time
            if(!inviteOpen() && ClickTutorial.stepIndex() <= copyStep) ClickTutorial.stop();
        }catch(Throwable t){
            Log.err("[battle-royale] room tutorial check failed", t);
        }
    }

    // ---------------------------------------------------------------- helpers

    private static void clear(){
        hostConfirmed = roomUnderWay = joinPressed = inviteSeen = sawGame = false;
        waitTime = menuTime = 0f;
        copyStep = -1;
        invite = null;
    }

    private static boolean inviteOpen(){
        return invite != null && invite.isShown();
    }

    private static boolean codeTyped(){
        Element e = Core.scene.find(x -> codeName.equals(x.name));
        return e instanceof TextField field && !field.getText().trim().isEmpty();
    }

    /** @return a condition that turns true after this many seconds of checks. */
    private static Boolp after(float seconds){
        float[] time = {0f};
        return () -> {
            time[0] += Core.graphics.getDeltaTime();
            return time[0] >= seconds;
        };
    }
}
