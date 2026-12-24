package orbital.graphics.g3d;

import orbital.game.moba.MobaMap;
import orbital.game.moba.MobaMatch;
import orbital.game.moba.MobaMatch.Champion;
import orbital.game.moba.MobaMatch.Minion;
import orbital.game.moba.MobaRoster;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Matematica pura do renderizador do MOBA: giro mais curto, recuo do tiro e direcao das unidades. */
class MobaRenderMathTest{
    @Test void angleDeltaUsaOGiroMaisCurto(){
        assertEquals(20f, MobaSceneRenderer.angleDelta(350f, 10f), 1e-3f);
        assertEquals(-20f, MobaSceneRenderer.angleDelta(10f, 350f), 1e-3f);
        assertEquals(0f, MobaSceneRenderer.angleDelta(45f, 45f), 1e-3f);
        assertEquals(180f, Math.abs(MobaSceneRenderer.angleDelta(0f, 180f)), 1e-3f);
        assertEquals(-90f, MobaSceneRenderer.angleDelta(90f, 0f), 1e-3f);
        assertEquals(90f, MobaSceneRenderer.angleDelta(720f + 90f, 180f), 1e-3f);
    }

    @Test void recoilDecaiAposOTiro(){
        float shot = 100f;
        assertEquals(1f, MobaSceneRenderer.recoil(shot, shot), 1e-4f);
        assertEquals(0.25f, MobaSceneRenderer.recoil(shot + 0.14f, shot), 1e-3f);
        assertEquals(0f, MobaSceneRenderer.recoil(shot + 0.5f, shot), 1e-4f);
        assertEquals(0f, MobaSceneRenderer.recoil(shot - 0.01f, shot), 1e-4f);
        //nunca disparou
        assertEquals(0f, MobaSceneRenderer.recoil(50f, -100f), 1e-4f);
    }

    @Test void campeaoOlhaParaONucleoInimigo(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 1L);
        m.botsEnabled = false;
        for(Champion c : m.champions){
            float[] enemy = MobaMap.corePos(1 - c.team);
            float expect = (float)Math.toDegrees(Math.atan2(-(enemy[1] - c.y), enemy[0] - c.x));
            assertEquals(0f, MobaSceneRenderer.angleDelta(expect, MobaSceneRenderer.facing(m, c)), 0.01f);
        }
    }

    @Test void quemEstaMirandoOlhaParaOAlvo(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 1L);
        m.botsEnabled = false;
        Champion c = m.champion(0, 0);
        c.x = 30f; c.y = 30f;
        c.aiming = true;
        c.aimX = 30f; c.aimY = 40f; //alvo acima no mapa = -Z no mundo => -90 graus
        assertEquals(-90f, MobaSceneRenderer.facing(m, c), 0.01f);
        c.aimX = 20f; c.aimY = 30f; //alvo a esquerda => 180 graus
        assertEquals(180f, Math.abs(MobaSceneRenderer.facing(m, c)), 0.01f);
    }

    @Test void tropaOlhaNoSentidoDaRota(){
        MobaMap map = MobaMap.standard();
        MobaMatch m = new MobaMatch(map, 1L);
        m.botsEnabled = false;
        for(int team = 0; team < 2; team++){
            Minion minion = new Minion();
            minion.team = team;
            minion.lane = 1;
            minion.p = 30f;
            minion.x = 30f; minion.y = 30f;
            float[] t = map.lane(1).tangent(30f);
            float expect = (float)Math.toDegrees(Math.atan2(-t[1], t[0]));
            if(team == 1) expect += 180f;
            assertEquals(0f, MobaSceneRenderer.angleDelta(expect, MobaSceneRenderer.facing(m, minion)), 0.01f);
        }
    }
}
