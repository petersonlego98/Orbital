package orbital.android.acceleration;

import android.opengl.*;
import java.nio.*;
import static android.opengl.GLES31.*;

/** GLES 3.0 instanced presentation. GLES 3.1 can fill the instance buffer without a CPU round trip. */
final class ParticlePass{
    static final int rowBytes = 80;
    private final int[] previous = new int[5], ids = new int[2];
    private final VulkanParticles vk = new VulkanParticles();
    private int program, compute, projection, right, up, eye, countLocation;
    private EGLContext context;
    private boolean storage;
    boolean usedVulkan;

    interface Source{ String read(String file); }

    private void init(Source source){
        glGetIntegerv(GL_MAJOR_VERSION, ids, 0);
        glGetIntegerv(GL_MINOR_VERSION, ids, 1);
        if(ids[0] < 3) throw new IllegalStateException("GLES 3 is required");
        storage = ids[0] > 3 || ids[1] >= 1;
        ids[0] = ids[1] = 0;
        program = ParticlePrograms.link(source.read("particles.vert"), source.read("particles.frag"));
        projection = glGetUniformLocation(program, "projection");
        right = glGetUniformLocation(program, "rightAxis");
        up = glGetUniformLocation(program, "upAxis");
        eye = glGetUniformLocation(program, "eye");
        glGenVertexArrays(1, ids, 0);
        glGenBuffers(1, ids, 1);
        if(ids[0] == 0 || ids[1] == 0) throw new IllegalStateException("Particle buffers unavailable");
        glBindVertexArray(ids[0]);
        glBindBuffer(GL_ARRAY_BUFFER, ids[1]);
        for(int i=0; i<4; i++){
            glEnableVertexAttribArray(i);
            glVertexAttribPointer(i, 4, GL_FLOAT, false, rowBytes, i * 16);
            glVertexAttribDivisor(i, 1);
        }
    }

    boolean draw(Source source, ByteBuffer rows, int count, float[] matrix, float[] axes, boolean vulkan){
        EGLContext current = EGL14.eglGetCurrentContext();
        if(current.equals(EGL14.EGL_NO_CONTEXT)) return false;
        if(!current.equals(context)){
            forget();
            context = current;
        }
        glGetIntegerv(GL_CURRENT_PROGRAM, previous, 0);
        glGetIntegerv(GL_VERTEX_ARRAY_BINDING, previous, 1);
        glGetIntegerv(GL_ARRAY_BUFFER_BINDING, previous, 2);
        boolean bound = false;
        try{
            if(program == 0) init(source);
            if(!vulkan) vk.close();
            usedVulkan = vulkan && vk.run(rows, count);
            if(!usedVulkan && !storage) return false;
            glBindVertexArray(ids[0]);
            glBindBuffer(GL_ARRAY_BUFFER, ids[1]);
            glBufferData(GL_ARRAY_BUFFER, count * rowBytes, rows, GL_STREAM_DRAW);
            if(!usedVulkan){
                if(compute == 0){
                    compute = ParticlePrograms.link(source.read("particles.comp"), null);
                    countLocation = glGetUniformLocation(compute, "count");
                }
                glGetIntegerv(GL_SHADER_STORAGE_BUFFER_BINDING, previous, 3);
                glGetIntegeri_v(GL_SHADER_STORAGE_BUFFER_BINDING, 0, previous, 4);
                // Leave an existing indexed range intact, including its offset and length.
                if(previous[4] != 0) return false;
                glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, ids[1]);
                bound = true;
                glUseProgram(compute);
                glUniform1ui(countLocation, count);
                glDispatchCompute((count+63)/64, 1, 1);
                glMemoryBarrier(GL_VERTEX_ATTRIB_ARRAY_BARRIER_BIT | GL_BUFFER_UPDATE_BARRIER_BIT);
            }
            glUseProgram(program);
            glUniformMatrix4fv(projection, 1, false, matrix, 0);
            glUniform3fv(right, 1, axes, 0);
            glUniform3fv(up, 1, axes, 3);
            glUniform3fv(eye, 1, axes, 6);
            glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, count);
            return true;
        }finally{
            if(bound){
                glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, 0);
                glBindBuffer(GL_SHADER_STORAGE_BUFFER, previous[3]);
            }
            glBindBuffer(GL_ARRAY_BUFFER, previous[2]);
            glBindVertexArray(previous[1]);
            glUseProgram(previous[0]);
        }
    }

    void close(){
        vk.close();
        if(context != null && context.equals(EGL14.eglGetCurrentContext())){
            if(program != 0) glDeleteProgram(program);
            if(compute != 0) glDeleteProgram(compute);
            glDeleteVertexArrays(1, ids, 0);
            glDeleteBuffers(1, ids, 1);
        }
        forget();
    }

    private void forget(){
        context = null;
        program = compute = ids[0] = ids[1] = 0;
    }
}
