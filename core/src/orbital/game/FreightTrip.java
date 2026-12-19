package orbital.game;

public class FreightTrip{
    /** Null for trips written before transfer receipts. */
    public String id;
    public String planet, item;
    public int sector, amount;
    public String route;
    public int distance, fuel;
    public long departure, arrival;

    public boolean due(long now){
        return now >= arrival;
    }

    public float progress(long now){
        if(now >= arrival) return 1f;
        if(now <= departure) return 0f;
        return (float)(now - departure) / (arrival - departure);
    }

    public static int load(int stock, int reserve, int requested, int space){
        if(reserve < 0 || stock <= reserve || requested <= 0 || space <= 0) return 0;
        return Math.min(1000, Math.min(stock - reserve, Math.min(requested, space)));
    }
}
