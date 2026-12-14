package orbital.game;

import orbital.annotations.Annotations.*;
import orbital.gen.*;
import orbital.world.*;

/**
 * Network bridge for the battle royale ground loot.
 *
 * <p>The loot is authoritative data: the host owns the list of modules lying on the sector floor
 * and replicates it to every client. Clients never spawn loot, never let the AI squads collect it
 * and never remove a drop on their own - they ask the host, which validates the request and
 * broadcasts the result to every client.</p>
 *
 * <p>Every method here is a remote call: the annotation processor generates the matching
 * {@code XxxCallPacket} classes and the {@link Call} wrappers that carry them. {@code targets}
 * is where the call may be sent from: the default is host to clients, {@code Loc.client} is
 * client to host (the first parameter is then the sending player, filled in by the host).</p>
 */
public final class BattleRoyaleLootNet{
    private BattleRoyaleLootNet(){
    }

    /** Host to every client (or to one joining player): the authoritative list of drops. */
    @Remote(variants = Variant.both)
    public static void syncLoot(String snapshot){
        BattleRoyaleLoot.applySnapshot(snapshot);
    }

    /**
     * Host to every client (or to one joining player): the slot to team order of this match and
     * the start lock. The match is locked while {@code missing > 0} or {@code countdown > 0}.
     *
     * @param players   player count of the match (slots in use)
     * @param order     team id of every slot, index 0 being the host's
     * @param missing   players still to join before the countdown starts
     * @param countdown whole seconds left before the battle starts
     */
    @Remote(variants = Variant.both)
    public static void battleRoyaleState(int players, byte[] order, int missing, int countdown){
        BattleRoyaleMode.applyState(players, order, missing, countdown);
    }

    /** Client to host: the player wants to install a module lying on the floor. */
    @Remote(targets = Loc.client)
    public static void requestPickup(Player player, int id){
        BattleRoyaleLoot.hostPickup(player, id);
    }

    /**
     * Client to host: the player wants to take a module off its hull and leave it on the floor.
     *
     * @param definition index of a native weapon module definition, or -1 for a block module
     */
    @Remote(targets = Loc.client)
    public static void requestDrop(Player player, Block block, int definition){
        BattleRoyaleLoot.hostDrop(player, block, definition);
    }

    /** Host to one client: its {@link #requestPickup} was refused. */
    @Remote(variants = Variant.one)
    public static void lootRefused(int id){
        BattleRoyaleLoot.applyRefused(id);
    }

    /** Host to every client: a drop was installed on a unit (a player's or an AI squad's). */
    @Remote
    public static void lootPicked(int id, Unit unit, Block block, int definition){
        BattleRoyaleLoot.applyPicked(id, unit, block, definition);
    }

    /**
     * Host to every client (or to one client that asked): everything mounted on one hull, in the
     * host's order and slots (see {@link BattleRoyaleLoot#loadout}). A client whose copy diverged
     * rebuilds it from this.
     */
    @Remote(variants = Variant.both)
    public static void syncLoadout(Unit unit, String loadout){
        BattleRoyaleLoot.applyLoadout(unit, loadout);
    }

    /** Client to host: this client's copy of some loadout diverged; send every hull's again. */
    @Remote(targets = Loc.client)
    public static void requestLoadouts(Player player){
        BattleRoyaleLoot.hostLoadouts(player);
    }

    /**
     * Client to host: the pilot's own module switches - which modules are off, which aim by
     * themselves and which tiers of each combined module fire (see
     * {@link BattleRoyaleLoot#pilotState}). The host deals the damage, so it applies them to its
     * copy of the player's hull.
     */
    @Remote(targets = Loc.client)
    public static void modulePilotState(Player player, String state){
        BattleRoyaleLoot.hostPilotState(player, state);
    }

    /** Host to every client: a unit took a module off its hull and it now lies on the floor. */
    @Remote
    public static void lootDropped(int id, Unit unit, Block block, int definition, float x, float y){
        BattleRoyaleLoot.applyDropped(id, unit, block, definition, x, y);
    }
}
