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
package com.jme3.post.technique;

import com.jme3.asset.AssetManager;
import com.jme3.light.LightList;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.raytracing.RayTracingWorld;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.technique.ProbeBatch;
import com.jme3.renderer.framegraph.technique.ProbeSource;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;

/**
 * Finds the surfaces around the light probes of global illumination by tracing rays:
 * <pre>
 * ProbeGlobalIllumination illumination = new ProbeGlobalIllumination();
 * illumination.setSource(new RayTracedProbeSource());
 * </pre>
 * Without ray tracing, the probes draw the scene as usual, so this needs no alternative.
 * <p>
 * The processor has nothing to draw then, however many objects there are, so
 * {@link com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination#setProbesPerFrame(int)}
 * can be much higher. More probes react faster to moving objects.
 * {@code setDrawCallsPerFrame} has no effect.
 * <p>
 * Animated models are seen in their current pose. Leaves have holes. Normal maps are left
 * out, and objects that {@link RayTracingWorld} does not know reflect no light.
 */
public class RayTracedProbeSource implements ProbeSource {

    /** Must match ProbeTrace.slang. */
    private static final int MAX_PROBES = 320;

    private final RayTracingWorlds worlds = new RayTracingWorlds();
    private final Vector4f[] probes = new Vector4f[MAX_PROBES];
    private final Geometry tiles = new Geometry("Probe tiles", createTiles());
    private final LightList noLights = new LightList(tiles);
    private Material material;

    /**
     * Creates the source.
     */
    public RayTracedProbeSource() {
        for (int i = 0; i < MAX_PROBES; i++) {
            probes[i] = new Vector4f();
        }
        tiles.setCullHint(Geometry.CullHint.Never);
    }

    /** Creates a square for each probe. The shader knows where it belongs. */
    private static Mesh createTiles() {
        float[] positions = new float[MAX_PROBES * 12];
        int[] indices = new int[MAX_PROBES * 6];
        for (int i = 0; i < MAX_PROBES; i++) {
            for (int j = 0; j < 4; j++) {
                positions[i * 12 + j * 3] = j == 1 || j == 2 ? 1f : 0f;
                positions[i * 12 + j * 3 + 1] = j / 2;
                positions[i * 12 + j * 3 + 2] = i;
            }
            int[] corners = {0, 1, 2, 0, 2, 3};
            for (int j = 0; j < 6; j++) {
                indices[i * 6 + j] = i * 4 + corners[j];
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, positions);
        mesh.setBuffer(Type.Index, 3, indices);
        mesh.updateBound();
        return mesh;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return RayTracingWorlds.isSupported(renderer) && renderer.getCaps().contains(Caps.BindlessTexture);
    }

    @Override
    public void initialize(AssetManager assetManager, RenderManager renderManager) {
        worlds.initialize(assetManager);
        material = new Material(assetManager, "Common/MatDefs/RayTracing/ProbeTrace.j3md");
        RenderState state = material.getAdditionalRenderState();
        state.setDepthTest(false);
        state.setDepthWrite(false);
        state.setFaceCullMode(RenderState.FaceCullMode.Off);
        tiles.setMaterial(material);
        tiles.updateGeometricState();
    }

    @Override
    public void build(FrameGraphBuilder builder, ProbeBatch batch) {
        if (batch.getCapacity() > MAX_PROBES) {
            throw new IllegalArgumentException("too many probes: " + batch.getCapacity());
        }
        RayTracingWorld world = worlds.get(builder);
        world.setSurfacesNeeded(true);
        FramePass pass = builder.addPass("Probe rays");
        for (FrameTexture target : batch.getTargets()) {
            pass.modify(target);
        }
        pass.execute(context -> trace(context, world, batch));
    }

    private void trace(PassContext context, RayTracingWorld world, ProbeBatch batch) {
        if (batch.size() == 0) {
            return;
        }
        for (int i = 0; i < MAX_PROBES; i++) {
            if (i < batch.size()) {
                Vector3f position = batch.getPosition(i);
                int column = batch.getX(i) / ProbeBatch.TILE_SIZE;
                int row = batch.getY(i) / ProbeBatch.TILE_SIZE;
                probes[i].set(position.x, position.y, position.z, column + row * 1024);
            } else {
                probes[i].w = -1f;
            }
        }
        material.setParam("Probes", probes);
        material.setVector3("TargetSize", new Vector3f((float) context.getWidth() / ProbeBatch.TILE_SIZE,
                (float) context.getHeight() / ProbeBatch.TILE_SIZE, 0f));
        material.setFloat("MaxDistance", batch.getMaxDistance());
        world.applySurfaces(material);
        // Not through the render manager, whose filters are meant for the scene.
        noLights.clear();
        material.render(tiles, noLights, context.getRenderManager());
    }

    @Override
    public void cleanup() {
        worlds.cleanup();
        material = null;
    }
}
