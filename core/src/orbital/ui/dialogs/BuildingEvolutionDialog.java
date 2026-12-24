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
import orbital.game.BuildingGroup;
import orbital.game.BuildingLevels;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.*;
import orbital.world.blocks.defense.*;
import orbital.world.blocks.defense.turrets.*;
import orbital.world.blocks.production.Drill;
import orbital.world.blocks.production.GenericCrafter;
import orbital.world.blocks.production.InterplanetaryDrill;
import orbital.world.blocks.production.Separator;
import orbital.world.blocks.units.UnitFactory;
import orbital.world.meta.Stat;

import static orbital.Vars.*;

/**
 * Construction evolution screen, the building counterpart of the module research dialog.
 *
 * <p>Both screens share the same structure: the dark panel, the cyan frames and the {@code framed}
 * boxes come from {@link ResearchDialog}, the whole card rectangle opens the building's detail and
 * the upgrade footer is one big framed button holding the required items and the evolve action.
 * Escape/hardware back closes the dialog. The first screen lists one card per block type the
 * player owns (with the number of copies) and the second screen evolves that whole group at once:
 * see {@link BuildingGroup} for how mixed levels converge and how the group is paid.</p>
 */
public class BuildingEvolutionDialog extends BaseDialog{
    /** Ticks between checks of the open screen; groups are never rescanned every frame. */
    private static final float refreshTicks = 30f;

