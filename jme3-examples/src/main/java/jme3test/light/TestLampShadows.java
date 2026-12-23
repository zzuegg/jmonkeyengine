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
import com.jme3.light.AmbientLight;
import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import java.util.ArrayList;
import java.util.List;

/**
 * Shadows of 100 lamps with {@link LampShadows}. The keys are shown on the screen.
 */
public class TestLampShadows extends SimpleApplication implements ActionListener {

    private static final int COLUMNS = 10;

    private final LampShadows shadows = new LampShadows();
    private final List<PointLight> lamps = new ArrayList<>();
    private final List<Vector3f> positions = new ArrayList<>();
    private FrameGraph graph;
    private Geometry ball;
    private BitmapText text;
    private boolean lampsMove;
    private final PointLight largeLamp = new PointLight(new Vector3f(3f, 9f, -8f), ColorRGBA.White.mult(300f), 40f);
    private float time;

    public static void main(String[] args) {
        new TestLampShadows().start();
    }

    @Override
    public void simpleInitApp() {
        graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.SHADOWS, shadows);
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardPlusLighting());
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        viewPort.setPipeline(graph);
        rootNode.setShadowMode(ShadowMode.CastAndReceive);
        rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.02f)));

        add(new Box(60f, 0.1f, 60f), new ColorRGBA(0.5f, 0.5f, 0.45f, 1f), 0f, -0.1f, 0f);
        ColorRGBA stone = new ColorRGBA(0.6f, 0.55f, 0.5f, 1f);
        ColorRGBA[] colors = {new ColorRGBA(1f, 0.6f, 0.3f, 1f), new ColorRGBA(0.4f, 0.6f, 1f, 1f),
            new ColorRGBA(1f, 0.3f, 0.3f, 1f), new ColorRGBA(0.5f, 1f, 0.5f, 1f)};
        for (int i = 0; i < 100; i++) {
            float x = (i % COLUMNS - COLUMNS / 2f + 0.5f) * 5f;
            float z = -(i / COLUMNS) * 5f;
            add(new Cylinder(2, 24, 0.3f, 4f, true), stone, x + 1.6f, 2f, z).rotate(FastMath.HALF_PI, 0f, 0f);
            add(new Sphere(24, 24, 0.5f), ColorRGBA.White, x - 0.8f, 0.5f, z + 1.2f);
            add(new Box(0.4f, 0.3f, 0.2f), ColorRGBA.Orange, x + 0.4f, 0.3f, z - 1.5f).rotate(0f, i, 0f);
            Vector3f position = new Vector3f(x, 1.5f + i % 3 * 0.6f, z);
            if (i % 4 == 3) {
                rootNode.addLight(new SpotLight(new Vector3f(x, 5f, z), new Vector3f(0.2f, -1f, 0.1f).normalizeLocal(),
                        9f, colors[i / 4 % 4].mult(60f), 0.5f, 0.7f));
            } else {
                PointLight lamp = new PointLight(position, colors[i % 4].mult(10f), 7f);
                rootNode.addLight(lamp);
                lamps.add(lamp);
                positions.add(position.clone());
            }
        }
        largeLamp.setEnabled(false);
        rootNode.addLight(largeLamp);
        ball = add(new Sphere(24, 24, 0.3f), ColorRGBA.Red, 0f, 1f, 0f);

        flyCam.setMoveSpeed(8f);
        cam.setLocation(new Vector3f(1f, 4f, 9f));
        cam.lookAt(new Vector3f(0f, 0.5f, -4f), Vector3f.UNIT_Y);
        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        inputManager.addMapping("lighting", new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addMapping("shadows", new KeyTrigger(KeyInput.KEY_1));
        inputManager.addMapping("size", new KeyTrigger(KeyInput.KEY_2));
        inputManager.addMapping("lamps", new KeyTrigger(KeyInput.KEY_3));
        inputManager.addMapping("parts", new KeyTrigger(KeyInput.KEY_4));
        inputManager.addMapping("large", new KeyTrigger(KeyInput.KEY_5));
        inputManager.addListener(this, "lighting", "shadows", "size", "lamps", "parts", "large");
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
        time += tpf;
        ball.setLocalTranslation(FastMath.sin(time * 0.5f) * 12f, 1f, 1.5f);
        if (lampsMove) {
            for (int i = 0; i < lamps.size(); i++) {
                lamps.get(i).setPosition(positions.get(i).add(FastMath.sin(time + i) * 0.5f, 0f,
                        FastMath.cos(time + i) * 0.5f));
            }
        }
        text.setText("space: " + graph.getTechnique(RenderSlots.LIGHTING)
                + "\n1: shadows " + (shadows.isEnabled() ? "on" : "off")
                + "\n2: radius of the lamps " + shadows.getLampRadius()
                + "\n3: lamps " + (lampsMove ? "move" : "stand still")
                + "\n4: finer maps for what is visible " + (shadows.isTiled() ? "on" : "off")
                + "\n5: " + (largeLamp.isEnabled() ? "one large lamp" : "100 lamps")
                + "\nfaces of shadow maps in this frame: " + shadows.getRenderedFaces()
                + "\nfiner parts: " + shadows.getTileCount() + ", in this frame: " + shadows.getRenderedTiles());
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        switch (name) {
            case "lighting":
                if (graph.getTechnique(RenderSlots.LIGHTING) instanceof DeferredLighting) {
                    graph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting());
                } else {
                    graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardPlusLighting());
                }
                break;
            case "shadows":
                shadows.setEnabled(!shadows.isEnabled());
                break;
            case "size":
                shadows.setLampRadius(shadows.getLampRadius() > 0.1f ? 0.05f : 0.2f);
                break;
            case "parts":
                shadows.setTiled(!shadows.isTiled());
                break;
            case "large":
                boolean large = !largeLamp.isEnabled();
                for (Light light : rootNode.getLocalLightList()) {
                    if (!(light instanceof AmbientLight)) {
                        light.setEnabled(light == largeLamp == large);
                    }
                }
                break;
            default:
                lampsMove = !lampsMove;
        }
    }
}
