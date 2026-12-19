package orbital.ui.fragments;

import arc.*;
import arc.graphics.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.game.*;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.ui.*;
import orbital.world.meta.*;

import static orbital.Vars.*;

/**
 * Compact status of one of the player's buildings, shown after tapping it.
 *
 * <p>The desktop palette shows this through its hover box ({@link PlacementFragment}), but a touch
 * screen has no hover and the compact Android HUD does not build that palette at all, so tapping a
 * building only opened its configuration. This panel fills that gap: icon, name, level, the
 * block's own bars (health, items, liquids, power, progress) and a one-line state.</p>
 *
 * <p>It sits on the screen half away from the building, so the configuration popup (below the
 * building) and the inventory popup (above it) stay uncovered, and only its own box takes touches.
 * The input handler calls {@link #show(Building)} from the place where a building tap is resolved;
 * the panel closes on a tap elsewhere, with its X, when the configuration popup of the same
 * building closes, or when the building dies.</p>
 */
public class BuildingStatusFragment{
    private final Table panel = new Table();
    private @Nullable Building build;
    /** Whether the configuration popup of the shown building was open, to close together with it. */
    private boolean configOpen;
    private final Rect own = new Rect(), other = new Rect();

    public void build(Group parent){
        panel.name = "building-status";
        panel.visible = false;
        panel.touchable = Touchable.enabled;
        parent.addChild(panel);
        panel.update(this::updatePanel);

        Events.on(WorldLoadEvent.class, e -> hide());
        Events.on(ResetEvent.class, e -> hide());
    }

    /**
     * @return whether the panel serves this layout. The classic palette already shows the same
     * data in its hover box, so the panel stays out of its way there.
     */
    public static boolean enabled(){
        return HudFragment.compactHudActive() || BattleRoyaleMode.active() || !BuildMenuPreference.oldMenuEnabled();
    }

    /** Shows {@code tapped} when it is one of the player's buildings; any other tap closes the panel. */
    public void show(@Nullable Building tapped){
        if(tapped == null || !tapped.isValid() || tapped.team != player.team() || !enabled() || state.isMenu()){
            hide();
            return;
        }
        //normal own buildings use the unified popup in BlockConfigFragment; this panel is only
        //the fallback when that popup is suppressed (for example a rule forcing configure closed)
        if(tapped.shouldShowConfigure(player) && !tapped.shouldHideConfigure(player)){
            hide();
            return;
        }
        if(tapped == build && panel.visible) return;
        build = tapped;
        configOpen = false;
        rebuild();
        panel.visible = true;
    }

    public void hide(){
        build = null;
        configOpen = false;
        panel.visible = false;
        panel.clearChildren();
    }

    public boolean isShown(){
        return panel.visible && build != null;
    }

    public @Nullable Building shown(){
        return build;
    }

    private void rebuild(){
        Building b = build;
        panel.clearChildren();
        panel.background(Styles.black9);
        panel.margin(6f);
        float width = Math.min(300f, Core.scene.getWidth() / Scl.scl(1f) - 24f);

        panel.table(head -> {
            head.left();
            head.image(b.block.getDisplayIcon(b.tile)).scaling(Scaling.fit).size(36f);
            head.table(info -> {
                info.left();
                info.add(b.block.getDisplayName(b.tile), Styles.outlineLabel).left().wrap().growX().row();
                info.label(() -> Core.bundle.format("building.level.label", b.level, BuildingLevels.maxLevel))
                    .color(Color.lightGray).fontScale(0.8f).left();
            }).growX().padLeft(6f);
            head.button(Icon.cancel, Styles.clearNonei, this::hide).size(36f).top().right();
        }).width(width).row();

        //the block's own bars: health, items, liquids, power, progress
        panel.table(bars -> {
            bars.defaults().growX().height(18f).pad(2f);
            b.displayBars(bars);
        }).width(width).padTop(2f).row();

        Table evolve = new Table();
        evolve.add(new Bar(() -> Core.bundle.format("building.level.evolving", b.level, b.evolveTarget),
            () -> Pal.accent, () -> Math.max(0f, b.evolutionProgress()))).growX().height(18f).pad(2f);
        evolve.visible(() -> b.evolving);
        panel.add(evolve).width(width).row();

        panel.label(() -> stateText(b)).fontScale(0.85f).wrap().width(width).left().padTop(2f);
        panel.pack();
    }

