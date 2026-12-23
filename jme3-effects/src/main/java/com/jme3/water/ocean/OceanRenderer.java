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
import com.jme3.atmosphere.AerialPerspective;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Plane;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.pipeline.ForwardPipeline;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.FullscreenTriangle;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.TextureCubeMap;
import com.jme3.util.NativeObject;
import com.jme3.water.ReflectionProcessor;
import com.jme3.water.WaterUtils;
import java.util.function.Predicate;

/**
 * Renders everything that the picture of an ocean in one view consists of.
 * {@link OceanTechnique} and {@link OceanFilter} are thin wrappers around it,
 * and other render pipelines can use it in the same way.
 * <p>
 * Each frame takes three steps: {@link #prepare(ViewPort, float)} before the
 * scene is rendered, {@link #renderSurface(Camera, int, int)} after the opaque
 * scene, and then one fullscreen draw with {@link #getShadingMaterial()}. That
 * material expects the color and depth of the opaque scene in its Texture and
 * DepthTexture parameters, and the two results of the second step in Surface and
 * SurfaceDistance.
 */
public class OceanRenderer {

    /**
     * Format of the first target of {@link #renderSurface(Camera, int, int)}:
     * slopes, their variance, and foam
     */
    public static final Format SURFACE_FORMAT = Format.RGBA16F;
    /**
     * Format of the second target: the distance from the eye, 0 for no water
     */
    public static final Format DISTANCE_FORMAT = Format.R32F;

    /**
     * Format of the depth buffer of {@link #renderSurface(Camera, int, int)}
     */
    public static final Format DEPTH_FORMAT = Format.Depth24Stencil8;

    private static final int SKY_SIZE = 128;
    private static final int TILE_QUADS = 32;
    /**
     * The mirrored scene is rendered from at least this far above the sea level.
     */
    private static final float MIN_REFLECTION_HEIGHT = 0.2f;
    private static final float SMALLEST_TILE = 8f;
    private static final float MIN_EXTENT = 20_000f;
    /**
     * Reach of the air (in kilometers)
     */
    private static final float MIN_AIR = 96f;
    private static final int FRAMES_BETWEEN_SUN_SEARCHES = 60;
    /**
     * Scale of the finer layer of foam. Must match OceanSurface.frag.
     */
    private static final double FOAM_DETAIL = 3.17;
    /**
     * Looking directions and up vectors of the faces of a cube map
     */
    private static final Vector3f[][] CUBE_AXES = {
        {new Vector3f(0f, 0f, 1f), new Vector3f(0f, -1f, 0f), new Vector3f(1f, 0f, 0f)},
        {new Vector3f(0f, 0f, -1f), new Vector3f(0f, -1f, 0f), new Vector3f(-1f, 0f, 0f)},
        {new Vector3f(-1f, 0f, 0f), new Vector3f(0f, 0f, 1f), new Vector3f(0f, 1f, 0f)},
        {new Vector3f(-1f, 0f, 0f), new Vector3f(0f, 0f, -1f), new Vector3f(0f, -1f, 0f)},
        {new Vector3f(-1f, 0f, 0f), new Vector3f(0f, -1f, 0f), new Vector3f(0f, 0f, 1f)},
        {new Vector3f(1f, 0f, 0f), new Vector3f(0f, -1f, 0f), new Vector3f(0f, 0f, -1f)}
    };

    private final AssetManager assetManager;
    private final RenderManager renderManager;
    private final Ocean ocean;
    private final OceanWaveTextures textures;
    private final OceanGrid grid = new OceanGrid(TILE_QUADS, SMALLEST_TILE);
    private final Geometry surface = new Geometry("ocean surface", grid.getMesh());
    private final Material surfaceMaterial;
    private final Material shadingMaterial;
    private final Camera surfaceCamera;
    /**
     * The camera of the scene, without a custom projection matrix
     */
    private final Camera viewCamera = new Camera(1, 1);
    private final Texture defaultFoam;

