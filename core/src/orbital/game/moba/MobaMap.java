package orbital.game.moba;

import java.util.ArrayList;
import java.util.List;

/**
 * Layout of the 5v5 MOBA map: two bases at opposite corners, three lanes (top, mid, bottom), a
 * neutral jungle between them and the structures placed along each lane (outer, middle and inner
 * tower, inhibitor, and the Núcleo at the base). Coordinates are in tiles; multiply by
 * {@link #tileSize} for world units.
 *
 * <p>The layout is symmetric under a 180 degree rotation about the centre: tile (x, y) mirrors to
 * (size-1-x, size-1-y) and every lane, base, structure slot and jungle camp has a mirrored twin.
 * Team 0 (azul) owns the bottom-left base, team 1 (vermelho) the top-right one.</p>
 */
public final class MobaMap{
    /** Doubled from 144 so the literal 2D attack ranges (tower T3: 62.5 tiles) fit the lanes. */
    public static final int size = 288;
    public static final float tileSize = 8f;
    public static final int laneCount = 3;
    public static final String[] laneNames = {"top", "mid", "bottom"};

    /** Base centre of team 0; team 1's is the point reflection of this one. */
    public static final float baseX = 14f, baseY = 14f;
    public static final float baseRadius = 11.5f;
    public static final float fountainRadius = 7.5f;
    public static final float laneHalfWidth = 4.2f;
    public static final float campRadius = 4.2f;

    /** Fraction of the lane (measured from the blue base) of each structure slot, own side. */
    public static final float inhibitorFraction = 0.10f;
    public static final float[] towerFractions = {0.42f, 0.30f, 0.18f}; // torre 1 (externa), 2, 3 (interna)

    public enum Tile{
        lane, jungle, wall, base
    }

    public static final class Lane{
        public final int index;
        public final String name;
        public final float[][] points;
        private final float[] cumulative;
        public final float length;

        Lane(int index, float[][] points){
            this.index = index;
            this.name = laneNames[index];
            this.points = points;
            cumulative = new float[points.length];
            float total = 0f;
            for(int i = 1; i < points.length; i++){
                total += (float)Math.hypot(points[i][0] - points[i - 1][0], points[i][1] - points[i - 1][1]);
                cumulative[i] = total;
            }
            length = total;
        }

        /** Point at distance {@code s} from the blue base, clamped to the lane. */
        public float[] at(float s){
            float d = Math.max(0f, Math.min(length, s));
            for(int i = 1; i < points.length; i++){
                if(d <= cumulative[i] || i == points.length - 1){
                    float span = cumulative[i] - cumulative[i - 1];
                    float t = span <= 1e-5f ? 0f : (d - cumulative[i - 1]) / span;
                    t = Math.max(0f, Math.min(1f, t));
                    return new float[]{
                        points[i - 1][0] + (points[i][0] - points[i - 1][0]) * t,
                        points[i - 1][1] + (points[i][1] - points[i - 1][1]) * t
                    };
                }
            }
            return new float[]{points[0][0], points[0][1]};
        }

        /** Unit tangent at {@code s}, pointing from the blue base towards the red base. */
        public float[] tangent(float s){
            float d = Math.max(0f, Math.min(length, s));
            for(int i = 1; i < points.length; i++){
                if(d <= cumulative[i] || i == points.length - 1){
                    float dx = points[i][0] - points[i - 1][0], dy = points[i][1] - points[i - 1][1];
                    float len = (float)Math.hypot(dx, dy);
                    return len <= 1e-5f ? new float[]{1f, 0f} : new float[]{dx / len, dy / len};
                }
            }
            return new float[]{1f, 0f};
        }

        /** Distance from a point to the lane polyline. */
        public float distanceTo(float x, float y){
            float best = Float.MAX_VALUE;
            for(int i = 1; i < points.length; i++){
                best = Math.min(best, segmentDistance(x, y, points[i - 1][0], points[i - 1][1], points[i][0], points[i][1]));
            }
            return best;
        }

