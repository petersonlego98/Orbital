package orbital.game.space;

import arc.math.geom.*;
import orbital.game.space.SpaceBattle.*;
import org.junit.jupiter.api.*;
import orbital.game.multiplayer.MpPackets;
import orbital.game.multiplayer.MpPackets.*;
import static org.junit.jupiter.api.Assertions.*;

class ArachnusTest{
    private SpaceBattle wave(int number){
        SpaceBattle b = new SpaceBattle(18);
        b.wave = number - 1;
        for(int i = 0; i < 10 && b.enemies.isEmpty(); i++) b.update(0.25f);
        assertEquals(number, b.wave);
        assertEquals(State.fighting, b.state);
        return b;
    }

    @Test void growsEverySixWaves(){
        for(int[] row : new int[][]{{6,5,0},{12,5,2},{18,6,3},{24,7,4},{60,13,10}}){
            SpaceBattle b = wave(row[0]);
            assertEquals(1 + row[2], b.enemies.size);
            for(int i = 0; i < b.enemies.size; i++){
                Ship ship = b.enemies.get(i);
                assertEquals((i == 0 ? row[1] : row[2]) * b.player.size(), ship.size());
                assertEquals(8, ship.arachnus.remaining());
            }
        }
    }

    @Test void legHitsAreIndependent(){
        SpaceBattle b = wave(6);
        Ship ship = b.enemies.first();
        Arachnus a = ship.arachnus;
        for(int i = 0; i < 8; i++){
            assertEquals(i, a.hit(a.legs[i].foot, 0.1f));
            b.damage(ship, i, a.legHealth);
            assertEquals(7 - i, a.remaining());
            assertEquals(-1, a.hit(a.legs[i].foot, 0.1f));
            assertEquals(a.hull, ship.health);
        }
        b.damage(ship, -1, ship.health);
        for(int i = 0; i < 18; i++) b.update(0.25f);
        assertEquals(7, b.wave);
        assertEquals(6, b.wavesCleared);
        assertNull(b.enemies.first().arachnus);
    }

    @Test void evasivePilotCanSurviveFirstBoss(){
        SpaceBattle b = wave(6);
        for(int frame = 0; frame < 12000 && b.state == State.fighting && b.wave == 6; frame++){
            Vec3 pos = b.player.pos;
            float angle = arc.math.Mathf.atan2(pos.x, pos.z) * arc.math.Mathf.radDeg + 35f;
            float r = b.player.health < 700f ? 10.5f : 18f;
            b.input.set(arc.math.Mathf.cosDeg(angle)*r - pos.x, arc.math.Mathf.sinDeg(b.time*70f)*5f - pos.y,
                arc.math.Mathf.sinDeg(angle)*r - pos.z).limit(1f);
            b.boost = b.player.flash > 0;
            b.update(1f / 60f);
        }
        assertEquals(7, b.wave);
    }

    @Test void lasersStopWhenLegIsDestroyed(){
        SpaceBattle b = wave(6);
        Ship ship = b.enemies.first();
        Arachnus a = ship.arachnus;
        Vec3 before = new Vec3(a.legs[0].foot);
        ship.age = 2.2f;
        a.pose(ship);
        assertTrue(a.active(0));
        assertTrue(a.phase < Arachnus.charge);
        assertTrue(before.dst(a.legs[0].foot) > 0.1f);
        ship.age = 3;
        a.pose(ship);
        assertTrue(a.phase > Arachnus.charge);
        b.damage(ship, 0, a.legHealth);
        assertFalse(a.active(0));
        assertTrue(a.active(4));
        ship.age = 6;
        a.pose(ship);
        assertFalse(a.active(4));
    }

    @Test void snapshotPreservesLegsAndLaserTarget() throws Exception{
        Snapshot snapshot = new Snapshot();
        snapshot.wave = 18;
        EnemyState e = new EnemyState();
        e.kind = 3;
        e.arachnusIndex = 2;
        e.legs[3] = (byte)255;
        e.aimX = 12;
        e.aimY = -5;
        e.aimZ = 53;
        snapshot.enemies.add(e);
        EnemyState decoded = MpPackets.decode(MpPackets.encodeSnapshotParts(snapshot).get(0)).snapshot.enemies.get(0);
        assertEquals(3, decoded.kind);
        assertEquals(2, decoded.arachnusIndex);
        assertArrayEquals(e.legs, decoded.legs);
        assertEquals(e.aimX, decoded.aimX);
        assertEquals(e.aimY, decoded.aimY);
        assertEquals(e.aimZ, decoded.aimZ);
    }

    @Test void weaponsChargeThenDamageShield(){
        SpaceBattle b = wave(6);
        Ship ship = b.enemies.first();
        ship.pos.set(0, 0, -35);
        b.player.pos.setZero();
        b.rocks.clear();
        ship.age = 2.2f;
        ship.arachnus.pose(ship);
        ArachnusWeapons.update(b, ship, b.player, 0.1f);
        assertEquals(SpaceBattle.maxShield, b.shield);
        ship.age = 3;
        ship.arachnus.pose(ship);
        ArachnusWeapons.update(b, ship, b.player, 0.1f);
        assertTrue(b.shield < SpaceBattle.maxShield);
        float after = b.shield;
        b.damage(ship, 0, ship.arachnus.legHealth);
        b.damage(ship, 4, ship.arachnus.legHealth);
        ArachnusWeapons.update(b, ship, b.player, 0.1f);
        assertEquals(after, b.shield);
    }
}
