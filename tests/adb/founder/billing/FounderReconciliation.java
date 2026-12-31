package orbital.android;

/** Serializes inventory and Play callbacks on the UI thread. Only the server confirms ownership. */
final class FounderReconciliation{
    private int generation;
    private boolean receipt, verifying, interrupted;

    int request(){ return generation; }
    boolean active(int request){ return request == generation; }
    boolean verifyingReceipt(){ return verifying; }

    void reset(){
        generation++;
        receipt = verifying = false;
    }

    void checkout(){
        interrupted = false;
    }

    void observeReceipt(boolean validating){
        receipt = true;
        verifying = validating;
        interrupted = false;
    }

    void completed(){
        verifying = false;
    }

    // A dismissed payment sheet says nothing about an already observed receipt.
    boolean shouldRequeryAfterCancel(){
        if(receipt) return false;
        interrupted = true;
        return true;
    }

    String readyMessage(){
        if(!interrupted) return "";
        interrupted = false;
        return "Nenhuma compra confirmada. ";
    }
}
