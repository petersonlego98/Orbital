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

/**
 * Read/write turret loadout for one selected unit.
 *
 * <p>The dialog is an equipment screen in the familiar mould: a fixed strip of
 * <b>dorsal slots</b> at the top - the squares that mirror the hull's mount points - and
 * the scrolling catalogue below. A free slot shows a {@code +} square; clicking it arms it,
 * and the next module clicked in the catalogue lands in that slot. A module can also be
 * dragged straight onto a free slot, and a mounted module dragged off its square to be
 * removed. Native hardpoints are locked boxes that cannot be moved.</p>
 *
 * <p>The catalogue is split into collapsible category sections - tier for weapon modules,
 * footprint for turrets, effect for support modules - so a long list can be folded away.
 * Every card carries the same three lines - <b>name, role, footprint</b> - with the verbose
 * budget numbers in the tooltip, repeated mounts collapsed into one row with a count badge,
 * and the footprint color on the usual green/yellow/red scale.</p>
 */
public class TurretLoadoutDialog extends BaseDialog{
    private Table list;
    /** the scrolling catalogue pane, kept to restore its offset across rebuilds */
    private @Nullable ScrollPane pane;
    /** pane width the current layout was built from, or -1 when it came from the estimate */
    private float builtForPaneWidth = -1f;
    /** the scrolling slot rail, kept to open every visit at the top of the rail */
    private @Nullable ScrollPane rail;
    /** fixed slot rail on the right of the dialog; never scrolls */
    private Table slots;
    private @Nullable Unit unit;
    private Runnable changed = () -> {};
    /** dorsal slot the next catalogue pick goes into, -1 when none is armed */
    private int armedSlot = -1;
    /** card metrics, refreshed on every rebuild because they depend on the screen width */
    private float cardWidth, btnSize, imgSize, cardMinHeight, nameLineHeight, roleLineHeight;
    /** side of the small (i) affordance in a module card's corner. */
    private static final float infoIconSize = 24f;
    /** the slot boxes, in slot order, so a drag can highlight the one under the pointer */
    private final Seq<Table> slotBoxes = new Seq<>();
    /** slots the catalogue can no longer fill, in slot order; kept so a repaint restores them */
    private boolean[] lockedSlots = {};
    /** trailing spacer that pads a short rail to the viewport height (see the rail update) */
    private @Nullable Cell<Element> railSpacer;
    /** slot highlighted by the drag in progress, -1 when none */
    private int hoverSlot = -1;
    /** colour selector group (swatch + button); visible only while a wall plate is installed */
    private @Nullable Table colorPick;
    /** which half of the module catalogue is being shown; {@link CatalogFilter#all} shows both */
    private CatalogFilter filter = CatalogFilter.all;
    /** research tier shown by the catalogue; {@link ModuleTiers#all} keeps every tier */
    private int tierFilter = ModuleTiers.all;

    /** On Android the two columns become two screens: sockets first, catalogue after a +. */
    private boolean slotsView = true;
    private @Nullable Table columns;

    /** Catalogue filter selected in the module menu. */
    private enum CatalogFilter{
        all,
        weapons,
        support,
        /** Drills only: the mining category has its own tab beside weapons and support. */
        drills
    }

    /**
     * @return whether the sockets and the catalogue are shown as separate screens. A horizontal
     * touch screen has room for both columns side by side, as on desktop.
     */
    private static boolean splitScreens(){
        return mobile && !HudFragment.compactWide();
    }

    /** @return whether the catalogue should show only filters and module grids. */
    private static boolean minimalCatalogue(){
        return mobile;
    }

    public TurretLoadoutDialog(){
        super("@turret.loadout.title");
        cont.top();

        //header with the plate colour selector, pinned to the top right of the menu: one pick
        //colours every plate already installed on the hull and every plate mounted afterwards.
        //The selector only exists while a wall plate is on the hull - its options come from
        //the plates that are installed
        cont.table(header -> {
            header.top().right();
            //close is always reachable; back only exists on the catalogue screen of the split
            //Android layout, where it returns to the sockets instead of closing the dialog
            float headerSize = DesktopLayout.s(44f);
            header.button(Icon.cancel, Styles.clearNonei, this::hide).size(headerSize).tooltip("@close")
                .get().resizeImage(headerSize * 0.62f);
            header.button(Icon.left, Styles.clearNonei, this::back)
                .size(headerSize).visible(() -> splitScreens() && !slotsView).tooltip("@back")
                .get().resizeImage(headerSize * 0.62f);

            //The picker's contents are built BEFORE it is added to the header. A cell added with
            //an empty Table is measured 0x0, and adding children afterwards does not invalidate
            //the parent layout - the picker then stays at zero size no matter what, which is why
            //the button never showed up.
            Table pick = new Table();
            pick.left();

            Image swatch = new Image(Tex.whiteui);
            pick.add(swatch).size(DesktopLayout.s(26f)).padRight(DesktopLayout.s(8f));
            swatch.update(() -> swatch.setColor(WallMount.sessionTint != null
                ? WallMount.sessionTint : Color.lightGray));

            float fillSize = DesktopLayout.s(48f);
            pick.button(Icon.fill, Styles.clearNonei, this::showWallColorPicker).size(fillSize)
                .tooltip(Core.bundle.get("wall.color.select")).get().resizeImage(fillSize * 0.6f);

            header.add().growX();
            colorPick = pick;
            header.add(colorPick).top().right();

            //The visibility toggle is driven from the header, which is always visible.
            //Element.update() only executes from Element.act(), and Group.act() skips invisible
            //children - so an actor that hides itself from inside its own update callback
            //deadlocks: it hides once and the callback never runs again, which is why the
            //picker stayed invisible under every condition. Driving it from the always-visible
            //header keeps evaluating the condition every frame.
            header.update(() -> {
                boolean show = unit != null && unit.wallMounts != null && unit.wallMounts.length > 0;
                if(colorPick.visible != show){
                    colorPick.visible = show;
                    colorPick.invalidateHierarchy();
                }
            });
        }).growX().row();

        //the dialog is split in two columns: the scrolling catalogue on the left and the fixed
        //slot rail on the right, which fills the empty area beside the module grid
        columns = new Table();
        columns.left();
        //the menu may never be taller than the screen: on a phone the rail alone - slots, anchors
        //and the supply panel - runs past the display, and a centred menu taller than the stage
        //is clipped at both ends, which hid the title at the top and the anchors at the bottom
        cont.add(columns).grow()
            .maxHeight(Core.scene.getHeight() - Core.scene.marginTop - Core.scene.marginBottom
                - Scl.scl(140f)).row();
        pane = columns.pane(t -> list = t).grow().scrollX(false).get();
        //the rail scrolls in its own column: it is a stack that grows with the loadout, and it
        //must not push the menu off the top of the screen. The pane is the rail plus the room the
        //scrollbar takes, and the pane's own table is left-aligned: a widget wider than the pane
        //would otherwise be centred inside it and stick out of both sides.
        rail = columns.pane(t -> t.left().add(slots = new Table()).growX().top().left()).growY()
            .width(slotWidth() + railScrollWidth()).scrollX(false).get();
        //a short loadout is shorter than the rail viewport, and the pane then leaves the
        //content floating mid-pane; the spacer row added at the end of rebuildSlots pads the
        //rail to exactly the viewport height (the rail itself is top-aligned), pinning the
        //slots to the top on every screen size without making the pane scrollable
        rail.update(() -> {
            if(slots != null && railSpacer != null){
                float base = slots.getPrefHeight() - railSpacer.prefHeight();
                railSpacer.height(Math.max(0f, rail.getHeight() - base));
            }
        });

        //the bottom row is intentionally empty: close and back live in the header only
        addCloseListener();
        applyView();
    }

    /**
     * Shows only the sockets or only the catalogue on Android. The ScrollPanes are reused, so
     * their contents and scroll offsets survive every switch; the desktop keeps both columns.
     */
    private void applyView(){
        if(columns == null || pane == null || rail == null) return;
        columns.clearChildren();
        if(!splitScreens()){
            columns.add(pane).grow();
            columns.add(rail).growY().width(slotWidth() + railScrollWidth());
        }else if(slotsView){
            columns.add(rail).grow();
        }else{
            columns.add(pane).grow();
        }
        columns.invalidateHierarchy();
    }

    /** Header Back: returns to the sockets on the catalogue screen, closes the dialog otherwise. */
    private void back(){
        if(splitScreens() && !slotsView){
            slotsView = true;
            applyView();
        }else{
            hide();
        }
    }

    /** Opens the catalogue from a socket; a mining anchor starts on the drills filter. */
    private void openCatalogue(boolean support, SupportModuleCategory category){
        if(!android) return;
        filter = support
            ? (category == SupportModuleCategory.mining ? CatalogFilter.drills : CatalogFilter.support)
            : CatalogFilter.all;
        slotsView = false;
        rebuild();
        applyView();
    }

    /** width of the slot column on the right, from the module grid's right edge to the menu edge */
    private static float slotWidth(){
        return mobile ? 340f : Mathf.clamp(Core.graphics.getWidth() * 0.34f, 380f, 620f);
    }

    /**
     * @return the width the rail's own vertical scrollbar takes out of its pane. The rail content
     * is sized for {@link #slotWidth()}, so the pane has to be that much wider: without it the
     * scrollbar squeezed the rail and the pane's table centred what no longer fitted, which is
     * what made the whole rail look shifted out of its column.
     */
    private static float railScrollWidth(){
        try{
            ScrollPane.ScrollPaneStyle style = Core.scene.getStyle(ScrollPane.ScrollPaneStyle.class);
            if(style != null && style.vScroll != null) return Math.max(style.vScroll.getMinWidth(), 4f);
        }catch(Throwable ignored){
        }
        return 24f;
    }

    /**
     * @return the width the catalogue content can occupy, in <b>cell units</b> - the units that
     * {@code width()}, {@code size()} and {@code pad()} expect.
     *
     * <p>The scene is sized in raw pixels, but arc's {@code Cell.scl()} is {@code Scl.scl()}:
     * every explicit cell size is multiplied by the UI scale when it is laid out. Measuring the
     * pane in pixels and handing that number straight to {@code width()} therefore scales it
     * twice - four cards become ~Scl times wider than the pane, the content table outgrows the
     * screen, and the whole dialog is clipped on both sides (first card on the left, paragraph
     * on the right). Dividing by Scl here puts both sides in the same unit.</p>
     *
     * <p>The pane's viewport, not the content table, is the reference: a wrapped label without
     * an explicit width keeps its single-line preferred width and inflates that table past the
     * pane.</p>
     */
    private float cataloguePaneWidth(){
        float raw = pane != null && pane.getWidth() > 1f
            ? pane.getWidth() - railScrollWidth()
            : catalogueWidth();
        return Math.max(100f, raw / Scl.scl(1f));
    }

