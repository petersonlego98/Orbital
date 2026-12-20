package orbital.graphics.g3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g3d.*;
import arc.graphics.gl.*;
import arc.math.geom.*;
import arc.util.*;
import orbital.content.*;
import orbital.type.*;
import orbital.world.*;

/** Landscape around a launch pad, shaped and coloured like the world it belongs to. */
final class VoyageGround{
    /** Radius of the landscape; its border dissolves into the sky. */
    static final float reach = 300f;

    final Color low, mid, high, horizon = new Color(), zenith = new Color();
    /** Whether there is a sky with clouds, or just stars. */
    final boolean air;
    final Planet world;

    private final WorldBiome biome;
    private final float sea;
    private final Mesh mesh;
    /** The floors that the sectors of this world are made of: ground, heights, depths. */
    private final Texture[] floors = new Texture[3];
    private static Shader shader;

    VoyageGround(Planet world){
        this.world = world;
        WorldStyle style = world instanceof ExpeditionWorld body ? body.style : null;
        VoyageTerrain terrain = new VoyageTerrain(world);
        biome = terrain.biome;
        low = style == null ? biome.dark : style.low;
        mid = style == null ? biome.mid : style.mid;
        high = style == null ? biome.light : style.high;
        air = terrain.air;
        sea = terrain.sea;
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
        mesh = VoyageGeometry.mesh(terrain.seed, biome, air, terrain::buildVertices);
    }

    static void prepareShader(){
        if(shader == null) shader = new Shader(Core.files.internal("shaders/ground3d.vert"), Core.files.internal("shaders/ground3d.frag"));
    }

    /** @param flame light of the engines; its strength goes in {@code power} */
    void render(Camera3D cam, Vec3 light, Vec3 flame, float power){
        prepareShader();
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
