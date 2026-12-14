package orbital.ui;

import arc.graphics.*;
import arc.graphics.g2d.*;

final class OrbitalMenuArt{
    private OrbitalMenuArt(){
    }

    static void draw(TextureRegion art, float x, float y, float width, float height, Color background){
        Draw.color(background);
        Fill.crect(x, y, width, height);

        float scale = Math.min(width / art.width, height / art.height);
        float artWidth = art.width * scale, artHeight = art.height * scale;
        float gapX = (width - artWidth) / 2f, gapY = (height - artHeight) / 2f;
        float left = x + gapX, bottom = y + gapY;
        float right = left + artWidth, top = bottom + artHeight;

        Draw.color();
        Draw.rect(art, left + artWidth / 2f, bottom + artHeight / 2f, artWidth, artHeight);

        float solid = background.toFloatBits();
        float clear = Color.toFloatBits(background.r, background.g, background.b, 0f);
        if(gapX > 0.5f){
            float fade = Math.min(gapX, artWidth * 0.035f);
            Fill.quad(left, bottom, solid, left + fade, bottom, clear, left + fade, top, clear, left, top, solid);
            Fill.quad(right - fade, bottom, clear, right, bottom, solid, right, top, solid, right - fade, top, clear);
        }else if(gapY > 0.5f){
            float fade = Math.min(gapY, artHeight * 0.05f);
            Fill.quad(left, bottom, solid, right, bottom, solid, right, bottom + fade, clear, left, bottom + fade, clear);
            Fill.quad(left, top - fade, clear, right, top - fade, clear, right, top, solid, left, top, solid);
        }
    }
}
