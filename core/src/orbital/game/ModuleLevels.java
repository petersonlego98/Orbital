package orbital.game;

import arc.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.gen.Weaponsc;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.*;
import orbital.world.modules.*;

import static orbital.Vars.*;

/**
 * Player-wide levels and upgrade timers for mountable modules.
 *
 * <p>Modules are not buildings, so they cannot use {@link BuildingLevels}. Levels are kept in
 * settings by module key; an upgrade spends items from the player's team core and finishes after
 * a short timer. The timer is deliberately transient: reloading during an upgrade restarts it.</p>
 */
public final class ModuleLevels{
    public static final int maxLevel = 10;

    private static final String key = "module-levels";
    private static ObjectMap<String, Integer> levels = new ObjectMap<>();
    private static final ObjectMap<String, Upgrade> upgrades = new ObjectMap<>();
    private static boolean loaded;

    private ModuleLevels(){
    }

    private static final class Upgrade{
        final float duration;
        float remaining;

        Upgrade(float duration){
            this.duration = duration;
            this.remaining = duration;
        }
    }

    private static void ensureLoaded(){
        if(loaded) return;
        loaded = true;
        try{
            ObjectMap<String, Integer> stored = Core.settings.getJson(key, ObjectMap.class, ObjectMap::new);
            if(stored != null) levels = stored;
        }catch(Throwable e){
            Log.err("Failed to load module levels", e);
            levels = new ObjectMap<>();
        }
    }

    public static void save(){
        Core.settings.putJson(key, ObjectMap.class, levels);
    }

    /** @return the current level of a module; every module starts at 1. */
    public static int level(String module){
        ensureLoaded();
        return Mathf.clamp(levels.get(module, 1), 1, maxLevel);
    }

    public static boolean upgrading(String module){
        return upgrades.containsKey(module);
    }

    /** @return remaining upgrade time in seconds, or 0 when nothing is upgrading. */
    public static float remaining(String module){
        Upgrade upgrade = upgrades.get(module);
        return upgrade == null ? 0f : Math.max(0f, upgrade.remaining);
    }

    /** @return 0..1 of the upgrade timer already elapsed. */
    public static float progress(String module){
        Upgrade upgrade = upgrades.get(module);
        return upgrade == null || upgrade.duration <= 0f ? 1f
            : Mathf.clamp(1f - upgrade.remaining / upgrade.duration);
    }

    /** @return the module keys currently upgrading, in insertion order. */
    public static Seq<String> upgrading(){
        Seq<String> out = new Seq<>();
        for(var entry : upgrades.entries()){
            out.add(entry.key);
        }
        out.sort();
        return out;
    }

    /** @return the upgrade duration in seconds: 5 × target level². */
    public static float duration(int nextLevel){
        return 5f * nextLevel * nextLevel;
    }

    /** Production/mining: 5% per level. */
    public static float production(int level){
        return (float)Math.pow(1.05, level - 1);
    }

    /** Storage/capacity: 6% per level, slightly ahead of production. */
    public static float capacity(int level){
        return (float)Math.pow(1.06, level - 1);
    }

    /** Health, shields and damage: smooth polynomial, no runaway compounding. */
    public static float combat(int level){
        return (float)Math.pow(Math.max(1, level), 1.2);
    }

    /** Reload/tempo: only 0.5% per level; range is never scaled. */
    public static float tempo(int level){
        return 1f + 0.005f * (level - 1);
    }

    /** @return the duration of the current upgrade, or the next one when idle. */
    public static float duration(String module){
        Upgrade upgrade = upgrades.get(module);
        return upgrade == null ? duration(level(module) + 1) : upgrade.duration;
    }

    /** Starts an upgrade; the caller is responsible for paying its cost. */
    public static void start(String module){
        if(module == null || upgrades.containsKey(module) || level(module) >= maxLevel) return;
        upgrades.put(module, new Upgrade(duration(level(module) + 1)));
    }

    /**
     * Instantly raises one module by a level, ignoring cost (used by expedition artifact rewards).
     * @return whether the level was actually granted.
     */
    public static boolean grantLevel(String module){
        if(module == null || upgrades.containsKey(module) || level(module) >= maxLevel) return false;
        levels.put(module, level(module) + 1);
        if(player != null && player.unit() instanceof Weaponsc){
            ((Weaponsc)player.unit()).refreshModuleLevel(module);
        }
        save();
        return true;
    }

    /** Advances every active upgrade. Called once per frame from the client loop. */
    public static void update(){
        if(upgrades.isEmpty()) return;

        Seq<String> done = null;
        for(var entry : upgrades.entries()){
            Upgrade upgrade = entry.value;
            upgrade.remaining -= Time.delta;
            if(upgrade.remaining <= 0f){
                if(done == null) done = new Seq<>();
                done.add(entry.key);
            }
        }

        if(done != null){
            for(String module : done){
                upgrades.remove(module);
                levels.put(module, Mathf.clamp(level(module) + 1, 1, maxLevel));
                //mounted copies keep their own stats, so refresh every module of this type
                if(player != null && player.unit() instanceof Weaponsc){
                    ((Weaponsc)player.unit()).refreshModuleLevel(module);
                }
            }
            save();
        }
    }

    /**
     * @return the item cost of taking a module to the next level. Blocks use their research
     * requirements; native hull weapons get a small synthetic recipe so they can be upgraded too.
     */
    public static ItemSeq cost(@Nullable Block block, int nextLevel){
        ItemSeq base = new ItemSeq();
        if(block != null){
            ItemStack[] research = block.researchRequirements();
            if(research != null){
                base.add(research);
            }
            if(base.total == 0 && block.requirements != null){
                for(ItemStack stack : block.requirements) base.add(stack.item, stack.amount);
            }
        }
        if(base.total == 0){
            base.add(Items.copper, 12 + nextLevel * 6);
            base.add(Items.lead, 6 + nextLevel * 3);
        }

        float multiplier = 1f + (nextLevel - 1) * 0.35f;
        ItemSeq out = new ItemSeq();
        for(ItemStack stack : base){
            out.add(stack.item, Math.max(1, Mathf.round(stack.amount * multiplier)));
        }
        return out;
    }

    /** @return the items the player can spend on module upgrades. */
    private static ItemModule available(){
        return player == null || player.core() == null ? new ItemModule() : player.core().items;
    }

    /** @return 0..1 of the cost already available in the player's core. */
    public static float affordability(ItemSeq cost){
        return affordability(cost, available());
    }

    /** @return 0..1 of the cost already available in {@code have}. */
    public static float affordability(ItemSeq cost, ItemModule have){
        if(cost == null || cost.total == 0) return 0f;
        float sum = 0f;
        int count = 0;
        for(ItemStack stack : cost){
            sum += Mathf.clamp(have.get(stack.item) / (float)Math.max(1, stack.amount));
            count++;
        }
        return count == 0 ? 0f : Mathf.clamp(sum / count);
    }

    /** Pays a cost from the team core. @return whether everything could be paid. */
    public static boolean pay(ItemSeq cost){
        if(cost == null || cost.total == 0) return true;
        ItemModule have = available();
        for(ItemStack stack : cost){
            if(have.get(stack.item) < stack.amount) return false;
        }
        for(ItemStack stack : cost){
            have.remove(stack.item, stack.amount);
        }
        return true;
    }
}
