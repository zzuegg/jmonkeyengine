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

import com.jme3.anim.AnimComposer;
import com.jme3.anim.util.AnimMigrationUtils;
import com.jme3.app.SimpleApplication;
import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.ColorGrading;
import com.jme3.post.technique.ColorLookup;
import com.jme3.post.technique.DepthOfField;
import com.jme3.post.technique.FastDepthOfField;
import com.jme3.post.technique.FastMotionBlur;
import com.jme3.post.technique.LensBlur;
import com.jme3.post.technique.LensEffects;
import com.jme3.post.technique.LensFlares;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.MotionBlur;
import com.jme3.post.technique.ShutterBlur;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Texture;

/**
 * Shows a street at night through the lens of a camera. What is in the center of the picture
 * is in focus.
 */
public class TestCameraEffects extends SimpleApplication implements ActionListener {

    private static final float[] F_STOPS = {0.25f, 0.5f, 1f, 2f};
    private static final int[] BLADES = {0, 5, 6, 8};

    private FrameGraph graph;
    /** The slow and the fast version, and null for none. */
    private final LensBlur[] lensBlurs = {new DepthOfField(), new FastDepthOfField(), null};
    private final ShutterBlur[] shutterBlurs = {new MotionBlur(), new FastMotionBlur(), null};
    private int lensBlur;
    private int shutterBlur;
    private final LensFlares flares = new LensFlares();
    private final LensEffects lens = new LensEffects();
    private final ColorGrading grading = new ColorGrading();
    private ColorLookup lookup;
    private boolean warm;
    private final Node wheel = new Node("Wheel");
    private Geometry ball;
    private float time;
    private BitmapText text;
    private int fStop = 1;
    private int blades;
    private boolean autoFocus = true;
    private float exposureTime = 0.01f;

    public static void main(String[] args) {
        new TestCameraEffects().start();
    }

    @Override
    public void simpleInitApp() {
        lookup = new ColorLookup(assetManager.loadTexture("jme3test/post/Moonlight.cube"));
        lookup.setStrength(0f);
        graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
        graph.setTechnique(RenderSlots.BLOOM, new MipBloom());
        graph.setTechnique(RenderSlots.LENS_FLARES, flares);
        graph.setTechnique(RenderSlots.COLOR_GRADING, grading);
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        graph.setTechnique(RenderSlots.FINISHING, lookup);
        graph.setTechnique(RenderSlots.LENS_EFFECTS, lens);
        updateBlur();
        viewPort.setPipeline(graph);

        createScene();
        flyCam.setMoveSpeed(4f);
        cam.setFrustumPerspective(40f, (float) cam.getWidth() / cam.getHeight(), 0.1f, 200f);
        cam.setLocation(new Vector3f(-0.5f, 1.35f, 3.6f));
        cam.lookAt(new Vector3f(0f, 1.3f, 0f), Vector3f.UNIT_Y);

        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        inputManager.addMapping("depthOfField", new KeyTrigger(KeyInput.KEY_1));
        inputManager.addMapping("fStop", new KeyTrigger(KeyInput.KEY_2));
        inputManager.addMapping("blades", new KeyTrigger(KeyInput.KEY_3));
        inputManager.addMapping("autoFocus", new KeyTrigger(KeyInput.KEY_4));
        inputManager.addMapping("motionBlur", new KeyTrigger(KeyInput.KEY_5));
        inputManager.addMapping("exposureTime", new KeyTrigger(KeyInput.KEY_6));
        inputManager.addMapping("grading", new KeyTrigger(KeyInput.KEY_7));
        inputManager.addMapping("lookup", new KeyTrigger(KeyInput.KEY_8));
        inputManager.addMapping("flares", new KeyTrigger(KeyInput.KEY_9));
        inputManager.addMapping("lens", new KeyTrigger(KeyInput.KEY_0));
        inputManager.addMapping("quality", new KeyTrigger(KeyInput.KEY_TAB));
        inputManager.addListener(this, "depthOfField", "fStop", "blades", "autoFocus", "motionBlur", "exposureTime",
                "grading", "lookup", "flares", "lens", "quality");
        updateText();
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        switch (name) {
            case "depthOfField":
                lensBlur = (lensBlur + 1) % lensBlurs.length;
                updateBlur();
                break;
            case "fStop":
                fStop = (fStop + 1) % F_STOPS.length;
                updateBlur();
                break;
            case "blades":
                blades = (blades + 1) % BLADES.length;
                updateBlur();
                break;
            case "motionBlur":
                shutterBlur = (shutterBlur + 1) % shutterBlurs.length;
                updateBlur();
                break;
            case "exposureTime":
                exposureTime = exposureTime < 0.02f ? 0.02f : 0.005f;
                updateBlur();
                break;
            case "grading":
                warm = !warm;
                grading.setTemperature(warm ? 8500f : ColorGrading.NEUTRAL_TEMPERATURE);
                grading.setContrast(warm ? 1.15f : 1f);
                grading.setSaturation(warm ? 1.1f : 1f);
                grading.setShadows(warm ? new ColorRGBA(0.8f, 1f, 1.25f, 1f) : ColorRGBA.White);
                break;
            case "lookup":
                lookup.setStrength(1f - lookup.getStrength());
                break;
            case "flares":
                flares.setEnabled(!flares.isEnabled());
                break;
            case "lens":
                lens.setEnabled(!lens.isEnabled());
                break;
            case "quality":
                graph.setQuality(Quality.values()[(graph.getQuality().ordinal() + 1) % Quality.values().length]);
                break;
            default:
                autoFocus = !autoFocus;
                updateBlur();
                break;
        }
        updateText();
    }

