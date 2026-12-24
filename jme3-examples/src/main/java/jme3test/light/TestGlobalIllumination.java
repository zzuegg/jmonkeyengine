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
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.ScreenSpaceGlobalIllumination;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;

/**
 * The sun moves over a gallery, whose colored walls light each other. Press space to turn
 * global illumination on and off, and T to switch between light probes, light from the picture,
 * and both.
 */
public class TestGlobalIllumination extends SimpleApplication implements ActionListener {

    private static final ColorRGBA PLASTER = new ColorRGBA(0.75f, 0.72f, 0.66f, 1f);

    private final ProbeGlobalIllumination probes = new ProbeGlobalIllumination();
    private final ScreenSpaceGlobalIllumination screen = new ScreenSpaceGlobalIllumination();
    private boolean isOn = true;
    /** 0 for light probes, 1 for light from the picture, 2 for both. */
    private int choice;
    private final DirectionalLight sun = new DirectionalLight();
    private Geometry ball;
    private BitmapText text;
    private float time;

    public static void main(String[] args) {
        new TestGlobalIllumination().start();
    }

    @Override
    public void simpleInitApp() {
        sun.setColor(new ColorRGBA(10f, 9f, 7f, 1f));
        rootNode.addLight(sun);
        // This is also the light of the sky.
        viewPort.setBackgroundColor(new ColorRGBA(0.25f, 0.4f, 0.8f, 1f));

        FrameGraph graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, probes);
        graph.addTechnique(RenderSlots.GLOBAL_ILLUMINATION, screen);
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        viewPort.setPipeline(graph);

        // A long room that is open to one side.
        addBox(0f, -0.25f, 0f, 30f, 0.5f, 30f, new ColorRGBA(0.45f, 0.42f, 0.35f, 1f));
        addBox(0f, 2f, -3.2f, 14f, 4f, 0.4f, PLASTER);
        addBox(0f, 4.2f, -0.5f, 14f, 0.4f, 5.8f, PLASTER);
        addBox(-6.8f, 2f, -0.5f, 0.4f, 4f, 5f, new ColorRGBA(0.75f, 0.1f, 0.06f, 1f));
        addBox(6.8f, 2f, -0.5f, 0.4f, 4f, 5f, new ColorRGBA(0.08f, 0.3f, 0.7f, 1f));
        for (int i = 0; i < 5; i++) {
            addBox(-5f + i * 2.5f, 2f, 2f, 0.4f, 4f, 0.4f, PLASTER);
        }
        addBox(1.2f, 1f, -1.2f, 0.4f, 2f, 3f, new ColorRGBA(0.85f, 0.55f, 0.08f, 1f));
        ball = new Geometry("Ball", new Sphere(32, 48, 0.6f));
        ball.setMaterial(createMaterial(new ColorRGBA(0.8f, 0.8f, 0.8f, 1f)));
        rootNode.attachChild(ball);
        Geometry lamp = new Geometry("Lamp", new Box(0.15f, 0.15f, 1f));
        lamp.setMaterial(createMaterial(ColorRGBA.Black));
        lamp.getMaterial().setColor("Emissive", new ColorRGBA(6f, 2f, 8f, 1f));
        lamp.setLocalTranslation(4.4f, 0.15f, -1.6f);
        rootNode.attachChild(lamp);
        rootNode.setShadowMode(ShadowMode.CastAndReceive);

        flyCam.setMoveSpeed(5f);
        cam.setFrustumPerspective(60f, (float) cam.getWidth() / cam.getHeight(), 0.1f, 200f);
        cam.setLocation(new Vector3f(-4.6f, 1.8f, 0.9f));
        cam.lookAt(new Vector3f(1.5f, 1.5f, -1.5f), Vector3f.UNIT_Y);
        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        inputManager.addMapping("toggle", new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addMapping("switch", new KeyTrigger(KeyInput.KEY_T));
        inputManager.addListener(this, "toggle", "switch");
        updateIllumination();
        simpleUpdate(0f);
    }

    private void addBox(float x, float y, float z, float width, float height, float depth, ColorRGBA color) {
        Geometry geometry = new Geometry("Box", new Box(width / 2f, height / 2f, depth / 2f));
        geometry.setMaterial(createMaterial(color));
        geometry.setLocalTranslation(x, y, z);
        rootNode.attachChild(geometry);
    }

    private Material createMaterial(ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 0.8f);
        return material;
    }

    @Override
    public void simpleUpdate(float tpf) {
        time += tpf;
        float angle = 0.35f + 0.5f * FastMath.sin(time * 0.2f);
        sun.setDirection(new Vector3f(-FastMath.sin(angle), -0.9f, -0.9f).normalizeLocal());
        ball.setLocalTranslation(-1.6f + 1.2f * FastMath.sin(time * 0.4f), 0.6f, -1.2f);
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (isPressed) {
            if (name.equals("toggle")) {
                isOn = !isOn;
            } else {
                choice = (choice + 1) % 3;
            }
            updateIllumination();
        }
    }

    private void updateIllumination() {
        probes.setEnabled(isOn && choice != 1);
        screen.setEnabled(isOn && choice != 0);
        String[] names = {"light probes", "light from the picture", "both"};
        text.setText("Space: global illumination " + (isOn ? "on" : "off") + "\nT: " + names[choice]);
    }
}
