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
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.Texture3D;
import com.jme3.util.NativeObject;
import java.util.Collection;

/**
 * Renders volumetric clouds for one camera, lit by the sun and the sky of an
 * {@link Atmosphere}.
 *
 * <p>The clouds are drawn into a texture that is smaller than the screen, with
 * a little noise that is averaged over several frames. This class knows nothing
 * about filters. Most applications use {@link CloudsFilter} instead.</p>
 */
public class Clouds {

    private static final int SHAPE_SIZE = 128;
    private static final int DETAIL_SIZE = 32;
    private static final int WEATHER_SIZE = 512;
    /** Edge length of the noise tiles in kilometers. Each must divide the first. */
    private static final double WEATHER_TILE = 64.0;
    private static final double SHAPE_TILE = 8.0;
    private static final double DETAIL_TILE = 1.0;
    /** Farthest visible cloud in kilometers. */
    static final float MAX_DISTANCE = 150f;
    /** Weight of a new frame when the clouds have settled. */
    private static final float BLEND = 0.08f;
    /** Length of the sequence of sample positions. */
    private static final int SEQUENCE = 64;

    private final Atmosphere atmosphere;
    private final CloudParameters parameters;
    private final Texture3D shapeNoise = createNoise(SHAPE_SIZE);
    private final Texture3D detailNoise = createNoise(DETAIL_SIZE);
    private final Texture2D weatherMap;
    private final FullscreenPass noise;
    private final FullscreenPass march;
    private final FullscreenPass resolve;

    private final Target current = new Target();
    private final Target[] history = {new Target(), new Target()};
    private int written;
    private int width;
    private int height;
    private float resolutionScale = 0.5f;

    private int frame;
    private boolean hasHistory;
    private double time = Double.NaN;
    private double previousDriftX;
    private double previousDriftZ;
    private final Vector3f previousLocation = new Vector3f();
    private final Matrix4f previousViewProjection = new Matrix4f();
    private final ViewRays rays = new ViewRays();

    // What the light of the sky was last calculated for.
    private final Vector3f litSunDirection = new Vector3f();
    private int litVersion;
    private float litAltitude;

    /**
     * Creates the clouds for one camera.
     *
     * @param assetManager loads the shaders (not null)
     * @param atmosphere lights the clouds (not null, alias created)
     * @param parameters describes the clouds (not null, alias created)
     */
    public Clouds(AssetManager assetManager, Atmosphere atmosphere, CloudParameters parameters) {
        if (atmosphere == null || parameters == null) {
            throw new IllegalArgumentException("The atmosphere and the parameters must not be null.");
        }
        this.atmosphere = atmosphere;
        this.parameters = parameters;
        weatherMap = new Texture2D(WEATHER_SIZE, WEATHER_SIZE, Image.Format.RGBA16F);
        weatherMap.setWrap(Texture.WrapMode.Repeat);
        weatherMap.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        weatherMap.setMagFilter(Texture.MagFilter.Bilinear);
        noise = new FullscreenPass(assetManager, "Common/MatDefs/Atmosphere/CloudNoise.j3md", null);
        march = new FullscreenPass(assetManager, "Common/MatDefs/Atmosphere/Clouds.j3md", "March");
        resolve = new FullscreenPass(assetManager, "Common/MatDefs/Atmosphere/Clouds.j3md", "Resolve");
        Material material = march.getMaterial();
        material.setTexture("ShapeNoise", shapeNoise);
        material.setTexture("DetailNoise", detailNoise);
        material.setTexture("WeatherMap", weatherMap);
        material.setFloat("MaxDistance", MAX_DISTANCE);
        atmosphere.applyTransmittanceTo(material);
    }

    /**
     * Tests whether a renderer can draw volumetric clouds. It takes OpenGL 3.3,
     * or OpenGL ES 3.0 with floating-point color buffers.
     *
     * @param renderer the renderer to test (not null)
     * @return true if it can, otherwise false
     */
    public static boolean isSupported(Renderer renderer) {
        Collection<Caps> caps = renderer.getCaps();
        return Atmosphere.isSupported(renderer) && caps.contains(Caps.FrameBufferMRT)
                && (caps.contains(Caps.GLSL330) || caps.contains(Caps.OpenGLES30));
    }

    /**
     * Returns the description of the clouds. Changes to it take effect in the
     * next frame.
     *
     * @return the pre-existing instance (not null)
     */
    public CloudParameters getParameters() {
        return parameters;
    }

    /**
     * Returns the size of the clouds' texture relative to the screen.
     *
     * @return the scale of the width and the height
     */
    public float getResolutionScale() {
        return resolutionScale;
    }

    /**
     * Sets the size of the clouds' texture relative to the screen. The cost
     * grows with the square of the scale.
     *
     * @param scale the desired scale of the width and the height (&gt;0,
     *     &le;1, default=0.5)
     */
    public void setResolutionScale(float scale) {
        if (!(scale > 0f && scale <= 1f)) {
            throw new IllegalArgumentException("The scale must be above 0 and at most 1: " + scale);
        }
        this.resolutionScale = scale;
    }

