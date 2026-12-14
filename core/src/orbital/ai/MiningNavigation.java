package orbital.ai;

import arc.math.geom.*;
import arc.util.*;
import orbital.core.*;
import orbital.gen.*;
import orbital.world.*;

import static orbital.Vars.*;

/** Gets within equipment range without sending ground units into a wall or a core. */
final class MiningNavigation{
    private @Nullable Position target;
    private @Nullable Tile approach;
    private int pathVersion;
    private final Vec2 destination = new Vec2();

    boolean steer(Unit unit, Position goal, float range, Vec2 movement){
        movement.setZero();
        if(unit.within(goal, range)) return true;

        if(unit.type.flying || unit.type.canBoost){
            movement.set(goal).sub(unit).limit(unit.speed());
            return true;
        }

        if(target != goal || pathVersion != world.tileChanges){
            target = goal;
            pathVersion = world.tileChanges;
            approach = approachTile(unit, goal, range);
        }
        if(approach == null) return false;

        var path = controlPath.getPathPosition(unit, destination.set(approach.worldx(), approach.worldy()));
        if(path.move) movement.set(path.dest).sub(unit).limit(unit.speed());
        return !path.unreachable;
    }

    private @Nullable Tile approachTile(Unit unit, Position goal, float range){
        int x = World.toTile(goal.getX()), y = World.toTile(goal.getY());
        int radius = (int)Math.ceil(range / tilesize);
        Tile best = null;
        float bestDistance = Float.POSITIVE_INFINITY;
        for(int dx = -radius; dx <= radius; dx++){
            for(int dy = -radius; dy <= radius; dy++){
                Tile tile = world.tile(x + dx, y + dy);
                if(tile == null || !tile.within(goal, range) || !unit.canPass(tile.x, tile.y)) continue;
                float distance = tile.dst2(unit);
                if(distance < bestDistance){
                    best = tile;
                    bestDistance = distance;
                }
            }
        }
        return best;
    }
}
