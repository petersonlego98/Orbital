package orbital.ui;

import arc.func.*;
import arc.scene.ui.*;
import arc.util.*;
import orbital.gen.*;

public class Elems{

    /** Fancy check box with a background. Not a real check box. */
    public static Button check(String text, Boolp checked, Boolc listener){
        return check(text, checked != null && checked.get(), checked, listener);
    }

    public static Button check(String text, Boolp checked, Boolc listener, float labelWidth){
        return check(text, checked != null && checked.get(), checked, listener, labelWidth);
    }

    /** Fancy check box with a background. Not a real check box. */
    public static Button check(String text, boolean checked, Boolc listener){
        return check(text, checked, null, listener);
    }

    /** Fancy check box with a background. Not a real check box. */
    public static Button check(String text, boolean currentChecked, @Nullable Boolp checked, Boolc listener){
        return check(text, currentChecked, checked, listener, -1f);
    }

    /**
     * Fancy check box with a background, with a bound on the label width.
     *
     * <p>Without a bound, a long translated label makes the button's preferred width
     * larger than the settings pane. The whole table then grows with it and the label
     * is clipped by the screen edge instead of wrapping (e.g. "Buscar Lista de
     * Servidores da Comunidade" ended as "...da Comun").</p>
     */
    public static Button check(String text, boolean currentChecked, @Nullable Boolp checked, Boolc listener, float labelWidth){
        Button box = new Button(Styles.grayt);
        box.background(Styles.grayPanel);
        box.margin(10f);

        box.add(new Image()).update(i -> i.setDrawable(box.isOver() ? (box.isChecked() ? Tex.checkOnOver : Tex.checkOver) : box.isChecked() ? Tex.checkOn : Tex.checkOff))
        .size(32f).padRight(8f).padLeft(-4f);

        if(labelWidth > 0f){
            box.add(text).width(labelWidth).wrap().left();
        }else{
            box.add(text);
        }
        box.setChecked(currentChecked);

        if(checked != null) box.update(() -> box.setChecked(checked.get()));

        box.clicked(() -> listener.get(box.isChecked()));

        box.left();

        return box;
    }
}
