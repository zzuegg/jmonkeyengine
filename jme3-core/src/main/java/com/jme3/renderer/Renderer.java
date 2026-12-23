/*
 * Copyright (c) 2009-2024 jMonkeyEngine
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
package com.jme3.renderer;

import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.raytracing.RayTracingMesh;
import com.jme3.raytracing.RayTracingScene;
import com.jme3.renderer.opengl.GLFence;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.shader.Shader;
import com.jme3.shader.Shader.ShaderSource;
import com.jme3.system.AppSettings;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.TextureImage;
import com.jme3.texture.TextureTable;
import com.jme3.util.NativeObject;
import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.EnumSet;

/**
 * Responsible for taking rendering commands and
 * executing them on the underlying video hardware.
 *
 * @author Kirill Vainer
 */
public interface Renderer {

    /**
     * Detects available capabilities of the GPU.
     *
     * Must be called prior to any other Renderer methods.
     */
    public void initialize();

    /**
     * Gets the capabilities of the renderer.
     *
     * @return The capabilities of the renderer.
     */
    public EnumSet<Caps> getCaps();

    /**
     * Gets the limits of the renderer.
     *
     * @return The limits of the renderer.
     */
    public EnumMap<Limits, Integer> getLimits();

    /**
     * Finds how many samples per pixel a texture gets that is drawn to. Graphics cards don't
     * support every number, and it can depend on the format.
     *
     * @param format the format of the texture (not null)
     * @param samples the wanted number (&ge;1)
     * @return the number to use, 1 if the format can't have several
     */
    public default int getTextureSamples(Format format, int samples) {
        int result = samples;
        for (Limits limit : new Limits[]{Limits.FrameBufferSamples,
            format.isDepthFormat() ? Limits.DepthTextureSamples : Limits.ColorTextureSamples}) {
            Integer most = getLimits().get(limit);
            while (most != null && result > Math.max(1, most)) {
                result /= 2;
            }
        }
        return Math.max(1, result);
    }

    /**
     * Copies the render statistics.
     *
     * <p>The statistics allow tracking of how data
     * per frame, such as number of objects rendered, number of triangles, etc.
     * These are updated when the Renderer's methods are used, make sure
     * to call {@link Statistics#clearFrame() } at the appropriate time
     * to get accurate info per frame.
     *
     * @return a new instance
     */
    public Statistics getStatistics();

    /**
     * Invalidates the cached rendering state. Should be called after
     * the GL state was changed manually or through an external library.
     * <p>
     * The OpenGL renderer also immediately restores the states managed by
     * {@link RenderState} to OpenGL defaults, selects texture unit zero, and
     * binds the platform's default framebuffer for reading and drawing with
     * its configured sRGB write state. Previous external framebuffer bindings
     * are not preserved. Texture bindings are forgotten and rebound on use.
     * A main-framebuffer override remains configured, but is not selected or
     * allocated by this reset; select the intended target with
     * {@link #setFrameBuffer(FrameBuffer)} before resuming rendering.
     * <p>
     * Call this method on the rendering thread with the renderer's graphics
     * context current.
     */
    public void invalidateState();

    /**
     * Clears certain channels of the currently bound framebuffer.
     *
     * @param color True if to clear colors (RGBA)
     * @param depth True if to clear depth/z
     * @param stencil True if to clear stencil buffer (if available, otherwise
     * ignored)
     */
    public void clearBuffers(boolean color, boolean depth, boolean stencil);

    /**
     * Sets the background (aka clear) color.
     *
     * @param color The background color to set
     */
    public void setBackgroundColor(ColorRGBA color);

    /**
     * Applies the given {@link RenderState}, making the necessary
     * GL calls so that the state is applied.
     *
     * @param state the RenderState to apply
     */
    public void applyRenderState(RenderState state);

    /**
     * Sets the range of the depth values for objects. All rendered
     * objects will have their depth clamped to this range.
     *
     * @param start The range start
     * @param end The range end
     */
    public void setDepthRange(float start, float end);