    /** @return the one-line state: evolving, disabled, working, full, no power or missing input. */
    public static String stateText(Building b){
        if(b.evolving){
            return "[accent]" + Core.bundle.format("building.status.evolving", b.level, b.evolveTarget);
        }
        //a unit factory knows exactly why it stopped: limit, exit, power or items
        if(b instanceof orbital.world.blocks.units.UnitFactory.UnitFactoryBuild factory){
            String reason = factory.stallReason();
            return reason == null ? "[#" + BlockStatus.active.color + "]" + Core.bundle.get("building.status.working") : "[scarlet]" + reason;
        }
        BlockStatus status = b.status();
        if(status == BlockStatus.logicDisable || !b.enabled){
            return "[#" + BlockStatus.logicDisable.color + "]" + Core.bundle.get("building.status.disabled");
        }
        //blocks that consume nothing (walls, conveyors) have no working state to report
        if(!b.block.hasConsumers) return "";
        return switch(status){
            case active -> "[#" + status.color + "]" + Core.bundle.get("building.status.working");
            //a launch pad that consumes nothing is charged and waiting for the player, not clogged
            case noOutput -> b.block instanceof orbital.world.blocks.campaign.LaunchPad ?
                "[#" + BlockStatus.active.color + "]" + Core.bundle.get("building.status.ready") :
                "[#" + status.color + "]" + Core.bundle.get("building.status.full");
            case noInput -> "[#" + status.color + "]" + Core.bundle.get(noPower(b) ? "building.status.nopower" : "building.status.noinput");
            default -> "[lightgray]" + Core.bundle.get("building.status.idle");
        };
    }

    /** @return whether the building stopped because its power supply, or its own battery charge, is empty. */
    static boolean noPower(Building b){
        return b.block.consPower != null && b.power != null && b.power.status <= 0.001f;
    }

    private void updatePanel(){
        Building b = build;
        if(b == null) return;
        //closes when the building dies, changes owner or the layout no longer uses the panel
        if(!b.isValid() || b.team != player.team() || !enabled() || state.isMenu() || !ui.hudfrag.shown()){
            hide();
            return;
        }
        //a tap outside that closes the building's popup closes this panel too
        boolean configNow = control.input.config.isShown() && control.input.config.getSelected() == b;
        if(configOpen && !configNow){
            hide();
            return;
        }
        configOpen = configNow;
        //arming a block to place means the player moved on
        if(control.input.block != null){
            hide();
            return;
        }
        place(b);
    }

    /** Puts the panel on the screen half away from the building, clear of its config and inventory popups. */
    private void place(Building b){
        panel.pack();
        float w = panel.getWidth(), h = panel.getHeight();
        float sw = Core.scene.getWidth() - Core.scene.marginLeft - Core.scene.marginRight;
        float sh = Core.scene.getHeight() - Core.scene.marginBottom - Core.scene.marginTop;
        float x = (sw - w) / 2f;
        //bottom band sits above the bottom HUD buttons; the upper band just above the middle
        float low = Scl.scl(96f), high = Math.max(low, Math.min(sh - h - Scl.scl(8f), sh * 0.58f));
        Vec2 at = Core.input.mouseScreen(b.x, b.y);
        boolean buildingUp = at.y - Core.scene.marginBottom > sh / 2f;
        float first = buildingUp ? low : high, second = buildingUp ? high : low;
        float top = Math.max(low, sh - h - Scl.scl(8f));
        float y = first, best = overlap(x, first, w, h);
        for(float candidate : new float[]{second, top}){
            float covered = overlap(x, candidate, w, h);
            if(covered < best){
                best = covered;
                y = candidate;
            }
        }
        panel.setPosition(x, y);
    }

    /** @return how much area of the panel at (x, y) would cover the config or inventory popups or the command tablet. */
    private float overlap(float x, float y, float w, float h){
        own.set(x, y, w, h);
        float total = 0f;
        total += overlap(control.input.config.table);
        total += overlap(control.input.inv.table);
        total += overlap(ui.hudfrag.commandTablet());
        return total;
    }

    private float overlap(Element element){
        if(element == null || !element.visible || element.parent == null) return 0f;
        Vec2 pos = element.localToStageCoordinates(Tmp.v1.set(0f, 0f));
        other.set(pos.x - Core.scene.marginLeft, pos.y - Core.scene.marginBottom, element.getWidth(), element.getHeight());
        if(!own.overlaps(other)) return 0f;
        float ox = Math.min(own.x + own.width, other.x + other.width) - Math.max(own.x, other.x);
        float oy = Math.min(own.y + own.height, other.y + other.height) - Math.max(own.y, other.y);
        return Math.max(0f, ox) * Math.max(0f, oy);
    }
}
