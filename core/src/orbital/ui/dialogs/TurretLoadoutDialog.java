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
import orbital.content.WeaponModules;
import orbital.ctype.*;
import orbital.entities.units.*;
import orbital.game.ModuleTiers;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.*;
import orbital.world.blocks.defense.turrets.*;

import static orbital.Vars.*;
import static orbital.ui.dialogs.TurretLoadoutCatalog.*;

/** Equipment pages on narrow screens, catalogue alongside the slot rail on wide screens. */
public class TurretLoadoutDialog extends BaseDialog{
    private final Table header = new Table(), filters = new Table(), columns = new Table();
    private final Table catalogue = new Table(), side = new Table(), tabs = new Table();
    private final Table list = new Table(), slots = new Table();
    private final ScrollPane pane, rail;
    private float builtWidth = -1f, builtRailWidth = -1f, screenWidth, screenHeight;
    private @Nullable Unit unit;
    private Runnable changed = () -> {};
    private int armedSlot = -1, hoverSlot = -1;
    private @Nullable SupportModuleCategory focusedSupport;
    private float cardWidth, btnSize;
    private int cardColumns;
    private final Seq<String> visibleSections = new Seq<>();
    private final Seq<Table> slotBoxes = new Seq<>();
    private boolean[] lockedSlots = {};
    private CatalogFilter filter = CatalogFilter.all;
    private int tierFilter = ModuleTiers.all;
    private Page page = Page.slots;

