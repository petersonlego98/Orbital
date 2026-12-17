package orbital.diagnostics;

import java.lang.reflect.Method;

/** Android does not ship the JDK management module. Keep its types out of class signatures. */
final class PlatformMetrics{
    private PlatformMetrics(){}

    static Object bean(String name){
        try{
            return Class.forName("java.lang.management.ManagementFactory").getMethod(name).invoke(null);
        }catch(ReflectiveOperationException | RuntimeException | LinkageError unavailable){
            return null;
        }
    }

    static Method method(Object bean, String type, String name){
        if(bean == null) return null;
        try{
            return Class.forName(type).getMethod(name);
        }catch(ReflectiveOperationException | RuntimeException | LinkageError unavailable){
            return null;
        }
    }
}