    private final TextureCubeMap skyMap;
    private final FrameBuffer[] skyBuffers = new FrameBuffer[6];
    private final Camera skyCamera = new Camera(SKY_SIZE, SKY_SIZE);
    private int nextSkyFace = 0;
    private boolean skyComplete = false;
    private float skyAge = 0f;
    private float skyUpdateInterval = 0.25f;
    /**
     * The sky and the reflection need plain rendering, even if the application
     * uses something else by default.
     */
    private final ForwardPipeline forwardPipeline = new ForwardPipeline();

    private FrameBuffer reflectionBuffer;
    private Texture2D reflectionTexture;
    private Texture2D reflectionDepth;
    /**
     * Where the mirrored scene has objects, and how far away they are
     */
    private Texture2D coverageTexture;
    private FrameBuffer coverageBuffer;
    private final Material coverageMaterial;
    private final Geometry fullscreen = new Geometry("ocean coverage", new FullscreenTriangle());
    private Camera reflectionCamera;
    private ViewPort reflectionView;
    private ReflectionProcessor reflectionProcessor;

    private OceanShadows shadows;
    private final DryVolumes dryVolumes;

    private Atmosphere atmosphere;
    private AerialPerspective air;

    private DirectionalLight foundSun;
    private int framesToSunSearch = 0;

    /**
     * @param assetManager for loading materials and textures (not null)
     * @param renderManager for rendering (not null, alias created)
     * @param ocean the ocean to draw (not null, alias created)
     */
    public OceanRenderer(AssetManager assetManager, RenderManager renderManager, Ocean ocean) {
        this.assetManager = assetManager;
        this.renderManager = renderManager;
        this.ocean = ocean;
        textures = new OceanWaveTextures(assetManager, ocean.getWaves());

        surfaceMaterial = new Material(assetManager, "Common/MatDefs/Water/Ocean/OceanSurface.j3md");
        surfaceMaterial.setFloat("TileQuads", TILE_QUADS);
        surfaceMaterial.setFloat("DetailRange", OceanGrid.DETAIL_RANGE);
        surface.setMaterial(surfaceMaterial);
        surface.setIgnoreTransform(true);
        shadingMaterial = new Material(assetManager, "Common/MatDefs/Water/Ocean/Ocean.j3md");
        shadingMaterial.setFloat("SkyMapSize", SKY_SIZE);
        surfaceCamera = new Camera(1, 1);
        coverageMaterial = new Material(assetManager, "Common/MatDefs/Water/Ocean/OceanCoverage.j3md");
        coverageMaterial.getAdditionalRenderState().setDepthTest(false);
        coverageMaterial.getAdditionalRenderState().setDepthWrite(false);
        fullscreen.setMaterial(coverageMaterial);
        fullscreen.updateGeometricState();
        dryVolumes = new DryVolumes(assetManager, renderManager);

        defaultFoam = assetManager.loadTexture("Common/MatDefs/Water/Textures/foam2.jpg");
        defaultFoam.setWrap(Texture.WrapMode.Repeat);
        defaultFoam.setMinFilter(Texture.MinFilter.Trilinear);

        skyMap = new TextureCubeMap(SKY_SIZE, SKY_SIZE, Format.RGBA16F);
        skyMap.setMinFilter(Texture.MinFilter.Trilinear);
        skyMap.setMagFilter(Texture.MagFilter.Bilinear);
        skyMap.setWrap(Texture.WrapMode.EdgeClamp);
        for (int i = 0; i < skyBuffers.length; i++) {
            skyBuffers[i] = new FrameBuffer(SKY_SIZE, SKY_SIZE, 1);
            skyBuffers[i].setName("ocean sky " + i);
            skyBuffers[i].setDepthTarget(FrameBufferTarget.newTarget(Format.Depth));
            skyBuffers[i].addColorTarget(FrameBufferTarget.newTarget(skyMap, TextureCubeMap.Face.values()[i]));
        }
        shadingMaterial.setTexture("SkyMap", skyMap);
    }

    /**
     * @return the simulated waves (the pre-existing instance)
     */
    public OceanWaveTextures getWaveTextures() {
        return textures;
    }

    /**
     * Returns the material that puts the ocean over the opaque scene.
     *
     * @return the pre-existing instance
     */
    public Material getShadingMaterial() {
        return shadingMaterial;
    }

