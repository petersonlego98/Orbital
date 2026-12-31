package orbital.game.moba;

import orbital.game.moba.MobaMatch.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MobaBotTest{
    private final MobaMatch match = new MobaMatch(MobaMap.standard(), 42L);
    private static final float dt = 1f / 30f;

    @Test void aberturaRepetivelEspelhadaEVariavel(){
        MobaMatch repeat = new MobaMatch(MobaMap.standard(), 42L);
        MobaMatch other = new MobaMatch(MobaMap.standard(), 77L);
        for(MobaMatch m : new MobaMatch[]{match, repeat, other}) m.update(dt);
        int spot = match.champion(0, 1).campTarget.spotIndex;
        assertEquals(spot + 2, match.champion(1, 1).campTarget.spotIndex);
        assertEquals(spot, repeat.champion(0, 1).campTarget.spotIndex);
        assertNotEquals(spot, other.champion(0, 1).campTarget.spotIndex);
        match.run(dt, 35f);
        repeat.run(dt, 35f);
        assertEquals(MobaBot.summary(match), MobaBot.summary(repeat));
        for(Champion c : match.champions) assertFalse(match.atFountain(c));
    }

    @Test void recuaSemCoberturaEVoltaDaFonte(){
        Champion c = match.champion(0, 0);
        Structure tower = match.structures.stream().filter(s -> s.isTower && s.team == 1).findFirst().orElseThrow();
        c.x = tower.x + 4f;
        c.y = tower.y;
        c.hp = c.maxHp * 0.45f;
        match.update(dt);
        assertTrue(c.retreating);
        assertEquals(1, c.bot.towerRetreats);
        float[] spawn = MobaMap.fountainSlot(0, 0);
        c.x = spawn[0];
        c.y = spawn[1];
        c.hp = c.maxHp;
        match.update(dt);
        assertFalse(c.retreating);
        assertFalse(match.atFountain(c));
    }

    @Test void protegeAliadoComPerseguicaoLimitada(){
        Champion c = match.champion(0, 0), ally = match.champion(0, 2), enemy = match.champion(1, 0);
        c.x = ally.x = 70f;
        c.y = enemy.y = 90f;
        ally.y = 93f;
        enemy.x = c.x + c.range + enemy.radius + 2f;
        assertNull(c.bot.priority(match, c, dt));
        match.dealDamage(ally, 20f, enemy);
        assertSame(enemy, c.bot.priority(match, c, dt));
        for(int i = 0; i < 50; i++) c.bot.priority(match, c, dt);
        assertNull(c.bot.priority(match, c, dt));
        enemy.x = c.x + 4f;
        assertSame(enemy, c.bot.priority(match, c, dt));
        assertTrue(enemy.bot.championDamage > 0);
    }

    @Test void cancelaRecuoPertoDaBaseApenasAposRecuperacaoContinua(){
        for(int team = 0; team < 2; team++){
            Champion c = match.champion(team, 3);
            c.x = team == 0 ? 18f : MobaMap.size - 18f;
            c.y = team == 0 ? 16f : MobaMap.size - 16f;
            assertFalse(match.atFountain(c));
            assertFalse(c.bot.readyAtBase(c, 4f));
            c.hp -= 1f;
            assertFalse(c.bot.readyAtBase(c, 2f));
            c.hp = c.maxHp;
            assertFalse(c.bot.readyAtBase(c, 4f));
            assertTrue(c.bot.readyAtBase(c, 1f));
            c.x = 144f;
            assertFalse(c.bot.readyAtBase(c, 10f));
        }
    }

    @Test void cacadorEvoluidoEscolheCombateCapturaEEnviaSemIntervencao(){
        Champion hunter = match.champion(0, 1);
        match.addXp(hunter, 100000f);
        hunter.gold = 3000f;
        match.run(dt, 90f);
        assertTrue(hunter.bot.hunts > 0);
        assertTrue(hunter.bot.jungleDamage > 0f);
        assertTrue(hunter.bot.captures > 0);
        assertTrue(match.reinforcementsSent > 0);
    }

    @Test void disputaDoMonstroGeraUmUnicoReforco(){
        Champion blue = match.champion(0, 1), red = match.champion(1, 1), ally = match.champion(0, 0);
        Monster prey = match.monsters.get(0);
        blue.monsterTarget = prey;
        ally.x = prey.x + 5f;
        ally.y = prey.y;
        assertNull(ally.bot.assistHunt(match, ally));
        match.dealDamage(prey, 100f, blue);
        assertSame(prey, ally.bot.assistHunt(match, ally));
        match.dealDamage(prey, prey.maxHp * 2f, red);
        match.dealDamage(prey, prey.maxHp * 2f, blue);
        assertEquals(1, red.bot.captures);
        assertEquals(0, blue.bot.captures);
        match.update(dt);
        match.update(dt);
        assertEquals(1, match.reinforcementsSent);
        assertEquals(1, match.reinforcements.get(0).team);
        assertFalse(match.deployReinforcement(1, 0));
    }

    @Test void disputaInvertidaComRecuperacaoEEscolhaDeRota(){
        for(int team = 0; team < 2; team++){
            String[] units = MobaMatch.defaultBlue();
            MobaMatch m = new MobaMatch(MobaMap.standard(), 42, units, units.clone());
            m.botsEnabled = false;
            Champion hunter = m.champion(team, 1);
            Champion rival = m.champion(1 - team, 1);
            Monster monster = m.monsters.get(team * 2);
            hunter.monsterTarget = monster;
            m.dealDamage(monster, 100f, hunter);
            assertTrue(monster.hp < monster.maxHp);
            m.run(dt, 3f);
            assertTrue(monster.aggro);
            m.run(dt, 5f);
            assertFalse(monster.aggro);
            assertEquals(monster.maxHp, monster.hp);
            assertEquals(1, hunter.bot.resets);
            m.dealDamage(monster, 100f, rival);
            m.dealDamage(monster, monster.maxHp * 2f, hunter);
            m.dealDamage(monster, monster.maxHp * 2f, rival);
            assertEquals(0, m.capturedCount(1 - team));
            assertEquals(1, m.capturedCount(team));
            assertTrue(m.deployReinforcement(team, 2));
            assertFalse(m.deployReinforcement(team, 0));
            assertEquals(2f, m.reinforcements.get(0).lane);
            assertEquals(team, m.reinforcements.get(0).team);
        }
    }
}
