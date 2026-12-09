package orbital.game;

import arc.*;
import arc.util.*;
import orbital.core.*;
import orbital.type.*;
import orbital.world.blocks.storage.CoreBlock.*;
import orbital.world.modules.*;

import static orbital.Vars.*;

/**
 * Player-wide item storage, shared by every colony and expedition.
 * Contents are persisted in the global settings, independently of sector saves.
 */
public final class GlobalInventory{
    private static final String key = "global-inventory";

    /** Cached contents; loaded lazily after content initialization. */
    private static @Nullable ItemSeq items;
    /** Whether construction has spent global items that still need persisting. */
    private static boolean changed;

    private GlobalInventory(){
    }

    /** @return the global inventory, loading it from settings if necessary. */
    public static ItemSeq items(){
        if(items == null){
            items = Core.settings.getJson(key, ItemSeq.class, ItemSeq::new);
        }
        return items;
    }

    /** Adds items to the global inventory and persists the result. */
    public static void add(ItemSeq stacks){
        if(stacks == null || stacks.total <= 0) return;

        items().add(stacks);
        save();
    }

    /** Persists the current global inventory. */
    public static void save(){
        Core.settings.putJson(key, ItemSeq.class, items());
        //the sector save happens right after collection, so flush the inventory too
        Core.settings.forceSave();
        changed = false;
    }

    /** Flushes global items spent on a completed construction; nothing to do when the core paid in full. */
    public static void persistChanges(){
        if(changed) save();
    }

    /** @return how many of an item the player's stash can lend to a build; never used online or by other teams. */
    public static int available(Item item, Team team){
        return net.active() || state == null || state.rules == null || team != state.rules.defaultTeam
            ? 0 : items().get(item);
    }

    /** @return whether the core plus the player's stash cover one item amount. */
    public static boolean canPay(ItemModule core, Item item, int amount, Team team){
        return core.get(item) + available(item, team) >= amount;
    }

    /** @return whether the core plus the player's stash cover every scaled requirement. */
    public static boolean canPay(ItemModule core, ItemStack[] requirements, float multiplier, Team team){
        for(ItemStack stack : requirements){
            if(stack.item.id >= core.length()) return false;
            if(!canPay(core, stack.item, Math.round(stack.amount * multiplier), team)) return false;
        }
        return true;
    }

    /** Spends local items first, then the player's stash. Call {@link #persistChanges()} when the build finishes. */
    public static void spend(ItemModule core, Item item, int amount, Team team){
        int local = Math.min(core.get(item), amount);
        core.remove(item, local);
        int global = Math.min(available(item, team), amount - local);
        if(global > 0){
            items().remove(item, global);
            changed = true;
        }
    }

    /**
     * Drains the current sector core into the global inventory.
     * The caller is responsible for saving the sector afterwards, so the drained core is not restored on reload.
     * @return the items that were collected.
     */
    public static ItemSeq collectFromCore(){
        ItemSeq collected = new ItemSeq();

        if(!state.isGame()) return collected;

        CoreBuild core = state.rules.defaultTeam.core();
        if(core == null) return collected;

        collected.add(core.items);
        if(collected.total <= 0) return collected;

        core.items.clear();
        add(collected);

        return collected;
    }

    /** @return a short, comma-separated description of the sequence, for toasts and labels. */
    public static String format(ItemSeq stacks){
        if(stacks == null || stacks.total <= 0) return "nenhum recurso";

        StringBuilder result = new StringBuilder();
        stacks.each((item, amount) -> {
            if(result.length() > 0) result.append(", ");
            result.append(UI.formatAmount(amount)).append(' ').append(item.localizedName);
        });
        return result.toString();
    }
}
