package orbital.net.online;

import arc.func.*;
import arc.struct.*;
import orbital.game.*;
import orbital.gen.Player;

/**
 * Assigns one Battle Royale player slot to each connected player.
 *
 * <p>The number of slots is the player count chosen before the match (1 to 8). Extra players are
 * rejected when every slot is taken. Assignment is persistent for the lifetime of the match, so
 * reconnecting with the same uuid returns the same slot.</p>
 */
public final class BattleRoyaleTeamAssigner{
    private static final ObjectSet<Team> used = new ObjectSet<>();
    private static final ObjectMap<String, Team> playerTeams = new ObjectMap<>();
    private static final Seq<String> released = new Seq<>();

    private BattleRoyaleTeamAssigner(){
    }

    /** @return a free slot, the player's existing slot, or null when every slot is taken. */
    public static Team assign(Player player){
        if(player == null || player.con == null || player.con.uuid == null) return null;
        String uuid = player.con.uuid;

        Team existing = playerTeams.get(uuid);
        if(existing != null) return existing;

        for(Team team : BattleRoyaleMode.teams()){
            if(used.contains(team)) continue;
            used.add(team);
            playerTeams.put(uuid, team);
            return team;
        }
        return null;
    }

    /**
     * Reserves a slot for a player that is not a remote connection, such as the local player of a
     * hosted match, so no joining player is put on the same team.
     */
    public static void reserve(String uuid, Team team){
        if(uuid == null || team == null) return;
        Team previous = playerTeams.put(uuid, team);
        if(previous != null && previous != team) used.remove(previous);
        used.add(team);
    }

    /** Clears all assignments for a new match. */
    public static void reset(){
        used.clear();
        playerTeams.clear();
    }

    /**
     * @return how many player slots count as filled. NetServer.isWaitingForPlayers keeps the match
     * paused while this is below the slot count, so until {@link BattleRoyaleMode#startLocked()}
     * clears (every player has loaded in and the start countdown ended) the last slot does not count.
     */
    public static int count(){
        return BattleRoyaleMode.startLocked() ? Math.min(used.size, BattleRoyaleMode.teams - 1) : used.size;
    }

    /**
     * Frees the slot of every player the predicate reports as gone. Only used before the battle
     * starts: once it is live a slot stays reserved so a reconnecting player gets the same team.
     */
    public static void releaseIf(Boolf<String> gone){
        released.clear();
        for(ObjectMap.Entry<String, Team> entry : playerTeams){
            if(gone.get(entry.key)) released.add(entry.key);
        }
        for(String uuid : released){
            used.remove(playerTeams.remove(uuid));
        }
    }

    public static Team teamOf(String uuid){
        return uuid == null ? null : playerTeams.get(uuid);
    }
}
