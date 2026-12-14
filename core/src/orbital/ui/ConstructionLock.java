package orbital.ui;

import arc.scene.event.Touchable;
import arc.scene.ui.layout.Table;
import orbital.game.CampaignConstruction;
import orbital.gen.Icon;
import orbital.graphics.Pal;
import orbital.world.Block;

/** A non-interactive overlay so the card and its information button still receive taps. */
public final class ConstructionLock{
    private ConstructionLock(){}

    public static Table overlay(Block block, float size){
        Table layer = new Table();
        layer.touchable = Touchable.disabled;
        layer.bottom().left();
        layer.image(Icon.lock).size(size).pad(3f).color(Pal.accent);
        layer.visible(() -> CampaignConstruction.locked(block));
        return layer;
    }
}
