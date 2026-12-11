package orbital.game;

import arc.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.style.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.ctype.*;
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
 * settings by module key; an upgrade spends items from the player's team core and finishes at a
 * persisted wall-clock timestamp, so it also completes while the game is closed
 * (see {@link OfflineProgression}).</p>
 */
public final class ModuleLevels{
    public static final int maxLevel = 10;

    private static final String key = "module-levels";
    /** Comma-joined keys of modules currently upgrading; each finish time lives in its own long setting. */
    private static final String upgradingKey = "module-upgrading";
    private static ObjectMap<String, Integer> levels = new ObjectMap<>();
    private static final ObjectMap<String, Upgrade> upgrades = new ObjectMap<>();
    private static boolean loaded;

    private ModuleLevels(){
    }

    private static final class Upgrade{
        final float duration;
        /** Wall-clock finish time in milliseconds; survives closing the game. */
        final long finishAt;

        Upgrade(float duration, long finishAt){
            this.duration = duration;
            this.finishAt = finishAt;
        }
    }

    private static void ensureLoaded(){
        if(loaded) return;
        //the client loop can tick before Vars.loadSettings() ran (async asset load):
        //never latch empty values from before the settings file was loaded
        if(Core.settings == null || !Core.settings.getBool("orbital.settings.loaded", false)) return;
        loaded = true;
        try{
            ObjectMap<String, Integer> stored = Core.settings.getJson(key, ObjectMap.class, ObjectMap::new);
            if(stored != null) levels = stored;
        }catch(Throwable e){
            Log.err("Failed to load module levels", e);
            levels = new ObjectMap<>();
        }
        String storedList = Core.settings.getString(upgradingKey, "");
        if(!storedList.isEmpty()){
            for(String module : storedList.split(",")){
                long finishAt = Core.settings.getLong(finishKey(module), 0L);
                //the target is always level()+1, which is also how the UI prices it
                if(finishAt > 0L && level(module) < maxLevel){
                    upgrades.put(module, new Upgrade(duration(level(module) + 1), finishAt));
                }
            }
        }
    }

    private static String finishKey(String module){
        return "module-upgrade-finish-" + module;
    }

    /**
     * Persists every active upgrade's finish timestamp, flushed so it survives an abrupt quit.
     * Each timestamp is a plain long setting (like ExpeditionClock's): a JSON map of longs does
     * not survive the settings string round-trip, because its UBJson bytes corrupt above 0x7F.
     */
    private static void saveUpgrades(){
        //drop finish keys of modules that are no longer upgrading
        String previous = Core.settings.getString(upgradingKey, "");
        if(!previous.isEmpty()){
            for(String module : previous.split(",")){
                if(!upgrades.containsKey(module)) Core.settings.remove(finishKey(module));
            }
        }
        StringBuilder list = new StringBuilder();
        for(var entry : upgrades.entries()){
            Core.settings.put(finishKey(entry.key), entry.value.finishAt);
            if(list.length() > 0) list.append(',');
            list.append(entry.key);
        }
        Core.settings.put(upgradingKey, list.toString());
        Core.settings.forceSave();
    }

    public static void save(){
        Core.settings.putJson(key, ObjectMap.class, levels);
    }

    /** @return the highest level reached by any module (1 when nothing was ever upgraded). */
    public static int highestLevel(){
        ensureLoaded();
        int highest = 1;
        for(var entry : levels.entries()){
            if(entry.value != null) highest = Math.max(highest, entry.value);
        }
        return Math.min(highest, maxLevel);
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
        return upgrade == null ? 0f : Math.max(0f, (upgrade.finishAt - System.currentTimeMillis()) / 1000f);
    }

    /** @return 0..1 of the upgrade timer already elapsed. */
    public static float progress(String module){
        Upgrade upgrade = upgrades.get(module);
        return upgrade == null || upgrade.duration <= 0f ? 1f
            : Mathf.clamp(1f - remaining(module) / upgrade.duration);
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
        float dur = duration(level(module) + 1);
        upgrades.put(module, new Upgrade(dur, System.currentTimeMillis() + (long)(dur * 1000f)));
        saveUpgrades();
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
        ensureLoaded();
        completeDueUpgrades(System.currentTimeMillis());
    }

    /**
     * Completes upgrades whose persisted finish time has passed (e.g. while the game was closed).
     * @return how many upgrades were completed.
     */
    public static int processDueUpgrades(){
        ensureLoaded();
        return completeDueUpgrades(System.currentTimeMillis());
    }

    private static int completeDueUpgrades(long now){
        if(upgrades.isEmpty()) return 0;

        Seq<String> done = null;
        for(var entry : upgrades.entries()){
            if(now >= entry.value.finishAt){
                if(done == null) done = new Seq<>();
                done.add(entry.key);
            }
        }
        if(done == null) return 0;

        for(String module : done){
            upgrades.remove(module);
            int newLevel = Mathf.clamp(level(module) + 1, 1, maxLevel);
            levels.put(module, newLevel);
            //mounted copies keep their own stats, so refresh every module of this type
            if(player != null && player.unit() instanceof Weaponsc){
                ((Weaponsc)player.unit()).refreshModuleLevel(module);
            }
            notifyUpgradeComplete(module, newLevel);
        }
        save();
        saveUpgrades();
        return done.size;
    }

    /**
     * Toast with the module's icon when an upgrade finishes. Visible in game on both HUDs
     * (the HUD toast is suppressed on the compact Android HUD); offline completions are
     * covered by {@link OfflineProgression}'s return dialog instead.
     */
    private static void notifyUpgradeComplete(String module, int newLevel){
        if(ui == null || ui.hudfrag == null) return;

        String name = module;
        TextureRegion icon = null;
        if(module.startsWith("weapon-")){
            String groupKey = module.substring("weapon-".length());
            for(WeaponModules.Group group : WeaponModules.groups()){
                if(!group.key.equals(groupKey)) continue;
                name = group.name;
                for(WeaponModules.Definition definition : group.tiers){
                    if(definition == null) continue;
                    if(definition.weapon != null && definition.weapon.region != null && definition.weapon.region.found()){
                        icon = definition.weapon.region;
                    }else if(definition.unit != null && definition.unit.uiIcon != null && definition.unit.uiIcon.found()){
                        icon = definition.unit.uiIcon;
                    }
                    if(icon != null) break;
                }
                break;
            }
        }else{
            Block block = content.getByName(ContentType.block, module);
            if(block != null){
                name = block.localizedName;
                if(block.uiIcon != null && block.uiIcon.found()) icon = block.uiIcon;
            }
        }

        if(icon == null) icon = Core.atlas.find("error");
        ui.showIconToast(new TextureRegionDrawable(icon),
            "Melhoria concluída: " + name + " (nível " + newLevel + ")", 4f);
        if(platform != null) platform.notifyUpgradeComplete(module, name, newLevel, icon);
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