    /**
     * Sets how often a changing sky is noticed. A sixth of the sky is updated
     * each time.
     *
     * @param seconds the time between updates (in seconds)
     */
    public void setSkyUpdateInterval(float seconds) {
        skyUpdateInterval = seconds;
    }

    /**
     * Updates the waves, the captured sky and the mirrored scene. This changes
     * the framebuffer and camera, so set them again afterwards.
     *
     * @param viewPort the view to prepare for (not null, unaffected)
     * @param tpf the time since the last frame (in seconds)
     */
    public void prepare(ViewPort viewPort, float tpf) {
        Predicate<Geometry> oldFilter = renderManager.getRenderFilter();
        ColorRGBA background = viewPort.getBackgroundColor();
        renderManager.setRenderFilter(null);
        try {
            ocean.advance(this, tpf);
            applySettings();
            textures.update(renderManager);
            updateSun(viewPort);
            updateSky(viewPort, tpf);
            updateAir(viewPort.getCamera());
            float seaLevel = textures.getWaves().getSeaLevel();
            updateShadows(viewPort, seaLevel);
            dryVolumes.prepare(ocean.getDryVolumes(), viewPort);
            // In the trough of a wave, the eye can be above the water but below sea level.
            float submerged = seaLevel - viewPort.getCamera().getLocation().y;
            if (ocean.isReflectObjects() && submerged < getWaveReach()) {
                renderReflection(viewPort, seaLevel, tpf);
            } else {
                shadingMaterial.clearParam("ReflectionMap");
                if (!ocean.isReflectObjects()) {
                    freeReflection();
                }
            }
        } finally {
            renderManager.setRenderFilter(oldFilter);
            renderManager.getRenderer().setBackgroundColor(background);
        }
    }

    private void applySettings() {
        textures.setFoamAmount(ocean.getFoamAmount());
        textures.setFoamLifetime(ocean.getFoamLifetime());
        Texture foam = ocean.getFoamTexture() == null ? defaultFoam : ocean.getFoamTexture();
        for (Material material : new Material[]{surfaceMaterial, shadingMaterial}) {
            material.setTexture("FoamMap", foam);
            material.setFloat("FoamScale", 1f / ocean.getFoamTextureLength());
        }
        shadingMaterial.setVector3("Absorption", ocean.getAbsorption());
        shadingMaterial.setVector3("Scattering", ocean.getScattering());
        shadingMaterial.setFloat("ShoreFoamDepth", ocean.getShoreFoamDepth());
        shadingMaterial.setFloat("RefractionStrength", ocean.getRefractionStrength());
        shadingMaterial.setFloat("HazeDistance", ocean.getHazeDistance());
        shadingMaterial.setFloat("CausticsStrength", ocean.getCausticsStrength());
    }

    private void updateSun(ViewPort viewPort) {
        DirectionalLight light = ocean.getSun();
        if (light == null) {
            boolean usable = foundSun != null && foundSun.isEnabled();
            if (framesToSunSearch-- <= 0 || (!usable && foundSun != null)) {
                framesToSunSearch = FRAMES_BETWEEN_SUN_SEARCHES;
                foundSun = null;
                for (Spatial scene : viewPort.getScenes()) {
                    foundSun = foundSun == null ? findSun(scene) : foundSun;
                }
            }
            light = foundSun;
        }
        if (light == null || !light.isEnabled()) {
            shadingMaterial.setVector3("SunDirection", Vector3f.UNIT_Y);
            shadingMaterial.setColor("SunColor", ColorRGBA.BlackNoAlpha);
        } else {
            shadingMaterial.setVector3("SunDirection", light.getDirection().normalize().negateLocal());
            shadingMaterial.setColor("SunColor", light.getColor());
        }
    }

    private static DirectionalLight findSun(Spatial spatial) {
        for (Light light : spatial.getLocalLightList()) {
            if (light instanceof DirectionalLight && light.isEnabled()) {
                return (DirectionalLight) light;
            }
        }
        if (spatial instanceof Node) {
            for (Spatial child : ((Node) spatial).getChildren()) {
                DirectionalLight light = findSun(child);
                if (light != null) {
                    return light;
                }
            }
        }
        return null;
    }

