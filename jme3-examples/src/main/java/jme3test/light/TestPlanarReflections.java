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
import com.jme3.asset.TextureKey;
import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.FlatMirror;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.PlanarReflections;
import com.jme3.post.technique.ScreenSpaceReflections;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Texture;
import com.jme3.util.SkyFactory;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;

/**
 * A terrace with a polished floor and a large mirror. The keys are shown on the screen.
 */
public class TestPlanarReflections extends SimpleApplication implements ActionListener {

    private static final float[] ROUGHNESS = {0.05f, 0.15f, 0.3f, 0.45f, 0f};

    private final PlanarReflections mirrors = new PlanarReflections();
    private final ScreenSpaceReflections others = new ScreenSpaceReflections();
    private FrameGraph graph;
    private Material floor;
    private Spatial head;
    private final Geometry[] balls = new Geometry[5];
    private final PointLight lamp = new PointLight(new Vector3f(), new ColorRGBA(4f, 2f, 0.7f, 1f), 8f);
    private int roughness;
    private boolean bumpy;
    private float time;
    private BitmapText text;

    public static void main(String[] args) {
        new TestPlanarReflections().start();
    }

    @Override
    public void simpleInitApp() {
        DirectionalLight sun = new DirectionalLight(new Vector3f(-0.7f, -0.55f, -0.6f).normalizeLocal(),
                new ColorRGBA(5f, 4.2f, 3.2f, 1f));
        rootNode.addLight(sun);
        rootNode.addLight(lamp);
        LightProbe probe = (LightProbe) assetManager.loadAsset("Scenes/LightProbes/quarry_Probe.j3o");
        probe.getArea().setRadius(1000f);
        rootNode.addLight(probe);

        graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
        graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, new GroundTruthAmbientOcclusion());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
        graph.setTechnique(RenderSlots.REFLECTIONS, mirrors);
        graph.addTechnique(RenderSlots.REFLECTIONS, others);
        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
        graph.setTechnique(RenderSlots.BLOOM, new MipBloom());
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        viewPort.setPipeline(graph);

        createTerrace();
        flyCam.setMoveSpeed(5f);
        cam.setFrustumPerspective(50f, (float) cam.getWidth() / cam.getHeight(), 0.1f, 500f);
        cam.setLocation(new Vector3f(-4.6f, 2f, 8.2f));
        cam.lookAt(new Vector3f(0.6f, 0.9f, -1.5f), Vector3f.UNIT_Y);

