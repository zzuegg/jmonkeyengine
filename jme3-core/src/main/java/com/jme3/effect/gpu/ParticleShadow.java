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
package com.jme3.effect.gpu;

import com.jme3.bounding.BoundingBox;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.material.TechniqueDef;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.scene.Geometry;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;

/**
 * Finds out how much of one light the particles of an emitter hide from each
 * other. The first pass measures the space that visible particles take, as the
 * estimate of the emitter is often much too large. The second pass draws the
 * particles from the light, and adds up how much light they stop at which
 * depth. The order does not matter, so they are not sorted for this.
 */
final class ParticleShadow {

    private static final int MAP_SIZE = 128;
    /** Above all sideways positions and depths. */
    private static final ColorRGBA NOTHING_FOUND = new ColorRGBA(2e4f, 2e4f, 2e4f, 2e4f);
    private static final String[] PARAMETERS = {"ShadowLight", "ShadowView", "ShadowShape", "ShadowMapSize",
        "ShadowMin", "ShadowMax", "ShadowMap", "ShadowMap2"};
    private static final LightList NO_LIGHTS = new LightList(new Geometry());

    private final Texture2D[] bounds = {createTexture(1, false), createTexture(1, false)};
    private final Texture2D[] map = {createTexture(MAP_SIZE, true), createTexture(MAP_SIZE, true)};
    private final FrameBuffer boundsBuffer = createBuffer("Particle shadow bounds", bounds);
    private final FrameBuffer mapBuffer = createBuffer("Particle shadow map", map);
    private final Camera passCamera = new Camera(1, 1);
    private final Matrix4f worldToLight = new Matrix4f();
    private final Matrix4f simToLight = new Matrix4f();
    private final Matrix4f drawnFrom = new Matrix4f();
    private final Vector4f shape = new Vector4f();
    private int drawnUpdate = Integer.MIN_VALUE;

    private static Texture2D createTexture(int size, boolean smooth) {
        Texture2D texture = new Texture2D(size, size, Image.Format.RGBA16F);
        texture.setMinFilter(smooth
                ? Texture.MinFilter.BilinearNoMipMaps : Texture.MinFilter.NearestNoMipMaps);
        texture.setMagFilter(smooth ? Texture.MagFilter.Bilinear : Texture.MagFilter.Nearest);
        texture.setWrap(Texture.WrapMode.EdgeClamp);
        return texture;
    }

    private static FrameBuffer createBuffer(String name, Texture2D[] textures) {
        Image image = textures[0].getImage();
        FrameBuffer buffer = new FrameBuffer(image.getWidth(), image.getHeight(), 1);
        for (Texture2D texture : textures) {
            texture.setName(name);
            buffer.addColorTarget(FrameBufferTarget.newTarget(texture));
        }
        buffer.setMultiTarget(true);
        buffer.setName(name);
        return buffer;
    }

    /**
     * Draws the shadow if anything changed, and hands it to the material.
     * Changes the frame buffer and the camera.
     *
     * @param emitter the emitter, with a material that is ready to be drawn
     * @param light a directional, point or spot light
     * @param lightIndex the index of the light in the material
     * @param update changes when the particles may have changed
     */
    void update(RenderManager renderManager, Camera camera, Geometry emitter, Light light, int lightIndex,
            Matrix4f simToWorld, float strength, int update) {
        BoundingBox bound = (BoundingBox) emitter.getWorldBound();
        Vector3f center = bound.getCenter();
        float size = Math.max(bound.getExtent(null).length(), 1e-6f);
        boolean parallel = light instanceof DirectionalLight;
        Vector3f position = center;
        Vector3f direction;
        if (parallel) {
            direction = ((DirectionalLight) light).getDirection().normalize();
        } else {
            position = light instanceof SpotLight
                    ? ((SpotLight) light).getPosition() : ((PointLight) light).getPosition();
            direction = center.subtract(position);
            if (direction.length() < 1e-4f * size) {
                direction.set(0f, 1f, 0f);
            }
            direction.normalizeLocal();
        }
        Vector3f right = direction.cross(Math.abs(direction.y) < 0.9f ? Vector3f.UNIT_Y : Vector3f.UNIT_X)
                .normalizeLocal();
        Vector3f up = right.cross(direction);
        worldToLight.set(right.x, right.y, right.z, -right.dot(position),
                up.x, up.y, up.z, -up.dot(position),
                -direction.x, -direction.y, -direction.z, direction.dot(position),
                0f, 0f, 0f, 1f);
        worldToLight.mult(simToWorld, simToLight);
        shape.set(1f / size, parallel ? 0f : center.distance(position), parallel ? 1f : 0f, strength);

        Material material = emitter.getMaterial();
        material.setVector4("ShadowShape", shape);
        if (update != drawnUpdate || !simToLight.equals(drawnFrom) || mapBuffer.isUpdateNeeded()) {
            drawnUpdate = update;
            drawnFrom.set(simToLight);
            material.setMatrix4("ShadowView", simToLight);
            material.setFloat("ShadowMapSize", MAP_SIZE);
            draw(renderManager, boundsBuffer, NOTHING_FOUND, emitter, "ShadowBounds");
            material.setTexture("ShadowMin", bounds[0]);
            material.setTexture("ShadowMax", bounds[1]);
            draw(renderManager, mapBuffer, ColorRGBA.BlackNoAlpha, emitter, "ShadowMap");
            material.selectTechnique(TechniqueDef.DEFAULT_TECHNIQUE_NAME, renderManager);
        } else {
            material.setTexture("ShadowMin", bounds[0]);
            material.setTexture("ShadowMax", bounds[1]);
        }
        material.setTexture("ShadowMap", map[0]);
        material.setTexture("ShadowMap2", map[1]);
        material.setInt("ShadowLight", lightIndex);
        material.setMatrix4("ShadowView", worldToLight.mult(camera.getViewMatrix().invert()));
    }

    private void draw(RenderManager renderManager, FrameBuffer target, ColorRGBA clear, Geometry emitter,
            String technique) {
        Renderer renderer = renderManager.getRenderer();
        renderer.setFrameBuffer(target);
        if (passCamera.getWidth() != target.getWidth()) {
            passCamera.resize(target.getWidth(), target.getHeight(), false);
        }
        renderManager.setCamera(passCamera, false, target.getWidth(), target.getHeight());
        renderer.setBackgroundColor(clear);
        renderer.clearBuffers(true, false, false);
        Material material = emitter.getMaterial();
        material.selectTechnique(technique, renderManager);
        material.render(emitter, NO_LIGHTS, renderManager);
    }

    /**
     * Removes the shadow from a material.
     */
    static void clear(Material material) {
        for (String name : PARAMETERS) {
            material.clearParam(name);
        }
    }

    void dispose() {
        boundsBuffer.dispose();
        mapBuffer.dispose();
        for (int i = 0; i < 2; i++) {
            bounds[i].getImage().dispose();
            map[i].getImage().dispose();
        }
    }
}