    private void updateBlur() {
        LensBlur newLensBlur = lensBlurs[lensBlur];
        if (newLensBlur != null) {
            newLensBlur.setFStop(F_STOPS[fStop]);
            newLensBlur.setFocusDistance(10f);
            newLensBlur.setAutoFocus(autoFocus);
        }
        if (newLensBlur instanceof DepthOfField) {
            ((DepthOfField) newLensBlur).setBlades(BLADES[blades], 0.3f);
        }
        graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, newLensBlur);
        ShutterBlur newShutterBlur = shutterBlurs[shutterBlur];
        if (newShutterBlur != null) {
            newShutterBlur.setExposureTime(exposureTime);
        }
        graph.setTechnique(RenderSlots.MOTION_BLUR, newShutterBlur);
    }

    private static String getName(Object technique) {
        return technique == null ? "off" : technique.toString();
    }

    private void updateText() {
        text.setText("1: depth of field (" + getName(lensBlurs[lensBlur]) + ")\n"
                + "2: aperture (f/" + F_STOPS[fStop] + ")\n"
                + "3: aperture blades, not with FastDepthOfField (" + (BLADES[blades] == 0 ? "round" : BLADES[blades])
                + ")\n"
                + "4: focus (" + (autoFocus ? "center of the picture" : "10 m") + ")\n"
                + "5: motion blur (" + getName(shutterBlurs[shutterBlur]) + ")\n"
                + "6: exposure time (" + exposureTime + " s)\n"
                + "7: color grading (" + (warm ? "warm light, blue shadows" : "off") + ")\n"
                + "8: color table (" + (lookup.getStrength() > 0f ? "moonlight" : "off") + ")\n"
                + "9: lens flares (" + (flares.isEnabled() ? "on" : "off") + ")\n"
                + "0: vignette, color fringes and film grain (" + (lens.isEnabled() ? "on" : "off") + ")\n"
                + "Tab: quality (" + graph.getQuality() + ")");
    }

    @Override
    public void simpleUpdate(float tpf) {
        wheel.rotate(0f, 0f, tpf * 9f);
        time += tpf;
        ball.setLocalTranslation(1.6f * FastMath.sin(time * 5f), 0.35f + 0.8f * FastMath.abs(FastMath.sin(time * 6f)), -1.2f);
    }

    private void createScene() {
        viewPort.setBackgroundColor(new ColorRGBA(0.004f, 0.006f, 0.015f, 1f));
        rootNode.addLight(new DirectionalLight(new Vector3f(-0.6f, -1f, -0.7f).normalizeLocal(),
                new ColorRGBA(0.5f, 0.6f, 0.9f, 1f)));
        rootNode.addLight(new AmbientLight(new ColorRGBA(0.06f, 0.07f, 0.12f, 1f)));
        rootNode.addLight(new PointLight(new Vector3f(2f, 2.5f, 2.5f), new ColorRGBA(3f, 2f, 1.1f, 1f), 12f));

        Node jaime = (Node) assetManager.loadModel("Models/Jaime/Jaime.j3o");
        jaime.setLocalScale(1.1f);
        rootNode.attachChild(jaime);
        AnimMigrationUtils.migrate(jaime);
        find(jaime).setCurrentAction("Idle");

        Material road = lit(ColorRGBA.White);
        Texture stones = assetManager.loadTexture("Textures/Terrain/Pond/Pond.jpg");
        stones.setWrap(Texture.WrapMode.Repeat);
        road.setTexture("DiffuseMap", stones);
        Box roadMesh = new Box(8f, 0.1f, 40f);
        roadMesh.scaleTextureCoordinates(new Vector2f(20f, 4f));
        add(roadMesh, road, 0f, -0.1f, -30f);

        Material dark = lit(new ColorRGBA(0.12f, 0.13f, 0.16f, 1f));
        ColorRGBA[] colors = {new ColorRGBA(1f, 0.55f, 0.2f, 1f), new ColorRGBA(1f, 0.8f, 0.5f, 1f),
                new ColorRGBA(0.3f, 0.6f, 1f, 1f), new ColorRGBA(1f, 0.25f, 0.3f, 1f),
                new ColorRGBA(0.4f, 1f, 0.6f, 1f)};
        for (int i = 0; i < 9; i++) {
            float z = -4f - 5f * i;
            for (int side = -1; side <= 1; side += 2) {
                Geometry post = add(new Cylinder(2, 12, 0.05f, 3.2f, true), dark, side * 2.6f, 1.6f, z);
                post.rotate(FastMath.HALF_PI, 0f, 0f);
                add(new Sphere(16, 16, 0.12f), glowing(colors[1].mult(40f)), side * 2.6f, 3.25f, z);
                add(new Box(1.5f, 3f + (i * 7 + side) % 3, 2f), dark, side * 6f, 3f, z);
            }
            // A chain of small lamps over the street.
            for (int j = 1; j < 12; j++) {
                float x = -2.6f + 5.2f * j / 12f;
                float y = 3.1f - 0.5f * FastMath.sin(FastMath.PI * j / 12f);
                add(new Sphere(8, 8, 0.03f), glowing(colors[(i + j) % colors.length].mult(60f)), x, y, z);
            }
        }
        // Things that move.
        rootNode.attachChild(wheel);
        wheel.setLocalTranslation(1.1f, 1.25f, -0.3f);
        for (int i = 0; i < 6; i++) {
            Geometry sail = new Geometry("Sail", new Box(0.05f, 0.2f, 0.01f));
            sail.setMaterial(lit(colors[i % colors.length]));
            sail.setLocalRotation(new Quaternion().fromAngles(0f, 0f, i * FastMath.TWO_PI / 6f));
            sail.setLocalTranslation(sail.getLocalRotation().mult(new Vector3f(0f, 0.25f, 0f)));
            wheel.attachChild(sail);
        }
        ball = add(new Sphere(24, 24, 0.16f), lit(ColorRGBA.Yellow), 0f, 0f, 0f);
        // Something close to the camera.
        Geometry pole = add(new Cylinder(2, 24, 0.03f, 4f, true), lit(ColorRGBA.Orange), -1.05f, 1f, 1.9f);
        pole.rotate(FastMath.HALF_PI, 0f, 0f);
        add(new Sphere(16, 24, 0.07f), glowing(colors[0].mult(6f)), -0.86f, 1.62f, 1.9f);
    }

    private static AnimComposer find(Node model) {
        AnimComposer composer = model.getControl(AnimComposer.class);
        for (int i = 0; composer == null && i < model.getQuantity(); i++) {
            composer = model.getChild(i).getControl(AnimComposer.class);
        }
        return composer;
    }

    private Geometry add(Mesh mesh, Material material, float x, float y, float z) {
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        rootNode.attachChild(geometry);
        return geometry;
    }

    private Material lit(ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", color);
        material.setColor("Ambient", color);
        return material;
    }

    private Material glowing(ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", color.setAlpha(1f));
        return material;
    }
}
