package orbital.graphics.g3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g3d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import arc.util.noise.*;
import orbital.content.*;
import orbital.type.*;
import orbital.world.*;

/** Landscape around a launch pad, shaped and coloured like the world it belongs to. */
final class VoyageGround{
    /** Radius of the landscape; its border dissolves into the sky. */
    static final float reach = 300f;
    private static final int rings = 62, spokes = 112, stride = 7;
    private static final float first = 5f;

    final Color low, mid, high, horizon = new Color(), zenith = new Color();
    /** Whether there is a sky with clouds, or just stars. */
    final boolean air;
    final Planet world;

    private final WorldBiome biome;
    private final float seed, relief, sea;
    private final Mesh mesh;
    /** The floors that the sectors of this world are made of: ground, heights, depths. */
    private final Texture[] floors = new Texture[3];
    private static Shader shader;

    VoyageGround(Planet world){
        this.world = world;
        WorldStyle style = world instanceof ExpeditionWorld body ? body.style : null;
        WorldBiome found = BodyEffects.biome(world);
        biome = found != null ? found : world.parent == null ? WorldBiome.magma : WorldBiome.ash;
        low = style == null ? biome.dark : style.low;
        mid = style == null ? biome.mid : style.mid;
        high = style == null ? biome.light : style.high;
        air = world.hasAtmosphere;
        seed = world.name.hashCode() % 997;
        relief = switch(biome){
            case magma, frost, scarlet -> 34f;
            case sandsea, storm -> 15f;
            case ocean -> 14f;
            case forest -> 20f;
            default -> 26f;
        };
        sea = air && (biome == WorldBiome.ocean || biome == WorldBiome.forest) ? (biome == WorldBiome.ocean ? 0.6f : -1.6f) : -1000f;
        if(air){
            horizon.set(world.atmosphereColor).lerp(Color.white, 0.22f).mul(0.74f);
            zenith.set(world.atmosphereColor).mul(0.30f).lerp(Color.valueOf("0a1130"), 0.35f);
        }
        Block[] blocks = {biome.base, biome.ridge, biome.basin};
        for(int i = 0; i < 3; i++){
            floors[i] = new Texture(Core.files.internal("models/floor-" + blocks[i].name + ".png"), true);
            floors[i].setFilter(Texture.TextureFilter.mipMapLinearLinear, Texture.TextureFilter.nearest);
            floors[i].setWrap(Texture.TextureWrap.repeat);
        }
        mesh = build();
    }

    private float noise(int salt, int octaves, float scale, float x, float z){
        return Simplex.noise3d((int)seed + salt, octaves, 0.5, scale, x, 7.3f + salt, z);
    }

    private float height(float x, float z){
        float r = Mathf.len(x, z), open = Interp.smooth.apply(Mathf.clamp((r - 19f) / 46f));
        if(open <= 0f) return 0f;
        float land = noise(0, 4, 0.012f, x, z), ridge = 1f - Math.abs(noise(3, 4, 0.017f, x, z) - 0.5f) * 2f;
        float h = switch(biome){
            //long dunes with a sharp crest
            case sandsea -> (1f - Math.abs(Mathf.sin(x * 0.045f + z * 0.02f + land * 7f))) * 0.65f + land * 0.4f - 0.25f;
            case ocean -> (land - 0.47f) * 2.3f;
            default -> (land - 0.42f) * 0.9f + ridge * ridge * ridge * 0.85f - 0.12f;
        };
        if(!air){
            //craters instead of valleys
            float bowl = noise(9, 1, 0.034f, x, z);
            h = h * 0.55f + Mathf.clamp((bowl - 0.62f) * 5f) * (bowl > 0.72f ? -0.35f : 0.35f);
        }
        return h * relief * open * (0.5f + 0.75f * Mathf.clamp(r / 190f));
    }

