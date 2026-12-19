package orbital.input;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import orbital.ai.*;
import orbital.ai.types.*;
import orbital.entities.units.*;
import orbital.game.EventType.*;
import orbital.game.BuildingLevels;
import orbital.game.Team;
import orbital.gen.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.blocks.ConstructBlock.*;

import static orbital.Vars.*;

/**
 * Orders for allied units, shared by the command tablet (x86) and the tapped-unit panel (touch),
 * so both do the same thing under the same name. Everything goes through the ordinary command
 * RPCs; the only local state is the escort, which resends the pilot's position while it lasts.
 */
public final class UnitOrders{
    /** Orders that wait for a tap on the map. */
    public enum MapOrder{
        move, attack, patrol
    }

    /** What a unit is doing right now, as read from its controller. */
    public enum Activity{
        piloted(TechUI.accent), idle(TechUI.armed), moving(TechUI.good), attacking(TechUI.bad), patrolling(TechUI.good),
        following(TechUI.accent), holding(TechUI.mid), mining(TechUI.good), building(TechUI.good), repairing(TechUI.good),
        defending(TechUI.bad);

        public final Color color;

        Activity(Color color){
            this.color = color;
        }

        public String localized(){
            return Core.bundle.get("unit.activity." + name());
        }
    }

    /** How often the escort is told where the pilot is, in ticks, and how far they must have gone. */
    private static final float escortInterval = 45f, escortStep = 12f;

    private static final IntSet escort = new IntSet();
    private static final IntSeq out = new IntSeq(), filtered = new IntSeq();
    private static final Vec2 lastAnchor = new Vec2();
    private static float escortTimer;
    private static @Nullable String refusal;
    private static long refusedAt;
    private static boolean escortChanged, registered;
    /** Global automatic defend mode: keeps allied combat hulls on the defend command. */
    private static boolean autoDefend;
    private static float autoDefendTimer;
    /** Last attack target picked from the map, highlighted and named on the HUD. */
    private static @Nullable Position attackFocus;
    private static @Nullable String attackFocusName;

    private UnitOrders(){
    }

    /** Starts the escort update; safe to call for every HUD that is built. */
    public static void init(){
        if(registered) return;
        registered = true;
        Events.run(Trigger.update, UnitOrders::updateEscort);
        Events.run(Trigger.update, UnitOrders::updateAutoDefend);
        Events.on(ResetEvent.class, e -> {
            escort.clear();
            autoDefend = false;
            autoDefendTimer = 0f;
            clearAttackFocus();
        });
    }

    /** Toggles automatic defend mode for every allied combat hull. */
    public static void toggleAutoDefend(){
        init();
        autoDefend = !autoDefend;
        autoDefendTimer = 0f;
        if(autoDefend) applyAutoDefend();
        if(ui != null){
            ui.showInfoToast("Auto-Defender: " + Core.bundle.get(autoDefend ? "support.hud.active" : "support.hud.inactive"), 2f);
        }
    }

    public static boolean autoDefendEnabled(){
        return autoDefend;
    }

    /** @return the defend button label showing whether automatic mode is active. */
    public static String autoDefendLabel(){
        return Core.bundle.get("tablet.order.defend") + " "
            + Core.bundle.get(autoDefend ? "support.hud.active" : "support.hud.inactive");
    }

    private static void updateAutoDefend(){
        if(attackFocus != null && !validAttackFocus()) clearAttackFocus();
        if(!autoDefend || state == null || !state.isGame() || state.isPaused() || net.client() || player == null) return;
        autoDefendTimer -= Time.delta;
        if(autoDefendTimer > 0f) return;
        autoDefendTimer = 30f;
        applyAutoDefend();
    }

    private static void applyAutoDefend(){
        if(player == null || Groups.unit == null) return;
        IntSeq ids = new IntSeq();
        Unit self = player.unit();
        Team team = player.team();
        for(Unit unit : Groups.unit){
            if(unit == null || unit == self || unit.dead || !unit.isValid() || unit.team != team) continue;
            if(!unit.type.canAttack || !unit.type.allowCommand(unit, UnitCommand.defendCommand)) continue;
            if(!(unit.controller() instanceof CommandAI)){
                if(unit.controller() instanceof Player || unit.controller() instanceof LogicAI) continue;
                unit.controller(new CommandAI());
            }
            if(unit.controller() instanceof CommandAI ai && ai.currentCommand() != UnitCommand.defendCommand){
                ids.add(unit.id);
            }
        }
        if(ids.size > 0) InputHandler.setUnitCommandChunked(ids, UnitCommand.defendCommand);
    }

    public static void clearAttackFocus(){
        attackFocus = null;
        attackFocusName = null;
    }

    private static boolean validAttackFocus(){
        if(attackFocus instanceof Building build) return build.isValid();
        if(attackFocus instanceof Unit unit) return unit.isValid() && !unit.dead;
        return false;
    }

    public static @Nullable Position attackFocus(){
        if(attackFocus != null && !validAttackFocus()) clearAttackFocus();
        return attackFocus;
    }

