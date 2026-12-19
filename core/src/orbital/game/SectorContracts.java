package orbital.game;

/** Stored with the sector inventory, including the claim receipt. */
public final class SectorContracts{
    public Progress supply = new Progress(), urgent = new Progress(), research = new Progress();

    public Progress get(LocalContract offer){
        return switch(offer){
            case supply -> supply;
            case urgent -> urgent;
            case research -> research;
        };
    }

    public boolean valid(){
        for(LocalContract offer : LocalContract.values()){
            Progress p = get(offer);
            if(p == null || p.delivered < 0 || p.delivered > offer.goal || p.started < 0 ||
                p.started > Long.MAX_VALUE - offer.duration() ||
                (p.started == 0 && (p.delivered != 0 || p.expired)) ||
                (p.expired && p.delivered == offer.goal) ||
                (p.claimed && p.delivered != offer.goal)) return false;
        }
        return true;
    }

    public enum Status{ available, active, ready, claimed, expired }

    public static final class Progress{
        public long started;
        public int delivered;
        public boolean claimed, expired;

        public Status status(LocalContract offer, long now){
            if(claimed) return Status.claimed;
            if(delivered == offer.goal) return Status.ready;
            if(started == 0) return Status.available;
            if(expired || now >= started + offer.duration()) return Status.expired;
            return Status.active;
        }
    }
}
