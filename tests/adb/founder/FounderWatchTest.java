package orbital.android;

final class FounderWatchTest implements FounderWatch.Timer{
    private Runnable queued;
    private int calls;

    public void post(Runnable task, long delay){
        if(queued != null || delay != 30000L) throw new AssertionError("duplicate or incorrect delay");
        queued = task;
    }

    public void remove(Runnable task){
        if(queued == task) queued = null;
    }

    private void tick(){
        Runnable task = queued;
        queued = null;
        task.run();
    }

    private static void check(boolean ok, String label){
        if(!ok) throw new AssertionError(label);
        System.out.println("PASS " + label);
    }

    static void run(){
        FounderWatchTest timer = new FounderWatchTest();
        FounderWatch watch = new FounderWatch(timer, () -> timer.calls++);
        watch.onStatus("VERIFIED", false);
        Runnable old = timer.queued;
        watch.onStatus("VERIFIED", true);
        old.run();
        check(timer.calls == 0 && timer.queued != null, "duplicate confirmation replaces timer");
        timer.tick();
        check(timer.calls == 1 && timer.queued == null, "one automatic refresh after 30s");
        check(watch.onStatus("QUERY", true) && watch.onStatus("VERIFY", true)
            && timer.queued == null, "silent query without overlap");
        check(!watch.onStatus("READY", true) && timer.queued == null, "refund updates UI and stops polling");
        watch.onStatus("VERIFIED", false);
        check(!watch.onStatus("ACCOUNT_MISMATCH", true) && timer.queued == null, "account mismatch stops polling");
        for(String code : new String[]{"VERIFY_ERROR","COMMUNICATION_ERROR","CATALOG_ERROR","INVENTORY_ERROR","DISCONNECTED","UNAVAILABLE"}){
            watch.onStatus(code, true);
            check(timer.queued != null, "retry " + code);
        }
        watch.onStatus("AUTH_401", true);
        check(timer.queued == null, "expired login stops polling");
        watch.onStatus("VERIFIED", false);
        old = timer.queued;
        watch.cancel();
        old.run();
        check(timer.calls == 1 && timer.queued == null, "dismiss ignores stale callback");
        watch.onStatus("PENDING", false);
        check(timer.queued == null, "pending purchase does not start polling");
    }
}
