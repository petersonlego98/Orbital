package orbital.game;

import arc.*;
import arc.func.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.ui.*;
import arc.struct.*;
import arc.util.*;
import orbital.entities.units.*;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.ui.*;
import orbital.ui.ClickTutorial.*;

import static orbital.Vars.*;

/**
 * "Tap here" coach of the player's first battle royale, built on {@link ClickTutorial}.
 *
 * <p>Two short runs, each shown once:</p>
 * <ul>
 *     <li>{@link #setupId}: the simplest start that works alone - "Continuar" with bots (the
 *     default choice), pick a ship, "Próximo", "Iniciar batalha". Only for a local match with bots;
 *     choosing to host or join stops it without marking it seen.</li>
 *     <li>{@link #matchId}: once the fight is live ({@link BattleRoyaleMode#battleStarted()}, so
 *     after the start lock of a hosted match): move, install a module from the floor, aim and
 *     fire, the module bar with its red X and, for whoever did not see the start, the goal.
 *     Guests of an online match get it too; nothing is ever paused.</li>
 * </ul>
 * Skipping either run marks both as seen.
 */
public final class BattleRoyaleTutorial{
    public static final String setupId = "br-setup", matchId = "br-first-match";

    /** Element names given to the setup controls (see the dialogs). */
    public static final String
        confirmName = "br-presetup-confirm",
        hullsName = "br-setup-hulls",
        nextName = "br-setup-next",
        startName = "br-setup-start";

    private static boolean installed;
    /** The player pressed "Continuar" with bots selected in the pre-setup dialog that is open now. */
    private static boolean confirmedBots;
    /** The setup run reached its last step, which already told the goal of the match. */
    private static boolean goalShown;
    /** Seconds the setup run has been waiting in the menu with no match loading. */
    private static float menuTime;

    private static @Nullable DroppedModule targetDrop;
    private static final Vec2 dropPos = new Vec2();

    private BattleRoyaleTutorial(){
    }

    /** Hooks the per-frame check that starts the match run. Safe to call many times. */
    public static void install(){
        if(installed || headless) return;
        installed = true;
        Events.run(Trigger.update, BattleRoyaleTutorial::update);
    }

    // ---------------------------------------------------------------- pre-setup dialog hooks

    /** The pre-setup dialog was shown: first time in the mode, point at the start with bots. */
    public static void preSetupShown(){
        if(headless) return;
        install();
        confirmedBots = false;
        goalShown = false;
        menuTime = 0f;
        if(ClickTutorial.seen(setupId) || ClickTutorial.active()) return;

        ClickTutorial.create(setupId)
            //the run goes on from the menu into the loaded match
            .keepOnReset()
            .onFinish(BattleRoyaleTutorial::finished)
            .steps(
                Step.named(confirmName, "tutorial.br.confirm"),
                wizard(Step.named(hullsName, "tutorial.br.hull")),
                wizard(Step.named(nextName, "tutorial.br.next")),
                wizard(Step.named(startName, "tutorial.br.start"))
            ).start();
    }

    /** "Continuar" was pressed; called before the dialog hides. */
    public static void preSetupConfirmed(boolean bots){
        confirmedBots = bots;
    }

    /** The pre-setup dialog closed: without a bot match there is no wizard to guide. */
    public static void preSetupHidden(){
        if(!confirmedBots && ClickTutorial.active(setupId)) ClickTutorial.stop();
    }

    /** Wizard steps: hidden until the match loads, done at once if the battle began some other way. */
    private static Step wizard(Step step){
        return step.when(BattleRoyaleMode::active).done(BattleRoyaleMode::battleStarted);
    }

    private static void finished(boolean completed){
        //"Pular" means the player does not want the coach: drop the rest of it too
        if(!completed){
            ClickTutorial.markSeen(setupId);
            ClickTutorial.markSeen(matchId);
        }
    }

    // ---------------------------------------------------------------- per frame

    private static void update(){
        if(headless || ui == null || Core.scene == null || state == null) return;

        try{
            if(ClickTutorial.active(setupId)){
                if(ClickTutorial.stepIndex() >= 3) goalShown = true;
                //back in the menu with nothing loading (load failed, left the match): try again next time
                boolean loading = ui.loadfrag != null && ui.loadfrag.shown();
                if(ClickTutorial.stepIndex() >= 1 && state.isMenu() && !loading){
                    menuTime += Core.graphics.getDeltaTime();
                    if(menuTime > 2f) ClickTutorial.stop();
                }else{
                    menuTime = 0f;
                }
                return;
            }

            if(ClickTutorial.active() || ClickTutorial.seen(matchId)) return;
            if(!state.isGame() || !BattleRoyaleMode.battleStarted()) return;
            if(player == null || player.dead() || player.unit() == null || player.unit().dead) return;
            if(ui.hudfrag == null || !ui.hudfrag.shown() || anyDialog()) return;

            startMatch();
        }catch(Throwable t){
            Log.err("[battle-royale] tutorial check failed", t);
        }
    }

