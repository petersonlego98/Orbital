package orbital.world.blocks.production;

import arc.graphics.g2d.*;
import orbital.graphics.Pal;
import orbital.graphics.Layer;

/** Each lit segment represents five completed levels, with a new row every 25. */
public final class DrillMilestones{
    public static int bonus(int level){
        return level / 10;
    }

    public static void draw(float x, float y, int level){
        int segments = level / 5;
        if(segments == 0) return;
        float z = Draw.z();
        Draw.z(Layer.blockOver);
        for(int row = 0; row * 5 < segments; row++){
            float cy = y - 9f + row * 3f;
            Draw.color(Pal.darkMetal);
            Fill.rect(x, cy, 21f, 3.1f);
            Draw.color(row % 2 == 0 ? Pal.accent : Pal.heal);
            for(int i = 0; i < Math.min(5, segments - row * 5); i++){
                Fill.rect(x + (i - 2) * 4f, cy, 3.2f, 2f);
            }
        }
        Draw.color();
        Draw.z(z);
    }
}
