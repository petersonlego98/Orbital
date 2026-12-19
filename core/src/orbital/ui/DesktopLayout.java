package orbital.ui;

import arc.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.Vars;

/**
 * Shared sizing for the x86/desktop menus: the desktop layout keeps the same logical stage on
 * larger windows, so fixed ARM-sized controls looked tiny and clustered in the middle of the screen.
 */
public final class DesktopLayout{
    private DesktopLayout(){
    }

    public static boolean active(){
        return !Vars.mobile;
    }

    /** Usable stage width in ui units. */
    public static float width(){
        if(Core.scene == null){
            return Core.graphics == null ? 1600f : Core.graphics.getWidth() / Math.max(0.01f, Scl.scl(1f));
        }
        return Math.max(1f, (Core.scene.getWidth() - Core.scene.marginLeft - Core.scene.marginRight) / Math.max(0.01f, Scl.scl(1f)));
    }

    /** Usable stage height in ui units. */
    public static float height(){
        if(Core.scene == null){
            return Core.graphics == null ? 900f : Core.graphics.getHeight() / Math.max(0.01f, Scl.scl(1f));
        }
        return Math.max(1f, (Core.scene.getHeight() - Core.scene.marginTop - Core.scene.marginBottom) / Math.max(0.01f, Scl.scl(1f)));
    }

    /** Menu scale for the current desktop window; 1 on the touch interface. */
    public static float scale(){
        if(!active()) return 1f;
        return Mathf.clamp(Math.min(width() / 1100f, height() / 620f), 1f, 1.9f);
    }

    /** Convenience size multiplier: {@code s(44f)} is 44 on mobile and 44*scale on desktop. */
    public static float s(float value){
        return active() ? value * scale() : value;
    }

    /** Multiply the font scale of every label under {@code root}, preserving relative sizes. */
    public static void scaleLabels(Element root, float factor){
        if(root == null || factor <= 1.0001f) return;
        if(root instanceof Label label){
            label.setFontScale(label.getFontScaleX() * factor, label.getFontScaleY() * factor);
        }else if(root instanceof Group group){
            for(Element child : group.getChildren()){
                scaleLabels(child, factor);
            }
        }
    }

    /** Enlarge labels and icon cells of every TextButton under {@code root}. */
    public static void scaleTextButtons(Element root, float factor, float iconSize){
        if(root == null) return;
        if(root instanceof TextButton button){
            if(factor > 1.0001f){
                button.getLabel().setFontScale(button.getLabel().getFontScaleX() * factor, button.getLabel().getFontScaleY() * factor);
            }
            if(iconSize > 0f){
                for(Cell<?> cell : button.getCells()){
                    if(cell.get() instanceof Image) cell.size(iconSize);
                }
            }
        }else if(root instanceof Group group){
            for(Element child : group.getChildren()){
                scaleTextButtons(child, factor, iconSize);
            }
        }
    }

    /** Scale one button's text and icon. */
    public static void scaleButton(TextButton button, float fontScale, float iconSize){
        if(button == null) return;
        if(fontScale > 0f){
            button.getLabel().setFontScale(button.getLabel().getFontScaleX() * fontScale, button.getLabel().getFontScaleY() * fontScale);
        }
        if(iconSize > 0f){
            for(Cell<?> cell : button.getCells()){
                if(cell.get() instanceof Image) cell.size(iconSize);
            }
        }
    }
}
