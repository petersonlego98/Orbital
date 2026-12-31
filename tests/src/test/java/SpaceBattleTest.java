import arc.math.*;
import arc.math.geom.*;
import orbital.game.space.*;
import orbital.game.space.SpaceBattle.*;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/** Rules of the 3D battlefield behind the portal. The simulation needs no graphics. */
public class SpaceBattleTest{
    private static final float frame = 1f / 60f;

    @Test
    void manualShotsFollowSightWithoutLock(){
        SpaceBattle battle = new SpaceBattle(1);
        battle.sight.set(battle.player.pos).add(0f, 0f, -35f);
        battle.firing = true;
        for(int i = 0; i < 60; i++) battle.update(frame);
        assertTrue(battle.shots.contains(s -> !s.enemy && s.vel.z < 0f));
        assertNull(battle.focus);
    }

    @Test
    void headingLooksAlongTheGivenDirection(){
        for(int angle = 0; angle < 360; angle += 15){
            //the same rotation that draws the models
            Vec3 forward = Mat3D.rot(new Vec3(0f, 0f, -1f), new Mat3D().setToRotation(Vec3.Y, angle));
            assertEquals(0f, forward.dst(SpaceBattle.turn(new Vec3(0f, 0f, -1f), angle)), 0.01f, "turn by " + angle);
            assertEquals(0f, Angles.angleDist(angle, SpaceBattle.heading(forward.x, forward.z)), 1f, "heading of " + angle);
        }
    }

    @Test
    void firstWaveMixesBothFighterModels(){
        SpaceBattle battle = new SpaceBattle(1);
        for(int i = 0; i < 240 && battle.enemies.isEmpty(); i++) battle.update(frame);
        assertTrue(battle.enemies.contains(e -> e.kind == Kind.drone && e.zenith));
        assertTrue(battle.enemies.contains(e -> e.kind == Kind.drone && !e.zenith));
    }

    @Test
    void idlePlayerEventuallyLoses(){
        SpaceBattle battle = new SpaceBattle(1);
        //out of reach of the repairing artifact, without moving
        run(battle, 600f, () -> {});
        assertEquals(State.lost, battle.state, "standing still must not win the battle");
    }

    @Test
    void activePlayersCanReachArachnus(){
        int reached = 0;
        for(int seed = 1; seed <= 10; seed++){
            SpaceBattle battle = new SpaceBattle(seed);
            for(int i = 0; i < 36000 && battle.wave < 6 && battle.state == State.fighting; i++){
                fly(battle);
                battle.update(frame);
            }
            assertNotEquals(State.won, battle.state);
            if(battle.wave == 6) reached++;
        }
        assertTrue(reached >= 3, "only " + reached + " reached the first boss");
    }

    @Test
    void shipsNeverLeaveTheArenaOrEnterAsteroids(){
        SpaceBattle battle = new SpaceBattle(7);
        for(int i = 0; i < 60 * 40; i++){
            battle.input.set(Mathf.sinDeg(i * 0.7f), Mathf.cosDeg(i * 0.3f), Mathf.cosDeg(i * 0.5f));
            battle.boost = true;
            battle.update(frame);
            Vec3 pos = battle.player.pos;
            assertTrue(Mathf.len(pos.x, pos.z) < SpaceBattle.arenaRadius + 8f, "left the arena at " + pos);
            for(Rock rock : battle.rocks){
                assertTrue(pos.dst(rock.pos) > rock.radius, "inside an asteroid");
            }
        }
    }

    @Test
    void asteroidsStopShotsAndSight(){
        SpaceBattle battle = new SpaceBattle(3);
        assertTrue(battle.rocks.size >= 8, "belt too thin: " + battle.rocks.size);
        Rock rock = battle.rocks.first();
        Vec3 side = new Vec3(0f, rock.radius + 4f, 0f);
        Vec3 above = new Vec3(rock.pos).add(side), below = new Vec3(rock.pos).sub(side);
        assertTrue(battle.blocked(above, below));
        assertFalse(battle.blocked(above, new Vec3(above).add(0f, 5f, 0f)));

        Shot shot = new Shot();
        shot.pos.set(above);
        shot.vel.set(0f, -30f, 0f);
        shot.life = 5f;
        shot.size = 0.3f;
        battle.shots.add(shot);
        run(battle, 1f, () -> {});
        assertFalse(battle.shots.contains(shot), "the shot crossed the asteroid");
    }

