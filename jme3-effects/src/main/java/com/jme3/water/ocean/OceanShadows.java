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
package com.jme3.water.ocean;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingSphere;
import com.jme3.bounding.BoundingVolume;
import com.jme3.light.LightFilter;
import com.jme3.light.LightList;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.OpaqueComparator;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.FullscreenTriangle;
import com.jme3.shader.VarType;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;

/**
 * Finds out where objects keep the sun from the surface of the sea.
 * <p>
 * This has its own shadow maps because those of a shadow renderer only cover
 * places where it knows of an object that receives shadows, and the sea isn't
 * one. The surface is close to a plane, so maps for it can be small: they leave
 * out everything below the water and are never wider than its part of the view.
 */
class OceanShadows {

    /**
     * Must match Ocean.frag.
     */
    static final int CASCADES = 3;
    /**
     * Each map covers an area this much wider than the one before.
     */
    private static final float GROWTH = 4f;
    /**
     * The map's height adapts to the angle of the sun in steps, since any change
     * moves the edges of the shadows a little.
     */
    private static final float HEIGHT_STEPS = 8f;
    /**
     * Bounds that are larger than this don't tell where an object is.
     */
    private static final double MAX_HEIGHT = 1e7;
    private static final LightFilter NO_LIGHTS = new LightFilter() {
        @Override
        public void setCamera(Camera camera) {
        }

        @Override
        public void filterLights(Geometry geometry, LightList filteredLightList) {
        }
    };

    private final Material casterMaterial;
    private final RenderState casterState = new RenderState();
    private final GeometryList[] casters = new GeometryList[CASCADES];
    private final Texture2D map;
    private final FrameBuffer buffer;
    /**
     * The shadows on the calm sea, which can be blurred
     */
    private final Texture2D seaMap;
    private final FrameBuffer seaBuffer;
    private final Material seaMaterial;
    private final Geometry fullscreen = new Geometry("ocean shadow", new FullscreenTriangle());
    private final Camera camera;
    private final int size;
    private boolean mapEmpty = false;

    // The maps look along the sunlight. Across and up are the axes of the maps.
    private final Vector3f toSun = new Vector3f();
    private final Vector3f across = new Vector3f();
    private final Vector3f up = new Vector3f();
    private final double[] centerAcross = new double[CASCADES];
    private final double[] centerUp = new double[CASCADES];
    private final float[] halfWidths = new float[CASCADES];
    private final float[] halfHeights = new float[CASCADES];
    private double nearest;
    private float lowest;

    /**
     * @param assetManager for loading the material (not null)
     * @param size the width and height of each map (in texels)
     */
    OceanShadows(AssetManager assetManager, int size) {
        this.size = size;
        casterMaterial = new Material(assetManager, "Common/MatDefs/Shadow/PreShadow.j3md");
        // Nothing here shades itself, so there is no need to draw back faces only.
        casterState.setFaceCullMode(RenderState.FaceCullMode.Off);
        casterState.setColorWrite(false);
        for (int i = 0; i < CASCADES; i++) {
            casters[i] = new GeometryList(new OpaqueComparator());
        }
        map = new Texture2D(CASCADES * size, size, Format.Depth24);
        map.setShadowCompareMode(Texture.ShadowCompareMode.LessOrEqual);
        map.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        map.setMagFilter(Texture.MagFilter.Bilinear);
        buffer = new FrameBuffer(CASCADES * size, size, 1);
        buffer.setName("ocean shadows");
        buffer.setDepthTarget(FrameBufferTarget.newTarget(map));
        seaMap = new Texture2D(CASCADES * size, size, Format.R8);
        seaMap.setMinFilter(Texture.MinFilter.Trilinear);
        seaMap.setMagFilter(Texture.MagFilter.Bilinear);
        seaBuffer = new FrameBuffer(CASCADES * size, size, 1);
        seaBuffer.setName("ocean shadows on calm sea");
        seaBuffer.addColorTarget(FrameBufferTarget.newTarget(seaMap));
        seaMaterial = new Material(assetManager, "Common/MatDefs/Water/Ocean/OceanShadow.j3md");
        seaMaterial.getAdditionalRenderState().setDepthTest(false);
        seaMaterial.getAdditionalRenderState().setDepthWrite(false);
        fullscreen.setMaterial(seaMaterial);
        fullscreen.updateGeometricState();
        camera = new Camera(CASCADES * size, size);
        camera.setParallelProjection(true);
    }

    /**
     * @return the width and height of each map (in texels)
     */
    int getSize() {
        return size;
    }