    private enum Page{ slots, catalogue, equipped }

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
        return TurretLoadoutLayout.separatePages(DesktopLayout.width(), Core.graphics.isPortrait());
    }

    public TurretLoadoutDialog(){
        super("@turret.loadout.title");
        cont.top();
        cont.add(header).growX().row();
        cont.add(columns).grow().row();
        catalogue.add(filters).growX().row();
        pane = catalogue.pane(t -> t.top().left().add(list).growX()).grow().scrollX(false).get();
        side.add(tabs).growX().row();
        rail = side.pane(t -> t.top().left().add(slots).growX()).grow().scrollX(false).get();
        addCloseListener();
    }

    private void applyView(){
        screenWidth = DesktopLayout.width();
        screenHeight = DesktopLayout.height();
        columns.clearChildren();
        if(splitScreens()){
            columns.add(page == Page.catalogue ? catalogue : side).grow();
        }else{
            columns.add(catalogue).grow();
            columns.add(side).width(slotWidth() + railScrollWidth()).growY().padLeft(6f);
        }
        columns.invalidateHierarchy();
    }

    private void navigation(){
        header.clearChildren();
        tabs.clearChildren();
        float size = DesktopLayout.s(44f);
        header.button(Icon.cancel, Styles.clearNonei, this::hide).size(size).tooltip("@close")
            .get().resizeImage(size * 0.52f);
        if(splitScreens()){
            tab(header, "@weapon.module.slots", Page.slots);
            tab(header, "@turret.loadout.catalogue", Page.catalogue);
            tab(header, "@turret.loadout.equipped", Page.equipped);
        }else{
            header.image(unit.type.uiIcon).size(size * 0.75f).scaling(Scaling.fit).padLeft(8f);
            header.add(unit.type.localizedName).left().padLeft(8f).color(Pal.accent);
            header.add(budgetLabel()).growX().left().padLeft(16f).color(Color.lightGray).fontScale(0.85f);
            tab(tabs, "@weapon.module.slots", Page.slots);
            tab(tabs, "@turret.loadout.equipped", Page.equipped);
        }
        if(unit.wallMounts.length > 0){
            header.button(Icon.fill, Styles.clearNonei, this::showWallColorPicker).size(size)
                .tooltip(Core.bundle.get("wall.color.select")).get().getStyle().imageUpColor =
                    WallMount.sessionTint == null ? Color.lightGray : WallMount.sessionTint;
        }
        header.button(Icon.info, Styles.clearNonei, () -> ui.showInfo(Core.bundle.get("turret.loadout.help")))
            .size(size).tooltip("@info.title").get().resizeImage(size * 0.54f);
    }

    private String budgetLabel(){
        return Core.bundle.format("turret.loadout.capacity",
            (int)(unit.loadoutCost() + unit.wallLoadoutCost()), (int)unit.type.dorsalBudget());
    }

    private void tab(Table row, String label, Page value){
        TextButton button = row.button(label, Styles.flatTogglet, () -> {
            if(page != value){
                page = value;
                armedSlot = -1;
                focusedSupport = null;
                rail.setScrollYForce(0f);
                applyView();
                rebuild();
            }
        }).growX().height(DesktopLayout.s(44f)).pad(2f).update(b -> b.setChecked(page == value)).get();
        button.getLabel().setFontScale(splitScreens() && screenWidth < 460f ? 0.71f : 0.88f);
    }

    private void openCatalogue(@Nullable SupportModuleCategory category){
        focusedSupport = category;
        if(category != null) armedSlot = -1;
        pane.setScrollYForce(0f);
        tierFilter = ModuleTiers.all;
        filter = CatalogFilter.all;
        if(splitScreens()) page = Page.catalogue;
        applyView();
        rebuild();
    }

    private boolean focused(){
        return armedSlot >= 0 || focusedSupport != null;
    }

    private void mounted(){
        if(focused() && splitScreens()) page = Page.slots;
        armedSlot = -1;
        focusedSupport = null;
        changed.run();
        applyView();
        rebuild();
    }

    static float slotWidth(){
        return TurretLoadoutLayout.railWidth(DesktopLayout.width(), DesktopLayout.scale());
    }

    /** Width reserved by Arc for a vertical scrollbar in screen pixels. */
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
        float raw = pane.getWidth() > 1f
            ? pane.getWidth() - railScrollWidth()
            : catalogueWidth();
        return Math.max(100f, raw / Scl.scl(1f));
    }

    private float railContentWidth(){
        float raw = rail.getWidth() - railScrollWidth();
        return raw > 1f ? raw / Scl.scl(1f) : slotWidth();
    }

    public void show(Unit unit, Runnable changed){
        this.unit = unit;
        this.changed = changed;
        armedSlot = -1;
        //the equipment screen always opens on the full catalogue; a filter left from the last
        //unit would hide half the modules the player came to see
        filter = CatalogFilter.all;
        focusedSupport = null;
        tierFilter = ModuleTiers.all;
        page = Page.slots;
        pane.setScrollYForce(0f);
        rail.setScrollYForce(0f);
        builtWidth = builtRailWidth = -1f;
        applyView();
        rebuild();
        show();
    }

    @Override
    public void act(float delta){
        super.act(delta);
        if(!isShown() || unit == null) return;
        boolean resized = !Mathf.equal(screenWidth, DesktopLayout.width()) || !Mathf.equal(screenHeight, DesktopLayout.height());
        if(resized){
            if(!splitScreens() && page == Page.catalogue) page = Page.slots;
            applyView();
        }
        if(resized || !Mathf.equal(pane.getWidth(), builtWidth) || !Mathf.equal(rail.getWidth(), builtRailWidth)){
            rebuild();
        }
    }

    private void rebuild(){
        if(unit == null) return;
        builtWidth = pane.getWidth();
        builtRailWidth = rail.getWidth();
        float keep = pane.getScrollY();
        navigation();
        list.clearChildren();
        filters.clearChildren();
        slots.clearChildren();
        slots.top().left().margin(5f);
        slots.defaults().left().pad(2f);
        list.top().left().margin(5f);
        slotBoxes.clear();
        visibleSections.clear();
        hoverSlot = -1;
        lockedSlots = new boolean[unit.type.turretSlots.size];
        if(page == Page.equipped){
            new TurretLoadoutEquipment(slots, unit, changed, this::rebuild);
        }else if(!splitScreens() || page == Page.slots){
            rebuildSlots();
        }
        if(!splitScreens() || page == Page.catalogue){
            cardMetrics();
            if(focusedSupport != null){
                rebuildSupportGrid(focusedSupport);
            }else{
                if(filter == CatalogFilter.all || filter == CatalogFilter.weapons){
                    rebuildTurretGrid();
                    rebuildWeaponGrid();
                }
                if(filter == CatalogFilter.all || filter == CatalogFilter.support || filter == CatalogFilter.drills){
                    if(filter != CatalogFilter.drills) rebuildWallGrid();
                    if(armedSlot < 0) rebuildSupportGrid(filter == CatalogFilter.drills ? SupportModuleCategory.mining : null);
                }
            }
            rebuildFilters();
            if(list.getChildren().isEmpty()){
                list.add(tierFilter == ModuleTiers.all ? "@turret.loadout.empty" : "@turret.loadout.notier")
                    .color(Color.lightGray).width(cataloguePaneWidth() - 16f).wrap().center().padTop(18f);
            }
        }
        if(DesktopLayout.active()){
            for(Table panel : new Table[]{header, tabs, filters, list, slots}){
                DesktopLayout.scaleLabels(panel, DesktopLayout.scale());
            }
        }
        restoreScroll(keep);
    }

    private void rebuildFilters(){
        filters.table(row -> {
            row.defaults().growX().height(DesktopLayout.s(42f)).pad(2f);
            if(focused()){
                String target = armedSlot >= 0 ? Core.bundle.format("weapon.module.slot.armed", armedSlot + 1)
                    : Core.bundle.get((focusedSupport.internal() ? "turret.loadout." : "support.category.") + focusedSupport.name());
                row.add(target).color(Pal.accent).left().padLeft(10f).wrap();
                row.button("@turret.loadout.filter.all", Icon.list, Styles.grayt, () -> setFilter(CatalogFilter.all));
                return;
            }
            boolean narrow = cataloguePaneWidth() < 530f * DesktopLayout.scale();
            category(row, "@turret.loadout.filter.all", Icon.list, CatalogFilter.all, narrow, () -> setFilter(CatalogFilter.all));
            category(row, "@turret.loadout.filter.weapons", Icon.turret, CatalogFilter.weapons, narrow, () -> setFilter(CatalogFilter.weapons));
            category(row, "@turret.loadout.filter.support", Icon.defense, CatalogFilter.support, narrow, () -> setFilter(CatalogFilter.support));
            category(row, "@turret.loadout.filter.drills", Icon.icons.get("production", Icon.cancel), CatalogFilter.drills, narrow, () -> setFilter(CatalogFilter.drills));
        }).growX().row();
        filters.table(row -> {
            row.defaults().growX().height(DesktopLayout.s(36f)).pad(2f);
            row.button("@turret.loadout.tier.all", Styles.flatTogglet, () -> setTierFilter(ModuleTiers.all))
                .update(b -> b.setChecked(tierFilter == ModuleTiers.all)).get().getLabel().setFontScale(0.8f);
            for(int tier = ModuleTiers.min; tier <= ModuleTiers.max; tier++){
                int value = tier;
                row.button(ModuleTiers.label(tier), Styles.flatTogglet, () -> setTierFilter(value))
                    .update(b -> b.setChecked(tierFilter == value)).get().getLabel().setFontScale(0.8f);
            }
            if(visibleSections.size > 1){
                boolean collapse = visibleSections.contains(key -> !collapsed(key));
                row.button(collapse ? Icon.eyeOff : Icon.eye, Styles.clearNonei, () -> {
                    for(String section : visibleSections) setCollapsed(section, collapse);
                    pane.setScrollYForce(0f);
                    rebuild();
                }).width(DesktopLayout.s(40f)).tooltip(Core.bundle.get(collapse
                    ? "weapon.module.collapseall" : "weapon.module.expandall")).get().resizeImage(DesktopLayout.s(23f));
            }
        }).growX().row();
    }

    private void category(Table row, String key, Drawable icon, CatalogFilter value, boolean narrow, Runnable action){
        TextButton button = narrow ? row.button(key, Styles.flatTogglet, action).get()
            : row.button(key, icon, Styles.flatTogglet, action).get();
        button.update(() -> button.setChecked(filter == value));
        button.getLabel().setFontScale(narrow ? 0.78f : 0.9f);
    }

    private void setTierFilter(int value){
        int next = tierFilter == value ? ModuleTiers.all : value;
        if(tierFilter == next) return;
        tierFilter = next;
        pane.setScrollYForce(0f);
        rebuild();
    }

    /** Switches the catalogue filter; mounting a module keeps the chosen category. */
    private void setFilter(CatalogFilter value){
        if(filter == value && !focused()) return;
        focusedSupport = null;
        armedSlot = -1;
        filter = value;
        //the filtered catalogue is shorter, so the old offset would open it mid-way
        pane.setScrollYForce(0f);
        rebuild();
    }

    /**
     * Puts the catalogue back where it was. The value is applied immediately and re-clamped
     * on the next frame, because the pane is only laid out after the rebuild returns and the
     * content may have grown (new module) or shrunk (removed one).
     */
    private void restoreScroll(float offset){
        pane.setScrollYForce(offset);
        float applied = offset;
        Core.app.post(() -> {
            if(isShown()) pane.setScrollYForce(Mathf.clamp(applied, 0f, Math.max(0f, pane.getMaxY())));
        });
    }

    private void rebuildSlots(){
        float available = Math.max(100f, railContentWidth() - 16f);
        int perRow = TurretLoadoutLayout.columns(available, DesktopLayout.s(96f));
        float boxSize = Math.min(DesktopLayout.s(130f), TurretLoadoutLayout.cellWidth(available, perRow, 6f));
        float slotImg = Math.min(DesktopLayout.s(43f), boxSize * 0.44f);
        int occupied = unit.mountedTurrets() + unit.wallMounts.length;
        slots.table(row -> {
            row.add(Core.bundle.format("turret.loadout.dorsal", occupied, unit.type.turretSlots.size)).color(Pal.accent).left();
            row.add().growX();
            if(splitScreens()) row.add(budgetLabel()).right().fontScale(0.78f).color(Color.lightGray);
        }).growX().row();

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
                        ? Core.bundle.get("turret.loadout.locked")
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
                        if(armed) rebuild();
                        else openCatalogue(null);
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
            slots.add("@weapon.module.slot.support").color(Pal.accent).padTop(6f).row();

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
                    name = Core.bundle.get("support.category." + anchor.category.name());
                }else{
                    icon = Icon.add;
                    color = Pal.accent;
                    name = Core.bundle.get("support.category." + anchor.category.name());
                    //on Android the support + is the way into the support catalogue
                    click = () -> openCatalogue(anchor.category);
                }

                slotBox(supportRow, icon, color, name, boxSize, slotImg,
                    locked ? Pal.remove : Color.lightGray, click, null);
                if(count % perRow == 0) supportRow.row();
            }
        }

        //storage bays: one cargo and one liquid bay inside every hull, small ones included,
        //so they are listed for every unit whether or not it has dorsal support anchors
        slots.add("@support.storage.slots").color(Pal.accent).padTop(6f).row();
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
                name = Core.bundle.get("turret.loadout." + category.name());
                click = () -> openCatalogue(category);
            }
            slotBox(bayRow, icon, color, name, boxSize, slotImg, Color.lightGray, click, null);
        }
        Table fixed = new Table().left();
        int count = 0;
        for(WeaponMount mount : unit.mounts){
            if(mount.weapon == null || mount.weapon.removable) continue;
            if(count > 0 && count % perRow == 0) fixed.row();
            slotBox(fixed, weaponIcon(mount.weapon), Color.white, weaponName(mount.weapon), boxSize, slotImg, null, null);
            count++;
        }
        if(count > 0){
            slots.add("@weapon.module.slots.fixed").color(Pal.accent).padTop(6f).row();
            slots.add(fixed).growX().row();
        }
    }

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
            cell.image(icon).size(slotImg).scaling(Scaling.fit).color(iconColor).padTop(2f);
            cell.row();
            TurretLoadoutLayout.caption(cell, label, boxSize - 10f, 0.74f, 38f).color(labelColor).padTop(4f);
        }).width(boxSize).fillY().pad(3f).get();

        if(click != null) TurretLoadoutLayout.clickable(box, click);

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
            if(at.get(armedSlot)) mounted();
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
    public static Drawable tinted(Drawable drawable, Color color){ return TurretLoadoutCatalog.tinted(drawable, color); }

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

    private void rebuildTurretGrid(){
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
            if(armedSlot >= 0 && !unit.canMountAt(turret, armedSlot)) continue;
            turrets.add(turret);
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
                    if(count % cardColumns == 0) grid.row();
                }
            });
        }
    }

    private boolean fitsGroup(WeaponModules.Group group){
        for(WeaponModules.Definition tier : group.tiers){
            if(tier != null && unit.canMountWeaponModuleAt(tier, armedSlot)) return true;
        }
        return false;
    }

    private void rebuildWeaponGrid(){
        Seq<WeaponModules.Group> modules = new Seq<>(WeaponModules.Group.class);
        for(WeaponModules.Group group : WeaponModules.groups()){
            if(group == null || group.tierCount() == 0) continue;
            //hull compatibility only; the lock marks what has no room right now
            if(!unit.type.hasSlotFor(group.size) || !unit.type.fitsSilhouette(group.size)) continue;
            if(tierFilter != ModuleTiers.all && !ModuleTiers.hasTier(group, tierFilter)) continue;
            if(armedSlot >= 0 && !fitsGroup(group)) continue;
            modules.add(group);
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
                    if(inRow % cardColumns == 0) grid.row();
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
    public static boolean supportCatalogEligible(Block block, UnitType type){ return TurretLoadoutCatalog.supportCatalogEligible(block, type); }

    public static boolean wallCatalogEligible(Block block, UnitType type){ return TurretLoadoutCatalog.wallCatalogEligible(block, type); }

    public static int slotCapacity(Unit unit, int slotIndex){ return TurretLoadoutCatalog.slotCapacity(unit, slotIndex); }

    public static boolean supportAnchorAcceptsSomething(Unit unit, int anchorIndex){ return TurretLoadoutCatalog.supportAnchorAcceptsSomething(unit, anchorIndex); }

    /** Wall plates take turret space, so they get a catalogue of their own. */
    private void rebuildWallGrid(){
        Seq<Block> walls = new Seq<>(Block.class);
        for(Block block : content.blocks()){
            if(!wallCatalogEligible(block, unit.type)) continue;
            if(tierFilter != ModuleTiers.all && ModuleTiers.of(block) != tierFilter) continue;
            if(armedSlot >= 0 && !unit.canPlaceWallAt(block, armedSlot)) continue;
            walls.add(block);
        }

        walls.sort((a, b) -> a.size != b.size ? a.size - b.size : a.localizedName.compareTo(b.localizedName));

        for(Section<Block> section : sections(walls, b -> "wall-" + b.size,
            b -> Core.bundle.format("turret.loadout.armor", b.size))){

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
                    if(count % cardColumns == 0) grid.row();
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
        Seq<Block> supports = new Seq<>(Block.class);
        for(Block block : content.blocks()){
            if(only != null && SupportModuleCategory.of(block) != only) continue;
            //the Brocas tab owns the mining category: Suporte and Mostrar tudo never list drills
            if(only == null && SupportModuleCategory.of(block) == SupportModuleCategory.mining) continue;
            if(!supportCatalogEligible(block, unit.type)) continue;
            if(tierFilter != ModuleTiers.all && ModuleTiers.of(block) != tierFilter) continue;
            if(focusedSupport != null && !unit.canMountSupport(block)) continue;
            supports.add(block);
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
                            if(unit.mountSupport(block) != null) mounted();
                        }, null, fits ? null : reasonNoSupport(block), block);
                    if(count % cardColumns == 0) grid.row();
                }
            });
        }
    }

    private void showWallColorPicker(){ TurretLoadoutWallTint.showPicker(unit, changed, this::rebuild); }

    private void section(Section<?> section, Runnable grid){
        if(focusedSupport != null){
            grid.run();
            return;
        }
        visibleSections.add(section.key);
        boolean hidden = collapsed(section.key);
        list.button(Core.bundle.format("weapon.module.header", section.title, section.items.size),
            hidden ? Icon.downOpen : Icon.upOpen, Styles.grayt, () -> {
                setCollapsed(section.key, !hidden);
                rebuild();
            }).growX().height(DesktopLayout.s(36f)).pad(2f).row();
        if(!hidden) grid.run();
    }

    private void cardMetrics(){
        float available = Math.max(100f, cataloguePaneWidth() - 12f);
        cardColumns = TurretLoadoutLayout.columns(available, DesktopLayout.s(104f));
        cardWidth = Math.min(DesktopLayout.s(154f), TurretLoadoutLayout.cellWidth(available, cardColumns, 6f));
        btnSize = Math.min(DesktopLayout.s(76f), cardWidth * 0.56f);
    }

    private float catalogueWidth(){
        float rail = splitScreens() ? 0f : Scl.scl(slotWidth() + 6f) + railScrollWidth();
        return Core.graphics.getWidth() - rail - Scl.scl(24f);
    }

    private Table newGrid(){
        Table grid = new Table();
        grid.left();
        list.add(grid).growX().row();
        return grid;
    }

    private void moduleCard(Table grid, Drawable icon, String name, String role, int size, float cost,
        Runnable mount, @Nullable Boolf<Integer> placeAt, @Nullable String locked,
        @Nullable UnlockableContent info){
        //a locked card is dimmed: same size, same place, no interaction
        Drawable background = locked == null ? Tex.pane : tinted(Tex.whiteui, Color.darkGray);
        String details = tooltip(name, role, size, cost);
        Table card = grid.table(background, cell -> {
            cell.margin(4f).top();
            cell.table(top -> {
                top.add(Core.bundle.format("weapon.module.footprint", size, size))
                    .color(sizeColor(size)).fontScale(0.74f).left();
                top.add().growX();
                if(locked != null) top.image(Icon.lockSmall).size(DesktopLayout.s(14f)).color(Pal.remove);
                if(info != null) top.add(infoIcon(info)).size(DesktopLayout.s(25f)).tooltip(Core.bundle.get("info.title"));
            }).growX().row();
            cell.image(icon).size(btnSize).scaling(Scaling.fit).padBottom(4f).row();
            TurretLoadoutLayout.caption(cell, name, cardWidth - 10f, 0.76f, 36f).padBottom(3f).row();
            if(info instanceof Block block && SupportModuleCategory.isStorage(block)){
                TurretLoadoutLayout.caption(cell, role, cardWidth - 10f, 0.72f, 20f).color(Pal.accent);
            }
        }).width(cardWidth).fillY().pad(3f).tooltip(locked == null ? details : details + "\n[scarlet]" + locked).get();

        if(locked != null){
            card.touchable = Touchable.childrenOnly;
            return;
        }

        TurretLoadoutLayout.clickable(card, mount);
        //Keep vertical swipes available to the catalogue on touch screens.
        if(placeAt != null && !android && !splitScreens() && page == Page.slots) card.addListener(new CardDrag(icon, size, placeAt));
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
                mounted();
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

}
