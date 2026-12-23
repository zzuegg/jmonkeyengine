/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.atmosphere;

import com.jme3.asset.AssetManager;
import com.jme3.light.LightFilter;
import com.jme3.light.LightList;
import com.jme3.material.Material;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.OpaqueComparator;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.shadow.ShadowUtil;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.util.NativeObject;
import java.util.function.Predicate;

/**
 * A coarse depth map of everything around a camera that casts shadows, seen
 * from the sun. Unlike the maps of a shadow renderer, it covers the air above
 * the ground too, so that haze in the shadow of a mountain can stay dark.
 */
final class SunOcclusion {

    private static final int SIZE = 1024;
    /** Moving things are seldom large enough to matter, so the map is not drawn in every frame. */
    private static final int FRAMES_BETWEEN_UPDATES = 16;
    /** Cosine of the angle that the sun may move before the map is drawn again. */
    private static final float SUN_TOLERANCE = 0.999999f;
    private static final LightFilter NO_LIGHTS = new LightFilter() {
        @Override
        public void setCamera(Camera camera) {
        }

        @Override
        public void filterLights(Geometry geometry, LightList filteredLightList) {
        }
    };

    private final Material material;
    private final Texture2D depth = new Texture2D(SIZE, SIZE, Image.Format.Depth32F);
    private final FrameBuffer frameBuffer = new FrameBuffer(SIZE, SIZE, 1);
    private final Camera camera = new Camera(SIZE, SIZE);
    private final GeometryList casters = new GeometryList(new OpaqueComparator());
    private final Vector3f center = new Vector3f();
    private final Vector3f sun = new Vector3f();
    private float range;
    private int age;

    SunOcclusion(AssetManager assetManager) {
        material = new Material(assetManager, "Common/MatDefs/Shadow/PreShadow.j3md");
        depth.setName("Sun occlusion");
        depth.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        depth.setMagFilter(Texture.MagFilter.Nearest);
        depth.setWrap(Texture.WrapMode.EdgeClamp);
        frameBuffer.setName("Sun occlusion");
        frameBuffer.setDepthTarget(FrameBufferTarget.newTarget(depth));
        camera.setParallelProjection(true);
    }

    /**
     * Draws the map again if it is outdated. This changes the current frame
     * buffer and camera, so set both again afterwards.
     *
     * @param newRange the distance from the camera to cover (in world units, &gt;0)
     */
    void update(RenderManager renderManager, ViewPort viewPort, Vector3f sunDirection, float newRange) {
        Vector3f eye = viewPort.getCamera().getLocation();
        boolean valid = depth.getImage().getId() != NativeObject.INVALID_ID && newRange == range
                && sun.dot(sunDirection) > SUN_TOLERANCE && center.distance(eye) < 0.1f * range;
        if (valid && ++age < FRAMES_BETWEEN_UPDATES) {
            return;
        }
        age = 0;
        range = newRange;
        sun.set(sunDirection);
        center.set(eye);
        aim();

        String forcedTechnique = renderManager.getForcedTechnique();
        Material forcedMaterial = renderManager.getForcedMaterial();
        LightFilter lightFilter = renderManager.getLightFilter();
        Predicate<Geometry> renderFilter = renderManager.getRenderFilter();
        renderManager.setForcedTechnique("PreShadow");
        renderManager.setForcedMaterial(material);
        renderManager.setLightFilter(NO_LIGHTS);
        renderManager.setRenderFilter(null);
        try {
            renderManager.setCamera(camera, false);
            renderManager.getRenderer().setFrameBuffer(frameBuffer);
            renderManager.getRenderer().clearBuffers(false, true, false);
            casters.clear();
            for (Spatial scene : viewPort.getScenes()) {
                ShadowUtil.getGeometriesInCamFrustum(scene, camera, RenderQueue.ShadowMode.Cast, casters);
            }
            viewPort.getQueue().renderShadowQueue(casters, renderManager, camera, true);
        } finally {
            casters.clear();
            renderManager.setForcedTechnique(forcedTechnique);
            renderManager.setForcedMaterial(forcedMaterial);
            renderManager.setLightFilter(lightFilter);
            renderManager.setRenderFilter(renderFilter);
        }
    }

    private void aim() {
        Vector3f direction = sun.negate();
        Vector3f up = Math.abs(sun.y) > 0.99f ? Vector3f.UNIT_X : Vector3f.UNIT_Y;
        camera.setFrustum(0f, 4f * range, -range, range, range, -range);
        camera.lookAtDirection(direction, up);
        // Move in whole texels, so that the edges of the shadows don't crawl.
        float texel = 2f * range / SIZE;
        Vector3f left = camera.getLeft();
        Vector3f top = camera.getUp();
        float x = center.dot(left);
        float y = center.dot(top);
        Vector3f location = center.subtract(direction.mult(2f * range));
        location.addLocal(left.mult((float) Math.rint(x / texel) * texel - x));
        location.addLocal(top.mult((float) Math.rint(y / texel) * texel - y));
        camera.setLocation(location);
        camera.update();
    }

    /**
     * Passes the map to a material that imports SunOcclusion.glsllib.
     */
    void applyTo(Material target) {
        // From world space to texture coordinates and depth, all from 0 to 1
        Matrix4f matrix = new Matrix4f(
                0.5f, 0f, 0f, 0.5f,
                0f, 0.5f, 0f, 0.5f,
                0f, 0f, 0.5f, 0.5f,
                0f, 0f, 0f, 1f).mult(camera.getViewProjectionMatrix());
        float texel = 2f * range / SIZE;
        // Something this close behind a surface still counts as lit.
        float bias = 2f * texel / (4f * range);
        target.setTexture("SunOcclusionMap", depth);
        target.setMatrix4("SunOcclusionMatrix", matrix);
        target.setVector4("SunOcclusionRange", new Vector4f(center.x, center.y, center.z, range));
        target.setFloat("SunOcclusionBias", bias);
    }

    void cleanup() {
        frameBuffer.dispose();
        depth.getImage().dispose();
    }
}