    /**
     * Renders the objects between the sun and the sea. This changes the
     * framebuffer and camera.
     *
     * @param renderManager for rendering (not null)
     * @param viewPort the view that shows the sea (not null, unaffected)
     * @param sunDirection the direction to the sun, above the horizon (not null, unaffected)
     * @param distance how far from the eye there are shadows (in world units)
     * @param seaLevel the height of the calm sea
     * @param reach the largest distance that waves move the surface
     * @param shading the material to set up (not null, modified)
     */
    void update(RenderManager renderManager, ViewPort viewPort, Vector3f sunDirection, float distance,
            float seaLevel, float reach, Material shading) {
        Vector3f eye = viewPort.getCamera().getLocation();
        placeMaps(eye, viewPort.getCamera().getDirection(), sunDirection, distance, seaLevel, reach);

        Vector3f origin = new Vector3f(FastMath.floor(eye.x), seaLevel, FastMath.floor(eye.z));
        double farthest = dot(origin, toSun) - 2.0 * distance - reach;
        nearest = dot(origin, toSun) + 1.0;
        lowest = seaLevel - reach;
        for (GeometryList list : casters) {
            list.clear();
        }
        for (Spatial scene : viewPort.getScenes()) {
            collect(scene);
        }
        boolean empty = true;
        for (GeometryList list : casters) {
            empty &= list.size() == 0;
        }
        Vector4f[] cascades = new Vector4f[CASCADES];
        for (int i = 0; i < CASCADES; i++) {
            float scaleX = 0.5f / halfWidths[i];
            float scaleY = 0.5f / halfHeights[i];
            cascades[i] = new Vector4f(scaleX, scaleY,
                    (float) ((dot(origin, across) - centerAcross[i]) * scaleX) + 0.5f,
                    (float) ((dot(origin, up) - centerUp[i]) * scaleY) + 0.5f);
        }
        double range = nearest - farthest;
        for (Material material : new Material[]{seaMaterial, shading}) {
            material.setTexture("ShadowMap", map);
            material.setVector3("ShadowUp", up);
            material.setParam("ShadowCascades", VarType.Vector4Array, cascades);
            material.setVector2("ShadowDepth", new Vector2f((float) (-1.0 / range),
                    (float) ((nearest - dot(origin, toSun)) / range)));
        }
        seaMaterial.setVector3("SunDirection", toSun);
        shading.setTexture("SeaShadowMap", seaMap);
        shading.setFloat("ShadowMapSize", size);
        shading.setVector3("ShadowOrigin", origin);
        shading.setVector3("ShadowAcross", across);

        if (!empty || !mapEmpty) {
            render(renderManager, viewPort, farthest);
            mapEmpty = empty;
        }
    }

    private void placeMaps(Vector3f eye, Vector3f looking, Vector3f sunDirection, float distance,
            float seaLevel, float reach) {
        toSun.set(sunDirection).normalizeLocal();
        across.set(toSun.z, 0f, -toSun.x);
        if (across.lengthSquared() < 1e-6f) {
            across.set(Vector3f.UNIT_X);
        }
        across.normalizeLocal();
        toSun.cross(across, up).normalizeLocal();

        // Seen from the sun, the sea is this much shorter.
        float squash = Math.min(1f, (float) Math.ceil(toSun.y * HEIGHT_STEPS) / HEIGHT_STEPS);
        Vector3f ahead = new Vector3f(looking.x, 0f, looking.z);
        for (int i = 0; i < CASCADES; i++) {
            float covered = distance / (float) Math.pow(GROWTH, CASCADES - 1 - i);
            // More of the map is of use ahead of the eye than behind it.
            float half = covered / 1.6f;
            halfWidths[i] = half;
            halfHeights[i] = half * squash + reach;
            Vector3f center = new Vector3f(eye.x, seaLevel, eye.z).addLocal(ahead.mult(0.6f * half));
            // Moving by whole texels only keeps the edges of the shadows still.
            centerAcross[i] = snap(dot(center, across), 2.0 * halfWidths[i] / size);
            centerUp[i] = snap(dot(center, up), 2.0 * halfHeights[i] / size);
        }
    }

