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
package com.jme3.ui;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingVolume;
import com.jme3.collision.Collidable;
import com.jme3.collision.CollisionResults;
import com.jme3.collision.UnsupportedCollisionException;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Format;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.scene.VertexBuffer;
import com.jme3.shader.VarType;
import com.jme3.texture.Texture;
import com.jme3.ui.style.Paint;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Turns the pictures of all elements that lie in one plane into as few meshes
 * as possible. A new mesh starts only where a different picture or font atlas
 * is needed, so most panels are one draw call.
 */
final class PlaneBatch {

    /** Must fit the size of m_Clips in Ui.vert, which holds three vectors for each. */
    private static final int MAX_CLIPS = 32;
    private static final int MAX_QUADS = 16383;
    private static final int[] VEC4_SOURCES = {DrawList.RADII, DrawList.UV, DrawList.EXTRA, DrawList.GRADIENT};
    private static final Type[] VEC4_TYPES = {Type.TexCoord3, Type.TexCoord4, Type.TexCoord5, Type.TexCoord6};
    private static final Type[] COLOR_TYPES = {Type.Color, Type.TexCoord7, Type.TexCoord8};
    private static final Clip NO_CLIP = new Clip(null, null, new float[4], null);

    /**
     * An area outside of which nothing is drawn.
     */
    static final class Clip {
        /** From the plane, with y up, to the center of the area, with y down. */
        private final Vector4f matrix;
        private final Vector4f place;
        private final Vector4f radii;
        private final Affine toPlane;
        private final float halfWidth;
        private final float halfHeight;
        private final float centerX;
        private final float centerY;

        /**
         * Creates a clip area.
         *
         * @param toPlane from the coordinates of an element to the plane
         * @param box the area: left, top, right, bottom
         * @param radii the radii of its corners
         * @param outer an area that this one is cut by, or null
         */
        Clip(Affine toPlane, float[] box, float[] radii, Clip outer) {
            this.toPlane = toPlane;
            if (toPlane == null) {
                this.halfWidth = 1e9f;
                this.halfHeight = 1e9f;
                centerX = 0;
                centerY = 0;
                matrix = new Vector4f(0, 0, 0, 0);
                place = new Vector4f(0, 0, 1e9f, 1e9f);
                this.radii = new Vector4f(0, 0, 0, 0);
                return;
            }
            float left = box[0];
            float top = box[1];
            float right = box[2];
            float bottom = box[3];
            float[] r = radii;
            if (outer != null && outer.toPlane != null && outer.toPlane.isAlignedWith(toPlane)) {
                // Both areas are upright to each other, so what is left is again a box.
                Affine inverse = toPlane.invert();
                float[] a = new float[2];
                float[] b = new float[2];
                Affine map = inverse.multiply(outer.toPlane);
                map.apply(outer.left(), outer.top(), a);
                map.apply(outer.left() + 2 * outer.halfWidth, outer.top() + 2 * outer.halfHeight, b);
                boolean cut = Math.min(a[0], b[0]) > left || Math.max(a[0], b[0]) < right
                        || Math.min(a[1], b[1]) > top || Math.max(a[1], b[1]) < bottom;
                left = Math.max(left, Math.min(a[0], b[0]));
                right = Math.min(right, Math.max(a[0], b[0]));
                top = Math.max(top, Math.min(a[1], b[1]));
                bottom = Math.min(bottom, Math.max(a[1], b[1]));
                if (cut) {
                    r = new float[4];
                }
            }
            this.halfWidth = Math.max(0, (right - left) * 0.5f);
            this.halfHeight = Math.max(0, (bottom - top) * 0.5f);
            this.centerX = (left + right) * 0.5f;
            this.centerY = (top + bottom) * 0.5f;
            Affine in = toPlane.invert();
            matrix = new Vector4f(in.a, -in.b, in.c, -in.d);
            place = new Vector4f(in.x - centerX, in.y - centerY, this.halfWidth, this.halfHeight);
            this.radii = new Vector4f(r[0], r[1], r[2], r[3]);
        }

        private float left() {
            return centerX - halfWidth;
        }

        private float top() {
            return centerY - halfHeight;
        }

        /** Tells whether nothing can be seen through this area. */
        boolean isEmpty() {
            return halfWidth <= 0 || halfHeight <= 0;
        }

        /** Tells whether a point of the plane, with y down, is inside. */
        boolean contains(float x, float y) {
            float px = matrix.x * x - matrix.y * y + place.x;
            float py = matrix.z * x - matrix.w * y + place.y;
            return Math.abs(px) <= halfWidth && Math.abs(py) <= halfHeight;
        }
    }

    /**
     * The geometry of one mesh. It is picked by its elements, not by triangles.
     */
    static final class UiGeometry extends Geometry {
        private final UiElement plane;