    /**
     * Makes everything that follows work with a depth buffer that is 1 at the near
     * plane and 0 at the far plane. Together with a floating point depth buffer this
     * is far more precise in the distance.
     * <p>
     * While this is on, shaders must write clip coordinates with a z of w at the near
     * plane and 0 at the far plane. Everything else is converted: depth functions,
     * polygon offsets, the depth range and the value that clears the depth buffer are
     * still given as for an ordinary depth buffer. The stored depth is 1 minus the
     * ordinary one.
     * <p>
     * Applications use {@link com.jme3.renderer.framegraph.FrameGraph#setReversedDepth(boolean)},
     * or {@link RenderManager#setReversedDepth(boolean)}, which also takes care of the
     * matrices.
     *
     * @param reversed true for a reversed depth buffer (default is false)
     * @throws UnsupportedOperationException if this is turned on without
     *     {@link Caps#ReversedDepth}
     */
    public default void setReversedDepth(boolean reversed) {
        if (reversed) {
            throw new UnsupportedOperationException("This renderer does not support a reversed depth buffer");
        }
    }

    /**
     * Called when a new frame has been rendered.
     *
     * Currently, this will simply delete any OpenGL objects from the GPU
     * which have been garbage collected by the GC.
     */
    public void postFrame();

    /**
     * Sets the viewport location and resolution on the screen.
     *
     * @param x The x coordinate of the viewport
     * @param y The y coordinate of the viewport
     * @param width Width of the viewport
     * @param height Height of the viewport
     */
    public void setViewPort(int x, int y, int width, int height);

    /**
     * Specifies a clipping rectangle.
     * For all future rendering commands, no pixels will be allowed
     * to be rendered outside of the clip rectangle.
     *
     * @param x The x coordinate of the clip rect
     * @param y The y coordinate of the clip rect
     * @param width Width of the clip rect
     * @param height Height of the clip rect
     */
    public void setClipRect(int x, int y, int width, int height);

    /**
     * Clears the clipping rectangle set with
     * {@link #setClipRect(int, int, int, int) }.
     */
    public void clearClipRect();

    /**
     * Sets the shader to use for rendering.
     * If the shader has not been uploaded yet, it is compiled
     * and linked. If it has been uploaded, then the
     * uniform data is updated and the shader is set.
     *
     * @param shader The shader to use for rendering.
     */
    public void setShader(Shader shader);

    /**
     * Deletes a shader. This method also deletes
     * the attached shader sources.
     *
     * @param shader Shader to delete.
     * @see #deleteShaderSource(com.jme3.shader.Shader.ShaderSource)
     */
    public void deleteShader(Shader shader);

    /**
     * Deletes the provided shader source.
     *
     * @param source The ShaderSource to delete.
     */
    public void deleteShaderSource(ShaderSource source);

    /**
     * Copies contents from src to dst, scaling if necessary.
     * set copyDepth to false to only copy the color buffers.
     *
     * @param src the source FrameBuffer (unaffected)
     * @param dst the destination FrameBuffer (modified)
     * @param copyDepth true&rarr;copy depth info, false&rarr;don't copy it
     * @deprecated  Use {@link Renderer#copyFrameBuffer(com.jme3.texture.FrameBuffer,
     *     com.jme3.texture.FrameBuffer, boolean, boolean)}.
     */
    @Deprecated
    public void copyFrameBuffer(FrameBuffer src, FrameBuffer dst, boolean copyDepth);

    /**
     * Copies contents from src to dst, scaling if necessary.
     *
     * @param src the source FrameBuffer (unaffected)
     * @param dst the destination FrameBuffer (modified)
     * @param copyColor true&rarr;copy color info, false&rarr;don't copy it
     * @param copyDepth true&rarr;copy depth info, false&rarr;don't copy it
     */
    public void copyFrameBuffer(FrameBuffer src, FrameBuffer dst, boolean copyColor, boolean copyDepth);

    /**
     * Sets the framebuffer that will be drawn to.
     *
     * If the framebuffer has not been initialized yet, it will be created
     * and its render surfaces and attached textures will be allocated.
     *
     * @param fb The framebuffer to set
     */
    public void setFrameBuffer(FrameBuffer fb);

    /**
     * Sets the framebuffer that will be set instead of the main framebuffer
     * when a call to setFrameBuffer(null) is made.
     *
     * @param fb The framebuffer to override the main framebuffer.
     */
    public void setMainFrameBufferOverride(FrameBuffer fb);

