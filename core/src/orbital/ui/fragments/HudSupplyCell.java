package orbital.ui.fragments;

import arc.Core;
import arc.func.*;
import arc.graphics.Color;
import arc.scene.ui.Label;
import arc.scene.ui.layout.Table;
import arc.util.Nullable;
import orbital.ctype.UnlockableContent;
import orbital.gen.Unit;
import orbital.type.ModuleSupply;
import orbital.ui.*;

/** Shared resource panel for the unit selected in the classic or touch HUD. */
final class HudSupplyCell extends Table{
    private final ShieldHealth shield = new ShieldHealth();
    private final Unit unit;
    private boolean showingShield;

    HudSupplyCell(Unit unit){
        this.unit = unit;
        background(TechUI.cell);
        rebuild(shield.read(unit));
        update(() -> {
            // Damage changes the meter, only gaining or losing a shield changes the layout.
            boolean visible = shield.read(unit);
            if(visible != showingShield) rebuild(visible);
        });
    }

    private void rebuild(boolean withShield){
        clearChildren();
        showingShield = withShield;
        ModuleSupply supply = unit.moduleSupply();
        poolRow("ammo", supply::ammoColor, supply::ammoFraction,
            () -> amount(supply.ammo, supply.ammoCapacity),
            Core.bundle.format("module.supply.ammo", resourceName(supply.item), (int)supply.ammo, (int)supply.ammoCapacity));
        poolRow("liquid", supply::liquidColor, supply::liquidFraction,
            () -> amount(supply.liquidAmount, supply.liquidCapacity),
            Core.bundle.format("module.supply.liquid", resourceName(supply.liquid), (int)supply.liquidAmount, (int)supply.liquidCapacity));
        poolRow("energy", supply::energyColor, supply::energyFraction,
            () -> amount(supply.energy, supply.energyCapacity),
            Core.bundle.format("module.supply.energy", (int)supply.energy, (int)supply.energyCapacity));
        if(withShield){
            poolRow("shield", shield::color, shield::fraction, shield::amount, Core.bundle.get("stat.shieldhealth"));
        }
    }

    private void poolRow(String pool, Prov<Color> tint, Floatp fraction, Prov<CharSequence> value, String tip){
        float top = getChildren().isEmpty() ? 5f : 3f;
        add("@module.supply." + pool + ".short").style(Styles.outlineLabel).fontScale(0.6f)
            .color(Color.lightGray).left().padLeft(8f).padTop(top);
        add(new TechUI.Meter(fraction, tint)).name("hud-" + pool).growX().height(8f)
            .padTop(top).padLeft(6f).tooltip(tip);
        Label reading = new Label(value.get());
        reading.setFontScale(0.75f);
        // Arc keeps one update callback. Refresh the text and tint together.
        reading.update(() -> {
            reading.setText(value.get());
            reading.setColor(tint.get());
        });
        // Reserve a common column so dropping below 1000 does not stretch all four meters.
        add(reading).minWidth(showingShield ? 90f : 0f).left().padLeft(4f).padRight(6f).padTop(top).row();
    }

    private static String amount(float value, float capacity){
        return (int)value + "/" + (int)capacity;
    }

    private static String resourceName(@Nullable UnlockableContent resource){
        return resource == null ? Core.bundle.get("module.supply.none") : resource.localizedName;
    }
}
