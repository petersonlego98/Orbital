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

/** Wall-module paint color picker dialog for TurretLoadoutDialog. */
final class TurretLoadoutWallTint{
    private TurretLoadoutWallTint(){}

    static void showPicker(Unit unit, Runnable onChanged, Runnable onRebuild){
        Seq<Color> palette = new Seq<>();
        for(WallMount mount : unit.wallMounts){
            if(mount == null || mount.block == null) continue;
            Color color = WallModuleAbility.materialColorOf(mount.block);
            if(!palette.contains(c -> c.equals(color))) palette.add(new Color(color));
        }

        BaseDialog dialog = new BaseDialog("@wall.color.title");
        dialog.cont.pane(p -> {
            p.top();
            p.add(Core.bundle.get("wall.color.hint")).color(Color.lightGray).wrap().width(460f)
                .pad(10f).center().row();
            Table grid = p.table().pad(6f).get();
            int count = 0;
            //the leftmost swatch restores each wall block's own material colour
            addSwatch(unit, onChanged, onRebuild, grid, dialog, null, Core.bundle.get("wall.color.original"));
            if(++count % 5 == 0) grid.row();
            for(Color color : palette){
                addSwatch(unit, onChanged, onRebuild, grid, dialog, color, tintName(color));
                if(++count % 5 == 0) grid.row();
            }
        }).grow().row();
        dialog.addCloseListener();
        dialog.show();
    }

    /** @return the localized name of the item carrying this material colour, or empty. */
    private static String tintName(Color color){
        for(Item item : content.items()){
            if(item.color.equals(color)) return item.localizedName;
        }
        return "";
    }

    /** One square of the colour palette. */
    private static void addSwatch(Unit unit, Runnable onChanged, Runnable onRebuild, Table grid, BaseDialog dialog, @Nullable Color color, String name){
        Cell<Table> swatchCell = grid.table(Styles.black6, b -> {
            b.margin(6f);
            b.image(Tex.whiteui).size(36f).color(color == null ? Color.lightGray : color);
        }).size(52f).pad(3f);
        swatchCell.tooltip(name);
        Table swatch = swatchCell.get();

        TurretLoadoutLayout.clickable(swatch, () -> {
            WallMount.sessionTint = color == null ? null : new Color(color);
            apply(unit, onChanged, onRebuild);
            dialog.hide();
        });
    }

    /** Applies the picked colour to every plate installed on this hull and refreshes the UI. */
    static void apply(Unit unit, Runnable onChanged, Runnable onRebuild){
        for(WallMount mount : unit.wallMounts){
            if(mount != null) mount.applyTint(WallMount.sessionTint);
        }
        onChanged.run();
        onRebuild.run();
    }
}
