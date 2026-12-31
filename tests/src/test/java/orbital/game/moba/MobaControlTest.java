package orbital.game.moba;

import orbital.game.moba.MobaMatch.*;
import org.junit.jupiter.api.*;
import static orbital.game.moba.MobaCommand.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class MobaControlTest{
    final MobaMatch match = new MobaMatch(MobaMap.standard(), 42);
    final Champion player = match.champion(0, 0);

    @BeforeEach void setup(){
        player.human = true;
    }

    @Test void vagasLivresNasDuasFontes(){
        for(Champion c : match.champions){
            assertTrue(match.atFountain(c));
            assertFalse(match.blocked(c, c.x, c.y), c.unit);
        }
    }

    @Test void controleIndependente(){
        float x = player.x, y = player.y;
        assertFalse(MobaControl.submit(match, player, MobaCommand.move(Float.NaN, 0f)));
        assertFalse(MobaControl.submit(match, match.champion(1, 0), MobaCommand.move(1, 0)));
        assertFalse(MobaControl.submit(new MobaMatch(match.map, 42), player, MobaCommand.move(1, 0)));
        match.run(MobaMatch.stepSeconds, 15f);
        for(Champion c : match.champions) if(c != player) assertFalse(match.atFountain(c));
        assertEquals(x, player.x);
        assertEquals(y, player.y);
        assertTrue(MobaControl.submit(match, player, MobaCommand.move(1, 1)));
        match.update(MobaMatch.stepSeconds);
        assertTrue(player.x > x && player.y > y);
        assertTrue(MobaMatch.dist(player, x, y) <= player.speed * MobaMatch.stepSeconds + 0.001f);
    }

    @Test void ataqueSemSelecaoUsaAlvoProximo(){
        Champion enemy = match.champion(1, 0);
        enemy.x = player.x + 6f;
        enemy.y = player.y;
        assertTrue(MobaControl.submit(match, player, MobaCommand.use(attack, 0, 0)));
        assertEquals(enemy.x, player.aimX);
    }

    @Test void alvoManualRecargaEMorte(){
        Champion enemy = match.champion(1, 0);
        enemy.x = player.x + 6f;
        enemy.y = player.y;
        assertFalse(MobaControl.submit(match, player, MobaCommand.use(attack, 0, player.id)));
        assertTrue(MobaControl.submit(match, player, MobaCommand.use(attack, 0, enemy.id)));
        assertFalse(MobaControl.submit(match, player, MobaCommand.use(attack, 0, enemy.id)));
        match.addXp(player, 500);
        assertTrue(MobaControl.submit(match, player, MobaCommand.use(learn, 0, 0)));
        var spell = MobaCommand.use(cast, 0, enemy.id);
        assertTrue(MobaControl.submit(match, player, spell));
        assertFalse(MobaControl.submit(match, player, spell));
        match.dealDamage(enemy, 100000, player);
        player.cooldown = 0;
        assertFalse(MobaControl.submit(match, player, MobaCommand.use(attack, 0, enemy.id)));
        MobaControl.submit(match, player, MobaCommand.move(1, 0));
        match.dealDamage(player, 100000, enemy);
        assertFalse(MobaControl.submit(match, player, MobaCommand.move(1, 1)));
        match.run(MobaMatch.stepSeconds, player.respawnTimer + 1f);
        assertTrue(player.alive);
        assertEquals(MobaMap.fountainSlot(0, 0)[0], player.x);
    }

    @Test void lojaEReforcosManuais(){
        var item = MobaCommand.use(buy, 0, 0);
        player.gold = 0;
        assertFalse(MobaControl.submit(match, player, item));
        player.gold = 3000;
        match.addXp(player, 500);
        int points = player.skillPoints;
        match.update(MobaMatch.stepSeconds);
        assertTrue(player.items.isEmpty());
        assertEquals(points, player.skillPoints);
        assertTrue(MobaControl.submit(match, player, item));
        player.x = 100;
        assertFalse(MobaControl.submit(match, player, item));
        match.dealDamage(match.monsters.get(0), 100000, player);
        match.update(MobaMatch.stepSeconds);
        assertEquals(0, match.reinforcementsSent);
        assertFalse(MobaControl.submit(match, player, MobaCommand.use(deploy, 4, 0)));
        assertTrue(MobaControl.submit(match, player, MobaCommand.use(deploy, 2, 0)));
        assertEquals(2, match.reinforcements.get(0).lane);
        assertFalse(MobaControl.submit(match, player, MobaCommand.use(deploy, 2, 0)));
    }
}