    /** @return a safe width in cell units for a wrapping label inside the catalogue column. */
    private float textWidth(){
        return Math.max(100f, cataloguePaneWidth() - 24f);
    }

    public void show(Unit unit, Runnable changed){
        this.unit = unit;
        this.changed = changed;
        armedSlot = -1;
        //the equipment screen always opens on the full catalogue; a filter left from the last
        //unit would hide half the modules the player came to see
        filter = CatalogFilter.all;
        //Android opens on the sockets: that is the screen the player came here to inspect
        slotsView = true;
        //the menu opens at its beginning: the offset still in the pane belongs to the loadout
        //the player left behind, and starting mid-catalogue hid the hull name, the budget line
        //and the first heading under the top edge
        if(pane != null) pane.setScrollYForce(0f);
        //the rail scrolls on its own now, so it opens at the slots too: a rail left where the
        //player left it hid the dorsal slots and the native hardpoints
        if(rail != null) rail.setScrollYForce(0f);
        applyView();
        rebuild();
        show();
        //the pane width is only known once it is laid out, so the grid is rebuilt with the
        //real width on the next frame - this keeps the rows aligned to the column edges
        Core.app.post(() -> {
            if(isShown()) rebuild();
        });
        //the post above still runs before the first layout, so both rebuilds work from the
        //screen estimate; act() below fires the one built from the pane's measured width
        builtForPaneWidth = -1f;
    }

    @Override
    public void act(float delta){
        super.act(delta);
        //the rebuilds scheduled from show() run before the pane is ever laid out, so on phones
        //the card grid and the wrapped paragraphs are built from the fallback estimate - screen
        //minus rail - which overshoots the dialog because it ignores the title and button rows.
        //Once the pane reports its real width, rebuild from it. Rotation and split-screen
        //resizes change the width and retrigger the same path. Desktop is left alone: its
        //estimate already matches the pane.
        if(mobile && isShown() && pane != null && pane.getWidth() > 1f
            && !Mathf.equal(pane.getWidth(), builtForPaneWidth)){
            builtForPaneWidth = pane.getWidth();
            rebuild();
        }
    }

    /**
     * Rebuilds both columns.
     *
     * <p>Rebuilding clears the catalogue, which would normally throw the reader back to the
     * top of the list every time a module is mounted, removed or switched. The scroll position
     * is therefore saved before and restored after, so adding a module never moves the page
     * under the player's cursor.</p>
     */
    private void rebuild(){
        float keep = scrollPosition();
        list.clearChildren();
        slots.clearChildren();
        slots.left().top();
        slots.defaults().left().pad(4f);
        list.top().left().margin(12f);
        slotBoxes.clear();
        hoverSlot = -1;

        if(unit == null) return;

        lockedSlots = new boolean[unit.type.turretSlots.size];
        rebuildSlots();

        UnitType type = unit.type;

        boolean minimal = minimalCatalogue();
        if(!minimal){
            list.add(type.localizedName).style(Styles.outlineLabel).left().padBottom(4f).row();
            //wall plates share this budget, so the line reads turrets + plates against the total
            list.add(Core.bundle.format("turret.loadout.budget",
                (int)(unit.loadoutCost() + unit.wallLoadoutCost()), (int)type.dorsalBudget(),
                unit.mountedTurrets() + unit.wallMounts.length, type.turretSlots.size))
                .color(Color.lightGray).left().padBottom(6f).row();
            list.image().color(Pal.accent).height(3f).growX().padBottom(8f).row();
            list.add("@turret.loadout.categories").style(Styles.outlineLabel).left().padBottom(4f).row();
        }
        rebuildFilters();

        if(filter == CatalogFilter.all || filter == CatalogFilter.weapons){
            if(!minimal){
                list.image().color(Pal.accent).height(3f).growX().padTop(10f).padBottom(8f).row();
                list.add("@turret.loadout.installed").style(Styles.outlineLabel).left().padBottom(4f).row();
            }
            rebuildInstalled();

            if(!minimal){
                list.image().color(Pal.accent).height(3f).growX().padTop(10f).padBottom(8f).row();
                //both lines carry an explicit width: arc's wrap() keeps the single-line preferred
                //width, so on a narrow pane the text would inflate the content table
                list.label(() -> Core.bundle.format("turret.loadout.ammo", ammoText(unit))).color(Color.lightGray)
                    .left().width(textWidth()).wrap().padBottom(2f).row();
                list.add("@turret.loadout.ammo.rule").color(Color.lightGray).left().width(textWidth())
                    .wrap().padBottom(6f).row();
                heading("@turret.loadout.available", turretKeys());
            }
            rebuildTurretGrid();

            if(!minimal){
                list.image().color(Pal.accent).height(3f).growX().padTop(12f).padBottom(8f).row();
                heading("@weapon.module.available", weaponKeys());
                list.add("@weapon.module.hint").color(Color.lightGray).left().width(textWidth())
                    .wrap().padBottom(6f).row();
            }
            rebuildWeaponGrid();
        }

        if(filter == CatalogFilter.all || filter == CatalogFilter.support || filter == CatalogFilter.drills){
            //the drills tab is a category of its own: armour plates and the other support effects
            //stay in Suporte, so a player looking for a drill sees only drills here
            if(filter != CatalogFilter.drills){
                if(!minimal){
                    //wall plates come after the turret catalogue: the reader treats both as one budget
                    list.image().color(Pal.accent).height(3f).growX().padTop(12f).padBottom(8f).row();
                    heading("@support.loadout.available", wallKeys());
                    list.add("@support.category.armor.info").color(Color.lightGray).left().width(textWidth())
                        .wrap().padBottom(6f).row();
                }
                rebuildWallGrid();
            }

            if(!minimal){
                list.image().color(Pal.accent).height(3f).growX().padTop(12f).padBottom(8f).row();
                list.add("@support.loadout.installed").style(Styles.outlineLabel).left().padBottom(4f).row();
                //the HUD can switch modules off without reopening this dialog, so read live state
                list.label(() -> Core.bundle.get(supportStateKey())).color(Color.lightGray)
                    .left().width(textWidth()).wrap().padBottom(6f).row();
            }
            rebuildSupportInstalled();

            //a hull with an equivalent built-in effect owns it permanently; the desktop dialog
            //lists those locked rows, the minimal Android catalogue leaves them out
            if(!minimal && filter != CatalogFilter.drills && hasNativeSupport(unit.type)){
                list.add("@support.loadout.native").style(Styles.outlineLabel).left().padTop(10f).padBottom(4f).row();

                for(SupportModuleCategory category : SupportModuleCategory.values()){
                    if(!unit.type.hasNativeSupport(category)) continue;

                    list.table(Styles.grayPanel, row -> {
                        row.left().margin(6f);
                        row.image(nativeIcon(category).uiIcon).size(40f).padRight(10f).scaling(Scaling.fit);
                        row.add(Core.bundle.get("support.category." + category.name())).left().growX().ellipsis(false).wrap();
                        row.add("@support.loadout.fixed").color(Color.lightGray).padLeft(8f).padRight(8f);
                        row.image(Icon.lockSmall).size(24f).padLeft(8f).padRight(12f).get().setColor(Pal.gray);
                    }).growX().pad(3f).row();
                }

                list.add("@support.loadout.native.locked").color(Color.lightGray).left().width(textWidth())
                    .wrap().padBottom(4f).row();
            }

            if(!minimal){
                list.image().color(Pal.accent).height(3f).growX().padTop(12f).padBottom(8f).row();
                heading(filter == CatalogFilter.drills ? "@turret.loadout.filter.drills" : "@support.loadout.available",
                    filter == CatalogFilter.drills ? Seq.with("support-mining") : supportKeys());
                if(filter != CatalogFilter.drills){
                    list.add("@support.loadout.limit").color(Color.lightGray).left().width(textWidth())
                        .wrap().padBottom(6f).row();
                }
            }
            rebuildSupportGrid(filter == CatalogFilter.drills ? SupportModuleCategory.mining : null);
        }

        //restoring the offset keeps a mount or a section toggle from moving the page
        if(DesktopLayout.active()){
            DesktopLayout.scaleLabels(list, DesktopLayout.scale());
            DesktopLayout.scaleLabels(slots, DesktopLayout.scale());
        }
        restoreScroll(keep);
    }

    /**
     * The category bar: a big "show everything" button, then one button per module family.
     * Both category buttons narrow the same catalogue, so the large button is the way back.
     */
    private void rebuildFilters(){
        float allHeight = DesktopLayout.s(mobile ? 56f : 62f);

        list.button("@turret.loadout.filter.all", Icon.list, Styles.flatTogglet,
                () -> setFilter(CatalogFilter.all))
            .growX().height(allHeight).padBottom(DesktopLayout.s(4f))
            .update(button -> button.setChecked(filter == CatalogFilter.all)).row();

        list.table(row -> {
            row.defaults().growX().height(DesktopLayout.s(mobile ? 48f : 54f)).pad(DesktopLayout.s(2f));
            row.button("@turret.loadout.filter.weapons", Icon.turret, Styles.flatTogglet,
                    () -> setFilter(CatalogFilter.weapons))
                .update(button -> button.setChecked(filter == CatalogFilter.weapons));
            row.button("@turret.loadout.filter.support", Icon.defense, Styles.flatTogglet,
                    () -> setFilter(CatalogFilter.support))
                .update(button -> button.setChecked(filter == CatalogFilter.support));
            row.button("@turret.loadout.filter.drills", Icon.icons.get("production", Icon.cancel), Styles.flatTogglet,
                    () -> setFilter(CatalogFilter.drills))
                .update(button -> button.setChecked(filter == CatalogFilter.drills));
        }).growX().padBottom(4f).row();

        //research tiers are a second, independent filter: all five buttons stay visible so the
        //player can always see what a category offers at each tier, even when it has no entries
        list.table(row -> {
            row.defaults().height(DesktopLayout.s(mobile ? 38f : 42f)).pad(DesktopLayout.s(1f));
            ButtonGroup<TextButton> tiers = new ButtonGroup<>();
            row.button("@turret.loadout.tier.all", Styles.flatTogglet, () -> setTierFilter(ModuleTiers.all))
                .growX().group(tiers).update(b -> b.setChecked(tierFilter == ModuleTiers.all));
            for(int tier = ModuleTiers.min; tier <= ModuleTiers.max; tier++){
                int value = tier;
                row.button(ModuleTiers.label(tier), Styles.flatTogglet, () -> setTierFilter(value))
                    .growX().group(tiers).update(b -> b.setChecked(tierFilter == value));
            }
        }).growX().padBottom(4f).row();
    }

