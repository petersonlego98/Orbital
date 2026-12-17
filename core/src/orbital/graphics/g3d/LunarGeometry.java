package orbital.graphics.g3d;

import arc.graphics.*;
import arc.math.*;
import arc.math.geom.*;

/** Latitude rings share their seam vertices and meet at a single vertex at each pole. */
final class LunarGeometry{
    static final int stride = 7;
    final float[] vertices;
    final short[] indices;
    private final Vec3 a = new Vec3(), b = new Vec3();
    private int cursor;

    interface Surface{
        void sample(float x, float y, float z, float radius, float[] data, int offset);
    }

    LunarGeometry(Surface surface, float radius, int rows){
        int columns = rows * 2, south = 1 + (rows - 1) * columns;
        vertices = new float[(south + 1) * stride];
        indices = new short[6 * columns * (rows - 1)];
        surface.sample(0, 1, 0, radius, vertices, 0);
        surface.sample(0, -1, 0, radius, vertices, south * stride);
        for(int row = 1; row < rows; row++){
            float lat = Mathf.pi * row / rows;
            float horizontal = Mathf.sin(lat);
            for(int col = 0; col < columns; col++){
                float lon = 2f * Mathf.pi * col / columns;
                int index = 1 + (row - 1) * columns + col;
                surface.sample(horizontal * Mathf.cos(lon), Mathf.cos(lat), horizontal * Mathf.sin(lon),
                    radius, vertices, index * stride);
            }
        }
        for(int row = 1; row < rows; row++){
            int first = 1 + (row - 1) * columns;
            for(int col = 0; col < columns; col++){
                int i = first + col, next = first + (col + 1) % columns;
                if(row == 1) face(0, next, i);
                if(row == rows - 1) face(i, next, south);
                else{
                    face(i, next, i + columns);
                    face(next, next + columns, i + columns);
                }
            }
        }
        for(int i = 0; i < vertices.length; i += stride){
            a.set(vertices[i+3], vertices[i+4], vertices[i+5]).nor();
            vertices[i+3] = a.x;
            vertices[i+4] = a.y;
            vertices[i+5] = a.z;
        }
    }

    private void face(int i, int j, int k){
        indices[cursor++] = (short)i;
        indices[cursor++] = (short)j;
        indices[cursor++] = (short)k;
        i *= stride;
        j *= stride;
        k *= stride;
        a.set(vertices[j] - vertices[i], vertices[j+1] - vertices[i+1], vertices[j+2] - vertices[i+2]);
        b.set(vertices[k] - vertices[i], vertices[k+1] - vertices[i+1], vertices[k+2] - vertices[i+2]);
        a.crs(b);
        accumulate(i);
        accumulate(j);
        accumulate(k);
    }

    private void accumulate(int i){
        vertices[i+3] += a.x;
        vertices[i+4] += a.y;
        vertices[i+5] += a.z;
    }

    Mesh upload(){
        Mesh result = new Mesh(true, vertices.length / stride, indices.length,
            VertexAttribute.position3, VertexAttribute.normal, VertexAttribute.color);
        result.setVertices(vertices);
        result.getIndicesBuffer().clear();
        result.getIndicesBuffer().put(indices).flip();
        return result;
    }
}