    private void updateSky(ViewPort viewPort, float tpf) {
        skyAge += tpf;
        if (skyMap.getImage().getId() == NativeObject.INVALID_ID) {
            // The sky was lost with the graphics context.
            skyComplete = false;
        }
        if (skyComplete && skyAge < skyUpdateInterval) {
            return;
        }
        skyAge = 0f;
        renderManager.setRenderFilter(geometry -> geometry.getQueueBucket() == RenderQueue.Bucket.Sky);
        int faces = skyComplete ? 1 : 6;
        for (int i = 0; i < faces; i++) {
            Vector3f[] axes = CUBE_AXES[nextSkyFace];
            skyCamera.setLocation(viewPort.getCamera().getLocation());
            skyCamera.setFrustumPerspective(90f, 1f, viewPort.getCamera().getFrustumNear(),
                    viewPort.getCamera().getFrustumFar());
            skyCamera.setAxes(axes[0], axes[1], axes[2]);
            ViewPort view = new ViewPort("ocean sky", skyCamera);
            view.setPipeline(forwardPipeline);
            view.setClearFlags(true, true, true);
            view.setBackgroundColor(viewPort.getBackgroundColor());
            view.setOutputFrameBuffer(skyBuffers[nextSkyFace]);
            for (Spatial scene : viewPort.getScenes()) {
                view.attachScene(scene);
            }
            renderManager.renderViewPort(view, 0f);
            nextSkyFace = (nextSkyFace + 1) % 6;
        }
        skyComplete = true;
        renderManager.setRenderFilter(null);
    }

    private void updateAir(Camera camera) {
        if (atmosphere != ocean.getAtmosphere()) {
            freeAir();
            atmosphere = ocean.getAtmosphere();
            air = atmosphere == null ? null : new AerialPerspective(assetManager, atmosphere);
        }
        if (air != null) {
            // The air must reach as far as the sea can be seen.
            float units = atmosphere.getUnitsPerKilometer();
            float radius = atmosphere.getParameters().getPlanetRadius();
            float height = Math.abs(camera.getLocation().y - textures.getWaves().getSeaLevel()) / units;
            air.setMaxDistance(Math.max(MIN_AIR, FastMath.sqrt(height * (2f * radius + height))));
            air.update(renderManager, camera);
            shadingMaterial.setFloat("PlanetRadius", radius * units);
            air.applyTo(shadingMaterial);
        }
    }

    private void updateShadows(ViewPort viewPort, float seaLevel) {
        Vector3f toSun = shadingMaterial.getParamValue("SunDirection");
        boolean sunVisible = !ColorRGBA.BlackNoAlpha.equals(shadingMaterial.getParamValue("SunColor"))
                && toSun.y > 0f;
        if (shadows != null && (ocean.getShadowDistance() <= 0f || shadows.getSize() != ocean.getShadowMapSize())) {
            freeShadows();
        }
        if (ocean.getShadowDistance() > 0f && sunVisible) {
            if (shadows == null) {
                shadows = new OceanShadows(assetManager, ocean.getShadowMapSize());
            }
            shadows.update(renderManager, viewPort, toSun, ocean.getShadowDistance(), seaLevel, getWaveReach(),
                    shadingMaterial);
        } else {
            shadingMaterial.clearParam("ShadowMap");
        }
    }

