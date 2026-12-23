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

import com.jme3.asset.AssetManager;
import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.light.OrientedBoxProbeArea;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.LampShadowMaps;
import com.jme3.renderer.framegraph.ReflectionProbes;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Divides the view into boxes and finds the lights that reach each of them, so that a
 * pixel only computes the lights of its own box. The lists go to shaders in textures,
 * which works on all hardware that can render floating point colors. Shaders read them
 * with {@code Common/ShaderLib/ClusteredLights.glsllib} and {@code Lights.slang}.
 * <p>
 * For fullscreen passes that light a G-buffer. Objects that are drawn with their own
 * materials use {@link ClusteredLights} instead.
 */
public final class LightClusters {

    static final int COLUMNS = 16;
    static final int ROWS = 9;
    static final int SLICES = 24;
    private static final int AREA_TYPE = Light.Type.Area.getId();
    private static final int LIGHTS_PER_ROW = 256;
    private static final int INDICES_PER_ROW = 2048;
    /** The index texture starts with the first index and the number of lights of each cluster. */
    private static final int GRID_SIZE = COLUMNS * ROWS * SLICES * 2;
    /** Fills a texture of 2048x2048, which all hardware supports. */
    private static final int MAX_PAIRS = INDICES_PER_ROW * 2048 - GRID_SIZE;
    /** Lights that reach more clusters than this are not worth listing in each. */
    private static final int MAX_CLUSTERS_PER_LIGHT = COLUMNS * ROWS * SLICES / 2;
    /** The first slice reaches at least this far, as a part of the far distance. */
    private static final float FIRST_SLICE = 1f / 2000f;

    final DataTexture lightTexture = createLightTexture();
    final DataTexture indexTexture = new DataTexture(Format.R32F, 1, INDICES_PER_ROW);

    private final List<Light> local = new ArrayList<>();
    /** The lights in the order of the texture. */
    private final List<Light> written = new ArrayList<>();
    /** Where the finer parts of shadow maps are described. */
    private final List<Integer> tileRecords = new ArrayList<>();
    private final int[] counts = new int[COLUMNS * ROWS * SLICES];
    private final int[] starts = new int[COLUMNS * ROWS * SLICES];
    /** Pairs of a cluster and a light. */
    private int[] pairs = new int[1024];
    private int pairCount;
    private int globalCount;
    private boolean hasAreas;
    private final Vector3f direction = new Vector3f();
    private int lightCount;

    private final Vector3f center = new Vector3f();
    private final Vector3f viewCenter = new Vector3f();
    private final Matrix4f viewToWorld = new Matrix4f();
    /** From the space of the camera to columns and rows times w, the distance, and w. */
    final Matrix4f viewToCluster = new Matrix4f();
    /** The scale and offset of slices, the number of global lights, and 1 for linear slices. */
    final Vector4f info = new Vector4f();
    /** For LocalReflections.glsllib, which describes it. */
    final Vector4f probeInfo = new Vector4f();
    private final Vector2f depthScale = new Vector2f();
    private boolean linear;
    /** The columns do not depend on x alone, for example because the picture is rotated. */
    private boolean rotated;
    /** The smallest and largest x of each column in each slice, relative to the camera. */
    private final float[] columnBounds = new float[COLUMNS * SLICES * 2];
    private final float[] rowBounds = new float[ROWS * SLICES * 2];
    /** The smallest and largest distance of each slice. */
    private final float[] sliceBounds = new float[SLICES * 2];

    /** The spotlight whose clusters are searched, or null. */
    private SpotLight cone;
    private final Vector3f conePosition = new Vector3f();
    private final Vector3f coneDirection = new Vector3f();
    private float coneSin;
    private float coneCos;
    private final int[] probeCounts = new int[COLUMNS * ROWS * SLICES];
    /** The light probe whose clusters are searched, or null. */
    private LightProbe probe;
    private float probeMargin;
    private final Matrix4f viewToProbe = new Matrix4f();
    private final Vector3f clusterCenter = new Vector3f();

    /** What shaders need for area lights, or null if they don't use them. */
    private final Texture areaLightTable;

    LightClusters() {
        areaLightTable = null;
    }

