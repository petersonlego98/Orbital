package orbital.graphics.g3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.Texture.*;
import arc.graphics.g3d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;

import java.nio.*;

/**
 * Textured triangle mesh baked by {@code tools/modelos_para_jogo.py} into {@code assets/models}.
 * Models are centred, their longest side is 1, +Y is up and ships face -Z.
 */
public class Model3D implements Disposable{
    private static final int magic = 0x4F334431, floatsPerVertex = 9, gridSize = 32;
    private static @Nullable Shader shader, shadowShader;
    private static @Nullable Texture rockDetail, metalDetail;

    /** What surrounds the models. The star map uses the defaults; the battle swaps in its own and restores it. */
    public static class Scene{
        public final Color sun = new Color(0.98f, 0.9f, 0.78f);
        /** Shadow map and the matrix it was drawn with; null leaves everything in the open. */
        public @Nullable Texture shadowMap;
        public final Mat3D shadowProj = new Mat3D();
        /** Up to four point lights: x, y, z, 1 / radius^2, and r, g, b, unused. */
        public final float[] lights = new float[16], lightColors = new float[16];
        /** How much far objects fade into the nebula, 0 to 1. */
        public float haze;
        /** Whether surfaces get procedural relief. */
        public boolean detail = true;
    }

    private static final Scene defaultScene = new Scene();
    /** Replace with null to return to the defaults. */
    public static @Nullable Scene scene;

    /** Surface look; the models come with at most a colour texture. */
    public enum Surface{
        rock(1.15f, 2.2f, 10f, 0.10f), ice(0.8f, 1.7f, 48f, 0.75f), metal(0.8f, 3.2f, 34f, 0.5f),
        relic(0.75f, 2.4f, 60f, 0.7f), hull(0.22f, 3.5f, 26f, 0.28f);

        final float detail, scale, gloss, shine;

        Surface(float detail, float scale, float gloss, float shine){
            this.detail = detail;
            this.scale = scale;
            this.gloss = gloss;
            this.shine = shine;
        }
    }

    public Surface surface = Surface.hull;

    /** Direction of the light for every model, pointing at the star. */
    public static final Vec3 lightDir = new Vec3(0.55f, 0.5f, -0.67f).nor();

    /** Half of the model's size on each axis. */
    public final Vec3 extent = new Vec3();

    private final Mesh mesh;
    private final Texture texture;
    /** Highest point of the surface on a coarse XZ grid; used to seat turrets on the hull. */
    private final float[] top = new float[gridSize * gridSize];

    public Model3D(String name, @Nullable String textureName, boolean pixelated){
        ByteBuffer data = ByteBuffer.wrap(Core.files.internal("models/" + name + ".o3d").readBytes());
        if(data.getInt() != magic) throw new ArcRuntimeException("Not an .o3d model: " + name);
        int count = data.getInt();
        extent.set(data.getFloat(), data.getFloat(), data.getFloat());
        java.util.Arrays.fill(top, -extent.y);

        Pixmap pixels = null;
        float scaleU = 1f, scaleV = 1f;
        if(textureName != null && pixelated){
            //mipmaps need power-of-two sides on GLES 2: pad the sprite and shrink the coordinates
            Pixmap source = new Pixmap(Core.files.internal("models/" + textureName + ".png"));
            pixels = new Pixmap(Mathf.nextPowerOfTwo(source.width), Mathf.nextPowerOfTwo(source.height));
            pixels.draw(source, 0, 0);
            scaleU = source.width / (float)pixels.width;
            scaleV = source.height / (float)pixels.height;
            source.dispose();
        }

        float[] vertices = new float[count * floatsPerVertex];
        for(int i = 0, o = 0; i < count; i++){
            float x = data.getShort() / 32767f * extent.x, y = data.getShort() / 32767f * extent.y, z = data.getShort() / 32767f * extent.z;
            int cell = cell(x, z);
            top[cell] = Math.max(top[cell], y);
            vertices[o++] = x;
            vertices[o++] = y;
            vertices[o++] = z;
            float u = (data.getShort() & 0xffff) / 65535f, v = (data.getShort() & 0xffff) / 65535f;
            vertices[o++] = data.get() / 127f;
            vertices[o++] = data.get() / 127f;
            vertices[o++] = data.get() / 127f;
            float light = data.get() / 127f;
            vertices[o++] = u * scaleU;
            vertices[o++] = v * scaleV;
            vertices[o++] = light;
        }

        //flat-shaded geometry shares no vertices, so an index buffer would only add the 65k limit
        mesh = new Mesh(true, count, 0, VertexAttribute.position3, VertexAttribute.normal, VertexAttribute.texCoords, new VertexAttribute(1, "a_ao"));
        mesh.setVertices(vertices);

        if(textureName == null){
            Pixmap white = new Pixmap(1, 1);
            white.fill(Color.white);
            texture = new Texture(white);
            white.dispose();
        }else{
            texture = pixels != null ? new Texture(pixels, true) : new Texture(Core.files.internal("models/" + textureName + ".png"), true);
            if(pixels != null) pixels.dispose();
            //hard pixels up close, smooth from afar
            texture.setFilter(TextureFilter.mipMapLinearLinear, pixelated ? TextureFilter.nearest : TextureFilter.linear);
        }
    }

    /** Tileable relief: slope in red and green, height in blue. */
    public static Texture rockDetail(){
        if(rockDetail == null) rockDetail = detail("rock");
        return rockDetail;
    }

    static void prepareSurface(){
        if(shader == null) shader = new Shader(Core.files.internal("shaders/model3d.vert"), Core.files.internal("shaders/model3d.frag"));
        if(metalDetail == null) metalDetail = detail("metal");
    }

