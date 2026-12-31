package orbital.graphics;

import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.math.Mathf;
import orbital.Vars;
import orbital.gen.Unit;
import orbital.service.FounderAppearance;

/** Local paint only. Keep the unit silhouette, weapons and team cell visible. */
public final class FounderLivery{
    public static final FounderAppearance session = new FounderAppearance();
    private static final Color gold = Color.valueOf("ffce77"), ice = Color.valueOf("81ecff"),
        hull = Color.valueOf("45628a");

    public static void paint(Unit unit){
        if(!session.active() || Vars.player == null || Vars.player.unit() != unit ||
            !unit.spawnedByCore || !unit.isFlying() || unit.dead) return;
        draw(unit.x, unit.y, unit.hitSize * 0.49f, unit.rotation, false);
    }

    public static void insignia(float x, float y, float radius){
        if(!session.active()) return;
        draw(x - radius * 1.6f, y, radius, 0, true);
        float stroke = Lines.getStroke();
        Lines.stroke(radius * 0.055f);
        Draw.color(gold);
        Lines.poly(x + radius, y, 6, radius, 30);
        Fill.poly(x + radius, y, 4, radius * 0.58f);
        Draw.color(ice);
        Fill.poly(x + radius, y, 4, radius * 0.28f);
        Lines.stroke(stroke);
        Draw.color();
    }

    private static void draw(float x, float y, float r, float angle, boolean badge){
        float dx = Mathf.cosDeg(angle)*r, dy = Mathf.sinDeg(angle)*r;
        float tail = 1.5f + Mathf.absin(4f, 0.28f);
        for(int side = -1; side <= 1; side += 2){
            float a = -dy*side, b = dx*side;
            Draw.color(ice);
            Fill.tri(x-dx*.6f+a*.16f,y-dy*.6f+b*.16f, x-dx*tail+a*.25f,y-dy*tail+b*.25f,
                x-dx*.6f+a*.4f,y-dy*.6f+b*.4f);
            if(badge){
                Draw.color(hull);
                Fill.tri(x+dx,y+dy,x-dx*.8f+a*.8f,y-dy*.8f+b*.8f,x-dx*.5f,y-dy*.5f);
            }
            Draw.color(gold);
            Fill.tri(x+dx*.5f+a*.14f,y+dy*.5f+b*.14f,x-dx*.8f+a*.8f,y-dy*.8f+b*.8f,
                x-dx*.5f+a*.32f,y-dy*.5f+b*.32f);
        }
        Draw.color();
    }
}