        String[] keys = {"Mirrors", "Others", "Roughness", "Bumps", "Quality"};
        for (int i = 0; i < keys.length; i++) {
            inputManager.addMapping(keys[i], new KeyTrigger(KeyInput.KEY_1 + i));
        }
        inputManager.addListener(this, keys);
        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        updateText();
        simpleUpdate(0f);
    }

    private void createTerrace() {
        rootNode.attachChild(SkyFactory.createSky(assetManager, "Textures/Sky/Path.hdr", SkyFactory.EnvMapType.EquirectMap));

        Mesh square = new Quad(12f, 12f);
        square.scaleTextureCoordinates(new Vector2f(4f, 4f));
        MikktspaceTangentGenerator.generate(square);
        floor = createMaterial(new ColorRGBA(0.45f, 0.4f, 0.36f, 1f), ROUGHNESS[0], 0.4f);
        Texture marble = assetManager.loadTexture("Textures/Terrain/PBR/Marble013_1K_Color.png");
        marble.setWrap(Texture.WrapMode.Repeat);
        floor.setTexture("BaseColorMap", marble);
        Geometry ground = add(square, floor, -6f, 0f, 6f);
        ground.rotate(-FastMath.HALF_PI, 0f, 0f);
        // This is all that a mirror needs.
        ground.addControl(new FlatMirror());

        Material gold = createMaterial(new ColorRGBA(0.9f, 0.6f, 0.2f, 1f), 0.3f, 1f);
        Geometry glass = add(new Box(2.05f, 1.35f, 0.02f), createMaterial(ColorRGBA.White, 0f, 1f), 2.6f, 1.7f, -4.5f);
        glass.addControl(new FlatMirror());
        for (int side = -1; side <= 1; side += 2) {
            add(new Box(0.1f, 1.5f, 0.08f), gold, 2.6f + 2.1f * side, 1.7f, -4.5f);
            add(new Box(2.2f, 0.1f, 0.08f), gold, 2.6f, 1.7f + 1.4f * side, -4.5f);
        }

        Material stone = createMaterial(new ColorRGBA(0.75f, 0.7f, 0.62f, 1f), 0.8f, 0f);
        for (int i = 0; i < 4; i++) {
            add(new Box(0.25f, 1.6f, 0.25f), stone, -5.5f, 1.6f, 4f * i - 6f + 0.3f);
            add(new Box(0.35f, 0.1f, 0.35f), stone, -5.5f, 0.1f, 4f * i - 6f + 0.3f);
        }
        add(new Box(0.3f, 0.2f, 6.6f), stone, -5.5f, 3.4f, 0.3f);
        add(new Box(3.2f, 1.9f, 0.1f), stone, 2.6f, 1.9f, -4.7f);

        head = assetManager.loadModel("Models/MonkeyHead/MonkeyHead.j3o");
        Material skin = createMaterial(ColorRGBA.White, 0.5f, 0f);
        skin.setTexture("BaseColorMap",
                assetManager.loadTexture(new TextureKey("Models/MonkeyHead/MonkeyHead_diffuse.jpg", false)));
        skin.setTexture("NormalMap",
                assetManager.loadTexture(new TextureKey("Models/MonkeyHead/MonkeyHead_normal.jpg", false)));
        head.setMaterial(skin);
        head.setLocalScale(0.6f);
        head.setLocalTranslation(1.6f, 1f, -1.2f);
        rootNode.attachChild(head);

        ColorRGBA[] colors = {ColorRGBA.Red, ColorRGBA.Orange, ColorRGBA.White, ColorRGBA.Cyan, ColorRGBA.Blue};
        for (int i = 0; i < balls.length; i++) {
            balls[i] = add(new Sphere(32, 48, 0.35f), createMaterial(colors[i], 0.15f + 0.1f * i, i == 2 ? 1f : 0f),
                    0f, 0f, 0f);
        }
        rootNode.setShadowMode(ShadowMode.CastAndReceive);
    }

    private Material createMaterial(ColorRGBA color, float roughness, float metallic) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Roughness", roughness);
        material.setFloat("Metallic", metallic);
        return material;
    }

    private Geometry add(Mesh mesh, Material material, float x, float y, float z) {
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        rootNode.attachChild(geometry);
        return geometry;
    }

    @Override
    public void simpleUpdate(float tpf) {
        time += tpf;
        for (int i = 0; i < balls.length; i++) {
            float height = Math.abs(FastMath.sin(time * 2f + i * 0.7f));
            balls[i].setLocalTranslation(1.3f * i - 3.6f, 0.35f + 0.9f * height, 1.8f - 0.3f * i);
        }
        head.setLocalRotation(new Quaternion().fromAngles(0f, 0.6f * time + 2.6f, 0f));
        lamp.setPosition(new Vector3f(2.6f * FastMath.cos(time * 0.5f), 0.7f, 0.5f + 2f * FastMath.sin(time * 0.5f)));
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        switch (name) {
            case "Mirrors":
                mirrors.setEnabled(!mirrors.isEnabled());
                break;
            case "Others":
                others.setEnabled(!others.isEnabled());
                break;
            case "Roughness":
                roughness = (roughness + 1) % ROUGHNESS.length;
                floor.setFloat("Roughness", ROUGHNESS[roughness]);
                break;
            case "Bumps":
                bumpy = !bumpy;
                if (bumpy) {
                    Texture bumps = assetManager.loadTexture("Textures/Terrain/BrickWall/BrickWall_normal.jpg");
                    bumps.setWrap(Texture.WrapMode.Repeat);
                    floor.setTexture("NormalMap", bumps);
                } else {
                    floor.clearParam("NormalMap");
                }
                break;
            default:
                Quality[] all = Quality.values();
                graph.setQuality(all[(graph.getQuality().ordinal() + 1) % all.length]);
                break;
        }
        updateText();
    }

    private void updateText() {
        text.setText(String.format("1: mirrors %s%n2: screen space reflections %s%n3: roughness of the floor %.2f%n"
                + "4: bumps %s%n5: quality %s", mirrors.isEnabled() ? "on" : "off", others.isEnabled() ? "on" : "off",
                ROUGHNESS[roughness], bumpy ? "on" : "off", graph.getQuality()));
    }
}