    private float contentWidth;
    private ScrollPane.ScrollPaneStyle paneStyle;
    private @Nullable BuildingGroup selected;
    private @Nullable ScrollPane listPane;
    private String signature = "";
    private float refreshTimer;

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
            refreshTimer += Time.delta;
            if(refreshTimer < refreshTicks) return;
            refreshTimer = 0f;
            //destroyed buildings, finished timers and new resources redraw the screen, but only
            //when something visible changed, so a long list keeps its scroll position
            if(selected != null){
                selected.refresh();
                if(selected.count() == 0) selected = null;
                if(!currentSignature().equals(signature)) rebuild();
            }else if(!currentSignature().equals(signature)){
                float scroll = listPane == null ? 0f : listPane.getScrollY();
                rebuild();
                if(listPane != null){
                    listPane.layout();
                    listPane.setScrollYForce(scroll);
                }
            }
        });
    }

    @Override
    public Dialog show(){
        selected = null;
        rebuild();
        return super.show();
    }

    /** @return the groups the list shows: one per block type with a copy still below the maximum. */
    private Seq<BuildingGroup> listedGroups(){
        return BuildingGroup.collect(player.team()).select(g -> !g.maxed());
    }

    private String currentSignature(){
        if(selected != null) return "detail|" + selected.signature();
        StringBuilder out = new StringBuilder("list");
        for(BuildingGroup group : listedGroups()) out.append('|').append(group.signature());
        return out.toString();
    }

    /** Rebuilds the list or the detail view, exactly as the module menu does. */
    private void rebuild(){
        if(selected != null){
            selected.refresh();
            if(selected.count() == 0) selected = null;
        }
        refreshTimer = 0f;
        contentWidth = ResearchLayout.contentWidth();
        cont.clear();
        listPane = null;
        cont.background(TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.panel));
        cont.top().left();
        if(selected == null) buildList();
        else buildDetail();
    }

    /** Lists one card per block type the player can evolve, with the number of copies. */
    private void buildList(){
        Seq<BuildingGroup> groups = listedGroups();
        StringBuilder sig = new StringBuilder("list");
        for(BuildingGroup group : groups) sig.append('|').append(group.signature());
        signature = sig.toString();

        listPane = cont.pane(paneStyle, pane -> {
            pane.top().left();
            float u = DesktopLayout.scale();
            Table header = new Table();
            header.left();
            header.add("@building.level.evolution").style(Styles.outlineLabel).color(ResearchDialog.cyan).left();
            header.add().growX();
            float closeSize = DesktopLayout.s(44f);
            header.button(Icon.cancel, Styles.clearNonei, this::hide).size(closeSize).tooltip("@close")
                .get().resizeImage(closeSize * 0.62f);
            DesktopLayout.scaleLabels(header, u);
            pane.add(header).width(contentWidth).padBottom(DesktopLayout.s(8f)).row();

            if(groups.isEmpty()){
                pane.add("@building.level.none").left().padTop(DesktopLayout.s(8f)).fontScale(u);
                return;
            }

            int columns = gridColumns();
            float pad = DesktopLayout.s(5f);
            float cardWidth = contentWidth / columns - pad * 2f;
            float cardHeight = DesktopLayout.active() ? DesktopLayout.s(154f) : 162f;
            Table grid = new Table();
            grid.left();
            int index = 0;
            for(BuildingGroup group : groups){
                grid.add(buildingCard(group)).size(cardWidth, cardHeight).pad(pad).left();
                if(++index % columns == 0) grid.row();
            }
            if(index % columns != 0) grid.row();
            pane.add(grid).width(contentWidth).left().row();
        }).grow().with(pane -> pane.setScrollingDisabled(true, false)).get();
    }

    private int gridColumns(){
        if(!DesktopLayout.active()) return 2;
        return Mathf.clamp((int)(contentWidth / DesktopLayout.s(220f)), 2, 5);
    }

    /** @return the level text of a group: the lowest level, plus the range when copies differ. */
    static String levelText(BuildingGroup group){
        return group.lowestLevel == group.highestLevel
            ? Core.bundle.format("building.level.label", group.lowestLevel, BuildingLevels.maxLevel)
            : Core.bundle.format("building.level.range", group.lowestLevel, group.highestLevel, BuildingLevels.maxLevel);
    }

    /** @return one block-type row; the whole rectangle opens the group's information. */
    private Stack buildingCard(BuildingGroup group){
        Table card = new Table(ResearchDialog.framed(
            TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
        //the whole body must be touchable, not only its icon
        card.touchable = Touchable.childrenOnly;
        card.top().left();
        card.defaults().left();
        card.margin(DesktopLayout.s(8f));

        Image icon = new Image(new TextureRegionDrawable(group.block.uiIcon));
        icon.setScaling(Scaling.fit);
        icon.touchable = Touchable.disabled;

        Table top = new Table();
        top.left();
        top.add(icon).size(DesktopLayout.s(52f));
        top.add().growX();
        if(group.badge()){
            top.add(Styles.newBadge()).right().top();
        }
        card.add(top).growX().row();

        card.add(blockName(group.block) + " [lightgray]\u00d7" + group.count())
            .left().top().growX().wrap().labelAlign(Align.topLeft)
            .height(DesktopLayout.s(62f)).padTop(DesktopLayout.s(4f)).row();
        card.add().growY().row();
        card.add(levelText(group)).right().growX().color(Color.lightGray);
        DesktopLayout.scaleLabels(card, DesktopLayout.scale());

        //an invisible layer above the whole card catches every tap, including the gaps
        final boolean[] pressed = {false};
        Element hit = new Element(){
            @Override
            public void draw(){
                if(pressed[0] && !Core.input.isTouched()) pressed[0] = false;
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
            public void pan(InputEvent event, float x, float y, float deltaX, float deltaY){
                pressed[0] = false;
                super.pan(event, x, y, deltaX, deltaY);
            }

            @Override
            public void tap(InputEvent event, float x, float y, int count, KeyCode button){
                pressed[0] = false;
                selected = group;
                rebuild();
            }
        });
        hit.addListener(new InputListener(){
            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer){
                pressed[0] = false;
            }
        });
        Stack stack = new Stack();
        stack.add(card);
        stack.add(hit);
        return stack;
    }

    private static String blockName(Block block){
        return block.localizedName == null ? block.name : block.localizedName;
    }

    /** Replaces the list with the group detail view. Top bar and upgrade footer are fixed. */
    private void buildDetail(){
        BuildingGroup group = selected;
        signature = "detail|" + group.signature();

        float u = DesktopLayout.scale();
        float barPad = DesktopLayout.s(6f);
        float barButtonWidth = DesktopLayout.active() ? DesktopLayout.s(170f) : 0f;
        Table bar = new Table();
        bar.left();
        bar.button("@research.detail.back", Icon.left, () -> {
            selected = null;
            rebuild();
        }).left().pad(barPad).height(DesktopLayout.s(48f)).minWidth(barButtonWidth);
        bar.add().growX();
        if(group.targetCount > 0 && !net.active()){
            bar.button(Core.bundle.format("batch.next", orbital.game.EvolutionBatch.next(group.targetLevel)),
                () -> new EvolutionBatchDialog(group, this::rebuild).show()).height(DesktopLayout.s(48f))
                .pad(DesktopLayout.s(4f)).minWidth(DesktopLayout.active() ? DesktopLayout.s(220f) : 0f);
        }
        bar.button("@research.detail.close", Icon.cancel, this::hide).right().pad(barPad).height(DesktopLayout.s(48f))
            .minWidth(barButtonWidth);
        DesktopLayout.scaleLabels(bar, u);
        cont.add(bar).growX().row();

        if(DesktopLayout.active()){
            float sideWidth = Mathf.clamp(contentWidth * 0.33f, 430f, 560f);
            float infoWidth = contentWidth - sideWidth - DesktopLayout.s(26f);
            cont.table(body -> {
                body.top().left();
                body.pane(paneStyle, pane -> {
                    pane.top().left();
                    pane.margin(DesktopLayout.s(8f));
                    pane.add(headCard()).width(infoWidth).row();
                    pane.add(infoBox(infoWidth)).left().width(infoWidth).padTop(DesktopLayout.s(10f)).row();
                }).grow().with(pane -> pane.setScrollingDisabled(true, false));

                body.pane(paneStyle, pane -> {
                    pane.top().left();
                    pane.margin(DesktopLayout.s(8f));
                    float inner = sideWidth - DesktopLayout.s(16f);
                    pane.add(statusCard(inner)).width(inner).row();
                    pane.add(upgradePanel(inner)).width(inner).padTop(DesktopLayout.s(10f)).row();
                }).width(sideWidth).growY().with(pane -> pane.setScrollingDisabled(true, false));
            }).grow().pad(DesktopLayout.s(4f)).row();
        }else{
            cont.pane(paneStyle, pane -> {
                pane.top().left();
                pane.margin(DesktopLayout.s(8f));
                pane.add(headCard()).width(contentWidth).row();
                pane.add(statusCard(contentWidth)).width(contentWidth).padTop(DesktopLayout.s(8f)).row();
                pane.add(infoBox(contentWidth)).left().width(contentWidth).padTop(DesktopLayout.s(10f)).row();
            }).grow().with(pane -> pane.setScrollingDisabled(true, false)).row();

            Table footer = new Table();
            footer.margin(DesktopLayout.s(4f));
            footer.add(upgradePanel(contentWidth)).growX();
            cont.add(footer).growX();
        }
    }

    private Table headCard(){
        BuildingGroup group = selected;
        float u = DesktopLayout.scale();
        Table head = new Table();
        head.left();
        Image icon = new Image(new TextureRegionDrawable(group.block.uiIcon));
        icon.setScaling(Scaling.fit);
        if(mobile) head.add(icon).size(72f).padRight(10f);
        else head.add(icon).size(DesktopLayout.s(72f)).padRight(DesktopLayout.s(10f));
        head.table(info -> {
            info.left();
            info.add(blockName(group.block) + " \u00d7" + group.count())
                .style(Styles.outlineLabel).color(ResearchDialog.cyan).left().row();
            info.add(levelText(group)).color(Color.lightGray).left().row();

            //green gain preview, only while there is a next level
            if(group.targetLevel > 0){
                Color gainColor = Color.valueOf("8dff9bff");
                Label gain = new Label(this::gainText);
                gain.setFontScale(0.9f);
                gain.setColor(gainColor);
                info.add(gain).left().padTop(DesktopLayout.s(3f));
            }
        }).growX();
        DesktopLayout.scaleLabels(head, u);

        Table card = new Table(ResearchDialog.framed(
            TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
        card.left();
        card.margin(DesktopLayout.s(10f));
        card.add(head).growX();
        return card;
    }

    private Table statusCard(float width){
        BuildingGroup group = selected;
        float u = DesktopLayout.scale();
        Table status = new Table();
        status.top().left();

        //which copies this evolution raises; copies already evolving are left out
        String scope = group.targetCount > 0
            ? Core.bundle.format("building.level.group.scope", group.targetCount, group.count(), group.targetLevel, group.targetLevel + 1)
            : Core.bundle.get("building.level.group.busy");
        if(group.evolvingCount > 0 && group.targetCount > 0){
            scope += "\n" + Core.bundle.format("building.level.group.evolvingcount", group.evolvingCount);
        }
        float inner = width - DesktopLayout.s(20f);
        status.add(scope).color(Color.lightGray).wrap().width(inner).left().fontScale(u).row();

        Building sample = group.evolvingSample;
        if(sample != null){
            if(sample.evolveUntil > sample.evolveTarget){
                status.add(Core.bundle.format("batch.running", sample.evolveUntil)).left().fontScale(u).padTop(DesktopLayout.s(4f)).row();
            }
            status.add(new Bar(
                () -> Core.bundle.format("building.level.evolving", sample.level, sample.evolveTarget),
                () -> ResearchDialog.cyan,
                () -> Math.max(0f, sample.evolutionProgress())
            )).width(inner).height(DesktopLayout.s(18f)).padTop(DesktopLayout.s(4f)).row();
        }

        Table card = new Table(ResearchDialog.framed(
            TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
        card.top().left();
        card.margin(DesktopLayout.s(10f));
        card.add(status).growX();
        return card;
    }

    private Table infoBox(float width){
        BuildingGroup group = selected;
        //the same information the game shows when inspecting a block, in the module's frame
        Table infoBox = new Table(ResearchDialog.framed(
            TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
        infoBox.left();
        infoBox.margin(DesktopLayout.s(8f));
        infoBox.setClip(true);
        Floatf<Item> mineral = null;
        int level = level();
        if(group.block instanceof Drill drill){
            float gain = BuildingLevels.speedMultiplier(level + 1) - BuildingLevels.speedMultiplier(level);
            mineral = item -> 60f / drill.getDrillTime(item) * drill.size * drill.size * gain;
        }
        new ContentInfoDialog().buildInfo(infoBox, group.block, width - DesktopLayout.s(80f), false,
            mineral, statGains(), statScales(), BuildingLevels.damageMultiplier(level + 1), level);
        return infoBox;
    }

    private Stack upgradePanel(float width){
        BuildingGroup group = selected;
        float u = DesktopLayout.scale();
        //one framed button holding the resource bar, required items and the upgrade action
        Table upgrade = new Table(ResearchDialog.framed(
            TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
        upgrade.left();
        upgrade.defaults().left();
        upgrade.margin(DesktopLayout.s(10f));
        addRequirements(upgrade, width - DesktopLayout.s(20f));

        if(group.badge()){
            upgrade.add(Styles.newBadge()).left().padTop(DesktopLayout.s(4f)).row();
        }

        Label action = new Label(() ->
            Core.bundle.get("research.modules.upgrade") + "\n"
            + Core.bundle.format("research.detail.time",
                UI.formatTime(BuildingLevels.evolutionDuration(level() + 1) * 60f)));
        action.setStyle(Styles.outlineLabel);
        action.setAlignment(Align.center);
        upgrade.add(action).center().growX().padTop(DesktopLayout.s(4f)).row();

        //the cached group decides the color: no rescan of the map on every frame
        upgrade.update(() -> action.setColor(group.canEvolve() ? Color.white : Color.gray));
        DesktopLayout.scaleLabels(upgrade, u);

        Stack button = new Stack();
        button.add(upgrade);
        Element hit = new Element();
        hit.touchable = Touchable.enabled;
        hit.addListener(new ElementGestureListener(){
            @Override
            public void tap(InputEvent event, float x, float y, int count, KeyCode key){
                //atomic: checks the total, charges once and starts every timer, or does nothing
                if(group.evolve() > 0){
                    rebuild();
                }else if(group.targetCount > 0){
                    ConstructionCost.warn(ConstructionCost.missingText(group.missing()));
                }
            }
        });
        button.add(hit);
        return button;
    }

    /** @return the level the next evolution starts from (the lowest idle copy). */
    private int level(){
        return selected == null ? 1 : selected.displayLevel();
    }

    /**
     * Adds the next level's required items: one shared cost for the block type, with the
     * amounts the core cannot cover in red and a red line naming what is missing.
     */
    private void addRequirements(Table table, float width){
        BuildingGroup group = selected;
        table.add("@research.detail.requirements").style(Styles.outlineLabel).color(ResearchDialog.cyan).left().row();
        ItemStack[] unit = group.unitCost();
        if(group.targetCount <= 0 || unit.length == 0){
            table.add(group.targetCount > 0 ? "@building.level.free" : "@building.level.group.busy").color(Color.lightGray).left().wrap().growX().padTop(DesktopLayout.s(4f)).row();
            return;
        }
        for(ItemStack stack : unit){
            int total = stack.amount;
            Label name = new Label(() -> {
                Building core = player.core();
                boolean enough = core != null && core.items.get(stack.item) >= total;
                return stack.item.emoji() + " " + stack.item.localizedName + " "
                    + (enough ? "[lightgray]" : "[scarlet]") + ResearchDialog.full(total);
            });
            name.setFontScale(0.85f);
            name.setAlignment(Align.left);
            name.setWrap(true);
            name.setWidth(DesktopLayout.active() ? Math.max(120f, width) : Math.min(180f, width));
            table.add(name).color(Color.lightGray).left().growX().padTop(DesktopLayout.s(2f)).row();
        }
        Label missing = new Label(() -> group.canEvolve() ? "" : ConstructionCost.missingText(group.missing()));
        missing.setFontScale(0.85f);
        missing.setWrap(true);
        missing.setColor(Color.scarlet);
        missing.visible(() -> !group.canEvolve() && group.targetCount > 0);
        table.add(missing).left().growX().padTop(DesktopLayout.s(4f)).row();
    }

    /** @return the next-level gain of the building's main attribute, like the module menu. */
    private String gainText(){
        Block block = selected.block;
        int level = level();
        float factor;
        String attribute;
        if(block instanceof Drill){
            factor = BuildingLevels.speedMultiplier(level + 1) / BuildingLevels.speedMultiplier(level);
            attribute = Core.bundle.get("research.modules.category.mining");
        }else if(block instanceof Turret || block instanceof ShockwaveTower || block instanceof PointDefenseTurret
            || block instanceof TractorBeamTurret || block instanceof ShockMine){
            factor = BuildingLevels.damageMultiplier(level + 1) / BuildingLevels.damageMultiplier(level);
            attribute = Core.bundle.get("stat.damage");
        }else if(block instanceof ForceProjector || block instanceof ShieldWall){
            factor = BuildingLevels.healthMultiplier(level + 1) / BuildingLevels.healthMultiplier(level);
            attribute = Core.bundle.get("stat.shieldhealth");
        }else if(block instanceof GenericCrafter || block instanceof Separator){
            factor = BuildingLevels.speedMultiplier(level + 1) / BuildingLevels.speedMultiplier(level);
            attribute = Core.bundle.get("stat.output");
        }else if(block instanceof InterplanetaryDrill drill){
            return "+" + (drill.restoration(level + 1) - drill.restoration(level)) + " " + Core.bundle.get("stat.recharge");
        }else if(block instanceof UnitFactory factory && factory.unitCapPerLevel > 0){
            return Core.bundle.format("factory.unitcap.perlevel", factory.unitCapPerLevel);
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
        int level = level();
        float health = block.health * (BuildingLevels.healthMultiplier(level + 1) - BuildingLevels.healthMultiplier(level));
        float capacity = BuildingLevels.capacityMultiplier(level + 1) - BuildingLevels.capacityMultiplier(level);
        float damage = BuildingLevels.damageMultiplier(level + 1) - BuildingLevels.damageMultiplier(level);
        float tempo = BuildingLevels.speedMultiplier(level + 1) - BuildingLevels.speedMultiplier(level);
        float range = BuildingLevels.rangeMultiplier(level + 1) - BuildingLevels.rangeMultiplier(level);

        final float weaponDamage;
        {
            float value = 0f;
            if(block instanceof Turret){
                try{ value = TurretWeapon.of(block).bullet.damage; }catch(Exception ignored){}
            }else if(block instanceof ShockwaveTower tower){
                value = tower.bulletDamage;
            }else if(block instanceof PointDefenseTurret turret){
                value = turret.bulletDamage;
            }else if(block instanceof TractorBeamTurret turret){
                value = turret.damage * 60f;
            }
            weaponDamage = value;
        }
        return stat -> switch(stat.name){
            case "health" -> health;
            case "shieldHealth" -> block instanceof ForceProjector force ? force.shieldHealth
                * (BuildingLevels.healthMultiplier(level + 1) - BuildingLevels.healthMultiplier(level))
                : block instanceof ShieldWall wall ? wall.shieldHealth
                * (BuildingLevels.healthMultiplier(level + 1) - BuildingLevels.healthMultiplier(level)) : 0f;
            case "itemCapacity" -> block.itemCapacity * capacity;
            case "liquidCapacity" -> block.liquidCapacity * capacity;
            case "damage", "bulletDamage" -> weaponDamage * damage;
            case "reload" -> block instanceof ReloadTurret turret ? 60f / turret.reload * tempo
                : block instanceof ShockwaveTower tower ? 60f / tower.reload * tempo : 0f;
            case "recharge" -> block instanceof InterplanetaryDrill drill ? drill.restoration(level + 1) - drill.restoration(level) : 0f;
            case "shootRange", "range" -> block instanceof BaseTurret turret ? turret.range * range / tilesize : 0f;
            default -> 0f;
        };
    }

    /** @return current-level multipliers applied to the displayed stat values. */
    private Floatf<Stat> statScales(){
        return BuildingLevels.statScales(selected == null ? null : selected.block, level());
    }
}