    /**
     * Switches the research tier. Clicking the selected tier again clears the filter, so there is
     * always a way back without hunting for a separate button.
     */
    private void setTierFilter(int value){
        int next = tierFilter == value ? ModuleTiers.all : value;
        if(tierFilter == next) return;
        tierFilter = next;
        if(pane != null) pane.setScrollYForce(0f);
        rebuild();
    }

    /** Switches the catalogue filter; mounting a module keeps the chosen category. */
    private void setFilter(CatalogFilter value){
        if(filter == value) return;
        filter = value;
        //the filtered catalogue is shorter, so the old offset would open it mid-way
        if(pane != null) pane.setScrollYForce(0f);
        rebuild();
    }

    /**
     * Puts the catalogue back where it was. The value is applied immediately and re-clamped
     * on the next frame, because the pane is only laid out after the rebuild returns and the
     * content may have grown (new module) or shrunk (removed one).
     */
    private void restoreScroll(float offset){
        if(pane == null) return;
        pane.setScrollYForce(offset);
        float applied = offset;
        Core.app.post(() -> {
            if(pane != null && isShown()) pane.setScrollYForce(Mathf.clamp(applied, 0f, Math.max(0f, pane.getMaxY())));
        });
    }

    /** @return the catalogue's scroll offset, saved while the list is rebuilt. */
    private float scrollPosition(){
        return pane == null ? 0f : pane.getScrollY();
    }

    /**
     * The fixed slot strip: dorsal turret slots, the hull's native hardpoints, and the
     * support anchors. It mirrors what is mounted on the unit and is the drop target for
     * every drag coming from the catalogue below.
     */
    private void rebuildSlots(){
        float boxSize = DesktopLayout.s(mobile ? 104f : 126f);
        float slotImg = DesktopLayout.s(mobile ? 62f : 74f);
        int perRow = boxesPerRow();

        //one left offset for every element of the rail: headings, box rows and the hint line
        slots.add(Core.bundle.get("weapon.module.slots")).style(Styles.outlineLabel).left().row();

        //native hardpoints belong to the hull: shown as locked boxes, never removable
        Seq<Installed> fixed = new Seq<>(Installed.class);
        for(WeaponMount mount : unit.mounts){
            if(mount.weapon == null || mount.weapon.removable) continue;
            fixed.add(new Installed(weaponName(mount.weapon), mount.weapon));
        }

        if(fixed.any()){
            slots.label(() -> Core.bundle.get("weapon.module.slots.fixed")).color(Color.lightGray).left().row();

            Table fixedRow = new Table();
            fixedRow.left();
            slots.add(fixedRow).growX().row();

            int count = 0;
            for(Installed row : fixed){
                count++;
                slotBox(fixedRow, new TextureRegionDrawable(row.weapon.region != null && row.weapon.region.found()
                    ? row.weapon.region : unit.type.uiIcon), Color.white, row.name, boxSize, slotImg, null, null);
                if(count % perRow == 0) fixedRow.row();
            }
        }

        //dorsal slots: the + square is both the arm-slot and the drop target
        slots.add(Core.bundle.format("weapon.module.slot.count", unit.type.turretSlots.size))
            .color(Color.lightGray).left().row();

        Table slotRow = new Table();
        slotRow.left();
        slots.add(slotRow).growX().row();

        for(int i = 0; i < unit.type.turretSlots.size; i++){
            int index = i;
            boolean armed = armedSlot == index;
            //a slot is either turret, plate or free: only one module fits in it
            Weapon weapon = mountedAt(index);
            WallMount plate = weapon == null ? mountedWallAt(index) : null;
            boolean free = weapon == null && plate == null;
            //an empty slot only advertises the room the catalogue can still pay for: a hull whose
            //budget is nearly spent used to show "+ max 2x2" while every 2x2 module answered
            //"no dorsal budget"
            int capacity = free ? slotCapacity(unit, index) : 0;
            boolean locked = free && capacity == 0;
            lockedSlots[index] = locked;

            String label = weapon != null
                ? weaponName(weapon)
                : plate != null
                    ? plate.block.localizedName
                    : locked
                        ? Core.bundle.get("weapon.module.locked.slot")
                        : Core.bundle.format("weapon.module.slot.max", capacity, capacity);

            Drawable icon = weapon != null
                ? weaponIcon(weapon)
                : plate != null
                    ? new TextureRegionDrawable(plate.block.uiIcon)
                    : locked
                        ? Icon.lock
                        : Icon.add;

            //the drop target is the box itself, so the index travels with the actor
            Table box = slotBox(slotRow, icon,
                free ? (locked ? Pal.remove : Pal.accent) : Color.white, label,
                boxSize, slotImg, locked ? Pal.remove : Color.lightGray,
                locked ? null : () -> {
                    if(weapon != null){
                        //dropping a module off its square also removes it; so does a click
                        if(unit.removeWeapon(weapon)){
                            if(armedSlot == index) armedSlot = -1;
                            changed.run();
                            rebuild();
                        }
                    }else if(plate != null){
                        //a plate leaves with the same click a turret does
                        unit.removeWallMount(plate);
                        changed.run();
                        rebuild();
                    }else{
                        armedSlot = armed ? -1 : index;
                        rebuild();
                        if(!armed && android) openCatalogue(false, null);
                    }
                }, weapon != null ? new SlotDrag(weapon) : null);

            box.setBackground(armed || hoverSlot == index ? tinted(Tex.pane, Pal.accent)
                : locked ? tinted(Tex.pane, Color.darkGray) : Tex.pane);
            //a locked square keeps its place in the rail but is inert: no arming, no drop target
            if(!locked) box.userObject = new SlotTag(index);
            slotBoxes.add(box);

            if((index + 1) % perRow == 0 && index != unit.type.turretSlots.size - 1) slotRow.row();
        }

        //support anchors: one box per effect the hull can host
        if(unit.type.supportAnchors.size > 0){
            slots.label(() -> Core.bundle.get("weapon.module.slot.support")).color(Color.lightGray).left().row();

            Table supportRow = new Table();
            supportRow.left();
            slots.add(supportRow).growX().row();

            int count = 0;
            for(int s = 0; s < unit.type.supportAnchors.size; s++){
                SupportAnchor anchor = unit.type.supportAnchors.get(s);
                count++;
                SupportMount mounted = mountedSupport(anchor.category);
                //a built-in effect occupies its anchor for good: shown locked, like any other
                //fixed module, instead of pretending the slot is free
                boolean natived = unit.type.hasNativeSupport(anchor.category);
                //an anchor square is only offered when the catalogue can fill it: anchors that
                //share a physical spot with an installed module (repair projector vs unit-repair
                //tower) or that no module fits must not show a '+'
                boolean locked = mounted == null && !natived && !supportAnchorAcceptsSomething(unit, s);

                Drawable icon;
                Color color;
                String name;
                Runnable click = null;

                if(mounted != null){
                    icon = new TextureRegionDrawable(mounted.block.uiIcon);
                    color = Color.white;
                    name = mounted.block.localizedName;
                    click = () -> {
                        unit.removeSupportMount(mounted);
                        changed.run();
                        rebuild();
                    };
                }else if(natived){
                    icon = new TextureRegionDrawable(nativeIcon(anchor.category).uiIcon);
                    color = Color.white;
                    name = Core.bundle.get("support.category." + anchor.category.name());
                }else if(locked){
                    icon = Icon.lock;
                    color = Pal.remove;
                    name = Core.bundle.get("weapon.module.locked.slot");
                }else{
                    icon = Icon.add;
                    color = Pal.accent;
                    name = Core.bundle.get("support.category." + anchor.category.name());
                    //on Android the support + is the way into the support catalogue
                    if(android) click = () -> openCatalogue(true, anchor.category);
                }

                slotBox(supportRow, icon, color, name, boxSize, slotImg,
                    locked ? Pal.remove : Color.lightGray, click, null);
                if(count % perRow == 0) supportRow.row();
            }
        }

        //storage bays: one cargo and one liquid bay inside every hull, small ones included,
        //so they are listed for every unit whether or not it has dorsal support anchors
        slots.label(() -> Core.bundle.get("support.storage.slots")).color(Color.lightGray).left().row();
        Table bayRow = new Table();
        bayRow.left();
        slots.add(bayRow).growX().row();
        for(SupportModuleCategory category : new SupportModuleCategory[]{SupportModuleCategory.cargo, SupportModuleCategory.tank}){
            SupportMount mounted = mountedSupport(category);
            Drawable icon;
            Color color;
            String name;
            Runnable click = null;
            if(mounted != null){
                icon = new TextureRegionDrawable(mounted.block.uiIcon);
                color = Color.white;
                name = mounted.block.localizedName;
                click = () -> {
                    unit.removeSupportMount(mounted);
                    changed.run();
                    rebuild();
                };
            }else{
                icon = Icon.add;
                color = Pal.accent;
                name = Core.bundle.get("support.category." + category.name());
                if(android) click = () -> openCatalogue(true, category);
            }
            slotBox(bayRow, icon, color, name, boxSize, slotImg, Color.lightGray, click, null);
        }
        slots.add("@support.storage.info").width(slotWidth() - 12f).color(Color.lightGray)
            .left().wrap().fontScale(0.85f).padBottom(4f).row();

        //the hull's supply area comes after the slot boxes: the rail reads as a stack - slots,
        //then support anchors, then the shared pool that feeds whatever was installed
        supplyPanel(slots);

        //a single line that says what the rail is waiting for
        String hint = armedSlot >= 0
            ? Core.bundle.format("weapon.module.slot.armed", armedSlot + 1)
            : Core.bundle.get("weapon.module.slot.hint");
        slots.add(hint).width(slotWidth() - 12f).color(armedSlot >= 0 ? Pal.accent : Color.lightGray)
            .left().wrap().fontScale(0.9f).row();

        //trailing spacer: the rail update grows it so a short loadout fills the viewport
        //height exactly instead of floating mid-pane (see the constructor)
        railSpacer = slots.add(new Element()).height(0f);
        slots.row();
    }

