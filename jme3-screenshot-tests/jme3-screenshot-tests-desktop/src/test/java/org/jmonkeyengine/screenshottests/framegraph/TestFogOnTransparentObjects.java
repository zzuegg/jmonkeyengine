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
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.TechniqueDef.LightMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.VolumetricLight;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Limits;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.shader.Shader.ShaderType;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Compares transparent objects in fog with what they must look like. That follows from the
 * same picture without the object, and with an opaque one in its place.
 */
@Tag("integration")
class TestFogOnTransparentObjects {

    private static final int WIDTH = 240;
    private static final int HEIGHT = 136;
    /** The fog needs some frames to settle. */
    private static final int FRAMES = 12;
    private static final float ALPHA = 0.4f;
    private static final float[] COLOR = {1f, 0.5f, 0.25f};

    private Geometry pane;

    private Material createMaterial(SimpleApplication app, String definition, float brightness, float alpha) {
        Material material = new Material(app.getAssetManager(), definition);
        ColorRGBA color = new ColorRGBA(brightness * COLOR[0], brightness * COLOR[1],
                brightness * COLOR[2], alpha);
        if (definition.contains("Particle")) {
            // Particles have their colors in the mesh.
            float[] colors = new float[pane.getVertexCount() * 4];
            for (int i = 0; i < colors.length; i++) {
                colors[i] = color.toArray(null)[i % 4];
            }
            pane.getMesh().setBuffer(VertexBuffer.Type.Color, 4, colors);
        } else if (definition.contains("PBR")) {
            material.setColor("BaseColor", color);
            material.setFloat("Metallic", 0f);
            material.setFloat("Roughness", 0.7f);
        } else if (definition.contains("Lighting")) {
            material.setBoolean("UseMaterialColors", true);
            material.setColor("Diffuse", color);
            material.setColor("Ambient", color);
        } else {
            material.setColor("Color", color);
        }
        return material;
    }

    private void show(Material material, BlendMode mode) {
        if (mode != BlendMode.AlphaAdditive || !material.getMaterialDef().getAssetName().contains("Particle")) {
            // Particles have this mode without setting it.
            material.getAdditionalRenderState().setBlendMode(mode);
        }
        material.getAdditionalRenderState().setDepthWrite(mode == BlendMode.Off);
        pane.setMaterial(material);
        pane.setQueueBucket(mode == BlendMode.Off ? Bucket.Opaque : Bucket.Transparent);
    }

