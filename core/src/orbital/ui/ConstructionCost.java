package orbital.ui;

import arc.*;
import arc.graphics.*;
import arc.math.*;
import arc.scene.actions.*;
import arc.scene.event.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.game.CampaignConstruction;
import orbital.game.ExpeditionClock;
import orbital.type.ItemStack;
import orbital.world.Block;

import static orbital.Vars.*;

public final class ConstructionCost{
    /** A repeated attempt on the same block within this window shows no new message. */
    static final long attemptCooldownMillis = 2500;
    /** A queued build stalled for lack of items repeats its message at most this often. */
    static final long stallCooldownMillis = 10000;

    private static long lastAttempt = -100000, lastStall = -100000;
    private static @Nullable Block lastAttemptBlock;
    private static @Nullable Table lastToast;

    private ConstructionCost(){}

    public static String line(ItemStack stack){
        int cost = Math.round(stack.amount * state.rules.buildCostMultiplier);
        int have = CampaignConstruction.available(stack.item);
        //the whole line turns red when the core (plus the stash) cannot cover it
        String color = have >= cost ? "[white]" : "[scarlet]";
        return color + stack.item.emoji() + " " + stack.item.localizedName + " " + have + "/" + cost + "[]";
    }

    public static String summary(Block block){
        StringBuilder text = new StringBuilder(block.localizedName);
        for(ItemStack stack : block.requirements) text.append('\n').append(line(stack));
        return text.toString();
    }

    /** @return what the player's core (plus the global stash) still lacks to build {@code block}; empty when it can pay. */
    public static Seq<ItemStack> missing(Block block){
        Seq<ItemStack> out = new Seq<>();
        if(block == null || player == null || state.rules.infiniteResources || state.rules.isInfiniteResources(player.team())) return out;
        if(block == Blocks.launchPad && !ExpeditionClock.padFreeUsed()) return out;
        for(ItemStack stack : block.requirements){
            int cost = Math.round(stack.amount * state.rules.buildCostMultiplier);
            int have = CampaignConstruction.available(stack.item);
            if(have < cost) out.add(new ItemStack(stack.item, cost - have));
        }
        return out;
    }

    /** @return "Missing 120 copper, 40 lead", or an empty string when nothing is missing. */
    public static String missingText(Seq<ItemStack> missing){
        if(missing == null || missing.isEmpty()) return "";
        StringBuilder list = new StringBuilder();
        for(ItemStack stack : missing){
            if(list.length() > 0) list.append(", ");
            list.append(orbital.core.UI.formatAmount(stack.amount)).append(' ').append(stack.item.localizedName.toLowerCase());
        }
        return Core.bundle.format("build.missing", list.toString());
    }

    /** @return the missing text for {@code block}, or empty when the core can pay for it. */
    public static String missingText(Block block){
        return missingText(missing(block));
    }

    /**
     * Shows the red missing-resources message once for this pick/placement attempt. Repeating the
     * same block right away is ignored, so dragging a line of plans does not spam it.
     * @return whether a message was shown.
     */
    public static boolean warnAttempt(Block block){
        String text = missingText(block);
        if(text.isEmpty()) return false;
        if(block == lastAttemptBlock && Time.timeSinceMillis(lastAttempt) < attemptCooldownMillis) return false;
        lastAttemptBlock = block;
        lastAttempt = Time.millis();
        lastStall = Time.millis(); //the placement just warned: the stall message waits its turn
        warn(text);
        return true;
    }

    /** @return whether a stalled build may show its message again (cheap check before building the list). */
    public static boolean stallReady(){
        return Time.timeSinceMillis(lastStall) >= stallCooldownMillis;
    }

    /** Repeats the message while a queued build waits for items, at most once per cooldown. */
    public static boolean warnStalled(Seq<ItemStack> missing){
        if(missing.isEmpty() || Time.timeSinceMillis(lastStall) < stallCooldownMillis) return false;
        lastStall = Time.millis();
        warn(missingText(missing));
        return true;
    }

    /** Shows a short red message at the top of the screen; works on the compact HUD too. */
    public static void warn(String text){
        if(text == null || text.isEmpty() || headless || Core.scene == null || state.isMenu()) return;
        if(lastToast != null) lastToast.remove();
        Table table = new Table();
        table.touchable = Touchable.disabled;
        table.setFillParent(true);
        table.actions(Actions.delay(2.6f), Actions.fadeOut(0.4f, Interp.fade), Actions.remove());
        table.top().table(Styles.black6, t -> t.margin(6f).add(text, Styles.outlineLabel).color(Color.scarlet).wrap().width(Math.min(420f, Core.scene.getWidth() / Scl.scl(1f) - 40f)))
            .padTop(Core.scene.getHeight() / Scl.scl(1f) * 0.31f);
        Core.scene.add(table);
        lastToast = table;
    }
}