    private void renderReflection(ViewPort viewPort, float seaLevel, float tpf) {
        Camera camera = viewPort.getCamera();
        float across = camera.getViewPortRight() - camera.getViewPortLeft();
        float upward = camera.getViewPortTop() - camera.getViewPortBottom();
        int width = Math.max(1, (int) (camera.getWidth() * across * ocean.getReflectionScale()));
        int height = Math.max(1, (int) (camera.getHeight() * upward * ocean.getReflectionScale()));
        if (reflectionBuffer == null || reflectionBuffer.getWidth() != width
                || reflectionBuffer.getHeight() != height) {
            freeReflection();
            createReflection(width, height);
        }
        Plane plane = new Plane(Vector3f.UNIT_Y, seaLevel);
        reflectionProcessor.setReflectionClipPlane(plane);
        reflectionView.setBackgroundColor(viewPort.getBackgroundColor());
        reflectionView.clearScenes();
        if (ocean.getReflectionScene() != null) {
            reflectionView.attachScene(ocean.getReflectionScene());
        } else {
            for (Spatial scene : viewPort.getScenes()) {
                reflectionView.attachScene(scene);
            }
        }
        copyCamera(camera);
        Vector3f eye = viewCamera.getLocation();
        if (eye.y < seaLevel + MIN_REFLECTION_HEIGHT) {
            viewCamera.setLocation(new Vector3f(eye.x, seaLevel + MIN_REFLECTION_HEIGHT, eye.z));
        }
        WaterUtils.updateReflectionCam(reflectionCamera, plane, viewCamera);

        boolean translucent = renderManager.isHandleTranslucentBucket();
        renderManager.setHandleTranslucentBucket(true);
        renderManager.renderViewPort(reflectionView, tpf);
        renderManager.setHandleTranslucentBucket(translucent);

        // The processor has clipped the view at the surface, which changes the depth.
        Matrix4f viewProjection = reflectionCamera.getViewProjectionMatrix().clone();
        shadingMaterial.setMatrix4("ReflectionViewProjection", viewProjection);
        Matrix4f inverse = viewProjection.invert();
        shadingMaterial.setMatrix4("ReflectionInverse", inverse);
        shadingMaterial.setTexture("ReflectionMap", reflectionTexture);
        shadingMaterial.setTexture("ReflectionDepth", reflectionDepth);
        shadingMaterial.setTexture("ReflectionCoverage", coverageTexture);

        coverageMaterial.setMatrix4("Inverse", inverse);
        coverageMaterial.setVector3("MirroredEye", reflectionCamera.getLocation().clone());
        coverageMaterial.setTexture("Depth", reflectionDepth);
        renderManager.getRenderer().setFrameBuffer(coverageBuffer);
        renderManager.renderGeometry(fullscreen);
    }

    private void createReflection(int w, int h) {
        reflectionTexture = new Texture2D(w, h, Format.RGBA16F);
        reflectionTexture.setMinFilter(Texture.MinFilter.Trilinear);
        reflectionTexture.setMagFilter(Texture.MagFilter.Bilinear);
        reflectionDepth = new Texture2D(w, h, Format.Depth24);
        reflectionDepth.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        reflectionDepth.setMagFilter(Texture.MagFilter.Nearest);
        reflectionBuffer = new FrameBuffer(w, h, 1);
        reflectionBuffer.setName("ocean reflection");
        reflectionBuffer.addColorTarget(FrameBufferTarget.newTarget(reflectionTexture));
        reflectionBuffer.setDepthTarget(FrameBufferTarget.newTarget(reflectionDepth));

        coverageTexture = new Texture2D(w, h, Format.RG16F);
        coverageTexture.setMinFilter(Texture.MinFilter.Trilinear);
        coverageTexture.setMagFilter(Texture.MagFilter.Bilinear);
        coverageBuffer = new FrameBuffer(w, h, 1);
        coverageBuffer.setName("ocean reflection coverage");
        coverageBuffer.addColorTarget(FrameBufferTarget.newTarget(coverageTexture));

        reflectionCamera = new Camera(w, h);
        reflectionView = new ViewPort("ocean reflection", reflectionCamera);
        reflectionView.setPipeline(forwardPipeline);
        reflectionView.setClearFlags(true, true, true);
        reflectionView.setOutputFrameBuffer(reflectionBuffer);
        reflectionProcessor = new ReflectionProcessor(reflectionCamera, reflectionBuffer, null);
        reflectionView.addProcessor(reflectionProcessor);
    }

