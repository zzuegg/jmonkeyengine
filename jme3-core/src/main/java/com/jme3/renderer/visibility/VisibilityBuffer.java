/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.renderer.visibility;

import com.jme3.asset.AssetManager;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.light.LightFilter;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.MaterialDef;
import com.jme3.material.RenderState;
import com.jme3.material.Technique;
import com.jme3.material.TechniqueDef;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.GBufferObjects;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.shader.VarType;
import com.jme3.shader.slang.SlangPrograms;
import com.jme3.texture.Image.Format;
import com.jme3.util.SafeArrayList;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * Renders the surfaces of the opaque scene into a G-buffer, for scenes with
 * many objects and triangles. It replaces
 * {@link com.jme3.renderer.framegraph.technique.GBufferGeometry} in
 * {@link com.jme3.renderer.framegraph.RenderSlots#GEOMETRY}:
 * <pre>
 * graph.setTechnique(RenderSlots.GEOMETRY, new VisibilityBuffer(), new GBufferGeometry());
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
 * </pre>
 * The GPU finds the visible parts of the objects, picks their level of detail,
 * and first draws only the number of the visible triangle into each pixel. Then
 * each material is evaluated once for each pixel that shows it, however many
 * layers the scene has.
 * <p>
 * The instances of an {@link com.jme3.scene.instancing.InstancedNode} and the
 * characters of a {@link com.jme3.anim.crowd.CrowdNode} are tested one by one
 * too, so those behind others cost little, and each has its own level of detail.
 * So are the plants of the vegetation of jme3-terrain, apart from flat images of
 * plants in the distance, which are drawn as GBufferGeometry does it.
 * <p>
 * Meshes work as they are. With {@link com.jme3.scene.Mesh#getMeshletData()
 * meshlets} that were prepared for them, less of them is drawn, and the detail
 * depends on their size on the screen. A level of detail that was set with
 * {@link Geometry#setLodLevel(int)} has no effect.
 * <p>
 * This is for materials whose definition has a technique named
 * {@value #TECHNIQUE}, such as PBRLighting and Lighting. Objects can be
 * animated by {@link com.jme3.anim.SkinningControl} with hardware skinning.
 * Those with morph targets, or that use something else that this doesn't
 * support, are drawn into the same G-buffer as GBufferGeometry does it.
 * Materials with holes, such as leaves, are among them if the renderer doesn't
 * have {@link Caps#BindlessTexture}.
 */
public class VisibilityBuffer extends RenderTechnique {

    /**
     * The name of the technique that evaluates a material for the pixels that show it.
     */
    public static final String TECHNIQUE = "VisibilityGBuffer";
    /**
     * The beginning of the names of defines for parameters that this doesn't support.
     */
    public static final String RASTER_ONLY = "RASTER_ONLY";

    private static final ColorRGBA EMPTY = new ColorRGBA(0f, 0f, 0f, 0f);

    private float maxPixelError = 1f;
    private boolean occlusionCulling = true;
    private boolean meshShaders;

    private final GBufferObjects objects = new GBufferObjects();
    /** The objects of the G-buffer that are drawn as usual. */
    private final Set<Geometry> others = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<MaterialDef, List<String>> rasterParams = new WeakHashMap<>();
    /** The number of rows that the passes have, as far as it is known. */
    private final Map<ViewPort, Integer> heights = new WeakHashMap<>();
    private RenderManager renderManager;
    private AssetManager assetManager;
    private VisibilityScene scene;
    private Material materialDepth;
    private final RenderState materialState = new RenderState();
    private final MatParamOverride geometryParam
            = new MatParamOverride(VarType.ShaderStorageBufferObject, "VisibilityGeometry", null);
    private final MatParamOverride posesParam
            = new MatParamOverride(VarType.ShaderStorageBufferObject, "VisibilityPoses", null);
    private final MatParamOverride instancesParam
            = new MatParamOverride(VarType.ShaderStorageBufferObject, "VisibilityInstances", null);
    private final MatParamOverride meshletsParam
            = new MatParamOverride(VarType.ShaderStorageBufferObject, "VisibilityMeshlets", null);
    private final MatParamOverride trianglesParam
            = new MatParamOverride(VarType.ShaderStorageBufferObject, "VisibilityTriangles", null);
    private final MatParamOverride tilesParam
            = new MatParamOverride(VarType.ShaderStorageBufferObject, "VisibilityTiles", null);
    private final MatParamOverride textureParam
            = new MatParamOverride(VarType.Texture2D, "VisibilityTexture", null);
    private final MatParamOverride materialParam
            = new MatParamOverride(VarType.Int, "VisibilityMaterial", null);

    /**
     * Creates the technique.
     */
    public VisibilityBuffer() {
        materialState.setFaceCullMode(RenderState.FaceCullMode.Off);
        materialState.setDepthFunc(RenderState.TestFunction.Equal);
        materialState.setDepthWrite(false);
    }

    /**
     * Sets how much the shape of objects may be simplified. This has an effect
     * on meshes with prepared meshlets.
     *
     * @param pixels the largest distance between the simplified and the full
     *     shape on the screen, in pixels (default=1, 0 for the full detail)
     */
    public void setMaxPixelError(float pixels) {
        if (!(pixels >= 0f)) {
            throw new IllegalArgumentException("The error must not be negative: " + pixels);
        }
        maxPixelError = pixels;
    }

    /**
     * Returns how much the shape of objects may be simplified.
     *
     * @return the largest distance between the simplified and the full shape, in pixels
     */
    public float getMaxPixelError() {
        return maxPixelError;
    }

    /**
     * Sets whether the parts of objects that are behind others are left out. It
     * costs a bit of time in scenes where almost everything is visible.
     *
     * @param occlusionCulling true to leave them out (default)
     */
    public void setOcclusionCulling(boolean occlusionCulling) {
        if (this.occlusionCulling != occlusionCulling) {
            this.occlusionCulling = occlusionCulling;
            invalidate();
        }
    }

    /**
     * Tests whether the parts of objects that are behind others are left out.
     *
     * @return true if they are
     */
    public boolean isOcclusionCulling() {
        return occlusionCulling;
    }

    /**
     * Uses mesh shaders to draw what is visible, if the renderer has
     * {@link Caps#MeshShader}. Otherwise this has no effect.
     * <p>
     * The picture is the same. Without mesh shaders, a compute shader first
     * writes a list of all visible triangles, which takes memory and time. How
     * much they gain depends on the graphics card.
     *
     * @param meshShaders true to use them (default=false)
     */
    public void setMeshShaders(boolean meshShaders) {
        this.meshShaders = meshShaders;
    }

    /**
     * Returns whether mesh shaders are used if the renderer has them.
     *
     * @return true if they are
     */
    public boolean isMeshShaders() {
        return meshShaders;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return caps.contains(Caps.ComputeShader)
                && caps.contains(Caps.ShaderStorageBufferObject) && caps.contains(Caps.GeometryShader)
                && caps.contains(Caps.HalfFloatColorBufferRG) && caps.contains(Caps.PackedFloatColorBuffer)
                && SlangPrograms.canCompile(caps);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.renderManager = renderManager;
        createScene(assetManager);
        materialDepth = new Material(assetManager, "Common/MatDefs/Visibility/Visibility.j3md");
        materialDepth.selectTechnique("MaterialDepth", renderManager);
    }

    private void createScene(AssetManager assetManager) {
        this.assetManager = assetManager;
        scene = new VisibilityScene(assetManager, meshShaders
                && renderManager.getRenderer().getCaps().contains(Caps.MeshShader));
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        scene.dispose();
        scene = null;
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        if (scene.usesMeshShaders() != (meshShaders
                && renderManager.getRenderer().getCaps().contains(Caps.MeshShader))) {
            scene.dispose();
            createScene(assetManager);
        }
        objects.update(viewPort, renderManager);
        others.clear();
        Predicate<Geometry> filter = renderManager.getRenderFilter();
        List<Geometry> supported = new ArrayList<>();
        GeometryList opaque = viewPort.getQueue().getList(Bucket.Opaque);
        for (int i = 0; i < opaque.size(); i++) {
            Geometry geometry = opaque.get(i);
            if (!objects.test(geometry) || filter != null && !filter.test(geometry)) {
                continue;
            }
            if (isSupported(geometry)) {
                supported.add(geometry);
            } else {
                others.add(geometry);
            }
        }
        List<Geometry> tooMany = new ArrayList<>();
        scene.update(supported, tooMany, viewPort.getCamera(),
                heights.getOrDefault(viewPort, viewPort.getRenderTargetHeight()), maxPixelError);
        others.addAll(tooMany);
    }

    private boolean isSupported(Geometry geometry) {
        if (hasUnknownOverrides(geometry) || !scene.isSupported(geometry)) {
            return false;
        }
        Material material = geometry.getMaterial();
        List<String> params = rasterParams.computeIfAbsent(material.getMaterialDef(),
                VisibilityBuffer::findRasterParams);
        if (params.contains(TECHNIQUE)) {
            return false;
        }
        if (scene.hasHoles(geometry)
                && !VisibilityScene.isMaskSupported(material, renderManager.getRenderer())) {
            return false;
        }
        for (String name : params) {
            MatParam param = material.getParam(name);
            if (param != null && param.getValue() != null && !Boolean.FALSE.equals(param.getValue())) {
                return false;
            }
        }
        for (MatParamOverride forced : renderManager.getForcedMatParams()) {
            if (forced.isEnabled() && params.contains(forced.getName())) {
                return false;
            }
        }
        return true;
    }

    /** Tests for parameters that differ from those of the material, other than the pose of a model. */
    private static boolean hasUnknownOverrides(Geometry geometry) {
        SafeArrayList<MatParamOverride> overrides = geometry.getWorldMatParamOverrides();
        for (int i = 0; i < overrides.size(); i++) {
            MatParamOverride override = overrides.get(i);
            if (override.isEnabled() && !VisibilityScene.isKnownOverride(geometry, override.getName())) {
                return true;
            }
        }
        return false;
    }

    /** Returns the parameters that exclude an object, or the name of the technique if it is missing. */
    private static List<String> findRasterParams(MaterialDef def) {
        List<TechniqueDef> techniques = def.getTechniqueDefs(TECHNIQUE);
        if (techniques == null || techniques.isEmpty()) {
            return Collections.singletonList(TECHNIQUE);
        }
        List<String> names = new ArrayList<>();
        for (MatParam param : def.getMaterialParams()) {
            String define = techniques.get(0).getShaderParamDefine(param.getName());
            if (define != null && define.startsWith(RASTER_ONLY)) {
                names.add(param.getName());
            }
        }
        return names;
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        // A technique in a later slot can change it.
        objects.setProbesPerPixel(false);
        FrameTexture visibility = builder.createTexture("Visibility", desc(Format.R32UI));
        FrameTexture depth = builder.createTexture("SceneDepth", TextureDesc.screen(builder.getDepthFormat()));
        int width = builder.getWidth();
        int height = builder.getHeight();
        builder.addPass("Cull meshlets").keep()
                .execute(context -> {
                    if (objects.refresh(context.getViewPort(), context.getRenderManager())) {
                        postQueue(context.getViewPort());
                    }
                    if (!occlusionCulling) {
                        scene.reset();
                    }
                    heights.put(context.getViewPort(), height);
                    scene.cullFirst(context.getRenderManager(), context.getCamera(), width, height);
                });
        // GPUs evaluate materials in blocks, which can reach into the background, so all pixels
        // need the number of an existing triangle. Zeros are the same bits in all formats.
        builder.addPass("Visible triangles").write(visibility, EMPTY).clearDepth(depth)
                .execute(context -> scene.draw(context.getRenderManager(), false));
        if (occlusionCulling) {
            builder.addPass("Cull hidden meshlets").read(depth).keep()
                    .execute(context -> {
                        scene.updatePyramid(context.getRenderManager(), context.getCamera(),
                                context.getTexture(depth));
                        scene.cullSecond(context.getRenderManager(), width, height);
                    });
            builder.addPass("Revealed triangles").modify(visibility).modify(depth)
                    .execute(context -> scene.draw(context.getRenderManager(), true));
            builder.addPass("Depth pyramid").read(depth).keep()
                    .execute(context -> scene.updatePyramid(context.getRenderManager(), context.getCamera(),
                            context.getTexture(depth)));
        }
        addMaterialPasses(builder, visibility, depth);
    }

    private void addMaterialPasses(FrameGraphBuilder builder, FrameTexture visibility, FrameTexture depth) {
        FrameTexture materials = builder.createTexture("MaterialDepth", desc(Format.Depth32F));
        builder.addPass("Material depth").read(visibility).read(depth).clearDepth(materials)
                .execute(context -> {
                    materialDepth.setTexture("Visibility", context.getTexture(visibility));
                    materialDepth.setTexture("Depth", context.getTexture(depth));
                    materialDepth.setShaderStorageBufferObject("Instances", scene.getInstances());
                    materialDepth.setShaderStorageBufferObject("VisibleMeshlets", scene.getVisibleMeshlets());
                    materialDepth.setShaderStorageBufferObject("TriangleIndices", scene.getTriangleIndices());
                    context.drawFullscreen(materialDepth);
                });

        builder.addPass("Material tiles").read(visibility).read(depth).keep()
                .execute(context -> scene.findMaterialTiles(context.getRenderManager(),
                        context.getTexture(visibility), context.getTexture(depth)));

        FrameTexture color = builder.createTexture("GBufferColor", desc(Format.RGBA8));
        FrameTexture normals = builder.createTexture("Normals", desc(Format.RG16F));
        FrameTexture material = builder.createTexture("GBufferMaterial", desc(Format.RGBA8));
        FrameTexture emissive = builder.createTexture("GBufferEmissive", desc(Format.RGB111110F));
        FramePass evaluate = builder.addPass("Materials").read(visibility)
                .write(color, EMPTY)
                .write(normals, EMPTY)
                .write(material, EMPTY)
                .write(emissive, EMPTY)
                .modify(materials);
        evaluate.execute(context -> drawMaterials(context, visibility));
        builder.addPass("Other objects")
                .modify(color)
                .modify(normals)
                .modify(material)
                .modify(emissive)
                .modify(depth)
                .execute(this::drawOthers);
        builder.publish(FrameKeys.GBUFFER_COLOR, color);
        builder.publish(FrameKeys.NORMALS, normals);
        builder.publish(FrameKeys.GBUFFER_MATERIAL, material);
        builder.publish(FrameKeys.GBUFFER_EMISSIVE, emissive);
        builder.publish(FrameKeys.SCENE_DEPTH, depth);
        builder.publish(FrameKeys.GBUFFER_OBJECTS, objects);
    }

    /** For tests. */
    VisibilityScene getScene() {
        return scene;
    }

    private static TextureDesc desc(Format format) {
        return TextureDesc.screen(format).withLinearFilter(false);
    }

    private void drawMaterials(PassContext context, FrameTexture visibility) {
        List<Material> materials = scene.getMaterials();
        if (materials.isEmpty()) {
            return;
        }
        geometryParam.setValue(scene.getGeometryBuffer());
        posesParam.setValue(scene.getPoses());
        instancesParam.setValue(scene.getInstances());
        meshletsParam.setValue(scene.getVisibleMeshlets());
        trianglesParam.setValue(scene.getTriangleIndices());
        tilesParam.setValue(scene.getMaterialTiles());
        textureParam.setValue(context.getTexture(visibility));

        RenderManager renderManager = context.getRenderManager();
        MatParamOverride[] params = {geometryParam, posesParam, instancesParam, meshletsParam, trianglesParam,
            tilesParam, textureParam, materialParam};
        RenderState state = renderManager.getForcedRenderState();
        renderManager.setForcedRenderState(materialState);
        for (MatParamOverride param : params) {
            renderManager.addForcedMatParam(param);
        }
        try {
            for (int i = 0; i < materials.size(); i++) {
                materialParam.setValue(i + 1);
                Material material = materials.get(i);
                Technique previous = material.getActiveTechnique();
                material.selectTechnique(TECHNIQUE, renderManager);
                try {
                    scene.drawMaterial(renderManager, i);
                } finally {
                    material.selectTechnique(previous == null ? TechniqueDef.DEFAULT_TECHNIQUE_NAME
                            : previous.getDef().getName(), renderManager);
                }
            }
        } finally {
            for (MatParamOverride param : params) {
                renderManager.removeForcedMatParam(param);
            }
            renderManager.setForcedRenderState(state);
        }
    }

    private void drawOthers(PassContext context) {
        if (others.isEmpty()) {
            return;
        }
        RenderManager renderManager = context.getRenderManager();
        LightFilter lightFilter = renderManager.getLightFilter();
        renderManager.setLightFilter(null);
        try {
            context.renderQueue(Bucket.Opaque, GBufferObjects.TECHNIQUE, others::contains);
        } finally {
            renderManager.setLightFilter(lightFilter);
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(maxPixelError, "maxPixelError", 1f);
        capsule.write(occlusionCulling, "occlusionCulling", true);
        capsule.write(meshShaders, "meshShaders", false);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);
        maxPixelError = capsule.readFloat("maxPixelError", 1f);
        occlusionCulling = capsule.readBoolean("occlusionCulling", true);
        meshShaders = capsule.readBoolean("meshShaders", false);
    }
}