    /**
     * The hull's shared supply area, below the slot boxes: the resource picker plus the one
     * pool bar.
     *
     * <p>Ammo and liquid are a single pool, so the picker offers the one resource that feeds
     * it - every item and liquid an installed turret accepts, in the order the loadout
     * compatibility rule already allows. The bar under it is coloured by that resource, and
     * falls back to the energy pool when no mounted module draws items.</p>
     *
     * <p>It is a framed area and not another loose row because the rail is a stack of headings
     * and boxes: a panel with a background reads as a place, and the bar can be tall enough to
     * read its numbers at a glance.</p>
     */
    private void supplyPanel(Table table){
        table.add(Core.bundle.get("module.supply.title")).style(Styles.outlineLabel).left().row();

        table.table(Styles.grayPanel, panel -> {
            panel.left().margin(8f);

            ModuleSupply supply = unit.moduleSupply();

            //one picker per ammo pool: each turret kind draws only on its own resource, so a
            //picker exists while some installed module accepts that kind
            Seq<Item> items = unit.ammoItemOptions();
            Seq<Liquid> liquids = unit.ammoLiquidOptions();

            if(items.isEmpty() && liquids.isEmpty()){
                panel.add(Core.bundle.get("module.supply.noammo")).color(Color.lightGray).left().wrap()
                    .width(slotWidth() - 48f).padBottom(6f).row();
            }

            if(!items.isEmpty()){
                panel.add(Core.bundle.get("module.supply.ammo.label")).color(Color.lightGray)
                    .left().fontScale(0.9f).padBottom(2f).row();
                panel.add(resourcePicker(items, supply.item)).left().padBottom(6f).row();
            }

            //the liquid group sits in its own space, after a separator: the two pickers read
            //as separate decisions, not as one long row of buttons
            if(!liquids.isEmpty()){
                if(!items.isEmpty()){
                    panel.image().color(Pal.accent).height(2f).growX().padBottom(8f).row();
                }
                panel.add(Core.bundle.get("module.supply.liquid.label")).color(Color.lightGray)
                    .left().fontScale(0.9f).padBottom(2f).row();
                panel.add(resourcePicker(liquids, supply.liquid)).left().padBottom(8f).row();
            }

            //three bars, tall enough to read, with air between them: each one is a pool of its own
            panel.add(ammoBar()).growX().height(mobile ? 20f : 24f).padBottom(6f).row();
            panel.add(liquidBar()).growX().height(mobile ? 20f : 24f).padBottom(6f).row();
            panel.add(energyBar()).growX().height(mobile ? 20f : 24f).row();
        }).growX().padBottom(8f).row();

        table.image().color(Pal.accent).height(3f).growX().padBottom(4f).row();
    }