    /**
     * Draws the shape of the surface and sets up the shading material for the
     * same view. This changes the camera, so set it again afterwards.
     * <p>
     * The current framebuffer must have targets with {@link #SURFACE_FORMAT} and
     * {@link #DISTANCE_FORMAT} and a depth buffer with a stencil, such as
     * {@link #DEPTH_FORMAT}, with all colors cleared to 0.
     *
     * @param camera the camera that the scene is viewed with, in perspective
     * projection (not null, unaffected)
     * @param width the width of the framebuffer (in pixels)
     * @param height the height of the framebuffer (in pixels)
     */
    public void renderSurface(Camera camera, int width, int height) {
        OceanWaves waves = textures.getWaves();
        Vector3f eye = camera.getLocation();
        float seaLevel = waves.getSeaLevel();
        float eyeHeight = eye.y - seaLevel;
        float waveHeight = waves.getSignificantWaveHeight();
        float reach = getWaveReach();

        // From high up, the horizon is farther away.
        float extent = Math.max(MIN_EXTENT, 1000f * Math.abs(eyeHeight));
        copyCamera(camera);
        surfaceCamera.copyFrom(viewCamera);
        surfaceCamera.resize(width, height, false);
        surfaceCamera.setViewPort(0f, 1f, 0f, 1f);
        surfaceCamera.setFrustumFar(1.5f * extent);

        double originX = Math.floor(eye.x);
        double originZ = Math.floor(eye.z);
        int tiles = grid.update(surfaceCamera, originX, originZ, seaLevel, reach, extent);

        float[] lengths = waves.getCascadeLengths();
        Vector4f scales = new Vector4f(1f, 1f, 1f, 1f);
        Vector4f offsetsX = new Vector4f();
        Vector4f offsetsZ = new Vector4f();
        for (int i = 0; i < lengths.length; i++) {
            scales.set(i, 1f / lengths[i]);
            double halfTexel = 0.5 / waves.getResolution();
            offsetsX.set(i, (float) (fraction(originX / lengths[i]) + halfTexel));
            offsetsZ.set(i, (float) (fraction(originZ / lengths[i]) + halfTexel));
        }
        Vector3f gridOrigin = new Vector3f((float) originX, seaLevel, (float) originZ);
        for (Material material : new Material[]{surfaceMaterial, shadingMaterial}) {
            material.setInt("CascadeCount", lengths.length);
            material.setVector4("CascadeScales", scales);
            material.setVector4("CascadeOffsetsX", offsetsX);
            material.setVector4("CascadeOffsetsZ", offsetsZ);
            material.setVector3("GridOrigin", gridOrigin);
            material.setVector3("EyePosition", eye.clone());
            material.setTexture("Displacement", textures.getDisplacement());
            material.setTexture("Derivatives", textures.getDerivatives());
        }
        surfaceMaterial.setTexture("Moments", textures.getMoments());
        surfaceMaterial.setInt("Resolution", waves.getResolution());
        surfaceMaterial.setFloat("RippleVariance", waves.getRippleVariance());
        surfaceMaterial.setMatrix4("SurfaceViewProjection", surfaceCamera.getViewProjectionMatrix().clone());

        double foamScale = 1.0 / ocean.getFoamTextureLength();
        surfaceMaterial.setVector4("FoamOffsets", new Vector4f(
                (float) fraction(originX * foamScale), (float) fraction(originZ * foamScale),
                (float) fraction(originZ * foamScale * FOAM_DETAIL),
                (float) fraction(originX * foamScale * FOAM_DETAIL)));

        shadingMaterial.setMatrix4("SceneViewProjection", camera.getViewProjectionMatrix().clone());
        updateShading(viewCamera, eyeHeight, waveHeight, reach);

        renderManager.setCamera(surfaceCamera, false);
        if (tiles > 0) {
            surface.updateGeometricState();
            renderManager.renderGeometry(surface);
            dryVolumes.remove(renderManager, surfaceCamera);
        }
    }

    /**
     * Passes the view of the last {@link #renderSurface(Camera, int, int)} to a
     * material that converts between distances and depths.
     *
     * @param material a material with the parameters RayCorner, RayAcross, RayUp
     * and NearFar (not null)
     */
    void applyViewTo(Material material) {
        for (String name : new String[]{"RayCorner", "RayAcross", "RayUp"}) {
            material.setVector3(name, shadingMaterial.getParamValue(name));
        }
        material.setVector2("NearFar", shadingMaterial.getParamValue("NearFar"));
    }

