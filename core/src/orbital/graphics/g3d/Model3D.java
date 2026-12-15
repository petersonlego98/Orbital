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
    private static final int magic = 0x4F334431, floatsPerVertex = 8, gridSize = 32;
    private static @Nullable Shader shader;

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
            data.get();
            vertices[o++] = u;
            vertices[o++] = v;
        }

        //flat-shaded geometry shares no vertices, so an index buffer would only add the 65k limit
        mesh = new Mesh(true, count, 0, VertexAttribute.position3, VertexAttribute.normal, VertexAttribute.texCoords);
        mesh.setVertices(vertices);

        if(textureName == null){
            Pixmap white = new Pixmap(1, 1);
            white.fill(Color.white);
            texture = new Texture(white);
            white.dispose();
        }else{
            texture = new Texture(Core.files.internal("models/" + textureName + ".png"), !pixelated);
            if(pixelated){
                texture.setFilter(TextureFilter.nearest, TextureFilter.nearest);
            }else{
                texture.setFilter(TextureFilter.mipMapLinearLinear, TextureFilter.linear);
            }
        }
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
        //longest side is 1, so the length of any axis of the transform is the model's size
        float[] val = transform.val;
        float size = Mathf.sqrt(val[Mat3D.M00] * val[Mat3D.M00] + val[Mat3D.M10] * val[Mat3D.M10] + val[Mat3D.M20] * val[Mat3D.M20]);
        if(!cam.frustum.containsSphere(val[Mat3D.M03], val[Mat3D.M13], val[Mat3D.M23], size * extent.len())) return;

        if(shader == null){
            shader = new Shader(Core.files.internal("shaders/model3d.vert"), Core.files.internal("shaders/model3d.frag"));
        }
        shader.bind();
        shader.setUniformMatrix4("u_proj", cam.combined.val);
        shader.setUniformMatrix4("u_trans", transform.val);
        shader.setUniformf("u_campos", cam.position);
        shader.setUniformf("u_lightdir", lightDir);
        shader.setUniformf("u_tint", tint.r, tint.g, tint.b);
        shader.setUniformf("u_flash", flash);
        shader.setUniformf("u_rim", rim.r * rim.a, rim.g * rim.a, rim.b * rim.a);
        shader.setUniformf("u_glow", glow);
        shader.setUniformf("u_alpha", tint.a);
        texture.bind(0);
        shader.setUniformi("u_texture", 0);
        mesh.render(shader, Gl.triangles);
    }

    @Override
    public void dispose(){
        mesh.dispose();
        texture.dispose();
    }
}