    /**
     * Reads the pixels currently stored in the specified framebuffer
     * into the given ByteBuffer object.
     * Only color pixels are transferred, the format is RGBA with 8 bits
     * per component. The given byte buffer should have at least
     * fb.getWidth() * fb.getHeight() * 4 bytes remaining.
     * With gamma correction, the pixels of the main framebuffer are returned in
     * sRGB, as the screen shows them.
     *
     * @param fb The framebuffer to read from, or null for the main framebuffer
     * @param byteBuf The bytebuffer to transfer color data to
     */
    public void readFrameBuffer(FrameBuffer fb, ByteBuffer byteBuf);

    /**
     * Reads the pixels currently stored in the specified framebuffer
     * into the given ByteBuffer object.
     * Only color pixels are transferred, with the given format.
     * The given byte buffer should have at least
     * fb.getWidth() * fb.getHeight() * 4 bytes remaining.
     *
     * @param fb The framebuffer to read from
     * @param byteBuf The bytebuffer to transfer color data to
     * @param format the image format to use when reading the frameBuffer.
     */
    public void readFrameBufferWithFormat(FrameBuffer fb, ByteBuffer byteBuf, Image.Format format);

    /**
     * Creates an object that reads pixels without waiting for the graphics card.
     *
     * @return a new reader, or null if this renderer does not support it
     */
    public default PixelReader createPixelReader() {
        return null;
    }

    /**
     * Deletes a framebuffer and all attached renderbuffers.
     *
     * @param fb the FrameBuffer to be deleted
     */
    public void deleteFrameBuffer(FrameBuffer fb);

    /**
     * Assigns a Texture to the specified texture unit.
     *
     * @param unit the index of the texture unit (&ge;0)
     * @param tex the Texture to assign
     * @throws TextureUnitException if the texture unit doesn't exist
     */
    public void setTexture(int unit, Texture tex)
            throws TextureUnitException;
    
    /**
     * Assigns a TextureImage to the specified texture unit.
     * 
     * @param unit the index of the texture unit (&ge;0)
     * @param tex the texture image to assign
     * @throws TextureUnitException if the texture unit does not exist
     */
    public void setTextureImage(int unit, TextureImage tex) throws TextureUnitException;

    /**
     * Modifies the given Texture with the given Image.
     * The image will be put at x and y into the texture.
     *
     * NOTE: this is only supported for uncompressed 2D images without mipmaps.
     *
     * @param tex the Texture that will be modified
     * @param pixels the source Image data to copy data from
     * @param x the x position to put the image into the texture
     * @param y the y position to put the image into the texture
     */
    public void modifyTexture(Texture tex, Image pixels, int x, int y);

    /**
     * Deletes a texture from the GPU.
     *
     * @param image the texture to delete
     */
    public void deleteImage(Image image);

    /**
     * Uploads a vertex buffer to the GPU.
     *
     * @param vb The vertex buffer to upload
     */
    public void updateBufferData(VertexBuffer vb);

    /**
     * Uploads data of the buffer object on the GPU.
     *
     * @param bo the buffer object to upload.
     */
    public void updateShaderStorageBufferObjectData(BufferObject bo);

    /**
     * Uploads data of the buffer object on the GPU.
     *
     * @param bo the buffer object to upload.
     */
    public void updateUniformBufferObjectData(BufferObject bo);
    
    /**
     * Deletes a vertex buffer from the GPU.
     *
     * @param vb The vertex buffer to delete
     */
    public void deleteBuffer(VertexBuffer vb);

    /**
     * Deletes the buffer object from the GPU.
     *
     * @param bo the buffer object to delete.
     */
    public void deleteBuffer(BufferObject bo);

    /**
     * Renders <code>count</code> meshes, with the geometry data supplied and
     * per-instance data supplied.
     * The shader which is currently set with <code>setShader</code> is
     * responsible for transforming the input vertices into clip space
     * and shading it based on the given vertex attributes.
     * The integer variable gl_InstanceID can be used to access the current
     * instance of the mesh being rendered inside the vertex shader.
     * If the instance data is non-null, then it is submitted as a
     * per-instance vertex attribute to the shader.
     *
     * @param mesh The mesh to render
     * @param lod The LOD level to use, see {@link Mesh#setLodLevels(com.jme3.scene.VertexBuffer[]) }.
     * @param count Number of mesh instances to render
     * @param instanceData When count is greater than 1, these buffers provide
     *     the per-instance attributes.
     */
    public void renderMesh(Mesh mesh, int lod, int count, VertexBuffer[] instanceData);