    /**
     * Creates clusters for the materials that {@link #apply(Material)} is called for.
     *
     * @param assetManager to load the table that area lights need (not null)
     */
    public LightClusters(AssetManager assetManager) {
        areaLightTable = ClusteredLights.loadAreaLightTable(assetManager);
    }

    /**
     * Assigns lights to clusters and fills the textures.
     *
     * @param camera the camera that the scene was rendered with (not null)
     * @param lights the lights. Ambient lights and light probes are ignored. (not null)
     * @param shadowLights the lights of the shadow mask, or null
     * @param lampShadows the shadow maps of point and spot lights, or null
     */
    public void update(Camera camera, List<Light> lights, Light[] shadowLights, LampShadowMaps lampShadows) {
        update(camera, lights, shadowLights, lampShadows, null);
    }

    /** Creates a texture for lights and light probes, in the layout of the shaders. */
    static DataTexture createLightTexture() {
        return new DataTexture(Format.RGBA32F, 4, LIGHTS_PER_ROW * 3);
    }

    /**
     * Assigns lights and light probes to clusters and fills the textures.
     *
     * @param probes the light probes, or null
     */
    void update(Camera camera, List<Light> lights, Light[] shadowLights, LampShadowMaps lampShadows,
            ReflectionProbes probes) {
        camera.getViewMatrix().invert(viewToWorld);
        updateSlices(camera);
        Matrix4f p = camera.getProjectionMatrix();
        rotated = p.m01 != 0f || p.m10 != 0f || p.m30 != 0f || p.m31 != 0f;
        updateBounds(camera);
        local.clear();
        written.clear();
        lightCount = 0;
        pairCount = 0;
        Arrays.fill(counts, 0);
        int pairsNeeded = 0;
        for (int i = 0; i < lights.size(); i++) {
            Light light = lights.get(i);
            if (getRange(light) > 0f) {
                int size = visitClusters(camera, getBounds(camera, light), 0, null);
                if (size > MAX_CLUSTERS_PER_LIGHT || size > MAX_PAIRS - pairsNeeded) {
                    addLight(light, shadowLights);
                } else if (size > 0) {
                    pairsNeeded += size;
                    local.add(light);
                }
            } else if (light instanceof DirectionalLight || light instanceof PointLight
                    || light instanceof SpotLight || light instanceof AreaLight) {
                addLight(light, shadowLights);
            }
        }
        globalCount = lightCount;
        for (int i = 0; i < local.size(); i++) {
            Light light = local.get(i);
            float radius = getBounds(camera, light);
            visitClusters(camera, radius, lightCount, counts);
            addLight(light, shadowLights);
        }

        int start = GRID_SIZE;
        indexTexture.reserve(GRID_SIZE + pairCount);
        for (int i = 0; i < counts.length; i++) {
            starts[i] = start;
            indexTexture.data[i * 2] = start;
            indexTexture.data[i * 2 + 1] = counts[i];
            start += counts[i];
        }
        for (int i = 0; i < pairCount; i++) {
            indexTexture.data[starts[pairs[i * 2]]++] = pairs[i * 2 + 1];
        }
        int shadowCount = lampShadows == null ? 0 : addShadows(lampShadows);
        int areaCount = addAreas(lightCount + shadowCount);
        hasAreas = areaCount > 0;
        int records = lightCount + shadowCount + areaCount;
        int indices = GRID_SIZE + pairCount;
        if (probes == null) {
            probeInfo.set(0f, -1f, 0f, 0f);
        } else {
            probeInfo.set(records, probes.getProbes().size() - 1, probes.getBlendDistance(), indices);
            indices = addProbes(camera, probes, records, indices);
            records += probes.getProbes().size() * ReflectionProbes.RECORD_LENGTH / 12;
        }
        lightTexture.upload(records * 12);
        indexTexture.upload(indices);

        float x = 0.5f * COLUMNS;
        float y = 0.5f * ROWS;
        viewToCluster.set(
                x * (p.m00 + p.m30), x * (p.m01 + p.m31), x * (p.m02 + p.m32), x * (p.m03 + p.m33),
                y * (p.m10 + p.m30), y * (p.m11 + p.m31), y * (p.m12 + p.m32), y * (p.m13 + p.m33),
                0f, 0f, -1f, 0f,
                p.m30, p.m31, p.m32, p.m33);
        info.set(depthScale.x, depthScale.y, globalCount, linear ? 1f : 0f);
    }

