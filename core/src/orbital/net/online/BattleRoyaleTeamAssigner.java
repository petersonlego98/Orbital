package orbital.net.online;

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

    /** Clears all assignments for a new match. */
    public static void reset(){
        used.clear();
        playerTeams.clear();
    }

    /** @return how many player slots are occupied. */
    public static int count(){
        return used.size;
    }

    public static Team teamOf(String uuid){
        return uuid == null ? null : playerTeams.get(uuid);
    }
}
