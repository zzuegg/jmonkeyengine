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
package jme3test.light;

import com.jme3.app.SimpleApplication;
import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.RayTracedReflections;
import com.jme3.post.technique.ScreenSpaceReflections;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import java.util.ArrayList;
import java.util.List;

/**
 * Moves many lights through a hall of pillars. Press space to swap the lighting technique,
 * and compare the frame rates. R turns reflections on and off, which need deferred lighting.
 */
public class TestDeferredLighting extends SimpleApplication implements ActionListener {

    private static final int LIGHTS = 300;
    private static final float SIZE = 40f;

    private final List<PointLight> lights = new ArrayList<>();
    private FrameGraph graph;
    private BitmapText text;
    private float time;

    public static void main(String[] args) {
        new TestDeferredLighting().start();
    }

    @Override
    public void simpleInitApp() {
        graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
        graph.setTechnique(RenderSlots.BLOOM, new MipBloom());
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        viewPort.setPipeline(graph);

        Geometry floor = new Geometry("Floor", new Box(SIZE, 0.1f, SIZE));
        floor.setMaterial(createMaterial(new ColorRGBA(0.3f, 0.3f, 0.3f, 1f), 0f, 0.4f));
        rootNode.attachChild(floor);
        Material stone = createMaterial(new ColorRGBA(0.6f, 0.5f, 0.4f, 1f), 0f, 0.7f);
        Material metal = createMaterial(new ColorRGBA(1f, 0.8f, 0.5f, 1f), 1f, 0.35f);
        Sphere sphere = new Sphere(24, 32, 0.9f);
        Box box = new Box(0.6f, 2f, 0.6f);
        for (float x = -SIZE + 4f; x < SIZE; x += 6f) {
            for (float z = -SIZE + 4f; z < SIZE; z += 6f) {
                Geometry pillar = new Geometry("Pillar", box);
                pillar.setMaterial(stone);
                pillar.setLocalTranslation(x, 2f, z);
                rootNode.attachChild(pillar);
                Geometry ball = new Geometry("Ball", sphere);
                ball.setMaterial(metal);
                ball.setLocalTranslation(x, 4.9f, z);
                rootNode.attachChild(ball);
            }
        }
        for (int i = 0; i < LIGHTS; i++) {
            float hue = i * FastMath.TWO_PI * 0.618f;
            ColorRGBA color = new ColorRGBA(1f + FastMath.cos(hue), 1f + FastMath.cos(hue - 2.1f),
                    1f + FastMath.cos(hue + 2.1f), 1f).multLocal(8f);
            // The radius limits which pixels have to compute the light.
            PointLight light = new PointLight(new Vector3f(), color, 7f);
            lights.add(light);
            rootNode.addLight(light);
        }

        flyCam.setMoveSpeed(15f);
        cam.setLocation(new Vector3f(3f, 8f, SIZE));
        cam.lookAt(new Vector3f(0f, 0f, 10f), Vector3f.UNIT_Y);
        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        inputManager.addMapping("swap", new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addMapping("reflections", new KeyTrigger(KeyInput.KEY_R));
        inputManager.addListener(this, "swap", "reflections");
        updateText();
    }

    private Material createMaterial(ColorRGBA color, float metallic, float roughness) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", metallic);
        material.setFloat("Roughness", roughness);
        return material;
    }

    @Override
    public void simpleUpdate(float tpf) {
        time += tpf;
        for (int i = 0; i < lights.size(); i++) {
            float x = i * 0.618f % 1f * 2f - 1f;
            float z = i * 0.7549f % 1f * 2f - 1f;
            lights.get(i).setPosition(new Vector3f(
                    x * SIZE + 3f * FastMath.sin(time * 0.7f + i),
                    1.5f + FastMath.sin(time + i * 2f),
                    z * SIZE + 3f * FastMath.cos(time * 0.6f + i)));
        }
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (isPressed && name.equals("reflections")) {
            if (graph.getTechnique(RenderSlots.REFLECTIONS) == null) {
                graph.setTechnique(RenderSlots.REFLECTIONS, new RayTracedReflections(), new ScreenSpaceReflections());
            } else {
                graph.removeTechnique(graph.getTechnique(RenderSlots.REFLECTIONS));
            }
            updateText();
        } else if (isPressed) {
            RenderTechnique current = graph.getTechnique(RenderSlots.LIGHTING);
            if (current instanceof DeferredLighting) {
                graph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting(), new ForwardLighting());
            } else if (current instanceof ForwardPlusLighting) {
                graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
            } else {
                graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
            }
            updateText();
        }
    }

    private void updateText() {
        text.setText(LIGHTS + " lights, space: " + graph.getTechnique(RenderSlots.LIGHTING)
                + ", R: " + graph.getTechnique(RenderSlots.REFLECTIONS));
    }
}
