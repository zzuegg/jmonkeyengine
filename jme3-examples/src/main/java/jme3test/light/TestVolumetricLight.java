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
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.FogTechnique;
import com.jme3.post.technique.FogVolume;
import com.jme3.post.technique.HeightFog;
import com.jme3.post.technique.ToneMapping;
import com.jme3.post.technique.VolumetricLight;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;

/**
 * The sun shines through the windows of a hall into fog, with a lamp that moves, a spotlight,
 * mist on the ground, and dark smoke. The last key switches to the cheaper {@link HeightFog}, which
 * only has the light of the sun.
 */
public class TestVolumetricLight extends SimpleApplication implements ActionListener {

    private final VolumetricLight volumetricLight = new VolumetricLight();
    private final HeightFog heightFog = new HeightFog();
    private FogTechnique fog = volumetricLight;
    private FrameGraph graph;
    private final PointLight lamp = new PointLight(new Vector3f(), new ColorRGBA(3f, 1.2f, 0.4f, 1f), 7f);
    private FogVolume mist;
    private Geometry bulb;
    private boolean moving = true;
    private float time;
    private BitmapText help;

    public static void main(String[] args) {
        new TestVolumetricLight().start();
    }

    @Override
    public void simpleInitApp() {
        flyCam.setMoveSpeed(6f);
        cam.setFrustumPerspective(60f, (float) cam.getWidth() / cam.getHeight(), 0.1f, 300f);
        cam.setLocation(new Vector3f(-5.5f, 2.2f, 9f));
        cam.lookAt(new Vector3f(2f, 2.4f, -4f), Vector3f.UNIT_Y);
        viewPort.setBackgroundColor(new ColorRGBA(0.35f, 0.5f, 0.8f, 1f));
        createHall();

        DirectionalLight sun = new DirectionalLight(new Vector3f(-1f, -0.75f, 0.45f).normalizeLocal(),
                new ColorRGBA(6f, 5.2f, 4f, 1f));
        rootNode.addLight(sun);
        rootNode.addLight(new AmbientLight(new ColorRGBA(0.06f, 0.08f, 0.12f, 1f)));
        rootNode.addLight(lamp);
        rootNode.addLight(new SpotLight(new Vector3f(-6f, 5.7f, -8f), new Vector3f(0.35f, -1f, 0.1f).normalizeLocal(),
                14f, new ColorRGBA(3f, 6f, 12f, 1f), 0.2f, 0.3f));

        fog.setDensity(0.035f);
        graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
        graph.addTechnique(RenderSlots.SHADOWS, new LampShadows());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        graph.setTechnique(RenderSlots.VOLUMETRICS, fog);
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        viewPort.setPipeline(graph);

        String[] keys = {"Fog", "Mist", "Move", "Thinner", "Thicker", "Scattering", "Technique"};
        for (int i = 0; i < keys.length; i++) {
            inputManager.addMapping(keys[i], new KeyTrigger(KeyInput.KEY_1 + i));
        }
        inputManager.addListener(this, keys);
        help = new BitmapText(guiFont);
        help.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(help);
        updateHelp();
    }

    private void createHall() {
        ColorRGBA stone = new ColorRGBA(0.45f, 0.42f, 0.38f, 1f);
        add(new Box(10f, 0.2f, 14f), stone, 0f, -0.2f, 0f);
        add(new Box(10f, 0.2f, 14f), stone, 0f, 6.2f, 0f);
        add(new Box(0.3f, 3f, 14f), stone, -8f, 3f, 0f);
        add(new Box(10f, 3f, 0.3f), stone, 0f, 3f, -12f);
        // A wall with windows
        add(new Box(0.3f, 0.75f, 14f), stone, 8f, 0.75f, 0f);
        add(new Box(0.3f, 0.5f, 14f), stone, 8f, 5.5f, 0f);
        for (int i = 0; i < 8; i++) {
            add(new Box(0.3f, 2f, 0.9f), stone, 8f, 3.3f, i * 3.4f - 12f);
            add(new Box(0.35f, 3f, 0.35f), stone, 3f, 3f, i * 3.4f - 12f);
        }
        for (int i = 0; i < 4; i++) {
            add(new Sphere(32, 32, 0.6f), new ColorRGBA(0.7f, 0.25f, 0.15f, 1f), i * 2.2f - 5f, 0.6f, -3f - i);
        }
        bulb = add(new Sphere(16, 16, 0.08f), ColorRGBA.Black, 0f, 0f, 0f);
        bulb.getMaterial().setColor("Emissive", new ColorRGBA(12f, 5f, 1.6f, 1f));
        bulb.setShadowMode(ShadowMode.Off);

        mist = new FogVolume("Mist", FogVolume.Shape.Box, new Vector3f(8f, 0.7f, 12f));
        mist.setDensity(0.12f);
        mist.setSoftness(1f);
        rootNode.attachChild(mist);
        FogVolume smoke = new FogVolume("Smoke", FogVolume.Shape.Sphere, new Vector3f(1f, 1.6f, 1f));
        smoke.setDensity(1.5f);
        smoke.setColor(new ColorRGBA(0.15f, 0.15f, 0.15f, 1f));
        smoke.setSoftness(1f);
        smoke.setLocalTranslation(-5f, 1.8f, -3f);
        rootNode.attachChild(smoke);
    }

    private Geometry add(Mesh mesh, ColorRGBA color, float x, float y, float z) {
        Geometry geometry = new Geometry("Object", mesh);
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 0.8f);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        geometry.setShadowMode(ShadowMode.CastAndReceive);
        rootNode.attachChild(geometry);
        return geometry;
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (moving) {
            time += tpf;
        }
        Vector3f position = new Quaternion().fromAngles(0f, time * 0.6f, 0f).mult(new Vector3f(3f, 0f, 0f));
        position.addLocal(-2f, 1.4f + 0.4f * FastMath.sin(time * 1.3f), -2f);
        lamp.setPosition(position);
        bulb.setLocalTranslation(position);
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        switch (name) {
            case "Fog":
                fog.setEnabled(!fog.isEnabled());
                break;
            case "Mist":
                if (mist.getParent() == null) {
                    rootNode.attachChild(mist);
                } else {
                    mist.removeFromParent();
                }
                break;
            case "Move":
                moving = !moving;
                break;
            case "Thinner":
                fog.setDensity(fog.getDensity() / 1.5f);
                break;
            case "Thicker":
                fog.setDensity(fog.getDensity() * 1.5f);
                break;
            case "Technique":
                FogTechnique other = fog == volumetricLight ? heightFog : volumetricLight;
                other.setDensity(fog.getDensity());
                other.setAnisotropy(fog.getAnisotropy());
                other.setEnabled(fog.isEnabled());
                fog = other;
                graph.setTechnique(RenderSlots.VOLUMETRICS, fog);
                break;
            default:
                fog.setAnisotropy(fog.getAnisotropy() > 0.7f ? -0.3f : fog.getAnisotropy() + 0.2f);
                break;
        }
        updateHelp();
    }

    private void updateHelp() {
        help.setText(String.format("1: fog %s%n2: mist %s%n3: lamp %s%n4, 5: density %.3f%n6: scattering %.1f%n7: %s",
                fog.isEnabled() ? "on" : "off", mist.getParent() != null ? "on" : "off",
                moving ? "moves" : "stands", fog.getDensity(), fog.getAnisotropy(),
                fog.getClass().getSimpleName()));
    }
}
