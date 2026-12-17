package orbital.engine.particles;

/** Android thermal status 0..6. Restore one step after two cool samples to avoid oscillation. */
public final class ThermalBudget{
    private int tier, cool;

    public void sample(int status, float headroom){
        int next = status >= 4 || headroom >= 1f ? 3 :
            status >= 3 || headroom >= 0.9f ? 2 :
            status >= 2 || headroom >= 0.75f ? 1 : 0;
        if(next >= tier){
            tier = next;
            cool = 0;
        }else if(++cool >= 2){
            cool = 0;
            tier--;
        }
    }

    public int limit(int requested){
        return switch(tier){
            case 3 -> requested / 4;
            case 2 -> requested / 2;
            case 1 -> requested - requested / 4;
            default -> requested;
        };
    }
}
