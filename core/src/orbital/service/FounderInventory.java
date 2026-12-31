package orbital.service;

import arc.func.Cons;

/** Read-only Play inventory. A local result is never proof of entitlement. */
public interface FounderInventory{
    String product = "founder_pack";

    enum Status{
        checking, empty, pending, unverified, unavailable, signedEmpty, verifiedLocked, otherAccount, loginError, serverError, invalidReceipt, entitled
    }

    /** Returns a cancellation handle. Results are delivered on the game thread. */
    Runnable query(Cons<Status> result);

    default Runnable verify(Cons<Status> result){
        result.get(Status.unavailable);
        return () -> {};
    }

    static Status include(Status current, String app, String source, String item, boolean purchased, boolean pending){
        if(!app.equals(source) || !product.equals(item)) return current;
        if(purchased || current == Status.unverified) return Status.unverified;
        return pending ? Status.pending : current;
    }
}
