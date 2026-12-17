package orbital.android.acceleration;

import android.opengl.*;
import java.io.*;
import java.nio.*;
import static android.opengl.EGL14.*;
import static android.opengl.GLES31.*;

/** Standalone emulator test. Uses a pbuffer and the production shaders, no game or Activity. */
public final class ParticleSmoke{
    static final String root = "/data/local/tmp/orbital_accel/";
    static android.content.res.AssetManager assets;
    static String source(String file){
        try(BufferedReader reader = new BufferedReader(assets == null ? new FileReader(root + file) :
            new InputStreamReader(assets.open(file)))){
            StringBuilder builder = new StringBuilder();
            String line;
            while((line=reader.readLine()) != null) builder.append(line).append('\n');
            return builder.toString();
        }catch(IOException e){
            throw new IllegalStateException(e);
        }
    }

    static void check(boolean ok, String message){
        if(!ok) throw new AssertionError(message);
    }

    static void test(ParticlePass pass, boolean vk, int count){
        ByteBuffer rows = ByteBuffer.allocateDirect(80*count).order(ByteOrder.nativeOrder());
        FloatBuffer f = rows.asFloatBuffer();
        // Only the final invocation is visible. Check partial workgroups and premultiplied fade.
        for(int i=0; i<count; i++){
            f.put(new float[]{i==count-1 ? 0:4,0,0,0, 0,0,0,0, 1,0,0,1, 0.5f,1,0.5f,0.5f, 0,1,0,0});
        }
        glClearColor(0,0,0,0);
        glClear(GL_COLOR_BUFFER_BIT);
        float[] matrix = {1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1};
        float[] axes = {1,0,0, 0,1,0, 0,0,1};
        boolean drawn = pass.draw(ParticleSmoke::source,rows,count,matrix,axes,vk);
        if(!vk && glGetString(GL_VERSION).startsWith("OpenGL ES 3.0")){
            check(!drawn && glGetError()==0,"GLES 3.0 must defer to the standard renderer");
            System.out.println("GLES 3.0 fallback OK "+count);
            return;
        }
        check(drawn,"draw unavailable");
        check(pass.usedVulkan == vk,"backend did not run");
        ByteBuffer pixels = ByteBuffer.allocateDirect(4);
        glReadPixels(16,16,1,1,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
        int err = glGetError();
        check(err==0,"GL error "+err);
        check(Math.abs((pixels.get(0)&255)-191)<=2 && pixels.get(1)==0,"pixel "+(pixels.get(0)&255));
        glReadPixels(1,1,1,1,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
        check(pixels.get(0)==0,"outside sprite");
        int[] state = new int[1];
        for(int key : new int[]{GL_CURRENT_PROGRAM, GL_VERTEX_ARRAY_BINDING, GL_ARRAY_BUFFER_BINDING, GL_SHADER_STORAGE_BUFFER_BINDING}){
            glGetIntegerv(key,state,0);
            check(state[0]==0,"leaked GL state "+key);
        }
        System.out.println((vk ? "Vulkan" : "GLES")+" compute + instancing OK "+count);
    }

    public static void main(String[] args){
        System.loadLibrary("orbital_vk");
        EGLDisplay display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
        int[] out = new int[2];
        check(eglInitialize(display,out,0,out,1),"eglInitialize");
        EGLConfig[] configs = new EGLConfig[1];
        check(eglChooseConfig(display,new int[]{EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RENDERABLE_TYPE,64,
            EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_NONE},0,configs,0,1,out,0)
            && out[0]>0,"config");
        EGLContext context = eglCreateContext(display,configs[0],EGL_NO_CONTEXT,new int[]{EGL_CONTEXT_CLIENT_VERSION,3,EGL_NONE},0);
        EGLSurface surface = eglCreatePbufferSurface(display,configs[0],new int[]{EGL_WIDTH,32,EGL_HEIGHT,32,EGL_NONE},0);
        check(eglMakeCurrent(display,surface,surface,context),"makeCurrent");
        System.out.println(glGetString(GL_VERSION)+" "+glGetString(GL_RENDERER));
        ParticlePass pass = new ParticlePass();
        try{
            glGenTextures(1,out,0);
            glBindTexture(GL_TEXTURE_2D,out[0]);
            ByteBuffer tex = ByteBuffer.allocateDirect(4);
            tex.putInt(0,-1);
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,1,1,0,GL_RGBA,GL_UNSIGNED_BYTE,tex);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
            glViewport(0,0,32,32);
            for(boolean vk : new boolean[]{false,true,false}){
                for(int count : new int[]{64,65,1400}) test(pass,vk,count);
                pass.close();
            }
        }catch(Throwable error){
            error.printStackTrace(System.out);
            throw error;
        }finally{
            pass.close();
            eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);
            eglDestroySurface(display,surface);
            eglDestroyContext(display,context);
            eglTerminate(display);
        }
    }
}
