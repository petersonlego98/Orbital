package orbital.ui;

import orbital.game.CampaignConstruction;
import orbital.type.ItemStack;
import orbital.world.Block;

import static orbital.Vars.*;

public final class ConstructionCost{
    private ConstructionCost(){}

    public static String line(ItemStack stack){
        int cost = Math.round(stack.amount * state.rules.buildCostMultiplier);
        int have = CampaignConstruction.available(stack.item);
        String color = have >= cost ? "[white]" : "[scarlet]";
        return stack.item.emoji() + " " + stack.item.localizedName + " " + color + have + "[]/" + cost;
    }

    public static String summary(Block block){
        StringBuilder text = new StringBuilder(block.localizedName);
        for(ItemStack stack : block.requirements) text.append('\n').append(line(stack));
        return text.toString();
    }
}
