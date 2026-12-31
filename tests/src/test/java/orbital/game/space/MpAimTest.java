package orbital.game.space;

import orbital.game.multiplayer.MpPackets;
import orbital.game.multiplayer.MpPackets.*;
import orbital.game.space.SpaceBattle.*;
import org.junit.jupiter.api.*;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;

class MpAimTest{
    @Test
    void bossSnapshotsKeepEnemyIdsAndPerPlayerHits() throws Exception{
        Snapshot full = new Snapshot();
        for(int i = 1; i <= 12; i++){
            EnemyState boss = new EnemyState();
            boss.kind = 3;
            boss.enemyId = i + 42;
            full.enemies.add(boss);
            PlayerState player = new PlayerState();
            player.id = i;
            player.hits = i * 8;
            full.players.add(player);
            full.shots.add(new ShotState());
        }
        int seen = 0;
        for(byte[] bytes : MpPackets.encodeSnapshotParts(full)){
            Snapshot part = MpPackets.decode(bytes).snapshot;
            for(PlayerState p : part.players) assertEquals(p.id * 8, p.hits);
            for(EnemyState e : part.enemies) assertEquals(++seen + 42, e.enemyId);
        }
        assertEquals(12, seen);
    }

    @Test
    void focusSurvivesRemovalAndBadLegIsIgnored() throws Exception{
        SpaceBattle battle = new SpaceBattle(2);
        Ship first = new Ship(Kind.drone), second = new Ship(Kind.drone);
        first.enemyId = 4;
        second.enemyId = 5;
        battle.enemies.add(first, second);
        battle.focus = second;
        battle.focusLeg = Integer.MAX_VALUE;
        battle.firing = true;
        battle.sight.set(5f, -20f, 60f);
        Message input = new Message(MpPackets.Type.INPUT);
        MpAim aim = new MpAim();
        aim.capture(battle, input);
        RemoteOct oct = new RemoteOct();
        battle.enemies.remove(0);
        battle.focus = null;
        MpAim.apply(battle, oct, MpPackets.decode(MpPackets.encode(input)));
        assertSame(second, oct.focus);
        assertEquals(-1, oct.focusLeg);
        assertTrue(oct.firing);
        assertEquals(0f, oct.sight.dst(battle.sight));
        battle.enemies.clear();
        MpAim.apply(battle, oct, input);
        assertNull(oct.focus);
        battle.firing = false;
        assertTrue(aim.changed(battle));
        input.sightX = Float.NaN;
        assertThrows(IOException.class, () -> MpPackets.decode(MpPackets.encode(input)));
    }

    @Test
    void remoteHitOnlyConfirmsForShooterAndDoesNotRepeat(){
        SpaceBattle battle = new SpaceBattle(3);
        battle.rocks.clear();
        battle.turrets.clear();
        RemoteOct shooter = new RemoteOct();
        shooter.pos.set(battle.player.pos);
        battle.remoteOcts.add(shooter);
        Ship enemy = new Ship(Kind.drone);
        enemy.pos.set(shooter.pos).add(0f, 0f, -12f);
        battle.enemies.add(enemy);
        shooter.firing = true;
        shooter.focus = enemy;
        for(int i = 0; i < 90 && shooter.hits == 0; i++) battle.update(1f / 60f);
        assertTrue(shooter.hits > 0);
        assertEquals(0f, battle.hitTime);
        MpAim client = new MpAim();
        client.confirm(battle, shooter.hits);
        assertTrue(battle.hitTime > 0);
        battle.hitTime = 0f;
        client.confirm(battle, shooter.hits);
        assertEquals(0f, battle.hitTime);
    }
}
