import arc.math.*;
import arc.math.geom.*;
import arc.struct.Seq;
import orbital.content.UnitTypes;
import orbital.entities.EntityCollisions;
import orbital.entities.bullet.*;
import orbital.game.Team;
import orbital.gen.*;
import orbital.type.UnitType;
import org.junit.jupiter.api.*;

import java.util.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Bullet collision must report the same hits, in the same order, as the tree query it replaced. */
class BulletCollisionTest{
    private static final List<String> hits = new ArrayList<>();

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @AfterEach
    void cleanup(){
        Groups.bullet.clear();
        Groups.unit.clear();
        state.teams.updateTeamStats();
    }

    private static class Recorder extends BasicBulletType{
        Recorder(){
            super(2f, 15f);
            hitSize = 6f;
            lifetime = 100f;
        }

        @Override
        public void hitEntity(Bullet b, Hitboxc other, float health){
            hits.add(b.x + "," + b.y + ">" + other.x() + "," + other.y() + "@" + health);
            super.hitEntity(b, other, health);
        }
    }

    private static BulletType[] types(){
        BulletType plain = new Recorder(), pierce = new Recorder(), air = new Recorder(), none = new Recorder(), sticky = new Recorder();
        pierce.pierce = true;
        air.collidesGround = false;
        none.collides = false;
        sticky.sticky = true;
        return new BulletType[]{plain, pierce, air, none, sticky};
    }

    /** The previous implementation, including that a check replaces the area used for later candidates. */
    private static class Reference{
        final Rect r1 = new Rect(), r2 = new Rect();
        final Vec2 out = new Vec2();
        final Seq<Hitboxc> found = new Seq<>(Hitboxc.class);

        @SuppressWarnings({"unchecked", "rawtypes"})
        void update(Hitboxc solid){
            solid.hitbox(r1);
            r1.x += solid.lastX() - solid.getX();
            r1.y += solid.lastY() - solid.getY();
            solid.hitbox(r2);
            r2.merge(r1);
            found.clear();
            solid.getCollisions(tree -> ((QuadTree)tree).intersect(r2, found));
            for(int i = 0; i < found.size; i++){
                Hitboxc other = found.get(i);
                other.hitbox(r1);
                if(r2.overlaps(r1)){
                    check(solid, other);
                    if(!solid.isAdded()) return;
                }
            }
        }

        void check(Hitboxc a, Hitboxc b){
            a.hitbox(r1);
            b.hitbox(r2);
            r1.x += a.lastX() - a.getX();
            r1.y += a.lastY() - a.getY();
            r2.x += b.lastX() - b.getX();
            r2.y += b.lastY() - b.getY();
            if(a != b && a.collides(b) && b.collides(a)){
                out.set(a.getX(), a.getY());
                if(r1.overlaps(r2) || EntityCollisions.collide(r1.x, r1.y, r1.width, r1.height, a.getX() - a.lastX(), a.getY() - a.lastY(),
                    r2.x, r2.y, r2.width, r2.height, b.getX() - b.lastX(), b.getY() - b.lastY(), out)){
                    a.collision(b, out.x, out.y);
                    b.collision(a, out.x, out.y);
                }
            }
        }
    }

    private static List<String> run(int seed, BulletType[] types, boolean reference){
        world.resize(96, 96);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
        Groups.bullet.clear();
        Groups.unit.clear();
        hits.clear();

        Rand rand = new Rand(seed);
        UnitType[] units = {UnitTypes.flare, UnitTypes.dagger, UnitTypes.quad, UnitTypes.corvus};
        Team[] teams = {Team.sharded, Team.crux, Team.malis};
        for(int i = 0; i < 700; i++){
            units[rand.random(units.length - 1)].spawn(teams[rand.random(2)], rand.random(700f), rand.random(700f));
        }
        state.teams.updateTeamStats();
        for(Unit unit : Groups.unit){
            unit.x += rand.range(6f);
            unit.y += rand.range(6f);
        }
        for(int i = 0; i < 2500; i++){
            Bullet b = types[rand.random(types.length - 1)].create(null, teams[rand.random(2)], rand.random(700f), rand.random(700f), 0f);
            b.lastX = b.x;
            b.lastY = b.y;
            b.x += rand.range(40f);
            b.y += rand.range(40f);
        }
        Mathf.rand.setSeed(seed);
        //the second pass meets bullets that already stuck or pierced
        Reference old = new Reference();
        for(int pass = 0; pass < 2; pass++){
            if(reference){
                Groups.bullet.each(old::update);
            }else{
                Groups.bullet.collide();
            }
        }
        List<String> result = new ArrayList<>(hits);
        for(Bullet b : Groups.bullet) result.add("bullet " + b.x + "," + b.y + "," + (b.stickyTarget != null));
        for(Unit u : Groups.unit) result.add("unit " + u.x + "," + u.y + "," + u.health);
        return result;
    }

    @Test
    void sameHitsInTheSameOrder(){
        BulletType[] types = types();
        for(int seed = 1; seed <= 12; seed++){
            List<String> expected = run(seed, types, true);
            assertTrue(hits.size() > 200, "the scenario must hit units: " + hits.size());
            assertEquals(expected, run(seed, types, false), "seed " + seed);
        }
    }
}
