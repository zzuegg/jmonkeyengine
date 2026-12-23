/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.texture;

import com.jme3.anim.crowd.JointBounds;
import com.jme3.bounding.BoundingVolume;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.util.TempVars;
import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * Calculates which mipmap level the GPU will use at most for a geometry.
 */
final class TextureDetail {

    /**
     * Enough triangles to find areas with stretched textures.
     */
    private static final int MAX_SAMPLES = 512;
    /**
     * The part of the surface that may be a bit less sharp, such as single stretched
     * triangles.
     */
    private static final float IGNORED_AREA = 0.02f;
    private static final VertexBuffer.Type[] TEX_COORDS = {VertexBuffer.Type.TexCoord, VertexBuffer.Type.TexCoord2,
        VertexBuffer.Type.TexCoord3, VertexBuffer.Type.TexCoord4, VertexBuffer.Type.TexCoord5,
        VertexBuffer.Type.TexCoord6, VertexBuffer.Type.TexCoord7, VertexBuffer.Type.TexCoord8};

    private TextureDetail() {
    }

    /**
     * Calculates how large the texture is on the mesh.
     *
     * @return the length in texture coordinates of one unit, where the texture is
     * stretched the most, or 0 if it isn't known
     */
    static float getTexCoordsPerUnit(Mesh mesh) {
        VertexBuffer positions = mesh.getBuffer(VertexBuffer.Type.Position);
        int numTriangles = mesh.getTriangleCount();
        if (!isUsable(positions, 3) || numTriangles == 0) {
            return 0f;
        }
        switch (mesh.getMode()) {
            case Triangles:
            case TriangleStrip:
            case TriangleFan:
                break;
            default:
                return 0f;
        }
        float result = Float.POSITIVE_INFINITY;
        for (VertexBuffer.Type type : TEX_COORDS) {
            VertexBuffer texCoords = mesh.getBuffer(type);
            if (texCoords == null) {
                continue;
            }
            if (!isUsable(texCoords, 2)) {
                return 0f;
            }
            result = Math.min(result, getTexCoordsPerUnit(mesh.getIndicesAsList(), numTriangles,
                    (FloatBuffer) positions.getData(), (FloatBuffer) texCoords.getData(),
                    texCoords.getNumComponents()));
        }
        return result == Float.POSITIVE_INFINITY ? 0f : result;
    }

    private static boolean isUsable(VertexBuffer buffer, int minComponents) {
        return buffer != null && buffer.getData() instanceof FloatBuffer && buffer.getNumComponents() >= minComponents
                && buffer.getStride() == 0;
    }

    private static float getTexCoordsPerUnit(IndexBuffer indices, int numTriangles, FloatBuffer positions,
            FloatBuffer texCoords, int components) {
        int samples = Math.min(MAX_SAMPLES, Math.min(numTriangles, indices.size() / 3));
        // Pairs of density and area, sorted by density
        long[] sorted = new long[samples];
        int count = 0;
        float totalArea = 0f;
        for (int i = 0; i < samples; i++) {
            int triangle = 3 * (int) ((long) i * numTriangles / samples);
            int a = indices.get(triangle);
            int b = indices.get(triangle + 1);
            int c = indices.get(triangle + 2);
            float x1 = positions.get(3 * b) - positions.get(3 * a);
            float y1 = positions.get(3 * b + 1) - positions.get(3 * a + 1);
            float z1 = positions.get(3 * b + 2) - positions.get(3 * a + 2);
            float x2 = positions.get(3 * c) - positions.get(3 * a);
            float y2 = positions.get(3 * c + 1) - positions.get(3 * a + 1);
            float z2 = positions.get(3 * c + 2) - positions.get(3 * a + 2);
            float x = y1 * z2 - z1 * y2;
            float y = z1 * x2 - x1 * z2;
            float z = x1 * y2 - y1 * x2;
            float area = FastMath.sqrt(x * x + y * y + z * z);
            float u1 = texCoords.get(components * b) - texCoords.get(components * a);
            float v1 = texCoords.get(components * b + 1) - texCoords.get(components * a + 1);
            float u2 = texCoords.get(components * c) - texCoords.get(components * a);
            float v2 = texCoords.get(components * c + 1) - texCoords.get(components * a + 1);
            float textureArea = Math.abs(u1 * v2 - v1 * u2);
            // Triangles with a single color don't need any detail.
            if (area > 0f && textureArea > 0f) {
                float density = FastMath.sqrt(textureArea / area);
                sorted[count++] = (long) Float.floatToIntBits(density) << 32 | Float.floatToIntBits(area);
                totalArea += area;
            }
        }
        Arrays.sort(sorted, 0, count);
        float ignored = totalArea * IGNORED_AREA;
        for (int i = 0; i < count; i++) {
            ignored -= Float.intBitsToFloat((int) sorted[i]);
            if (ignored <= 0f) {
                return Float.intBitsToFloat((int) (sorted[i] >>> 32));
            }
        }
        return Float.POSITIVE_INFINITY;
    }

