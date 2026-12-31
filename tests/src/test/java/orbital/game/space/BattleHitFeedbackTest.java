package orbital.game.space;

import orbital.game.space.SpaceBattle.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class BattleHitFeedbackTest{
    @Test
    void hitFeedbackRequiresDamageAndExpires(){
        SpaceBattle battle = new SpaceBattle(7);
        Ship enemy = new Ship(Kind.drone);
        battle.firing = true;
        battle.sight.set(battle.player.pos).add(0f, 0f, -30f);
        battle.update(0.1f);
        assertEquals(0f, battle.hitTime);
        battle.damage(enemy, -1, 1f);
        assertTrue(battle.hitTime > 0f);
        for(int i = 0; i < 18; i++) battle.update(1f / 60f);
        assertEquals(0f, battle.hitTime);
    }
}