    /**
     * Resets all previously used {@link NativeObject Native Objects} on this Renderer.
     * The state of the native objects is reset in such way, that using
     * them again will cause the renderer to reupload them.
     * Call this method when you know the GL context is going to shut down.
     *
     * @see NativeObject#resetObject()
     */
    public void resetGLObjects();

    /**
     * Deletes all previously used {@link NativeObject Native Objects} on this Renderer, and
     * then resets the native objects.
     *
     * @see #resetGLObjects()
     * @see NativeObject#deleteObject(java.lang.Object)
     */
    public void cleanup();

    /**
     * Sets the default anisotropic filter level for textures.
     *
     * <p>If the
     * {@link Texture#setAnisotropicFilter(int) texture anisotropic filter} is
     * set to 0, then the default level is used. Otherwise, if the texture level
     * is 1 or greater, then the texture's value overrides the default value.
     *
     * @param level The default anisotropic filter level to use. Default: 1.
     *
     * @throws IllegalArgumentException If level is less than 1.
     */
    public void setDefaultAnisotropicFilter(int level);

    /**
     * Sets the alpha to coverage state.
     *
     * <p>When alpha coverage and multi-sampling is enabled,
     * each pixel will contain alpha coverage in all
     * of its subsamples, which is then combined when
     * other future alpha-blended objects are rendered.</p>
     *
     * <p>Alpha-to-coverage is useful for rendering transparent objects
     * without having to worry about sorting them.
     * </p>
     *
     * @param value true to enable alpha coverage, otherwise false
     */
    public void setAlphaToCoverage(boolean value);

    /**
     * Specifies whether color values in the main framebuffer are in SRGB format.
     *
     * <p>If enabled, color values rendered to the main framebuffer undergo
     * linear -&gt; sRGB conversion.
     *
     * <p>This is identical to {@link FrameBuffer#setSrgb(boolean)} except it is toggled
     * for the main framebuffer instead of an offscreen buffer.
     *
     * <p>This should be set together with {@link Renderer#setLinearizeSrgbImages(boolean)}
     *
     * <p>As a shorthand, the user can set {@link AppSettings#setGammaCorrection(boolean)} to true
     * to toggle both {@link Renderer#setLinearizeSrgbImages(boolean)} and
     * {@link Renderer#setMainFrameBufferSrgb(boolean)} if the
     * {@link Caps#Srgb} and {@link Caps#SrgbWriteControl} capabilities are
     * supported by the GPU.
     *
     * @param srgb true for sRGB colorspace, false for linear colorspace
     * @throws RendererException If the GPU hardware does not support sRGB.
     *
     * @see FrameBuffer#setSrgb(boolean)
     * @see Caps#Srgb
     * @see Caps#SrgbWriteControl
     */
    public void setMainFrameBufferSrgb(boolean srgb);

    /**
     * If enabled, all {@link Image images} with the
     * {@link Image#setColorSpace(com.jme3.texture.image.ColorSpace) sRGB flag}
     * set shall undergo an sRGB to linear RGB color conversion when read by a shader.
     *
     * <p>The conversion is performed for the following formats:
     *  - {@link com.jme3.texture.Image.Format#RGB8}
     *  - {@link com.jme3.texture.Image.Format#RGBA8}
     *  - {@link com.jme3.texture.Image.Format#Luminance8}
     *  - {@link com.jme3.texture.Image.Format#Luminance8Alpha8}
     *  - {@link com.jme3.texture.Image.Format#DXT1}
     *  - {@link com.jme3.texture.Image.Format#DXT1A}
     *  - {@link com.jme3.texture.Image.Format#DXT3}
     *  - {@link com.jme3.texture.Image.Format#DXT5}
     *
     * <p>For all other formats, no conversion is performed.
     *
     * <p>If this option is toggled at runtime, textures must be reloaded for the change to take effect.
     *
     * @param linearize If sRGB images undergo sRGB -&gt; linear conversion prior to rendering.
     * @throws RendererException If the GPU hardware does not support sRGB.
     *
     * @see Caps#Srgb
     */
    public void setLinearizeSrgbImages(boolean linearize);

    /**
     * Generates a pool of gpu queries meant to use as profiling tasks.
     *
     * @param numTasks the number of task ids to generate
     * @return an array of tasks ids.
     */
    public int[] generateProfilingTasks(int numTasks);

