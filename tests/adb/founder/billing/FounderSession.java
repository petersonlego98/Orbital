package orbital.android;

import java.util.function.Consumer;

/** One attempt per opening. The saved flag is never evidence of ownership. */
final class FounderSession{
    enum Action{ MANUAL, WAIT, RECOVER }
    private boolean pending;

    FounderSession(boolean previouslyValidated){
        pending = previouslyValidated;
    }

    boolean pending(){ return pending; }
    void cancel(){ pending = false; }

    // Only an explicit dismissal may retry the previous identity. Always revalidate it.
    static Runnable onDismiss(String previous, Consumer<String> validate, Consumer<String> fail){
        return () -> {
            if(previous == null) fail.accept("Login cancelado.");
            else validate.accept(previous);
        };
    }

    Action next(boolean focused, boolean online){
        if(!pending) return Action.MANUAL;
        if(!focused || !online) return Action.WAIT;
        pending = false;
        return Action.RECOVER;
    }
}
