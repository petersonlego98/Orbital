package orbital.diagnostics;

import java.lang.reflect.*;

/**
 * Lightweight CPU and heap sample for the diagnostics overlay.
 *
 * <p>{@code com.sun.management} is read reflectively so the engine still works on a JRE that only
 * exposes the standard management interfaces. Load averages are reported as {@code -1}
 * when the platform does not provide them, instead of pretending to know.</p>
 */
public final class CpuMonitor{
    private final Object os = PlatformMetrics.bean("getOperatingSystemMXBean");
    private final Object memory = PlatformMetrics.bean("getMemoryMXBean");
    private final Method heap = PlatformMetrics.method(memory, "java.lang.management.MemoryMXBean", "getHeapMemoryUsage");
    private final Method heapUsed = PlatformMetrics.method(memory, "java.lang.management.MemoryUsage", "getUsed");
    private final Method heapMax = PlatformMetrics.method(memory, "java.lang.management.MemoryUsage", "getMax");

    private final Method processLoad;
    private final Method systemLoad;

    public CpuMonitor(){
        processLoad = method("getProcessCpuLoad");
        systemLoad = method("getCpuLoad");
    }

    public Sample sample(){
        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        long max = runtime.maxMemory();
        long sampledUsed = used, sampledMax = max;
        if(heap != null && heapUsed != null && heapMax != null){
            try{
                Object usage = heap.invoke(memory);
                sampledUsed = (Long)heapUsed.invoke(usage);
                sampledMax = (Long)heapMax.invoke(usage);
            }catch(ReflectiveOperationException | RuntimeException unavailable){
                // Runtime supplies both fields on platforms without management support.
            }
        }
        return new Sample(
            Runtime.getRuntime().availableProcessors(),
            read(processLoad),
            read(systemLoad),
            sampledUsed, sampledMax, used, max);
    }

    private double read(Method method){
        if(method == null) return -1.0;
        try{
            Object value = method.invoke(os);
            if(!(value instanceof Number number)) return -1.0;
            double load = number.doubleValue();
            return load < 0.0 ? -1.0 : load;
        }catch(ReflectiveOperationException | RuntimeException unavailable){
            return -1.0;
        }
    }

    private Method method(String name){
        return PlatformMetrics.method(os, "com.sun.management.OperatingSystemMXBean", name);
    }

    public record Sample(int processors, double processLoad, double systemLoad,
                         long heapUsed, long heapMax, long runtimeUsed, long runtimeMax){
        /** @return process load in percent, or -1 when unavailable. */
        public double processLoadPercent(){
            return processLoad < 0.0 ? -1.0 : processLoad * 100.0;
        }

        /** @return system load in percent, or -1 when unavailable. */
        public double systemLoadPercent(){
            return systemLoad < 0.0 ? -1.0 : systemLoad * 100.0;
        }
    }
}
