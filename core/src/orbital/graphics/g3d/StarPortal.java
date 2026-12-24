package orbital.graphics.g3d;

import arc.graphics.*;
import arc.graphics.g3d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import orbital.content.*;

/** The ring-shaped portal floating next to Quatia in the star map, and its energy surface. */
public class StarPortal{
    public static final Color light = Color.valueOf("7fe9ff"), deep = Color.valueOf("3a5cff");

    private static final int segments = 72, rings = 9;
    private static final float holeRadius = 0.31f;

    private static final Mat3D transform = new Mat3D();
    private static final Vec3 position = new Vec3(), v1 = new Vec3(), v2 = new Vec3(), v3 = new Vec3(), v4 = new Vec3();
    private static final Color c1 = new Color(), c2 = new Color();

    /** @return whether the map is showing the system the portal belongs to, or Quatia itself. */
    public static boolean visible(PlanetParams params){
        return Planets.qatia != null && params.planet != null && params.planet.solarSystem == Planets.qatia.solarSystem
            && (params.systemView || params.planet == Planets.qatia);
    }

    /** Diameter of the ring. The system view is seen from far away, so the portal grows there. */
    public static float size(PlanetParams params){
        return params.systemView ? 2.4f : 0.9f;
    }

    /** Beside the planet when seen from above; over its pole, clear of the globe, when seen up close. */
    public static Vec3 position(PlanetParams params, Vec3 out){
        return params.systemView ? out.set(Planets.qatia.position).add(2.6f, 0.4f, 0f) :
            out.set(Planets.qatia.position).add(0.75f, 1.7f, 0f);
    }

    /** @return whether a pick ray passes through the ring and is not blocked by the planet. */
    public static boolean hit(PlanetParams params, Ray ray){
        if(!visible(params)) return false;
        position(params, position);
        float along = v1.set(position).sub(ray.origin).dot(ray.direction);
        if(along <= 0f || v2.set(ray.direction).scl(along).add(ray.origin).dst(position) > size(params) * 0.6f) return false;
        Vec3 planet = Planets.qatia.intersect(ray, Planets.qatia.radius);
        return planet == null || planet.dst(ray.origin) > along;
    }

    public static void draw(PlanetRenderer renderer, PlanetParams params){
        if(!visible(params)) return;
        position(params, position);
        Camera3D cam = renderer.cam;
        //always turned to the camera, with a slow sway that shows its depth
        float dx = cam.position.x - position.x, dy = cam.position.y - position.y, dz = cam.position.z - position.z;
        float yaw = Mathf.atan2(dz, dx) * Mathf.radDeg + Mathf.sin(Time.globalTime, 90f, 22f);
        float pitch = -Mathf.atan2(Mathf.len(dx, dz), dy) * Mathf.radDeg * 0.8f;
        draw(cam, renderer.batch, position, size(params), yaw, pitch, 1f);
    }

    /** Draws the ring and, over it, the swirling surface. Expects depth testing to be enabled. */
    public static void draw(Camera3D cam, VertexBatch3D batch, Vec3 pos, float size, float yaw, float pitch, float alpha){
        transform.setToTranslation(pos).rotate(Vec3.Y, yaw).rotate(Vec3.X, pitch).scale(size, size, size);
        drawRing(cam, alpha);
        drawEnergy(cam, batch, alpha);
    }

    static void preparePart(Camera3D cam, VertexBatch3D batch, Vec3 pos, boolean ring){
        transform.setToTranslation(pos).scale(2.4f, 2.4f, 2.4f);
        if(ring) drawRing(cam, 1f);
        else drawEnergy(cam, batch, 1f);
    }

    private static void drawRing(Camera3D cam, float alpha){
        if(alpha < 1f){
            Gl.enable(Gl.blend);
            Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        }
        Models3D.portal().render(cam, transform, c2.set(Color.white).a(alpha), 0f, c1.set(light).a(0.3f), 0f);

    }

    private static void drawEnergy(Camera3D cam, VertexBatch3D batch, float alpha){
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.one);
        Gl.depthMask(false);
        Gl.disable(Gl.cullFace);

        batch.proj(cam.combined);
        float time = Time.globalTime / 60f;
        for(int ring = 0; ring < rings; ring++){
            float in = ring / (float)rings, out = (ring + 1f) / rings;
            for(int i = 0; i < segments; i++){
                float a1 = i * 360f / segments, a2 = (i + 1) * 360f / segments;
                vertex(v1, in, a1);
                vertex(v2, out, a1);
                vertex(v3, out, a2);
                vertex(v4, in, a2);
                swirl(c1, in, a1, time, alpha);
                batch.vertex(v1, c1);
                batch.vertex(v2, swirl(c2, out, a1, time, alpha));
                batch.vertex(v3, swirl(c2, out, a2, time, alpha));
                batch.vertex(v1, c1);
                batch.vertex(v3, c2);
                batch.vertex(v4, swirl(c2, in, a2, time, alpha));
            }
        }
        batch.flush(Gl.triangles);

        Gl.depthMask(true);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        Gl.disable(Gl.blend);
        Gl.enable(Gl.cullFace);
    }

    private static void vertex(Vec3 out, float radius, float angle){
        //slightly sunken centre, like a lens
        Mat3D.prj(out.set(Mathf.cosDeg(angle) * radius * holeRadius, Mathf.sinDeg(angle) * radius * holeRadius, (radius - 1f) * 0.06f), transform);
    }

    private static Color swirl(Color out, float radius, float angle, float time, float alpha){
        float arm = Mathf.sinDeg(angle * 3f + radius * 260f - time * 140f) * 0.5f + 0.5f;
        return out.set(deep).lerp(light, arm * 0.7f + (1f - radius) * 0.3f).a((0.35f + arm * 0.45f) * alpha);
    }
}