    private void collect(Spatial spatial) {
        if (spatial.getCullHint() == Spatial.CullHint.Always) {
            return;
        }
        BoundingVolume bound = spatial.getWorldBound();
        if (bound == null) {
            return;
        }
        if (spatial instanceof Node) {
            if (!isLimited(bound) || reachesAnyMap(bound)) {
                for (Spatial child : ((Node) spatial).getChildren()) {
                    collect(child);
                }
            }
            return;
        }
        ShadowMode mode = spatial.getShadowMode();
        if (!(spatial instanceof Geometry) || ((Geometry) spatial).isGrouped()
                || (mode != ShadowMode.Cast && mode != ShadowMode.CastAndReceive)) {
            return;
        }
        boolean used = false;
        for (int i = 0; i < CASCADES; i++) {
            if (reachesMap(bound, i)) {
                casters[i].add((Geometry) spatial);
                used = true;
            }
        }
        if (used && isLimited(bound)) {
            double end = dot(bound.getCenter(), toSun) + extent(bound, toSun);
            if (end < MAX_HEIGHT) {
                nearest = Math.max(nearest, end);
            }
        }
    }

    private boolean reachesAnyMap(BoundingVolume bound) {
        for (int i = 0; i < CASCADES; i++) {
            if (reachesMap(bound, i)) {
                return true;
            }
        }
        return false;
    }

    private boolean reachesMap(BoundingVolume bound, int i) {
        if (!isLimited(bound)) {
            return true;
        }
        Vector3f center = bound.getCenter();
        boolean outside = center.y + extent(bound, Vector3f.UNIT_Y) < lowest
                || Math.abs(dot(center, across) - centerAcross[i]) > halfWidths[i] + extent(bound, across)
                || Math.abs(dot(center, up) - centerUp[i]) > halfHeights[i] + extent(bound, up);
        // Some bounds are infinite, for example that of a sky, and so are those of
        // its parents. That can turn numbers into NaN, which is never outside.
        return !outside;
    }

    private static boolean isLimited(BoundingVolume bound) {
        return bound instanceof BoundingBox || bound instanceof BoundingSphere;
    }

    /**
     * Returns how far a bound reaches from its center along an axis.
     */
    private static float extent(BoundingVolume bound, Vector3f axis) {
        if (bound instanceof BoundingSphere) {
            return ((BoundingSphere) bound).getRadius();
        }
        BoundingBox box = (BoundingBox) bound;
        return Math.abs(axis.x) * box.getXExtent() + Math.abs(axis.y) * box.getYExtent()
                + Math.abs(axis.z) * box.getZExtent();
    }

    private void render(RenderManager renderManager, ViewPort viewPort, double farthest) {
        Renderer renderer = renderManager.getRenderer();
        LightFilter lightFilter = renderManager.getLightFilter();
        renderer.setFrameBuffer(buffer);
        renderer.clearClipRect();
        renderer.clearBuffers(false, true, false);
        renderManager.setForcedMaterial(casterMaterial);
        renderManager.setForcedTechnique("PreShadow");
        renderManager.setForcedRenderState(casterState);
        renderManager.setLightFilter(NO_LIGHTS);
        try {
            camera.setAxes(across.negate(), up, toSun.negate());
            for (int i = 0; i < CASCADES; i++) {
                Vector3f location = new Vector3f();
                double[] coordinates = {centerAcross[i], centerUp[i], nearest};
                for (int axis = 0; axis < 3; axis++) {
                    location.set(axis, (float) (across.get(axis) * coordinates[0]
                            + up.get(axis) * coordinates[1] + toSun.get(axis) * coordinates[2]));
                }
                camera.setLocation(location);
                camera.setFrustum(0f, (float) (nearest - farthest), -halfWidths[i], halfWidths[i],
                        halfHeights[i], -halfHeights[i]);
                camera.setViewPort(i / (float) CASCADES, (i + 1) / (float) CASCADES, 0f, 1f);
                renderManager.setCamera(camera, false);
                viewPort.getQueue().renderShadowQueue(casters[i], renderManager, camera, true);
            }
        } finally {
            renderManager.setLightFilter(lightFilter);
            renderManager.setForcedRenderState(null);
            renderManager.setForcedTechnique(null);
            renderManager.setForcedMaterial(null);
        }
        camera.setViewPort(0f, 1f, 0f, 1f);
        renderManager.setCamera(camera, false);
        renderer.setFrameBuffer(seaBuffer);
        renderManager.renderGeometry(fullscreen);
    }

    private static double dot(Vector3f a, Vector3f b) {
        return a.x * (double) b.x + a.y * (double) b.y + a.z * (double) b.z;
    }

    private static double snap(double x, double step) {
        return Math.floor(x / step + 0.5) * step;
    }

    /**
     * Frees the maps.
     */
    void cleanup() {
        buffer.dispose();
        seaBuffer.dispose();
        seaMap.getImage().dispose();
        map.getImage().dispose();
    }
}
