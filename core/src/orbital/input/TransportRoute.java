package orbital.input;

import java.util.*;
import arc.math.geom.Geometry;

/** A* over tile and incoming direction. A building's footprint is a virtual final step. */
final class TransportRoute{
    interface Passable{
        boolean test(int x, int y);
    }

    static final class Step{
        final int x, y, direction, cost, estimate;
        final Step previous;

        Step(int x, int y, int direction, int cost, int distance, Step previous){
            this.x = x;
            this.y = y;
            this.direction = direction;
            this.cost = cost;
            this.estimate = cost + distance * 10;
            this.previous = previous;
        }
    }

    // Size zero means a free endpoint. Even-sized buildings extend farther to the positive side.
    static Step find(int sx, int sy, int tx, int ty, int size, Passable passable){
        int low = (Math.max(size, 1) - 1) / 2, high = size / 2;
        if(!passable.test(sx, sy) || (size == 0 && !passable.test(tx, ty))) return null;
        PriorityQueue<Step> open = new PriorityQueue<>(Comparator.comparingInt((Step s) -> s.estimate)
            .thenComparingInt(s -> -s.cost).thenComparingInt(s -> s.direction));
        Map<Integer, int[]> costs = new HashMap<>();
        open.add(new Step(sx, sy, -1, 0, 0, null));

        // Bound work on the input thread, including unreachable destinations.
        for(int budget = 32768; budget > 0 && !open.isEmpty(); budget--){
            Step p = open.remove();
            if(p.direction >= 0 && costs.get(arc.math.geom.Point2.pack(p.x, p.y))[p.direction] != p.cost) continue;
            if(p.x >= tx - low && p.x <= tx + high && p.y >= ty - low && p.y <= ty + high) return p;
            for(int d = 0; d < 4; d++){
                if(p.direction >= 0 && (p.direction + 2) % 4 == d) continue;
                int x = p.x + Geometry.d4x(d), y = p.y + Geometry.d4y(d);
                if(x == sx && y == sy) continue;
                int distance = Math.max(0, Math.max(tx - low - x, x - tx - high))
                    + Math.max(0, Math.max(ty - low - y, y - ty - high));
                int key = arc.math.geom.Point2.pack(x, y);
                int[] best = costs.get(key);
                if(best == null){
                    boolean allowed = (size > 0 && distance == 0) || passable.test(x, y);
                    costs.put(key, best = new int[allowed ? 4 : 0]);
                }
                int cost = p.cost + 10 + (p.direction >= 0 && p.direction != d ? 2 : 0);
                if(best.length == 0 || (best[d] != 0 && best[d] <= cost)) continue;
                best[d] = cost;
                open.add(new Step(x, y, d, cost, distance, p));
            }
        }
        return null;
    }
}
