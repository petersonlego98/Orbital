package orbital.diagnostics;

import orbital.engine.threading.*;

import java.lang.reflect.Method;

/** Snapshot of the engine pool plus the JVM thread count, for the diagnostics overlay. */
public final class ThreadMonitor{
    private final Object threads = PlatformMetrics.bean("getThreadMXBean");
    private final Method count = PlatformMetrics.method(threads, "java.lang.management.ThreadMXBean", "getThreadCount");

    private int threadCount(){
        if(count != null){
            try{
                return (Integer)count.invoke(threads);
            }catch(ReflectiveOperationException | RuntimeException unavailable){
                // Fall back to an estimate of the current thread group.
            }
        }
        return Thread.activeCount();
    }

    public Sample sample(OrbitalJobSystem jobs){
        if(jobs == null){
            return new Sample(0, 0, 0, 0, 0, threadCount());
        }

        OrbitalWorkerPool pool = jobs.workerPool();
        return new Sample(
            jobs.workerCount(),
            pool.activeThreads(),
            pool.runningThreads(),
            pool.queuedTasks(),
            pool.steals(),
            threadCount());
    }

    public record Sample(int configuredWorkers, int activeWorkers, int runningWorkers,
                         int queuedTasks, long steals, int jvmThreads){
    }
}
