package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.core.*;
import orbital.game.BuildingLevels;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.ui.*;
import orbital.world.*;

import static orbital.Vars.*;

/**
 * Construction evolution screen, the building counterpart of the module research dialog.
 *
 * <p>Like the module menu, the close control lives in the header, the footer stays empty and
 * Escape/hardware back closes the dialog. Levels belong to placed buildings, so the first
 * screen lists the player's buildings and the second screen shows one building's data and
 * upgrade action.</p>
 */
public class BuildingEvolutionDialog extends BaseDialog{
    private final Table body = new Table();
    private @Nullable Building selected;
    private boolean wasEvolving;

    public BuildingEvolutionDialog(){
        super("@building.level.evolution");
        //upgrades keep running while the player reads the data
        shouldPause = false;
        cont.top();

        cont.table(header -> {
            header.top().left();
            header.add("@building.level.evolution").style(Styles.outlineLabel).left();
            header.add().growX();
            header.button(Icon.cancel, Styles.clearNonei, this::hide).size(44f).tooltip("@close");
        }).growX().row();

        cont.add(body).grow();
        addCloseListener();

        update(() -> {
            if(selected != null && wasEvolving && !selected.evolving){
                wasEvolving = false;
                rebuild();
            }
        });
    }

    @Override
    public Dialog show(){
        selected = null;
        rebuild();
        return super.show();
    }

    private void rebuild(){
        body.clear();
        body.top().left().margin(10f);
        if(selected == null || !selected.isValid()){
            buildList();
        }else{
            buildDetail();
        }
    }

    /** Lists placed buildings the player can evolve. */
    private void buildList(){
        Seq<Building> buildings = new Seq<>();
        if(Groups.build != null){
            for(Building build : Groups.build){
                if(build == null || !build.interactable(player.team())) continue;
                if(build.level >= BuildingLevels.maxLevel) continue;
                buildings.add(build);
            }
        }

        if(buildings.isEmpty()){
            body.add("@building.level.none").left().padTop(8f);
            return;
        }

        int index = 0;
        for(Building build : buildings){
            Table card = new Table(TurretLoadoutDialog.tinted(Tex.whiteui, Pal.accent));
            card.left();
            ImageButton icon = new ImageButton(new TextureRegionDrawable(build.block.uiIcon), Styles.clearNonei);
            icon.clicked(() -> {
                selected = build;
                wasEvolving = build.evolving;
                rebuild();
            });
            card.add(icon).size(40f).padRight(6f);
            card.add(build.block.localizedName == null ? build.block.name : build.block.localizedName)
                .left().growX();
            card.add(Core.bundle.format("building.level.label", build.level, BuildingLevels.maxLevel))
                .right().padLeft(6f);
            body.add(card).growX().padBottom(4f).row();
            index++;
        }
    }

    /** Shows one building's stats, cost and upgrade action. */
    private void buildDetail(){
        Table bar = new Table();
        bar.left();
        bar.button("@research.detail.back", Icon.left, () -> {
            selected = null;
            rebuild();
        }).left().pad(4f);
        bar.add().growX();
        body.add(bar).growX().row();

        body.add(selected.block.localizedName == null ? selected.block.name : selected.block.localizedName)
            .style(Styles.outlineLabel).left().padTop(4f).row();
        body.add(Core.bundle.format("building.level.label", selected.level, BuildingLevels.maxLevel))
            .color(Color.lightGray).left().row();

        if(selected.evolving){
            body.add(new Bar(
                () -> Core.bundle.format("building.level.evolving", selected.level, selected.evolveTarget),
                () -> Pal.accent,
                () -> Math.max(0f, selected.evolutionProgress())
            )).growX().height(18f).padTop(4f).row();
        }

        Table info = new Table();
        new ContentInfoDialog().buildInfo(info, selected.block, Math.max(200f, body.getWidth() - 20f), false);
        body.add(info).growX().top().row();

        boolean done = selected.level >= BuildingLevels.maxLevel;
        boolean can = BuildingLevels.canUpgrade(selected, player.team());
        ImageButton upgrade = new ImageButton(Icon.upOpen, Styles.clearNonei);
        upgrade.setDisabled(done || !can);
        upgrade.clicked(() -> {
            if(BuildingLevels.upgrade(selected, player.team())){
                wasEvolving = true;
                rebuild();
            }
        });
        body.add(upgrade).size(44f).left().padTop(6f);
        body.add(Core.bundle.format("building.level.upgrade", BuildingLevels.costString(selected))
            + "\n" + Core.bundle.format("research.detail.time",
                UI.formatTime(BuildingLevels.evolutionDuration(selected.level + 1) * 60f)))
            .color(done || !can ? Color.gray : Color.white).left().padLeft(8f).row();
    }
}
