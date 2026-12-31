package orbital.ui.dialogs;

import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.scene.Element;

/** Concept art only. No unit, inventory or campaign state is touched. */
final class FounderArt extends Element{
    private static final Color gold = Color.valueOf("ffce77"), ice = Color.valueOf("81ecff"),
        hull = Color.valueOf("45628a"), night = Color.valueOf("0b1529");

    @Override public void draw(){
        float u = width / 100f, cx = x + width / 2, cy = y + height / 2;
        Draw.color(night, parentAlpha);
        Fill.rect(cx, cy, width, height);
        Draw.color(hull, parentAlpha);
        for(int i = 0; i < 57; i++) Fill.circle(x + (i * 43 % 97 + 2)*u, y + (i * 17 % 34 + 2)*u, u * 0.18f);
        float stroke = Lines.getStroke();
        Lines.stroke(0.4f * u);
        Draw.color(gold, parentAlpha);
        Lines.rect(x + u, y + u, width - 2*u, height - 2*u);
        float sx = x + 39*u, badge = x + 81*u;
        Lines.poly(badge, cy, 6, 12*u, 30);
        Lines.poly(badge, cy, 6, 10*u, 30);
        for(int sign = -1; sign <= 1; sign += 2){
            Draw.color(ice, parentAlpha);
            Fill.tri(sx - 12*u, cy + sign*2*u, sx - 31*u, cy + sign*3*u, sx - 12*u, cy + sign*5*u);
            Draw.color(hull, parentAlpha);
            Fill.tri(sx + 13*u, cy, sx - 16*u, cy + sign*14*u, sx - 10*u, cy);
            Draw.color(gold, parentAlpha);
            Fill.tri(sx + 8*u, cy + sign*3*u, sx - 16*u, cy + sign*14*u, sx - 9*u, cy + sign*8*u);
            Fill.tri(badge, cy + sign*8*u, badge - 5*u, cy, badge + 5*u, cy);
        }
        Draw.color(Color.white, parentAlpha);
        Fill.tri(sx - 13*u, cy + 5*u, sx - 13*u, cy - 5*u, sx + 25*u, cy);
        Draw.color(hull, parentAlpha);
        Fill.tri(sx - 10*u, cy + 3*u, sx - 10*u, cy - 3*u, sx + 16*u, cy);
        Draw.color(ice, parentAlpha);
        Fill.poly(sx + 3*u, cy, 4, 2*u);
        Fill.poly(badge, cy, 4, 3*u);
        Lines.stroke(stroke);
        orbital.graphics.FounderLivery.insignia(x + 54*u, y + 7*u, 4f*u);
        Draw.reset();
    }
}
