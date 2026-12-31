package orbital.android;

public final class FounderReconciliationTest{
    private static void check(boolean condition, String label){
        if(!condition) throw new AssertionError(label);
        System.out.println("PASS " + label);
    }

    public static void main(String[] args){
        FounderReconciliation state = new FounderReconciliation();
        state.checkout();
        state.reset();
        state.observeReceipt(true);
        int verification = state.request();
        if(state.shouldRequeryAfterCancel()) state.reset();
        check(state.verifyingReceipt() && state.active(verification), "inventory > verify > cancel retains verification");
        state.completed();
        check(!state.verifyingReceipt() && !state.shouldRequeryAfterCancel(), "cancel after confirmation ignored");
        state.reset();
        check(!state.active(verification), "late result ignored after reset");
        int oldQuery = state.request();
        check(state.shouldRequeryAfterCancel(), "cancel first requests inventory");
        state.reset();
        check(!state.active(oldQuery) && !state.readyMessage().isEmpty(), "empty inventory has neutral message");
        state.reset();
        check(state.readyMessage().isEmpty(), "restore does not repeat the previous checkout message");
        state.shouldRequeryAfterCancel();
        state.reset();
        state.observeReceipt(true);
        check(state.verifyingReceipt() && state.readyMessage().isEmpty(), "receipt after cancel still verified");
        state.reset();
        state.observeReceipt(false);
        check(!state.shouldRequeryAfterCancel() && !state.verifyingReceipt(), "pending receipt preserved and resume allowed");
        state.reset();
        state.shouldRequeryAfterCancel();
        state.checkout();
        check(state.readyMessage().isEmpty(), "new checkout clears previous interruption");
        FounderWatchTest.run();
    }
}
