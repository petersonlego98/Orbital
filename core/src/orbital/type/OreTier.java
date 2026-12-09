package orbital.type;

import arc.math.*;

/**
 * Grade of a mined load, reported as "ore name + T + level" while a unit carries it.
 *
 * <p>The level comes from the mined quantity: the more ore the unit has mined and is
 * carrying, the higher the grade it shows ("Cobre T3"). Each grade has its own value, used by
 * the expedition to price that mineral in the sector. The physical stock stays a plain count;
 * the value is a separate ledger.</p>
 */
public final class OreTier{
    /** Lowest and highest grade. */
    public static final int min = 1, max = 6;

    /** Exclusive upper bound of each grade band; the last band has no upper bound. */
    private static final int[] bands = {5, 10, 20, 40, 80, Integer.MAX_VALUE};
    /** Value of each grade, indexed from {@link #min} to {@link #max}: it doubles each level. */
    private static final int[] values = {1, 2, 4, 8, 16, 32};

    private OreTier(){
    }

    /** @return the grade of a load of {@code amount} items, from {@link #min} to {@link #max}. */
    public static int of(int amount){
        for(int i = 0; i < bands.length; i++){
            if(amount < bands[i]) return i + 1;
        }
        return max;
    }

    /** @return the short grade label, e.g. "T3". */
    public static String tierLabel(int tier){
        return "T" + Mathf.clamp(tier, min, max);
    }

    /** @return the cargo label, e.g. "Cobre T3". */
    public static String label(Item item, int amount){
        if(item == null) return "";
        return item.localizedName + " " + tierLabel(of(amount));
    }

    /** @return how many items a grade starts at. */
    public static int lowerBound(int tier){
        int t = Mathf.clamp(tier, min, max);
        return t == min ? 1 : bands[t - 2];
    }

    /** @return how many items a grade goes up to, or {@link Integer#MAX_VALUE} for the top grade. */
    public static int upperBound(int tier){
        int t = Mathf.clamp(tier, min, max);
        return t == max ? Integer.MAX_VALUE : bands[t - 1] - 1;
    }

    /** @return the amount range of a grade, e.g. "10-19" or "80+". */
    public static String range(int tier){
        int t = Mathf.clamp(tier, min, max);
        return t == max ? lowerBound(t) + "+" : lowerBound(t) + "-" + upperBound(t);
    }

    /** @return the value of a grade: T1=1, T2=2, T3=4, T4=8, T5=16, T6=32. */
    public static int value(int tier){
        return values[Mathf.clamp(tier, min, max) - min];
    }

    /** @return the value of a load of {@code amount} items. */
    public static int valueOf(int amount){
        return value(of(amount));
    }
}
