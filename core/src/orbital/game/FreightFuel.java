package orbital.game;

/** Recharge is evaluated lazily. Reading a quote cannot spend or grant fuel. */
public final class FreightFuel{
    public static final int capacity = 100;
    public static final long interval = 30000L;

    public static int available(SectorInfo info, long now){
        long elapsed = info.freightRefill > 0 && now > info.freightRefill ? now - info.freightRefill : 0;
        return (int)Math.min(capacity, Math.max(0, info.freightFuel) + elapsed / interval);
    }

    static boolean spend(SectorInfo info, int cost, long now){
        int balance = available(info, now);
        if(cost <= 0 || balance < cost) return false;
        if(balance == capacity || info.freightRefill <= 0 || info.freightRefill > now){
            info.freightRefill = now;
        }else{
            info.freightRefill += (now - info.freightRefill) / interval * interval;
        }
        info.freightFuel = balance - cost;
        return true;
    }
}
