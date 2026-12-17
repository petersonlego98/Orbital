package orbital.game;

import arc.struct.*;
import arc.util.*;
import arc.util.serialization.*;
import orbital.content.*;
import orbital.entities.abilities.*;
import orbital.entities.units.*;
import orbital.gen.*;
import orbital.io.SaveFileReader.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.defense.turrets.*;

import java.io.*;
import java.nio.charset.*;

import static orbital.Vars.*;

/**
 * Saves the modules installed on every unit: turrets, combined weapons, wall plates, support
 * modules and storage bays. The loadout arrays are transient, so without this chunk a reloaded
 * sector gives every hull back empty.
 *
 * <p>It is a custom save chunk keyed by unit id, not part of the unit's own data: a build without
 * it skips the chunk and still opens the save, and a save without it loads as before. The content
 * is JSON by name, so it survives content ids moving between versions; a module that no longer
 * exists is dropped and the others stay. Nothing in here may stop a save from loading.</p>
 *
 * <p>Not covered: units carried as a payload are not in {@code Groups.unit} and come back without
 * modules. The pilot's own weapon selection stays session-only, as everywhere else.</p>
 */
public class UnitModulesSave implements CustomChunk{
    public static final String chunkName = "unit-modules";

    private static final int version = 1;

    @Override
    public boolean writeNet(){
        //units reach a client by sync, after the world: there is nothing to attach modules to yet
        return false;
    }

