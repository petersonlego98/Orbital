package orbital.game;

import orbital.annotations.Annotations.*;
import orbital.gen.*;

/**
 * Network bridge for the battle royale ground loot.
 *
 * <p>The loot is authoritative data: the host owns the list of modules lying on the sector floor
 * and replicates it to every client. Clients never spawn loot, never let the AI squads collect it
 * and never remove a drop on their own - they ask the host, which answers with a new snapshot.</p>
 *
 * <p>Every method here is a remote call: the annotation processor generates the matching
 * {@code XxxCallPacket} classes and the {@link Call} wrappers that carry them.</p>
 */
public final class BattleRoyaleLootNet{
    private BattleRoyaleLootNet(){
    }

    /** Host to every client: the authoritative list of drops. */
    @Remote(targets = Loc.server)
    public static void syncLoot(String snapshot){
        BattleRoyaleLoot.applySnapshot(snapshot);
    }

    /** Client to host: the player picked a module up from the floor. */
    @Remote(targets = Loc.server)
    public static void requestPickup(int id){
        BattleRoyaleLoot.hostPickup(id);
    }

    /** Client to host: the player took a module off its hull and left it on the floor. */
    @Remote(targets = Loc.server)
    public static void requestDrop(String data){
        BattleRoyaleLoot.hostDrop(data);
    }
}
