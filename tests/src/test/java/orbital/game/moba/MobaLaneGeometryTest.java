package orbital.game.moba;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Geometria das rotas: a linha lateral de {@link MobaMap#walkerPos} tem de virar suavemente nas
 * curvas (sem saltos), ficar dentro da faixa da rota e ser invertida por {@code lateralOf}.
 */
class MobaLaneGeometryTest{
    private static final float step = 0.05f;

    @Test void walkerPosNaoSaltaNasCurvas(){
        MobaMap map = MobaMap.standard();
        for(int lane = 0; lane < MobaMap.laneCount; lane++){
            float len = map.lane(lane).length;
            for(float lateral : new float[]{-2.4f, 0f, 2.4f}){
                float[] prev = map.walkerPos(lane, 0f, lateral);
                for(float p = step; p <= len + step; p += step){
                    float[] cur = map.walkerPos(lane, p, lateral);
                    float jump = (float)Math.hypot(cur[0] - prev[0], cur[1] - prev[1]);
                    //com lateral 0 o passo e exatamente p; com lateral a normal gira na curva e o
                    //passo fica maior, mas nunca mais que o dobro do passo de progresso
                    float max = lateral == 0f ? step * 1.01f : step * 2f;
                    assertTrue(jump <= max, "salto de " + jump + " na rota " + lane + " lateral " + lateral + " p=" + p);
                    prev = cur;
                }
            }
        }
    }

    @Test void lateralOfInverteWalkerPosForaDasCurvas(){
        MobaMap map = MobaMap.standard();
        for(int lane = 0; lane < MobaMap.laneCount; lane++){
            float len = map.lane(lane).length;
            for(float lateral : new float[]{-2.4f, 0f, 2.4f}){
                for(float p = 0f; p <= len; p += 1f){
                    //dentro da janela da curva o offset usa a normal girada, entao a projecao no
                    //segmento mais proximo le um lateral menor: a inversa exata so vale fora dela
                    if(nearCorner(map, lane, p)) continue;
                    float[] pos = map.walkerPos(lane, p, lateral);
                    float back = map.lane(lane).lateralOf(pos[0], pos[1]);
                    assertEquals(lateral, back, 0.15f, "rota " + lane + " p=" + p + " lateral " + lateral);
                }
            }
        }
    }

    private static boolean nearCorner(MobaMap map, int lane, float p){
        MobaMap.Lane l = map.lane(lane);
        float acc = 0f;
        for(int i = 1; i < l.points.length - 1; i++){
            acc += (float)Math.hypot(l.points[i][0] - l.points[i - 1][0], l.points[i][1] - l.points[i - 1][1]);
            if(Math.abs(p - acc) <= MobaMap.cornerBlend + 0.5f) return true;
        }
        return false;
    }

    @Test void walkerPosFicaDentroDaFaixaDaRota(){
        MobaMap map = MobaMap.standard();
        for(int lane = 0; lane < MobaMap.laneCount; lane++){
            float len = map.lane(lane).length;
            for(float p = 0f; p <= len; p += 0.5f){
                for(float lateral : new float[]{-MobaMap.laneHalfWidth, 0f, MobaMap.laneHalfWidth}){
                    float[] pos = map.walkerPos(lane, p, lateral);
                    float d = map.lane(lane).distanceTo(pos[0], pos[1]);
                    assertTrue(d <= Math.abs(lateral) + 0.05f,
                        "ponto a " + d + " da rota " + lane + " (lateral " + lateral + ", p=" + p + ")");
                }
            }
        }
    }
}
