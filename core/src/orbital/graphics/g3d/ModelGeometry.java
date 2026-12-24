package orbital.graphics.g3d;

import arc.Core;
import arc.math.geom.Vec3;
import arc.util.ArcRuntimeException;
import java.nio.ByteBuffer;

/** CPU-only model data. Parsing does not require an OpenGL context. */
final class ModelGeometry{
    static final int gridSize = 32;
    private static final int magic = 0x4F334431, floatsPerVertex = 9;
    final Vec3 extent = new Vec3();
    final float[] top = new float[gridSize * gridSize], vertices;
    final int count;

    ModelGeometry(String name, float scaleU, float scaleV){
        ByteBuffer data = ByteBuffer.wrap(Core.files.internal("models/" + name + ".o3d").readBytes());
        if(data.getInt() != magic) throw new ArcRuntimeException("Not an .o3d model: " + name);
        count = data.getInt();
        extent.set(data.getFloat(), data.getFloat(), data.getFloat());
        java.util.Arrays.fill(top, -extent.y);

        vertices = new float[count * floatsPerVertex];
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
    }

    static int cell(int gx, int gz){
        return Math.max(0, Math.min(gridSize - 1, gx)) + Math.max(0, Math.min(gridSize - 1, gz)) * gridSize;
    }

    private static int cell(float x, float z){
        return cell((int)((x + 0.5f) * gridSize), (int)((z + 0.5f) * gridSize));
    }
}
