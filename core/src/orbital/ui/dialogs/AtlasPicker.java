package orbital.ui.dialogs;

import arc.func.*;
import arc.scene.ui.layout.*;
import orbital.content.*;
import orbital.type.*;
import static arc.Core.*;

final class AtlasPicker extends BaseDialog{
    AtlasPicker(Intc select){
        super("Destinos da Expedição");
        addCloseButton();
        int columns = Math.max(1, Math.min(4, (int)(graphics.getWidth() / Scl.scl(236f))));
        cont.pane(t -> {
            Planet star = null;
            int column = 0;
            for(int i = 1; i <= 100; i++){
                Planet world = ExpeditionAtlas.at(i);
                if(world.solarSystem != star){
                    if(column != 0) t.row();
                    column = 0;
                    star = world.solarSystem;
                    t.add("[accent]" + star.localizedName).colspan(columns).left().pad(9f).row();
                }
                int level = i;
                t.button(i + "  " + world.localizedName + "\n[lightgray]" + kind(world), () -> {
                    hide();
                    select.get(level);
                }).width(218f).height(66f).pad(3f);
                if(++column == columns){
                    column = 0;
                    t.row();
                }
            }
        }).grow();
    }

    static String kind(Planet world){
        if(world instanceof ExpeditionWorld body){
            return body.moon ? "Lua de " + body.parent.localizedName : body.biome.label;
        }
        if(world == Planets.lumen) return "Lua de Quatia";
        return world == Planets.gargantua ? "Buraco negro" : "Crepuscular";
    }
}
