package orbital.ui.dialogs;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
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
import orbital.type.*;
import orbital.ui.*;
import orbital.world.*;
import orbital.world.blocks.defense.*;
import orbital.world.blocks.defense.turrets.*;
import orbital.world.blocks.production.Drill;
import orbital.world.blocks.units.UnitFactory.UnitFactoryBuild;
import orbital.world.meta.Stat;

import static orbital.Vars.*;

/**
 * Construction evolution screen, the building counterpart of the module research dialog.
 *
 * <p>Both screens share the same structure: the dark panel, the cyan frames and the {@code framed}
 * boxes come from {@link ResearchDialog}, the whole card rectangle opens the building's detail and
 * the upgrade footer is one big framed button holding the required items and the evolve action.
 * Escape/hardware back closes the dialog. Levels belong to placed buildings, so the first screen
 * lists the player's buildings and the second screen shows one building's data and upgrade action.</p>
 */
public class BuildingEvolutionDialog extends BaseDialog{
    private float contentWidth;
    private ScrollPane.ScrollPaneStyle paneStyle;
    private @Nullable Building selected;
    private boolean wasEvolving;

    public BuildingEvolutionDialog(){
        super("@building.level.evolution");
        //upgrades keep running while the player reads the data
        shouldPause = false;

        paneStyle = new ScrollPane.ScrollPaneStyle(Styles.smallPane);
        paneStyle.vScroll = Styles.none;
        paneStyle.vScrollKnob = Styles.none;
        paneStyle.hScroll = Styles.none;
        paneStyle.hScrollKnob = Styles.none;

        addCloseListener();
        onResize(this::rebuild);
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

    /** Rebuilds the list or the detail view, exactly as the module menu does. */
    private void rebuild(){
        if(selected != null && !selected.isValid()) selected = null;
        contentWidth = Core.scene.getWidth() / Scl.scl(1f) - 60f;
        cont.clear();
        cont.background(TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.panel));
        cont.top().left();
        if(selected == null) buildList();
        else buildDetail();
    }

    /** Lists placed buildings the player can evolve. */
    private void buildList(){
        cont.pane(paneStyle, pane -> {
            pane.top().left();
            Table header = new Table();
            header.left();
            header.add("@building.level.evolution").style(Styles.outlineLabel).color(ResearchDialog.cyan).left();
            header.add().growX();
            header.button(Icon.cancel, Styles.clearNonei, this::hide).size(44f).tooltip("@close");
            pane.add(header).width(contentWidth).padBottom(8f).row();

            Seq<Building> buildings = new Seq<>();
            if(Groups.build != null){
                for(Building build : Groups.build){
                    if(build == null || !build.interactable(player.team())) continue;
                    if(build.level >= BuildingLevels.maxLevel) continue;
                    buildings.add(build);
                }
            }

            if(buildings.isEmpty()){
                pane.add("@building.level.none").left().padTop(8f);
                return;
            }

            for(Building build : buildings){
                pane.add(buildingCard(build)).width(contentWidth).padBottom(4f).row();
            }
        }).grow().with(pane -> pane.setScrollingDisabled(true, false));
    }