        /** Signed lateral offset of a point from the lane, same sign convention as {@link MobaMap#walkerPos}. */
        public float lateralOf(float x, float y){
            float bestD = Float.MAX_VALUE, bestLat = 0f;
            for(int i = 1; i < points.length; i++){
                float ax = points[i - 1][0], ay = points[i - 1][1];
                float dx = points[i][0] - ax, dy = points[i][1] - ay;
                float len2 = dx * dx + dy * dy;
                float t = len2 <= 1e-8f ? 0f : ((x - ax) * dx + (y - ay) * dy) / len2;
                t = Math.max(0f, Math.min(1f, t));
                float px = ax + dx * t, py = ay + dy * t;
                float d = (float)Math.hypot(x - px, y - py);
                if(d < bestD){
                    bestD = d;
                    float len = (float)Math.sqrt(len2);
                    if(len > 1e-5f) bestLat = (-(x - px) * dy + (y - py) * dx) / len;
                }
            }
            return bestLat;
        }
    }

    /** A structure slot on the map. {@code s} is measured from the blue base along the lane. */
    public static final class Slot{
        public final int team, lane, tier;
        /** "tower", "inhibitor" or "core". */
        public final String kind;
        public final float s, x, y;

        Slot(int team, int lane, String kind, int tier, float s, float x, float y){
            this.team = team;
            this.lane = lane;
            this.kind = kind;
            this.tier = tier;
            this.s = s;
            this.x = x;
            this.y = y;
        }
    }

    public static final class CampSpot{
        public final float x, y;
        public final boolean big;
        /** Camps nearest to the blue base come first. */
        public final int index;

        CampSpot(int index, float x, float y, boolean big){
            this.index = index;
            this.x = x;
            this.y = y;
            this.big = big;
        }
    }

    /** A pit of a T5 jungle monster: three point-symmetric pairs in the jungle, off the lanes. */
    public static final class MonsterSpot{
        public final float x, y;
        public final int index;

        MonsterSpot(int index, float x, float y){
            this.index = index;
            this.x = x;
            this.y = y;
        }
    }

    private static MobaMap instance;

    public final Tile[][] tiles = new Tile[size][size];
    public final Lane[] lanes = new Lane[laneCount];
    public final List<Slot> slots = new ArrayList<>();
    public final List<CampSpot> camps = new ArrayList<>();
    public final List<MonsterSpot> monsters = new ArrayList<>();
    private final float[][] wallBlobs = {{108f, 192f, 3.8f}, {76f, 116f, 3.4f}};

    private MobaMap(){
        //lanes: all three start at the blue core and end at the red core
        float far = size - baseX;
        lanes[0] = new Lane(0, new float[][]{{baseX, baseY}, {baseX, far}, {far, far}});
        lanes[1] = new Lane(1, new float[][]{{baseX, baseY}, {far, far}});
        lanes[2] = new Lane(2, new float[][]{{baseX, baseY}, {far, baseY}, {far, far}});

        //structure slots: mirror every blue slot around the map centre
        for(int team = 0; team < 2; team++){
            for(int lane = 0; lane < laneCount; lane++){
                Lane l = lanes[lane];
                addSlot(team, lane, "inhibitor", 0, l, laneFraction(l, inhibitorFraction));
                for(int i = 0; i < towerFractions.length; i++){
                    addSlot(team, lane, "tower", i + 1, l, laneFraction(l, towerFractions[i]));
                }
            }
            float[] core = corePos(team);
            slots.add(new Slot(team, -1, "core", 0, team == 0 ? 0f : lanes[1].length, core[0], core[1]));
        }

        //jungle camps: two per half, point-symmetric
        camps.add(new CampSpot(0, 80f, 148f, true));
        camps.add(new CampSpot(1, 148f, 80f, false));
        camps.add(new CampSpot(2, size - 80f, size - 148f, true));
        camps.add(new CampSpot(3, size - 148f, size - 80f, false));

        //T5 monster pits: three mirrored pairs in the jungle, kept off the lanes so the rigid
        //collision does not wall off a lane
        monsters.add(new MonsterSpot(0, 84f, 192f));
        monsters.add(new MonsterSpot(1, 120f, 68f));
        monsters.add(new MonsterSpot(2, size - 84f, size - 192f));
        monsters.add(new MonsterSpot(3, size - 120f, size - 68f));
        monsters.add(new MonsterSpot(4, 124f, 168f));
        monsters.add(new MonsterSpot(5, size - 124f, size - 168f));

        buildTiles();
    }