    /**
     * Renders the clouds. This changes the current frame buffer and camera, so
     * call it from {@link com.jme3.post.SceneProcessor#preFrame(float)} or set
     * both again.
     *
     * @param renderManager the render manager (not null)
     * @param camera the camera that views the clouds, with a perspective
     *     projection (not null, unaffected)
     * @param viewWidth the width of the view (in pixels)
     * @param viewHeight the height of the view (in pixels)
     * @param tpf the time since the last update (in seconds)
     */
    public void update(RenderManager renderManager, Camera camera, int viewWidth, int viewHeight, float tpf) {
        atmosphere.updateTables(renderManager);
        if (isLost(shapeNoise) || isLost(detailNoise) || isLost(weatherMap)) {
            renderNoise(renderManager);
        }
        int newWidth = Math.max(1, Math.round(viewWidth * resolutionScale));
        int newHeight = Math.max(1, Math.round(viewHeight * resolutionScale));
        if (newWidth != width || newHeight != height) {
            width = newWidth;
            height = newHeight;
            cleanupTargets();
            current.create(width, height);
            history[0].create(width, height);
            history[1].create(width, height);
        }
        if (isLost(history[written].color)) {
            hasHistory = false;
        }

        float unitsPerKilometer = atmosphere.getUnitsPerKilometer();
        time = parameters.advance(time, tpf);
        double driftX = parameters.getDriftX();
        double driftZ = parameters.getDriftZ();
        rays.set(camera);
        Vector3f location = camera.getLocation();

        Material material = march.getMaterial();
        applyShape(material, location, unitsPerKilometer);
        atmosphere.getParameters().applyTo(material);
        atmosphere.applyViewTo(material, atmosphere.toAltitude(location.y));
        updateSkyLight(material);
        rays.applyTo(material);
        frame = (frame + 1) % SEQUENCE;
        material.setVector2("Jitter", new Vector2f(halton(frame + 1, 2) - 0.5f, halton(frame + 1, 3) - 0.5f));
        material.setFloat("FrameOffset", frame);
        material.setVector2("TargetSize", new Vector2f(width, height));
        march.render(renderManager, current.frameBuffer);

        // Rotation and projection only: positions are relative to the camera to keep them precise.
        Matrix4f view = camera.getViewMatrix().clone();
        view.setTranslation(0f, 0f, 0f);
        Matrix4f viewProjection = camera.getProjectionMatrix().mult(view);
        Vector3f movement = location.subtract(previousLocation).divideLocal(unitsPerKilometer);
        movement.subtractLocal((float) (driftX - previousDriftX), 0f, (float) (driftZ - previousDriftZ));
        Matrix4f translation = new Matrix4f();
        translation.setTranslation(movement);

        material = resolve.getMaterial();
        Target source = history[written];
        written = 1 - written;
        material.setTexture("CurrentColor", current.color);
        material.setTexture("CurrentDistance", current.distance);
        material.setTexture("HistoryColor", source.color);
        material.setTexture("HistoryDistance", source.distance);
        material.setMatrix4("Reprojection", previousViewProjection.mult(translation));
        material.setVector2("TargetSize", new Vector2f(width, height));
        material.setFloat("Blend", hasHistory ? BLEND : 1f);
        rays.applyTo(material);
        resolve.render(renderManager, history[written].frameBuffer);

        hasHistory = true;
        previousDriftX = driftX;
        previousDriftZ = driftZ;
        previousLocation.set(location);
        previousViewProjection.set(viewProjection);
    }

    /**
     * Passes the rendered clouds to a material that imports or resembles
     * CloudsComposite.frag. Call it after every update.
     *
     * @param material the material to modify (not null)
     */
    public void applyTo(Material material) {
        material.setTexture("CloudColor", history[written].color);
        material.setTexture("CloudDistance", history[written].distance);
        material.setFloat("UnitsPerKilometer", atmosphere.getUnitsPerKilometer());
    }

    /**
     * Forgets the previous frames. Call it when the camera jumps.
     */
    public void resetHistory() {
        hasHistory = false;
    }

    /**
     * Frees the textures. The next update creates them again.
     */
    public void cleanup() {
        cleanupTargets();
        shapeNoise.getImage().dispose();
        detailNoise.getImage().dispose();
        weatherMap.getImage().dispose();
        width = 0;
        height = 0;
    }

    private void cleanupTargets() {
        current.cleanup();
        history[0].cleanup();
        history[1].cleanup();
        hasHistory = false;
    }