    /**
     * Starts a time profiling task on the GPU.
     * This will profile all operations called between startProfiling and stopProfiling
     *
     * @param taskId the id of the task to start profiling.
     */
    public void startProfiling(int taskId);

    /**
     * Will stop the last profiling task started with startProfiling.
     */
    public void stopProfiling();

    /**
     * Returns the time in nanoseconds elapsed for the task with the given id.
     * Note that the result may not be available right after stopProfiling has been called.
     * You need to check if the result is available with isTaskResultAvailable.
     * Availability depends on queued GPU work. Check isTaskResultAvailable before reading
     * even on later frames; an unconditional read can stall the calling thread.
     *
     * @param taskId the id of the task given by startProfiling.
     * @return the time in nanosecond of the profiling task with the given id.
     */
    public long getProfilingTime(int taskId);

    /**
     * Checks if the profiling results are available.
     *
     * @param taskId the id of the task provided by startProfiling
     * @return true if the results of the task with the given task id are available.
     */
    public boolean isTaskResultAvailable(int taskId);

    /**
     * Reports whether the GPU timer clock became discontinuous since the previous check.
     * On GLES, reading this context-wide flag resets it. Coordinate checks between profiling
     * clients: check once before starting an interval, poll result availability, then check
     * again before consuming those results. If true, discard all completed and pending
     * timings from that interval and start a new interval. Affected values are invalid even
     * if their results became available before the check.
     * Desktop OpenGL timer queries do not expose a disjoint flag; an OpenGL renderer returns
     * false there. GLES renderers use the EXT_disjoint_timer_query disjoint state.
     * The default implementation returns false for renderers without a disjoint flag;
     * this does not imply support for GPU timer queries.
     *
     * @return true if a GPU timer discontinuity occurred since the previous check
     * @throws RendererException if GPU timer queries are unsupported by the current context
     */
    public default boolean isGpuTimingDisjoint() {
        return false;
    }

    /**
     * Gets the alpha to coverage state.
     *
     * @return true if alpha coverage is enabled, otherwise false
     */
    public boolean getAlphaToCoverage();

    /**
     * Gets the default anisotropic filter level for textures.
     *
     * @return the default filter level
     */
    public int getDefaultAnisotropicFilter();

    /**
     * Makes the video hardware choose more or less detailed mipmap levels for two-dimensional
     * textures and texture arrays. Pictures that are put together from several frames with
     * fewer pixels need the details that fit to the final size.
     *
     * <p>It changes neither textures that were drawn by the video hardware nor cube maps,
     * because shaders choose their levels on purpose. OpenGL ES does not support it, and
     * ignores the value.
     *
     * @param bias what is added to the level, from -4 (more details) to 3.9. Default: 0
     */
    public default void setTextureLodBias(float bias) {
    }

    /**
     * Returns what is added to the mipmap level of textures.
     *
     * @return the value set with {@link #setTextureLodBias(float)}, or 0 if the renderer does not support it
     */
    public default float getTextureLodBias() {
        return 0f;
    }

    /**
     * Determines the maximum allowed width for lines.
     *
     * @return the maximum width (in pixels)
     */
    public float getMaxLineWidth();

    /**
     * Tests whether images with the sRGB flag will be linearized when read by a
     * shader.
     *
     * @return true for linearization, false for no linearization
     */
    public boolean isLinearizeSrgbImages();

    /**
     * Tests whether colors rendered to the main framebuffer undergo
     * linear-to-sRGB conversion.
     *
     * @return true for conversion, false for no conversion
     */
    public boolean isMainFrameBufferSrgb();

    public default void popDebugGroup() {
     
    }

    public default void pushDebugGroup(String name) {
 
    }
    
    /**
     * Returns the current FrameBuffer that is being rendered to.
     * @return the FrameBuffer or null if rendering to the screen.
     */
    public FrameBuffer getCurrentFrameBuffer();

    public void setShaderStorageBufferObject(int bindingPoint, BufferObject bufferObject) ;
    public void setUniformBufferObject(int bindingPoint, BufferObject bufferObject) ;

    /**
     * Runs the compute stage of a shader. Uniforms, textures, images and buffer
     * blocks are set on the shader and on this renderer exactly as for a draw.
     * What the shader writes is visible to all later draws, copies and
     * dispatches, no explicit synchronization is needed.
     * <p>
     * Requires {@link Caps#ComputeShader}.
     *
     * @param shader the shader, which must have a compute stage (not null)
     * @param groupsX the number of work groups along X
     * @param groupsY the number of work groups along Y
     * @param groupsZ the number of work groups along Z
     */
    public default void dispatchCompute(Shader shader, int groupsX, int groupsY, int groupsZ) {
        throw new RendererException("Compute shaders are not supported by this renderer");
    }

