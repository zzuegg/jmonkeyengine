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
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.DiscSubsurfaceScattering;
import com.jme3.post.technique.SubsurfaceScattering;
import com.jme3.post.technique.SubsurfaceTechnique;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.SubsurfaceProfile;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import com.jme3.scene.shape.Torus;

/**
 * Skin, wax, leaves and marble with {@link SubsurfaceScattering}. The keys are shown on the
 * screen.
 */
public class TestSubsurfaceScattering extends SimpleApplication implements ActionListener {

    private final DirectionalLight sun = new DirectionalLight();
    private SubsurfaceTechnique scattering = new SubsurfaceScattering();
    private FrameGraph graph;
    private BitmapText text;
    private boolean sunMoves = true;
    private float time;

    public static void main(String[] args) {
        new TestSubsurfaceScattering().start();
    }

    @Override
    public void simpleInitApp() {
        graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
        graph.setTechnique(RenderSlots.SUBSURFACE_SCATTERING, scattering);
        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        viewPort.setPipeline(graph);
        viewPort.setBackgroundColor(new ColorRGBA(0.02f, 0.025f, 0.035f, 1f));
        // The head is ten times as high as a real one.
        scattering.setScale(12f);

        sun.setColor(new ColorRGBA(6f, 5.6f, 5.2f, 1f));
        rootNode.addLight(sun);
        LightProbe probe = (LightProbe) assetManager.loadAsset("Scenes/LightProbes/quarry_Probe.j3o");
        probe.getArea().setRadius(1000f);
        rootNode.addLight(probe);
        rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.25f)));
        rootNode.setShadowMode(ShadowMode.CastAndReceive);

        Spatial head = assetManager.loadModel("Models/MonkeyHead/MonkeyHead.j3o");
        // Its ears are very thick, so real skin would not let light through.
        scattering.setProfile(4, SubsurfaceProfile.skin().scale(5f));
        // The shadows keep the sun from shining through where the head is thicker than the ears.
        Material skin = createMaterial(ColorRGBA.White, 4, 0.65f);
        skin.setTexture("BaseColorMap",
                assetManager.loadTexture(new TextureKey("Models/MonkeyHead/MonkeyHead_diffuse.jpg", false)));
        skin.setTexture("NormalMap",
                assetManager.loadTexture(new TextureKey("Models/MonkeyHead/MonkeyHead_normal.jpg", false)));
        head.setMaterial(skin);
        head.setLocalTranslation(-1.6f, 1.5f, 0f);
        rootNode.attachChild(head);

        Material wax = createMaterial(new ColorRGBA(0.95f, 0.85f, 0.7f, 1f), SubsurfaceScattering.WAX, 0.4f);
        wax.setFloat("Roughness", 0.4f);
        Spatial candle = add(new Cylinder(8, 48, 0.35f, 1.6f, true), wax, 1.3f, 0.8f, 0.6f);
        candle.rotate(FastMath.HALF_PI, 0f, 0f);
        Material flame = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        flame.setColor("Color", new ColorRGBA(8f, 4f, 1.2f, 1f));
        Geometry fire = add(new Sphere(16, 16, 0.07f), flame, 1.3f, 1.85f, 0.6f);
        fire.setLocalScale(1f, 2f, 1f);
        fire.setShadowMode(ShadowMode.Off);
        PointLight light = new PointLight(new Vector3f(1.3f, 1.95f, 0.6f), new ColorRGBA(2f, 1f, 0.35f, 1f), 6f);
        rootNode.addLight(light);

        Material marble = createMaterial(new ColorRGBA(0.9f, 0.9f, 0.88f, 1f), SubsurfaceScattering.MARBLE, 0f);
        marble.setFloat("Roughness", 0.15f);
        add(new Torus(48, 48, 0.25f, 0.6f), marble, 2.9f, 0.85f, 0f);

        Material leaf = createMaterial(new ColorRGBA(0.15f, 0.4f, 0.05f, 1f), SubsurfaceScattering.LEAF, 0.9f);
        for (int i = 0; i < 7; i++) {
            Geometry blade = add(new Sphere(12, 24, 1f), leaf, 4.2f + 0.1f * i, 0.7f, -0.3f + 0.15f * i);
            blade.setLocalScale(0.16f, 0.8f, 0.01f);
            blade.rotate(0.2f * (i % 3 - 1), 0.5f * (i % 4 - 1.5f), 0.25f * (3 - i));
        }

        Material floor = createMaterial(new ColorRGBA(0.25f, 0.2f, 0.17f, 1f), 0, 0f);
        floor.clearParam("Subsurface");
        add(new Box(30f, 0.1f, 30f), floor, 0f, -0.1f, 0f);

        flyCam.setMoveSpeed(3f);
        cam.setFrustumPerspective(35f, cam.getAspect(), 0.1f, 200f);
        cam.setLocation(new Vector3f(1f, 2f, 9.5f));
        cam.lookAt(new Vector3f(1f, 1.1f, 0f), Vector3f.UNIT_Y);
        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        inputManager.addMapping("scattering", new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addMapping("scale", new KeyTrigger(KeyInput.KEY_1));
        inputManager.addMapping("sun", new KeyTrigger(KeyInput.KEY_2));
        inputManager.addMapping("technique", new KeyTrigger(KeyInput.KEY_3));
        inputManager.addListener(this, "scattering", "scale", "sun", "technique");
        updateText();
    }

    private Material createMaterial(ColorRGBA color, int profile, float translucency) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 0.55f);
        material.setFloat("Subsurface", 1f);
        material.setInt("SubsurfaceProfile", profile);
        material.setFloat("SubsurfaceTranslucency", translucency);
        return material;
    }

    private Geometry add(Mesh mesh, Material material, float x, float y, float z) {
        Geometry geometry = new Geometry("object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        rootNode.attachChild(geometry);
        return geometry;
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (sunMoves) {
            time += tpf;
        }
        // From behind the objects to the side
        float angle = 0.25f + 0.9f * FastMath.sin(time * 0.3f);
        sun.setDirection(new Vector3f(FastMath.sin(angle), -0.5f, FastMath.cos(angle)).normalizeLocal());
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        switch (name) {
            case "scattering":
                scattering.setEnabled(!scattering.isEnabled());
                break;
            case "scale":
                scattering.setScale(scattering.getScale() > 12f ? 12f : 40f);
                break;
            case "technique":
                SubsurfaceTechnique other = scattering instanceof SubsurfaceScattering
                        ? new DiscSubsurfaceScattering() : new SubsurfaceScattering();
                other.setScale(scattering.getScale());
                other.setProfile(4, scattering.getProfile(4));
                other.setEnabled(scattering.isEnabled());
                scattering = other;
                graph.setTechnique(RenderSlots.SUBSURFACE_SCATTERING, scattering);
                break;
            default:
                sunMoves = !sunMoves;
        }
        updateText();
    }

    private void updateText() {
        text.setText("space: subsurface scattering " + (scattering.isEnabled() ? "on" : "off")
                + "\n1: scale " + scattering.getScale()
                + "\n2: sun " + (sunMoves ? "moves" : "stands still")
                + "\n3: " + scattering.getClass().getSimpleName());
    }
}
