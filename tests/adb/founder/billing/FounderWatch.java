package orbital.android;

/** One outstanding UI callback per verified dialog. */
final class FounderWatch{
    interface Timer{
        void post(Runnable task, long delay);
        void remove(Runnable task);
    }

    private final Timer timer;
    private final Runnable refresh;
    private Runnable pending;

    FounderWatch(Timer timer, Runnable refresh){
        this.timer = timer;
        this.refresh = refresh;
    }

    void cancel(){
        if(pending != null) timer.remove(pending);
        pending = null;
    }

    boolean onStatus(String code, boolean automatic){
        if("VERIFIED".equals(code)){
            schedule();
        }else if(automatic){
            switch(code){
                case "QUERY": case "VERIFY": case "CONNECT": case "RETRY":
                    return true;
                case "INVENTORY_ERROR": case "CATALOG_ERROR": case "UNAVAILABLE":
                case "VERIFY_ERROR": case "COMMUNICATION_ERROR": case "DISCONNECTED":
                    schedule();
                    break;
                default: cancel();
            }
        }else cancel();
        return false;
    }

    void schedule(){
        cancel();
        pending = new Runnable(){
            public void run(){
                if(pending != this) return;
                pending = null;
                refresh.run();
            }
        };
        timer.post(pending, 30000L);
    }
}
