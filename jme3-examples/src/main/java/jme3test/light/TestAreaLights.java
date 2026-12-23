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
import com.jme3.light.AreaLight;
import com.jme3.light.AreaLight.Shape;
import com.jme3.material.Material;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.control.LightControl;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.CenterQuad;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import java.util.ArrayList;
import java.util.List;

/**
 * Lights with a size and their soft shadows: a screen, a round panel, a ball and a neon tube,
 * with objects from smooth to rough. The keys are shown on the screen.
 */
public class TestAreaLights extends SimpleApplication implements ActionListener {

    private final List<Node> lamps = new ArrayList<>();
    private final LampShadows shadows = new LampShadows();
    private FrameGraph graph;
    private boolean shadowed = true;
    private BitmapText text;
    private boolean moving = true;
    private float time;

    public static void main(String[] args) {
        new TestAreaLights().start();
    }

    @Override
    public void simpleInitApp() {
        graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardPlusLighting());
        graph.setTechnique(RenderSlots.SHADOWS, shadows);
        rootNode.setShadowMode(ShadowMode.CastAndReceive);
        graph.setTechnique(RenderSlots.BLOOM, new MipBloom());
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        viewPort.setPipeline(graph);

        add(new Box(12f, 0.1f, 12f), new ColorRGBA(0.3f, 0.3f, 0.32f, 1f), 0f, 0.3f, 0f, -0.1f, 0f);
        for (int i = 0; i < 6; i++) {
            float x = i * 1.5f - 3.75f;
            add(new Sphere(32, 48, 0.5f), new ColorRGBA(0.9f, 0.7f, 0.4f, 1f), 1f, 0.1f + i * 0.15f, x, 0.5f, 0f);
            add(new Sphere(32, 48, 0.5f), new ColorRGBA(0.5f, 0.6f, 0.9f, 1f), 0f, 0.1f + i * 0.15f, x, 0.5f, 1.8f);
        }

        addLamp(new AreaLight(Shape.Rectangle, 2.4f, 1.4f, new Vector3f(-3.5f, 1f, -3f), new ColorRGBA(1f, 2f, 4f, 1f)),
                new CenterQuad(2.4f, 1.4f));
        AreaLight panel = new AreaLight(Shape.Disk, 1.4f, 1.4f, new Vector3f(3.5f, 2.6f, -1f), new ColorRGBA(5f, 4f, 3f, 1f));
        panel.setDirection(new Vector3f(-0.4f, -1f, 0.3f), Vector3f.UNIT_Z);
        addLamp(panel, new Cylinder(2, 48, 0.7f, 0.001f, true));
        addLamp(new AreaLight(Shape.Sphere, 0.6f, 0.6f, new Vector3f(5.5f, 0.6f, 1f), new ColorRGBA(6f, 2f, 1f, 1f)),
                new Sphere(24, 32, 0.3f));
        AreaLight tube = new AreaLight(Shape.Tube, 3.5f, 0.08f, new Vector3f(0f, 1.7f, -2f), new ColorRGBA(14f, 2f, 10f, 1f));
        addLamp(tube, new Box(1.75f, 0.04f, 0.04f));

        flyCam.setMoveSpeed(5f);
        cam.setLocation(new Vector3f(0f, 2.5f, 8f));
        cam.lookAt(new Vector3f(0f, 0.6f, 0f), Vector3f.UNIT_Y);
        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        inputManager.addMapping("lighting", new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addMapping("move", new KeyTrigger(KeyInput.KEY_1));
        inputManager.addMapping("shadows", new KeyTrigger(KeyInput.KEY_2));
        inputManager.addListener(this, "lighting", "move", "shadows");
    }

    /** Adds a light, and a mesh that is as bright as the light. */
    private void addLamp(AreaLight light, Mesh mesh) {
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", light.getColor());
        material.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
        Geometry geometry = new Geometry("lamp", mesh);
        geometry.setMaterial(material);
        Node node = new Node("lamp");
        node.attachChild(geometry);
        node.setLocalTranslation(light.getPosition());
        node.setLocalRotation(light.getRotation());
        node.addControl(new LightControl(light));
        rootNode.attachChild(node);
        // All objects have to be below the node with the light.
        rootNode.addLight(light);
        lamps.add(node);
    }

    private void add(Mesh mesh, ColorRGBA color, float metallic, float roughness, float x, float y, float z) {
        Geometry geometry = new Geometry("object", mesh);
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", metallic);
        material.setFloat("Roughness", roughness);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        rootNode.attachChild(geometry);
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (moving) {
            time += tpf;
            lamps.get(0).setLocalRotation(new Quaternion().fromAngleAxis(FastMath.sin(time * 0.5f) * 0.6f, Vector3f.UNIT_Y));
            lamps.get(3).setLocalRotation(new Quaternion().fromAngles(0f, time * 0.3f, FastMath.sin(time) * 0.2f));
        }
        text.setText("space: " + graph.getTechnique(RenderSlots.LIGHTING)
                + "\n1: lamps " + (moving ? "move" : "stand still")
                + "\n2: shadows " + (shadowed ? "on" : "off"));
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        if (name.equals("move")) {
            moving = !moving;
        } else if (name.equals("shadows")) {
            shadowed = !shadowed;
            shadows.setLightFilter(shadowed ? null : light -> false);
        } else if (graph.getTechnique(RenderSlots.LIGHTING) instanceof DeferredLighting) {
            graph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting());
        } else {
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardPlusLighting());
        }
    }
}