    /**
     * <p>The checked state is set once, when the button is built, and never re-evaluated per
     * frame: the pickers are rebuilt whenever the loadout or the resource changes, so a live
     * provider would only repeat the same assignment - and any repeated re-assignment shows
     * up on screen as flicker.</p>
     */
    private <T extends UnlockableContent> Table resourcePicker(Seq<T> resources, UnlockableContent chosen){
        Table pick = new Table();
        pick.left();

        for(UnlockableContent resource : resources){
            boolean active = chosen == resource;
            pick.button(resourceIcon(resource), Styles.clearTogglei, () -> {
                unit.moduleSupply().setResource(resource);
                unit.refreshModuleSupply();
                changed.run();
                rebuild();
            }).size(mobile ? 46f : 52f).checked(active)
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
    private Bar ammoBar(){
        ModuleSupply supply = unit.moduleSupply();
        return new Bar(
            () -> Core.bundle.format("module.supply.ammo", itemName(supply.item), (int)supply.ammo, (int)supply.ammoCapacity),
            supply::ammoColor,
            supply::ammoFraction);
    }

    /** @return the hull's liquid bar, coloured by the chosen liquid. */
    private Bar liquidBar(){
        ModuleSupply supply = unit.moduleSupply();
        return new Bar(
            () -> Core.bundle.format("module.supply.liquid", itemName(supply.liquid), (int)supply.liquidAmount, (int)supply.liquidCapacity),
            supply::liquidColor,
            supply::liquidFraction);
    }

    /** @return the hull's energy bar. */
    private Bar energyBar(){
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

    /**
     * One square of the slot rail: an icon with a caption below it, sized and aligned the same
     * way in every row so the rail never looks ragged.
     */
    private Table slotBox(Table row, Drawable icon, Color iconColor, String label, float boxSize,
        float slotImg, @Nullable Runnable click, @Nullable EventListener drag){
        return slotBox(row, icon, iconColor, label, boxSize, slotImg, Color.lightGray, click, drag);
    }

    /** Slot square with an explicit caption colour, used by the locked slots. */
    private Table slotBox(Table row, Drawable icon, Color iconColor, String label, float boxSize,
        float slotImg, Color labelColor, @Nullable Runnable click, @Nullable EventListener drag){
        Table box = row.table(Tex.pane, cell -> {
            cell.margin(4f).top();
            //a fixed cell height for the icon keeps the captions on the same baseline everywhere,
            //whatever the aspect ratio of the block sprite
            cell.image(icon).size(slotImg).scaling(Scaling.fit).color(iconColor);
            cell.row();
            //the caption is as wide as the box's inner area allows (the margin takes 4 a side),
            //and its type is small enough that the longest category name ("Sobrecarga", "Ponto
            //de defesa") breaks between words instead of in the middle of one
            cell.add(label).width(boxSize - 12f).wrap().center().labelAlign(Align.center)
                .fontScale(mobile ? 0.6f : 0.85f).color(labelColor);
        }).size(boxSize).pad(3f).get();

        if(click != null){
            box.addListener(new ClickListener(){
                @Override
                public void clicked(InputEvent event, float x, float y){
                    click.run();
                }
            });
        }

        //on Android an installed socket card is tap-to-remove only; dragging it across a screen
        //that is not visible has no destination and interfered with the rail's scroll
        if(drag != null && !android) box.addListener(drag);
        return box;
    }

    /**
     * Mounts a module picked from the catalogue.
     *
     * <p>When a slot is armed the pick goes there; otherwise the unit places it in the first
     * compatible slot, which is what the slot strip already shows.</p>
     */
    private void place(Boolf<Integer> at, Prov<Boolean> anyFree){
        if(armedSlot >= 0){
            //the armed slot may have lost its room while the player browsed (a module was mounted
            //elsewhere); the rail already shows it as locked, so ignore the pick instead of
            //silently dropping the module into another slot
            if(armedSlot >= lockedSlots.length || lockedSlots[armedSlot]){
                armedSlot = -1;
                rebuild();
                return;
            }
            if(at.get(armedSlot)){
                armedSlot = -1;
                changed.run();
                rebuild();
            }
            return;
        }

        if(anyFree.get()){
            changed.run();
            rebuild();
        }
    }

    /**
     * @return a tinted copy of a drawable, or the original when it cannot be tinted.
     *
     * <p>{@code Drawable} has no {@code tint} method: {@link NinePatchDrawable} and
     * {@link TextureRegionDrawable} each provide their own. {@code Tex.pane} is a scaled nine
     * patch, so casting it to {@code TextureRegionDrawable} - as an earlier version of this
     * dialog did - crashed the game the moment a slot was highlighted.</p>
     */
    public static Drawable tinted(Drawable drawable, Color color){
        if(drawable instanceof NinePatchDrawable patch) return patch.tint(color);
        if(drawable instanceof TextureRegionDrawable region) return region.tint(color);
        return drawable;
    }

    /**
     * how many slot boxes fit on one row of the rail.
     *
     * <p>Computed from the rail width instead of a fixed number, so a wider rail shows more
     * boxes and phones show as many as their 340 unit column allows (3) instead of two.</p>
     */
    private int boxesPerRow(){
        float cell = (mobile ? 104f : 126f) + 6f;
        return Mathf.clamp((int)(slotWidth() / cell), 2, 8);
    }

    /** @return the mounted weapon occupying a dorsal slot, or null when it is free. */
    private @Nullable Weapon mountedAt(int slotIndex){
        for(WeaponMount mount : unit.mounts){
            if(mount.weapon.removable && mount.weapon.slotIndex == slotIndex) return mount.weapon;
        }
        return null;
    }

    /** @return the support module installed on the anchor of a category, or null. */
    private @Nullable SupportMount mountedSupport(SupportModuleCategory category){
        if(unit.supportMounts == null) return null;
        for(SupportMount mount : unit.supportMounts){
            if(mount != null && mount.block != null && mount.category == category) return mount;
        }
        return null;
    }

    /** @return the wall plate sitting in this dorsal slot, or null when the slot holds no plate. */
    private @Nullable WallMount mountedWallAt(int slotIndex){
        if(unit.wallMounts == null) return null;
        for(WallMount mount : unit.wallMounts){
            if(mount != null && mount.slotIndex == slotIndex) return mount;
        }
        return null;
    }

    /**
     * Installed mounts, one row per kind of weapon.
     *
     * <p>Every weapon the hull carries is listed, not just the dorsal modules: a native
     * hardpoint is part of the unit, and this is the only place that shows it. Repeated
     * hardpoints collapse into one row with a {@code xN} badge.</p>
     */
    private void rebuildInstalled(){
        ObjectMap<String, Installed> grouped = new ObjectMap<>();
        for(WeaponMount mount : unit.mounts){
            Weapon weapon = mount.weapon;
            if(weapon == null) continue;

            String name = weaponName(weapon);
            Installed row = grouped.get(name);
            if(row == null) grouped.put(name, row = new Installed(name, weapon));
            row.count++;
        }

        Seq<Installed> rows = new Seq<>(Installed.class);
        for(Installed row : grouped.values()) rows.add(row);
        if(rows.isEmpty()){
            if(!minimalCatalogue()) list.add("@turret.loadout.none").color(Color.lightGray).left().padBottom(4f).row();
            return;
        }

        //removable modules are the actionable ones: they come first, then the locked hulls
        rows.sort((a, b) -> a.weapon.removable != b.weapon.removable
            ? (a.weapon.removable ? -1 : 1)
            : a.name.compareTo(b.name));

        for(Installed row : rows){
            Weapon weapon = row.weapon;
            boolean removable = weapon.removable;

            list.table(Styles.grayPanel, cell -> {
                cell.left().margin(6f);
                cell.image(weaponIcon(row.weapon)).size(40f).padRight(10f).scaling(Scaling.fit);
                cell.add(row.name).left().growX().ellipsis(false).wrap();
                if(row.count > 1){
                    cell.add(Core.bundle.format("weapon.module.count", row.count))
                        .color(Pal.accent).padLeft(8f).padRight(8f);
                }
                cell.add(removable ? "@turret.hud.removable" : "@turret.hud.native")
                    .color(Color.lightGray).padLeft(8f).padRight(8f);

                //aim mode: automatic lets the module pick its own target inside its own range;
                //manual fires where the pilot aims, which is the default. The button carries
                //the mode in its icon and its checked state, so no extra text has to fit.
                //The row is the group of identical mounts ("Duo x2"), so the toggle hands
                //every copy of this module over at once - see WeaponsComp.sameModule().
                boolean aims = unit.weaponAimsSelf(weapon);
                cell.button(aims ? Icon.filter : Icon.move, Styles.clearNoneTogglei, () -> {
                    unit.setWeaponAimsSelf(weapon, !unit.weaponAimsSelf(weapon));
                    changed.run();
                    rebuild();
                }).size(48f).padLeft(4f).checked(b -> {
                    b.setChecked(unit.weaponAimsSelf(weapon));
                    return unit.weaponAimsSelf(weapon);
                })
                    .tooltip(Core.bundle.get(aims ? "module.aim.auto" : "module.aim.manual")
                        + "\n[lightgray]" + Core.bundle.get("module.aim.hint"))
                    .get().getStyle().imageUpColor = aims ? Pal.accent : Pal.gray;

                if(removable){
                    cell.button(Icon.cancel, Styles.clearNonei, () -> {
                        unit.removeWeapon(weapon);
                        changed.run();
                        rebuild();
                    }).size(48f).padLeft(4f).tooltip(Core.bundle.get("turret.loadout.remove"))
                        .get().getStyle().imageUpColor = Pal.remove;
                }else{
                    cell.image(Icon.lockSmall).size(24f).padLeft(8f).padRight(12f).get().setColor(Pal.gray);
                }
            }).growX().pad(3f).row();
        }
    }

    /**
     * @return the names of the ammo the unit's turrets carry, or the "free" placeholder when
     * nothing mounted yet defines one item - in that state the first turret may pick any ammo.
     */
    private static String ammoText(Unit unit){
        Item[] ammo = unit.loadoutAmmo();
        if(ammo.length == 0) return text("@turret.loadout.ammo.free");

        StringBuilder names = new StringBuilder();
        for(Item item : ammo){
            if(names.length() > 0) names.append(", ");
            names.append(item.localizedName);
        }
        return names.toString();
    }

    /** Turret blocks, in one collapsible section per footprint. */
    private void rebuildTurretGrid(){
        cardMetrics();

        Seq<Turret> turrets = new Seq<>(Turret.class);
        for(Block block : content.blocks()){
            //module-only vanilla turrets (see Blocks.hideModuleOnlyTurrets) are hidden from every
            //construction menu but must stay listed here: their only existence is as modules
            if(!(block instanceof Turret turret) || (block.isHidden() && !block.moduleOnly) || !TurretWeapon.canAdapt(turret)) continue;
            //the hull decides what this catalogue may offer, not the current loadout: a turret
            //that stopped fitting stays listed - locked - instead of vanishing and moving the page
            if(!unit.type.hasSlotFor(turret.size) || !unit.type.fitsSilhouette(turret.size)) continue;
            //ammo is the one rule that filters entries out instead of locking them: the loadout
            //shares a single supply, so an incompatible turret would strand part of it
            if(!unit.ammoCompatible(turret)) continue;
            if(tierFilter != ModuleTiers.all && ModuleTiers.of(turret) != tierFilter) continue;
            turrets.add(turret);
        }

        if(turrets.isEmpty()){
            lockedLine(tierFilter == ModuleTiers.all ? "@turret.loadout.noavailable" : "@turret.loadout.notier");
            return;
        }
        turrets.sort((a, b) -> a.size != b.size ? a.size - b.size : a.localizedName.compareTo(b.localizedName));

        for(Section<Turret> section : sections(turrets, t -> "turret-" + t.size,
            t -> Core.bundle.format("turret.loadout.footprintgroup", t.size, t.size))){

            section(section, () -> {
                Table grid = newGrid();
                int count = 0;
                for(Turret turret : section.items){
                    count++;
                    boolean fits = unit.canMount(turret);
                    moduleCard(grid, new TextureRegionDrawable(turret.uiIcon), turret.localizedName, null, turret.size, budget(turret.size),
                        () -> place(slot -> unit.mountTurret(turret, slot) != null,
                            () -> unit.mountTurret(turret) != null),
                        slot -> unit.mountTurret(turret, slot) != null,
                        fits ? null : reasonNoRoom(), turret);
                    if(count % columns() == 0) grid.row();
                }
            });
        }
    }

    /**
     * Weapon modules, in one collapsible section per research tier.
     *
     * <p>Tier is the grouping players expect from research/progression UIs: the same hull
     * line stays together and cheaper modules come before the expensive capitals.</p>
     */
    private void rebuildWeaponGrid(){
        cardMetrics();

        Seq<WeaponModules.Group> modules = new Seq<>(WeaponModules.Group.class);
        for(WeaponModules.Group group : WeaponModules.groups()){
            if(group == null || group.tierCount() == 0) continue;
            //hull compatibility only; the lock marks what has no room right now
            if(!unit.type.hasSlotFor(group.size) || !unit.type.fitsSilhouette(group.size)) continue;
            if(tierFilter != ModuleTiers.all && !ModuleTiers.hasTier(group, tierFilter)) continue;
            modules.add(group);
        }

        if(modules.isEmpty()){
            lockedLine(tierFilter == ModuleTiers.all ? "@weapon.module.noavailable" : "@turret.loadout.notier");
            return;
        }

        modules.sort((a, b) -> a.name.compareTo(b.name));

        for(Section<WeaponModules.Group> section : sections(modules, g -> "weapon-combined",
            g -> Core.bundle.get("weapon.module.combined"))){

            section(section, () -> {
                Table grid = newGrid();
                int inRow = 0;
                for(WeaponModules.Group group : section.items){
                    boolean fits = unit.canMountGroup(group);
                    WeaponModules.Definition module = group.tiers[0] != null ? group.tiers[0] : group.tiers[1];
                    for(WeaponModules.Definition tier : group.tiers){
                        if(tier != null){ module = tier; break; }
                    }
                    Drawable icon = module.weapon.region != null && module.weapon.region.found()
                        ? new TextureRegionDrawable(module.weapon.region) : Icon.turret;
                    String tiers = Core.bundle.format("weapon.module.tiers", group.tierCount());

                    moduleCard(grid, icon, group.name, tiers, group.size, group.cost,
                        () -> place(slot -> unit.mountGroupAt(group, slot) != null,
                            () -> unit.mountGroup(group) != null),
                        slot -> unit.mountGroupAt(group, slot) != null,
                        fits ? null : reasonNoRoom(), module.unit);
                    inRow++;
                    if(inRow % columns() == 0) grid.row();
                }
            });
        }
    }

    /**
     * @return whether a support block may be listed in the loadout catalogue for a hull.
     *
     * <p>Module-only vanilla turrets (see {@code Blocks.hideModuleOnlyTurrets}) are hidden
     * from every construction menu, but their only existence is as a module: the turret
     * catalogue already makes that exception, and the support catalogue must do the same
     * or blocks like wave, tsunami, parallax or repair-turret vanish from the list even
     * though the hull has a valid anchor for them.</p>
     */
    public static boolean supportCatalogEligible(Block block, UnitType type){
        if(block == null || type == null) return false;
        //wall plates share the turret space, so they have their own catalogue instead of an
        //anchor: see rebuildWallGrid()
        if(SupportModuleCategory.isWallModule(block)) return false;
        if(block.isHidden() && !block.moduleOnly) return false;
        if(!SupportModuleCategory.isSupport(block)) return false;
        return type.hasAnchorFor(SupportModuleCategory.of(block), block.size);
    }

    /**
     * @return whether a wall plate may be listed in the loadout catalogue for a hull.
     *
     * <p>Wall modules are {@link Blocks#hideWallModules hidden from every construction menu}, so
     * - exactly like the module-only turrets - the exception {@code moduleOnly} keeps them in the
     * catalogue. The hull decides by turret space and silhouette; a plate that stopped fitting
     * stays listed, locked, instead of vanishing and moving the page.</p>
     */
    public static boolean wallCatalogEligible(Block block, UnitType type){
        if(block == null || type == null) return false;
        if(!SupportModuleCategory.isWallModule(block)) return false;
        if(block.isHidden() && !block.moduleOnly) return false;
        return type.hasSlotFor(block.size) && type.fitsSilhouette(block.size);
    }

    /**
     * @return the largest footprint, in blocks, the catalogue can still install into this exact
     * dorsal slot right now; 0 when nothing fits.
     *
     * <p>This is the rule the slot rail uses to decide what an empty slot may promise. It runs the
     * same per-slot validation the mount call runs - slot capacity, silhouette, ammo, physical
     * placement, occupancy and the remaining dorsal budget - so a free square can never advertise
     * more room than the catalogue will accept. Budget is the case that shows up in practice: the
     * antumbra allots 18 144 px² to slots that sum 24 576 px², so a single 4x4 module (16 384 px²)
     * leaves only the cost of a 1x1 (1 024 px²) on the table.</p>
     */
    public static int slotCapacity(Unit unit, int slotIndex){
        if(unit == null || unit.type == null) return 0;
        if(slotIndex < 0 || slotIndex >= unit.type.turretSlots.size) return 0;

        int limit = unit.type.turretSlots.get(slotIndex).maxSize;
        int best = 0;

        for(Block block : content.blocks()){
            //cheap pre-filter: a block larger than the slot can never take it
            if(block.size > limit) continue;

            if(block instanceof Turret turret){
                //same catalogue filter as rebuildTurretGrid: hidden blocks are skipped, except
                //module-only vanilla turrets, whose only existence is as a module
                if(block.isHidden() && !block.moduleOnly) continue;
                if(TurretWeapon.canAdapt(turret) && unit.canMountAt(turret, slotIndex)){
                    best = Math.max(best, turret.size);
                }
            }

            //wall plates share the turret space, so they count as a valid filler for a free slot
            if(wallCatalogEligible(block, unit.type) && unit.canPlaceWallAt(block, slotIndex)){
                best = Math.max(best, block.size);
            }
        }

        for(WeaponModules.Definition module : WeaponModules.all()){
            if(module == null || module.weapon == null || module.size > limit) continue;
            if(unit.canMountWeaponModuleAt(module, slotIndex)) best = Math.max(best, module.size);
        }
        return best;
    }

    /**
     * @return true when the catalogue still holds a support module this exact anchor can take.
     *
     * <p>An anchor is not a promise of room: several anchors can share the same physical spot as
     * alternatives (a repair projector and a unit-repair tower sit at the same offset on the
     * antumbra), so installing one blocks the others, and the hull may simply lack a module that
     * fits the anchor's capacity. The rail therefore keeps the square - it is part of the hull's
     * layout - but shows it locked with the same reason the catalogue cards give.</p>
     */
    public static boolean supportAnchorAcceptsSomething(Unit unit, int anchorIndex){
        if(unit == null || unit.type == null) return false;
        if(anchorIndex < 0 || anchorIndex >= unit.type.supportAnchors.size) return false;

        for(Block block : content.blocks()){
            if(!supportCatalogEligible(block, unit.type)) continue;
            if(unit.canMountSupportAt(block, anchorIndex)) return true;
        }
        return false;
    }

    /** Wall plates take turret space, so they get a catalogue of their own. */
    private void rebuildWallGrid(){
        cardMetrics();

        Seq<Block> walls = new Seq<>(Block.class);
        for(Block block : content.blocks()){
            if(!wallCatalogEligible(block, unit.type)) continue;
            if(tierFilter != ModuleTiers.all && ModuleTiers.of(block) != tierFilter) continue;
            walls.add(block);
        }

        if(walls.isEmpty()){
            lockedLine(tierFilter == ModuleTiers.all ? "@support.loadout.noavailable" : "@turret.loadout.notier");
            return;
        }

        walls.sort((a, b) -> a.size != b.size ? a.size - b.size : a.localizedName.compareTo(b.localizedName));

        for(Section<Block> section : sections(walls, b -> "wall-" + b.size,
            b -> Core.bundle.format("turret.loadout.footprintgroup", b.size, b.size))){

            section(section, () -> {
                Table grid = newGrid();
                int count = 0;
                for(Block block : section.items){
                    count++;
                    boolean fits = unit.canMountWall(block);
                    moduleCard(grid, new TextureRegionDrawable(block.uiIcon), block.localizedName,
                        Core.bundle.get("support.category.armor"),
                        block.size, budget(block.size),
                        () -> place(slot -> unit.mountWallAt(block, slot) != null,
                            () -> unit.mountWall(block) != null),
                        slot -> unit.mountWallAt(block, slot) != null,
                        fits ? null : reasonNoWall(), block);
                    if(count % columns() == 0) grid.row();
                }
            });
        }
    }

    /** @return why this wall plate cannot be installed right now. */
    private String reasonNoWall(){
        return Core.bundle.get("weapon.module.locked.slot");
    }

    /**
     * Support modules, in one collapsible section per effect.
     *
     * @param only when non-null, only this category is offered - the Brocas tab passes
     *             {@link SupportModuleCategory#mining}
     */
    private void rebuildSupportGrid(@Nullable SupportModuleCategory only){
        cardMetrics();

        Seq<Block> supports = new Seq<>(Block.class);
        for(Block block : content.blocks()){
            if(only != null && SupportModuleCategory.of(block) != only) continue;
            //the Brocas tab owns the mining category: Suporte and Mostrar tudo never list drills
            if(only == null && SupportModuleCategory.of(block) == SupportModuleCategory.mining) continue;
            if(!supportCatalogEligible(block, unit.type)) continue;
            if(tierFilter != ModuleTiers.all && ModuleTiers.of(block) != tierFilter) continue;
            supports.add(block);
        }

        if(supports.isEmpty()){
            lockedLine(tierFilter == ModuleTiers.all ? "@support.loadout.noavailable" : "@turret.loadout.notier");
            return;
        }

        supports.sort((a, b) -> {
            int ca = SupportModuleCategory.of(a).ordinal(), cb = SupportModuleCategory.of(b).ordinal();
            return ca != cb ? ca - cb : a.size != b.size ? a.size - b.size : a.localizedName.compareTo(b.localizedName);
        });

        for(Section<Block> section : sections(supports, b -> "support-" + SupportModuleCategory.of(b).name(),
            b -> Core.bundle.get("support.category." + SupportModuleCategory.of(b).name()))){

            section(section, () -> {
                Table grid = newGrid();
                int count = 0;
                for(Block block : section.items){
                    count++;
                    boolean fits = unit.canMountSupport(block);
                    moduleCard(grid, new TextureRegionDrawable(block.uiIcon), block.localizedName,
                        supportRole(block),
                        block.size, budget(block.size), () -> {
                            if(unit.mountSupport(block) != null){
                                changed.run();
                                rebuild();
                            }
                        }, null, fits ? null : reasonNoSupport(block), block);
                    if(count % columns() == 0) grid.row();
                }
            });
        }
    }

    /**
     * @return the role line of a support card: the category, or for a storage bay its real
     * gain at the player's module level ("+60 items", "175 liquid") - the number that matters.
     */
    private static String supportRole(Block block){
        if(SupportModuleCategory.isStorage(block)) return StorageModuleAbility.statText(block);
        return Core.bundle.get("support.category." + SupportModuleCategory.of(block).name());
    }

    /** @return the live contents line of an installed liquid bay: "Water 120/175". */
    private static String bayContents(StorageModuleAbility bay){
        if(bay.liquidCapacity <= 0f) return Core.bundle.format("support.storage.items", bay.itemBonus);
        String name = bay.liquid == null ? Core.bundle.get("support.storage.empty") : bay.liquid.localizedName;
        return Core.bundle.format("support.storage.contents", name,
            Strings.autoFixed(bay.liquidAmount, 0), Strings.autoFixed(bay.liquidCapacity, 0));
    }

    /** Installed support modules and their live on/off state. */
    private void rebuildSupportInstalled(){
        int supportCount = 0;
        for(SupportMount support : unit.supportMounts){
            if(support == null || support.block == null) continue;
            supportCount++;

            list.table(Styles.grayPanel, cell -> {
                cell.left().margin(6f);
                cell.image(support.block.uiIcon).size(40f).padRight(10f).scaling(Scaling.fit);
                cell.add(support.block.localizedName).left().growX().ellipsis(false).wrap();
                if(support.ability instanceof StorageModuleAbility bay){
                    //a storage bay reports its room and, for liquid, what it carries right now
                    cell.label(() -> bayContents(bay)).color(Color.lightGray).padLeft(8f).padRight(8f);
                }else{
                    cell.add(Core.bundle.get("support.category." + support.category.name()))
                        .color(Color.lightGray).padLeft(8f).padRight(8f);
                }
                //text and color in one update: a second update() would replace the text's own
                Label state = cell.add("").padLeft(8f).padRight(8f).get();
                state.update(() -> {
                    state.setText(Core.bundle.get(support.active ? "support.hud.active" : "support.hud.inactive"));
                    state.setColor(support.active ? Pal.heal : Pal.remove);
                });
                //switching the effect off keeps the module installed - the same toggle as the HUD
                cell.button(Icon.power, Styles.clearNonei, () -> {
                    support.setActive(unit, !support.active);
                    changed.run();
                    rebuild();
                }).size(48f).padLeft(4f).tooltip(Core.bundle.get("support.hud.toggle"))
                    .get().getStyle().imageUpColor = support.active ? Pal.heal : Pal.remove;
                cell.button(Icon.cancel, Styles.clearNonei, () -> {
                    unit.removeSupportMount(support);
                    changed.run();
                    rebuild();
                }).size(48f).padLeft(4f).tooltip(Core.bundle.get("support.loadout.remove"))
                    .get().getStyle().imageUpColor = Pal.remove;
            }).growX().pad(3f).row();
        }

        if(supportCount == 0 && !minimalCatalogue()){
            list.add("@support.loadout.none").color(Color.lightGray).left().padBottom(4f).row();
        }

        //wall plates are installed with the turrets, not on support anchors, so they get their
        //own rows; a plate has no on/off state - it defends while mounted - so the only affordance
        //here is removal; icons stay untinted, the colour shows on the hull itself
        for(WallMount mount : unit.wallMounts){
            if(mount == null || mount.block == null) continue;

            list.table(Styles.grayPanel, cell -> {
                cell.left().margin(6f);
                cell.image(mount.block.uiIcon).size(40f).padRight(10f).scaling(Scaling.fit);
                cell.add(mount.block.localizedName).left().growX().ellipsis(false).wrap();
                cell.add(Core.bundle.format("support.loadout.size", mount.block.size, mount.block.size))
                    .color(Color.lightGray).padLeft(8f).padRight(8f);
                cell.button(Icon.cancel, Styles.clearNonei, () -> {
                    unit.removeWallMount(mount);
                    changed.run();
                    rebuild();
                }).size(48f).padLeft(4f).tooltip(Core.bundle.get("support.loadout.remove"))
                    .get().getStyle().imageUpColor = Pal.remove;
            }).growX().pad(3f).row();
        }
    }

    /** live state line under the support heading; wall plates have no state - they always defend */
    private String supportStateKey(){
        boolean hasSupport = false, anyActive = false;
        if(unit.supportMounts != null){
            for(SupportMount support : unit.supportMounts){
                if(support == null || support.block == null) continue;
                hasSupport = true;
                if(support.active) anyActive = true;
            }
        }
        return hasSupport && !anyActive ? "support.loadout.inactive" : "support.loadout.active";
    }

    /**
     * The plate colour selector: one swatch per distinct material colour among the plates
     * installed on this hull, plus the "original" option. Picking a colour applies it to every
     * plate already installed; plates mounted afterwards arrive in it
     * ({@link WallMount#sessionTint}). The selector is only reachable while a plate is
     * installed, so an empty hull offers no colour choice at all.
     */
    private void showWallColorPicker(){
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
            addSwatch(grid, dialog, null, Core.bundle.get("wall.color.original"));
            if(++count % 5 == 0) grid.row();
            for(Color color : palette){
                addSwatch(grid, dialog, color, tintName(color));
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
    private void addSwatch(Table grid, BaseDialog dialog, @Nullable Color color, String name){
        Cell<Table> swatchCell = grid.table(Styles.black6, b -> {
            b.margin(6f);
            b.image(Tex.whiteui).size(36f).color(color == null ? Color.lightGray : color);
        }).size(52f).pad(3f);
        swatchCell.tooltip(name);
        Table swatch = swatchCell.get();

        swatch.addListener(new ClickListener(){
            @Override
            public void clicked(InputEvent event, float x, float y){
                WallMount.sessionTint = color == null ? null : new Color(color);
                applyWallTint();
                dialog.hide();
            }
        });
    }

    /** Applies the picked colour to every plate installed on this hull and refreshes the UI. */
    private void applyWallTint(){
        for(WallMount mount : unit.wallMounts){
            if(mount != null) mount.applyTint(WallMount.sessionTint);
        }
        changed.run();
        rebuild();
    }

    private static boolean hasNativeSupport(UnitType type){
        for(SupportModuleCategory category : SupportModuleCategory.values()){
            if(type.hasNativeSupport(category)) return true;
        }
        return false;
    }

    /**
     * Catalogue heading plus the shortcut that folds or unfolds every section under it,
     * so a catalogue of five tiers does not have to be folded section by section.
     */
    /**
     * Line for a catalogue with nothing to offer, with the padlock that says "no module fits
     * this hull right now" - the reason the section is empty, and not a missing catalogue.
     */
    private void lockedLine(String key){
        //the minimal Android catalogue has no room for empty-section explanations
        if(minimalCatalogue()) return;
        list.table(row -> {
            row.left();
            row.image(Icon.lockSmall).size(26f).padRight(8f).get().setColor(Pal.gray);
            //the width leaves room for the padlock on its left, so the row stays inside the pane
            row.add(text(key)).color(Color.lightGray).left().width(textWidth() - 34f).wrap();
        }).left().padBottom(4f).row();
    }

    private void heading(String key, Seq<String> sectionKeys){
        //the lambda below runs later, so the state has to be captured as a plain value
        boolean allCollapsed = true;
        for(String section : sectionKeys){
            if(!collapsed(section)){
                allCollapsed = false;
                break;
            }
        }
        boolean collapse = !allCollapsed;

        list.table(header -> {
            header.left();
            //a Label resolves the arc "@key" prefix on its own, but Core.bundle.get does not
            header.add(text(key)).style(Styles.outlineLabel).left().growX();
            header.button(collapse ? "@weapon.module.collapseall" : "@weapon.module.expandall",
                Styles.cleart, () -> {
                    for(String section : sectionKeys) setCollapsed(section, collapse);
                    rebuild();
                });
        }).growX().padBottom(4f).row();
    }

    /**
     * A collapsible section: the header carries the title and the item count, and clicking
     * it shows or hides the grid below. The eye icon is the usual show/hide affordance.
     */
    private void section(Section<?> section, Runnable grid){
        boolean hidden = collapsed(section.key);
        list.button(Core.bundle.format("weapon.module.header", section.title, section.items.size),
                hidden ? Icon.eyeOff : Icon.eye, Styles.grayt, () -> {
                    setCollapsed(section.key, !hidden);
                    rebuild();
                })
            .growX().pad(3f).padBottom(2f).row();

        if(!hidden) grid.run();
    }

    /** @return whether the section is folded away, remembered per session and between sessions. */
    private static boolean collapsed(String section){
        return Core.settings.getBool(settingKey(section), false);
    }

    private static void setCollapsed(String section, boolean value){
        Core.settings.put(settingKey(section), value);
    }

    private static String settingKey(String section){
        return "turret.loadout.collapsed." + section;
    }

    /** every turret section key: one per footprint */
    private static Seq<String> turretKeys(){
        Seq<String> keys = new Seq<>(String.class);
        for(int size = 1; size <= 5; size++) keys.add("turret-" + size);
        return keys;
    }

    /** every weapon-module section key: one per tier, plus the hulls without one */
    private static Seq<String> weaponKeys(){
        Seq<String> keys = new Seq<>(String.class);
        for(int tier = 0; tier <= 5; tier++) keys.add("weapon-tier-" + tier);
        return keys;
    }

    /** every support-module section key: one per effect */
    private static Seq<String> supportKeys(){
        Seq<String> keys = new Seq<>(String.class);
        for(SupportModuleCategory category : SupportModuleCategory.values()) keys.add("support-" + category.name());
        return keys;
    }

    /** every wall-plate section key: one per footprint, exactly like the turret catalogue */
    private static Seq<String> wallKeys(){
        Seq<String> keys = new Seq<>(String.class);
        for(int size = 1; size <= 5; size++) keys.add("wall-" + size);
        return keys;
    }

    /** recomputes the card metrics for the current screen width */
    private void cardMetrics(){
        if(mobile){
            //A module card is a reading surface, so on phones it keeps a fixed physical size
            //instead of shrinking with the UI scale.
            float unit = 1f / Scl.scl(1f);
            //Four cards to a row, and the four must fit: the card is a quarter of the catalogue
            //column, so the names and the shot types have room to be read instead of breaking in
            //the middle of a word. The width comes from the pane's viewport - never from the
            //content table, whose width is inflated by the longest line ever added to it. The
            //extra subtraction leaves slack so rounding in the inner cells can never push the
            //fourth card under the slot rail.
            float available = cataloguePaneWidth() - 12f;
            cardWidth = Math.max(84f * unit, available / columns() - 12f);
            btnSize = Mathf.clamp(cardWidth * 0.62f, 36f, 190f);
            imgSize = btnSize;
            //two text lines under the icon, so one- and two-line labels still line up
            nameLineHeight = Math.max(16f, cardWidth * 0.22f);
            roleLineHeight = Math.max(14f, cardWidth * 0.2f);
            cardMinHeight = btnSize + nameLineHeight + roleLineHeight + 34f;
        }else{
            float u = DesktopLayout.scale();
            cardWidth = 168f * u;
            btnSize = 98f * u;
            imgSize = 68f * u;
            nameLineHeight = 40f * u;
            roleLineHeight = 32f * u;
            cardMinHeight = 186f * u;
        }
    }

    /**
     * @return an estimate of the catalogue column in raw pixels, used only before the first
     * layout. The rail is a cell width, so it must be scaled before it is subtracted from the
     * screen; the extra margin stands for the dialog padding the estimate cannot see.
     */
    private float catalogueWidth(){
        return Core.graphics.getWidth() - Scl.scl(slotWidth() + railScrollWidth() + 48f);
    }

    /** columns that fit the catalogue pane, not the whole screen: the slot rail takes the rest */
    private int columns(){
        if(mobile){
            //four to a row on Android: the card is sized from that quarter of the catalogue, so
            //the rail and the cards always agree on how many fit
            //(six on a horizontal screen, where quarter-width cards would be taller than the view)
            return HudFragment.compactWide() ? 6 : 4;
        }
        //the pane is laid out by the frame it is drawn, so its width is only known the second time
        float width = list.getWidth() > 1f
            ? list.getWidth() - Scl.scl(24f)
            : Core.graphics.getWidth() - slotWidth() - Scl.scl(60f);
        return Mathf.clamp((int)(width / Scl.scl(cardWidth + 18f)), 3, 8);
    }

    /** a new left-aligned grid attached to the scrolling list */
    private Table newGrid(){
        Table grid = new Table();
        grid.left();
        list.add(grid).growX().row();
        return grid;
    }

    /** Dorsal budget consumed by a footprint, in px². */
    private static float budget(int size){
        return size * TurretSlot.pxTile;
    }

    /**
     * @return the sprite of a weapon: the turret block icon for a turret module, the weapon's
     * own sprite otherwise. A weapon sprite that the atlas does not carry falls back to a
     * generic module glyph, never to the hull's icon - the hull would read as "this module
     * turns my unit into a ship", which it does not.
     */
    private static Drawable weaponIcon(@Nullable Weapon weapon){
        if(weapon instanceof TurretWeapon turret) return new TextureRegionDrawable(turret.turret.uiIcon);
        return weapon != null && weapon.region != null && weapon.region.found()
            ? new TextureRegionDrawable(weapon.region) : Icon.turret;
    }

    /** One collapsible category of a catalogue. */
    private static final class Section<T>{
        final String key, title;
        final Seq<T> items = new Seq<>();

        Section(String key, String title){
            this.key = key;
            this.title = title;
        }
    }

    /**
     * Groups items into ordered sections, one per distinct key, preserving arrival order so
     * sorting stays with the caller's comparator. The caller supplies the key (which
     * sections exist) and the localized title.
     */
    private static <T> Seq<Section<T>> sections(Seq<T> items, Func<T, String> key, Func<T, String> title){
        Seq<Section<T>> sections = new Seq<>(Section.class);
        for(T item : items){
            String k = key.get(item);
            Section<T> section = sections.find(s -> s.key.equals(k));
            if(section == null) sections.add(section = new Section<>(k, title.get(item)));
            section.items.add(item);
        }
        return sections;
    }

    /**
     * @return the bundle text of a key written with or without the arc {@code @} prefix.
     * Widgets such as {@code Label} strip the prefix themselves; reading it manually does not.
     */
    private static String text(String key){
        return Core.bundle.get(key.startsWith("@") ? key.substring(1) : key);
    }

    /**
     * One card of the module grids.
     *
     * <p>Every card has the same three lines - <b>name</b>, <b>role</b> (the shot type or the
     * support category) and the <b>footprint</b> badge - and the whole square answers to a
     * click, with the sprite drawn as large as the card allows. The dorsal budget in px², a
     * number too large to read at a glance, lives in the tooltip instead. Cards that occupy a
     * dorsal slot are drag sources: {@code placeAt} drops the module into the slot it is
     * released over, while a click mounts it in the armed or first free slot.
     *
     * @param mount click handler: mounts in the armed slot, or in the first free one
     * @param placeAt drop handler for one specific dorsal slot, or null for support modules
     * @param locked reason the module does not fit right now, or null when it does. A locked
     *     card keeps its place in the grid - so mounting never rearranges the catalogue under
     *     the player's cursor - and shows a padlock with the reason instead of mounting.
     * @param info content whose existing info dialog the corner (i) button opens, or null.
     *     Weapon modules show their source hull, since a {@code Weapon} is not content.
     */
    private void moduleCard(Table grid, Drawable icon, String name, String role, int size, float cost,
        Runnable mount, @Nullable Boolf<Integer> placeAt, @Nullable String locked,
        @Nullable UnlockableContent info){
        //a locked card is dimmed: same size, same place, no interaction
        Drawable background = locked == null ? Tex.pane : tinted(Tex.whiteui, Color.darkGray);
        Table card = grid.table(background, cell -> {
            cell.margin(6f).top();
            cell.image(icon).size(btnSize).scaling(Scaling.fit).padBottom(4f).expandX().left();
            //corner (i) button: opens the game's existing content info dialog. The empty
            //placeholder keeps the two-column layout stable for cards without content.
            if(info != null){
                cell.add(infoIcon(info)).size(infoIconSize).top().right().tooltip(Core.bundle.get("info.title"));
            }else{
                cell.add().size(infoIconSize);
            }
            cell.row();
            //the name and the role scale with the card: on phones the cards are narrow, and a
            //full-size label would break the module name in the middle of a word. The width is
            //the card's inner width minus slack (the margin already takes 6 a side), and
            //labelAlign centers the text: cell alignment alone leaves wrapped labels left-set
            cell.add(name).colspan(2).width(cardWidth - 16f).height(nameLineHeight).wrap().center()
                .labelAlign(Align.center).fontScale(mobile ? 0.72f : 1f).padTop(2f).row();
            //the role line carries the shot type or the support category, or the lock reason.
            //Both lines have an explicit width and height: a wrapped label without a width has
            //a preferred width of zero, so arc breaks the text after every glyph
            String line = locked != null ? locked : role;
            cell.add(line == null ? "" : line).colspan(2).width(cardWidth - 16f).height(roleLineHeight)
                .color(locked == null ? Color.lightGray : Pal.remove)
                .fontScale(mobile ? 0.72f : 0.85f).center().labelAlign(Align.center).wrap().row();
            cell.add(Core.bundle.format("weapon.module.footprint", size, size)).colspan(2)
                .color(sizeColor(size)).fontScale(mobile ? 0.7f : 0.85f).center();
        }).width(cardWidth).minHeight(cardMinHeight).pad(2f).tooltip(tooltip(name, role, size, cost))
            .get();

        //a locked card is inert for mounting, but its info button stays clickable
        if(locked != null){
            card.touchable = Touchable.childrenOnly;
            return;
        }

        //clicking anywhere on the card mounts it, so there is no dead border around the icon
        card.addListener(new ClickListener(){
            @Override
            public void clicked(InputEvent event, float x, float y){
                mount.run();
            }
        });
        //Android uses tap-to-mount: sockets and catalogue are separate screens, so a card can
        //no longer be dragged onto a visible slot. Leaving the drag here only fights scrolling.
        if(placeAt != null && !android) card.addListener(new CardDrag(icon, size, placeAt));
    }

    /**
     * @return the corner (i) icon that opens the game's existing content info dialog.
     *
     * <p>The touching stops at the icon: the card's click listener would otherwise mount the
     * module, and its drag listener would start a drag when the player only wanted information.</p>
     */
    private static Image infoIcon(UnlockableContent content){
        Image icon = new Image(Icon.info);
        icon.addListener(new ClickListener(){
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, arc.input.KeyCode button){
                boolean handled = super.touchDown(event, x, y, pointer, button);
                event.stop();
                return handled;
            }

            @Override
            public void clicked(InputEvent event, float x, float y){
                ui.content.show(content);
            }
        });
        return icon;
    }

    /**
     * @return why a dorsal module has no room right now.
     *
     * <p>The rail already advertises only the space that can still be filled, so a locked card
     * always means "there is no slot this module fits" - the dorsal budget is no longer worth a
     * separate message, and naming it only added jargon to a decision the UI already made.</p>
     */
    private String reasonNoRoom(){
        return Core.bundle.get("weapon.module.locked.slot");
    }

    /** @return why a support module cannot be installed: its category is already taken. */
    private String reasonNoSupport(Block block){
        SupportModuleCategory category = SupportModuleCategory.of(block);
        return unit.hasSupportCategory(category)
            ? Core.bundle.get("weapon.module.locked.installed")
            : Core.bundle.get("weapon.module.locked.slot");
    }

    /**
     * Drags a module card over the slot strip: a ghost follows the pointer and dropping it
     * on a free dorsal slot mounts the module in that exact slot.
     */
    private class CardDrag extends DragListener{
        private final Drawable icon;
        private final int size;
        private final Boolf<Integer> place;
        private @Nullable Image ghost;

        CardDrag(Drawable icon, int size, Boolf<Integer> place){
            this.icon = icon;
            this.size = size;
            this.place = place;
        }

        /**
         * The pane's flick-scroll listener also watches this touch and cancels the touch focus
         * as soon as the pointer moves, which would abort the drag. Stopping the event here
         * keeps the drag in this listener's hands.
         */
        @Override
        public boolean touchDown(InputEvent event, float x, float y, int pointer, int button){
            boolean handled = super.touchDown(event, x, y, pointer, button);
            if(handled) event.stop();
            return handled;
        }

        @Override
        public void dragStart(InputEvent event, float x, float y, int pointer){
            ghost = new Image(icon);
            float g = Scl.scl(size * 12f + 20f);
            ghost.setSize(g, g);
            ghost.setColor(1f, 1f, 1f, 0.75f);
            Core.scene.add(ghost);
            drag(event, x, y, pointer);
        }

        @Override
        public void drag(InputEvent event, float x, float y, int pointer){
            if(ghost == null) return;
            ghost.setPosition(event.stageX - ghost.getWidth() / 2f, event.stageY - ghost.getHeight() / 2f);

            //the slot under the pointer lights up, so it is clear where the module will land
            int slot = -1;
            SlotTag tag = tagAt(event.stageX, event.stageY);
            if(tag != null && mountedAt(tag.index) == null) slot = tag.index;

            if(slot != hoverSlot){
                hoverSlot = slot;
                paintSlot(slot);
            }
        }

        @Override
        public void dragStop(InputEvent event, float x, float y, int pointer){
            if(ghost != null){
                ghost.remove();
                ghost = null;
            }
            int slot = hoverSlot;
            hoverSlot = -1;
            paintSlot(-1);

            SlotTag tag = tagAt(event.stageX, event.stageY);
            //a release over a free slot mounts there; anything else cancels the drag
            if(slot >= 0 && place.get(slot)){
                if(armedSlot == slot) armedSlot = -1;
                changed.run();
                rebuild();
            }
        }
    }

    /**
     * Drags a module already mounted: the ghost follows the pointer and letting go away
     * from the slot strip removes the module.
     */
    private class SlotDrag extends DragListener{
        private final Weapon weapon;
        private @Nullable Image ghost;

        SlotDrag(Weapon weapon){
            this.weapon = weapon;
        }

        //see CardDrag#touchDown: the pane's flick scroll would otherwise cancel this drag
        @Override
        public boolean touchDown(InputEvent event, float x, float y, int pointer, int button){
            boolean handled = super.touchDown(event, x, y, pointer, button);
            if(handled) event.stop();
            return handled;
        }

        @Override
        public void dragStart(InputEvent event, float x, float y, int pointer){
            ghost = new Image(weaponIcon(weapon));
            ghost.setSize(Scl.scl(72f), Scl.scl(72f));
            ghost.setColor(1f, 1f, 1f, 0.75f);
            Core.scene.add(ghost);
            drag(event, x, y, pointer);
        }

        @Override
        public void drag(InputEvent event, float x, float y, int pointer){
            if(ghost == null) return;
            ghost.setPosition(event.stageX - ghost.getWidth() / 2f, event.stageY - ghost.getHeight() / 2f);
        }

        @Override
        public void dragStop(InputEvent event, float x, float y, int pointer){
            if(ghost != null){
                ghost.remove();
                ghost = null;
            }

            //released over a slot square: nothing to do, the module is already mounted
            if(tagAt(event.stageX, event.stageY) != null) return;

            if(unit.removeWeapon(weapon)){
                if(weapon.slotIndex == armedSlot) armedSlot = -1;
                changed.run();
                rebuild();
            }
        }
    }

    /** @return the dorsal slot under a stage position, if any. */
    private static @Nullable SlotTag tagAt(float stageX, float stageY){
        Element hit = Core.scene.hit(stageX, stageY, true);
        while(hit != null){
            if(hit.userObject instanceof SlotTag tag) return tag;
            hit = hit.parent;
        }
        return null;
    }

    /** Tints the slot highlighted by the drag in progress. */
    private void paintSlot(int index){
        for(int i = 0; i < slotBoxes.size; i++){
            Table box = slotBoxes.get(i);
            box.setBackground(i == index || i == armedSlot
                ? tinted(Tex.pane, Pal.accent)
                //a slot the catalogue cannot fill keeps its dimmed, locked background
                : i < lockedSlots.length && lockedSlots[i] ? tinted(Tex.pane, Color.darkGray) : Tex.pane);
        }
    }

    /** Marks a slot square so a drop can be resolved back to a slot index. */
    private static final class SlotTag{
        final int index;

        SlotTag(int index){
            this.index = index;
        }
    }

    /** Card tooltip: full name, role and the dorsal footprint. */
    private static String tooltip(String name, String role, int size, float cost){
        StringBuilder text = new StringBuilder(name);
        if(role != null) text.append('\n').append(role);
        if(cost > 0f) text.append('\n').append(Core.bundle.format("turret.loadout.size", size, size, (int)(cost * cost)));
        return text.toString();
    }

    /** Footprint colors on the usual green/yellow/red scale: 1x1, 2x2, larger. */
    private static Color sizeColor(int size){
        return size <= 1 ? Pal.heal : size == 2 ? Pal.accent : Pal.remove;
    }

    /** Representative block icon for a built-in support effect. */
    private static Block nativeIcon(SupportModuleCategory category){
        return switch(category){
            case repair -> Blocks.mender;
            case overdrive -> Blocks.overdriveProjector;
            case force -> Blocks.forceProjector;
            case tractor -> Blocks.parallax;
            case pointDefense -> Blocks.segment;
            case unitRepair -> Blocks.repairPoint;
            case liquid -> Blocks.wave;
            case transport -> Blocks.massDriver;
            case mining -> Blocks.mechanicalDrill;
            //walls and ramparts: all of them are armour, so the representative icon is the
            //simplest plate in the category
            case armor -> Blocks.copperWall;
            case cargo -> Blocks.container;
            case tank -> Blocks.liquidTank;
        };
    }

    /** One row of the installed list: every mount that resolves to the same display name. */
    private static final class Installed{
        final String name;
        final Weapon weapon;
        int count;

        Installed(String name, Weapon weapon){
            this.name = name;
            this.weapon = weapon;
        }
    }

    private static String weaponName(Weapon weapon){
        if(weapon instanceof TurretWeapon turretWeapon){
            return turretWeapon.turret.localizedName;
        }
        if(weapon.moduleDisplayName != null && !weapon.moduleDisplayName.isEmpty()){
            return weapon.moduleDisplayName;
        }
        String key = "weapon." + weapon.name + ".name";
        if(Core.bundle.has(key)) return Core.bundle.get(key);
        //native hull weapons have no bundle key: name them by the shot they fire, so a
        //hardpoint never shows an internal id such as "missiles-mount"
        return WeaponModules.shotLabel(weapon);
    }
}