    private void applyShape(Material material, Vector3f location, float unitsPerKilometer) {
        double scale = parameters.getScale();
        // Wrapping in double precision keeps the noise sharp far away from the origin.
        double tile = WEATHER_TILE * scale;
        float x = (float) ((location.x / (double) unitsPerKilometer - parameters.getDriftX()) % tile);
        float z = (float) ((location.z / (double) unitsPerKilometer - parameters.getDriftZ()) % tile);
        material.setVector3("CloudOrigin", new Vector3f(x, 0f, z));
        material.setVector3("CloudFrequency", new Vector3f((float) (1.0 / tile),
                (float) (1.0 / (SHAPE_TILE * scale)), (float) (1.0 / (DETAIL_TILE * scale))));
        material.setVector2("CloudLayer", new Vector2f(parameters.getBaseAltitude(), parameters.getThickness()));
        material.setVector4("CloudShape", new Vector4f(parameters.getCoverage(), parameters.getDevelopment(),
                parameters.getDensity(), parameters.getDetail()));
    }

    private void updateSkyLight(Material material) {
        int version = atmosphere.getParameters().getVersion();
        Vector3f sun = atmosphere.getSunDirection(null);
        float altitude = parameters.getBaseAltitude() + 0.5f * parameters.getThickness();
        if (litVersion == version && litAltitude == altitude && sun.distance(litSunDirection) < 1e-3f) {
            return;
        }
        litVersion = version;
        litAltitude = altitude;
        litSunDirection.set(sun);
        AtmosphereModel model = atmosphere.getModel();
        ColorRGBA sky = model.getSkyIrradiance(altitude, sun, null).multLocal((float) (1.0 / Math.PI));
        ColorRGBA ground = model.getGroundRadiance(sun, null);
        material.setVector3("SkyLight", new Vector3f(sky.r, sky.g, sky.b));
        material.setVector3("GroundLight", new Vector3f(ground.r, ground.g, ground.b));
    }

    private void renderNoise(RenderManager renderManager) {
        Material material = noise.getMaterial();
        material.setBoolean("Weather", false);
        material.setBoolean("Detail", false);
        renderLayers(renderManager, shapeNoise, SHAPE_SIZE);
        material.setBoolean("Detail", true);
        renderLayers(renderManager, detailNoise, DETAIL_SIZE);
        material.setBoolean("Weather", true);
        material.setFloat("Layer", 0.5f);
        FrameBuffer target = new FrameBuffer(WEATHER_SIZE, WEATHER_SIZE, 1);
        target.addColorTarget(FrameBufferTarget.newTarget(weatherMap));
        noise.render(renderManager, target);
        renderManager.getRenderer().setFrameBuffer(null);
        target.dispose();
    }

    private void renderLayers(RenderManager renderManager, Texture3D texture, int size) {
        for (int layer = 0; layer < size; layer++) {
            FrameBuffer target = new FrameBuffer(size, size, 1);
            target.addColorTarget(FrameBufferTarget.newTarget(texture).layer(layer));
            // Generating mipmaps covers all layers, so do it once, at the end.
            target.setMipMapsGenerationHint(layer == size - 1);
            noise.getMaterial().setFloat("Layer", (layer + 0.5f) / size);
            noise.render(renderManager, target);
            renderManager.getRenderer().setFrameBuffer(null);
            target.dispose();
        }
    }

    private static Texture3D createNoise(int size) {
        Texture3D texture = new Texture3D(size, size, size, Image.Format.RGBA16F);
        texture.setWrap(Texture.WrapMode.Repeat);
        texture.setMinFilter(Texture.MinFilter.Trilinear);
        texture.setMagFilter(Texture.MagFilter.Bilinear);
        return texture;
    }

    private static boolean isLost(Texture texture) {
        return texture == null || texture.getImage().getId() == NativeObject.INVALID_ID;
    }

    /**
     * Returns an element of a sequence that covers the range from 0 to 1 evenly.
     */
    private static float halton(int index, int base) {
        float result = 0f;
        float fraction = 1f;
        while (index > 0) {
            fraction /= base;
            result += fraction * (index % base);
            index /= base;
        }
        return result;
    }

    /**
     * A picture of the clouds: light and transmittance, and distances.
     */
    private static class Target {

        private Texture2D color;
        private Texture2D distance;
        private FrameBuffer frameBuffer;

        void create(int width, int height) {
            color = createTexture(width, height);
            distance = createTexture(width, height);
            frameBuffer = new FrameBuffer(width, height, 1);
            frameBuffer.setMultiTarget(true);
            frameBuffer.addColorTarget(FrameBufferTarget.newTarget(color));
            frameBuffer.addColorTarget(FrameBufferTarget.newTarget(distance));
        }

        private static Texture2D createTexture(int width, int height) {
            Texture2D texture = new Texture2D(width, height, Image.Format.RGBA16F);
            texture.setWrap(Texture.WrapMode.EdgeClamp);
            texture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
            texture.setMagFilter(Texture.MagFilter.Bilinear);
            return texture;
        }

        void cleanup() {
            if (frameBuffer != null) {
                frameBuffer.dispose();
                color.getImage().dispose();
                distance.getImage().dispose();
                frameBuffer = null;
                color = null;
                distance = null;
            }
        }
    }
}