    /**
     * Calculates how much a material enlarges the texture coordinates of one of its
     * textures.
     *
     * @param name the name of the parameter with the texture
     * @return the factor, or 1 if the material doesn't transform the texture
     */
    static float getScale(Material material, String name) {
        if (!Boolean.TRUE.equals(material.getParamValue("UseTextureTransforms"))) {
            return 1f;
        }
        Object value = material.getParamValue(name + "Transform");
        if (!(value instanceof Matrix3f)) {
            return 1f;
        }
        Matrix3f matrix = (Matrix3f) value;
        return FastMath.sqrt(Math.abs(matrix.get(0, 0) * matrix.get(1, 1) - matrix.get(0, 1) * matrix.get(1, 0)));
    }

    private static float getMaxScale(Geometry geometry) {
        if (geometry instanceof InstancedGeometry) {
            // The instances have their own transforms, which replace the one of the geometry.
            return ((InstancedGeometry) geometry).getMaxInstanceScale();
        }
        float result = 1f;
        if (!geometry.isIgnoreTransform()) {
            Vector3f scale = geometry.getWorldScale();
            result = Math.max(Math.abs(scale.x), Math.max(Math.abs(scale.y), Math.abs(scale.z)));
        }
        // Joints can scale too, for example if a mesh uses other units than its armature.
        for (MatParamOverride override : geometry.getWorldMatParamOverrides()) {
            if (override.isEnabled() && override.getValue() instanceof Matrix4f[]
                    && override.getName().equals("BoneMatrices")) {
                result *= JointBounds.getMaxScale((Matrix4f[]) override.getValue());
            }
        }
        return result;
    }

    /**
     * Calculates how large the geometry is on the screen.
     *
     * @return the largest number of pixels that one unit of the mesh can cover
     */
    static float getPixelsPerUnit(Geometry geometry, Camera camera) {
        float maxScale = getMaxScale(geometry);
        float pixels = camera.getHeight() * maxScale / Math.abs(camera.getFrustumTop() - camera.getFrustumBottom());
        if (camera.isParallelProjection()) {
            return pixels;
        }
        float near = camera.getFrustumNear();
        BoundingVolume bound = geometry.getWorldBound();
        if (bound == null) {
            return pixels;
        }
        Vector3f position = camera.getLocation();
        float distance = Math.max(0f, bound.distanceToEdge(position));
        // What matters is the distance along the view direction, which is smaller at the
        // corners of the screen.
        float right = camera.getFrustumRight();
        float top = camera.getFrustumTop();
        float depth = distance * near / FastMath.sqrt(near * near + right * right + top * top);
        TempVars vars = TempVars.get();
        try {
            Vector3f center = bound.getCenter(vars.vect1);
            Vector3f direction = camera.getDirection(vars.vect2);
            float radius = center.distance(position) - distance;
            depth = Math.max(depth, center.subtractLocal(position).dot(direction) - radius);
        } finally {
            vars.release();
        }
        return pixels * near / Math.max(near, depth);
    }

    /**
     * Calculates the largest level that is used.
     *
     * @param texCoordsPerUnit from {@link #getTexCoordsPerUnit(com.jme3.scene.Mesh)}
     * @param pixelsPerUnit from {@link #getPixelsPerUnit}
     */
    static int getLevel(Image image, float texCoordsPerUnit, float pixelsPerUnit) {
        float texelsPerPixel = Math.min(image.getWidth(), image.getHeight()) * texCoordsPerUnit / pixelsPerUnit;
        // The first test is also false for NaN
        return texelsPerPixel > 1f ? (int) Math.min(31f, FastMath.log(texelsPerPixel, 2f)) : 0;
    }
}