    public static @Nullable String attackFocusName(){
        if(attackFocus != null && !validAttackFocus()) clearAttackFocus();
        return attackFocusName;
    }

    /** @return the attack button label, naming the current target when there is one. */
    public static String attackLabel(){
        String base = Core.bundle.get("tablet.order.attack");
        String name = attackFocusName();
        if(name == null || name.isEmpty()) return base;
        if(name.length() > 12) name = name.substring(0, 11) + "...";
        return base + ": " + name;
    }

    //region reading

    public static Activity activity(Unit unit){
        if(unit == player.unit()){
            return InputHandler.localMining(unit) || unit.mining() ? Activity.mining : Activity.piloted;
        }
        if(!(unit.controller() instanceof CommandAI ai)) return Activity.idle;
        if(escort.contains(unit.id)) return Activity.following;

        UnitCommand command = ai.currentCommand();
        if(command == UnitCommand.mineCommand) return Activity.mining;
        if(command == UnitCommand.rebuildCommand || command == UnitCommand.assistCommand) return Activity.building;
        if(command == UnitCommand.repairCommand) return Activity.repairing;
        if(command == UnitCommand.defendCommand) return Activity.defending;
        if(ai.attackTarget != null) return Activity.attacking;
        if(ai.hasStance(UnitStance.patrol) && (ai.targetPos != null || ai.commandQueue.any())) return Activity.patrolling;
        if(ai.targetPos != null) return Activity.moving;
        return ai.hasStance(UnitStance.holdPosition) ? Activity.holding : Activity.idle;
    }

    /** @return whether every one of these units is escorting the pilot. */
    public static boolean following(IntSeq ids){
        if(ids.isEmpty()) return false;
        for(int i = 0; i < ids.size; i++){
            if(!escort.contains(ids.get(i))) return false;
        }
        return true;
    }

    private static IntSeq only(IntSeq ids, Boolf<Unit> check){
        filtered.clear();
        for(int i = 0; i < ids.size; i++){
            Unit unit = Groups.unit.getByID(ids.get(i));
            if(unit != null && check.get(unit)) filtered.add(unit.id);
        }
        return filtered;
    }

    //endregion
    //region orders

    /** Carries out an order that was armed and got its tap on the map. */
    public static void execute(MapOrder order, IntSeq ids, Vec2 pos){
        if(ids.isEmpty()){
            refuse("tablet.none");
            return;
        }
        switch(order){
            case move -> {
                move(ids, pos);
                ui.showInfoToast("@tablet.sent.move", 2f);
            }
            case patrol -> {
                patrol(ids, pos);
                ui.showInfoToast("@tablet.sent.patrol", 2f);
            }
            case attack -> {
                if(attack(ids, pos)) ui.showInfoToast("@tablet.sent.attack", 2f);
                else refuse("tablet.noTarget");
            }
        }
    }

    /** Tells the player why nothing happened; the compact HUD shows no toasts, so its panel reads {@link #refusal}. */
    private static void refuse(String key){
        refusal = key;
        refusedAt = Time.millis();
        ui.showInfoToast("@" + key, 2f);
    }

    /** @return the bundle key of a refusal from the last seconds, or null. */
    public static @Nullable String refusal(){
        return refusal != null && Time.timeSinceMillis(refusedAt) < 2500 ? refusal : null;
    }

    public static void move(IntSeq ids, Vec2 pos){
        release(ids);
        clearAttackFocus();
        clearStances(ids);
        sendTo(ids, pos, false);
    }

    /** @return false when there is no enemy under the point; the units then keep what they were doing. */
    public static boolean attack(IntSeq ids, Vec2 pos){
        Building build = world.buildWorld(pos.x, pos.y);
        if(build != null && (build.team == player.team() || build.team == orbital.game.Team.derelict || !build.isValid())) build = null;
        Unit target = build != null ? null : control.input.selectedEnemyUnit(pos.x, pos.y);
        if(build == null && target == null) return false;

        release(ids);
        clearStances(ids);
        Call.commandUnits(player, ids.toArray(), build, target, pos, false, true);
        attackFocus = build != null ? build : target;
        attackFocusName = build != null ? build.block.localizedName : target.type.localizedName;
        return true;
    }

    /** Goes back and forth between where the group is now and the point, chasing what it meets. */
    public static void patrol(IntSeq ids, Vec2 pos){
        release(ids);
        clearAttackFocus();
        clearStances(ids);

        Vec2 start = new Vec2();
        int count = 0;
        for(int i = 0; i < ids.size; i++){
            Unit unit = Groups.unit.getByID(ids.get(i));
            if(unit == null) continue;
            start.add(unit.x, unit.y);
            count++;
        }
        sendTo(ids, pos, false);
        if(count > 0) sendTo(ids, start.scl(1f / count), true);
        InputHandler.setUnitStanceChunked(ids, UnitStance.pursueTarget, true);
        InputHandler.setUnitStanceChunked(ids, UnitStance.patrol, true);
    }

