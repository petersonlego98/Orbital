package orbital.engine.particles;

import arc.graphics.g3d.Camera3D;
import arc.math.geom.Vec3;
import arc.struct.Seq;
import orbital.graphics.g3d.Fx3D.Particle;

/** Optional renderer. Particle ownership, lifetime and game state remain on the game thread. */
public interface ParticleAcceleration{
    String gpuKey = "orbitalgpuparticles", vulkanKey = "orbitalvulkancompute", thermalKey = "orbitalthermal";
    int minimum = 64, maximum = 8192, stride = 20;

    boolean draw(Seq<Particle> particles, Camera3D camera, Vec3 right, Vec3 up, boolean vulkan);
    int limit(int requested);
}
