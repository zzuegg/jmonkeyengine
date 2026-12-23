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
import com.jme3.light.LightProbe;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.scene.shape.Torus;

/**
 * Soft shadows of the sun with {@link CascadedSunShadows}. The keys are shown on the screen.
 */
public class TestSunShadows extends SimpleApplication implements ActionListener {

    private final DirectionalLight sun = new DirectionalLight();
    private final CascadedSunShadows shadows = new CascadedSunShadows(sun);
    private FrameGraph graph;
    private Geometry ring;
    private BitmapText text;
    private boolean sunMoves = true;
    private float time;

    public static void main(String[] args) {
        new TestSunShadows().start();
    }

    @Override
    public void simpleInitApp() {
        graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.SHADOWS, shadows);
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        viewPort.setPipeline(graph);
        viewPort.setBackgroundColor(new ColorRGBA(0.4f, 0.6f, 0.9f, 1f));

        sun.setColor(new ColorRGBA(3f, 2.8f, 2.4f, 1f));
        rootNode.addLight(sun);
        LightProbe probe = (LightProbe) assetManager.loadAsset("Scenes/LightProbes/quarry_Probe.j3o");
        probe.getArea().setRadius(1000f);
        rootNode.addLight(probe);
        rootNode.setShadowMode(ShadowMode.CastAndReceive);

        add(new Box(200f, 0.1f, 200f), new ColorRGBA(0.5f, 0.5f, 0.45f, 1f), 0f, -0.1f, 0f);
        ColorRGBA stone = new ColorRGBA(0.6f, 0.5f, 0.4f, 1f);
        for (int i = 0; i < 20; i++) {
            float z = -i * 8f;
            for (float x = -6f; x <= 6f; x += 12f) {
                add(new Box(0.4f, 3f, 0.4f), stone, x, 3f, z);
                // Thin parts show the detail close to the camera.
                add(new Box(0.03f, 0.6f, 0.03f), ColorRGBA.Red, x * 0.7f, 0.6f, z + 3f);
            }
            add(new Box(7f, 0.2f, 0.5f), stone, 0f, 6.2f, z);
            add(new Sphere(32, 32, 0.6f), new ColorRGBA(0.2f, 0.5f, 0.6f, 1f), i % 3 * 2f - 2f, 0.6f, z + 4f);
        }
        ring = add(new Torus(32, 32, 0.15f, 1f), ColorRGBA.Orange, 0f, 2.5f, 2f);

        flyCam.setMoveSpeed(8f);
        cam.setLocation(new Vector3f(3f, 2.5f, 11f));
        cam.lookAt(new Vector3f(0f, 1.5f, 0f), Vector3f.UNIT_Y);
        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        inputManager.addMapping("lighting", new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addMapping("shadows", new KeyTrigger(KeyInput.KEY_1));
        inputManager.addMapping("cache", new KeyTrigger(KeyInput.KEY_2));
        inputManager.addMapping("size", new KeyTrigger(KeyInput.KEY_3));
        inputManager.addMapping("sun", new KeyTrigger(KeyInput.KEY_4));
        inputManager.addMapping("tiles", new KeyTrigger(KeyInput.KEY_5));
        inputManager.addListener(this, "lighting", "shadows", "cache", "size", "sun", "tiles");
        updateText();
    }

    private Geometry add(Mesh mesh, ColorRGBA color, float x, float y, float z) {
        Geometry geometry = new Geometry("object", mesh);
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 0.7f);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        rootNode.attachChild(geometry);
        return geometry;
    }

    @Override
    public void simpleUpdate(float tpf) {
        ring.rotate(0.3f * tpf, 0.5f * tpf, 0f);
        if (sunMoves) {
            time += tpf;
        }
        float angle = 0.6f + 0.4f * FastMath.sin(time * 0.05f);
        sun.setDirection(new Vector3f(-FastMath.cos(angle), -FastMath.sin(angle), -0.4f).normalizeLocal());
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        switch (name) {
            case "lighting":
                if (graph.getTechnique(RenderSlots.LIGHTING) instanceof DeferredLighting) {
                    graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
                } else {
                    graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
                }
                break;
            case "shadows":
                shadows.setEnabled(!shadows.isEnabled());
                break;
            case "cache":
                shadows.setCachingStaticObjects(!shadows.isCachingStaticObjects());
                break;
            case "size":
                shadows.setSunAngle(shadows.getSunAngle() > 1f ? 0.53f : 3f);
                break;
            case "tiles":
                // Finer parts are for a sun that stands still, and for views that reach far.
                shadows.setTiled(!shadows.isTiled());
                shadows.setDistance(shadows.isTiled() ? 1000f : 200f);
                break;
            default:
                sunMoves = !sunMoves;
        }
        updateText();
    }

    private void updateText() {
        text.setText("space: " + graph.getTechnique(RenderSlots.LIGHTING)
                + "\n1: shadows " + (shadows.isEnabled() ? "on" : "off")
                + "\n2: keep static objects " + (shadows.isCachingStaticObjects() ? "on" : "off")
                + "\n3: size of the sun " + shadows.getSunAngle() + " degrees"
                + "\n4: sun " + (sunMoves ? "moves" : "stands still")
                + "\n5: finer parts and a distance of 1000 " + (shadows.isTiled() ? "on" : "off"));
    }
}