    @Override
    public void write(DataOutput stream) throws IOException{
        Jval units = Jval.newArray();
        for(Unit unit : Groups.unit){
            try{
                Jval data = save(unit);
                if(data != null) units.add(data);
            }catch(Throwable e){
                Log.err("[modules] Could not save the modules of " + unit, e);
            }
        }
        Jval root = Jval.newObject();
        root.put("version", version);
        root.put("units", units);
        stream.write(root.toString().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public void read(DataInput stream) throws IOException{
        throw new IOException("The length of the unit module chunk is required.");
    }

    @Override
    public void read(DataInput stream, int length) throws IOException{
        //always consume the whole chunk first: a bad entry must not shift the rest of the save
        byte[] bytes = new byte[length];
        stream.readFully(bytes);

        try{
            Jval units = Jval.read(new String(bytes, StandardCharsets.UTF_8)).get("units");
            if(units == null || !units.isArray()) return;
            for(Jval data : units.asArray()){
                try{
                    Unit unit = Groups.unit.getByID(data.getInt("id", -1));
                    if(unit != null && unit.type != null && unit.type.name.equals(data.getString("type", ""))) load(unit, data);
                }catch(Throwable e){
                    Log.err("[modules] Could not restore the modules of a unit", e);
                }
            }
        }catch(Throwable e){
            Log.err("[modules] Could not read the unit modules", e);
        }
    }

    /** @return this unit's loadout, or null when it carries exactly what its hull is built with. */
    static @Nullable Jval save(Unit unit){
        if(unit.type == null) return null;

        //removable weapons that belong to the hull itself (the Duo of the mono), when taken off
        Jval removed = Jval.newArray();
        for(int i = 0; i < unit.type.weapons.size; i++){
            Weapon weapon = unit.type.weapons.get(i);
            if(!weapon.removable || carries(unit, weapon)) continue;
            Jval entry = Jval.newObject();
            entry.put("index", i);
            entry.put("name", weapon.name);
            removed.add(entry);
        }

        Jval weapons = Jval.newArray();
        ObjectSet<GroupedWeaponMount> written = new ObjectSet<>();
        for(WeaponMount mount : unit.mounts){
            Weapon weapon = mount.weapon;
            if(!weapon.removable || unit.type.weapons.contains(weapon, true)) continue;

            Jval entry = Jval.newObject();
            if(weapon.groupKey != null){
                //one entry per combined module, not one per tier copy
                GroupedWeaponMount group = groupOf(unit, mount);
                if(group == null || !written.add(group)) continue;
                entry.put("group", group.group.key);
                entry.put("slot", group.slot);
                int tiers = 0;
                for(int i = 0; i < group.active.length; i++) if(group.active[i]) tiers |= 1 << i;
                entry.put("tiers", tiers);
            }else if(weapon instanceof TurretWeapon turret){
                entry.put("turret", turret.turret.name);
                entry.put("slot", weapon.slotIndex);
            }else if(weapon.dorsalSource != null && weapon.dorsalSourceWeapon != null){
                entry.put("unit", weapon.dorsalSource.name);
                entry.put("weapon", weapon.dorsalSourceWeapon.name);
                entry.put("slot", weapon.slotIndex);
            }else{
                continue;
            }
            weapons.add(entry);
        }

        Jval walls = Jval.newArray();
        if(unit.wallMounts != null){
            for(WallMount mount : unit.wallMounts){
                if(mount == null || mount.block == null) continue;
                Jval entry = Jval.newObject();
                entry.put("block", mount.block.name);
                entry.put("slot", mount.slotIndex);
                entry.put("active", mount.active);
                //as text: a packed colour does not fit the float a JSON number may become
                entry.put("color", mount.wallColor.toString());
                walls.add(entry);
            }
        }

        Jval supports = Jval.newArray();
        if(unit.supportMounts != null){
            for(SupportMount mount : unit.supportMounts){
                if(mount == null || mount.block == null) continue;
                Jval entry = Jval.newObject();
                entry.put("block", mount.block.name);
                entry.put("anchor", mount.anchorIndex);
                entry.put("active", mount.active);
                entry.put("auto", mount.autoTarget);
                if(mount.ability instanceof StorageModuleAbility bay && bay.liquid != null){
                    entry.put("liquid", bay.liquid.name);
                    entry.put("amount", bay.liquidAmount);
                }
                supports.add(entry);
            }
        }

        if(removed.asArray().isEmpty() && weapons.asArray().isEmpty() && walls.asArray().isEmpty() && supports.asArray().isEmpty()) return null;

        Jval data = Jval.newObject();
        data.put("id", unit.id);
        data.put("type", unit.type.name);
        data.put("removed", removed);
        data.put("weapons", weapons);
        data.put("walls", walls);
        data.put("supports", supports);

        ModuleSupply supply = unit.moduleSupply();
        Jval pools = Jval.newObject();
        if(supply.item != null) pools.put("item", supply.item.name);
        if(supply.liquid != null) pools.put("liquid", supply.liquid.name);
        pools.put("ammo", supply.ammo);
        pools.put("liquidAmount", supply.liquidAmount);
        pools.put("energy", supply.energy);
        data.put("supply", pools);
        return data;
    }

    /** Installs a saved loadout on a freshly loaded unit. */
    static void load(Unit unit, Jval data){
        //mounting a shield module fills the shared shield: a reload must not be a free recharge
        float shield = unit.shield;

        for(Jval entry : entries(data, "removed")){
            int index = entry.getInt("index", -1);
            if(index < 0 || index >= unit.type.weapons.size) continue;
            Weapon weapon = unit.type.weapons.get(index);
            if(weapon.name.equals(entry.getString("name", ""))) unit.removeWeapon(weapon);
        }

        //walls, then supports, then weapons: each kind only checks for overlap with the kinds
        //before it, so in this order nothing that was really installed together is refused
        for(Jval entry : entries(data, "walls")){
            Block block = content.block(entry.getString("block", ""));
            WallMount mount = block == null ? null : unit.mountWallAt(block, entry.getInt("slot", -1));
            if(mount == null && block != null) mount = unit.mountWall(block);
            if(mount == null){
                dropped(unit, entry);
                continue;
            }
            try{
                mount.applyTint(arc.graphics.Color.valueOf(entry.getString("color", "")));
            }catch(Throwable ignored){
                //an unreadable colour leaves the plate in its own material colour
            }
            mount.setActive(unit, entry.getBool("active", true));
        }

        for(Jval entry : entries(data, "supports")){
            Block block = content.block(entry.getString("block", ""));
            SupportMount mount = block == null ? null : unit.mountSupportAt(block, entry.getInt("anchor", -1));
            //storage bays have no anchor; any other module falls back to the first free one
            if(mount == null && block != null) mount = unit.mountSupport(block);
            if(mount == null){
                dropped(unit, entry);
                continue;
            }
            mount.setAutoTarget(entry.getBool("auto", mount.autoTarget));
            mount.setActive(unit, entry.getBool("active", true));
            if(mount.ability instanceof StorageModuleAbility bay){
                Liquid liquid = content.liquid(entry.getString("liquid", ""));
                float amount = entry.getFloat("amount", 0f);
                if(liquid != null && amount > 0f){
                    bay.liquid = liquid;
                    bay.liquidAmount = Math.min(amount, bay.liquidCapacity);
                }
            }
        }

        for(Jval entry : entries(data, "weapons")){
            if(!loadWeapon(unit, entry, entry.getInt("slot", -1))) dropped(unit, entry);
        }

        Jval pools = data.get("supply");
        if(pools != null && pools.isObject()){
            ModuleSupply supply = unit.moduleSupply();
            Item item = content.item(pools.getString("item", ""));
            Liquid liquid = content.liquid(pools.getString("liquid", ""));
            if(item != null && unit.ammoItemOptions().contains(item, true)) supply.item = item;
            if(liquid != null && unit.ammoLiquidOptions().contains(liquid, true)) supply.liquid = liquid;
            supply.ammo = pools.getFloat("ammo", 0f);
            supply.liquidAmount = pools.getFloat("liquidAmount", 0f);
            supply.energy = pools.getFloat("energy", 0f);
            supply.clamp();
        }

        unit.shield = shield;
    }

    private static boolean loadWeapon(Unit unit, Jval entry, int slot){
        String turretName = entry.getString("turret", ""), key = entry.getString("group", "");
        if(!turretName.isEmpty()){
            if(!(content.block(turretName) instanceof Turret turret)) return false;
            return unit.restoreTurret(turret, slot) != null || unit.restoreTurret(turret, unit.findTurretSlot(turret)) != null;
        }
        if(!key.isEmpty()){
            WeaponModules.Group group = WeaponModules.groups().find(g -> g.key.equals(key));
            if(group == null) return false;
            GroupedWeaponMount mount = unit.mountGroupAt(group, slot);
            if(mount == null) mount = unit.mountGroup(group);
            if(mount == null) return false;
            int tiers = entry.getInt("tiers", 0);
            boolean any = false;
            for(int i = 0; i < mount.tiers.length; i++) any |= mount.tiers[i] != null && (tiers & (1 << i)) != 0;
            //the tier menu never leaves a combined module with every tier off
            if(any){
                for(int i = 0; i < mount.tiers.length; i++) mount.active[i] = mount.tiers[i] != null && (tiers & (1 << i)) != 0;
            }
            return true;
        }
        String hull = entry.getString("unit", ""), weapon = entry.getString("weapon", "");
        WeaponModules.Definition definition = WeaponModules.all().find(d -> d.unit.name.equals(hull) && d.weapon.name.equals(weapon));
        return definition != null && (unit.mountWeaponModule(definition, slot) != null || unit.mountWeaponModule(definition) != null);
    }

    private static Iterable<Jval> entries(Jval data, String name){
        Jval list = data.get(name);
        return list == null || !list.isArray() ? new Seq<>() : list.asArray();
    }

    private static boolean carries(Unit unit, Weapon weapon){
        for(WeaponMount mount : unit.mounts) if(mount.weapon == weapon) return true;
        return false;
    }

    private static @Nullable GroupedWeaponMount groupOf(Unit unit, WeaponMount mount){
        for(GroupedWeaponMount group : unit.groupedMounts){
            for(WeaponMount tier : group.tiers) if(tier == mount) return group;
        }
        return null;
    }

    private static void dropped(Unit unit, Jval entry){
        Log.warn("[modules] @ could not take back a saved module: @", unit.type.name, entry);
    }
}
