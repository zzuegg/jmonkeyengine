package monkeykart.view;

import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.util.BufferUtils;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.nio.FloatBuffer;
import java.util.Arrays;

/** Collects vertices and triangles for a mesh. */
final class MeshData {

    private float[] positions = new float[3 * 256];
    private float[] normals = new float[3 * 256];
    private float[] coordinates = new float[2 * 256];
    private float[] colors = new float[4 * 256];
    private int[] indices = new int[3 * 512];
    private int vertexCount;
    private int indexCount;
    private boolean colored;

    /** Adds a vertex. @return its index */
    int vertex(Vector3f position, Vector3f normal, float u, float v) {
        if (3 * vertexCount == positions.length) {
            positions = Arrays.copyOf(positions, positions.length * 2);
            normals = Arrays.copyOf(normals, normals.length * 2);
            coordinates = Arrays.copyOf(coordinates, coordinates.length * 2);
            colors = Arrays.copyOf(colors, colors.length * 2);
        }
        int i = vertexCount++;
        positions[3 * i] = position.x;
        positions[3 * i + 1] = position.y;
        positions[3 * i + 2] = position.z;
        normals[3 * i] = normal.x;
        normals[3 * i + 1] = normal.y;
        normals[3 * i + 2] = normal.z;
        coordinates[2 * i] = u;
        coordinates[2 * i + 1] = v;
        Arrays.fill(colors, 4 * i, 4 * i + 4, 1f);
        return i;
    }

    /** Sets the colour of the newest vertex. */
    void color(float r, float g, float b, float a) {
        int i = 4 * (vertexCount - 1);
        colors[i] = r;
        colors[i + 1] = g;
        colors[i + 2] = b;
        colors[i + 3] = a;
        colored = true;
    }

    void triangle(int a, int b, int c) {
        if (indexCount + 3 > indices.length) {
            indices = Arrays.copyOf(indices, indices.length * 2);
        }
        indices[indexCount++] = a;
        indices[indexCount++] = b;
        indices[indexCount++] = c;
    }

    /** Adds two triangles for corners given counter-clockwise. */
    void quad(int a, int b, int c, int d) {
        triangle(a, b, c);
        triangle(a, c, d);
    }

    boolean isEmpty() {
        return indexCount == 0;
    }

    Mesh build(boolean tangents) {
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, floats(positions, 3));
        mesh.setBuffer(Type.Normal, 3, floats(normals, 3));
        mesh.setBuffer(Type.TexCoord, 2, floats(coordinates, 2));
        if (colored) {
            mesh.setBuffer(Type.Color, 4, floats(colors, 4));
        }
        IndexBuffer buffer = IndexBuffer.createIndexBuffer(vertexCount, indexCount);
        for (int i = 0; i < indexCount; i++) {
            buffer.put(i, indices[i]);
        }
        mesh.setBuffer(Type.Index, 3, buffer.getFormat(), buffer.getBuffer());
        mesh.updateCounts();
        mesh.updateBound();
        if (tangents) {
            MikktspaceTangentGenerator.generate(mesh);
        }
        mesh.setStatic();
        return mesh;
    }

    private FloatBuffer floats(float[] values, int components) {
        FloatBuffer buffer = BufferUtils.createFloatBuffer(components * vertexCount);
        buffer.put(values, 0, components * vertexCount);
        buffer.flip();
        return buffer;
    }

    /** Adds a tube around a straight line, with open ends. */
    void tube(Vector3f from, Vector3f to, float radius, int sides, float repeat) {
        Vector3f along = to.subtract(from);
        float length = along.length();
        along.divideLocal(length);
        Vector3f side = along.cross(Math.abs(along.y) > 0.9f ? Vector3f.UNIT_X : Vector3f.UNIT_Y)
                .normalizeLocal();
        Vector3f other = along.cross(side);
        Vector2f uv = new Vector2f();
        int first = vertexCount;
        for (int end = 0; end < 2; end++) {
            Vector3f middle = end == 0 ? from : to;
            for (int s = 0; s <= sides; s++) {
                float a = s * 2f * (float) Math.PI / sides;
                Vector3f normal = side.mult((float) Math.cos(a))
                        .addLocal(other.mult((float) Math.sin(a)));
                uv.set(s / (float) sides, end * length * repeat);
                vertex(normal.mult(radius).addLocal(middle), normal, uv.x, uv.y);
            }
        }
        for (int s = 0; s < sides; s++) {
            int a = first + s;
            int b = a + sides + 1;
            quad(a, a + 1, b + 1, b);
        }
    }
}
