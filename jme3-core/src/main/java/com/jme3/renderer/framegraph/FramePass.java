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
package com.jme3.renderer.framegraph;

import com.jme3.light.LightList;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.shader.VarType;
import com.jme3.texture.FrameBuffer;
import com.jme3.util.SafeArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * One step of a frame. A pass declares which textures it reads and writes, and the
 * graph takes care of creating them, sharing their memory, and skipping the pass
 * when nothing uses its results.
 * <p>
 * Most passes run a material over the whole screen:
 * <pre>
 * builder.addPass("Darken")
 *         .write(result)
 *         .fullscreen(material)
 *         .texture("Texture", color)
 *         .param("Factor", 0.5f);
 * </pre>
 * All others provide their own code with {@link #execute(PassExecutor)}.
 */
public final class FramePass {

    /** How a pass uses a texture. */
    public enum Usage {
        /** Sampled in a shader. */
        SAMPLED,
        /** Rendered to as a color target. */
        COLOR_TARGET,
        /** Used as the depth buffer. */
        DEPTH_TARGET
    }

    /** What a target holds when the pass starts. */
    public enum LoadOp {
        /** Keeps what earlier passes rendered. */
        LOAD,
        /** Starts with a single color or depth. */
        CLEAR,
        /** Undefined, for passes that cover every pixel. */
        DISCARD
    }

    /** One use of a texture by a pass. */
    public static final class Access {
        final FrameTexture texture;
        final Usage usage;
        final LoadOp load;
        final ColorRGBA clearColor;

        Access(FrameTexture texture, Usage usage, LoadOp load, ColorRGBA clearColor) {
            this.texture = texture;
            this.usage = usage;
            this.load = load;
            this.clearColor = clearColor;
        }

        public FrameTexture getTexture() {
            return texture;
        }

        public Usage getUsage() {
            return usage;
        }

        /**
         * Returns what the target holds when the pass starts.
         *
         * @return the operation, or null for sampled textures
         */
        public LoadOp getLoadOp() {
            return load;
        }

        boolean isTarget() {
            return usage != Usage.SAMPLED;
        }
    }

    private static final class TextureBinding {
        final String param;
        final FrameTexture texture;

        TextureBinding(String param, FrameTexture texture) {
            this.param = param;
            this.texture = texture;
        }
    }

    private static final class ParamBinding {
        final String param;
        final Object value;

        ParamBinding(String param, Object value) {
            this.param = param;
            this.value = value;
        }
    }

    private static final class SceneBinding {
        final MatParamOverride override;
        /** Null if the value does not come from the graph. */
        final FrameTexture texture;
        boolean active;

        SceneBinding(MatParamOverride override, FrameTexture texture) {
            this.override = override;
            this.texture = texture;
        }
    }

    final String name;
    final String owner;
    private final FrameGraph graph;
    final List<Access> accesses = new ArrayList<>(4);
    PassExecutor executor;
    boolean keep;
    BooleanSupplier condition;

    private Material material;
    private Function<PassContext, LightList> lights;
    private PassExecutor preparation;
    private FrameGraph.BoundTextures boundTextures;
    private final List<TextureBinding> textureBindings = new ArrayList<>(4);
    private final List<ParamBinding> paramBindings = new ArrayList<>(4);
    private final List<SceneBinding> sceneBindings = new ArrayList<>(0);

    // Assigned by the compiler.
    boolean rendersToOutput;
    final FrameBuffer[] frameBuffers = new FrameBuffer[2];

    FramePass(String name, String owner, FrameGraph graph) {
        this.name = Objects.requireNonNull(name, "name");
        this.owner = owner;
        this.graph = graph;
    }

    public String getName() {
        return name;
    }

    /**
     * Declares that this pass samples a texture. Not needed for textures passed to
     * {@link #texture(String, FrameTexture)}.
     *
     * @param texture the texture (not null)
     * @return this pass
     */
    public FramePass read(FrameTexture texture) {
        for (Access access : accesses) {
            if (access.texture == texture) {
                if (access.isTarget()) {
                    throw error("cannot read '" + texture + "' while rendering to it");
                }
                return this;
            }
        }
        return add(texture, Usage.SAMPLED, null, null);
    }

    /**
     * Declares a target that this pass covers completely. Its previous contents are
     * lost.
     *
     * @param texture the texture to render to (not null)
     * @return this pass
     */
    public FramePass write(FrameTexture texture) {
        return add(texture, targetUsage(texture), LoadOp.DISCARD, null);
    }

    /**
     * Declares a color target that is filled with a color before this pass runs.
     *
     * @param texture the texture to render to (not null)
     * @param clearColor the color to start with. Later changes to this instance are
     *     picked up. Use {@link FrameGraphBuilder#getClearColor()} for the image of
     *     the scene. (not null, alias created)
     * @return this pass
     */
    public FramePass write(FrameTexture texture, ColorRGBA clearColor) {
        if (texture.desc.getFormat().isDepthFormat()) {
            throw error("use clearDepth() for the depth texture '" + texture + "'");
        }
        return add(texture, Usage.COLOR_TARGET, LoadOp.CLEAR, Objects.requireNonNull(clearColor, "clearColor"));
    }

    /**
     * Declares the depth buffer of this pass, cleared before it runs.
     *
     * @param texture the depth texture (not null)
     * @return this pass
     */
    public FramePass clearDepth(FrameTexture texture) {
        if (!texture.desc.getFormat().isDepthFormat()) {
            throw error("'" + texture + "' is not a depth texture");
        }
        return add(texture, Usage.DEPTH_TARGET, LoadOp.CLEAR, null);
    }

    /**
     * Declares a target that this pass draws on top of. Also used to test against
     * an existing depth buffer.
     *
     * @param texture the texture to render to (not null)
     * @return this pass
     */
    public FramePass modify(FrameTexture texture) {
        return add(texture, targetUsage(texture), LoadOp.LOAD, null);
    }

    /**
     * Runs this pass even if no other pass uses its results.
     *
     * @return this pass
     */
    public FramePass keep() {
        keep = true;
        return this;
    }

    /**
     * Skips this pass in frames where its results from an earlier frame are still
     * good. The pass can then only render to textures that keep their contents, see
     * {@link FrameGraphBuilder#createPersistentTexture(String, TextureDesc)}. It
     * always runs when those have no contents yet.
     *
     * @param condition called every frame, returns true to run the pass (not null)
     * @return this pass
     */
    public FramePass onlyIf(BooleanSupplier condition) {
        this.condition = Objects.requireNonNull(condition, "condition");
        return this;
    }

    /**
     * Sets the code that renders this pass.
     *
     * @param executor the code, which runs every frame (not null)
     * @return this pass
     */
    public FramePass execute(PassExecutor executor) {
        this.executor = Objects.requireNonNull(executor, "executor");
        return this;
    }

    /**
     * Makes this pass draw a material over the whole target. Vertex shaders written
     * for filters, such as {@code Common/MatDefs/Post/Post.vert}, work here too.
     *
     * @param material the material (not null, alias created)
     * @return this pass
     */
    public FramePass fullscreen(Material material) {
        this.material = Objects.requireNonNull(material, "material");
        boundTextures = graph.getBoundTextures(material);
        disableDepth(material);
        return execute(context -> {
            applyBindings(context);
            if (preparation != null) {
                preparation.execute(context);
            }
            if (lights == null) {
                context.drawFullscreen(material);
            } else {
                context.drawFullscreen(material, lights.apply(context));
            }
        });
    }

    /**
     * Reads a texture through a parameter of the material given to
     * {@link #fullscreen(Material)}. In passes that share the material and do not
     * bind the parameter, it is not set.
     *
     * @param param the name of the material parameter (not null)
     * @param texture the texture to read (not null)
     * @return this pass
     */
    public FramePass texture(String param, FrameTexture texture) {
        requireMaterialParam(param);
        read(texture);
        textureBindings.add(new TextureBinding(param, texture));
        if (!boundTextures.params.contains(param)) {
            boundTextures.params.add(param);
        }
        return this;
    }

    /**
     * Sets a parameter of the material given to {@link #fullscreen(Material)} each
     * time this pass runs. This allows several passes to share a material. All of
     * them should then set the parameter, because the value stays until it is set
     * again.
     *
     * @param param the name of the material parameter (not null)
     * @param value the value (not null, alias created)
     * @return this pass
     */
    public FramePass param(String param, Object value) {
        requireMaterialParam(param);
        paramBindings.add(new ParamBinding(param, Objects.requireNonNull(value, param)));
        return this;
    }

    /**
     * Updates the material given to {@link #fullscreen(Material)} with values that are
     * different in every frame.
     *
     * @param preparation called right before the material is drawn (not null)
     * @return this pass
     */
    public FramePass prepare(PassExecutor preparation) {
        this.preparation = Objects.requireNonNull(preparation, "preparation");
        return this;
    }

    /**
     * Lets the objects of the scene that this pass draws read a texture. It is set on
     * all of them whose material definition has the parameter, and does not change the
     * others, whose shaders stay as they are. The value is gone when the pass ends.
     * If the application itself forces a value for the parameter with
     * {@link com.jme3.renderer.RenderManager#addForcedMatParam}, that value is used.
     *
     * @param param the name of a material parameter of the type Texture2D (not null)
     * @param texture the texture to read (not null)
     * @return this pass
     */
    public FramePass sceneTexture(String param, FrameTexture texture) {
        read(texture);
        return addSceneBinding(new MatParamOverride(VarType.Texture2D, param, null), texture);
    }

    /**
     * Sets a material parameter on the objects of the scene that this pass draws, like
     * {@link #sceneTexture(String, FrameTexture)}.
     *
     * @param param the name of the material parameter (not null)
     * @param type the type of the parameter in the material definitions. Parameters of
     *     another type are not changed. (not null)
     * @param value the value. Later changes to a mutable value are picked up. (not
     *     null, alias created)
     * @return this pass
     */
    public FramePass sceneParam(String param, VarType type, Object value) {
        return addSceneBinding(new MatParamOverride(type, param, Objects.requireNonNull(value, param)), null);
    }

    private FramePass addSceneBinding(MatParamOverride override, FrameTexture texture) {
        for (SceneBinding other : sceneBindings) {
            if (other.override.getName().equals(override.getName())) {
                throw error("sets the parameter '" + override.getName() + "' of the scene twice");
            }
        }
        sceneBindings.add(new SceneBinding(override, texture));
        return this;
    }

    /**
     * Provides lights to the material given to {@link #fullscreen(Material)}, for a
     * technique with a light mode.
     *
     * @param lights called each time this pass runs. Rendering may remove lights from
     *     the list it returns. (not null)
     * @return this pass
     */
    public FramePass lights(Function<PassContext, LightList> lights) {
        this.lights = Objects.requireNonNull(lights, "lights");
        return this;
    }

    /**
     * Returns the textures this pass uses.
     *
     * @return a new list
     */
    public List<Access> getAccesses() {
        return new ArrayList<>(accesses);
    }

    /** Tells whether the material given to {@link #fullscreen(Material)} has a parameter. */
    boolean hasMaterialParam(String param) {
        return material != null && material.getMaterialDef().getMaterialParam(param) != null;
    }

    private void requireMaterialParam(String param) {
        if (material == null) {
            throw error("call fullscreen() before setting the parameter '" + param + "'");
        }
        if (material.getMaterialDef().getMaterialParam(param) == null) {
            throw error("the material '" + material.getMaterialDef().getName()
                    + "' has no parameter '" + param + "'");
        }
    }

    private boolean bindsTexture(String param) {
        for (int i = 0; i < textureBindings.size(); i++) {
            if (textureBindings.get(i).param.equals(param)) {
                return true;
            }
        }
        return false;
    }

    private void applyBindings(PassContext context) {
        for (int i = 0; i < boundTextures.params.size(); i++) {
            String param = boundTextures.params.get(i);
            if (!bindsTexture(param) && material.getParam(param) != null) {
                material.clearParam(param);
            }
        }
        for (int i = 0; i < textureBindings.size(); i++) {
            TextureBinding binding = textureBindings.get(i);
            material.setTexture(binding.param, context.getTexture(binding.texture));
        }
        for (int i = 0; i < paramBindings.size(); i++) {
            ParamBinding binding = paramBindings.get(i);
            material.setParam(binding.param, binding.value);
        }
    }

    /**
     * Forces the parameters for the scene. Call {@link #removeSceneBindings} afterwards.
     */
    void applySceneBindings(PassContext context) {
        SafeArrayList<MatParamOverride> forced = context.renderManager.getForcedMatParams();
        int count = forced.size();
        for (int i = 0; i < sceneBindings.size(); i++) {
            SceneBinding binding = sceneBindings.get(i);
            // The application has the last word.
            if (binding.active || isForced(forced, count, binding.override.getName())) {
                continue;
            }
            if (binding.texture != null) {
                binding.override.setValue(context.getTexture(binding.texture));
            }
            context.renderManager.addForcedMatParam(binding.override);
            binding.active = true;
        }
    }

    void removeSceneBindings(PassContext context) {
        SafeArrayList<MatParamOverride> forced = context.renderManager.getForcedMatParams();
        for (int i = 0; i < sceneBindings.size(); i++) {
            SceneBinding binding = sceneBindings.get(i);
            // By identity, because the application may force an equal parameter.
            for (int j = forced.size() - 1; binding.active && j >= 0; j--) {
                if (forced.get(j) == binding.override) {
                    forced.remove(j);
                    break;
                }
            }
            binding.active = false;
        }
    }

    private static boolean isForced(SafeArrayList<MatParamOverride> forced, int count, String param) {
        for (int i = 0; i < count; i++) {
            if (forced.get(i).isEnabled() && forced.get(i).getName().equals(param)) {
                return true;
            }
        }
        return false;
    }

    private Usage targetUsage(FrameTexture texture) {
        return texture.desc.getFormat().isDepthFormat() ? Usage.DEPTH_TARGET : Usage.COLOR_TARGET;
    }

    private FramePass add(FrameTexture texture, Usage usage, LoadOp load, ColorRGBA clearColor) {
        Objects.requireNonNull(texture, "texture");
        for (Access access : accesses) {
            if (access.texture == texture) {
                throw error("'" + texture + "' is used twice");
            }
            if (usage == Usage.DEPTH_TARGET && access.usage == usage) {
                throw error("has two depth buffers, '" + access.texture + "' and '" + texture + "'");
            }
            if (usage != Usage.SAMPLED && access.isTarget()
                    && (access.texture.getWidth() != texture.getWidth()
                    || access.texture.getHeight() != texture.getHeight())) {
                throw error("renders to targets of different sizes: '" + access.texture + "' is "
                        + access.texture.desc + ", '" + texture + "' is " + texture.desc);
            }
        }
        if (usage != Usage.SAMPLED && texture.kind == FrameTexture.Kind.HISTORY_PREVIOUS) {
            throw error("cannot render to the previous frame's '" + texture.history.name + "'");
        }
        accesses.add(new Access(texture, usage, load, clearColor));
        return this;
    }

    /**
     * Tests whether this pass draws the scene with or next to its depth buffer. Such a
     * pass uses reversed depth if the graph does.
     */
    boolean drawsWithSceneDepth() {
        if (isFullscreen()) {
            return false;
        }
        boolean result = false;
        boolean draws = false;
        for (Access access : accesses) {
            draws |= access.isTarget();
            if (access.usage == Usage.DEPTH_TARGET && !access.texture.sceneDepth) {
                // Such as a shadow map
                return false;
            }
            result |= access.texture.sceneDepth;
        }
        // Without targets it draws to something of its own.
        return result && draws;
    }

    boolean isFullscreen() {
        return material != null;
    }

    FrameTexture firstTarget() {
        for (Access access : accesses) {
            if (access.isTarget()) {
                return access.texture;
            }
        }
        return null;
    }

    FrameGraphException error(String problem) {
        return new FrameGraphException("Pass '" + name + "' of " + owner + ": " + problem);
    }

    static void disableDepth(Material material) {
        RenderState state = material.getAdditionalRenderState();
        if (state.isDepthTest() || state.isDepthWrite()) {
            state.setDepthTest(false);
            state.setDepthWrite(false);
        }
    }

    @Override
    public String toString() {
        return name;
    }
}