    /**
     * Runs the ray generation stage of a shader once for each element of a grid.
     * Its rays run the other ray tracing stages. Resources work as for
     * {@link #dispatchCompute(Shader, int, int, int)}.
     * <p>
     * Hit shaders may trace rays themselves, but not from the hit shaders of
     * those rays. Some hardware doesn't even allow the first, so it is best to
     * trace all rays in the ray generation stage.
     * <p>
     * Requires {@link Caps#RayTracingPipeline}.
     *
     * @param shader the shader, which must have a ray generation stage (not null)
     * @param width the size of the grid along X
     * @param height the size of the grid along Y
     * @param depth the size of the grid along Z
     */
    public default void traceRays(Shader shader, int width, int height, int depth) {
        throw new RendererException("Ray tracing pipelines are not supported by this renderer");
    }

    /**
     * Builds everything in a scene that changed, so that rays can hit it. This
     * also happens when a shader uses a scene that needs an update, so calling
     * it is only useful to choose the time.
     * <p>
     * Requires {@link Caps#RayQuery}.
     *
     * @param scene the scene (not null)
     */
    public default void updateRayTracingScene(RayTracingScene scene) {
        throw new RendererException("Ray tracing is not supported by this renderer");
    }

    /**
     * Frees what the renderer created for a scene. The scene can be used again
     * afterwards.
     *
     * @param scene the scene (not null)
     */
    public default void deleteRayTracingScene(RayTracingScene scene) {
    }

    /**
     * Frees what the renderer created for tracing rays against a mesh.
     *
     * @param mesh the mesh (not null)
     */
    public default void deleteRayTracingMesh(RayTracingMesh mesh) {
    }

    /**
     * Frees what the renderer created for a texture table, but not its textures. The
     * table can be used again afterwards.
     *
     * @param table the table (not null)
     */
    public default void deleteTextureTable(TextureTable table) {
    }

    /**
     * Runs the compute stage of a shader, with the number of work groups taken
     * from a buffer, where an earlier shader can write it.
     * <p>
     * Requires {@link Caps#ComputeShader}.
     *
     * @param shader the shader, which must have a compute stage (not null)
     * @param arguments the buffer that holds the number of work groups along X, Y
     *     and Z as three integers (not null)
     * @param offset where they start in the buffer, in bytes, a multiple of 4
     * @see #dispatchCompute(Shader, int, int, int)
     */
    public default void dispatchComputeIndirect(Shader shader, BufferObject arguments, int offset) {
        throw new RendererException("Compute shaders are not supported by this renderer");
    }

    /**
     * Draws with the current shader and render state, with the number of
     * vertices taken from a buffer, where an earlier shader can write it. There
     * are no vertex attributes: the vertex shader reads what it needs from
     * buffers and textures, using the index of the vertex.
     * <p>
     * The buffer holds the arguments as integers. Without indices: the number of
     * vertices, the number of instances, 0, 0. With indices: the number of
     * indices, the number of instances, the first index, a number to add to each
     * index, 0.
     * <p>
     * Requires {@link Caps#ComputeShader}.
     *
     * @param mode how the vertices form primitives (not null, not Hybrid,
     *     LineLoop or Patch)
     * @param indices a buffer of 32-bit indices, or null to number the vertices
     *     from 0
     * @param arguments the buffer that holds the arguments (not null)
     * @param offset where they start in the buffer, in bytes, a multiple of 4
     */
    public default void drawIndirect(Mesh.Mode mode, BufferObject indices, BufferObject arguments, int offset) {
        throw new RendererException("Indirect drawing is not supported by this renderer");
    }

    /**
     * Draws with the current render state and shader, which must have a mesh
     * shader in place of the vertex shader. The number of work groups is taken
     * from a buffer, where an earlier shader can write it.
     * <p>
     * The buffer holds three integers, the number of work groups along each
     * axis. No axis can have more than 65535, and all together not more than
     * 2<sup>22</sup>. If the shader has a task shader, this is the number of its
     * work groups.
     * <p>
     * Requires {@link Caps#MeshShader}.
     *
     * @param arguments the buffer that holds the arguments (not null)
     * @param offset where they start in the buffer, in bytes, a multiple of 4
     */
    public default void drawMeshTasksIndirect(BufferObject arguments, int offset) {
        throw new RendererException("Mesh shaders are not supported by this renderer");
    }

