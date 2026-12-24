package orbital.graphics.g3d;

import arc.graphics.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import orbital.*;
import orbital.content.*;
import orbital.graphics.*;
import orbital.type.*;

/** Orbital meshes stay small. Only the inspected body keeps a high-resolution surface. */
public final class WorldMesh implements GenericMesh{
    /** Size of the array in worldsurface.frag. */
    static final int maxVents = 4;
    private static final int star = 9;
    /** Radius of the sphere the black hole is drawn on; light bends visibly inside it. */
    private static final float holeBound = 2.65f;

    private static WorldMesh focus;
    private static Mesh shell;
    private static final Vec3 direction = new Vec3(), eye = new Vec3(), local = new Vec3();
    private static final Mat3D shellTransform = new Mat3D();
    private static final float[] vents = new float[maxVents * 4];

    private final Planet body;
    private final WorldRelief surface;
    private final Color dark, mid, light;
    private final @Nullable WorldAir air;
    private final float radius, frequency, feature, coast, seed;
    private final int mode;
    private final boolean hole;
    private Mesh far, near;

    public WorldMesh(Planet body, WorldBiome biome){
        this(body, biome, null);
    }

    public static WorldMesh star(Planet body, Color color){
        return new WorldMesh(body, null, color);
    }

    public static WorldMesh singularity(Planet body){
        return new WorldMesh(body, null, null);
    }

    private WorldMesh(Planet body, WorldBiome biome, Color star){
        this.body = body;
        boolean rock = biome != null && body.radius < 0.5f;
        WorldStyle style = body instanceof ExpeditionWorld world ? world.style : null;
        frequency = style == null ? 1f : style.frequency;
        feature = style == null ? .5f : style.feature;
        coast = biome == WorldBiome.ocean ? .45f + feature * .2f : .39f + feature * .14f;
        surface = new WorldRelief(body.name.hashCode() & 0x7fff, biome, rock, frequency, feature, coast);
        dark = style != null ? style.low : biome == null ? Color.black : biome.dark;
        mid = style != null ? style.mid : biome == null ? (star == null ? Color.black : star) : biome.mid;
        light = style != null ? style.high : biome == null ? Color.white : biome.light;
        hole = biome == null && star == null;
        mode = biome == null ? WorldMesh.star : rock ? 0 : body == Planets.krios0 ? 8 : switch(biome){
            case storm -> 1;
            case forest, ocean -> 2;
            case magma -> 3;
            case frost, scarlet -> 4;
            case sandsea -> 5;
            case jade, prism, dusk -> 6;
            default -> 7;
        };
        air = rock ? null : WorldAir.of(biome, dark, mid, light, feature);
        seed = seed(body);
        radius = hole ? body.radius * holeBound : body.radius;
    }

    static float seed(Planet body){
        return (body.name.hashCode() & 1023) * 0.013f;
    }

    static float seconds(){
        return Time.globalTime / 60f;
    }

    private int detailRows(){
        return hole || mode == star ? 56 : 112;
    }

    java.util.function.Supplier<LunarGeometry> geometryBuilder(){
        WorldRelief snapshot = surface.copy();
        float size = radius;
        int rows = detailRows();
        return () -> new LunarGeometry(snapshot, size, rows);
    }

    void prepareFar(){
        if(far == null) far = new LunarGeometry(surface, radius, 30).upload();
    }

    @Override public void render(PlanetParams params, Mat3D projection, Mat3D transform){
        boolean inspect = params.inspects(body);
        boolean close = inspect && (focus == this || !params.drawUi || !MapGeometry.defer(this));
        if(inspect && params.drawUi) orbital.diagnostics.StabilityProbe.mapDetail(close);
        if(close && focus != this){
            if(focus != null) focus.release();
            LunarGeometry ready = MapGeometry.take(this);
            near = (ready == null ? new LunarGeometry(surface, radius, detailRows()) : ready).upload();
            focus = this;
        }
        if(!close) prepareFar();
        Mesh mesh = close ? near : far;
        direction.set(body.solarSystem.position).sub(body.position).nor();
        float scale = viewScale(transform);
        eye.set(Vars.renderer.planets.cam.position).sub(body.position).scl(1f / Math.max(0.0001f, body.radius * scale));
        if(hole){
            renderHole(params, projection, transform, mesh);
            return;
        }

        Shader shader = Shaders.worldSurface;
        shader.bind();
        shader.setUniformMatrix4("u_proj", projection.val);
        shader.setUniformMatrix4("u_trans", transform.val);
        shader.setUniformf("u_low", dark.r, dark.g, dark.b);
        shader.setUniformf("u_mid", mid.r, mid.g, mid.b);
        shader.setUniformf("u_high", light.r, light.g, light.b);
        shader.setUniformf("u_style", frequency, feature, coast);
        shader.setUniformi("u_mode", mode);
        shader.setUniformi("u_close", close ? 1 : 0);
        for(int i = 0; i < maxVents; i++){
            BodyEffects.vent(body, i, local);
            vents[i * 4] = local.x;
            vents[i * 4 + 1] = local.y;
            vents[i * 4 + 2] = local.z;
            vents[i * 4 + 3] = BodyEffects.eruption(body, i);
        }
        shader.setUniform4fv("u_vents", vents, 0, vents.length);
        boolean clouds = air != null && close && params.drawsAir();
        sky(shader, transform, clouds, clouds ? air.turn() * Mathf.degRad : 0f);
        mesh.render(shader, Gl.triangles);
    }

