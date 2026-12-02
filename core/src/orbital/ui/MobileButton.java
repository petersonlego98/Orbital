package orbital.ui;

import arc.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.util.*;

public class MobileButton extends ImageButton{

    public MobileButton(Drawable icon, String text, Runnable listener){
        super(icon);
        clicked(listener);
        row();
        //The label must fit inside the fixed-size button. Long translated names such as
        //"Configurações" wrapped in the middle of the word at 0.85, while short names like
        //"Sair" stay readable at that size. Resolve the bundle key to measure the real text.
        String value = text.startsWith("@") ? Core.bundle.get(text.substring(1), text) : text;
        float scale = value.length() > 10 ? 0.62f : 0.85f;
        Label label = add(text).growX().wrap().center().fontScale(scale).get();
        label.setAlignment(Align.center, Align.center);
    }
}
