package orbital.engine.simd;

import arc.util.OS;
import java.nio.*;

/** ARM64 only. Never claim the Windows SIMD backend or expose unchecked native pointers. */
public final class AndroidNeon{
    private static final boolean ready = load();

    private AndroidNeon(){}

    public static boolean available(){
        return ready;
    }

    private static boolean load(){
        if(!OS.isAndroid || !System.getProperty("os.arch", "").matches("aarch64|arm64")) return false;
        try{
            System.loadLibrary("orbital_neon");
            return verify();
        }catch(LinkageError | RuntimeException unavailable){
            return false;
        }
    }

    private static boolean verify(){
        ByteBuffer data = ByteBuffer.allocateDirect(5 * 5 * 4).order(ByteOrder.nativeOrder());
        FloatBuffer rows = data.asFloatBuffer();
        for(int i = 0; i < 5; i++){
            rows.put(10 + i, 2f);
            rows.put(15 + i, 0.0000001f);
            rows.put(20 + i, 0.25f);
        }
        if(!step(data, 5, 0, 5, 1f, true)) return false;
        for(int i = 0; i < 5; i++){
            if(rows.get(i) != 2f || rows.get(10 + i) != 1.5f || rows.get(15 + i) != 0f) return false;
        }
        return true;
    }

    static native boolean step(ByteBuffer data, int stride, int from, int count, float delta, boolean zero);
}
