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
package org.jmonkeyengine.screenshottests.framegraph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.post.technique.Denoiser;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Gives the denoiser random zeros and ones, whose average is known. Needs no ray tracing, so
 * it runs with all renderers.
 */
@Tag("integration")
class TestDenoiser {

    private static final int SIZE = 128;

    /** Ones with a probability of 0.3 in the left half and 0.8 in the right one, swapped later. */
    private static final class Noise extends RenderTechnique {
        private final Denoiser denoiser = new Denoiser("Test", 24);
        private Material material;
        private boolean swapped;

        @Override
        protected void initialize(AssetManager assetManager, RenderManager renderManager) {
            material = new Material(assetManager, "DenoiserTest/Noise.j3md");
            denoiser.initialize(assetManager);
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
            FrameTexture noisy = builder.createTexture("Noise", TextureDesc.screen(Format.RGBA8));
            FrameHistory surface = denoiser.createSurface(builder);
            builder.addPass("Noise settings").keep().execute(context -> {
                material.setFloat("Seed", context.getFrame() % 1000);
                material.setBoolean("Swapped", swapped);
            });
            builder.addPass("Noise").write(noisy).write(surface.current()).fullscreen(material);
            builder.publish(FrameKeys.SCENE_COLOR, denoiser.build(builder, noisy, surface));
        }
    }

    @Test
    void findsTheAverageWithoutBlurringEdges() throws Exception {
        Noise noise = new Noise();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 44; i++) {
            boolean swapped = i >= 40;
            steps.add(app -> noise.swapped = swapped);
        }
        List<Frame> frames = HdrRenderer.render(SIZE, SIZE, app -> {
            FrameGraph graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.EFFECTS, noise);
            app.getViewPort().setPipeline(graph);
        }, steps);
        frames.get(0).save("denoiser-0", 1f);
        frames.get(39).save("denoiser-39", 1f);
        frames.get(43).save("denoiser-43", 1f);
        check(frames.get(0), 0.3, 0.8, 0.1, 20);
        check(frames.get(39), 0.3, 0.8, 0.03, 4);
        // Nothing may be left of the old picture after a few frames.
        check(frames.get(43), 0.8, 0.3, 0.1, 20);
    }

    /** Checks the average and the noise of both halves, except next to the edge between them. */
    private static void check(Frame frame, double left, double right, double maxNoise, int edge) {
        for (int half = 0; half < 2; half++) {
            int start = half == 0 ? 4 : SIZE / 2 + edge;
            int end = half == 0 ? SIZE / 2 - edge : SIZE - 4;
            double sum = 0;
            double squares = 0;
            int count = 0;
            for (int y = 4; y < SIZE - 4; y++) {
                for (int x = start; x < end; x++) {
                    double value = frame.get(x, y, 0);
                    sum += value;
                    squares += value * value;
                    count++;
                }
            }
            double mean = sum / count;
            double deviation = Math.sqrt(squares / count - mean * mean);
            System.out.println("SHADOWS rt denoiser " + mean + " " + deviation);
            assertEquals(half == 0 ? left : right, mean, 0.03);
            assertTrue(deviation < maxNoise, "Noise: " + deviation);
        }
    }
}
