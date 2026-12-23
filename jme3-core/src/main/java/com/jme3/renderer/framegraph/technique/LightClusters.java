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
package com.jme3.renderer.framegraph.technique;

import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.texture.Image;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Divides the view into boxes and finds the lights that reach each of them, so that a
 * pixel only computes the lights of its own box. The lists go to shaders in textures,
 * which works on all hardware that can render floating point colors.
 */
final class LightClusters {

    static final int COLUMNS = 16;
    static final int ROWS = 9;
    static final int SLICES = 24;
    private static final int LIGHTS_PER_ROW = 256;
    private static final int INDICES_PER_ROW = 2048;
    /** Fills a texture of 2048x2048, which all hardware supports. */
    private static final int MAX_PAIRS = INDICES_PER_ROW * 2048;
    /** Lights that reach more clusters than this are not worth listing in each. */
    private static final int MAX_CLUSTERS_PER_LIGHT = COLUMNS * ROWS * SLICES / 2;
    /** How many updates a texture stays larger than needed. */
    private static final int SHRINK_DELAY = 600;
    /** The first slice reaches at least this far, as a part of the far distance. */
    private static final float FIRST_SLICE = 1f / 2000f;

    private final DataTexture lightTexture = new DataTexture(Format.RGBA32F, 4, LIGHTS_PER_ROW * 3);
    private final DataTexture clusterTexture = new DataTexture(Format.RG32F, 2, COLUMNS * ROWS);
    private final DataTexture indexTexture = new DataTexture(Format.R32F, 1, INDICES_PER_ROW);

    private final List<Light> local = new ArrayList<>();
    private final int[] counts = new int[COLUMNS * ROWS * SLICES];
    private final int[] starts = new int[COLUMNS * ROWS * SLICES];
    /** Pairs of a cluster and a light. */
    private int[] pairs = new int[1024];
    private int pairCount;
    private int globalCount;
    private int lightCount;

    private final Vector3f center = new Vector3f();
    private final Vector3f viewCenter = new Vector3f();
    private final Matrix4f clipToView = new Matrix4f();
    private final Matrix4f viewToWorld = new Matrix4f();
    private final Vector2f depthScale = new Vector2f();
    private boolean linear;

    /** A texture that shaders read as an array of numbers. */
    private static final class DataTexture {
        final int channels;
        final int width;
        final Format format;
        final Texture2D texture;
        float[] data;
        private int oversized;

        DataTexture(Format format, int channels, int width) {
            this.format = format;
            this.channels = channels;
            this.width = width;
            data = new float[width * channels];
            texture = new Texture2D(createImage(1));
            texture.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
            texture.setMagFilter(Texture.MagFilter.Nearest);
            texture.setWrap(Texture.WrapMode.EdgeClamp);
        }

        private Image createImage(int height) {
            return new Image(format, width, height,
                    BufferUtils.createByteBuffer(width * height * channels * 4), null, ColorSpace.Linear);
        }

        void reserve(int values) {
            if (values > data.length) {
                int rows = (values + width * channels - 1) / (width * channels);
                // Doubling keeps the number of new textures low when lights are added one by one.
                data = Arrays.copyOf(data, FastMath.nearestPowerOfTwo(rows) * width * channels);
            }
        }

        void upload(int values) {
            Image image = texture.getImage();
            oversized = data.length > width * channels && values < data.length / 8 ? oversized + 1 : 0;
            if (oversized > SHRINK_DELAY) {
                data = Arrays.copyOf(data, data.length / 4);
                oversized = 0;
            }
            int height = data.length / (width * channels);
            if (image.getHeight() != height) {
                image.dispose();
                image = createImage(height);
                texture.setImage(image);
            }
            ByteBuffer bytes = image.getData(0);
            bytes.clear();
            bytes.asFloatBuffer().put(data, 0, values);
            image.setUpdateNeeded();
        }
    }

    /**
     * Assigns lights to clusters and fills the textures.
     *
     * @param camera the camera that the scene was rendered with (not null)
     * @param lights the lights. Ambient lights and light probes are ignored. (not null)
     * @param shadowLights the lights of the shadow mask, or null
     */
    void update(Camera camera, List<Light> lights, Light[] shadowLights) {
        camera.getProjectionMatrix().invert(clipToView);
        camera.getViewMatrix().invert(viewToWorld);
        updateSlices(camera);
        local.clear();
        lightCount = 0;
        pairCount = 0;
        Arrays.fill(counts, 0);
        for (int i = 0; i < lights.size(); i++) {
            Light light = lights.get(i);
            if (getRange(light) > 0f) {
                int size = visitClusters(camera, getBounds(light), false);
                if (size > MAX_CLUSTERS_PER_LIGHT) {
                    addLight(light, shadowLights);
                } else if (size > 0) {
                    local.add(light);
                }
            } else if (light instanceof DirectionalLight || light instanceof PointLight
                    || light instanceof SpotLight) {
                addLight(light, shadowLights);
            }
        }
        globalCount = lightCount;
        for (int i = 0; i < local.size(); i++) {
            Light light = local.get(i);
            float radius = getBounds(light);
            visitClusters(camera, radius, true);
            addLight(light, shadowLights);
        }

        int start = 0;
        clusterTexture.reserve(counts.length * 2);
        indexTexture.reserve(pairCount);
        for (int i = 0; i < counts.length; i++) {
            starts[i] = start;
            clusterTexture.data[i * 2] = start;
            clusterTexture.data[i * 2 + 1] = counts[i];
            start += counts[i];
        }
        for (int i = 0; i < pairCount; i++) {
            indexTexture.data[starts[pairs[i * 2]]++] = pairs[i * 2 + 1];
        }
        lightTexture.upload(lightCount * 12);
        clusterTexture.upload(counts.length * 2);
        indexTexture.upload(pairCount);
    }

