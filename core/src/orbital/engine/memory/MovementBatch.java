package orbital.engine.memory;

import java.util.Arrays;
import java.util.function.IntFunction;

/** Game-thread storage. The same references survive until the next tick for flag cleanup. */
public final class MovementBatch<T>{
    private final IntFunction<T[]> allocate;
    public T[] refs;
    public float[] drag = new float[0];

    public MovementBatch(IntFunction<T[]> allocate){
        this.allocate = allocate;
        refs = allocate.apply(0);
    }

    /** Called only after releasing the previous frame. No old data needs copying. */
    public void reserve(int total){
        if(total <= refs.length) return;
        int capacity = Math.max(total, Math.max(16, refs.length + (refs.length >>> 1)));
        refs = allocate.apply(capacity);
        drag = new float[capacity];
    }

    public void release(int count){
        Arrays.fill(refs, 0, count, null);
    }
}
