package orbital.ui.dialogs;

import arc.*;
import arc.scene.ui.layout.*;
import orbital.ui.DesktopLayout;
import orbital.ui.fragments.HudFragment;

final class ResearchLayout{
    static final float cardPad = 4f;

    private ResearchLayout(){
    }

    static float contentWidth(){
        return Math.max(1f, DesktopLayout.width() - 60f);
    }

    static int columns(float width){
        return columns(width, HudFragment.compactWide() || DesktopLayout.active());
    }

    /** @param wide a horizontal touch screen: cards stop growing at 150 units, so more of them fill the row */
    static int columns(float width, boolean wide){
        if(!wide) return Math.max(1, Math.min(4, (int)(width / (112f + cardPad * 2f))));
        if(DesktopLayout.active()){
            float unit = DesktopLayout.scale();
            return Math.max(1, Math.min(8, (int)(width / (112f * unit + cardPad * 2f * unit))));
        }
        return Math.max(1, Math.min(7, (int)(width / (112f + cardPad * 2f))));
    }

    static float cardWidth(float width, int columns){
        float max = DesktopLayout.active() ? 150f * DesktopLayout.scale() : 150f;
        return Math.max(1f, Math.min(max, width / columns - cardPad() * 2f));
    }

    static float cardHeight(){
        return DesktopLayout.s(112f);
    }

    static float cardPad(){
        return DesktopLayout.s(cardPad);
    }
}
