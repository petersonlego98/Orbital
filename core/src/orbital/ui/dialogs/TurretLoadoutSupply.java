package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.TextureRegion;
import arc.func.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.Blocks;
import orbital.content.WeaponModules;
import orbital.ctype.*;
import orbital.entities.abilities.StorageModuleAbility;
import orbital.entities.abilities.WallModuleAbility;
import orbital.entities.units.*;
import orbital.game.ModuleTiers;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.ui.fragments.HudFragment;
import orbital.world.*;
import orbital.world.blocks.defense.turrets.*;
import static orbital.Vars.*;
import static orbital.ui.dialogs.TurretLoadoutCatalog.*;

/** Live ammo, liquid, and energy supply bars for TurretLoadoutDialog. */
final class TurretLoadoutSupply{
    private TurretLoadoutSupply(){}

    static void build(Table table, Unit unit, Runnable onChanged, Runnable onRebuild){
        table.add(Core.bundle.get("module.supply.title")).color(Pal.accent).left().padTop(6f).row();

        table.table(Styles.grayPanel, panel -> {
            panel.left().margin(8f);

            ModuleSupply supply = unit.moduleSupply();

            //one picker per ammo pool: each turret kind draws only on its own resource, so a
            //picker exists while some installed module accepts that kind
            Seq<Item> items = unit.ammoItemOptions();
            Seq<Liquid> liquids = unit.ammoLiquidOptions();

            if(!items.isEmpty()){
                panel.add(Core.bundle.get("module.supply.ammo.short")).color(Color.lightGray)
                    .left().fontScale(0.9f).padBottom(2f).row();
                panel.add(resourcePicker(unit, onChanged, onRebuild, items, supply.item)).left().padBottom(6f).row();
            }

            //the liquid group sits in its own space, after a separator: the two pickers read
            //as separate decisions, not as one long row of buttons
            if(!liquids.isEmpty()){
                if(!items.isEmpty()){
                    panel.image().color(Pal.accent).height(2f).growX().padBottom(8f).row();
                }
                panel.add(Core.bundle.get("module.supply.liquid.short")).color(Color.lightGray)
                    .left().fontScale(0.9f).padBottom(2f).row();
                panel.add(resourcePicker(unit, onChanged, onRebuild, liquids, supply.liquid)).left().padBottom(8f).row();
            }

            float barHeight = DesktopLayout.s(23f);
            if(supply.ammoCapacity > 0f) panel.add(ammoBar(unit)).growX().height(barHeight).padBottom(6f).row();
            if(supply.liquidCapacity > 0f) panel.add(liquidBar(unit)).growX().height(barHeight).padBottom(6f).row();
            panel.add(energyBar(unit)).growX().height(barHeight).row();
        }).growX().padBottom(8f).row();

        table.image().color(Pal.accent).height(3f).growX().padBottom(4f).row();
    }

    /**
     * <p>The checked state is set once, when the button is built, and never re-evaluated per
     * frame: the pickers are rebuilt whenever the loadout or the resource changes, so a live
     * provider would only repeat the same assignment - and any repeated re-assignment shows
     * up on screen as flicker.</p>
     */
    private static <T extends UnlockableContent> Table resourcePicker(Unit unit, Runnable onChanged, Runnable onRebuild, Seq<T> resources, UnlockableContent chosen){
        Table pick = new Table();
        pick.left();

        int index = 0;
        for(UnlockableContent resource : resources){
            if(index > 0 && index % 5 == 0) pick.row();
            index++;
            boolean active = chosen == resource;
            pick.button(resourceIcon(resource), Styles.clearTogglei, () -> {
                unit.moduleSupply().setResource(resource);
                unit.refreshModuleSupply();
                onChanged.run();
                onRebuild.run();
            }).size(44f).checked(active)
                .tooltip(resource.localizedName).pad(3f);
        }

        return pick;
    }

    /**
     * @return the icon of a resource for the picker: its own sprite when the atlas carries
     * one, and a flat swatch of the resource's colour otherwise. Liquids have no guaranteed UI
     * sprite - {@code liquid-<name>-ui} may not be packed - so without the fallback their
     * buttons would be invisible and the liquid pool would look unselectable.
     */
    private static Drawable resourceIcon(UnlockableContent resource){
        if(resource.uiIcon != null && resource.uiIcon.found()){
            return new TextureRegionDrawable(resource.uiIcon);
        }

        Color color = resource instanceof Item item ? item.color
            : resource instanceof Liquid liquid && liquid.barColor != null ? liquid.barColor
            : resource instanceof Liquid liquid ? liquid.color
            : Color.gray;
        return tinted(Tex.whiteui, color);
    }

    /** @return the hull's item-ammo bar, coloured by the chosen item. */
    private static Bar ammoBar(Unit unit){
        ModuleSupply supply = unit.moduleSupply();
        return new Bar(
            () -> Core.bundle.format("module.supply.ammo", itemName(supply.item), (int)supply.ammo, (int)supply.ammoCapacity),
            supply::ammoColor,
            supply::ammoFraction);
    }

    /** @return the hull's liquid bar, coloured by the chosen liquid. */
    private static Bar liquidBar(Unit unit){
        ModuleSupply supply = unit.moduleSupply();
        return new Bar(
            () -> Core.bundle.format("module.supply.liquid", itemName(supply.liquid), (int)supply.liquidAmount, (int)supply.liquidCapacity),
            supply::liquidColor,
            supply::liquidFraction);
    }

    /** @return the hull's energy bar. */
    private static Bar energyBar(Unit unit){
        ModuleSupply supply = unit.moduleSupply();
        return new Bar(
            () -> Core.bundle.format("module.supply.energy", (int)supply.energy, (int)supply.energyCapacity),
            supply::energyColor,
            supply::energyFraction);
    }

    /** @return the localized name of an ammo resource, or the "none" placeholder. */
    private static String itemName(@Nullable UnlockableContent resource){
        return resource == null ? text("@module.supply.none") : resource.localizedName;
    }

}
