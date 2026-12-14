package orbital.ui;

import arc.Core;
import orbital.content.Blocks;
import orbital.game.BuildingLevels;
import orbital.game.Team;
import orbital.gen.Groups;

/** Per-HUD cache of the best completed micro-processor level on the current team. */
public final class FriendCapacity{
    private Team cachedTeam;
    private long checkedAt;
    private int highest;

    public int level(Team team){
        long now = System.nanoTime();
        if(team != cachedTeam || now - checkedAt >= 500_000_000L){
            highest = highestLevel(team);
            cachedTeam = team;
            checkedAt = now;
        }
        return highest;
    }

    public static int highestLevel(Team team){
        int best = 0;
        for(var build : Groups.build){
            if(build.team != team || build.block != Blocks.microProcessor || !build.isValid()) continue;
            best = Math.max(best, build.level);
            if(best >= BuildingLevels.maxLevel) break;
        }
        return best;
    }

    public String hint(Team team, int count){
        if(count >= Friends.maxFriends) return Core.bundle.format("friends.slots.max", Friends.maxFriends);
        //A destroyed processor can leave the player with more friends than the current limit.
        return Core.bundle.format(level(team) == 0 ? "friends.slots.build" : "friends.slots.hint", count / 2 + 1);
    }
}
