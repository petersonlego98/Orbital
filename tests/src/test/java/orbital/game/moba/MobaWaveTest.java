package orbital.game.moba;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MobaWaveTest{
    private final MobaMatch match = new MobaMatch(MobaMap.standard(), 42L);
    private static final float step = 1f / 30f;

    @Test void saidaBloqueadaNaoAcumulaOndas(){
        match.botsEnabled = false;
        var guard = match.champion(0, 0);
        float[] start = match.map.walkerPos(0, MobaMatch.baseClearance, 0f);
        guard.x = start[0];
        guard.y = start[1];
        match.run(step, 64f);
        assertEquals(2, match.waveNumber);
        assertTrue(match.minions.stream().noneMatch(m -> m.team == 0 && m.lane == 0));
        match.run(step, 66f);
        assertEquals(3, match.waveNumber);
        float[] home = MobaMap.fountainSlot(0, 0);
        guard.x = home[0];
        guard.y = home[1];
        match.run(step, 85f);
        assertEquals(7, match.minions.stream().filter(m -> m.team == 0 && m.lane == 0).count());
    }

    @Test void primeirasOndasPassamPelaTorreDaBaseNosDoisSentidos(){
        match.botsEnabled = false;
        match.run(step, 120f);
        for(var m : match.minions){
            if(m.wave > 3) continue;
            float progress = m.team == 0 ? m.p : match.map.lane((int)m.lane).length - m.p;
            assertTrue(progress > 100f, "onda " + m.wave + " equipe " + m.team + " rota " + m.lane + " em " + progress);
        }
    }
}
