package orbital.ui.dialogs;

import arc.Core;
import arc.graphics.Color;
import arc.struct.ObjectIntMap;
import arc.scene.ui.layout.Table;
import arc.struct.OrderedMap;
import arc.util.Scaling;
import orbital.entities.abilities.StorageModuleAbility;
import orbital.entities.units.*;
import orbital.gen.*;
import orbital.graphics.Pal;
import orbital.type.*;
import orbital.ui.*;

import static orbital.ui.dialogs.TurretLoadoutCatalog.*;

/** Installed equipment and its controls live together, independent of catalogue filters. */
final class TurretLoadoutEquipment{
    private final Table panel;
    private final Unit unit;
    private final Runnable refresh;
    private final float button = DesktopLayout.s(44f);

    TurretLoadoutEquipment(Table panel, Unit unit, Runnable changed, Runnable rebuild){
        this.panel = panel;
        this.unit = unit;
        refresh = () -> {
            changed.run();
            rebuild.run();
        };
        weapons();
        supports();
        TurretLoadoutSupply.build(panel, unit, changed, rebuild);
    }

    private void weapons(){
        OrderedMap<String, Weapon> first = new OrderedMap<>();
        ObjectIntMap<String> counts = new ObjectIntMap<>();
        for(WeaponMount mount : unit.mounts){
            Weapon weapon = mount.weapon;
            if(weapon == null) continue;
            String key = weapon.removable + ":" + weaponName(weapon);
            if(!first.containsKey(key)) first.put(key, weapon);
            counts.increment(key, 0, 1);
        }
        if(first.size == 0) return;
        heading("@turret.loadout.filter.weapons");
        for(String key : first.orderedKeys()){
            Weapon weapon = first.get(key);
            int count = counts.get(key, 0);
            Table row = row();
            row.image(weaponIcon(weapon)).size(button * 0.8f).scaling(Scaling.fit);
            name(row, weaponName(weapon) + (count > 1 ? "  [accent]×" + count : ""));
            boolean auto = unit.weaponAimsSelf(weapon);
            row.button(auto ? Icon.filter : Icon.move, Styles.clearNonei, () -> {
                unit.setWeaponAimsSelf(weapon, !unit.weaponAimsSelf(weapon));
                refresh.run();
            }).size(button).tooltip(Core.bundle.get(auto ? "module.aim.auto" : "module.aim.manual")
                + "\n" + Core.bundle.get("module.aim.hint"))
                .get().getStyle().imageUpColor = auto ? Pal.accent : Color.lightGray;
            if(weapon.removable){
                remove(row, () -> unit.removeWeapon(weapon));
            }else{
                locked(row);
            }
        }
    }

    private void supports(){
        boolean hasHeading = false;
        for(SupportMount mount : unit.supportMounts){
            if(mount == null || mount.block == null) continue;
            if(!hasHeading) heading("@turret.loadout.filter.support");
            hasHeading = true;
            Table row = row();
            row.image(mount.block.uiIcon).size(button * 0.8f).scaling(Scaling.fit);
            row.table(labels -> {
                name(labels, mount.block.localizedName);
                if(mount.ability instanceof StorageModuleAbility bay){
                    labels.row();
                    labels.label(() -> bayContents(bay)).growX().left().wrap().fontScale(0.75f).color(Color.lightGray);
                }
            }).growX();
            row.button(Icon.power, Styles.clearNonei, () -> {
                mount.setActive(unit, !mount.active);
                refresh.run();
            }).size(button).tooltip(Core.bundle.get("support.hud.toggle"))
                .get().getStyle().imageUpColor = mount.active ? Pal.heal : Pal.remove;
            remove(row, () -> unit.removeSupportMount(mount));
        }
        for(SupportModuleCategory category : SupportModuleCategory.values()){
            if(!unit.type.hasNativeSupport(category)) continue;
            if(!hasHeading) heading("@turret.loadout.filter.support");
            hasHeading = true;
            Table row = row();
            row.image(nativeIcon(category).uiIcon).size(button * 0.8f).scaling(Scaling.fit);
            name(row, Core.bundle.get("support.category." + category.name()));
            locked(row);
        }
        if(unit.wallMounts.length > 0) heading("@support.category.armor");
        for(WallMount plate : unit.wallMounts){
            if(plate == null || plate.block == null) continue;
            Table row = row();
            row.image(plate.block.uiIcon).size(button * 0.8f).scaling(Scaling.fit);
            name(row, plate.block.localizedName);
            remove(row, () -> unit.removeWallMount(plate));
        }
    }

    private void heading(String key){
        panel.add(key).color(Pal.accent).left().padTop(6f).row();
    }

    private Table row(){
        Table entry = panel.table(Styles.grayPanel).growX().pad(2f).get().margin(4f);
        panel.row();
        return entry;
    }

    private void name(Table row, String text){
        row.add(text).left().growX().wrap().fontScale(0.86f).padLeft(6f);
    }

    private void locked(Table row){
        row.image(Icon.lockSmall).size(button * 0.5f).pad(button * 0.25f).color(Color.lightGray);
    }

    private void remove(Table row, Runnable action){
        row.button(Icon.cancel, Styles.clearNonei, () -> {
            action.run();
            refresh.run();
        }).size(button).tooltip(Core.bundle.get("support.loadout.remove"))
            .get().getStyle().imageUpColor = Pal.remove;
    }
}
