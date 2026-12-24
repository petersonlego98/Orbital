package orbital.game.space;

import arc.math.*;
import arc.math.geom.*;
import orbital.game.space.SpaceBattle.*;

/** World-space joints shared by rendering, targeting and collision detection. */
public final class Arachnus{
    public static final int count = 8;
    public static final float charge = 39f/60f, duration = 160f/60f, cycle = charge + duration + 155f/60f;
    public final int scale, index;
    public final float size, hull, legHealth;
    public final Leg[] legs = new Leg[count];
    public final Vec3[] mounts = {new Vec3(), new Vec3(), new Vec3(), new Vec3()};
    public final Vec3 aim = new Vec3();
    public float phase = -1f;
    public int pair;
    final float[] cooldown = {2f, 2.1f, 4f, 3f};
    private final Vec3 scratch = new Vec3();

    public static final class Leg{
        public final Vec3 hip = new Vec3(), knee = new Vec3(), foot = new Vec3();
        public float health;

        public boolean alive(){
            return health > 0;
        }
    }

    public static int copies(int wave){
        int tier = wave / SpaceBattle.bossInterval;
        return tier < 2 ? 0 : tier;
    }

    public static int multiplier(int wave, int index){
        return index == 0 ? 5 + Math.max(0, wave / SpaceBattle.bossInterval - 2) : wave / SpaceBattle.bossInterval;
    }

    public Arachnus(int scale, int index){
        this.scale = scale;
        this.index = index;
        size = Kind.oct.size * scale;
        hull = 540f * scale;
        legHealth = 40f * scale;
        for(int i = 0; i < count; i++){
            legs[i] = new Leg();
            legs[i].health = legHealth;
        }
    }

    public int remaining(){
        int n = 0;
        for(Leg leg : legs) if(leg.alive()) n++;
        return n;
    }

    public boolean active(int i){
        return legs[i].alive() && i % 4 == pair && phase >= 0 && phase < charge + duration;
    }

    public void pose(Ship ship){
        float elapsed = ship.age - 2f - index * 0.37f;
        phase = elapsed < 0 ? -1 : elapsed % cycle;
        pair = (int)(Math.max(0, elapsed) / cycle) % 4;
        for(int i = 0; i < count; i++){
            Leg l = legs[i];
            float seed = i * 73.19f + index * 19f;
            float angle = ship.yaw + 22.5f + i * 45f;
            // Share the same random waypoints with clients without sending joint matrices.
            float clock = ship.age * 0.95f + i * 0.37f;
            int step = (int)clock;
            float t = clock - step;
            long key = 7919L * (i + 1) + index * 65537L + step;
            float sway = Mathf.lerp(Mathf.randomSeed(key, -15f, 15f), Mathf.randomSeed(key + 1, -15f, 15f), t*t*(3f - 2f));
            point(l.hip, ship, angle, 0.245f, -0.052f);
            point(l.knee, ship, angle + sway * 0.5f, 0.54f, -0.19f + Mathf.sin(ship.age + seed) * 0.055f);
            point(l.foot, ship, angle + sway, 0.70f + Mathf.sin(2f * ship.age + seed) * 0.04f,
                -0.34f + Mathf.sin(ship.age * 1.3f + seed) * 0.09f);
        }
        for(int i = 0; i < 4; i++){
            point(mounts[i], ship, ship.yaw + (i == 0 ? 90 : i == 1 ? -90 : i == 2 ? 180 : 0),
                i < 2 ? 0.34f : 0.29f, i == 3 ? 0.067f : 0.082f);
        }
    }

    private void point(Vec3 out, Ship ship, float angle, float reach, float height){
        SpaceBattle.turn(out.set(0, height * size, -reach * size), angle).add(ship.pos);
    }

    public int nearest(Vec3 from){
        int result = -1;
        float best = Float.MAX_VALUE;
        for(int i = 0; i < count; i++){
            float d = legs[i].foot.dst2(from);
            if(legs[i].alive() && d < best){
                best = d;
                result = i;
            }
        }
        return result;
    }

    public int hit(Vec3 p, float radius){
        for(int i = 0; i < count; i++){
            Leg l = legs[i];
            if(l.alive() && (touches(l.hip, l.knee, p, radius + size * 0.043f) ||
                touches(l.knee, l.foot, p, radius + size * 0.055f))) return i;
        }
        return -1;
    }

    boolean touches(Vec3 a, Vec3 b, Vec3 p, float radius){
        scratch.set(b).sub(a);
        float t = ((p.x-a.x)*scratch.x + (p.y-a.y)*scratch.y + (p.z-a.z)*scratch.z) / Math.max(0.0001f, scratch.len2());
        return scratch.scl(Mathf.clamp(t)).add(a).dst2(p) <= radius * radius;
    }
}
