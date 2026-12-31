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

/** Static catalog eligibility, section preferences, icon resolution, and formatting helpers for TurretLoadoutDialog. */
final class TurretLoadoutCatalog{
    private TurretLoadoutCatalog(){}

    static boolean supportCatalogEligible(Block block, UnitType type){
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
    static boolean wallCatalogEligible(Block block, UnitType type){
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
    static int slotCapacity(Unit unit, int slotIndex){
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
    static boolean supportAnchorAcceptsSomething(Unit unit, int anchorIndex){
        if(unit == null || unit.type == null) return false;
        if(anchorIndex < 0 || anchorIndex >= unit.type.supportAnchors.size) return false;

        for(Block block : content.blocks()){
            if(!supportCatalogEligible(block, unit.type)) continue;
            if(unit.canMountSupportAt(block, anchorIndex)) return true;
        }
        return false;
    }

    static String supportRole(Block block){
        if(SupportModuleCategory.isStorage(block)) return StorageModuleAbility.statText(block);
        return Core.bundle.get("support.category." + SupportModuleCategory.of(block).name());
    }

    /** @return the live contents line of an installed liquid bay: "Water 120/175". */
    static String bayContents(StorageModuleAbility bay){
        if(bay.liquidCapacity <= 0f) return Core.bundle.format("support.storage.items", bay.itemBonus);
        String name = bay.liquid == null ? Core.bundle.get("support.storage.empty") : bay.liquid.localizedName;
        return Core.bundle.format("support.storage.contents", name,
            Strings.autoFixed(bay.liquidAmount, 0), Strings.autoFixed(bay.liquidCapacity, 0));
    }

    static boolean hasNativeSupport(UnitType type){
        for(SupportModuleCategory category : SupportModuleCategory.values()){
            if(type.hasNativeSupport(category)) return true;
        }
        return false;
    }

    static boolean collapsed(String section){
        return Core.settings.getBool(settingKey(section), false);
    }

    static void setCollapsed(String section, boolean value){
        Core.settings.put(settingKey(section), value);
    }

    static String settingKey(String section){
        return "turret.loadout.collapsed." + section;
    }

    /** every turret section key: one per footprint */
    static Seq<String> turretKeys(){
        Seq<String> keys = new Seq<>(String.class);
        for(int size = 1; size <= 5; size++) keys.add("turret-" + size);
        return keys;
    }

    /** every weapon-module section key: one per tier, plus the hulls without one */
    static Seq<String> weaponKeys(){
        Seq<String> keys = new Seq<>(String.class);
        for(int tier = 0; tier <= 5; tier++) keys.add("weapon-tier-" + tier);
        return keys;
    }

    /** every support-module section key: one per effect */
    static Seq<String> supportKeys(){
        Seq<String> keys = new Seq<>(String.class);
        for(SupportModuleCategory category : SupportModuleCategory.values()) keys.add("support-" + category.name());
        return keys;
    }

    /** every wall-plate section key: one per footprint, exactly like the turret catalogue */
    static Seq<String> wallKeys(){
        Seq<String> keys = new Seq<>(String.class);
        for(int size = 1; size <= 5; size++) keys.add("wall-" + size);
        return keys;
    }

    static float budget(int size){
        return size * TurretSlot.pxTile;
    }

    /**
     * @return the sprite of a weapon: the turret block icon for a turret module, the weapon's
     * own sprite otherwise. A weapon sprite that the atlas does not carry falls back to a
     * generic module glyph, never to the hull's icon - the hull would read as "this module
     * turns my unit into a ship", which it does not.
     */
    static Drawable weaponIcon(@Nullable Weapon weapon){
        if(weapon instanceof TurretWeapon turret) return new TextureRegionDrawable(turret.turret.uiIcon);
        return weapon != null && weapon.region != null && weapon.region.found()
            ? new TextureRegionDrawable(weapon.region) : Icon.turret;
    }

    /** One collapsible category of a catalogue. */
    static final class Section<T>{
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
    static <T> Seq<Section<T>> sections(Seq<T> items, Func<T, String> key, Func<T, String> title){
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
    static String text(String key){
        return Core.bundle.get(key.startsWith("@") ? key.substring(1) : key);
    }

    static String tooltip(String name, String role, int size, float cost){
        StringBuilder text = new StringBuilder(name);
        if(role != null) text.append('\n').append(role);
        if(cost > 0f) text.append('\n').append(Core.bundle.format("turret.loadout.size", size, size, (int)(cost * cost)));
        return text.toString();
    }

    /** Footprint colors on the usual green/yellow/red scale: 1x1, 2x2, larger. */
    static Color sizeColor(int size){
        return size <= 1 ? Pal.heal : size == 2 ? Pal.accent : Pal.remove;
    }

    /** Representative block icon for a built-in support effect. */
    static Block nativeIcon(SupportModuleCategory category){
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

    static String weaponName(Weapon weapon){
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

    static Drawable tinted(Drawable drawable, Color color){
        if(drawable instanceof NinePatchDrawable patch) return patch.tint(color);
        if(drawable instanceof TextureRegionDrawable region) return region.tint(color);
        return drawable;
    }
}
