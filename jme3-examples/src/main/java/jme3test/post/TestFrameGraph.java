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
package jme3test.post;

import com.jme3.app.SimpleApplication;
import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.AutoExposure;
import com.jme3.post.technique.FftBloom;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ToneMapping;
import com.jme3.post.technique.ToneMapping.Curve;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.util.SkyFactory;

/**
 * Swaps the techniques of a {@link FrameGraph} while it is running.
 */
public class TestFrameGraph extends SimpleApplication implements ActionListener {

    private FrameGraph graph;
    private BitmapText text;
    private int bloom = 2;

    public static void main(String[] args) {
        new TestFrameGraph().start();
    }

    @Override
    public void simpleInitApp() {
        graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
        graph.setTechnique(RenderSlots.BLOOM, new FftBloom(), new MipBloom());
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        viewPort.setPipeline(graph);

        createScene();
        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        inputManager.addMapping("bloom", new KeyTrigger(KeyInput.KEY_1));
        inputManager.addMapping("curve", new KeyTrigger(KeyInput.KEY_2));
        inputManager.addMapping("smooth", new KeyTrigger(KeyInput.KEY_3));
        inputManager.addMapping("exposure", new KeyTrigger(KeyInput.KEY_4));
        inputManager.addMapping("describe", new KeyTrigger(KeyInput.KEY_5));
        inputManager.addMapping("samples", new KeyTrigger(KeyInput.KEY_6));
        inputManager.addListener(this, "bloom", "curve", "smooth", "exposure", "describe", "samples");
        updateText();
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        switch (name) {
            case "bloom":
                bloom = (bloom + 1) % 3;
                if (bloom == 0) {
                    graph.setTechnique(RenderSlots.BLOOM, null);
                } else if (bloom == 1) {
                    graph.setTechnique(RenderSlots.BLOOM, new MipBloom());
                } else {
                    graph.setTechnique(RenderSlots.BLOOM, new FftBloom(), new MipBloom());
                }
                break;
            case "curve":
                ToneMapping toneMapping = graph.getTechnique(ToneMapping.class);
                Curve[] curves = Curve.values();
                toneMapping.setCurve(curves[(toneMapping.getCurve().ordinal() + 1) % curves.length]);
                break;
            case "smooth":
                graph.setTechnique(RenderSlots.ANTI_ALIASING,
                        graph.getTechnique(RenderSlots.ANTI_ALIASING) == null ? new TemporalAntiAliasing() : null);
                break;
            case "exposure":
                graph.setTechnique(RenderSlots.EXPOSURE,
                        graph.getTechnique(RenderSlots.EXPOSURE) == null ? new AutoExposure() : null);
                break;
            case "samples":
                graph.setSamples(graph.getSamples() == 1 ? 4 : 1);
                break;
            default:
                System.out.println(graph.describe(viewPort));
                break;
        }
        updateText();
    }

    private void updateText() {
        RenderTechnique technique = graph.getTechnique(RenderSlots.BLOOM);
        text.setText("1: bloom (" + (technique == null ? "none" : technique) + ")\n"
                + "2: tone mapping (" + graph.getTechnique(ToneMapping.class).getCurve() + ")\n"
                + "3: temporal anti-aliasing ("
                + (graph.getTechnique(RenderSlots.ANTI_ALIASING) == null ? "off" : "on") + ")\n"
                + "4: automatic exposure ("
                + (graph.getTechnique(RenderSlots.EXPOSURE) == null ? "off" : "on") + ")\n"
                + "5: print the passes to the console\n"
                + "6: samples per pixel (" + graph.getSamples() + ")");
    }

    private void createScene() {
        flyCam.setMoveSpeed(5f);
        cam.setLocation(new Vector3f(0f, 2.2f, 9f));
        cam.lookAt(new Vector3f(0f, 1.2f, 0f), Vector3f.UNIT_Y);
        rootNode.addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1f).normalizeLocal(),
                ColorRGBA.White.mult(1.5f)));
        rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.15f)));
        rootNode.attachChild(SkyFactory.createSky(assetManager, "Textures/Sky/Path.hdr",
                SkyFactory.EnvMapType.EquirectMap));

        Geometry floor = new Geometry("Floor", new Box(8f, 0.1f, 8f));
        floor.setMaterial(lit(ColorRGBA.DarkGray));
        floor.setLocalTranslation(0f, -0.1f, 0f);
        rootNode.attachChild(floor);

        ColorRGBA[] colors = {ColorRGBA.Red, ColorRGBA.Orange, ColorRGBA.Green, ColorRGBA.Cyan, ColorRGBA.Blue};
        for (int i = 0; i < colors.length; i++) {
            float x = (i - 2) * 1.8f;
            Geometry ball = new Geometry("Ball", new Sphere(24, 32, 0.6f));
            ball.setMaterial(lit(colors[i]));
            ball.setLocalTranslation(x, 0.6f, 0f);
            rootNode.attachChild(ball);

            Geometry lamp = new Geometry("Lamp", new Sphere(16, 16, 0.12f));
            Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
            // Much brighter than white, which makes it glow.
            material.setColor("Color", colors[i].mult(60f).setAlpha(1f));
            lamp.setMaterial(material);
            lamp.setLocalTranslation(x, 2f, 0.5f);
            rootNode.attachChild(lamp);
        }
    }

    private Material lit(ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", color);
        material.setColor("Ambient", color);
        material.setColor("Specular", ColorRGBA.White);
        material.setFloat("Shininess", 60f);
        return material;
    }
}
