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
import com.jme3.light.LightList;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.GBufferObjects;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.shader.VarType;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Finds the surfaces around light probes by drawing the scene into the sides of small cubes.
 * Works on all hardware.
 */
final class RasterProbeSource implements ProbeSource {

    /** The width of the side of a cube. */
    static final int FACE_SIZE = 32;
    static final Vector3f[] FORWARD = {
        Vector3f.UNIT_X, Vector3f.UNIT_X.negate(), Vector3f.UNIT_Y, Vector3f.UNIT_Y.negate(),
        Vector3f.UNIT_Z, Vector3f.UNIT_Z.negate()};
    private static final int ROWS = 32;
    private static final ColorRGBA EMPTY = new ColorRGBA(0f, 0f, 0f, 0f);
    /** Objects that look smaller than this from a probe are left out, as radius by distance. */
    private static final float SMALLEST = 0.04f;
    /** Where the views of a probe begin, as a part of the largest distance. */
    private static final float NEAR = 1e-4f;

    /** How large triangles may be if a mesh has several levels of detail. */
    private static final float PIXELS_PER_TRIANGLE = 4f;

    private final Camera[] cameras = new Camera[6];
    private final RenderState state = new RenderState();
    private final LightList noLights = new LightList(new Geometry("Probe source"));
    private final TileMesh mesh = new TileMesh();
    private final Map<Material, Material> standIns = new WeakHashMap<>();
    private final ProbeMeshes meshes = new ProbeMeshes();
    private final Map<Mesh, float[]> edgeLengths = new WeakHashMap<>();
    private AssetManager assetManager;
    private Material resolveMaterial;
    private ProbeScene scene;
    private int maxDrawCalls = 400;

    RasterProbeSource() {
        for (int i = 0; i < 6; i++) {
            cameras[i] = createCamera(i);
        }
        // Back faces tell that a probe is inside of something.
        state.setFaceCullMode(RenderState.FaceCullMode.Off);
        state.setDepthTest(true);
        state.setDepthWrite(true);
    }

    /**
     * Creates the camera for a side of a cube, which looks along an axis.
     */
    static Camera createCamera(int face) {
        Camera camera = new Camera(FACE_SIZE, FACE_SIZE);
        Vector3f forward = FORWARD[face];
        // ProbeCube.glsllib knows these directions.
        Vector3f up = face / 2 == 1 ? Vector3f.UNIT_Z : Vector3f.UNIT_Y;
        camera.setAxes(up.cross(forward), up, forward);
        return camera;
    }

    void setScene(ProbeScene scene) {
        this.scene = scene;
    }

    void setMaxDrawCalls(int maxDrawCalls) {
        this.maxDrawCalls = maxDrawCalls;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return GBufferGeometry.isGBufferSupported(renderer);
    }