        UiGeometry(String name, UiElement plane, Mesh mesh, Material material) {
            super(name, mesh, material);
            this.plane = plane;
        }

        /** Returns the topmost element of this plane that a ray hits, or null. */
        UiElement pickElement(Ray ray) {
            UiRoot.Hit hit = UiRoot.pickPlane(plane, ray);
            return hit == null ? null : hit.getElement();
        }

        @Override
        public int collideWith(Collidable other, CollisionResults results) throws UnsupportedCollisionException {
            if (!(other instanceof Ray)) {
                return 0;
            }
            UiRoot root = plane.getRoot();
            // Only the first geometry answers, for everything in the plane.
            return root == null || plane.getBatch().first() != this ? 0
                    : root.collidePlane(plane, (Ray) other, this, results);
        }

        @Override
        protected void updateWorldBound() {
            super.updateWorldBound();
            UiRoot root = plane.getRoot();
            if (root != null && root != plane && worldBound != null) {
                // A tilted element must not be sorted behind the panel it belongs to.
                Geometry main = root.getBatch().first();
                BoundingVolume bound = main == null ? null : main.getWorldBound();
                if (bound != null) {
                    worldBound = worldBound.clone(null).mergeLocal(bound);
                }
            }
        }
    }

    private static final class Part {
        private Texture atlas;
        private Texture image;
        private int firstQuad;
        private int quadCount;
        private final List<Clip> clips = new ArrayList<>();
        private UiGeometry geometry;
    }

    private final UiElement plane;
    private final List<Part> parts = new ArrayList<>();
    private int partCount;
    private Part part;

    private int quads;
    private float[] positions = new float[0];
    private float[] shape = new float[0];
    private float[] sizes = new float[0];
    private final float[][] vectors = new float[VEC4_SOURCES.length][0];
    private final int[][] colors = new int[COLOR_TYPES.length][0];
    private float minX;
    private float minY;
    private float maxX;
    private float maxY;
    private boolean touched;

    PlaneBatch(UiElement plane) {
        this.plane = plane;
    }

    UiGeometry first() {
        return partCount == 0 ? null : parts.get(0).geometry;
    }

    int getPartCount() {
        return partCount;
    }

    int getQuadCount() {
        return quads;
    }

    void begin() {
        quads = 0;
        partCount = 0;
        part = null;
        touched = false;
        minX = Float.POSITIVE_INFINITY;
        minY = Float.POSITIVE_INFINITY;
        maxX = Float.NEGATIVE_INFINITY;
        maxY = Float.NEGATIVE_INFINITY;
    }

    /**
     * Adds an area that shows nothing but reacts to the pointer.
     *
     * @param t from the coordinates of the element to the plane
     * @param width the width of the area
     * @param height the height of the area
     */
    void touch(Affine t, float width, float height) {
        touched = true;
        for (int corner = 0; corner < 4; corner++) {
            float px = corner % 2 * width;
            float py = corner / 2 * height;
            float x = t.a * px + t.b * py + t.x;
            float y = t.c * px + t.d * py + t.y;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }
    }

    private void startPart() {
        if (partCount == parts.size()) {
            parts.add(new Part());
        }
        part = parts.get(partCount++);
        part.atlas = null;
        part.image = null;
        part.firstQuad = quads;
        part.quadCount = 0;
        part.clips.clear();
        part.clips.add(NO_CLIP);
    }

    private void reserve(int count) {
        if (count * 12 <= positions.length) {
            return;
        }
        int capacity = Math.max(64, Integer.highestOneBit(count - 1) * 2);
        positions = Arrays.copyOf(positions, capacity * 12);
        shape = Arrays.copyOf(shape, capacity * 16);
        sizes = Arrays.copyOf(sizes, capacity * 16);
        for (int i = 0; i < vectors.length; i++) {
            vectors[i] = Arrays.copyOf(vectors[i], capacity * 16);
        }
        for (int i = 0; i < colors.length; i++) {
            colors[i] = Arrays.copyOf(colors[i], capacity * 4);
        }
    }

