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
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.FftBloom;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.util.SkyFactory;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Renders a scene with bright lights, for a visual review of the effects. */
@Tag("integration")
class TestEffectsInScene {

    private FrameGraph graph;

    private void setUp(SimpleApplication app) {
        app.getCamera().setLocation(new Vector3f(0f, 2.2f, 9f));
        app.getCamera().lookAt(new Vector3f(0f, 1.2f, 0f), Vector3f.UNIT_Y);
        app.getRootNode().addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1f).normalizeLocal(),
                ColorRGBA.White.mult(1.5f)));
        app.getRootNode().addLight(new AmbientLight(ColorRGBA.White.mult(0.15f)));
        app.getRootNode().attachChild(SkyFactory.createSky(app.getAssetManager(), "Textures/Sky/Path.hdr",
                SkyFactory.EnvMapType.EquirectMap));

        add(app, new Geometry("Floor", new Box(8f, 0.1f, 8f)), new ColorRGBA(0.3f, 0.3f, 0.32f, 1f), false, 0f, -0.1f, 0f);
        for (int i = 0; i < 6; i++) {
            float x = i * 1.6f - 4f;
            ColorRGBA color = hue(i / 6f);
            add(app, new Geometry("Ball", new Sphere(24, 32, 0.6f)), color, false, x, 0.6f, 0f);
            add(app, new Geometry("Lamp", new Sphere(16, 16, 0.12f)), color.mult(60f).setAlpha(1f), true, x, 2f, 0.5f);
        }
        add(app, new Geometry("Tube", new Box(2.5f, 0.03f, 0.03f)), new ColorRGBA(8f, 14f, 30f, 1f), true, 0f, 3.2f, -1f);
        graph = new FrameGraph(app.getAssetManager());
        app.getViewPort().setPipeline(graph);
    }

    private static ColorRGBA hue(float h) {
        return new ColorRGBA(0.5f + 0.5f * FastMath.cos(FastMath.TWO_PI * h),
                0.5f + 0.5f * FastMath.cos(FastMath.TWO_PI * (h - 0.333f)),
                0.5f + 0.5f * FastMath.cos(FastMath.TWO_PI * (h - 0.667f)), 1f);
    }

    private static void add(SimpleApplication app, Geometry geometry, ColorRGBA color, boolean glows,
            float x, float y, float z) {
        Material material;
        if (glows) {
            material = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
            material.setColor("Color", color);
        } else {
            material = new Material(app.getAssetManager(), "Common/MatDefs/Light/Lighting.j3md");
            material.setBoolean("UseMaterialColors", true);
            material.setColor("Diffuse", color);
            material.setColor("Ambient", color);
            material.setColor("Specular", ColorRGBA.White);
            material.setFloat("Shininess", 60f);
        }
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        app.getRootNode().attachChild(geometry);
    }

    @Test
    void effects() throws Exception {
        List<String> names = List.of("none", "mip", "fft", "aces", "neutral", "clamp");
        List<Consumer<SimpleApplication>> steps = List.of(
                app -> graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping()),
                app -> graph.setTechnique(RenderSlots.BLOOM, new MipBloom()),
                app -> graph.setTechnique(RenderSlots.BLOOM, new FftBloom(), new MipBloom()),
                app -> graph.getTechnique(ToneMapping.class).setCurve(ToneMapping.Curve.ACES),
                app -> graph.getTechnique(ToneMapping.class).setCurve(ToneMapping.Curve.NEUTRAL),
                app -> graph.getTechnique(ToneMapping.class).setCurve(ToneMapping.Curve.CLAMP));
        List<Frame> frames = HdrRenderer.render(960, 540, this::setUp, steps);
        for (int i = 0; i < names.size(); i++) {
            Frame frame = frames.get(i);
            frame.save("scene-" + names.get(i), 1f);
            for (float value : frame.rgba) {
                assertTrue(value >= 0f && value <= 1.001f, names.get(i) + " has the value " + value);
            }
        }
    }
}