    private static float laneFraction(Lane lane, float fraction){
        return lane.length * fraction;
    }

    private void addSlot(int team, int lane, String kind, int tier, Lane l, float s){
        float along = team == 0 ? s : l.length - s;
        float[] p = l.at(along);
        slots.add(new Slot(team, lane, kind, tier, along, p[0], p[1]));
    }

    public static synchronized MobaMap standard(){
        if(instance == null) instance = new MobaMap();
        return instance;
    }

    public Lane lane(int index){
        return lanes[index];
    }

    public static float[] corePos(int team){
        return team == 0 ? new float[]{baseX, baseY} : new float[]{size - baseX, size - baseY};
    }

    /** Respawn and heal zone behind the core. */
    public static float[] fountainPos(int team){
        return team == 0 ? new float[]{7.0f, 7.0f} : new float[]{size - 7.0f, size - 7.0f};
    }

    /**
     * Spawn point of one champion inside its fountain. The five points are far enough apart for
     * the rigid collision (champion radius 1.2 tiles) and stay clear of the core and the map border.
     */
    public static float[] fountainSlot(int team, int slot){
        float[][] spots = {
            {4.2f, 4.2f}, {4.2f, 7.2f}, {4.2f, 10.2f}, {7.2f, 4.2f}, {10.2f, 4.2f}
        };
        float[] s = spots[Math.floorMod(slot, spots.length)];
        return team == 0 ? new float[]{s[0], s[1]} : new float[]{size - s[0], size - s[1]};
    }

    public List<Slot> slotsOf(int team){
        List<Slot> out = new ArrayList<>();
        for(Slot s : slots) if(s.team == team) out.add(s);
        return out;
    }

    /** Unit normal of a lane segment, on the +lateral side (left of the blue direction). */
    private static float[] laneNormal(Lane l, int segment){
        float dx = l.points[segment + 1][0] - l.points[segment][0];
        float dy = l.points[segment + 1][1] - l.points[segment][1];
        float len = (float)Math.hypot(dx, dy);
        if(len <= 1e-5f) return new float[]{0f, 1f};
        return new float[]{-dy / len, dx / len};
    }

    /** Half-width (tiles) of the corner window where the lateral normal turns smoothly instead of jumping. */
    public static final float cornerBlend = 3f;

    /**
     * Position of the lane walker at progress {@code p} with a lateral offset (tiles, + is left of the blue direction).
     * The lateral line is perpendicular to the lane and, around a corner, its normal turns smoothly from
     * the incoming segment to the outgoing one, so the walker rounds the bend and never jumps across it.
     */
    public float[] walkerPos(int lane, float p, float lateral){
        Lane l = lanes[lane];
        float d = Math.max(0f, Math.min(l.length, p));
        float[] at = l.at(d);
        float[] t = l.tangent(d);
        float nx = -t[1], ny = t[0];
        for(int i = 1; i < l.points.length - 1; i++){
            float u = (d - (l.cumulative[i] - cornerBlend)) / (2f * cornerBlend);
            if(u <= 0f || u >= 1f) continue;
            float[] a = laneNormal(l, i - 1), b = laneNormal(l, i);
            float a0 = (float)Math.atan2(a[1], a[0]);
            float turn = (float)Math.atan2(a[0] * b[1] - a[1] * b[0], a[0] * b[0] + a[1] * b[1]);
            float ang = a0 + turn * (u * u * (3f - 2f * u));
            nx = (float)Math.cos(ang);
            ny = (float)Math.sin(ang);
        }
        return new float[]{at[0] + nx * lateral, at[1] + ny * lateral};
    }

