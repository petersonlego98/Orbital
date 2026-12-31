package orbital.game.space;

import orbital.game.multiplayer.*;
import orbital.game.multiplayer.MpPackets.*;
import org.junit.jupiter.api.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MpEnemySyncTest{
    private static EnemyState enemy(int id, float x){
        EnemyState e = new EnemyState();
        e.enemyId = id;
        e.x = x;
        e.health = 100;
        return e;
    }

    @Test
    void discoveryUsesGatewayEnvelopeWhileInputUsesGameplayVersion() throws Exception{
        RoomAdvert advert = new RoomAdvert();
        advert.code = "ABC234";
        advert.port = 48555;
        byte[] bytes = MpPackets.encodeRosterAdvert(advert);
        assertEquals("OMP1\u0006ABC234", new String(bytes, 0, 11, StandardCharsets.US_ASCII));
        assertEquals(advert.port, MpPackets.decodeRosterAdvert(bytes).port);
        bytes[3] = '2';
        assertEquals(advert.code, MpPackets.decodeRosterAdvert(bytes).code);
        byte[] input = MpPackets.encode(new Message(MpPackets.Type.INPUT));
        assertEquals("OMP2", new String(input, 0, 4, StandardCharsets.US_ASCII));
    }

    @Test
    void latestRosterWinsEvenWhenMotionIsBuffered(){
        MpEnemySync sync = new MpEnemySync();
        SpaceBattle battle = new SpaceBattle(9);
        Snapshot a = new Snapshot(), b = new Snapshot(), latest = new Snapshot();
        a.enemies.add(enemy(1, 100));
        a.enemies.add(enemy(2, 20));
        sync.apply(battle, a, a, a, 1f);
        battle.focus = battle.enemies.get(1);
        b.enemies.add(enemy(2, 24));
        latest.enemies.add(enemy(2, 29));
        latest.enemies.add(enemy(3, 7));
        sync.apply(battle, latest, a, b, 0.5f);
        assertSame(battle.focus, battle.enemies.first());
        assertEquals(22f, battle.focus.pos.x);
        assertEquals(3, battle.enemies.get(1).enemyId);
        assertEquals(7f, battle.enemies.get(1).pos.x);
        latest.enemies.clear();
        sync.apply(battle, latest, a, b, 0.7f);
        assertNull(battle.focus);
        assertTrue(battle.enemies.isEmpty());
    }

    @Test
    void multipartCountdownAndEarlierPackets() throws Exception{
        Snapshot snapshot = new Snapshot();
        snapshot.wave = 5;
        snapshot.cleared = 5;
        snapshot.countdown = 3.25f;
        for(int i = 0; i < 15; i++) snapshot.shots.add(new ShotState());
        SpaceBattle battle = new SpaceBattle(1);
        for(byte[] part : MpPackets.encodeSnapshotParts(snapshot)){
            Snapshot decoded = MpPackets.decode(part).snapshot;
            assertEquals(5, decoded.cleared);
            battle.syncCountdown(decoded.countdown);
            assertEquals(3.25f, battle.waveCountdown());
            Snapshot old = MpPackets.decode(Arrays.copyOf(part, part.length - 8)).snapshot;
            assertEquals(-1, old.cleared);
            assertEquals(-1f, old.countdown);
        }
    }
}