    private Mesh build(){
        float[] vertices = new float[(1 + rings * spokes) * stride];
        short[] indices = new short[spokes * 3 + (rings - 1) * spokes * 6];
        Vec3 a = new Vec3(), b = new Vec3();
        Color masks = new Color();
        for(int i = 0; i < vertices.length / stride; i++){
            int ring = (i - 1) / spokes;
            float r = i == 0 ? 0f : first * Mathf.pow(reach / first, ring / (rings - 1f)), angle = (i - 1) % spokes * Mathf.PI2 / spokes;
            float x = Mathf.cos(angle) * r, z = Mathf.sin(angle) * r, step = 0.6f + r * 0.02f, h = height(x, z);
            a.set(step * 2f, height(x + step, z) - height(x - step, z), 0f);
            b.set(0f, height(x, z + step) - height(x, z - step), step * 2f);
            b.crs(a).nor();
            int o = i * stride;
            vertices[o] = x;
            //the sea covers whatever is below it
            vertices[o + 1] = Math.max(h, sea);
            vertices[o + 2] = z;
            vertices[o + 3] = b.x;
            vertices[o + 4] = b.y;
            vertices[o + 5] = b.z;
            float cleared = 1f - Interp.smooth.apply(Mathf.clamp((r - 13f) / 16f));
            vertices[o + 6] = masks.set(Mathf.clamp(0.42f + h / relief * 0.55f), noise(21, 3, 0.05f, x, z), cleared, 1f).toFloatBits();
        }
        int cursor = 0;
        for(int s = 0; s < spokes; s++){
            int next = (s + 1) % spokes;
            indices[cursor++] = 0;
            indices[cursor++] = (short)(1 + next);
            indices[cursor++] = (short)(1 + s);
            for(int ring = 0; ring < rings - 1; ring++){
                int p = 1 + ring * spokes + s, q = 1 + ring * spokes + next;
                for(int index : new int[]{p, q, p + spokes, q, q + spokes, p + spokes}) indices[cursor++] = (short)index;
            }
        }
        Mesh result = new Mesh(true, vertices.length / stride, indices.length, VertexAttribute.position3, VertexAttribute.normal, VertexAttribute.color);
        result.setVertices(vertices);
        result.getIndicesBuffer().clear();
        result.getIndicesBuffer().put(indices).flip();
        return result;
    }

    /** @param flame light of the engines; its strength goes in {@code power} */
    void render(Camera3D cam, Vec3 light, Vec3 flame, float power){
        if(shader == null) shader = new Shader(Core.files.internal("shaders/ground3d.vert"), Core.files.internal("shaders/ground3d.frag"));
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        shader.bind();
        shader.setUniformMatrix4("u_proj", cam.combined.val);
        shader.setUniformf("u_campos", cam.position);
        shader.setUniformf("u_lightdir", light);
        shader.setUniformf("u_low", low.r, low.g, low.b);
        shader.setUniformf("u_mid", mid.r, mid.g, mid.b);
        shader.setUniformf("u_high", high.r, high.g, high.b);
        shader.setUniformf("u_fog", horizon.r, horizon.g, horizon.b);
        shader.setUniformf("u_range", air ? 210f : 100000f, reach, sea, Time.globalTime / 60f);
        shader.setUniformf("u_flame", flame.x, flame.y, flame.z, power);
        shader.setUniformf("u_matter", biome == WorldBiome.magma ? 1f : biome == WorldBiome.iron ? 0.25f : 0f,
            biome == WorldBiome.frost || biome == WorldBiome.scarlet ? 1f : biome == WorldBiome.prism || biome == WorldBiome.jade ? 0.7f : 0.12f,
            biome == WorldBiome.prism || biome == WorldBiome.jade || biome == WorldBiome.dusk ? 1f : 0f);
        for(int i = 0; i < 3; i++){
            floors[i].bind(i + 1);
            shader.setUniformi("u_floor" + i, i + 1);
        }
        Model3D.rockDetail().bind(0);
        shader.setUniformi("u_detailmap", 0);
        mesh.render(shader, Gl.triangles);
        Gl.disable(Gl.blend);
    }

    void dispose(){
        mesh.dispose();
        for(Texture floor : floors) floor.dispose();
    }
}