    private void buildTiles(){
        for(int x = 0; x < size; x++){
            for(int y = 0; y < size; y++){
                float cx = x + 0.5f, cy = y + 0.5f;
                Tile tile = Tile.wall;
                boolean inside = cx >= 3.5f && cy >= 3.5f && cx <= size - 3.5f && cy <= size - 3.5f;
                if(inside){
                    tile = Tile.jungle;
                    for(Lane l : lanes){
                        if(l.distanceTo(cx, cy) <= laneHalfWidth){
                            tile = Tile.lane;
                            break;
                        }
                    }
                    for(int team = 0; team < 2; team++){
                        float[] c = corePos(team);
                        if(Math.hypot(cx - c[0], cy - c[1]) <= baseRadius) tile = Tile.base;
                    }
                    if(tile == Tile.jungle){
                        for(int team = 0; team < 2; team++){
                            float[] blob = wallBlob(team, 0);
                            if(Math.hypot(cx - blob[0], cy - blob[1]) <= blob[2]) tile = Tile.wall;
                            blob = wallBlob(team, 1);
                            if(Math.hypot(cx - blob[0], cy - blob[1]) <= blob[2]) tile = Tile.wall;
                        }
                    }
                }
                tiles[x][y] = tile;
            }
        }
    }

    private float[] wallBlob(int team, int index){
        float[] b = wallBlobs[index];
        return team == 0 ? b : new float[]{size - b[0], size - b[1], b[2]};
    }

    public Tile tileAt(int x, int y){
        if(x < 0 || y < 0 || x >= size || y >= size) return Tile.wall;
        return tiles[x][y];
    }

    /** True when every tile, slot and camp has an identical twin under the 180 degree rotation. */
    public boolean isSymmetric(){
        for(int x = 0; x < size; x++){
            for(int y = 0; y < size; y++){
                if(tiles[x][y] != tiles[size - 1 - x][size - 1 - y]) return false;
            }
        }
        //the point reflection swaps the top and bottom lanes and keeps the mid lane on itself
        for(int lane = 0; lane < laneCount; lane++){
            Lane l = lanes[lane], twin = lanes[2 - lane];
            for(float s = 0f; s <= l.length; s += 0.5f){
                float[] a = l.at(s), b = twin.at(twin.length - s);
                if(Math.abs(a[0] + b[0] - size) > 1e-3f || Math.abs(a[1] + b[1] - size) > 1e-3f) return false;
            }
        }
        for(Slot s : slots){
            int expectLane = s.lane < 0 ? -1 : 2 - s.lane;
            Slot twin = null;
            for(Slot o : slots){
                if(o != s && o.team == 1 - s.team && o.lane == expectLane && o.kind.equals(s.kind) && o.tier == s.tier
                    && Math.abs(o.x - (size - s.x)) <= 1e-3f && Math.abs(o.y - (size - s.y)) <= 1e-3f){
                    twin = o;
                    break;
                }
            }
            if(twin == null) return false;
        }
        for(CampSpot c : camps){
            boolean found = false;
            for(CampSpot o : camps){
                if(Math.abs(o.x - (size - c.x)) < 1e-3f && Math.abs(o.y - (size - c.y)) < 1e-3f && o.big == c.big) found = true;
            }
            if(!found) return false;
        }
        for(MonsterSpot m : monsters){
            boolean found = false;
            for(MonsterSpot o : monsters){
                if(Math.abs(o.x - (size - m.x)) < 1e-3f && Math.abs(o.y - (size - m.y)) < 1e-3f) found = true;
            }
            if(!found) return false;
        }
        return true;
    }

    public int countTiles(Tile tile){
        int n = 0;
        for(int x = 0; x < size; x++){
            for(int y = 0; y < size; y++) if(tiles[x][y] == tile) n++;
        }
        return n;
    }

    private static float segmentDistance(float px, float py, float ax, float ay, float bx, float by){
        float dx = bx - ax, dy = by - ay;
        float len2 = dx * dx + dy * dy;
        float t = len2 <= 1e-9f ? 0f : ((px - ax) * dx + (py - ay) * dy) / len2;
        t = Math.max(0f, Math.min(1f, t));
        float qx = ax + dx * t, qy = ay + dy * t;
        return (float)Math.hypot(px - qx, py - qy);
    }
}