    @Test
    void boostBurnsPropellantAndIceRefills(){
        SpaceBattle battle = new SpaceBattle(5);
        battle.boost = true;
        battle.input.set(1f, 0f, 0f);
        for(int i = 0; i < 60; i++) battle.update(frame);
        float left = battle.fuel;
        assertTrue(left < SpaceBattle.maxFuel - 15f, "boosting was free: " + left);

        battle.boost = false;
        battle.input.setZero();
        battle.player.vel.setZero();
        battle.player.pos.set(SpaceBattle.iceX, 0f, SpaceBattle.iceZ + SpaceBattle.iceRange - 1f);
        assertTrue(battle.nearIce());
        for(int i = 0; i < 30; i++) battle.update(frame);
        assertTrue(battle.fuel > left + 10f, "the ice did not refuel");
    }

    @Test
    void wavesFollowThePlayerAcrossExpandedArena(){
        SpaceBattle battle = new SpaceBattle(4);
        battle.player.pos.set(SpaceBattle.arenaRadius - 20f, SpaceBattle.ceiling * 0.4f, 0f);
        for(int i = 0; i < 60 * 4 && battle.enemies.isEmpty(); i++) battle.update(frame);
        assertFalse(battle.enemies.isEmpty(), "wave never arrived far from the portal");
        for(Ship enemy : battle.enemies){
            assertTrue(enemy.pos.dst(battle.player.pos) < 140f, "enemy spawned far from the player: " + enemy.pos.dst(battle.player.pos));
            assertTrue(Mathf.len(enemy.pos.x, enemy.pos.z) <= SpaceBattle.arenaRadius + 0.1f, "enemy spawned outside the arena");
            assertTrue(Math.abs(enemy.pos.y) <= SpaceBattle.ceiling + 0.1f, "enemy spawned above the ceiling");
        }
    }

    @Test
    void celestialBodiesPushShipsOut(){
        SpaceBattle battle = new SpaceBattle(9);
        Body body = new Body();
        body.pos.set(80f, 10f, 0f);
        body.radius = 12f;
        battle.bodies.add(body);
        battle.player.pos.set(84f, 10f, 0f);
        battle.player.vel.setZero();
        battle.update(frame);
        float distance = battle.player.pos.dst(body.pos);
        assertTrue(distance >= body.radius + battle.player.kind.radius() - 0.1f, "ship stayed inside celestial body: " + distance);
    }

    @Test
    void stormsAreAnnouncedAndEnd(){
        SpaceBattle battle = new SpaceBattle(5);
        boolean warned = false, stormed = false, cleared = false;
        for(float t = 0f; t < SpaceBattle.stormPeriod + 2f; t += frame){
            battle.time = t;
            if(battle.stormCountdown() > 0f){
                assertFalse(battle.storm());
                warned = true;
            }
            if(battle.storm()){
                assertTrue(warned, "storm without warning");
                stormed = true;
            }else if(stormed) cleared = true;
        }
        assertTrue(stormed && cleared);
    }

    private static void run(SpaceBattle battle, float seconds, Runnable control){
        for(float t = 0f; t < seconds && battle.state == State.fighting; t += frame){
            control.run();
            battle.update(frame);
        }
    }

    /** A beginner's tactics: circle the artifact, weave in height, and hug it when the hull is low. */
    private static void fly(SpaceBattle battle){
        Vec3 pos = battle.player.pos;
        float radius = battle.player.health < 700f ? 10.5f : 18f;
        float angle = Mathf.atan2(pos.x, pos.z) * Mathf.radDeg + 35f;
        battle.input.set(Mathf.cosDeg(angle) * radius - pos.x, Mathf.sinDeg(battle.time * 70f) * 5f - pos.y, Mathf.sinDeg(angle) * radius - pos.z).limit(1f);
        battle.boost = battle.player.flash > 0f;
    }
}
