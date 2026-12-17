package orbital.game;

import arc.Core;
import arc.graphics.g2d.TextureRegion;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.gen.Building;
import orbital.gen.Groups;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.units.UnitFactory.UnitFactoryBuild;
import orbital.world.modules.ItemModule;

import static orbital.Vars.*;

/**
 * Lists what the player can upgrade right now with the resources in the team core:
 * placed buildings that can level up and module types that can be upgraded from the
 * research screen. Used by the HUD notice at the top of the screen.
 */
public final class UpgradeAvailability{
    /** One affordable upgrade. {@code module} separates dorsal/weapon modules from buildings. */
    public static class Option{
        public final String name;
        public final TextureRegion icon;
        public final boolean module;

        Option(String name, TextureRegion icon, boolean module){
            this.name = name;
            this.icon = icon;
            this.module = module;
        }
    }

    private UpgradeAvailability(){
    }

    /** @return every distinct upgrade the core of {@code team} can pay for right now. */
    public static Seq<Option> collect(Team team){
        Seq<Option> out = new Seq<>();
        if(team == null) return out;

        Building core = team.core();
        if(core == null || core.items == null) return out;

        ObjectSet<String> seen = new ObjectSet<>();

        //placed buildings, one entry per block type: the evolution menu evolves the whole group, so
        //it is listed only when the core pays every copy at once (or a leveled factory can grow)
        for(BuildingGroup group : BuildingGroup.collect(team)){
            String name = group.block.name;
            if(seen.contains(name)) continue;
            boolean available = group.unitCost().length > 0 ? group.badge() : group.buildings.contains(b -> b instanceof UnitFactoryBuild f && f.canLevelUp());

            if(available){
                seen.add(name);
                out.add(new Option(group.block.localizedName, icon(group.block), false));
            }
        }

        //module blocks upgraded from the research screen
        for(Block block : content.blocks()){
            //storage bays are modules too, though their blocks stay buildable (not moduleOnly)
            if(block == null || !(block.moduleOnly || SupportModuleCategory.isStorage(block)) || seen.contains(block.name)) continue;
            if(canLevelModule(block.name, block, core.items)){
                seen.add(block.name);
                out.add(new Option(block.localizedName, icon(block), true));
            }
        }

        //native hull weapons: modules without a block of their own
        for(WeaponModules.Group group : WeaponModules.groups()){
            String key = "weapon-" + group.key;
            if(seen.contains(key)) continue;
            if(canLevelModule(key, null, core.items)){
                seen.add(key);
                out.add(new Option(group.name, groupIcon(group), true));
            }
        }

        return out;
    }

    private static boolean canLevelModule(String key, @Nullable Block block, ItemModule items){
        int level = ModuleLevels.level(key);
        if(level >= ModuleLevels.maxLevel || ModuleLevels.upgrading(key)) return false;
        return ModuleLevels.affordability(ModuleLevels.cost(block, level + 1), items) >= 1f;
    }

    private static @Nullable TextureRegion icon(Block block){
        if(block.uiIcon != null && block.uiIcon.found()) return block.uiIcon;
        if(block.region != null && block.region.found()) return block.region;
        return Core.atlas == null ? null : Core.atlas.find("error");
    }

    private static TextureRegion groupIcon(WeaponModules.Group group){
        TextureRegion region = null;
        for(WeaponModules.Definition definition : group.tiers){
            if(definition == null) continue;
            if(definition.weapon.region != null && definition.weapon.region.found()){
                region = definition.weapon.region;
            }else if(definition.unit.uiIcon != null && definition.unit.uiIcon.found()){
                region = definition.unit.uiIcon;
            }
            if(region != null) break;
        }
        if(region != null) return region;
        return Core.atlas == null ? null : Core.atlas.find("error");
    }
}
