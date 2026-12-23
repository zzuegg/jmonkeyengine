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

import com.jme3.asset.AssetManager;
import com.jme3.light.LightList;
import com.jme3.material.Material;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.FullscreenTriangle;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import java.util.Arrays;
import java.util.EnumSet;

/**
 * The textures that hold the particles of one emitter, and the passes that
 * change them. Each pass reads one set of textures and writes the other, so
 * all of it works without compute shaders. Where those are supported, they do
 * the sort, which takes most of the time otherwise.
 */
final class GpuParticleSimulation {

    private static final int MAX_STEPS_PER_SORT_PASS = 3;
    private static final LightList NO_LIGHTS = new LightList(new Geometry());

    private final AssetManager assetManager;
    private final int width;
    private final int height;
    private final int capacity;
    private final Texture2D[] stateA = new Texture2D[2];
    private final Texture2D[] stateB = new Texture2D[2];
    private final FrameBuffer[] stateBuffers = new FrameBuffer[2];
    private final Texture2D[] order = new Texture2D[2];
    private final FrameBuffer[] orderBuffers = new FrameBuffer[2];
    private int currentState;
    private int currentOrder;
    private boolean computeAllowed = true;
    private int stateId = -1;

    // earlier positions, in a grid of tiles that are reused in turn
    private Texture2D trailPoints;
    private FrameBuffer trailBuffer;
    private int trailTiles;
    private int trailColumns;
    private int newestTile;
    private double[] tileTimes = new double[0];

    private final Material simulate;
    private final Material sortKeys;
    private final Material sort;
    private final Material record;
    private final Geometry triangle = new Geometry("GPU particle pass", new FullscreenTriangle());
    private final Camera passCamera = new Camera(1, 1);
    private final Matrix4f simToClip = new Matrix4f();
    private final Matrix4f viewToSim = new Matrix4f();
    private final Vector4f depthToDistance = new Vector4f();
    private final Vector3f simCamera = new Vector3f();
    private final Vector4f depthPlane = new Vector4f();

    GpuParticleSimulation(AssetManager assetManager, int capacity) {
        this.assetManager = assetManager;
        this.capacity = capacity;
        int bits = 32 - Integer.numberOfLeadingZeros(Math.max(capacity, 64) - 1);
        width = 1 << ((bits + 1) / 2);
        height = 1 << (bits / 2);
        for (int i = 0; i < 2; i++) {
            stateA[i] = createTexture(Image.Format.RGBA32F, "Particle state A" + i);
            stateB[i] = createTexture(Image.Format.RGBA32F, "Particle state B" + i);
            stateBuffers[i] = new FrameBuffer(width, height, 1);
            stateBuffers[i].addColorTarget(FrameBufferTarget.newTarget(stateA[i]));
            stateBuffers[i].addColorTarget(FrameBufferTarget.newTarget(stateB[i]));
            stateBuffers[i].setMultiTarget(true);
            stateBuffers[i].setName("Particle state " + i);
        }
        String matDef = "Common/MatDefs/Effect/GpuParticleSim.j3md";
        simulate = new Material(assetManager, matDef);
        simulate.setInt("Capacity", capacity);
        sortKeys = new Material(assetManager, matDef);
        sortKeys.setInt("Capacity", capacity);
        sort = new Material(assetManager, matDef);
        record = new Material(assetManager, matDef);
    }

