package orbital.input;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import orbital.ai.*;
import orbital.ai.types.*;
import orbital.entities.*;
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
    /** Units told to attack automatically: they pick the closest enemy of the sector on their own. */
    private static final IntSet attackUnits = new IntSet();
    private static float attackTimer;
    /** Damage alert for defending hulls: where an ally was hurt, the attacker when known, and its expiry. */
    private static final float defendAlertTime = 60f * 8f;
    private static @Nullable Vec2 defendAlertPos;
    private static @Nullable Teamc defendAlertThreat;
    private static @Nullable Team defendAlertTeam;
    private static float defendAlertUntil = -1f;
    private static long defendAlertVersion;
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
        Events.run(Trigger.update, UnitOrders::updateAutoAttack);
        //any hit on an allied unit or building alerts the defenders to the attacker
        Events.on(UnitDamageEvent.class, e -> {
            if(e.unit != null) reportAllyDamage(e.unit, e.bullet != null && e.bullet.owner instanceof Teamc t ? t : null);
        });
        Events.on(BuildDamageEvent.class, e -> {
            if(e.build != null) reportAllyDamage(e.build, e.source != null && e.source.owner instanceof Teamc t ? t : null);
        });
        Events.on(ResetEvent.class, e -> {
            escort.clear();
            attackUnits.clear();
            attackTimer = 0f;
            autoDefend = false;
            autoDefendTimer = 0f;
            defendAlertPos = null;
            defendAlertThreat = null;
            defendAlertTeam = null;
            defendAlertUntil = -1f;
            clearAttackFocus();
        });
    }

    /** Toggles automatic defend mode for every allied combat or healing hull. */
    public static void toggleAutoDefend(){
        init();
        autoDefend = !autoDefend;
        autoDefendTimer = 0f;
        if(autoDefend){
            //defend and attack never run together: turning defend on turns attack off
            cancelAutoAttack();
            applyAutoDefend();
        }else clearAutoDefend();
        if(ui != null){
            ui.showInfoToast("Auto-Defender: " + Core.bundle.get(autoDefend ? "support.hud.active" : "support.hud.inactive"), 2f);
        }
    }

    public static boolean autoDefendEnabled(){
        return autoDefend;
    }

    /** Turns the automatic attack mode off without touching the hull orders. */
    private static void cancelAutoAttack(){
        attackUnits.clear();
        attackTimer = 0f;
        clearAttackFocus();
    }

    /** Turns the automatic defend mode off, so the attack mode can take over. */
    private static void cancelAutoDefend(){
        if(!autoDefend) return;
        autoDefend = false;
        autoDefendTimer = 0f;
        clearAutoDefend();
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
            //hulls with healing weapons defend too, so support ships answer the same alert
            if(!isDefender(unit) || !unit.type.allowCommand(unit, UnitCommand.defendCommand)) continue;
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

    /** @return whether this hull takes part in automatic defence (gun, heal weapon or mounted gun). */
    public static boolean isDefender(Unit unit){
        return unit != null && (unit.type.canAttack || unit.type.canHeal || unit.hasMountedGun());
    }

    /** Drops the automatic defend mode from the hulls that were only following it. */
    private static void clearAutoDefend(){
        if(player == null || Groups.unit == null) return;
        IntSeq ids = new IntSeq();
        Unit self = player.unit();
        for(Unit unit : Groups.unit){
            if(unit == null || unit == self || unit.dead || !unit.isValid() || unit.team != player.team()) continue;
            if(unit.controller() instanceof CommandAI ai && ai.currentCommand() == UnitCommand.defendCommand
                && unit.type.allowCommand(unit, UnitCommand.moveCommand)) ids.add(unit.id);
        }
        if(ids.size > 0) InputHandler.setUnitCommandChunked(ids, UnitCommand.moveCommand);
    }

    /** Notes that an allied unit or building took damage, so defending hulls go after the attacker. */
    public static void reportAllyDamage(@Nullable Teamc victim, @Nullable Teamc rawAttacker){
        if(victim == null || player == null || state == null || !state.isGame()) return;
        Team team = player.team();
        if(victim.team() != team) return;

        Teamc attacker = rawAttacker;
        if(attacker != null && (attacker == victim || attacker.team() == team || attacker.team() == Team.derelict
            || (attacker instanceof Healthc h && !h.isValid()))) attacker = null;

        boolean samePlaceActive = defendAlertActive() && defendAlertTeam == team && defendAlertPos != null
            && defendAlertPos.within(victim.getX(), victim.getY(), 8f);
        //a source-less hit on the same spot (fire, crush) keeps the attacker already known
        if(attacker == null && samePlaceActive) attacker = defendAlertThreat;

        boolean fresh = !samePlaceActive || defendAlertThreat != attacker;
        defendAlertTeam = team;
        if(defendAlertPos == null) defendAlertPos = new Vec2();
        defendAlertPos.set(victim.getX(), victim.getY());
        defendAlertThreat = attacker;
        defendAlertUntil = Time.time + defendAlertTime;
        if(fresh) defendAlertVersion++;
    }

    /** @return the enemy behind recent damage to this team, or null. */
    public static @Nullable Teamc defendThreat(Team team){
        if(!defendAlertActive() || defendAlertTeam != team || defendAlertThreat == null) return null;
        if(defendAlertThreat.team() == team || defendAlertThreat.team() == Team.derelict) return null;
        if(defendAlertThreat instanceof Healthc h && !h.isValid()) return null;
        return defendAlertThreat;
    }

    /** @return where this team was recently hurt, or null. */
    public static @Nullable Vec2 defendAlertPosition(Team team){
        return defendAlertActive() && defendAlertTeam == team ? defendAlertPos : null;
    }

    private static boolean defendAlertActive(){
        return defendAlertUntil >= Time.time && defendAlertPos != null && defendAlertTeam != null;
    }

    /** @return a counter that changes on every new damage alert. */
    public static long defendAlertVersion(){
        return defendAlertVersion;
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
                if(attack(ids, pos)){
                    if(ui != null) ui.showInfoToast("@tablet.sent.attack", 2f);
                }else attackOrder(ids);
            }
        }
    }

    /** Tells the player why nothing happened; the compact HUD shows no toasts, so its panel reads {@link #refusal}. */
    private static void refuse(String key){
        refusal = key;
        refusedAt = Time.millis();
        if(ui != null) ui.showInfoToast("@" + key, 2f);
    }

    /** @return the bundle key of a refusal from the last seconds, or null. */
    public static @Nullable String refusal(){
        return refusal != null && Time.timeSinceMillis(refusedAt) < 2500 ? refusal : null;
    }

    public static void move(IntSeq ids, Vec2 pos){
        release(ids);
        unattack(ids);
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

        cancelAutoDefend();
        release(ids);
        clearStances(ids);
        addAttack(ids);
        Call.commandUnits(player, ids.toArray(), build, target, pos, false, true);
        attackFocus = build != null ? build : target;
        attackFocusName = build != null ? build.block.localizedName : target.type.localizedName;
        return true;
    }

    /**
     * Automatic attack: every unit of the group hunts the closest enemy of the sector on its own
     * and keeps engaging while an enemy exists. With no enemy yet, the group waits in this mode
     * and attacks as soon as one appears.
     */
    public static void attackOrder(IntSeq ids){
        init();
        if(ids.isEmpty()){
            refuse("tablet.none");
            return;
        }
        //defend and attack never run together: turning attack on turns defend off
        cancelAutoDefend();
        release(ids);
        clearStances(ids);
        addAttack(ids);
        attackTimer = 0f;
        int count = autoAttack();
        if(ui != null) ui.showInfoToast(count > 0 ? "@tablet.sent.attack" : "@tablet.noTarget", 2f);
    }

    /** Turns the automatic attack mode off for every hull. */
    public static void clearAttackMode(){
        cancelAutoAttack();
    }

    /** @return whether any of these units is in automatic attack mode. */
    public static boolean attacking(IntSeq ids){
        if(ids.isEmpty()) return false;
        for(int i = 0; i < ids.size; i++){
            if(attackUnits.contains(ids.get(i))) return true;
        }
        return false;
    }

    private static void addAttack(IntSeq ids){
        for(int i = 0; i < ids.size; i++) attackUnits.add(ids.get(i));
    }

    private static void unattack(IntSeq ids){
        for(int i = 0; i < ids.size; i++) attackUnits.remove(ids.get(i));
    }

    private static void updateAutoAttack(){
        if(attackUnits.isEmpty() || state == null || !state.isGame() || state.isPaused() || net.client() || player == null) return;
        out.clear();
        attackUnits.each(out::add);
        for(int i = out.size - 1; i >= 0; i--){
            Unit unit = Groups.unit.getByID(out.get(i));
            if(unit == null || unit.dead || !unit.isValid() || unit.team != player.team() || !(unit.controller() instanceof CommandAI)){
                attackUnits.remove(out.get(i));
            }
        }
        if(attackUnits.isEmpty()) return;
        attackTimer -= Time.delta;
        if(attackTimer > 0f) return;
        attackTimer = 15f;
        autoAttack();
    }

    /** Sends each idle unit of the attack mode after the closest enemy of the sector. */
    private static int autoAttack(){
        if(attackUnits.isEmpty() || player == null || Groups.unit == null) return 0;
        out.clear();
        attackUnits.each(out::add);
        int count = 0;
        for(int i = 0; i < out.size; i++){
            Unit unit = Groups.unit.getByID(out.get(i));
            if(unit == null || unit.dead || !unit.isValid() || unit.team != player.team() || !(unit.controller() instanceof CommandAI ai)) continue;
            //keep a living target already being pursued
            if(ai.attackTarget != null && !Units.invalidateTarget(ai.attackTarget, unit.team, unit.x, unit.y)) continue;
            Teamc target = nearestEnemy(unit);
            if(target == null) continue;
            Call.commandUnits(player, new int[]{unit.id}, target instanceof Building build ? build : null,
                target instanceof Unit u ? u : null, new Vec2(target.getX(), target.getY()), false, true);
            attackFocus = target;
            attackFocusName = target instanceof Unit u ? u.type.localizedName : target instanceof Building b ? b.block.localizedName : null;
            count++;
        }
        return count;
    }

    /** @return the closest enemy unit in the sector, or an enemy building when no enemy unit exists. */
    private static @Nullable Teamc nearestEnemy(Unit unit){
        Unit bestUnit = null;
        float bestDst = Float.MAX_VALUE;
        for(Unit other : Groups.unit){
            if(other == null || other == unit || other.dead || !other.isValid()) continue;
            if(other.team == unit.team || other.team == Team.derelict) continue;
            if(!other.targetable(unit.team) || !unit.canTarget(other) || other.inFogTo(unit.team)) continue;
            float dst = other.dst2(unit);
            if(dst < bestDst){
                bestDst = dst;
                bestUnit = other;
            }
        }
        if(bestUnit != null) return bestUnit;
        if(!unit.type.targetGround || Groups.build == null) return null;

        Building bestBuild = null;
        bestDst = Float.MAX_VALUE;
        for(Building build : Groups.build){
            if(build == null || !build.isValid() || build.team == unit.team || build.team == Team.derelict) continue;
            if(!build.block.targetable) continue;
            float dst = build.dst2(unit);
            if(dst < bestDst){
                bestDst = dst;
                bestBuild = build;
            }
        }
        return bestBuild;
    }

    /** Goes back and forth between where the group is now and the point, chasing what it meets. */
    public static void patrol(IntSeq ids, Vec2 pos){
        release(ids);
        unattack(ids);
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
        unattack(ids);
        clearAttackFocus();
        clearStances(ids);
        InputHandler.setUnitStanceChunked(ids, UnitStance.stop, false);
        IntSeq busy = only(ids, u -> u.controller() instanceof CommandAI ai && ai.currentCommand() != UnitCommand.moveCommand
            && u.type.allowCommand(u, UnitCommand.moveCommand));
        if(busy.size > 0) InputHandler.setUnitCommandChunked(busy, UnitCommand.moveCommand);
    }

    public static void hold(IntSeq ids){
        release(ids);
        unattack(ids);
        clearAttackFocus();
        clearStances(ids);
        InputHandler.setUnitStanceChunked(ids, UnitStance.stop, false);
        InputHandler.setUnitStanceChunked(ids, UnitStance.holdPosition, true);
    }

    public static void defend(IntSeq ids){
        release(ids);
        unattack(ids);
        clearAttackFocus();
        IntSeq able = only(ids, u -> u.type.allowCommand(u, UnitCommand.defendCommand));
        if(able.size > 0) InputHandler.setUnitCommandChunked(able, UnitCommand.defendCommand);
    }

    /** Rebuild command on or off, for the units that can build. */
    public static void construct(IntSeq ids, boolean on){
        release(ids);
        unattack(ids);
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
        unattack(ids);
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