    /**
     * Returns the lights in the order in which shaders count them. It can be different in
     * each frame.
     *
     * @return the pre-existing list, unmodifiable
     */
    public List<Light> getLightOrder() {
        return Collections.unmodifiableList(written);
    }

    /**
     * Sets the parameters of the last update: ClusterLights, ClusterIndices, ClusterMatrix,
     * ClusterInfo, and ViewToWorld, which is a Matrix3. AreaLightTable is only set if there are
     * area lights.
     *
     * @param material the material whose shader reads the lights (not null)
     */
    public void apply(Material material) {
        material.setTexture("ClusterLights", lightTexture.texture);
        material.setTexture("ClusterIndices", indexTexture.texture);
        material.setMatrix4("ClusterMatrix", viewToCluster);
        material.setVector4("ClusterInfo", info);
        material.setParam("ViewToWorld", viewToWorld.toRotationMatrix());
        if (hasAreas && areaLightTable != null) {
            material.setTexture(ClusteredLights.AREA_TABLE_PARAM, areaLightTable);
        } else if (material.getParam(ClusteredLights.AREA_TABLE_PARAM) != null) {
            material.clearParam(ClusteredLights.AREA_TABLE_PARAM);
        }
        if (material.getMaterialDef().getMaterialParam("LocalReflectionInfo") != null) {
            material.setVector4("LocalReflectionInfo", probeInfo);
        }
    }