    /** @return one building row; the whole rectangle opens the building's information. */
    private Stack buildingCard(Building build){
        Table card = new Table(ResearchDialog.framed(
            TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
        //the whole body must be touchable, not only its icon
        card.touchable = Touchable.childrenOnly;
        card.left();
        card.defaults().left();
        card.margin(5f);

        Image icon = new Image(new TextureRegionDrawable(build.block.uiIcon));
        icon.setScaling(Scaling.fit);
        icon.touchable = Touchable.disabled;
        card.add(icon).size(42f).padRight(4f);

        card.add(build.block.localizedName == null ? build.block.name : build.block.localizedName)
            .left().growX().wrap();
        if(build instanceof UnitFactoryBuild factory ? factory.canLevelUp() : BuildingLevels.canUpgrade(build, player.team())){
            card.add(Styles.newBadge()).right().padLeft(6f);
        }
        card.add(Core.bundle.format("building.level.label", build.level, BuildingLevels.maxLevel))
            .right().color(Color.lightGray).padLeft(6f);

        //an invisible layer above the whole card catches every tap, including the gaps
        final boolean[] pressed = {false};
        Element hit = new Element(){
            @Override
            public void draw(){
                if(pressed[0]){
                    Draw.color(ResearchDialog.cyan, 0.25f);
                    Fill.rect(x, y, width, height);
                    Draw.reset();
                }
            }
        };
        hit.touchable = Touchable.enabled;
        hit.addListener(new ElementGestureListener(){
            @Override
            public void touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                pressed[0] = true;
                super.touchDown(event, x, y, pointer, button);
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                pressed[0] = false;
                super.touchUp(event, x, y, pointer, button);
            }

            @Override
            public void tap(InputEvent event, float x, float y, int count, KeyCode button){
                selected = build;
                wasEvolving = build.evolving;
                rebuild();
            }
        });
        Stack stack = new Stack();
        stack.add(card);
        stack.add(hit);
        return stack;
    }

    /** Replaces the list with the building detail view. Top bar and upgrade footer are fixed. */
    private void buildDetail(){
        Table bar = new Table();
        bar.left();
        bar.button("@research.detail.back", Icon.left, () -> {
            selected = null;
            rebuild();
        }).left().pad(6f);
        bar.add().growX();
        bar.button("@research.detail.close", Icon.cancel, this::hide).right().pad(6f);
        cont.add(bar).growX().row();

        cont.pane(paneStyle, pane -> {
            pane.top().left();
            pane.margin(8f);

            Table head = new Table();
            head.left();
            Image icon = new Image(new TextureRegionDrawable(selected.block.uiIcon));
            icon.setScaling(Scaling.fit);
            head.add(icon).size(72f).padRight(10f);
            head.table(info -> {
                info.left();
                info.add(selected.block.localizedName == null ? selected.block.name : selected.block.localizedName)
                    .style(Styles.outlineLabel).color(ResearchDialog.cyan).left().row();
                info.add(Core.bundle.format("building.level.label", selected.level, BuildingLevels.maxLevel))
                    .color(Color.lightGray).left().row();

                //green gain preview, only while there is a next level
                if(selected.level < BuildingLevels.maxLevel){
                    Color gainColor = Color.valueOf("8dff9bff");
                    Label gain = new Label(this::gainText);
                    gain.setFontScale(0.9f);
                    gain.setColor(selected.evolving ? gainColor.cpy().a(0.55f) : gainColor);
                    info.add(gain).left().padTop(3f);
                }
            }).growX();
            pane.add(head).width(contentWidth).row();

            if(selected.evolving){
                pane.add(new Bar(
                    () -> Core.bundle.format("building.level.evolving", selected.level, selected.evolveTarget),
                    () -> ResearchDialog.cyan,
                    () -> Math.max(0f, selected.evolutionProgress())
                )).width(contentWidth).height(18f).padTop(4f).row();
            }

            //the same information the game shows when inspecting a block, in the module's frame
            Table infoBox = new Table(ResearchDialog.framed(
                TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
            infoBox.left();
            infoBox.margin(8f);
            infoBox.setClip(true);
            Floatf<Item> mineral = null;
            if(selected.block instanceof Drill drill){
                float gain = BuildingLevels.speedMultiplier(selected.level + 1) - BuildingLevels.speedMultiplier(selected.level);
                mineral = item -> 60f / drill.getDrillTime(item) * drill.size * drill.size * gain;
            }
            new ContentInfoDialog().buildInfo(infoBox, selected.block, contentWidth - 80f, false,
                mineral, statGains(), statScales(), BuildingLevels.damageMultiplier(selected.level + 1));
            pane.add(infoBox).left().width(contentWidth).padTop(10f).row();
        }).grow().with(pane -> pane.setScrollingDisabled(true, false)).row();

        Table footer = new Table();
        footer.margin(4f);
        //one framed button holding the resource bar, required items and the upgrade action
        Table upgrade = new Table(ResearchDialog.framed(
            TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
        upgrade.left();
        upgrade.defaults().left();
        upgrade.margin(8f);
        addRequirements(upgrade);

        if(selected instanceof UnitFactoryBuild factory ? factory.canLevelUp() : BuildingLevels.canUpgrade(selected, player.team())){
            upgrade.add(Styles.newBadge()).left().row();
        }

        Label action = new Label(() ->
            Core.bundle.get("research.modules.upgrade") + "\n"
            + Core.bundle.format("research.detail.time",
                UI.formatTime(BuildingLevels.evolutionDuration(selected.level + 1) * 60f)));
        action.setStyle(Styles.outlineLabel);
        action.setAlignment(Align.center);
        upgrade.add(action).center().growX().padTop(4f).row();

        upgrade.update(() -> action.setColor(
            selected.level >= BuildingLevels.maxLevel
            || selected.evolving
            || !BuildingLevels.canUpgrade(selected, player.team()) ? Color.gray : Color.white));

        Stack button = new Stack();
        button.add(upgrade);
        Element hit = new Element();
        hit.touchable = Touchable.enabled;
        hit.addListener(new ElementGestureListener(){
            @Override
            public void tap(InputEvent event, float x, float y, int count, KeyCode key){
                if(selected.level >= BuildingLevels.maxLevel || selected.evolving) return;
                if(BuildingLevels.upgrade(selected, player.team())){
                    wasEvolving = true;
                    rebuild();
                }
            }
        });
        button.add(hit);
        footer.add(button).growX().padTop(6f);
        cont.add(footer).growX();
    }

    /** Adds the next level's required items, exactly like the module menu does. */
    private void addRequirements(Table table){
        table.add("@research.detail.requirements").style(Styles.outlineLabel).color(ResearchDialog.cyan).left().row();
        ItemStack[] cost = BuildingLevels.upgradeCost(selected.block, selected.level + 1);
        if(cost.length == 0){
            table.add("@building.level.free").color(Color.lightGray).left().row();
            return;
        }
        for(ItemStack stack : cost){
            Label name = new Label(stack.item.emoji() + " " + stack.item.localizedName
                + " x" + ResearchDialog.full(stack.amount));
            name.setFontScale(0.85f);
            name.setAlignment(Align.left);
            name.setWrap(true);
            name.setWidth(Math.min(180f, contentWidth - 40f));
            table.add(name).color(Color.lightGray).left().growX().row();
        }
    }

    /** @return the next-level gain of the building's main attribute, like the module menu. */
    private String gainText(){
        Block block = selected.block;
        int level = selected.level;
        float factor;
        String attribute;
        if(block instanceof Drill){
            factor = BuildingLevels.speedMultiplier(level + 1) / BuildingLevels.speedMultiplier(level);
            attribute = Core.bundle.get("research.modules.category.mining");
        }else if(block instanceof Turret){
            factor = BuildingLevels.damageMultiplier(level + 1) / BuildingLevels.damageMultiplier(level);
            attribute = Core.bundle.get("stat.damage");
        }else if(block.itemCapacity > 0 || block.liquidCapacity > 0){
            factor = BuildingLevels.capacityMultiplier(level + 1) / BuildingLevels.capacityMultiplier(level);
            attribute = Core.bundle.get(block.itemCapacity > 0 ? "stat.itemcapacity" : "stat.liquidcapacity");
        }else{
            factor = BuildingLevels.healthMultiplier(level + 1) / BuildingLevels.healthMultiplier(level);
            attribute = Core.bundle.get("stat.health");
        }
        return "+" + Mathf.round((factor - 1f) * 100f) + "% " + attribute;
    }

    /** @return green absolute gains for the stats shown in the info panel. */
    private Floatf<Stat> statGains(){
        Block block = selected.block;
        int level = selected.level;
        float health = block.health * (BuildingLevels.healthMultiplier(level + 1) - BuildingLevels.healthMultiplier(level));
        float capacity = BuildingLevels.capacityMultiplier(level + 1) - BuildingLevels.capacityMultiplier(level);
        float damage = BuildingLevels.damageMultiplier(level + 1) - BuildingLevels.damageMultiplier(level);
        float tempo = BuildingLevels.speedMultiplier(level + 1) - BuildingLevels.speedMultiplier(level);

        final float weaponDamage;
        {
            float value = 0f;
            if(block instanceof Turret){
                try{ value = TurretWeapon.of(block).bullet.damage; }catch(Exception ignored){}
            }
            weaponDamage = value;
        }
        return stat -> switch(stat.name){
            case "health" -> health;
            case "shieldHealth" -> block instanceof ForceProjector force ? force.shieldHealth
                * (BuildingLevels.healthMultiplier(level + 1) - BuildingLevels.healthMultiplier(level)) : 0f;
            case "itemCapacity" -> block.itemCapacity * capacity;
            case "liquidCapacity" -> block.liquidCapacity * capacity;
            case "damage", "bulletDamage" -> weaponDamage * damage;
            case "reload" -> block instanceof ReloadTurret turret ? 60f / turret.reload * tempo : 0f;
            default -> 0f;
        };
    }

    /** @return current-level multipliers applied to the displayed stat values. */
    private Floatf<Stat> statScales(){
        int level = selected.level;
        return stat -> switch(stat.name){
            case "health", "shieldHealth" -> BuildingLevels.healthMultiplier(level);
            case "itemCapacity", "liquidCapacity", "ammoCapacity" -> BuildingLevels.capacityMultiplier(level);
            case "damage", "bulletDamage" -> BuildingLevels.damageMultiplier(level);
            case "reload", "drillSpeed" -> BuildingLevels.speedMultiplier(level);
            default -> 1f;
        };
    }
}