    private static void startMatch(){
        targetDrop = null;
        boolean stick = mobile && Core.settings.getBool("analogstick", true);
        Unit unit = player.unit();
        Vec2 origin = new Vec2(unit.x, unit.y);
        int[] baseModules = {-1};

        //no stick on a phone: dragging only moves the camera here (MobileInput), so the step only
        //says where to turn the stick on and goes away by itself
        Boolp moveGiveUp = stick ? () -> false : after(mobile ? 8f : 20f);
        Step move = (stick
            ? Step.element(() -> stick("analogstick"), "tutorial.br.move")
            : Step.info("tutorial.br.movefree", () -> false))
            .tap(false)
            .done(() -> {
                Unit u = player.unit();
                return (u != null && !u.dead && !u.within(origin, 3f * tilesize)) || moveGiveUp.get();
            });

        Step module = Step.world(BattleRoyaleTutorial::nearestDrop, "tutorial.br.module")
            .radius(26f)
            .tap(false)
            //the drops lie a few tiles around the start: give the player time to fly there
            .timeout(40f)
            .done(() -> {
                int now = modules(player.unit());
                if(baseModules[0] < 0) baseModules[0] = now;
                return now > baseModules[0];
            });

        Boolp shooting = () -> player.shooting || (player.unit() != null && player.unit().isShooting());
        Boolp shootGiveUp = after(25f);
        //desktop: holding the left button no longer fires (DesktopInput), weapons fire on their own
        Step shoot = (mobile
            ? Step.element(() -> stick("aimstick"), "tutorial.br.shoot")
                .done(() -> shooting.get() || shootGiveUp.get())
            : Step.info("tutorial.br.shoot", after(6f)))
            .tap(false);

        Step bar = Step.element(BattleRoyaleTutorial::moduleBar, "tutorial.br.bar")
            .done(after(7f));

        Seq<Step> steps = Seq.with(move, module, shoot, bar);
        //a guest or host of an online match never saw the wizard's last sentence
        if(!goalShown) steps.add(Step.info("tutorial.br.goal", after(4f)));

        ClickTutorial.create(matchId)
            .onFinish(BattleRoyaleTutorial::finished)
            .steps(steps.toArray(Step.class))
            .start();
    }

    // ---------------------------------------------------------------- targets

    /** @return the inner stick (not the full-screen container that shares its name), or null. */
    private static @Nullable Element stick(String name){
        return Core.scene.find(e -> e instanceof AnalogStick && name.equals(e.name) && ClickTutorial.usable(e));
    }

    /** @return the visible module bar of the HUD (the first child of its full-screen corner layer). */
    private static @Nullable Element moduleBar(){
        Element fill = Core.scene.find(e -> "turret-loadout".equals(e.name));
        if(!(fill instanceof Group group) || group.getChildren().isEmpty()) return null;
        Element bar = group.getChildren().first();
        return ClickTutorial.usable(bar) ? bar : null;
    }

    /** @return the floor module to point at: kept while it lies there, weapons preferred, or null. */
    private static @Nullable Vec2 nearestDrop(){
        Unit unit = player.unit();
        if(unit == null || unit.dead) return null;

        if(targetDrop == null || !BattleRoyaleLoot.all().contains(targetDrop, true) || !targetDrop.canInstall(unit)){
            targetDrop = null;
            float best = Float.MAX_VALUE;
            for(DroppedModule drop : BattleRoyaleLoot.all()){
                if(!drop.canInstall(unit)) continue;
                float score = Mathf.dst2(unit.x, unit.y, drop.x, drop.y);
                //a weapon first: the next step is aiming and firing
                if(drop.kind != ModuleDropKind.weapon) score *= 2.25f;
                if(score < best){
                    best = score;
                    targetDrop = drop;
                }
            }
        }
        return targetDrop == null ? null : dropPos.set(targetDrop.x, targetDrop.y);
    }

    /** @return removable modules mounted on a unit: weapons, plates and support modules. */
    private static int modules(@Nullable Unit unit){
        if(unit == null) return 0;
        int count = unit.mountedTurrets();
        if(unit.wallMounts != null){
            for(WallMount mount : unit.wallMounts){
                if(mount != null) count++;
            }
        }
        if(unit.supportMounts != null){
            for(SupportMount mount : unit.supportMounts){
                if(mount != null && mount.block != null) count++;
            }
        }
        return count;
    }

    /** @return a condition that turns true after this many seconds checked with no dialog open. */
    private static Boolp after(float seconds){
        float[] time = {0f};
        return () -> {
            if(!anyDialog()) time[0] += Core.graphics.getDeltaTime();
            return time[0] >= seconds;
        };
    }

    private static boolean anyDialog(){
        for(Element child : Core.scene.root.getChildren()){
            if(child instanceof Dialog d && d.visible && d.isShown()) return true;
        }
        return false;
    }
}
