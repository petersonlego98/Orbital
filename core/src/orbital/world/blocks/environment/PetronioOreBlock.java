package orbital.world.blocks.environment;

import arc.Events;
import arc.graphics.Color;
import orbital.game.EventType.Trigger;
import orbital.graphics.PetronioRenderer;
import orbital.type.Item;

/**
 * Expedition petronio variant. The chunks themselves are drawn like every ore (smaller than the
 * tile, sector floor showing through). The blinking colored border and the "Red T3"-style label
 * are drawn per frame by {@link PetronioRenderer} instead: floor drawing is baked into the chunk
 * cache, so anything time-based there would freeze instead of blinking.
 */
public class PetronioOreBlock extends OreBlock{
    public final Color petronioColor;
    /** English color word used in the proximity label ("Red T3"). */
    public final String labelWord;

    static{
        //same registration the dropped-module markers use in battle royale
        Events.run(Trigger.draw, PetronioRenderer::draw);
    }

    public PetronioOreBlock(Item ore, Color color, String labelWord){
        super(ore);
        this.petronioColor = color;
        this.labelWord = labelWord;
    }
}