    @Override
    public void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.assetManager = assetManager;
        resolveMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/ProbeSurfaces.j3md");
        disableDepth(resolveMaterial);
    }

    static void disableDepth(Material material) {
        RenderState renderState = material.getAdditionalRenderState();
        renderState.setDepthTest(false);
        renderState.setDepthWrite(false);
        renderState.setFaceCullMode(RenderState.FaceCullMode.Off);
    }

    @Override
    public void build(FrameGraphBuilder builder, ProbeBatch batch) {
        int columns = (batch.getCapacity() + ROWS - 1) / ROWS;
        int width = columns * 6 * FACE_SIZE;
        int height = Math.min(batch.getCapacity(), ROWS) * FACE_SIZE;
        FrameTexture color = builder.createTexture("Probe view color", desc(Format.RGBA8, width, height));
        FrameTexture normal = builder.createTexture("Probe view normal", desc(Format.RG16F, width, height));
        FrameTexture material = builder.createTexture("Probe view material", desc(Format.RGBA8, width, height));
        FrameTexture emission = builder.createTexture("Probe view emission", desc(Format.RGB111110F, width, height));
        FrameTexture depth = builder.createTexture("Probe view depth", desc(Format.Depth24, width, height));
        // The order is the one of GBuffer.glsllib.
        builder.addPass("Probe views")
                .write(color, EMPTY).write(normal, EMPTY).write(material, EMPTY).write(emission, EMPTY)
                .clearDepth(depth)
                .execute(context -> capture(context, batch, width, height));
        FrameTexture[] targets = batch.getTargets();
        builder.addPass("Probe surfaces")
                .modify(targets[0]).modify(targets[1]).modify(targets[2]).modify(targets[3])
                .read(color).read(normal).read(material).read(emission).read(depth)
                .execute(context -> {
                    resolveMaterial.setTexture("GBufferColor", context.getTexture(color));
                    resolveMaterial.setTexture("Normals", context.getTexture(normal));
                    resolveMaterial.setTexture("GBufferMaterial", context.getTexture(material));
                    resolveMaterial.setTexture("GBufferEmissive", context.getTexture(emission));
                    resolveMaterial.setTexture("Depth", context.getTexture(depth));
                    resolve(context, batch);
                });
    }

    private static TextureDesc desc(Format format, int width, int height) {
        return TextureDesc.fixed(format, width, height).withLinearFilter(false);
    }

    private void resolve(PassContext context, ProbeBatch batch) {
        float near = cameras[0].getFrustumNear();
        float far = cameras[0].getFrustumFar();
        resolveMaterial.setVector3("Range", new Vector3f(near, far, ProbeBatch.NOTHING));
        double tileWidth = (double) ProbeBatch.TILE_SIZE / context.getWidth();
        double tileHeight = (double) ProbeBatch.TILE_SIZE / context.getHeight();
        for (int i = 0; i < batch.size(); i++) {
            mesh.add((double) batch.getX(i) / context.getWidth(), (double) batch.getY(i) / context.getHeight(),
                    tileWidth, tileHeight, ProbeBatch.TILE_SIZE,
                    i / ROWS * 6 * FACE_SIZE, i % ROWS * FACE_SIZE, 0f, 0f);
        }
        mesh.render(resolveMaterial, context.getRenderManager());
    }

    private void capture(PassContext context, ProbeBatch batch, int width, int height) {
        if (batch.size() == 0) {
            return;
        }
        RenderManager rm = context.getRenderManager();
        RenderState forcedState = rm.getForcedRenderState();
        String forcedTechnique = rm.getForcedTechnique();
        Material forcedMaterial = rm.getForcedMaterial();
        rm.setForcedRenderState(state);
        int draws = 0;
        try {
            for (int i = 0; i < batch.size(); i++) {
                if (i > 0 && draws >= maxDrawCalls) {
                    batch.limit(i);
                    break;
                }
                float left = (float) (i / ROWS * 6 * FACE_SIZE) / width;
                float bottom = (float) (i % ROWS * FACE_SIZE) / height;
                draws += captureProbe(context, batch.getPosition(i), batch.getDetail(i), batch.getMaxDistance(), left, bottom,
                        width, height);
            }
        } finally {
            rm.setForcedRenderState(forcedState);
            rm.setForcedTechnique(forcedTechnique);
            rm.setForcedMaterial(forcedMaterial);
            meshes.restore(context);
        }
    }

    private int captureProbe(PassContext context, Vector3f position, float detail, float maxDistance, float left,
            float bottom, int width, int height) {
        RenderManager rm = context.getRenderManager();
        int draws = 0;
        float faceWidth = (float) FACE_SIZE / width;
        float faceHeight = (float) FACE_SIZE / height;
        for (int face = 0; face < 6; face++) {
            Camera camera = cameras[face];
            camera.setFrustumPerspective(90f, 1f, maxDistance * NEAR, maxDistance);
            camera.setLocation(position);
            camera.setViewPort(left + face * faceWidth, left + (face + 1) * faceWidth, bottom, bottom + faceHeight);
            boolean active = false;
            for (int i = 0; i < scene.items.size(); i++) {
                ProbeScene.Item item = scene.items.get(i);
                if (!isVisible(item, position, face, maxDistance)) {
                    continue;
                }
                if (!active) {
                    rm.setCamera(camera, false, width, height);
                    active = true;
                }
                meshes.prepare(item, context);
                draw(rm, item.geometry, findLevel(item, position, detail));
                draws++;
            }
        }
        return draws;
    }

    private static boolean isVisible(ProbeScene.Item item, Vector3f position, int face, float maxDistance) {
        if (Float.isInfinite(item.radius)) {
            return true;
        }
        float x = item.center.x - position.x;
        float y = item.center.y - position.y;
        float z = item.center.z - position.z;
        float distance = (float) Math.sqrt(x * x + y * y + z * z);
        if (item.radius < distance * SMALLEST || distance - item.radius > maxDistance) {
            return false;
        }
        // A field of grass is large, but no blade of it can be seen from far away.
        if (item.partRadius < (distance - item.radius) * SMALLEST) {
            return false;
        }
        Vector3f extent = item.extent;
        float side = (face & 1) == 0 ? 1f : -1f;
        int axis = face / 2;
        float forward = side * (axis == 0 ? x : axis == 1 ? y : z);
        float a = Math.abs(axis == 0 ? y : x);
        float b = Math.abs(axis == 2 ? y : z);
        float forwardExtent = axis == 0 ? extent.x : axis == 1 ? extent.y : extent.z;
        float extentA = axis == 0 ? extent.y : extent.x;
        float extentB = axis == 2 ? extent.y : extent.z;
        // The planes of the view are at 45 degrees to the axes.
        return forward + forwardExtent > 0f
                && a - forward <= extentA + forwardExtent
                && b - forward <= extentB + forwardExtent;
    }

    private void draw(RenderManager rm, Geometry geometry, int level) {
        Material material = geometry.getMaterial();
        noLights.clear();
        if (material.getMaterialDef().getTechniqueDefs(GBufferObjects.TECHNIQUE) != null) {
            rm.setForcedMaterial(null);
            rm.setForcedTechnique(GBufferObjects.TECHNIQUE);
        } else {
            rm.setForcedTechnique(null);
            rm.setForcedMaterial(getStandIn(material));
        }
        int detail = geometry.getLodLevel();
        if (level != detail && level >= 0) {
            geometry.setLodLevel(level);
            rm.renderGeometry(geometry, noLights);
            geometry.setLodLevel(detail);
        } else {
            rm.renderGeometry(geometry, noLights);
        }
    }

    /**
     * Finds the coarsest level of detail that still has enough triangles for the pixels that an
     * object covers. They must not be larger than some size either, because a surface that moves
     * too far can bury a probe.
     *
     * @param detail the largest average length of the edges in world units
     * @return the level, or -1 if the mesh has no levels
     */
    int findLevel(ProbeScene.Item item, Vector3f position, float detail) {
        Mesh mesh = item.geometry.getMesh();
        int level = mesh.getNumLodLevels() - 1;
        if (level <= 0) {
            return level;
        }
        boolean isInstanced = item.geometry instanceof InstancedGeometry;
        if (!isInstanced && isInside(item, position, detail)) {
            return 0;
        }
        float pixels = countPixels(item, position);
        float[] edges = edgeLengths.computeIfAbsent(mesh, RasterProbeSource::measureEdges);
        float scale = isInstanced ? item.partRadius / ProbeScene.getRadius(mesh.getBound())
                : getLargest(item.geometry.getWorldScale());
        // Not a number or infinite if there are no bounds, which ends at the finest level.
        while (level > 0 && !(mesh.getTriangleCount(level) >= pixels / PIXELS_PER_TRIANGLE
                && edges[level] * scale <= detail)) {
            level--;
        }
        return level;
    }

    /** Whether a place is in the bounds of an object, or close to them. */
    private static boolean isInside(ProbeScene.Item item, Vector3f position, float margin) {
        return Math.abs(position.x - item.center.x) <= item.extent.x + margin
                && Math.abs(position.y - item.center.y) <= item.extent.y + margin
                && Math.abs(position.z - item.center.z) <= item.extent.z + margin;
    }

    private static float getLargest(Vector3f scale) {
        return Math.max(Math.abs(scale.x), Math.max(Math.abs(scale.y), Math.abs(scale.z)));
    }

    /**
     * Returns about how many pixels an object covers at most, or one of its instances.
     */
    static float countPixels(ProbeScene.Item item, Vector3f position) {
        float distance = item.center.distance(position) - item.radius + item.partRadius;
        // A view is as wide as twice the distance.
        float width = distance > item.partRadius ? item.partRadius / distance * FACE_SIZE : FACE_SIZE;
        return width * width;
    }

    /** Returns the average length of the edges in each level of detail. */
    private static float[] measureEdges(Mesh mesh) {
        float[] lengths = new float[mesh.getNumLodLevels()];
        FloatBuffer positions = mesh.getFloatBuffer(VertexBuffer.Type.Position);
        if (positions == null || mesh.getMode() != Mesh.Mode.Triangles) {
            Arrays.fill(lengths, Float.POSITIVE_INFINITY);
            return lengths;
        }
        Vector3f a = new Vector3f();
        Vector3f b = new Vector3f();
        for (int level = 0; level < lengths.length; level++) {
            IndexBuffer indices = IndexBuffer.wrapIndexBuffer(mesh.getLodLevel(level).getData());
            double sum = 0;
            int count = indices.size() / 3 * 3;
            for (int i = 0; i < count; i++) {
                BufferUtils.populateFromBuffer(a, positions, indices.get(i));
                BufferUtils.populateFromBuffer(b, positions, indices.get(i % 3 == 2 ? i - 2 : i + 1));
                sum += a.distance(b);
            }
            lengths[level] = count == 0 ? Float.POSITIVE_INFINITY : (float) (sum / count);
        }
        return lengths;
    }

    /**
     * Returns a simple material with the color of one that can't fill a G-buffer.
     */
    private Material getStandIn(Material original) {
        Material standIn = standIns.get(original);
        if (standIn == null) {
            standIn = new Material(assetManager, "Common/MatDefs/FrameGraph/ProbeStandIn.j3md");
            standIns.put(original, standIn);
        }
        ColorRGBA color = ColorRGBA.White;
        boolean lit = original.getMaterialDef().getMaterialParam("Color") == null;
        if (!lit) {
            color = getColor(original, "Color", color);
        } else if (Boolean.TRUE.equals(getValue(original, "UseMaterialColors"))) {
            color = getColor(original, "Diffuse", color);
        }
        Texture map = findMap(original, lit ? new String[]{"DiffuseMap", "BaseColorMap", "AlbedoMap_0"}
                : new String[]{"ColorMap"});
        standIn.setColor("Color", color);
        standIn.setBoolean("Unshaded", !lit);
        if (map != null) {
            standIn.setTexture("ColorMap", map);
        } else {
            standIn.clearParam("ColorMap");
        }
        Object instancing = getValue(original, "UseInstancing");
        standIn.setBoolean("UseInstancing", Boolean.TRUE.equals(instancing));
        return standIn;
    }

    private static Object getValue(Material material, String name) {
        MatParam param = material.getParam(name);
        return param == null ? null : param.getValue();
    }

    private static ColorRGBA getColor(Material material, String name, ColorRGBA other) {
        Object value = getValue(material, name);
        return value instanceof ColorRGBA ? (ColorRGBA) value : other;
    }

    private static Texture findMap(Material material, String... names) {
        for (String name : names) {
            MatParam param = material.getParam(name);
            if (param != null && param.getVarType() == VarType.Texture2D && param.getValue() != null) {
                return (Texture) param.getValue();
            }
        }
        return null;
    }

    @Override
    public void cleanup() {
        standIns.clear();
        edgeLengths.clear();
        resolveMaterial = null;
        scene = null;
    }
}