    /**
     * Sets the material parameters of the last update.
     */
    void apply(Material material) {
        material.setTexture("LightTexture", lightTexture.texture);
        material.setTexture("ClusterTexture", clusterTexture.texture);
        material.setTexture("LightIndexTexture", indexTexture.texture);
        material.setInt("GlobalLightCount", globalCount);
        material.setVector3("ClusterCount", new Vector3f(COLUMNS, ROWS, SLICES));
        material.setVector2("ClusterDepth", depthScale);
        material.setBoolean("LinearClusters", linear);
        material.setMatrix4("ClipToView", clipToView);
        material.setParam("ViewToWorld", viewToWorld.toRotationMatrix());
    }

    void dispose() {
        lightTexture.texture.getImage().dispose();
        clusterTexture.texture.getImage().dispose();
        indexTexture.texture.getImage().dispose();
    }

    int getGlobalCount() {
        return globalCount;
    }

    int getLightCount() {
        return lightCount;
    }

    /**
     * Returns the contents of the light texture, with 12 numbers for each light.
     */
    float[] getLightData() {
        return lightTexture.data;
    }

    /**
     * Returns the lights of a cluster, as positions in the light texture.
     */
    int[] getLights(int column, int row, int slice) {
        int cluster = column + COLUMNS * (row + ROWS * slice);
        int[] result = new int[counts[cluster]];
        for (int i = 0; i < result.length; i++) {
            result[i] = (int) indexTexture.data[(int) clusterTexture.data[cluster * 2] + i];
        }
        return result;
    }

    /**
     * Returns the slice of a distance from the camera, the same way as the shader.
     */
    int getSlice(float distance) {
        double d = linear ? distance : Math.log(Math.max(distance, 1e-6)) / Math.log(2);
        return Math.max(0, Math.min(SLICES - 1, (int) Math.max(0, d * depthScale.x + depthScale.y)));
    }

    private void updateSlices(Camera camera) {
        float near = camera.getFrustumNear();
        float far = camera.getFrustumFar();
        linear = camera.isParallelProjection();
        if (linear) {
            float scale = SLICES / (far - near);
            depthScale.set(scale, -near * scale);
        } else {
            // Growing slices are about as deep as they are wide.
            double first = Math.log(Math.max(near, far * FIRST_SLICE)) / Math.log(2);
            double scale = (SLICES - 1) / (Math.log(far) / Math.log(2) - first);
            depthScale.set((float) scale, (float) (1 - first * scale));
        }
    }

    /** Returns the distance at which a slice begins. */
    private float getSliceStart(int slice) {
        float d = (slice - depthScale.y) / depthScale.x;
        return linear ? d : slice == 0 ? 0f : (float) Math.pow(2, d);
    }

    private static float getRange(Light light) {
        if (light instanceof PointLight) {
            return ((PointLight) light).getRadius();
        }
        return light instanceof SpotLight ? ((SpotLight) light).getSpotRange() : 0f;
    }

    /**
     * Sets the center to that of a sphere around the volume a light reaches, and returns
     * its radius.
     */
    private float getBounds(Light light) {
        float range = getRange(light);
        if (light instanceof PointLight) {
            center.set(((PointLight) light).getPosition());
            return range;
        }
        SpotLight spot = (SpotLight) light;
        float angle = spot.getSpotOuterAngle();
        center.set(spot.getPosition());
        if (angle >= FastMath.HALF_PI) {
            return range;
        }
        // The direction does not have to be normalized.
        float length = spot.getDirection().length();
        float cos = FastMath.cos(angle);
        if (angle > FastMath.QUARTER_PI) {
            center.scaleAdd(cos * range / length, spot.getDirection(), center);
            return FastMath.sin(angle) * range;
        }
        float radius = range / (2f * cos);
        center.scaleAdd(radius / length, spot.getDirection(), center);
        return radius;
    }

