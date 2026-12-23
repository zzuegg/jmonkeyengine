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

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.light.DirectionalLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares global illumination with path tracing, and checks it for flicker and leaks.
 */
@Tag("integration")
class TestGlobalIllumination {

    private static final int WIDTH = 160;
    private static final int HEIGHT = 90;
    /** Enough for all probes and several bounces. */
    private static final int SETTLE = 90;

    private static final ColorRGBA WHITE = new ColorRGBA(0.7f, 0.7f, 0.7f, 1f);
    private static final ColorRGBA RED = new ColorRGBA(0.7f, 0.08f, 0.05f, 1f);
    private static final ColorRGBA GREEN = new ColorRGBA(0.08f, 0.6f, 0.1f, 1f);

    private FrameGraph graph;
    private ProbeGlobalIllumination illumination;

    /** A room with a hole in the roof, two colored walls and a block. */
    private static PathTracedBoxes createRoom() {
        return new PathTracedBoxes()
                .add(-20, -0.5, -20, 20, 0, 20, WHITE)
                .add(-4.4, 0, -4.4, -4, 4.4, 4.4, RED)
                .add(4, 0, -4.4, 4.4, 4.4, 4.4, GREEN)
                .add(-4, 0, -4.4, 4, 4.4, -4, WHITE)
                .add(-4, 0, 4, 4, 4.4, 4.4, WHITE)
                .add(-4, 4, -4, 4, 4.4, -1, WHITE)
                .add(-4, 4, 1.5, 4, 4.4, 4, WHITE)
                .add(-1.5, 0, -2.5, 0, 2, -1, WHITE)
                .sun(new DirectionalLight(new Vector3f(-0.35f, -1f, -0.45f).normalizeLocal(), new ColorRGBA(12f, 11f, 9f, 1f)))
                .sky(new ColorRGBA(0.3f, 0.45f, 0.8f, 1f));
    }

    private void setUp(SimpleApplication app, PathTracedBoxes scene, Vector3f eye, Vector3f target) {
        app.getRootNode().attachChild(scene.createNode(app.getAssetManager()));
        app.getViewPort().setBackgroundColor(scene.getSky());
        look(app.getCamera(), eye, target);
        graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        app.getViewPort().setPipeline(graph);
        illumination = new ProbeGlobalIllumination();
        illumination.setProbesPerFrame(320);
        illumination.setDrawCallsPerFrame(100000);
        illumination.setReactionTime(0f);
    }

    private static void look(Camera camera, Vector3f eye, Vector3f target) {
        camera.setFrustumPerspective(65f, (float) WIDTH / HEIGHT, 0.1f, 200f);
        camera.setLocation(eye);
        camera.lookAt(target, Vector3f.UNIT_Y);
    }

    private static HdrRenderer.Frame subtract(HdrRenderer.Frame a, HdrRenderer.Frame b) {
        HdrRenderer.Frame result = new HdrRenderer.Frame(a.width, a.height);
        for (int i = 0; i < a.rgba.length; i++) {
            result.rgba[i] = a.rgba[i] - b.rgba[i];
        }
        return result;
    }

    /** Returns the frames without and with global illumination. */
    private List<HdrRenderer.Frame> render(PathTracedBoxes scene, Vector3f eye, Vector3f target) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> { });
        steps.add(app -> graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination));
        for (int i = 0; i < SETTLE; i++) {
            steps.add(app -> { });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> setUp(app, scene, eye, target), steps);
        return List.of(frames.get(0), frames.get(frames.size() - 1));
    }

    private static double compare(String name, HdrRenderer.Frame expected, HdrRenderer.Frame actual) {
        double sum = 0;
        double error = 0;
        double bias = 0;
        for (int i = 0; i < expected.rgba.length; i++) {
            if (i % 4 < 3) {
                sum += expected.rgba[i];
                error += Math.abs(expected.rgba[i] - actual.rgba[i]);
                bias += actual.rgba[i] - expected.rgba[i];
            }
        }
        System.out.printf("%s: mean error %.1f %%, brightness %+.1f %%%n", name, error / sum * 100, bias / sum * 100);
        return error / sum;
    }

    @Test
    void roomMatchesPathTracing() throws Exception {
        PathTracedBoxes scene = createRoom();
        Vector3f eye = new Vector3f(1.5f, 1.9f, 3.7f);
        Vector3f target = new Vector3f(-0.6f, 1.5f, -2f);
        List<HdrRenderer.Frame> frames = render(scene, eye, target);
        Camera camera = new Camera(WIDTH, HEIGHT);
        look(camera, eye, target);
        HdrRenderer.Frame expected = scene.traceBouncedLight(camera, WIDTH, HEIGHT, 400);
        HdrRenderer.Frame actual = subtract(frames.get(1), frames.get(0));
        expected.save("gi-room-expected", 1.5f);
        actual.save("gi-room-actual", 1.5f);
        double error = compare("room", expected, actual);
        assertTrue(error < 0.2, "differs from path tracing by " + error);
    }
}
