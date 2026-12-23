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
import com.jme3.bounding.BoundingBox;
import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.framegraph.technique.LocalReflections;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;

/**
 * Three rooms of a museum with a polished floor. Each room reflects itself, also in a ball
 * that rolls from one to the next. Press space to use the light probes in the usual way,
 * with the same ones for a whole object.
 */
public class TestLocalReflections extends SimpleApplication implements ActionListener {

    private static final ColorRGBA PLASTER = new ColorRGBA(0.7f, 0.68f, 0.63f, 1f);
    private static final ColorRGBA[] WALLS = {
        new ColorRGBA(0.5f, 0.07f, 0.05f, 1f), new ColorRGBA(0.05f, 0.25f, 0.3f, 1f),
        new ColorRGBA(0.6f, 0.38f, 0.08f, 1f)
    };
    private static final float WIDTH = 6f;
    private static final float HEIGHT = 3.2f;
    private static final float DEPTH = 7f;
    private static final float WALL = 0.2f;

    private final LocalReflections reflections = new LocalReflections();
    private Geometry ball;
    private BitmapText text;
    private float time;

    public static void main(String[] args) {
        new TestLocalReflections().start();
    }

    @Override
    public void simpleInitApp() {
        viewPort.setBackgroundColor(new ColorRGBA(0.3f, 0.5f, 0.9f, 1f));
        FrameGraph graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.SHADOWS, new LampShadows());
        graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, new GroundTruthAmbientOcclusion());
        graph.setTechnique(RenderSlots.LOCAL_REFLECTIONS, reflections);
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        viewPort.setPipeline(graph);

        // One floor for all rooms.
        addBox(0f, -0.05f, 0f, 3f * WIDTH + 1f, 0.1f, DEPTH, new ColorRGBA(0.4f, 0.37f, 0.34f, 1f), 0.06f)
                .getMaterial().setFloat("Metallic", 0.8f);
        addBox(0f, HEIGHT + 0.05f, 0f, 3f * WIDTH + 1f, 0.1f, DEPTH, PLASTER, 0.9f);
        for (int i = 0; i < 3; i++) {
            addRoom((i - 1) * WIDTH, WALLS[i]);
        }
        addBox(-1.5f * WIDTH, HEIGHT / 2f, 0f, WALL, HEIGHT, DEPTH, WALLS[0], 0.9f);
        addBox(1.5f * WIDTH, HEIGHT / 2f, 0f, WALL, HEIGHT, DEPTH, WALLS[2], 0.9f);
        for (int side = -1; side <= 1; side += 2) {
            // The walls between the rooms, with doors.
            float x = side * WIDTH / 2f;
            float length = (DEPTH - 1.6f) / 2f;
            addBox(x, HEIGHT / 2f, 0.8f + length / 2f, WALL, HEIGHT, length, PLASTER, 0.9f);
            addBox(x, HEIGHT / 2f, -0.8f - length / 2f, WALL, HEIGHT, length, PLASTER, 0.9f);
            addBox(x, HEIGHT - 0.4f, 0f, WALL, 0.8f, 1.6f, PLASTER, 0.9f);
        }

        // Each room gets a picture of itself, before the ball is there.
        rootNode.updateGeometricState();
        LightProbe[] probes = new LightProbe[3];
        for (int i = 0; i < 3; i++) {
            Vector3f center = new Vector3f((i - 1) * WIDTH, HEIGHT / 2f, 0f);
            BoundingBox room = new BoundingBox(center, (WIDTH - WALL) / 2f, HEIGHT / 2f, DEPTH / 2f);
            probes[i] = LocalReflections.createRoomProbe(renderManager, assetManager, room, rootNode);
        }
        for (LightProbe probe : probes) {
            rootNode.addLight(probe);
        }
        ball = add(new Sphere(48, 64, 0.5f), new ColorRGBA(0.95f, 0.93f, 0.88f, 1f), 0.05f, 1f);
        rootNode.setShadowMode(ShadowMode.CastAndReceive);

        flyCam.setMoveSpeed(4f);
        cam.setFrustumPerspective(65f, (float) cam.getWidth() / cam.getHeight(), 0.05f, 100f);
        cam.setLocation(new Vector3f(-2.6f, 1.7f, 3.1f));
        cam.lookAt(new Vector3f(1.2f, 0.8f, -1.5f), Vector3f.UNIT_Y);
        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        inputManager.addMapping("toggle", new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addListener(this, "toggle");
        updateText();
        simpleUpdate(0f);
    }

    private void addRoom(float x, ColorRGBA color) {
        for (int side = -1; side <= 1; side += 2) {
            float z = side * (DEPTH / 2f + 0.1f);
            addBox(x, HEIGHT / 2f, z, WIDTH, HEIGHT, 0.2f, color, 0.9f);
            for (int i = -1; i <= 1; i++) {
                // Pictures in golden frames
                ColorRGBA paint = new ColorRGBA(0.5f + 0.4f * FastMath.sin(x + i), 0.5f + 0.4f * FastMath.sin(2f * i + z),
                        0.5f + 0.4f * FastMath.cos(x * 2f + i), 1f);
                addBox(x + i * 1.7f, 1.6f, z - side * 0.12f, 1.1f, 0.8f, 0.04f, new ColorRGBA(0.9f, 0.6f, 0.2f, 1f), 0.3f)
                        .getMaterial().setFloat("Metallic", 1f);
                addBox(x + i * 1.7f, 1.6f, z - side * 0.13f, 0.95f, 0.65f, 0.05f, paint, 0.7f);
            }
            // A lamp and the panel that seems to shine
            Geometry panel = addBox(x, HEIGHT - 0.01f, side * 1.8f, 1.6f, 0.04f, 0.4f, ColorRGBA.Black, 1f);
            panel.getMaterial().setColor("Emissive", new ColorRGBA(6f, 5.4f, 4.6f, 1f));
            panel.getMaterial().setFloat("EmissivePower", 0f);
            panel.getMaterial().setFloat("EmissiveIntensity", 1f);
            rootNode.addLight(new PointLight(new Vector3f(x, HEIGHT - 0.4f, side * 1.8f),
                    new ColorRGBA(5f, 4.5f, 3.8f, 1f), 7f));
        }
    }

    private Geometry addBox(float x, float y, float z, float width, float height, float depth, ColorRGBA color,
            float roughness) {
        Geometry geometry = add(new Box(width / 2f, height / 2f, depth / 2f), color, roughness, 0f);
        geometry.setLocalTranslation(x, y, z);
        return geometry;
    }

    private Geometry add(Mesh mesh, ColorRGBA color, float roughness, float metallic) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", metallic);
        material.setFloat("Roughness", roughness);
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        rootNode.attachChild(geometry);
        return geometry;
    }

    @Override
    public void simpleUpdate(float tpf) {
        time += tpf;
        ball.setLocalTranslation(WIDTH * FastMath.sin(time * 0.3f), 0.5f, 0f);
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (isPressed) {
            reflections.setEnabled(!reflections.isEnabled());
            updateText();
        }
    }

    private void updateText() {
        text.setText("Space: local reflections " + (reflections.isEnabled() ? "on" : "off"));
    }
}