    /**
     * Finds the clusters that a sphere around the center touches.
     *
     * @param add true to add the next light to them
     * @return the number of clusters
     */
    private int visitClusters(Camera camera, float radius, boolean add) {
        camera.getViewMatrix().mult(center, viewCenter);
        float distance = -viewCenter.z;
        if (distance + radius < camera.getFrustumNear() || distance - radius > camera.getFrustumFar()) {
            return 0;
        }
        Matrix4f projection = camera.getProjectionMatrix();
        int firstSlice = getSlice(distance - radius);
        int lastSlice = getSlice(distance + radius);
        int visited = 0;
        for (int slice = firstSlice; slice <= lastSlice; slice++) {
            float start = Math.max(getSliceStart(slice), distance - radius);
            float end = Math.min(slice == SLICES - 1 ? Float.MAX_VALUE : getSliceStart(slice + 1),
                    distance + radius);
            // The radius of the sphere where it is widest in this slice.
            float offset = distance < start ? start - distance : distance > end ? distance - end : 0f;
            float r = FastMath.sqrt(Math.max(0f, radius * radius - offset * offset));
            int firstColumn = 0;
            int lastColumn = COLUMNS - 1;
            int firstRow = 0;
            int lastRow = ROWS - 1;
            if (linear || start > camera.getFrustumNear() * 0.5f) {
                float left = Math.min(clipX(projection, viewCenter.x - r, start), clipX(projection, viewCenter.x - r, end));
                float right = Math.max(clipX(projection, viewCenter.x + r, start), clipX(projection, viewCenter.x + r, end));
                float bottom = Math.min(clipY(projection, viewCenter.y - r, start), clipY(projection, viewCenter.y - r, end));
                float top = Math.max(clipY(projection, viewCenter.y + r, start), clipY(projection, viewCenter.y + r, end));
                if (left > 1f || right < -1f || bottom > 1f || top < -1f) {
                    continue;
                }
                firstColumn = toCell(left, COLUMNS);
                lastColumn = toCell(right, COLUMNS);
                firstRow = toCell(bottom, ROWS);
                lastRow = toCell(top, ROWS);
            }
            visited += (lastRow - firstRow + 1) * (lastColumn - firstColumn + 1);
            for (int row = firstRow; add && row <= lastRow; row++) {
                for (int column = firstColumn; column <= lastColumn; column++) {
                    addPair(column + COLUMNS * (row + ROWS * slice), lightCount);
                }
            }
        }
        return visited;
    }

    private static float clipX(Matrix4f p, float x, float distance) {
        return (p.m00 * x - p.m02 * distance + p.m03) / (p.m33 - p.m32 * distance);
    }

    private static float clipY(Matrix4f p, float y, float distance) {
        return (p.m11 * y - p.m12 * distance + p.m13) / (p.m33 - p.m32 * distance);
    }

    private static int toCell(float clip, int cells) {
        float cell = (clip * 0.5f + 0.5f) * cells;
        return (int) FastMath.clamp(cell, 0f, cells - 1f);
    }

    private void addPair(int cluster, int light) {
        if (pairCount == MAX_PAIRS) {
            return;
        }
        if (pairCount * 2 == pairs.length) {
            pairs = Arrays.copyOf(pairs, pairs.length * 2);
        }
        pairs[pairCount * 2] = cluster;
        pairs[pairCount * 2 + 1] = light;
        pairCount++;
        counts[cluster]++;
    }

    /** Writes a light in the layout of SinglePassAndImageBasedLightingLogic. */
    private void addLight(Light light, Light[] shadowLights) {
        lightTexture.reserve((lightCount + 1) * 12);
        float[] data = lightTexture.data;
        int i = lightCount * 12;
        lightCount++;
        ColorRGBA color = light.getColor();
        data[i] = color.r;
        data[i + 1] = color.g;
        data[i + 2] = color.b;
        data[i + 3] = light.getType().getId() + 10 * getShadowChannel(light, shadowLights);
        Vector3f position;
        float w;
        Vector3f direction = Vector3f.ZERO;
        float angles = 0f;
        if (light instanceof DirectionalLight) {
            position = ((DirectionalLight) light).getDirection();
            w = -1f;
        } else if (light instanceof PointLight) {
            position = ((PointLight) light).getPosition();
            w = ((PointLight) light).getInvRadius();
        } else {
            SpotLight spot = (SpotLight) light;
            position = spot.getPosition();
            w = spot.getInvSpotRange();
            direction = spot.getDirection();
            angles = spot.getPackedAngleCos();
        }
        data[i + 4] = position.x;
        data[i + 5] = position.y;
        data[i + 6] = position.z;
        data[i + 7] = w;
        data[i + 8] = direction.x;
        data[i + 9] = direction.y;
        data[i + 10] = direction.z;
        data[i + 11] = angles;
    }

    /** Returns the channel of the shadow mask, starting with 1, or 0 for none. */
    private static int getShadowChannel(Light light, Light[] shadowLights) {
        if (shadowLights != null) {
            for (int i = 0; i < Math.min(4, shadowLights.length); i++) {
                if (shadowLights[i] == light) {
                    return i + 1;
                }
            }
        }
        return 0;
    }
}