    private void updateShading(Camera camera, float eyeHeight, float waveHeight, float reach) {
        float near = camera.getFrustumNear();
        Vector3f right = camera.getLeft().negate();
        Vector3f up = camera.getUp();
        Vector3f across = right.mult((camera.getFrustumRight() - camera.getFrustumLeft()) / near);
        Vector3f upward = up.mult((camera.getFrustumTop() - camera.getFrustumBottom()) / near);
        Vector3f corner = camera.getDirection()
                .add(right.mult(camera.getFrustumLeft() / near))
                .add(up.mult(camera.getFrustumBottom() / near));
        shadingMaterial.setVector3("RayCorner", corner);
        shadingMaterial.setVector3("RayAcross", across);
        shadingMaterial.setVector3("RayUp", upward);
        shadingMaterial.setVector2("NearFar", new Vector2f(near, camera.getFrustumFar()));
        shadingMaterial.setFloat("WaveHeight", waveHeight);
        shadingMaterial.setFloat("Resolution", textures.getWaves().getResolution());

        // Only a view through the surface needs a decision per pixel.
        float nearCorner = near * FastMath.sqrt(1f + FastMath.sqr(camera.getFrustumTop() / near)
                + FastMath.sqr(camera.getFrustumRight() / near));
        int submersion = 0;
        if (eyeHeight > reach + nearCorner || dryVolumes.isEyeInside()) {
            submersion = -1;
        } else if (eyeHeight < -reach - nearCorner) {
            submersion = 1;
        }
        shadingMaterial.setInt("Submersion", submersion);
    }

    /**
     * Returns the largest distance that waves move the surface.
     */
    private float getWaveReach() {
        OceanWaves waves = textures.getWaves();
        // One wave in many thousands is twice the significant height.
        return 2f * waves.getSignificantWaveHeight() * Math.max(1f, waves.getSpectrum().getChoppiness());
    }

    /**
     * Copies a camera to viewCamera. If it has a custom projection matrix, for
     * example with an offset, this finds the frustum that has the same effect.
     */
    private void copyCamera(Camera camera) {
        Matrix4f projection = camera.getProjectionMatrix().clone();
        viewCamera.copyFrom(camera);
        viewCamera.setProjectionMatrix(null);
        float near = projection.m23 / (projection.m22 - 1f);
        float far = projection.m23 / (projection.m22 + 1f);
        if (!(far > near)) {
            // The far plane is so far away that rounding hides it.
            far = camera.getFrustumFar();
        }
        viewCamera.setFrustum(near, far,
                near * (projection.m02 - 1f) / projection.m00, near * (projection.m02 + 1f) / projection.m00,
                near * (projection.m12 + 1f) / projection.m11, near * (projection.m12 - 1f) / projection.m11);
    }

    private static double fraction(double x) {
        return x - Math.floor(x);
    }

    private void freeAir() {
        shadingMaterial.clearParam("AerialPerspectiveLut");
        if (air != null) {
            air.cleanup();
            air = null;
        }
    }

    private void freeShadows() {
        shadingMaterial.clearParam("ShadowMap");
        if (shadows != null) {
            shadows.cleanup();
            shadows = null;
        }
    }

    private void freeReflection() {
        shadingMaterial.clearParam("ReflectionMap");
        shadingMaterial.clearParam("ReflectionDepth");
        shadingMaterial.clearParam("ReflectionCoverage");
        if (reflectionBuffer != null) {
            reflectionBuffer.dispose();
            reflectionTexture.getImage().dispose();
            reflectionDepth.getImage().dispose();
            coverageBuffer.dispose();
            coverageTexture.getImage().dispose();
            reflectionBuffer = null;
        }
    }

    /**
     * Frees all textures and buffers. This instance can't be used afterwards.
     */
    public void cleanup() {
        textures.cleanup();
        freeAir();
        freeShadows();
        freeReflection();
        for (FrameBuffer buffer : skyBuffers) {
            buffer.dispose();
        }
        skyMap.getImage().dispose();
    }
}
