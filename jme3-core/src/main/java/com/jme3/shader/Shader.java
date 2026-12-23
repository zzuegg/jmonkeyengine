/*
 * Copyright (c) 2009-2023 jMonkeyEngine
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
package com.jme3.shader;

import com.jme3.renderer.Renderer;
import com.jme3.scene.VertexBuffer;
import com.jme3.util.IntMap;
import com.jme3.util.IntMap.Entry;
import com.jme3.util.ListMap;
import com.jme3.util.NativeObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

public final class Shader extends NativeObject {

    /**
     * A list of all shader sources currently attached.
     */
    private final ArrayList<ShaderSource> shaderSourceList;

    /**
     * Maps uniform name to the uniform variable.
     */
    private final ListMap<String, Uniform> uniforms;

    /**
     * The uniforms by the index of their {@link UniformName}, as far as they were
     * looked up that way.
     */
    private Uniform[] uniformsByIndex = new Uniform[0];

    /**
     * Maps storage block name to the buffer block variables.
     */
    private final ListMap<String, ShaderBufferBlock> bufferBlocks;

    /**
     * Blocks that hold the plain uniforms. Empty if the uniforms are set one by
     * one.
     */
    private UniformBlock[] uniformBlocks = new UniformBlock[0];

    /**
     * Uniforms bound to {@link UniformBinding}s.
     *
     * Managed by the {@link UniformBindingManager}.
     */
    private final ArrayList<Uniform> boundUniforms;

    /**
     * Maps attribute name to the location of the attribute in the shader.
     */
    private final IntMap<Attribute> attribs;

    /**
     * Type of shader. The shader will control the pipeline of its type.
     */
    public static enum ShaderType {

        /**
         * Control fragment rasterization. (e.g. color of pixel).
         */
        Fragment("frag"),
        /**
         * Control vertex processing. (e.g. transform of model to clip space)
         */
        Vertex("vert"),
        /**
         * Control geometry assembly. (e.g. compile a triangle list from input
         * data)
         */
        Geometry("geom"),
        /**
         * Controls tessellation factor (e.g. how often an input patch should be
         * subdivided)
         */
        TessellationControl("tsctrl"),
        /**
         * Controls tessellation transform (e.g. similar to the vertex shader, but
         * required to mix inputs manual)
         */
        TessellationEvaluation("tseval"),
        /**
         * General purpose computation, outside the graphics pipeline.
         */
        Compute("comp"),
        /**
         * Selects and amplifies the meshlets that a mesh shader will process.
         */
        Task("task"),
        /**
         * Generates the vertices and primitives of a meshlet, in place of the
         * vertex and geometry stages.
         */
        Mesh("mesh"),
        /**
         * Starts the rays of a ray tracing pipeline.
         */
        RayGeneration("rgen"),
        /**
         * Decides whether a ray accepts a candidate hit (e.g. alpha testing).
         */
        AnyHit("rahit"),
        /**
         * Runs for the closest hit of a ray.
         */
        ClosestHit("rchit"),
        /**
         * Runs for a ray that hits nothing.
         */
        Miss("rmiss"),
        /**
         * Intersects a ray with procedural geometry.
         */
        Intersection("rint"),
        /**
         * Can be called from the other ray tracing stages.
         */
        Callable("rcall");

        private String extension;

        public String getExtension() {
            return extension;
        }

        private ShaderType(String extension) {
            this.extension = extension;
        }
    }

    /**
     * Shader source describes a shader object in OpenGL. Each shader source
     * is assigned a certain pipeline which it controls (described by its type).
     */
    public static class ShaderSource extends NativeObject {

        /**
         * The language of a source that holds a SPIR-V module instead of text.
         *
         * @see #setByteCode(byte[])
         */
        public static final String SPIRV_LANGUAGE = "SpirV";

        ShaderType sourceType;
        String language;
        String name;
        String source;
        String defines;
        byte[] byteCode;
        String entryPoint = "main";
        int group;

        public ShaderSource(ShaderType type) {
            super();
            this.sourceType = type;
            if (type == null) {
                throw new IllegalArgumentException("The shader type must be specified");
            }
        }

        protected ShaderSource(ShaderSource ss) {
            super(ss.id);
            // No data needs to be copied.
            // (This is a destructible clone)
        }

        public ShaderSource() {
            super();
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }

        public ShaderType getType() {
            return sourceType;
        }

        public String getLanguage() {
            return language;
        }

        public void setLanguage(String language) {
            if (language == null) {
                throw new IllegalArgumentException("Shader language cannot be null");
            }
            this.language = language;
            setUpdateNeeded();
        }

        /**
         * Sets the text of this source. If the source held byte code, that is
         * dropped, and the language must be set again.
         *
         * @param source the source code (not null)
         */
        public void setSource(String source) {
            if (source == null) {
                throw new IllegalArgumentException("Shader source cannot be null");
            }
            this.source = source;
            if (byteCode != null) {
                // The language described the byte code that this text replaces.
                byteCode = null;
                language = null;
            }
            setUpdateNeeded();
        }

        public void setDefines(String defines) {
            if (defines == null) {
                throw new IllegalArgumentException("Shader defines cannot be null");
            }
            this.defines = defines;
            setUpdateNeeded();
        }

        public String getSource() {
            return source;
        }

        public String getDefines() {
            return defines;
        }

        /**
         * Sets a compiled SPIR-V module as the content of this source. A
         * source with byte code has no text, so {@link #getSource()} returns
         * null.
         *
         * @param byteCode the SPIR-V module (not null, not copied)
         */
        public void setByteCode(byte[] byteCode) {
            if (byteCode == null) {
                throw new IllegalArgumentException("Shader byte code cannot be null");
            }
            this.byteCode = byteCode;
            this.source = null;
            this.language = SPIRV_LANGUAGE;
            setUpdateNeeded();
        }

        /**
         * Returns the compiled SPIR-V module.
         *
         * @return the pre-existing array, or null if this source is text
         */
        public byte[] getByteCode() {
            return byteCode;
        }

        /**
         * Sets the name of the function where this stage starts.
         *
         * @param entryPoint the function name (not null, default="main")
         */
        public void setEntryPoint(String entryPoint) {
            if (entryPoint == null) {
                throw new IllegalArgumentException("Shader entry point cannot be null");
            }
            this.entryPoint = entryPoint;
            setUpdateNeeded();
        }

        /**
         * Returns the name of the function where this stage starts.
         *
         * @return the function name (not null)
         */
        public String getEntryPoint() {
            return entryPoint;
        }

        /**
         * Sets the number by which rays find this stage. Only for ray tracing: the
         * number of the hit group for closest-hit and any-hit shaders, or the index
         * that shaders pass to choose a miss or callable shader.
         *
         * @param group the number (not negative, default is how many sources of the
         *     same type were added to the shader before)
         */
        public void setGroup(int group) {
            if (group < 0) {
                throw new IllegalArgumentException("The group must not be negative: " + group);
            }
            this.group = group;
            setUpdateNeeded();
        }

        /**
         * Returns the number by which rays find this stage.
         *
         * @return the number (not negative)
         */
        public int getGroup() {
            return group;
        }

        @Override
        public long getUniqueId() {
            return ((long)OBJTYPE_SHADERSOURCE << 32) | (0xffffffffL & (long)id);
        }

        @Override
        public String toString() {
            String nameTxt = "";
            if (name != null)
                nameTxt = "name="+name+", ";
            if (defines != null)
                nameTxt += "defines, ";


            return getClass().getSimpleName() + "["+nameTxt+"type="
                                              + sourceType.name()+", language=" + language + "]";
        }

        @Override
        public void resetObject() {
            id = -1;
            setUpdateNeeded();
        }

        @Override
        public void deleteObject(Object rendererObject) {
            ((Renderer)rendererObject).deleteShaderSource(ShaderSource.this);
        }

        @Override
        public NativeObject createDestructableClone(){
            return new ShaderSource(ShaderSource.this);
        }
    }

    private int parameterChangeCount;

    /**
     * Creates a new shader, initialize() must be called
     * after this constructor for the shader to be usable.
     */
    public Shader() {
        super();
        shaderSourceList = new ArrayList<>();
        uniforms = new ListMap<>();
        bufferBlocks = new ListMap<>();
        attribs = new IntMap<>();
        boundUniforms = new ArrayList<>();
    }

    /**
     * Do not use this constructor. Used for destructible clones only.
     *
     * @param s (not null)
     */
    protected Shader(Shader s) {
        super(s.id);

        // Shader sources cannot be shared, therefore they must
        // be destroyed together with the parent shader.
        shaderSourceList = new ArrayList<ShaderSource>();
        for (ShaderSource source : s.shaderSourceList){
            shaderSourceList.add((ShaderSource) source.createDestructableClone());
        }

        uniforms = null;
        bufferBlocks = null;
        boundUniforms = null;
        attribs = null;
    }

    /**
     * Adds source code to a certain pipeline.
     *
     * @param type The pipeline to control
     * @param name a name for the new shader object
     * @param source The shader source code (in GLSL).
     * @param defines Preprocessor defines (placed at the beginning of the shader)
     * @param language The shader source language, currently accepted is GLSL###
     * where ### is the version, e.g. GLSL100 = GLSL 1.0, GLSL330 = GLSL 3.3, etc.
     */
    public void addSource(ShaderType type, String name, String source, String defines, String language){
        ShaderSource shaderSource = new ShaderSource(type);
        shaderSource.setSource(source);
        shaderSource.setName(name);
        shaderSource.setLanguage(language);
        if (defines != null) {
            shaderSource.setDefines(defines);
        }
        addSource(shaderSource);
    }

    private void addSource(ShaderSource shaderSource) {
        int group = 0;
        for (ShaderSource other : shaderSourceList) {
            if (other.sourceType == shaderSource.sourceType) {
                group++;
            }
        }
        addSource(shaderSource, group);
    }

    /**
     * Adds a stage of a ray tracing shader, which can have several of the same type.
     *
     * @param shaderSource the source (not null, alias created)
     * @param group the number by which rays find it, see {@link ShaderSource#setGroup(int)}
     */
    public void addSource(ShaderSource shaderSource, int group) {
        shaderSource.setGroup(group);
        shaderSourceList.add(shaderSource);
        setUpdateNeeded();
    }

    /**
     * Adds a compiled SPIR-V module to a certain pipeline.
     *
     * @param type the pipeline to control
     * @param name a name for the new shader object
     * @param byteCode the SPIR-V module (not null, not copied)
     * @param entryPoint the function where the stage starts (not null)
     */
    public void addByteCode(ShaderType type, String name, byte[] byteCode, String entryPoint) {
        ShaderSource shaderSource = new ShaderSource(type);
        shaderSource.setName(name);
        shaderSource.setByteCode(byteCode);
        shaderSource.setEntryPoint(entryPoint);
        addSource(shaderSource);
    }

    public void addUniformBinding(UniformBinding binding){
        String uniformName = "g_" + binding.name();
        Uniform uniform = uniforms.get(uniformName);
        if (uniform == null) {
            uniform = new Uniform();
            uniform.name = uniformName;
            uniform.binding = binding;
            uniforms.put(uniformName, uniform);
            boundUniforms.add(uniform);
        }
    }

    public Uniform getUniform(String name){
        assert name.startsWith("m_") || name.startsWith("g_");
        Uniform uniform = uniforms.get(name);
        if (uniform == null){
            uniform = new Uniform();
            uniform.name = name;
            if (name.charAt(0) == 'm') {
                uniform.shader = this;
            }
            uniforms.put(name, uniform);
        }
        return uniform;
    }

    /**
     * Gets or creates a uniform. This is faster than {@link #getUniform(String)}.
     *
     * @param name the name of the uniform (not null)
     * @return the pre-existing or new instance (not null)
     */
    public Uniform getUniform(UniformName name) {
        int index = name.getIndex();
        Uniform uniform = index < uniformsByIndex.length ? uniformsByIndex[index] : null;
        if (uniform == null) {
            uniform = getUniform(name.getName());
            if (index >= uniformsByIndex.length) {
                uniformsByIndex = Arrays.copyOf(uniformsByIndex, index + 16);
            }
            uniformsByIndex[index] = uniform;
        }
        return uniform;
    }

    void parameterChanged() {
        parameterChangeCount++;
    }

    /**
     * Returns a number that is different after each change of a uniform for a
     * material parameter. For internal use: a material can test whether the
     * values that it has set are still there.
     *
     * @return the number of changes
     */
    public int getParameterChangeCount() {
        return parameterChangeCount;
    }

    /**
     * Gets or creates a buffer block by the name.
     *
     * @param name the buffer block's name.
     * @return the buffer block.
     */
    public ShaderBufferBlock getBufferBlock(final String name) {

        assert name.startsWith("m_");

        ShaderBufferBlock block = bufferBlocks.get(name);

        if (block == null) {
            block = new ShaderBufferBlock();
            block.name = name;
            bufferBlocks.put(name, block);
        }

        return block;
    }

    /**
     * Declares that the shader reads its plain uniforms from uniform blocks.
     *
     * @param layouts the layout of each block (not null)
     */
    public void setUniformBlocks(List<UniformBlockLayout> layouts) {
        uniformBlocks = new UniformBlock[layouts.size()];
        for (int i = 0; i < uniformBlocks.length; i++) {
            uniformBlocks[i] = new UniformBlock(layouts.get(i));
        }
    }

    /**
     * Returns the blocks that hold the plain uniforms.
     *
     * @return the pre-existing array, empty if uniforms are set one by one (not
     *     null, do not modify)
     */
    public UniformBlock[] getUniformBlocks() {
        return uniformBlocks;
    }

    public void removeUniform(String name){
        parameterChanged();
        Uniform uniform = uniforms.remove(name);
        for (int i = 0; i < uniformsByIndex.length; i++) {
            if (uniformsByIndex[i] == uniform) {
                uniformsByIndex[i] = null;
            }
        }
    }

    /**
     * Removes a buffer block by the name.
     *
     * @param name the buffer block's name.
     */
    public void removeBufferBlock(final String name){
        bufferBlocks.remove(name);
    }

    public Attribute getAttribute(VertexBuffer.Type attribType){
        int ordinal = attribType.ordinal();
        Attribute attrib = attribs.get(ordinal);
        if (attrib == null){
            attrib = new Attribute();
            attrib.name = attribType.name();
            attribs.put(ordinal, attrib);
        }
        return attrib;
    }

    public ListMap<String, Uniform> getUniformMap(){
        return uniforms;
    }

    /**
     * Get the buffer blocks map.
     *
     * @return the buffer blocks map.
     */
    public ListMap<String, ShaderBufferBlock> getBufferBlockMap() {
        return bufferBlocks;
    }

    public ArrayList<Uniform> getBoundUniforms() {
        return boundUniforms;
    }

    public Collection<ShaderSource> getSources(){
        return shaderSourceList;
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() +
                "[numSources=" + shaderSourceList.size() +
                ", numUniforms=" + uniforms.size() +
                ", numBufferBlocks=" + bufferBlocks.size() +
                ", shaderSources=" + getSources() + "]";
    }

    /**
     * Removes the "set-by-current-material" flag from all uniforms.
     * When a uniform is modified after this call, the flag shall
     * become "set-by-current-material".
     * A call to {@link #resetUniformsNotSetByCurrent() } will reset
     * all uniforms that do not have the "set-by-current-material" flag
     * to their default value (usually all zeroes or false).
     */
    public void clearUniformsSetByCurrentFlag() {
        int size = uniforms.size();
        for (int i = 0; i < size; i++) {
            Uniform u = uniforms.getValue(i);
            u.clearSetByCurrentMaterial();
        }
    }

    /**
     * Resets all uniforms that do not have the "set-by-current-material" flag
     * to their default value (usually all zeroes or false).
     * When a uniform is modified, that flag is set, to remove the flag,
     * use {@link #clearUniformsSetByCurrentFlag() }.
     */
    public void resetUniformsNotSetByCurrent() {
        int size = uniforms.size();
        for (int i = 0; i < size; i++) {
            Uniform u = uniforms.getValue(i);
            if (!u.isSetByCurrentMaterial()) {
                u.clearValue();
            }
        }
    }

    /**
     * Usually called when the shader itself changes or during any
     * time when the variable locations need to be refreshed.
     */
    public void resetLocations() {
        if (uniforms != null) {
            // NOTE: Shader sources will be reset separately from the shader itself.
            for (Uniform uniform : uniforms.values()) {
                uniform.reset(); // fixes issue with re-initialization
            }
        }
        if (bufferBlocks != null) {
            for (ShaderBufferBlock shaderBufferBlock : bufferBlocks.values()) {
                shaderBufferBlock.reset();
            }
        }
        if (uniformBlocks != null) {
            for (UniformBlock uniformBlock : uniformBlocks) {
                uniformBlock.setBindingPoint(-1);
            }
        }
        if (attribs != null) {
            for (Entry<Attribute> entry : attribs) {
                entry.getValue().location = ShaderVariable.LOC_UNKNOWN;
            }
        }
    }

    @Override
    public void setUpdateNeeded(){
        super.setUpdateNeeded();
        resetLocations();
    }

    /**
     * Called by the object manager to reset all object IDs. This causes
     * the shader to be reuploaded to the GPU in case the display was restarted.
     */
    @Override
    public void resetObject() {
        this.id = -1;
        for (ShaderSource source : shaderSourceList){
            source.resetObject();
        }
        setUpdateNeeded();
    }

    @Override
    public void deleteObject(Object rendererObject) {
        ((Renderer)rendererObject).deleteShader(this);
    }

    @Override
    public NativeObject createDestructableClone(){
        return new Shader(this);
    }

    @Override
    public long getUniqueId() {
        return ((long)OBJTYPE_SHADER << 32) | (0xffffffffL & (long)id);
    }
}