    /**
     * Frees the textures.
     */
    public void dispose() {
        written.clear();
        lightTexture.dispose();
        indexTexture.dispose();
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
            result[i] = (int) indexTexture.data[(int) indexTexture.data[cluster * 2] + i];
        }
        return result;
    }

    /**
     * Returns the light probes of a cluster, as positions in their list. The last probe is
     * in no cluster, because it is used everywhere.
     */
    int[] getProbes(int column, int row, int slice) {
        int cluster = column + COLUMNS * (row + ROWS * slice);
        int[] result = new int[probeCounts[cluster]];
        for (int i = 0; i < result.length; i++) {
            result[i] = (int) indexTexture.data[(int) indexTexture.data[(int) probeInfo.w + cluster * 2] + i];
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
        if (light instanceof AreaLight) {
            return ((AreaLight) light).getRange();
        }
        return light instanceof SpotLight ? ((SpotLight) light).getSpotRange() : 0f;
    }

    /**
     * Sets the center to that of a sphere around the volume a light reaches, and returns
     * its radius.
     */
    private float getBounds(Camera camera, Light light) {
        float range = getRange(light);
        cone = null;
        if (light instanceof PointLight) {
            center.set(((PointLight) light).getPosition());
            return range;
        }
        if (light instanceof AreaLight) {
            center.set(((AreaLight) light).getPosition());
            return range;
        }
        SpotLight spot = (SpotLight) light;
        center.set(spot.getPosition());
        // The light changes the angle if it is close to the inner one, so this reads it like
        // the shader.
        float cos = spot.getPackedAngleCos() - FastMath.floor(spot.getPackedAngleCos());
        if (spot.getSpotOuterAngle() > 1.55f || cos < 0.01f) {
            return range;
        }
        float sin = FastMath.sqrt(1f - cos * cos);
        // The direction does not have to be normalized.
        float length = spot.getDirection().length();
        cone = spot;
        camera.getViewMatrix().mult(spot.getPosition(), conePosition);
        camera.getViewMatrix().multNormal(spot.getDirection(), coneDirection).normalizeLocal();
        coneSin = sin;
        coneCos = cos;
        if (cos < sin) {
            center.scaleAdd(cos * range / length, spot.getDirection(), center);
            return sin * range;
        }
        float radius = range / (2f * cos);
        center.scaleAdd(radius / length, spot.getDirection(), center);
        return radius;
    }

    /**
     * Finds the clusters that a sphere around the center touches.
     *
     * @param index the light or light probe to add to them
     * @param counts the number of entries of each cluster, or null to add nothing
     * @return the number of clusters
     */
    private int visitClusters(Camera camera, float radius, int index, int[] counts) {
        camera.getViewMatrix().mult(center, viewCenter);
        float distance = -viewCenter.z;
        if (distance + radius < camera.getFrustumNear() || distance - radius > camera.getFrustumFar()) {
            return 0;
        }
        if (rotated) {
            return MAX_CLUSTERS_PER_LIGHT + 1;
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
                float x0 = clipX(projection, viewCenter.x - r, start);
                float x1 = clipX(projection, viewCenter.x - r, end);
                float x2 = clipX(projection, viewCenter.x + r, start);
                float x3 = clipX(projection, viewCenter.x + r, end);
                float y0 = clipY(projection, viewCenter.y - r, start);
                float y1 = clipY(projection, viewCenter.y - r, end);
                float y2 = clipY(projection, viewCenter.y + r, start);
                float y3 = clipY(projection, viewCenter.y + r, end);
                // The picture can be mirrored.
                float left = Math.min(Math.min(x0, x1), Math.min(x2, x3));
                float right = Math.max(Math.max(x0, x1), Math.max(x2, x3));
                float bottom = Math.min(Math.min(y0, y1), Math.min(y2, y3));
                float top = Math.max(Math.max(y0, y1), Math.max(y2, y3));
                if (left > 1f || right < -1f || bottom > 1f || top < -1f) {
                    continue;
                }
                firstColumn = toCell(left, COLUMNS);
                lastColumn = toCell(right, COLUMNS);
                firstRow = toCell(bottom, ROWS);
                lastRow = toCell(top, ROWS);
            }
            // A little more, because of rounding.
            float range = r * r * 1.001f;
            for (int row = firstRow; row <= lastRow; row++) {
                float y = getGap(rowBounds, row + ROWS * slice, viewCenter.y);
                for (int column = firstColumn; column <= lastColumn; column++) {
                    float x = getGap(columnBounds, column + COLUMNS * slice, viewCenter.x);
                    if (x * x + y * y > range || cone != null && !coneTouches(column, row, slice)
                            || probe != null && !probeTouches(column, row, slice)) {
                        continue;
                    }
                    visited++;
                    if (counts != null) {
                        addPair(column + COLUMNS * (row + ROWS * slice), index, counts);
                    }
                }
            }
        }
        return visited;
    }

    /**
     * Writes the light probes behind the lights, and the lists of those that reach each
     * cluster behind the other lists.
     *
     * @param firstRecord where to write the probes, in the unit of a light
     * @param firstIndex where to write the lists
     * @return the end of the lists
     */
    private int addProbes(Camera camera, ReflectionProbes probes, int firstRecord, int firstIndex) {
        int length = ReflectionProbes.RECORD_LENGTH;
        List<LightProbe> list = probes.getProbes();
        lightTexture.reserve(firstRecord * 12 + list.size() * length);
        pairCount = 0;
        Arrays.fill(probeCounts, 0);
        cone = null;
        for (int i = 0; i < list.size(); i++) {
            System.arraycopy(probes.getRecords().get(i), 0, lightTexture.data, firstRecord * 12 + i * length, length);
            if (i < list.size() - 1) {
                // The last one is used everywhere.
                addProbeToClusters(camera, list.get(i), i, probes.getBlendDistance());
            }
        }
        int start = firstIndex + GRID_SIZE;
        indexTexture.reserve(start + pairCount);
        for (int i = 0; i < probeCounts.length; i++) {
            starts[i] = start;
            indexTexture.data[firstIndex + i * 2] = start;
            indexTexture.data[firstIndex + i * 2 + 1] = probeCounts[i];
            start += probeCounts[i];
        }
        for (int i = 0; i < pairCount; i++) {
            indexTexture.data[starts[pairs[i * 2]]++] = pairs[i * 2 + 1];
        }
        return start;
    }

    private void addProbeToClusters(Camera camera, LightProbe probe, int index, float margin) {
        center.set(probe.getPosition());
        float radius = LocalReflections.getReach(probe) + margin;
        if (probe.getArea() instanceof OrientedBoxProbeArea) {
            OrientedBoxProbeArea box = (OrientedBoxProbeArea) probe.getArea();
            viewToProbe.loadIdentity();
            viewToProbe.setRotationQuaternion(box.getRotation());
            viewToProbe.setTranslation(probe.getPosition());
            viewToProbe.invertLocal();
            viewToProbe.multLocal(viewToWorld);
            this.probe = probe;
            probeMargin = margin;
        }
        if (rotated) {
            for (int i = 0; i < probeCounts.length; i++) {
                addPair(i, index, probeCounts);
            }
        } else {
            visitClusters(camera, radius, index, probeCounts);
        }
        this.probe = null;
    }

    /** Tests the box of a light probe against a sphere around a cluster. */
    private boolean probeTouches(int column, int row, int slice) {
        int i = (column + COLUMNS * slice) * 2;
        int j = (row + ROWS * slice) * 2;
        float halfX = (columnBounds[i + 1] - columnBounds[i]) * 0.5f;
        float halfY = (rowBounds[j + 1] - rowBounds[j]) * 0.5f;
        float halfZ = (sliceBounds[slice * 2 + 1] - sliceBounds[slice * 2]) * 0.5f;
        clusterCenter.set(columnBounds[i] + halfX, rowBounds[j] + halfY, -sliceBounds[slice * 2] - halfZ);
        viewToProbe.mult(clusterCenter, clusterCenter);
        Vector3f extent = ((OrientedBoxProbeArea) probe.getArea()).getExtent();
        float x = Math.max(0f, FastMath.abs(clusterCenter.x) - extent.x);
        float y = Math.max(0f, FastMath.abs(clusterCenter.y) - extent.y);
        float z = Math.max(0f, FastMath.abs(clusterCenter.z) - extent.z);
        float reach = FastMath.sqrt(halfX * halfX + halfY * halfY + halfZ * halfZ) * 1.001f + probeMargin;
        return x * x + y * y + z * z <= reach * reach;
    }

    /** Finds the box around each cluster, relative to the camera. */
    private void updateBounds(Camera camera) {
        Matrix4f p = camera.getProjectionMatrix();
        for (int slice = 0; slice < SLICES; slice++) {
            float start = getSliceStart(slice);
            float end = slice == SLICES - 1 ? camera.getFrustumFar() : getSliceStart(slice + 1);
            sliceBounds[slice * 2] = start;
            sliceBounds[slice * 2 + 1] = end;
            for (int column = 0; column < COLUMNS; column++) {
                setBounds(columnBounds, column + COLUMNS * slice, column * 2f / COLUMNS - 1f,
                        (column + 1) * 2f / COLUMNS - 1f, start, end, p.m00, p.m02, p.m03, p);
            }
            for (int row = 0; row < ROWS; row++) {
                setBounds(rowBounds, row + ROWS * slice, row * 2f / ROWS - 1f,
                        (row + 1) * 2f / ROWS - 1f, start, end, p.m11, p.m12, p.m13, p);
            }
        }
    }

    /** Reverses {@link #clipX} or {@link #clipY} for the four corners of a cell. */
    private static void setBounds(float[] bounds, int index, float clip0, float clip1, float start, float end,
            float scale, float shear, float offset, Matrix4f p) {
        float w0 = p.m33 - p.m32 * start;
        float w1 = p.m33 - p.m32 * end;
        float a = (clip0 * w0 + shear * start - offset) / scale;
        float b = (clip1 * w0 + shear * start - offset) / scale;
        float c = (clip0 * w1 + shear * end - offset) / scale;
        float d = (clip1 * w1 + shear * end - offset) / scale;
        bounds[index * 2] = Math.min(Math.min(a, b), Math.min(c, d));
        bounds[index * 2 + 1] = Math.max(Math.max(a, b), Math.max(c, d));
    }

    /** Returns the distance of a value to a range, or 0 inside of it. */
    private static float getGap(float[] bounds, int index, float value) {
        return Math.max(0f, Math.max(bounds[index * 2] - value, value - bounds[index * 2 + 1]));
    }

    /** Tests the cone of a spotlight against a sphere around a cluster. */
    private boolean coneTouches(int column, int row, int slice) {
        int i = (column + COLUMNS * slice) * 2;
        int j = (row + ROWS * slice) * 2;
        float halfX = (columnBounds[i + 1] - columnBounds[i]) * 0.5f;
        float halfY = (rowBounds[j + 1] - rowBounds[j]) * 0.5f;
        float halfZ = (sliceBounds[slice * 2 + 1] - sliceBounds[slice * 2]) * 0.5f;
        float x = columnBounds[i] + halfX - conePosition.x;
        float y = rowBounds[j] + halfY - conePosition.y;
        float z = -sliceBounds[slice * 2] - halfZ - conePosition.z;
        float radius = FastMath.sqrt(halfX * halfX + halfY * halfY + halfZ * halfZ) * 1.001f;
        float along = x * coneDirection.x + y * coneDirection.y + z * coneDirection.z;
        float aside = FastMath.sqrt(Math.max(0f, x * x + y * y + z * z - along * along));
        return along >= -radius && aside * coneCos - along * coneSin <= radius;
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

    private void addPair(int cluster, int light, int[] counts) {
        if (pairCount * 2 == pairs.length) {
            pairs = Arrays.copyOf(pairs, pairs.length * 2);
        }
        pairs[pairCount * 2] = cluster;
        pairs[pairCount * 2 + 1] = light;
        pairCount++;
        counts[cluster]++;
    }

    /**
     * Writes where the shadow maps of the lights are, behind the lights. A light with
     * shadows gets 100 times the position of that, counted from 1, added to its type.
     */
    private int addShadows(LampShadowMaps lampShadows) {
        int count = 0;
        tileRecords.clear();
        for (int i = 0; i < lightCount; i++) {
            float[] record = lampShadows.getRecord(written.get(i));
            // One kind of shadow is enough.
            if (record != null && lightTexture.data[i * 12 + 3] < 10f) {
                int position = lightCount + count;
                count++;
                lightTexture.reserve((position + 1) * 12);
                System.arraycopy(record, 0, lightTexture.data, position * 12, 12);
                lightTexture.data[i * 12 + 3] += 100 * (position + 1);
                float[] tiles = lampShadows.getTiles(written.get(i));
                if (tiles != null) {
                    int start = (position + 1) * 12;
                    lightTexture.reserve(start + tiles.length);
                    System.arraycopy(tiles, 0, lightTexture.data, start, tiles.length);
                    // The texel of the first tiles, which follow these three.
                    lightTexture.data[start + 4] = start / 4 + 3;
                    tileRecords.add(start);
                    count += tiles.length / 12;
                }
            }
        }
        float[] table = tileRecords.isEmpty() ? null : lampShadows.getTileTable();
        if (table != null) {
            int start = (lightCount + count) * 12;
            lightTexture.reserve(start + table.length);
            System.arraycopy(table, 0, lightTexture.data, start, table.length);
            for (int i = 0; i < tileRecords.size(); i++) {
                lightTexture.data[tileRecords.get(i) + 5] = start / 4;
            }
            count += (table.length + 11) / 12;
        }
        return count;
    }

    /** Writes what area lights need in addition behind the others, in the same way as shadows. */
    private int addAreas(int first) {
        int count = 0;
        for (int i = 0; i < lightCount; i++) {
            if (written.get(i) instanceof AreaLight) {
                int position = first + count;
                count++;
                lightTexture.reserve((position + 1) * 12);
                float[] data = lightTexture.data;
                Vector3f up = ((AreaLight) written.get(i)).getHalfHeight(direction);
                data[position * 12] = up.x;
                data[position * 12 + 1] = up.y;
                data[position * 12 + 2] = up.z;
                // Where the shadow map is, or 0
                data[position * 12 + 3] = (float) Math.floor(data[i * 12 + 3] * 0.01f);
                Arrays.fill(data, position * 12 + 4, position * 12 + 12, 0f);
                data[i * 12 + 3] = AREA_TYPE + 100 * (position + 1);
            }
        }
        return count;
    }

    /** Writes a light in the layout of SinglePassAndImageBasedLightingLogic. */
    private void addLight(Light light, Light[] shadowLights) {
        lightTexture.reserve((lightCount + 1) * 12);
        float[] data = lightTexture.data;
        int i = lightCount * 12;
        lightCount++;
        written.add(light);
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
        } else if (light instanceof AreaLight) {
            AreaLight area = (AreaLight) light;
            position = area.getPosition();
            w = area.getRange() > 0f ? 1f / area.getRange() : 0f;
            direction = area.getHalfWidth(this.direction);
            angles = 2 * area.getShape().ordinal() + (area.isTwoSided() ? 1 : 0);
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
