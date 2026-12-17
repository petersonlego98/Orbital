package orbital.android.acceleration;

import android.os.PowerManager;
import arc.Core;
import arc.graphics.g3d.Camera3D;
import arc.math.geom.Vec3;
import arc.struct.Seq;
import orbital.engine.particles.ParticleAcceleration;
import orbital.graphics.g3d.Fx3D.Particle;
import java.nio.*;

public final class AndroidParticles implements ParticleAcceleration{
    private final ThermalMonitor monitor;
    private final ParticlePass pass = new ParticlePass();
    private final float[] axes = new float[9];
    private ByteBuffer rows;
    private FloatBuffer values;
    private static final int rowFloats = ParticlePass.rowBytes / 4;
    private float[] staging = {};
    private boolean failed;

    public AndroidParticles(PowerManager power){
        monitor = new ThermalMonitor(power);
    }

    @Override
    public int limit(int requested){
        return monitor.limit(requested);
    }

    @Override
    public boolean draw(Seq<Particle> particles, Camera3D camera, Vec3 right, Vec3 up, boolean vulkan){
        if(failed || particles.size > maximum || particles.size < minimum) return false;
        try{
            if(rows == null || rows.capacity() < particles.size * ParticlePass.rowBytes){
                rows = ByteBuffer.allocateDirect(Math.min(maximum, Integer.highestOneBit(particles.size-1)*2)
                    * ParticlePass.rowBytes).order(ByteOrder.nativeOrder());
                values = rows.asFloatBuffer();
            }
            //fill a Java array and copy it once: a put per float crosses into the direct buffer
            //163840 times per frame at the maximum load
            int length = particles.size * rowFloats, i = 0;
            if(staging.length < length) staging = new float[values.capacity()];
            float[] out = staging;
            for(int index = 0; index < particles.size; index++){
                Particle p = particles.get(index);
                out[i] = p.pos.x; out[i+1] = p.pos.y; out[i+2] = p.pos.z; out[i+3] = p.cell;
                out[i+4] = p.vel.x; out[i+5] = p.vel.y; out[i+6] = p.vel.z; out[i+7] = p.stretch;
                out[i+8] = p.color.r; out[i+9] = p.color.g; out[i+10] = p.color.b; out[i+11] = p.alpha;
                out[i+12] = p.time; out[i+13] = p.life; out[i+14] = p.from; out[i+15] = p.to;
                out[i+16] = p.rotation; out[i+17] = p.solid; out[i+18] = 0f; out[i+19] = 0f;
                i += rowFloats;
            }
            values.clear();
            values.put(out, 0, length);
            vector(0,right);
            vector(3,up);
            vector(6,camera.position);
            return pass.draw(file -> Core.files.internal("acceleration/" + file).readString(),
                rows,particles.size,camera.combined.val,axes,vulkan);
        }catch(RuntimeException | LinkageError e){
            android.util.Log.w("Orbital","Using the standard particle renderer",e);
            failed = true;
            pass.close();
            return false;
        }
    }

    private void vector(int i, Vec3 v){
        axes[i] = v.x;
        axes[i+1] = v.y;
        axes[i+2] = v.z;
    }

    public void close(){
        pass.close();
        rows = null;
        values = null;
        failed = false;
    }
}