    static boolean detailReady(boolean rock){
        return (rock ? rockDetail : metalDetail) != null;
    }

    static void uploadDetail(boolean rock, Pixmap pixels){
        if(detailReady(rock)) return;
        Texture texture = configureDetail(new Texture(pixels, true));
        if(rock) rockDetail = texture;
        else metalDetail = texture;
    }

    private static Texture detail(String name){
        return configureDetail(new Texture(Core.files.internal("models/detail-" + name + ".png"), true));
    }

    private static Texture configureDetail(Texture result){
        result.setFilter(TextureFilter.mipMapLinearLinear, TextureFilter.linear);
        result.setWrap(TextureWrap.repeat);
        return result;
    }

    private static int cell(int gx, int gz){
        return Math.max(0, Math.min(gridSize - 1, gx)) + Math.max(0, Math.min(gridSize - 1, gz)) * gridSize;
    }

    private static int cell(float x, float z){
        return cell((int)((x + 0.5f) * gridSize), (int)((z + 0.5f) * gridSize));
    }

    /** @return the surface height around a point of the model, in model units. */
    public float topAt(float x, float z){
        int gx = (int)((x + 0.5f) * gridSize), gz = (int)((z + 0.5f) * gridSize);
        float result = -extent.y;
        for(int dx = -1; dx <= 1; dx++){
            for(int dz = -1; dz <= 1; dz++){
                result = Math.max(result, top[cell(gx + dx, gz + dz)]);
            }
        }
        return result;
    }

    /**
     * @param tint multiplies the texture; alpha only shows while blending is enabled
     * @param flash blends the whole model towards white, 0 to 1
     * @param rim colour of the edge light; alpha is the strength
     * @param glow how strongly saturated texels (lamps, energy lines) shine by themselves
     */
    public void render(Camera3D cam, Mat3D transform, Color tint, float flash, Color rim, float glow){
        render(cam, transform, tint, flash, rim, glow, 0f);
    }

    /** @param dissolve how much of the surface has burnt away, 0 to 1 */
    public void render(Camera3D cam, Mat3D transform, Color tint, float flash, Color rim, float glow, float dissolve){
        if(!inView(cam, transform)) return;

        prepareSurface();
        Scene scene = Model3D.scene == null ? defaultScene : Model3D.scene;

        shader.bind();
        shader.setUniformMatrix4("u_proj", cam.combined.val);
        shader.setUniformMatrix4("u_trans", transform.val);
        shader.setUniformMatrix4("u_rot", transform.val);
        shader.setUniformMatrix4("u_shadowproj", scene.shadowProj.val);
        shader.setUniformf("u_campos", cam.position);
        shader.setUniformf("u_lightdir", lightDir);
        shader.setUniformf("u_sun", scene.sun.r, scene.sun.g, scene.sun.b);
        shader.setUniform4fv("u_lights", scene.lights, 0, scene.lights.length);
        shader.setUniform4fv("u_lightcolors", scene.lightColors, 0, scene.lightColors.length);
        shader.setUniformf("u_tint", tint.r, tint.g, tint.b);
        shader.setUniformf("u_alpha", tint.a);
        shader.setUniformf("u_flash", flash);
        shader.setUniformf("u_rim", rim.r * rim.a, rim.g * rim.a, rim.b * rim.a);
        shader.setUniformf("u_glow", glow);
        shader.setUniformf("u_surface", scene.detail ? surface.detail : 0f, surface.scale, surface.gloss, surface.shine);
        shader.setUniformf("u_shadow", scene.shadowMap != null ? 1f : 0f);
        shader.setUniformf("u_haze", scene.haze);
        shader.setUniformf("u_dissolve", dissolve);

        //unit 0 last, so the rest of the game finds it active
        (scene.shadowMap != null ? scene.shadowMap : rockDetail()).bind(2);
        (surface == Surface.rock || surface == Surface.ice ? rockDetail() : metalDetail).bind(1);
        texture.bind(0);
        shader.setUniformi("u_shadowmap", 2);
        shader.setUniformi("u_detailmap", 1);
        shader.setUniformi("u_texture", 0);
        mesh.render(shader, Gl.triangles);
    }

    /** Draws only the depth, as seen from the light. */
    public void renderShadow(Mat3D proj, Mat3D transform){
        if(shadowShader == null){
            shadowShader = new Shader(Core.files.internal("shaders/shadow3d.vert"), Core.files.internal("shaders/shadow3d.frag"));
        }
        shadowShader.bind();
        shadowShader.setUniformMatrix4("u_proj", proj.val);
        shadowShader.setUniformMatrix4("u_trans", transform.val);
        mesh.render(shadowShader, Gl.triangles);
    }

    /** Draws with a shader the caller has bound and set up, except for the two matrices. */
    public void render(Shader custom, Camera3D cam, Mat3D transform){
        custom.setUniformMatrix4("u_proj", cam.combined.val);
        custom.setUniformMatrix4("u_trans", transform.val);
        mesh.render(custom, Gl.triangles);
    }

    private boolean inView(Camera3D cam, Mat3D transform){
        //longest side is 1, so the length of any axis of the transform is the model's size
        float[] val = transform.val;
        float size = Mathf.sqrt(val[Mat3D.M00] * val[Mat3D.M00] + val[Mat3D.M10] * val[Mat3D.M10] + val[Mat3D.M20] * val[Mat3D.M20]);
        return cam.frustum.containsSphere(val[Mat3D.M03], val[Mat3D.M13], val[Mat3D.M23], size * extent.len());
    }

    @Override
    public void dispose(){
        mesh.dispose();
        texture.dispose();
    }
}