    /**
     * Adds the picture of an element.
     *
     * @param list the picture
     * @param t from the coordinates of the element to the plane
     * @param opacity a factor for alpha
     * @param clip the area that is visible, or null for everything
     */
    void append(DrawList list, Affine t, float opacity, Clip clip) {
        if (opacity <= 0 || clip != null && clip.isEmpty()) {
            return;
        }
        Clip visible = clip == null ? NO_CLIP : clip;
        float[] d = list.data();
        int[] c = list.colors();
        reserve(quads + list.size());
        int alpha = Math.round(opacity * 256);
        for (int q = 0; q < list.size(); q++) {
            int o = q * DrawList.STRIDE;
            int kind = (int) d[o + DrawList.KIND];
            int clipIndex = select(kind, list.texture(q), visible);

            float hx = d[o + DrawList.HALF];
            float hy = d[o + DrawList.HALF + 1];
            // How the corner moves when the shape grows by one unit on every side.
            float ax = 0;
            float ay = 0;
            float bx = 0;
            float by = 0;
            boolean plain = kind == DrawList.KIND_PLAIN;
            if (!plain && kind != DrawList.KIND_PLAIN_IMAGE && kind != DrawList.KIND_GLYPH) {
                float ux = (d[o + 2] - d[o]) / (2 * hx);
                float uy = (d[o + 3] - d[o + 1]) / (2 * hx);
                float vx = (d[o + 6] - d[o]) / (2 * hy);
                float vy = (d[o + 7] - d[o + 1]) / (2 * hy);
                ax = t.a * ux + t.b * uy;
                ay = t.c * ux + t.d * uy;
                bx = t.a * vx + t.b * vy;
                by = t.c * vx + t.d * vy;
            }
            for (int corner = 0; corner < 4; corner++) {
                float px = d[o + corner * 2];
                float py = d[o + corner * 2 + 1];
                float x = t.a * px + t.b * py + t.x;
                float y = t.c * px + t.d * py + t.y;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                int v = quads * 4 + corner;
                positions[v * 3] = x;
                positions[v * 3 + 1] = -y;
                positions[v * 3 + 2] = 0;
                float sx = corner == 0 || corner == 3 ? -1 : 1;
                float sy = corner < 2 ? -1 : 1;
                shape[v * 4] = plain ? px : sx * hx;
                shape[v * 4 + 1] = plain ? py : sy * hy;
                shape[v * 4 + 2] = ax * sx + bx * sy;
                shape[v * 4 + 3] = -(ay * sx + by * sy);
                sizes[v * 4] = hx;
                sizes[v * 4 + 1] = hy;
                sizes[v * 4 + 2] = kind + 16 * clipIndex;
                sizes[v * 4 + 3] = d[o + DrawList.SOFT];
                for (int i = 0; i < VEC4_SOURCES.length; i++) {
                    System.arraycopy(d, o + VEC4_SOURCES[i], vectors[i], v * 4, 4);
                }
                for (int i = 0; i < COLOR_TYPES.length; i++) {
                    int color = c[q * DrawList.COLORS + i];
                    if (alpha != 256) {
                        color = color & 0xffffff | (color >>> 24) * alpha >> 8 << 24;
                    }
                    colors[i][v] = color;
                }
            }
            quads++;
            part.quadCount++;
        }
    }

    /** Makes sure that the current part can draw a quad, and returns the index of the clip area. */
    private int select(int kind, Texture texture, Clip clip) {
        boolean glyph = kind == DrawList.KIND_GLYPH;
        Texture bound = part == null ? null : glyph ? part.atlas : part.image;
        int index = part == null ? -1 : part.clips.lastIndexOf(clip);
        if (part == null || texture != null && bound != null && bound != texture
                || part.quadCount >= MAX_QUADS || index < 0 && part.clips.size() >= MAX_CLIPS) {
            startPart();
            index = part.clips.indexOf(clip);
        }
        if (texture != null) {
            if (glyph) {
                part.atlas = texture;
            } else {
                part.image = texture;
            }
        }
        if (index < 0) {
            index = part.clips.size();
            part.clips.add(clip);
        }
        return index;
    }

