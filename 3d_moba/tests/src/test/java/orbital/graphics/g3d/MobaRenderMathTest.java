package orbital.graphics.g3d;

import orbital.game.moba.MobaMap;
import orbital.game.moba.MobaMatch;
import orbital.game.moba.MobaMatch.Champion;
import orbital.game.moba.MobaMatch.Minion;
import orbital.game.moba.MobaRoster;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Matematica pura do renderizador do MOBA: giro mais curto, recuo do tiro, direcao das unidades e pose de passada. */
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

    @Test void unidadeParadaFicaEstavel(){
        MobaSceneRenderer.Gait g = new MobaSceneRenderer.Gait();
        for(String kind : new String[]{"mech", "legs", "tank", "crawl"}){
            MobaSceneRenderer.animate(g, kind, 2.3f, 0f, 0f, 0f, 1.7f, 5, 6.4f);
            assertEquals(0f, g.roll, 1e-4f, kind);
            assertEquals(0f, g.yaw, 1e-4f, kind);
            assertEquals(0f, g.pitch, 1e-4f, kind);
            assertEquals(0f, g.squash, 1e-4f, kind);
            //no maximo um respiro discreto
            assertTrue(g.bob >= 0f && g.bob < 0.15f, kind + " bob parado=" + g.bob);
        }
    }

    @Test void unidadeAndandoOscilaDeFormaDiferentePorTipo(){
        MobaSceneRenderer.Gait mech = new MobaSceneRenderer.Gait(), legs = new MobaSceneRenderer.Gait();
        MobaSceneRenderer.Gait tank = new MobaSceneRenderer.Gait(), crawl = new MobaSceneRenderer.Gait();
        float size = 6.4f;
        MobaSceneRenderer.animate(mech, "mech", 0.6f, 1f, 0f, 0f, 0f, 1, size);
        MobaSceneRenderer.animate(legs, "legs", 0.6f, 1f, 0f, 0f, 0f, 1, size);
        MobaSceneRenderer.animate(tank, "tank", 0.6f, 1f, 0f, 0f, 0f, 1, size);
        MobaSceneRenderer.animate(crawl, "crawl", 0.6f, 1f, 0f, 0f, 0f, 1, size);
        assertTrue(mech.bob > 0.2f && mech.roll > 1f, "mech passada");
        assertTrue(Math.abs(legs.yaw) > 0.5f && legs.bob > 0.1f, "legs scuttle");
        assertTrue(Math.abs(tank.pitch) > 0.5f && Math.abs(tank.roll) > 0.1f, "tank rumble");
        assertTrue(Math.abs(crawl.yaw) > 2f && crawl.bob >= 0f, "crawl serpenteia");
        //a fase muda a pose: passada avanca com a distancia
        MobaSceneRenderer.Gait later = new MobaSceneRenderer.Gait();
        MobaSceneRenderer.animate(later, "mech", 2.2f, 1f, 0f, 0f, 0f, 1, size);
        assertTrue(Math.abs(later.roll - mech.roll) > 1f, "passada avanca");
        //o bob cresce com o tamanho da unidade
        MobaSceneRenderer.Gait small = new MobaSceneRenderer.Gait(), big = new MobaSceneRenderer.Gait();
        MobaSceneRenderer.animate(small, "mech", 1.2f, 1f, 0f, 0f, 0f, 1, 6.4f);
        MobaSceneRenderer.animate(big, "mech", 1.2f, 1f, 0f, 0f, 0f, 1, 17.6f);
        assertTrue(big.bob > small.bob, "bob proporcional ao tamanho");
    }

    @Test void hoverFlutuaParadoEMaisForteAndando(){
        MobaSceneRenderer.Gait still = new MobaSceneRenderer.Gait(), move = new MobaSceneRenderer.Gait();
        MobaSceneRenderer.animate(still, "hover", 0f, 0f, 0f, 0f, 0.4f, 3, 6.4f);
        MobaSceneRenderer.animate(move, "hover", 0f, 1f, 0f, 0f, 0.4f, 3, 6.4f);
        assertTrue(still.bob > 0f, "hover flutua parado");
        assertTrue(move.bob != still.bob || move.pitch < still.pitch - 0.5f, "hover muda andando");
        assertTrue(move.pitch < still.pitch, "hover inclina para frente andando");
    }

    @Test void curvaInclinaELeveERecuoPuxaOPitch(){
        MobaSceneRenderer.Gait straight = new MobaSceneRenderer.Gait(), turning = new MobaSceneRenderer.Gait();
        MobaSceneRenderer.animate(straight, "mech", 0.6f, 1f, 0f, 0f, 0f, 1, 6.4f);
        MobaSceneRenderer.animate(turning, "mech", 0.6f, 1f, 5f, 0f, 0f, 1, 6.4f);
        assertEquals(5f, turning.roll - straight.roll, 1e-3f);
        //parado nao inclina, mesmo girando para mirar
        MobaSceneRenderer.animate(turning, "mech", 0.6f, 0f, 5f, 0f, 0.2f, 1, 6.4f);
        assertEquals(0f, turning.roll, 1e-3f);
        for(String kind : new String[]{"mech", "legs", "tank", "crawl", "hover"}){
            MobaSceneRenderer.Gait calm = new MobaSceneRenderer.Gait(), shot = new MobaSceneRenderer.Gait();
            MobaSceneRenderer.animate(calm, kind, 0.6f, 1f, 0f, 0f, 0f, 1, 6.4f);
            MobaSceneRenderer.animate(shot, kind, 0.6f, 1f, 0f, 1f, 0f, 1, 6.4f);
            assertTrue(shot.pitch < calm.pitch - 3f, kind + " recuo no disparo");
        }
    }

    @Test void transferenciaDePesoEInerciaDeAceleracao(){
        MobaSceneRenderer.Gait gLeft = new MobaSceneRenderer.Gait(), gRight = new MobaSceneRenderer.Gait();
        MobaSceneRenderer.animate(gLeft, "mech", 1.1f, 1f, 0f, 0f, 0f, 1, 10f);
        MobaSceneRenderer.animate(gRight, "mech", (float)Math.PI + 1.1f, 1f, 0f, 0f, 0f, 1, 10f);
        //o peso alterna de lado a cada passada
        assertTrue(Math.abs(gLeft.shiftX) > 0.1f, "mech desloca o peso lateralmente");
        assertTrue(gLeft.shiftX * gRight.shiftX < 0f, "peso alterna esquerda/direita");

        //tank responde a aceleracao e frenagem com arfagem (inercia)
        MobaSceneRenderer.Gait brake = new MobaSceneRenderer.Gait(), accel = new MobaSceneRenderer.Gait();
        MobaSceneRenderer.animate(brake, "tank", 0.5f, 1f, 0f, 0f, 0f, 1, 10f, -4f);
        MobaSceneRenderer.animate(accel, "tank", 0.5f, 1f, 0f, 0f, 0f, 1, 10f, 4f);
        assertTrue(accel.pitch > brake.pitch + 2f, "tank arfa na aceleracao/frenagem");

        //impacto de passada do mech comprime mais perto do chao do que no alto do passo
        MobaSceneRenderer.Gait plant = new MobaSceneRenderer.Gait(), peak = new MobaSceneRenderer.Gait();
        MobaSceneRenderer.animate(plant, "mech", 0.05f, 1f, 0f, 0f, 0f, 1, 10f);
        MobaSceneRenderer.animate(peak, "mech", (float)(Math.PI * 0.5), 1f, 0f, 0f, 0f, 1, 10f);
        assertTrue(plant.squash < peak.squash, "mech comprime ao pisar no chao");
    }

    @Test void tirosESonsSeguemOJogo2D(){
        for(String unit : orbital.game.moba.MobaShots.units()){
            orbital.game.moba.MobaShots.Style st = orbital.game.moba.MobaShots.styleFor(unit);
            assertNotNull(st, unit);
            assertNotNull(st.kind, unit + " kind");
            assertNotNull(st.hit, unit + " hit");
            assertNotNull(st.shootSound, unit + " shootSound");
            assertNotNull(st.deathSound, unit + " deathSound");
        }
        //casos iconicos do 2D
        assertEquals(orbital.game.moba.MobaShots.Kind.flame, orbital.game.moba.MobaShots.styleFor("mace").kind);
        assertEquals(orbital.game.moba.MobaShots.Kind.lightning, orbital.game.moba.MobaShots.styleFor("pulsar").kind);
        assertEquals(orbital.game.moba.MobaShots.Kind.beam, orbital.game.moba.MobaShots.styleFor("vela").kind);
        assertEquals(orbital.game.moba.MobaShots.Kind.laser, orbital.game.moba.MobaShots.styleFor("corvus").kind);
        assertEquals(orbital.game.moba.MobaShots.Kind.rail, orbital.game.moba.MobaShots.styleFor("locus").kind);
        assertEquals(orbital.game.moba.MobaShots.Kind.missile, orbital.game.moba.MobaShots.towerTier1.kind);
        assertEquals(orbital.game.moba.MobaShots.Kind.rail, orbital.game.moba.MobaShots.towerTier3.kind);
        assertEquals("shootForeshadow", orbital.game.moba.MobaShots.towerTier3.shootSound);
        assertEquals("shootSpectre", orbital.game.moba.MobaShots.towerTier2.shootSound);
        assertEquals("shootMissile", orbital.game.moba.MobaShots.towerTier1.shootSound);
    }
}