    private void createScene(SimpleApplication app, boolean parallel) {
        VolumetricLight fog = new VolumetricLight();
        fog.setDensity(0.04f);
        FrameGraph graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.VOLUMETRICS, fog);
        app.getViewPort().setPipeline(graph);
        app.getViewPort().setBackgroundColor(new ColorRGBA(0.5f, 0.6f, 0.8f, 1f));
        if (parallel) {
            app.getCamera().setParallelProjection(true);
            app.getCamera().setFrustum(-20f, 200f, -8f, 8f, 4.5f, -4.5f);
        } else {
            app.getCamera().setFrustumPerspective(50f, (float) WIDTH / HEIGHT, 0.1f, 500f);
        }
        app.getCamera().setLocation(new Vector3f(0f, 1f, 10f));
        app.getCamera().lookAt(new Vector3f(0f, 1f, 0f), Vector3f.UNIT_Y);
        app.getRootNode().addLight(new AmbientLight(new ColorRGBA(0.3f, 0.3f, 0.3f, 1f)));
        app.getRootNode().addLight(new DirectionalLight(new Vector3f(-0.3f, -1f, -0.6f).normalizeLocal(),
                new ColorRGBA(0.7f, 0.7f, 0.7f, 1f)));
        app.getRootNode().addLight(new PointLight(new Vector3f(2f, 3f, 3f), new ColorRGBA(2f, 2f, 2f, 1f), 20f));
        Geometry wall = new Geometry("Wall", new Box(6f, 3f, 0.5f));
        wall.setMaterial(createMaterial(app, "Common/MatDefs/Misc/Unshaded.j3md", 1f, 1f));
        wall.setLocalTranslation(3f, 0f, -25f);
        app.getRootNode().attachChild(wall);
        // Reaches from close to the camera into the distance.
        pane = new Geometry("Pane", new Box(0.05f, 2f, 9f));
        pane.setLocalTranslation(0f, 1f, -3f);
        pane.rotate(0f, 0.6f, 0f);
        app.getRootNode().attachChild(pane);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Unshaded", "Unshaded dark", "Unshaded parallel", "Unshaded right half",
        "Unshaded reversed", "Unshaded parallel reversed", "Lighting", "Lighting MultiPass", "PBR", "PBR MultiPass",
        "Particle"})
    void matchesOpaqueObjects(String variant) throws Exception {
        check(variant, false);
    }

    /** The same shaders in the language that is used without the Slang compiler. */
    @ParameterizedTest
    @ValueSource(strings = {"Unshaded", "Unshaded reversed", "Lighting", "Lighting MultiPass", "PBR", "PBR MultiPass",
        "Particle"})
    void matchesOpaqueObjectsInGlsl(String variant) throws Exception {
        check(variant, true);
    }

    private void check(String variant, boolean glsl) throws Exception {
        String definition = "Common/MatDefs/"
                + (variant.startsWith("Particle") ? "Misc/Particle.j3md" : variant.startsWith("PBR") ? "Light/PBRLighting.j3md"
                        : variant.startsWith("Lighting") ? "Light/Lighting.j3md" : "Misc/Unshaded.j3md");
        String unshaded = "Common/MatDefs/Misc/Unshaded.j3md";
        // Further light passes always multiply with alpha, so other modes have no simple result.
        BlendMode[] modes = variant.endsWith("MultiPass")
                ? new BlendMode[]{BlendMode.Alpha, BlendMode.AlphaAdditive}
                : new BlendMode[]{BlendMode.Alpha, BlendMode.Additive, BlendMode.AlphaAdditive,
                    BlendMode.PremultAlpha, BlendMode.Modulate, BlendMode.ModulateX2, BlendMode.Screen};
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> pane.removeFromParent());
        steps.add(app -> {
            app.getRootNode().attachChild(pane);
            show(createMaterial(app, unshaded, 0f, 1f), BlendMode.Off);
        });
        steps.add(app -> show(createMaterial(app, unshaded, 1f, 1f), BlendMode.Off));
        steps.add(app -> show(createMaterial(app, definition, 1f, 1f), BlendMode.Off));
        for (BlendMode mode : modes) {
            steps.add(app -> show(createMaterial(app, definition, 1f, ALPHA), mode));
        }
        List<Consumer<SimpleApplication>> frames = new ArrayList<>();
        for (Consumer<SimpleApplication> step : steps) {
            frames.add(step);
            for (int i = 1; i < FRAMES; i++) {
                frames.add(app -> { });
            }
        }
        List<Frame> results = new ArrayList<>();
        int[] next = new int[1];
        String[] language = new String[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            if (glsl) {
                app.getRenderer().getCaps().remove(Caps.Slang);
            } else {
                Assumptions.assumeTrue(app.getRenderer().getCaps().contains(Caps.Slang));
            }
            app.getRenderManager().setPreferredLightMode(
                    variant.endsWith("MultiPass") ? LightMode.MultiPass : LightMode.SinglePass);
            app.getRenderManager().setSinglePassLightBatchSize(variant.equals("PBR MultiPass") ? 1 : 4);
            createScene(app, variant.contains("parallel"));
            if (variant.endsWith("reversed")) {
                ((FrameGraph) app.getViewPort().getPipeline()).setReversedDepth(true);
                // Otherwise the test would repeat the one with ordinary depth.
                assertTrue(app.getRenderer().getCaps().contains(Caps.ReversedDepth));
            }
            if (variant.endsWith("dark")) {
                app.getRootNode().getLocalLightList().clear();
            }
            if (variant.endsWith("half")) {
                app.getCamera().setViewPort(0.5f, 1f, 0f, 1f);
            }
        }, frames, frame -> {
            if (next[0] == steps.size() * FRAMES - 1) {
                language[0] = String.valueOf(pane.getMaterial().getActiveTechnique().getDef()
                        .getShaderProgramLanguage(ShaderType.Fragment));
            }
            if (++next[0] % FRAMES == 0) {
                results.add(frame);
            }
        });

        // The picture alone would not tell if the other language was used.
        assertEquals(glsl, !language[0].contains("Slang"), language[0]);

        Frame empty = results.get(0);
        Frame black = results.get(1);
        Frame white = results.get(2);
        Frame solid = results.get(3);
        StringBuilder problems = new StringBuilder();
        for (int m = 0; m < modes.length; m++) {
            boolean multiplies = modes[m] == BlendMode.Modulate || modes[m] == BlendMode.ModulateX2;
            // In lit fog, the shader has to guess how bright it is behind these. It takes 1 for
            // those that multiply, but the scene has about half of that.
            boolean approximate = modes[m] == BlendMode.Screen || multiplies && !variant.endsWith("dark");
            if ((multiplies || approximate) && !definition.equals(unshaded)) {
                continue;
            }
            Frame frame = results.get(4 + m);
            double sum = 0;
            double worst = 0;
            double effect = 0;
            int count = 0;
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    float through = white.get(x, y, 0) - black.get(x, y, 0);
                    if (through < 0.02f) {
                        // The pane is not here.
                        continue;
                    }
                    for (int c = 0; c < 3; c++) {
                        float behind = empty.get(x, y, c);
                        float own = solid.get(x, y, c) - black.get(x, y, c);
                        float expected;
                        switch (modes[m]) {
                            case Alpha:
                                expected = ALPHA * solid.get(x, y, c) + (1f - ALPHA) * behind;
                                break;
                            case Additive:
                                expected = behind + own;
                                break;
                            case AlphaAdditive:
                                expected = behind + ALPHA * own;
                                break;
                            case PremultAlpha:
                                expected = own + ALPHA * black.get(x, y, c) + (1f - ALPHA) * behind;
                                break;
                            case Modulate:
                                // Only the light from behind the pane is multiplied, not that of the fog.
                                expected = COLOR[c] * (behind - black.get(x, y, c)) + black.get(x, y, c);
                                break;
                            case ModulateX2:
                                expected = 2f * COLOR[c] * (behind - black.get(x, y, c)) + black.get(x, y, c);
                                break;
                            default:
                                expected = own + (1f - COLOR[c]) * (behind - black.get(x, y, c)) + black.get(x, y, c);
                                break;
                        }
                        double error = Math.abs(frame.get(x, y, c) - expected);
                        sum += error;
                        worst = Math.max(worst, error);
                        effect += Math.abs(expected - behind);
                        count++;
                    }
                }
            }
            String name = "fog-on-" + variant.replace(' ', '-') + (glsl ? "-glsl-" : "-") + modes[m];
            frame.saveUnchecked(name, 1f);
            String result = String.format("fog on %s: error %.4f, at most %.4f, effect %.4f, %d values%n", name,
                    sum / count, worst, effect / count, count);
            System.out.print(result);
            if (!(count > 6000 && effect / count > 0.005 && sum / count < (approximate ? 0.08 : 0.004)
                    && worst < (approximate ? 0.2 : 0.04))) {
                problems.append(result);
            }
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** Without a free texture unit, objects stay visible, but have no fog in front of them. */
    @Test
    void leavesFogOutWithoutFreeTextureUnit() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> pane.removeFromParent());
        for (int i = 1; i < FRAMES; i++) {
            steps.add(app -> { });
        }
        steps.add(app -> {
            app.getRootNode().attachChild(pane);
            show(createMaterial(app, "Common/MatDefs/Misc/Unshaded.j3md", 1f, ALPHA), BlendMode.Alpha);
            app.getRenderer().getLimits().put(Limits.FragmentTextureUnits, 0);
        });
        for (int i = 1; i < FRAMES; i++) {
            steps.add(app -> { });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> createScene(app, false), steps);
        Frame empty = frames.get(FRAMES - 1);
        Frame frame = frames.get(2 * FRAMES - 1);
        int count = 0;
        double worst = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                float behind = empty.get(x, y, 0);
                float result = frame.get(x, y, 0);
                if (Math.abs(result - behind) > 0.02f) {
                    count++;
                    worst = Math.max(worst, Math.abs(result - (ALPHA + (1f - ALPHA) * behind)));
                }
            }
        }
        String result = String.format("fog on object without free texture unit: at most %.4f, %d pixels%n",
                worst, count);
        System.out.print(result);
        assertTrue(count > 6000 && worst < 0.01, result);
    }
}
