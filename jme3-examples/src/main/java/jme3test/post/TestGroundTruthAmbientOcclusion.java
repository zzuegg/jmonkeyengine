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
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.FastAmbientOcclusion;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;

/**
 * Shows ambient occlusion around still and moving objects, with both lighting techniques, and
 * compares it with the fast version for slow hardware.
 */
public class TestGroundTruthAmbientOcclusion extends SimpleApplication implements ActionListener {

    private final GroundTruthAmbientOcclusion occlusion = new GroundTruthAmbientOcclusion();
    private final FastAmbientOcclusion fast = new FastAmbientOcclusion();
    private final Node carousel = new Node("Carousel");
    private FrameGraph graph;
    private BitmapText text;

    public static void main(String[] args) {
        new TestGroundTruthAmbientOcclusion().start();
    }

    @Override
    public void simpleInitApp() {
        graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, occlusion);
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        viewPort.setPipeline(graph);

        createScene();
        flyCam.setMoveSpeed(5f);
        cam.setLocation(new Vector3f(0f, 3f, 7.5f));
        cam.lookAt(new Vector3f(0f, 0.8f, 0f), Vector3f.UNIT_Y);

        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        inputManager.addMapping("occlusion", new KeyTrigger(KeyInput.KEY_1));
        inputManager.addMapping("bent", new KeyTrigger(KeyInput.KEY_2));
        inputManager.addMapping("quality", new KeyTrigger(KeyInput.KEY_3));
        inputManager.addMapping("radius", new KeyTrigger(KeyInput.KEY_4));
        inputManager.addMapping("lighting", new KeyTrigger(KeyInput.KEY_5));
        inputManager.addMapping("technique", new KeyTrigger(KeyInput.KEY_6));
        inputManager.addListener(this, "occlusion", "bent", "quality", "radius", "lighting", "technique");
        updateText();
    }

    private void createScene() {
        rootNode.addLight(new DirectionalLight(new Vector3f(1f, -1.5f, -1f).normalizeLocal(),
                ColorRGBA.White.mult(0.4f)));
        Node probe = (Node) assetManager.loadModel("Scenes/defaultProbe.j3o");
        rootNode.addLight(probe.getLocalLightList().get(0));

        Material stone = createMaterial(new ColorRGBA(0.5f, 0.47f, 0.42f, 1f));
        add(rootNode, stone, new Box(12f, 0.1f, 8f), 0f, -0.1f, 0f);
        add(rootNode, stone, new Box(12f, 2.5f, 0.3f), 0f, 2.5f, -3.5f);
        for (int i = 0; i < 9; i++) {
            Geometry pillar = add(rootNode, stone, new Cylinder(2, 24, 0.3f, 4f, true), i * 1.6f - 6.4f, 2f, -2.4f);
            pillar.rotate(FastMath.HALF_PI, 0f, 0f);
            add(rootNode, stone, new Box(0.42f, 0.12f, 0.42f), i * 1.6f - 6.4f, 0.12f, -2.4f);
            add(rootNode, stone, new Box(0.42f, 0.12f, 0.42f), i * 1.6f - 6.4f, 4.1f, -2.4f);
        }
        add(rootNode, stone, new Box(12f, 0.25f, 0.6f), 0f, 4.45f, -2.6f);
        for (int i = 0; i < 4; i++) {
            add(rootNode, stone, new Box(1.5f, 0.1f, 0.2f), 4.2f, 0.1f + i * 0.2f, 1.2f - i * 0.4f);
        }

        Geometry tank = (Geometry) assetManager.loadModel("Models/Tank/tank.j3o");
        MikktspaceTangentGenerator.generate(tank);
        tank.setMaterial(assetManager.loadMaterial("Models/Tank/tank.j3m"));
        tank.setLocalScale(0.35f);
        tank.setLocalTranslation(0f, 0.65f, 0f);
        rootNode.attachChild(tank);

        Material paint = createMaterial(new ColorRGBA(0.7f, 0.25f, 0.15f, 1f));
        for (int i = 0; i < 6; i++) {
            float angle = i * FastMath.TWO_PI / 6f;
            Mesh mesh = i % 2 == 0 ? new Sphere(24, 32, 0.35f) : new Box(0.3f, 0.35f, 0.3f);
            add(carousel, paint, mesh, 2.4f * FastMath.cos(angle), 0.35f, 2.4f * FastMath.sin(angle));
        }
        rootNode.attachChild(carousel);
    }

    private Material createMaterial(ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 0.8f);
        return material;
    }

    private static Geometry add(Node parent, Material material, Mesh mesh, float x, float y, float z) {
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        parent.attachChild(geometry);
        return geometry;
    }

    @Override
    public void simpleUpdate(float tpf) {
        carousel.rotate(0f, tpf * 0.6f, 0f);
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        switch (name) {
            case "occlusion":
                occlusion.setEnabled(!occlusion.isEnabled());
                fast.setEnabled(occlusion.isEnabled());
                break;
            case "bent":
                occlusion.setBentNormals(!occlusion.isBentNormals());
                break;
            case "quality":
                Quality[] values = Quality.values();
                graph.setQuality(values[(graph.getQuality().ordinal() + 1) % values.length]);
                break;
            case "radius":
                occlusion.setRadius(occlusion.getRadius() >= 4f ? 0.5f : occlusion.getRadius() * 2f);
                fast.setRadius(occlusion.getRadius());
                break;
            case "technique":
                graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION,
                        graph.getTechnique(RenderSlots.AMBIENT_OCCLUSION) == fast ? occlusion : fast);
                break;
            default:
                if (graph.getTechnique(RenderSlots.LIGHTING) instanceof DeferredLighting) {
                    graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
                } else {
                    graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
                }
                break;
        }
        updateText();
    }

    private void updateText() {
        text.setText("1: ambient occlusion (" + (occlusion.isEnabled() ? "on" : "off") + ")\n"
                + "2: bent normals (" + (occlusion.isBentNormals() ? "on" : "off") + ")\n"
                + "3: quality (" + graph.getQuality() + ")\n"
                + "4: radius (" + occlusion.getRadius() + ")\n"
                + "5: lighting (" + graph.getTechnique(RenderSlots.LIGHTING) + ")\n"
                + "6: technique (" + graph.getTechnique(RenderSlots.AMBIENT_OCCLUSION) + ")");
    }
}