    static boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return (caps.contains(Caps.GLSL330) || caps.contains(Caps.GLSL300))
                && caps.contains(Caps.FloatTexture)
                && caps.contains(Caps.FloatColorBufferRGBA)
                && caps.contains(Caps.FrameBufferMRT)
                && caps.contains(Caps.MeshInstancing);
    }

    private Texture2D createTexture(Image.Format format, String name) {
        return createTexture(format, name, width, height);
    }

    private static Texture2D createTexture(Image.Format format, String name, int width, int height) {
        Texture2D texture = new Texture2D(width, height, format);
        texture.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        texture.setMagFilter(Texture.MagFilter.Nearest);
        texture.setWrap(Texture.WrapMode.EdgeClamp);
        texture.setName(name);
        return texture;
    }

    /**
     * Returns the material of the simulation pass, so that the emitter can set
     * its parameters.
     */
    Material getMaterial() {
        return simulate;
    }

    Texture2D getStateA() {
        return stateA[currentState];
    }

    Texture2D getStateB() {
        return stateB[currentState];
    }

    Texture2D getOrder() {
        return order[currentOrder];
    }

    /**
     * Compute shaders are used where they are supported, unless a test turns
     * them off to check the other way.
     */
    void setComputeAllowed(boolean allowed) {
        computeAllowed = allowed;
    }

    FrameBuffer getStateBuffer() {
        return stateBuffers[currentState];
    }

    /**
     * Tests whether the particles were lost, because they were never created
     * or because the graphics context was restarted.
     */
    boolean isLost() {
        int id = getStateA().getImage().getId();
        return id == -1 || id != stateId;
    }

    /**
     * Prepares to read the depth of the scene in the next steps.
     */
    void setDepth(RenderManager renderManager, Texture depth, int samples, Camera camera, Matrix4f simToWorld) {
        if (depth == null) {
            simulate.clearParam("DepthTexture");
            simulate.clearParam("NumSamplesDepth");
            return;
        }
        simulate.setTexture("DepthTexture", depth);
        if (samples > 1) {
            simulate.setInt("NumSamplesDepth", samples);
        } else {
            simulate.clearParam("NumSamplesDepth");
        }
        camera.getViewProjectionMatrix().mult(simToWorld, simToClip);
        camera.getViewMatrix().mult(simToWorld, viewToSim).invertLocal();
        renderManager.getDepthToDistance(camera, depthToDistance);
        simToWorld.invert().mult(camera.getLocation(), simCamera);
        simulate.setMatrix4("SimToClip", simToClip);
        simulate.setMatrix4("ViewToSim", viewToSim);
        simulate.setMatrix4("DepthProjection", camera.getProjectionMatrix());
        simulate.setVector4("DepthToDistance", depthToDistance);
        simulate.setVector3("SimCamera", simCamera);
    }

    /**
     * Advances the particles, with the parameters in the material.
     *
     * @param first the first slot in use
     * @param count the number of slots in use
     */
    void step(RenderManager renderManager, int first, int count) {
        simulate.setTexture("StateA", getStateA());
        simulate.setTexture("StateB", getStateB());
        int target = 1 - currentState;
        drawSlots(renderManager, stateBuffers[target], 0, 0, first, count, simulate, "Simulate");
        currentState = target;
        stateId = getStateA().getImage().getId();
    }

    /**
     * Chooses how many earlier positions of each particle are kept.
     *
     * @param tiles the number of positions, or 0 for none
     */
    void setTrailPoints(int tiles) {
        if (tiles == trailTiles) {
            return;
        }
        disposeTrail();
        trailTiles = tiles;
        tileTimes = new double[tiles];
        newestTile = 0;
        forgetTrail();
        if (tiles > 0) {
            int bits = 32 - Integer.numberOfLeadingZeros(tiles - 1);
            trailColumns = 1 << (bits / 2);
            int rows = (tiles + trailColumns - 1) / trailColumns;
            trailPoints = createTexture(Image.Format.RGBA32F, "Particle trail",
                    width * trailColumns, height * rows);
            trailBuffer = new FrameBuffer(width * trailColumns, height * rows, 1);
            trailBuffer.addColorTarget(FrameBufferTarget.newTarget(trailPoints));
            trailBuffer.setName("Particle trail");
        }
    }

    /**
     * Drops all earlier positions.
     */
    void forgetTrail() {
        Arrays.fill(tileTimes, Double.NEGATIVE_INFINITY);
    }

    /**
     * Keeps the current positions, unless the last ones are newer than the interval.
     *
     * @param time the time of the current positions
     * @param interval the shortest time between two positions
     * @param first the first slot in use
     * @param count the number of slots in use
     */
    void recordTrail(RenderManager renderManager, double time, double interval, int first, int count) {
        if (trailTiles == 0 || time - tileTimes[newestTile] < interval * 0.999) {
            return;
        }
        newestTile = (newestTile + 1) % trailTiles;
        tileTimes[newestTile] = time;
        int x = newestTile % trailColumns * width;
        int y = newestTile / trailColumns * height;
        record.setTexture("StateA", getStateA());
        record.setTexture("StateB", getStateB());
        record.setVector2("TileOffset", new Vector2f(x, y));
        drawSlots(renderManager, trailBuffer, x, y, first, count, record, "RecordTrail");
    }

    Texture2D getTrailPoints() {
        return trailPoints;
    }

    int getNewestTrailTile() {
        return newestTile;
    }

    /**
     * Returns how long ago the positions were recorded, from new to old. The
     * first value is 0 for the current position, missing ones are -1.
     */
    float[] getTrailTimes(double time) {
        float[] result = new float[trailTiles + 1];
        for (int i = 0; i < trailTiles; i++) {
            double recorded = tileTimes[(newestTile - i + trailTiles) % trailTiles];
            result[i + 1] = recorded == Double.NEGATIVE_INFINITY ? -1f : (float) (time - recorded);
        }
        return result;
    }

    private void disposeTrail() {
        if (trailBuffer != null) {
            trailBuffer.dispose();
            trailPoints.getImage().dispose();
            trailBuffer = null;
            trailPoints = null;
        }
    }

    /**
     * Orders the particles from far to near, with compute shaders if the
     * renderer supports them.
     *
     * @param first the first slot in use
     * @param count the number of slots in use
     */
    void sort(RenderManager renderManager, Camera camera, Matrix4f simToWorld, int first, int count) {
        // distance in front of the camera = dot(plane, (position, 1))
        Vector3f direction = camera.getDirection();
        Matrix4f m = simToWorld;
        depthPlane.set(direction.x * m.m00 + direction.y * m.m10 + direction.z * m.m20,
                direction.x * m.m01 + direction.y * m.m11 + direction.z * m.m21,
                direction.x * m.m02 + direction.y * m.m12 + direction.z * m.m22,
                direction.x * m.m03 + direction.y * m.m13 + direction.z * m.m23
                - direction.dot(camera.getLocation()));

        Renderer renderer = renderManager.getRenderer();
        if (computeAllowed && ParticleRadixSort.isSupported(renderer, count)) {
            if (order[currentOrder] == null) {
                order[currentOrder] = createTexture(Image.Format.RG32F, "Particle order " + currentOrder);
            }
            ParticleRadixSort.get(assetManager).sort(renderer, getStateA(), getStateB(), capacity,
                    first, count, depthPlane, getOrder());
        } else {
            sortWithoutCompute(renderManager, first, count);
        }
    }

    /**
     * Sorts with fragment shaders (bitonic sort).
     */
    private void sortWithoutCompute(RenderManager renderManager, int first, int count) {
        for (int i = 0; i < 2; i++) {
            if (order[i] == null) {
                order[i] = createTexture(Image.Format.RG32F, "Particle order " + i);
            }
            if (orderBuffers[i] == null) {
                orderBuffers[i] = new FrameBuffer(width, height, 1);
                orderBuffers[i].addColorTarget(FrameBufferTarget.newTarget(order[i]));
                orderBuffers[i].setName("Particle order " + i);
            }
        }
        int bits = 32 - Integer.numberOfLeadingZeros(count - 1);
        int rows = (count + width - 1) / width;

        sortKeys.setTexture("StateA", getStateA());
        sortKeys.setTexture("StateB", getStateB());
        sortKeys.setVector4("DepthPlane", depthPlane);
        sortKeys.setInt("First", first);
        sortKeys.setInt("Count", count);
        drawOrder(renderManager, rows, sortKeys, "SortKeys");

        for (int block = 1; block <= bits; block++) {
            int step = block - 1;
            while (step >= 0) {
                int levels = Math.min(MAX_STEPS_PER_SORT_PASS, step + 1);
                sort.setTexture("Order", getOrder());
                sort.setInt("Count", count);
                sort.setInt("SortBlock", block);
                sort.setInt("SortStep", step);
                sort.setInt("SortLevels", levels);
                drawOrder(renderManager, rows, sort, "Sort");
                step -= levels;
            }
        }
    }

    private void drawOrder(RenderManager renderManager, int rows, Material material, String technique) {
        int target = 1 - currentOrder;
        draw(renderManager, orderBuffers[target], rows, material, technique);
        currentOrder = target;
    }

    private void draw(RenderManager renderManager, FrameBuffer target, int rows, Material material,
            String technique) {
        begin(renderManager, target, rows);
        render(renderManager, material, technique);
    }

    /**
     * Draws only the rows of a texture that hold particles.
     *
     * @param x the left side of the part of the target to draw to
     * @param y the lower side of the part of the target to draw to
     */
    private void drawSlots(RenderManager renderManager, FrameBuffer target, int x, int y, int first,
            int count, Material material, String technique) {
        begin(renderManager, target, height);
        int from = first / width;
        int end = first + count;
        if (end <= capacity) {
            drawRows(renderManager, x, y, from, (end + width - 1) / width, material, technique);
        } else {
            // the slots in use continue at the start
            int wrapped = (end - capacity + width - 1) / width;
            if (wrapped >= from) {
                drawRows(renderManager, x, y, 0, (capacity + width - 1) / width, material, technique);
            } else {
                drawRows(renderManager, x, y, 0, wrapped, material, technique);
                drawRows(renderManager, x, y, from, (capacity + width - 1) / width, material, technique);
            }
        }
        // the render manager does not know about the other viewport
        renderManager.getRenderer().setViewPort(0, 0, width, height);
        renderManager.getRenderer().setClipRect(0, 0, width, height);
    }

    private void drawRows(RenderManager renderManager, int x, int y, int from, int to, Material material,
            String technique) {
        renderManager.getRenderer().setViewPort(x, y + from, width, to - from);
        renderManager.getRenderer().setClipRect(x, y + from, width, to - from);
        render(renderManager, material, technique);
    }

    private void begin(RenderManager renderManager, FrameBuffer target, int rows) {
        renderManager.getRenderer().setFrameBuffer(target);
        // The camera only sets the viewport. It has to go through the render
        // manager, which remembers the last viewport.
        if (passCamera.getWidth() != width || passCamera.getHeight() != rows) {
            passCamera.resize(width, rows, false);
        }
        renderManager.setCamera(passCamera, false, width, rows);
        renderManager.getRenderer().setViewPort(0, 0, width, rows);
        renderManager.getRenderer().setClipRect(0, 0, width, rows);
    }

    private void render(RenderManager renderManager, Material material, String technique) {
        if (material.getActiveTechnique() == null) {
            material.selectTechnique(technique, renderManager);
        }
        // Not RenderManager.renderGeometry(), which may be set up to replace materials
        material.render(triangle, NO_LIGHTS, renderManager);
    }

    /**
     * Returns to drawing the scene.
     */
    static void restore(RenderManager renderManager, ViewPort viewPort) {
        // Renderer.getCurrentFrameBuffer() is no help here: it returns the main
        // frame buffer of the application even while another one is bound.
        renderManager.getRenderer().setFrameBuffer(viewPort.getOutputFrameBuffer());
        renderManager.setCamera(viewPort.getCamera(), false,
                viewPort.getRenderTargetWidth(), viewPort.getRenderTargetHeight());
    }

    int getCapacity() {
        return capacity;
    }

    /**
     * Frees the video memory.
     */
    void dispose() {
        disposeTrail();
        for (int i = 0; i < 2; i++) {
            stateBuffers[i].dispose();
            stateA[i].getImage().dispose();
            stateB[i].getImage().dispose();
            if (orderBuffers[i] != null) {
                orderBuffers[i].dispose();
            }
            if (order[i] != null) {
                order[i].getImage().dispose();
            }
        }
    }
}
