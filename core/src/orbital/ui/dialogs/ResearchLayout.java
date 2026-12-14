package orbital.ui.dialogs;

import arc.*;
import arc.scene.ui.layout.*;

final class ResearchLayout{
    static final float cardPad = 4f;

    private ResearchLayout(){
    }

    static float contentWidth(){
        return Math.max(1f, (Core.scene.getWidth() - Core.scene.marginLeft - Core.scene.marginRight) / Scl.scl(1f) - 60f);
    }

    static int columns(float width){
        return Math.max(1, Math.min(4, (int)(width / (112f + cardPad * 2f))));
    }

    static float cardWidth(float width, int columns){
        return Math.max(1f, Math.min(150f, width / columns - cardPad * 2f));
    }
}
