package orbital.graphics.g3d;

import arc.graphics.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import orbital.content.*;
import orbital.graphics.*;

/** Rings of the giant worlds: one flat square whose shader draws the bands, the grains and the shadow of the planet. */
final class AtlasRings{
    private static final Mat3D transform = new Mat3D();
    private static final Vec3 light = new Vec3();
    private static Mesh plane;

    static float inner(WorldStyle style){
        return 1.22f + style.feature * 0.12f;
    }

    static float outer(WorldStyle style){
        return inner(style) + 0.42f + style.frequency * 0.34f;
    }

    static void draw(Mat3D projection, ExpeditionWorld body){
        if(plane == null){
            //corner, offset from the centre (read through the normal), colour
            float white = Color.whiteFloatBits;
            plane = new Mesh(true, 6, 0, VertexAttribute.position3, VertexAttribute.normal, VertexAttribute.color);
            float[] vertices = new float[6 * 7];
            int cursor = 0;
            for(float[] corner : new float[][]{{-1, -1}, {1, -1}, {1, 1}, {-1, -1}, {1, 1}, {-1, 1}}){
                vertices[cursor] = vertices[cursor + 3] = corner[0];
                vertices[cursor + 2] = vertices[cursor + 5] = corner[1];
                vertices[cursor + 6] = white;
                cursor += 7;
            }
            plane.setVertices(vertices);
        }
        WorldStyle style = body.style;
        float outer = outer(style), scale = body.radius * outer;
        transform.setToTranslation(body.position).rotate(Vec3.Z, style.tilt * Mathf.radDeg).scale(scale, scale, scale);
        Shader shader = Shaders.ring;
        shader.bind();
        shader.setUniformMatrix4("u_proj", projection.val);
        shader.setUniformMatrix4("u_trans", transform.val);
        shader.setUniformf("u_lightdir", light.set(body.solarSystem.position).sub(body.position).nor());
        shader.setUniformf("u_mid", style.mid.r, style.mid.g, style.mid.b);
        shader.setUniformf("u_high", style.high.r, style.high.g, style.high.b);
        shader.setUniformf("u_shape", body.radius, inner(style), outer, 0.18f + 0.5f * style.feature);
        shader.setUniformf("u_seed", WorldMesh.seed(body));
        shader.setUniformf("u_time", WorldMesh.seconds());
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        Gl.disable(Gl.cullFace);
        Gl.depthMask(false);
        plane.render(shader, Gl.triangles);
        Gl.depthMask(true);
        Gl.enable(Gl.cullFace);
    }
}
