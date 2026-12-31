package orbital.service;

import orbital.service.FounderInventory.Status;
import java.util.function.LongSupplier;

/** Game thread only. A response belongs to exactly one session and expires in memory. */
public final class FounderAppearance{
    private final LongSupplier clock;
    private long verifiedAt;
    private int generation;
    private Status status;

    public FounderAppearance(){
        this(System::nanoTime);
    }

    public FounderAppearance(LongSupplier clock){
        this.clock = clock;
    }

    public int reset(){
        status = null;
        return ++generation;
    }

    public boolean current(int id){
        status();
        return id == generation;
    }

    public void receive(int id, Status result){
        if(!current(id)) return;
        status = result;
        if(result == Status.entitled) verifiedAt = clock.getAsLong();
        else generation++;
    }

    public Status status(){
        if(status == Status.entitled && clock.getAsLong() - verifiedAt >= 120_000_000_000L){
            status = Status.serverError;
            generation++;
        }
        return status;
    }

    public boolean active(){
        return status() == Status.entitled;
    }
}