    /** What the ground and the cloud layer share. */
    private void sky(Shader shader, Mat3D transform, boolean clouds, float turn){
        shader.setUniformf("u_lightdir", direction);
        shader.setUniformf("u_eye", eye);
        shader.setUniformf("u_seed", seed);
        shader.setUniformf("u_time", seconds());
        shader.setUniformf("u_sunlocal", Mat3D.unrotate(local.set(direction), transform).nor());
        if(clouds){
            shader.setUniformf("u_air", air.frequency, air.stretch, air.swirl, 0f);
            shader.setUniformf("u_cover", air.cover, air.soft, air.opacity, air.storms);
        }else{
            shader.setUniformf("u_air", 0f, 1f, 0f, 0f);
            shader.setUniformf("u_cover", 1f, 1f, 0f, 0f);
        }
        if(shader == Shaders.worldSurface) shader.setUniformf("u_airspin", turn);
    }

    /** Draws the cloud layer over the ground; only the inspected world has one. */
    void renderClouds(PlanetParams params, Mat3D projection){
        if(air == null || !params.inspects(body)) return;
        if(shell == null){
            shell = new LunarGeometry((x, y, z, r, data, i) -> {
                data[i] = x * r;
                data[i + 1] = y * r;
                data[i + 2] = z * r;
                data[i + 6] = Color.whiteFloatBits;
            }, 1f, 64).upload();
        }
        direction.set(body.solarSystem.position).sub(body.position).nor();
        eye.set(Vars.renderer.planets.cam.position).sub(body.position).scl(1f / body.radius);
        //unrotate() expects a pure rotation, so the scale comes after the sun's direction is known
        shellTransform.setToTranslation(body.position).rotate(Vec3.Y, body.getRotation() + air.turn());
        Shader shader = Shaders.cloudShell;
        shader.bind();
        sky(shader, shellTransform, true, 0f);
        float scale = body.radius * (1f + air.height);
        shellTransform.scale(scale, scale, scale);
        shader.setUniformMatrix4("u_proj", projection.val);
        shader.setUniformMatrix4("u_trans", shellTransform.val);
        shader.setUniformf("u_bright", air.bright.r, air.bright.g, air.bright.b);
        shader.setUniformf("u_shade", air.shade.r, air.shade.g, air.shade.b);
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        Gl.depthMask(false);
        shell.render(shader, Gl.triangles);
        Gl.depthMask(true);
    }

    private void renderHole(PlanetParams params, Mat3D projection, Mat3D transform, Mesh mesh){
        Shader shader = Shaders.blackHole;
        shader.bind();
        Vars.renderer.planets.skybox.bind();
        shader.setUniformi("u_sky", 0);
        shader.setUniformMatrix4("u_proj", projection.val);
        shader.setUniformMatrix4("u_trans", transform.val);
        shader.setUniformf("u_eye", eye);
        shader.setUniformf("u_bound", holeBound);
        shader.setUniformf("u_time", seconds());
        shader.setUniformf("u_stars", params.drawSkybox ? 1f : 0f);
        mesh.render(shader, Gl.triangles);
    }

    boolean isStar(){
        return mode == star && !hole;
    }

    boolean isHole(){
        return hole;
    }

    float meshRadius(){
        return radius;
    }

    /** Uniform scale of a transform, so the eye stays in the same units when a body is drawn far away. */
    static float viewScale(Mat3D transform){
        float x = transform.val[Mat3D.M00], y = transform.val[Mat3D.M10], z = transform.val[Mat3D.M20];
        return Mathf.sqrt(x * x + y * y + z * z);
    }

    Color color(){
        return mid;
    }

    private void release(){
        if(near != null) near.dispose();
        near = null;
        if(focus == this) focus = null;
    }

    @Override public void dispose(){
        release();
        if(far != null) far.dispose();
        far = null;
    }
}