    /**
     * Tells the renderer that the contents of a framebuffer are not needed
     * anymore, which saves memory bandwidth on some hardware. The contents are
     * undefined afterwards, until they are cleared or drawn again. This is a
     * hint that renderers may ignore.
     *
     * @param fb the framebuffer, or null for the main framebuffer
     * @param color true to discard all color targets
     * @param depth true to discard the depth and stencil target
     */
    public default void invalidateFrameBuffer(FrameBuffer fb, boolean color, boolean depth) {
    }

    public void deleteFence(GLFence fence);

    /**
     * Registers a NativeObject to be cleaned up by this renderer.
     */
    public void registerNativeObject(NativeObject nativeObject);

    public default Format getBestColorTargetFormat(boolean floatingPoint) {
        return getBestColorTargetFormat(floatingPoint, true, false);
    }

    /**
     * Returns the best color target format based on the requested properties and renderer capabilities.
     *
     * @param floatingPoint true if a floating point format is required.
     * @param highPrecision true if high precision (e.g. 16-bit or 32-bit) is preferred over packed formats.
     * @param withAlpha true if an alpha channel is required.
     * @return the best matching Image.Format.
     */
    public default Format getBestColorTargetFormat(boolean floatingPoint, boolean highPrecision, boolean withAlpha) {
        return getBestColorTargetFormat(floatingPoint, highPrecision, withAlpha, true);
    }

    /**
     * Returns the best color target format based on the requested properties and renderer capabilities.
     *
     * @param floatingPoint true if a floating point format is required.
     * @param highPrecision true if high precision (e.g. 16-bit or 32-bit) is preferred over packed formats.
     * @param withAlpha true if an alpha channel is required.
     * @param supportPackedFloat true if packed float formats (e.g. RGB111110F) are allowed.
     * @return the best matching Image.Format.
     */
    public default Format getBestColorTargetFormat(boolean floatingPoint, boolean highPrecision, boolean withAlpha, boolean supportPackedFloat) {
        if (!floatingPoint) {
            return Format.RGBA8;
        }

        if (!highPrecision && !withAlpha) {
            if (supportPackedFloat && getCaps().contains(Caps.PackedFloatTexture)
                    && getCaps().contains(Caps.PackedFloatColorBuffer)) {
                return Format.RGB111110F;
            }
        }

        if (withAlpha) {
            if (getCaps().contains(Caps.HalfFloatTexture)
                    && getCaps().contains(Caps.HalfFloatColorBufferRGBA)) {
                return Format.RGBA16F;
            }
        } else {
            if (getCaps().contains(Caps.HalfFloatTexture)
                    && getCaps().contains(Caps.HalfFloatColorBufferRGB)) {
                return Format.RGB16F;
            } else if (getCaps().contains(Caps.HalfFloatTexture)
                    && getCaps().contains(Caps.HalfFloatColorBufferRGBA)) {
                return Format.RGBA16F;
            } else if (supportPackedFloat && getCaps().contains(Caps.PackedFloatTexture)
                    && getCaps().contains(Caps.PackedFloatColorBuffer)) {
                return Format.RGB111110F;
            } 
        }

        return Format.RGBA8;
    }

    public default Format getBestDepthTargetFormat() {
        return getBestDepthTargetFormat(false, false, false);
    }

    public default Format getBestDepthTargetFormat(boolean floatingPoint, boolean highPrecision, boolean withStencil) {
        if (withStencil) {
            if (getCaps().contains(Caps.PackedDepthStencilBuffer)) {
                return Format.Depth24Stencil8;
            }
        } else {
            if (floatingPoint && getCaps().contains(Caps.FloatDepthBuffer)) {
                return Format.Depth32F;
            }
            if (highPrecision) {
                if (getCaps().contains(Caps.Depth32)) {
                    return Format.Depth32;
                }
                if (getCaps().contains(Caps.FloatDepthBuffer)) {
                    return Format.Depth32F;
                }
            }
            if (getCaps().contains(Caps.Depth24)) {
                return Format.Depth24;
            }
        }

        return Format.Depth;
    }
}