    /** Drops everything: route, target, stances, and a running job such as mining. */
    public static void stop(IntSeq ids){
        release(ids);
        clearAttackFocus();
        clearStances(ids);
        InputHandler.setUnitStanceChunked(ids, UnitStance.stop, false);
        IntSeq busy = only(ids, u -> u.controller() instanceof CommandAI ai && ai.currentCommand() != UnitCommand.moveCommand
            && u.type.allowCommand(u, UnitCommand.moveCommand));
        if(busy.size > 0) InputHandler.setUnitCommandChunked(busy, UnitCommand.moveCommand);
    }

    public static void hold(IntSeq ids){
        release(ids);
        clearAttackFocus();
        clearStances(ids);
        InputHandler.setUnitStanceChunked(ids, UnitStance.stop, false);
        InputHandler.setUnitStanceChunked(ids, UnitStance.holdPosition, true);
    }

    public static void defend(IntSeq ids){
        release(ids);
        clearAttackFocus();
        IntSeq able = only(ids, u -> u.type.allowCommand(u, UnitCommand.defendCommand));
        if(able.size > 0) InputHandler.setUnitCommandChunked(able, UnitCommand.defendCommand);
    }

    /** Rebuild command on or off, for the units that can build. */
    public static void construct(IntSeq ids, boolean on){
        release(ids);
        clearAttackFocus();
        IntSeq able = only(ids, u -> u.type.allowCommand(u, UnitCommand.rebuildCommand));
        if(able.size > 0){
            InputHandler.setUnitCommandChunked(able, on ? UnitCommand.rebuildCommand : UnitCommand.moveCommand);
            if(on) queueIncompleteConstructions(able);
        }
    }

    private static void queueIncompleteConstructions(IntSeq ids){
        for(int i = 0; i < ids.size; i++){
            queueIncompleteConstructions(Groups.unit.getByID(ids.get(i)));
        }
    }

    /** Queues every half-built construction of the unit's team so the builder finishes it automatically. */
    public static void queueIncompleteConstructions(@Nullable Unit unit){
        if(unit == null || unit.dead || !unit.isValid() || unit.team == null || world == null || Groups.build == null) return;
        for(Building build : Groups.build){
            if(!(build instanceof ConstructBuild site) || site.team != unit.team || !BuildingLevels.isIncomplete(site)) continue;
            unit.addBuild(new BuildPlan(site.tileX(), site.tileY(), site.rotation, site.current, site.lastConfig), true);
        }
    }

    public static void follow(IntSeq ids, boolean on){
        if(!on){
            stop(ids);
            return;
        }
        clearAttackFocus();
        clearStances(ids);
        escort.addAll(ids);
        escortChanged = true;
        escortTimer = 0f;
    }

    /** Takes units out of the escort: any other order replaces it. */
    public static void release(IntSeq ids){
        for(int i = 0; i < ids.size; i++) escort.remove(ids.get(i));
    }

    /** Drops what the own ship was doing on its own: the route and the mining order. */
    public static void stopOwn(){
        TestFeaturesMoveControl.cancelMove();
        Unit unit = player.unit();
        if(unit != null && !player.dead()) LocalMiningOrder.cancel(unit);
    }

    /** @return the point units return to: the pilot, or the core while there is none. */
    public static @Nullable Vec2 anchor(){
        Unit self = player.unit();
        if(self != null && !player.dead()) return new Vec2(self.x, self.y);
        Building core = player.core();
        return core == null ? null : new Vec2(core.x, core.y);
    }

    private static void clearStances(IntSeq ids){
        InputHandler.setUnitStanceChunked(ids, UnitStance.holdPosition, false);
        InputHandler.setUnitStanceChunked(ids, UnitStance.patrol, false);
        InputHandler.setUnitStanceChunked(ids, UnitStance.pursueTarget, false);
    }

    private static void sendTo(IntSeq ids, Vec2 pos, boolean queue){
        if(ids.size > 0) Call.commandUnits(player, ids.toArray(), null, null, pos, queue, true);
    }

    private static void updateEscort(){
        if(escort.isEmpty() || state == null || !state.isGame() || state.isPaused() || player == null) return;
        escortTimer -= Time.delta;
        if(escortTimer > 0f) return;
        escortTimer = escortInterval;

        out.clear();
        escort.each(out::add);
        for(int i = out.size - 1; i >= 0; i--){
            Unit unit = Groups.unit.getByID(out.get(i));
            //a hull the player took over, lost or that changed sides is no longer an escort
            if(unit == null || unit.dead || unit.team != player.team() || !unit.isCommandable()){
                escort.remove(out.get(i));
                out.removeIndex(i);
            }
        }

        Vec2 anchor = anchor();
        if(out.isEmpty() || anchor == null || (!escortChanged && anchor.within(lastAnchor, escortStep))) return;
        escortChanged = false;
        lastAnchor.set(anchor);
        sendTo(out, anchor, false);
    }

    //endregion
}
