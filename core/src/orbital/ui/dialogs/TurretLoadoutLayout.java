package orbital.ui.dialogs;

import arc.math.Mathf;
import arc.scene.event.Touchable;
import arc.scene.ui.Label;
import arc.scene.ui.layout.*;
import arc.util.Align;
import orbital.ui.DesktopLayout;

/** Logical widths before Arc applies the display density. */
final class TurretLoadoutLayout{
    private TurretLoadoutLayout(){}

    /** Arc tables normally only receive touches through their children, leaving gaps around the icon and text. */
    static void clickable(Table tile, Runnable action){
        tile.touchable = Touchable.enabled;
        tile.clicked(action);
    }

    static boolean separatePages(float width, boolean portrait){
        return portrait || width < 720f;
    }

    static float railWidth(float width, float scale){
        return Mathf.clamp(width * 0.35f, 300f, 400f * scale);
    }

    /** Measure after wrapping at the final font scale. A label can otherwise grow after its row was packed. */
    static Cell<Label> caption(Table parent, String text, float width, float fontScale, float minimum){
        Cell<Label> cell = parent.add(text).width(width).wrap().labelAlign(Align.top, Align.center);
        Label label = cell.get();
        label.setWidth(Math.round(Scl.scl(width)));
        label.setFontScale(DesktopLayout.s(fontScale));
        // Arc centres each line in a second pass using the longest line as the wrap width.
        // The final glyphs can occupy an extra line compared to getPrefHeight().
        label.layout();
        float measured = Math.max(label.getPrefHeight(), label.getGlyphLayout().height) / Scl.scl(1f);
        // DesktopLayout.scaleLabels applies the desktop multiplier to the whole panel later.
        label.setFontScale(fontScale);
        return cell.height(Math.max(DesktopLayout.s(minimum), measured + DesktopLayout.s(10f)));
    }

    static int columns(float available, float target){
        return Mathf.clamp((int)(available / target), 1, 8);
    }

    static float cellWidth(float available, int columns, float gap){
        return Math.max(1f, (float)Math.floor(available / columns - gap));
    }
}