    /**
     * Writes the collected quads into meshes below the plane.
     *
     * @param assets loads the material definition
     * @param linearOutput true if the frame buffer expects linear colors
     */
    void end(AssetManager assets, boolean linearOutput) {
        if (partCount == 0 && touched) {
            // Something has to be there for the pointer to hit. No pixel is as small as this.
            Painter nothing = new Painter();
            nothing.rect(minX, minY, 1e-3f, 1e-3f, Paint.color(ColorRGBA.BlackNoAlpha));
            append(nothing.getList(), Affine.IDENTITY, 1, null);
        }
        int last = -1;
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            if (i >= partCount) {
                if (p.geometry != null && p.geometry.getParent() != null) {
                    p.geometry.removeFromParent();
                }
                continue;
            }
            if (p.geometry == null) {
                Material material = new Material(assets, "Common/MatDefs/Ui/Ui.j3md");
                p.geometry = new UiGeometry(plane.getName() + " batch " + i, plane, new Mesh(), material);
            }
            // First, so that spatials in the panel are drawn over it. Later parts go over earlier ones,
            // wherever the application has moved those among the children.
            int index = p.geometry.getParent() == null ? -1 : plane.getChildIndex(p.geometry);
            if (index <= last) {
                p.geometry.removeFromParent();
                last = i == 0 ? 0 : plane.getChildIndex(parts.get(i - 1).geometry) + 1;
                plane.attachChildAt(p.geometry, last);
            } else {
                last = index;
            }
            fillMaterial(p, linearOutput);
            fillMesh(p);
        }
    }

    private static void fillMaterial(Part p, boolean linearOutput) {
        Material m = p.geometry.getMaterial();
        setTexture(m, "Atlas", p.atlas);
        setTexture(m, "Image", p.image);
        if (linearOutput) {
            m.setBoolean("LinearOutput", true);
        } else if (m.getParam("LinearOutput") != null) {
            m.clearParam("LinearOutput");
        }
        Vector4f[] clips = new Vector4f[p.clips.size() * 3];
        for (int i = 0; i < p.clips.size(); i++) {
            Clip clip = p.clips.get(i);
            clips[i * 3] = clip.matrix;
            clips[i * 3 + 1] = clip.place;
            clips[i * 3 + 2] = clip.radii;
        }
        m.setParam("Clips", VarType.Vector4Array, clips);
    }

    private static void setTexture(Material m, String name, Texture texture) {
        if (texture != null) {
            m.setTexture(name, texture);
        } else if (m.getParam(name) != null) {
            m.clearParam(name);
        }
    }

    private void fillMesh(Part p) {
        Mesh mesh = p.geometry.getMesh();
        int first = p.firstQuad * 4;
        int count = p.quadCount * 4;
        floats(mesh, Type.Position, 3, positions, first, count);
        floats(mesh, Type.TexCoord, 4, shape, first, count);
        floats(mesh, Type.TexCoord2, 4, sizes, first, count);
        for (int i = 0; i < vectors.length; i++) {
            floats(mesh, VEC4_TYPES[i], 4, vectors[i], first, count);
        }
        for (int i = 0; i < colors.length; i++) {
            bytes(mesh, COLOR_TYPES[i], colors[i], first, count);
        }
        indexes(mesh, p.quadCount);
        mesh.updateCounts();
        // The same bound for every part keeps them in order when they are sorted by distance.
        BoundingBox bound = new BoundingBox(new Vector3f(minX, -maxY, 0), new Vector3f(maxX, -minY, 0));
        p.geometry.setModelBound(bound);
    }

    private static void floats(Mesh mesh, Type type, int components, float[] source, int first, int count) {
        VertexBuffer vb = mesh.getBuffer(type);
        int length = count * components;
        FloatBuffer data = vb == null ? null : (FloatBuffer) vb.getData();
        if (data == null || data.capacity() < length) {
            data = BufferUtils.createFloatBuffer(length + length / 2);
        }
        data.clear();
        data.put(source, first * components, length).flip();
        update(mesh, vb, type, components, Format.Float, data);
    }

    private static void bytes(Mesh mesh, Type type, int[] source, int first, int count) {
        VertexBuffer vb = mesh.getBuffer(type);
        int length = count * 4;
        ByteBuffer data = vb == null ? null : (ByteBuffer) vb.getData();
        if (data == null || data.capacity() < length) {
            data = BufferUtils.createByteBuffer(length + length / 2);
        }
        data.clear();
        // Bytes one by one, so that the order does not depend on the machine.
        for (int i = first; i < first + count; i++) {
            int c = source[i];
            data.put((byte) c).put((byte) (c >> 8)).put((byte) (c >> 16)).put((byte) (c >> 24));
        }
        data.flip();
        update(mesh, vb, type, 4, Format.UnsignedByte, data);
    }

    private static void indexes(Mesh mesh, int quadCount) {
        VertexBuffer vb = mesh.getBuffer(Type.Index);
        int length = quadCount * 6;
        ShortBuffer data = vb == null ? null : (ShortBuffer) vb.getData();
        if (data != null && data.limit() == length) {
            return;
        }
        if (data == null || data.capacity() < length) {
            data = BufferUtils.createShortBuffer(length + length / 2);
        }
        data.clear();
        for (int q = 0; q < quadCount; q++) {
            int v = q * 4;
            data.put((short) v).put((short) (v + 3)).put((short) (v + 2));
            data.put((short) v).put((short) (v + 2)).put((short) (v + 1));
        }
        data.flip();
        update(mesh, vb, Type.Index, 3, Format.UnsignedShort, data);
    }

    private static void update(Mesh mesh, VertexBuffer vb, Type type, int components, Format format,
            java.nio.Buffer data) {
        if (vb == null) {
            VertexBuffer created = new VertexBuffer(type);
            created.setupData(Usage.Stream, components, format, data);
            created.setNormalized(format == Format.UnsignedByte);
            mesh.setBuffer(created);
        } else {
            vb.updateData(data);
        }
    }
}
