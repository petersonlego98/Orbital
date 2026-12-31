package orbital.android;

import static orbital.android.FounderSession.Action.*;

public final class FounderSessionTest{
    private static void expect(FounderSession.Action actual, FounderSession.Action expected, String name){
        if(actual != expected) throw new AssertionError(name + ": " + actual);
        System.out.println("PASS session " + name);
    }

    public static void main(String[] args){
        expect(new FounderSession(false).next(true, true), MANUAL, "first login");
        FounderSession returning = new FounderSession(true);
        expect(returning.next(true, false), WAIT, "offline startup");
        expect(returning.next(false, true), WAIT, "background");
        expect(returning.next(true, true), RECOVER, "online foreground");
        expect(returning.next(true, true), MANUAL, "no repeated prompt");
        FounderSession cancelled = new FounderSession(true);
        cancelled.cancel();
        expect(cancelled.next(true, true), MANUAL, "dismiss or manual login cancels recovery");
        expect(new FounderSession(true).next(true, true), RECOVER, "online restart");
        java.util.List<String> events = new java.util.ArrayList<>();
        Runnable dismiss = FounderSession.onDismiss("prior", events::add, message -> events.add("failed"));
        if(!events.isEmpty()) throw new AssertionError("premature validation");
        dismiss.run();
        if(!events.equals(java.util.Collections.singletonList("prior"))) throw new AssertionError(events);
        System.out.println("PASS session dismissed switch revalidates previous identity once");
        events.clear();
        FounderSession.onDismiss(null, events::add, message -> events.add("failed")).run();
        if(!events.equals(java.util.Collections.singletonList("failed"))) throw new AssertionError(events);
        System.out.println("PASS session dismissed login stays signed out");
    }
}
