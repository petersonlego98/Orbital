package orbital.android.acceleration;

import java.nio.ByteBuffer;

/** Called only by the render thread. A failed device is retired until the renderer is recreated. */
final class VulkanParticles{
    private long handle;
    private boolean failed;

    boolean run(ByteBuffer rows, int count){
        if(failed) return false;
        try{
            if(handle == 0){
                System.loadLibrary("orbital_vk");
                handle = open();
            }
            if(handle != 0 && dispatch(handle, rows, count)) return true;
        }catch(LinkageError | RuntimeException unavailable){
            android.util.Log.w("Orbital", "Vulkan compute unavailable", unavailable);
        }
        failed = true;
        close();
        return false;
    }

    void close(){
        if(handle != 0) destroy(handle);
        handle = 0;
    }

    private static native long open();
    private static native boolean dispatch(long handle, ByteBuffer buffer, int count);
    private static native void destroy(long handle);
}
