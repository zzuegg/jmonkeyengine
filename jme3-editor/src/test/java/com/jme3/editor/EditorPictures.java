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
package com.jme3.editor;

import com.jme3.app.SimpleApplication;
import com.jme3.decal.Decal;
import com.jme3.input.KeyInput;
import com.jme3.light.LightProbe;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.ColorGrading;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.LensEffects;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.PlanarReflections;
import com.jme3.post.technique.ScreenSpaceReflections;
import com.jme3.post.technique.TechniqueCatalog;
import com.jme3.post.technique.ThresholdBloom;
import com.jme3.post.technique.VolumetricLight;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.scene.AssetLinkNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeSystem;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.texture.FrameBuffer;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.editor.SceneView;
import com.jme3.ui.event.KeyEvent;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.widget.Icon;
import com.jme3.ui.widget.Label;
import com.jme3.util.BufferUtils;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

/**
 * Uses the editor like a person, with a mouse and a keyboard, and saves
 * pictures to look at. It fails if a step does not do what it should.
 */
public final class EditorPictures {

    /** Temporal anti-aliasing needs some frames for a calm picture. */
    private static final int FRAMES = 12;
    private static final String[] ASSETS = {"Models/Teapot/Teapot.j3o", "Models/Oto/Oto.j3o",
        "Models/Oto/Oto.jpg", "Models/Ferrari/Car.j3o", "Models/Ferrari/Car.jpg", "Models/Sign Post/Sign Post.j3o",
        "Models/gltf/duck/Duck.gltf", "Models/gltf/duck/Duck0.bin", "Models/gltf/duck/DuckCM.png",
        "Textures/Terrain/Pond/Pond.jpg", "Textures/Terrain/Pond/Pond_normal.png",
        "Textures/Terrain/Pond/Pond.j3m", "Textures/Terrain/BrickWall/BrickWall.jpg",
        "Textures/Terrain/BrickWall/BrickWall.j3m", "Models/Tree/Tree.mesh.j3o",
        "Models/Tree/Leaves.j3m", "Models/Tree/Leaves.png", "Models/Tree/Trunk.j3m", "Models/Tree/BarkColor.jpg",
        "Models/Tree/BarkNormal.jpg"};

    private final Path pictures;
    private List<Path> assets;
    private final TechniqueStages stages = new TechniqueStages();
    private final Deque<Runnable> steps = new ArrayDeque<>();
    private final CountDownLatch closed = new CountDownLatch(1);
    private SceneEditor editor;
    private String scene;
    private int wait = 30;
    /** The heights of the terrain around a stroke. */
    private float[] before;
    private float[] after;
    private Vector2f held;
    private Throwable failure;

    private EditorPictures(Path pictures, List<Path> assets) {
        this.pictures = pictures;
        this.assets = assets;
    }

    /**
     * Runs all steps.
     *
     * @param args the folder for the pictures, the width, the height, and what to do:
     *     screens, saves, first, work, play, light, stages, material, decal, terrain, plants, sky or motion. Or tour, a folder with assets and a scene, for a look at your own
     */
    public static void main(String[] args) throws IOException, InterruptedException {
        Path pictures = Path.of(args[0]);
        Files.createDirectories(pictures);
        if (args.length > 5) {
            EditorPictures tour = new EditorPictures(pictures,
                    Stream.of(args[4].split(Pattern.quote(File.pathSeparator))).map(Path::of)
                            .collect(Collectors.toList()));
            tour.scene = args[5];
            tour.run(Integer.parseInt(args[1]), Integer.parseInt(args[2]), args[3]);
            return;
        }
        Path assets = Files.createTempDirectory("editor-assets");
        for (String name : ASSETS) {
            try (InputStream in = EditorPictures.class.getResourceAsStream("/" + name)) {
                if (in == null) {
                    System.out.println("There is no " + name);
                    continue;
                }
                Files.createDirectories(assets.resolve(name).getParent());
                Files.copy(in, assets.resolve(name));
            }
        }
        Files.createDirectories(assets.resolve("Scenes"));
        new EditorPictures(pictures, List.of(assets)).run(Integer.parseInt(args[1]), Integer.parseInt(args[2]),
                args.length > 3 ? args[3] : "screens");
    }

    private void run(int width, int height, String what) throws InterruptedException {
        switch (what) {
            case "saves":
                planSaves();
                break;
            case "first":
                assets = null;
                planFirstStart();
                break;
            case "tour":
                planTour();
                break;
            case "work":
                planWork();
                break;
            case "play":
                planPlay();
                break;
            case "light":
                planLight();
                break;
            case "stages":
                planStages();
                break;
            case "decal":
                planDecal();
                break;
            case "terrain":
                planTerrain();
                break;
            case "sky":
                planSky();
                break;
            case "plants":
                planPlants();
                break;
            case "material":
                planMaterial();
                break;
            case "motion":
                planMotion();
                break;
            default:
                planScreens();
        }
        editor = new SceneEditor(assets == null ? List.of() : assets, null, List.of()) {
            @Override
            public void simpleUpdate(float tpf) {
                next();
                super.simpleUpdate(tpf);
            }

            @Override
            public void destroy() {
                super.destroy();
                closed.countDown();
            }

            @Override
            public void handleError(String message, Throwable error) {
                failure = error == null ? new IllegalStateException(message) : error;
                super.handleError(message, error);
            }
        };
        AppSettings settings = SceneEditor.makeSettings(width, height);
        settings.setVSync(false);
        editor.setSettings(settings);
        editor.setShowSettings(false);
        editor.start();
        closed.await();
        if (failure != null) {
            failure.printStackTrace();
        }
        System.exit(failure == null && steps.isEmpty() ? 0 : 1);
    }

    private void next() {
        if (editor.getWindow() == null || --wait > 0) {
            return;
        }
        if (steps.isEmpty()) {
            editor.stop();
            return;
        }
        wait = 4;
        try {
            steps.poll().run();
        } catch (RuntimeException | AssertionError ex) {
            failure = ex;
            save("failure");
            editor.stop();
        }
    }

    // ---------------------------------------------------------------- steps

    private void planScreens() {
        step(() -> { });
        picture("1-new-scene");
        step(() -> editor.getWindow().open("Models/Oto/Oto.j3o"));
        step(() -> clickText("Hierarchy", 0));
        picture("2-model-without-lights");
        step(() -> editor.getWindow().newScene());
        menu("Add", "Shape", "Floor");
        menu("Add", "Light", "Sun");
        menu("Add", "Light", "Ambient");
        step(() -> {
            editor.getWindow().insert("Models/Teapot/Teapot.j3o", new Vector3f(-1.5f, 0, 0));
            editor.getWindow().insert("Models/Ferrari/Car.j3o", new Vector3f(1.8f, 0, -1.5f));
        });
        menu("Add", "Shape", "Cylinder");
        picture("3-scene-with-lights");
        step(() -> drag(gizmoTip(Vector3f.UNIT_X), 160, 0));
        picture("4-moved");
        step(() -> expect(selected().getLocalTranslation().x > 0.3f, "The cylinder did not move"));
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> expect(Math.abs(selected().getLocalTranslation().x) < 1e-4f, "Undo did not move it back"));
        step(() -> key(KeyInput.KEY_E, 0));
        picture("5-rotate");
        step(() -> key(KeyInput.KEY_R, 0));
        menu("Add", "Light", "Spot");
        step(() -> {
            selected().setLocalTranslation(3, 3, 3);
            editor.getWindow().getDocument().getHandles().get(0).setLocalRotation(new Quaternion().lookAt(
                    new Vector3f(1, -1, 1), Vector3f.UNIT_Y));
        });
        picture("6-spot-light");
        step(() -> editor.getWindow().getDocument().getSelection().set(part("Floor")));
        step(() -> editor.getWindow().paint((Geometry) part("Floor"), "Textures/Terrain/Pond/Pond.j3m"));
        picture("6b-linked-material");
        step(() -> clickText("Edit a copy", 0));
        picture("6c-own-material");
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> key(KeyInput.KEY_S, KeyEvent.CTRL));
        picture("7-save-dialog");
        step(() -> key(KeyInput.KEY_ESCAPE, 0));
        step(() -> doubleClickText("Models"));
        step(() -> doubleClickText("Teapot"));
        picture("8-assets");
        step(() -> doubleClickText("Teapot.j3o"));
        picture("8b-changes-would-be-lost");
        step(() -> clickText("Cancel", 0));
        menu("Edit");
        picture("9-menu");
        step(() -> key(KeyInput.KEY_ESCAPE, 0));
        step(() -> editor.getWindow().quit());
        picture("10-quit");
    }

    /** Draws scenes with all effects, saves them, and looks for changes. */
    private void planSaves() {
        step(() -> { });
        for (String model : new String[]{"Models/Oto/Oto.j3o", "Models/gltf/duck/Duck.gltf", "Models/Ferrari/Car.j3o"}) {
            step(() -> editor.getWindow().open(model));
            // Drawing must not change what is saved.
            step(() -> wait = FRAMES);
            step(() -> expectSavedUnchanged(model));
        }
        step(() -> editor.getWindow().newScene());
        menu("Add", "Shape", "Floor");
        menu("Add", "Light", "Sun");
        menu("Add", "Light", "Point");
        step(() -> editor.getWindow().paint((Geometry) part("Floor"), "Textures/Terrain/BrickWall/BrickWall.j3m"));
        step(() -> editor.getWindow().insert("Models/Oto/Oto.j3o", new Vector3f(0, 0, 0)));
        picture("s1-own-scene");
        step(() -> write("Scenes/Own.j3o"));
        step(() -> expect(!editor.getWindow().getDocument().isModified(), "The scene is still modified"));
        step(() -> editor.getWindow().open("Scenes/Own.j3o"));
        picture("s2-own-scene-again");
        step(() -> expectSavedUnchanged("Scenes/Own.j3o"));
        menu("View", "Modern lighting");
        picture("s3-plain");
        step(() -> expectSavedUnchanged("Scenes/Own.j3o"));
    }

    /** Starts without a folder, and must not lose what was made before one was chosen. */
    private void planFirstStart() {
        picture("f1-choose-folder");
        step(() -> key(KeyInput.KEY_ESCAPE, 0));
        menu("Add", "Shape", "Box");
        step(() -> {
            // All kinds of values, and a light with a dark color.
            selected().setUserData("short", (short) 3);
            selected().setUserData("byte", (byte) 4);
            selected().setUserData("long", 9007199254740993L);
            selected().setUserData("double", 0.5);
            selected().setUserData("text", "a");
        });
        picture("f2-user-data");
        step(() -> key(KeyInput.KEY_S, KeyEvent.CTRL));
        step(() -> clickText("Choose", 0));
        picture("f3-save");
        step(() -> {
            expect(part("Box") != null, "Choosing a folder has thrown the scene away");
            expect(editor.getWindow().getDocument().isModified(), "The scene counts as saved");
            expect(part("Box").<Long>getUserData("long") == 9007199254740993L, "A number has changed");
        });
    }

    /** Links, the clipboard, own values, markers and backups. */
    private void planWork() {
        menu("Add", "Shape", "Floor");
        menu("Add", "Light", "Sun");
        step(() -> editor.getWindow().insert("Models/Ferrari/Car.j3o", new Vector3f(0, 2, 0)));
        step(() -> key(KeyInput.KEY_END, 0));
        picture("w1-linked-model");
        step(() -> expect(selected() instanceof AssetLinkNode, "The model is not a link"));
        step(() -> clickText("Make own copy", 0));
        step(() -> expect(!(selected() instanceof AssetLinkNode), "The model is still a link"));
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        menu("Add", "Empty node");
        step(() -> selected().setLocalTranslation(2.5f, 1, 1));
        step(() -> clickText("Text", 0));
        step(() -> expect(selected().getUserDataKeys().isEmpty(), "A value without a name was added"));
        step(() -> click((UiElement) find("New value", 0).getParent().getChildren().get(1)));
        step(() -> input().text("kind"));
        step(() -> clickText("Text", 0));
        step(() -> expect("".equals(selected().getUserData("kind")), "The value was not added"));
        menu("View", "Names of empty nodes");
        picture("w2-marker-with-value");
        menu("View", "Names of empty nodes");
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> expect(selected().getUserData("kind") == null, "The value is still there"));
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL | KeyEvent.SHIFT));
        step(() -> key(KeyInput.KEY_C, KeyEvent.CTRL));
        step(() -> write("Scenes/Work.j3o"));
        step(() -> editor.getWindow().newScene());
        step(() -> key(KeyInput.KEY_V, KeyEvent.CTRL));
        step(() -> expect(selected().getLocalTranslation().x == 2.5f, "Nothing was pasted into the other scene"));
        step(() -> editor.getWindow().open("Scenes/Work.j3o"));
        step(() -> editor.getWindow().getDocument().getSelection().set(part("Floor")));
        step(() -> key(KeyInput.KEY_DELETE, 0));
        step(() -> expect(editor.getWindow().getDocument().isModified(), "Nothing was deleted"));
        step(() -> editor.getWindow().autosaveNow());
        step(() -> expect(Files.exists(assets.get(0).resolve("Scenes/.Work.j3o.autosave")), "There is no backup"));
        step(() -> editor.getWindow().open("Scenes/Work.j3o"));
        picture("w3-backup");
        // A backup that waits for a decision is kept when there is another one.
        step(() -> clickText("Later", 0));
        step(() -> editor.getWindow().getDocument().getSelection().set(part("Car")));
        step(() -> key(KeyInput.KEY_DELETE, 0));
        step(() -> editor.getWindow().autosaveNow());
        step(() -> expect(Files.exists(assets.get(0).resolve("Scenes/Work backup 1.j3o")), "A backup is lost"));
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> { });
        step(() -> expect(!Files.exists(assets.get(0).resolve("Scenes/.Work.j3o.autosave")),
                "There is a backup of what was undone"));
        step(() -> editor.getWindow().getDocument().getSelection().set(part("Floor")));
        step(() -> key(KeyInput.KEY_DELETE, 0));
        step(() -> editor.getWindow().autosaveNow());
        step(() -> editor.getWindow().open("Scenes/Work.j3o"));
        step(() -> clickText("Open backup", 0));
        step(() -> expect(part("Floor") == null && part("Car") instanceof AssetLinkNode, "This is not the backup"));
        step(() -> expect(editor.getWindow().getDocument().isModified(), "The backup counts as saved"));
        step(() -> write("Scenes/Work.j3o"));
        step(() -> expect(!Files.exists(assets.get(0).resolve("Scenes/.Work.j3o.autosave")), "The backup is left"));
        menu("Add");
        picture("w4-add-menu");
        step(() -> key(KeyInput.KEY_ESCAPE, 0));
        menu("Edit");
        picture("w5-edit-menu");
    }

    /** Plays clips and the scene, and looks for changes of the scene. */
    private void planPlay() {
        step(() -> editor.getWindow().open("Models/Oto/Oto.j3o"));
        step(() -> editor.getWindow().getDocument().getSelection()
                .set(editor.getWindow().getDocument().getRoot()));
        step(() -> clickText("Animation", 0));
        picture("a1-clips");
        step(() -> clickText("Play", 0));
        picture("a2-playing");
        step(() -> clickText("Pause", 0));
        picture("a3-paused");
        step(() -> clickText("Stop", 0));
        picture("a4-stopped");
        step(() -> expectSavedUnchanged("Models/Oto/Oto.j3o"));
        step(() -> editor.getWindow().newScene());
        menu("Add", "Shape", "Floor");
        menu("Add", "Light", "Sun");
        step(() -> editor.getWindow().insert("Models/Oto/Oto.j3o", new Vector3f(0, 0, 0)));
        step(() -> part("Floor").addControl(new RotateControl()));
        step(() -> key(KeyInput.KEY_F5, 0));
        picture("a5-play-mode");
        // A click must not reach the copy.
        step(() -> editor.getWindow().getDocument().getSelection().clear());
        step(() -> click(editor.getWindow().getView()));
        step(() -> expect(editor.getWindow().getDocument().getSelection().isEmpty(), "A part of the copy is selected"));
        step(() -> editor.getWindow().getDocument().getSelection().set(part("Oto")));
        step(() -> key(KeyInput.KEY_F5, 0));
        step(() -> expect(part("Floor").getLocalRotation().isIdentity(), "Playing has changed the scene"));
        picture("a6-back");
        step(() -> clickText("Play", 0));
        picture("a7-linked-model");
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> expect(find("F5", 0) == null && part("Oto") == null, "Undo did not end playing"));
        step(() -> part("Floor").addControl(new FailingControl()));
        step(() -> key(KeyInput.KEY_F5, 0));
        picture("a8-failed");
        step(() -> clickText("OK", 0));
        step(() -> part("Floor").removeControl(FailingControl.class));
        step(() -> part("Floor").addControl(new FailingRenderControl()));
        step(() -> key(KeyInput.KEY_F5, 0));
        step(() -> clickText("OK", 0));
        step(() -> click(editor.getWindow().getView()));
        step(() -> expect(selected() == part("Floor"), "The floor can't be selected after playing"));
    }

    /** Light probes, and techniques that are saved with the scene. */
    private void planLight() {
        // The light of a red floor must come from below.
        menu("Add", "Shape", "Floor");
        step(() -> {
            Material red = new Material(editor.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
            red.setColor("Color", ColorRGBA.Red);
            ((Geometry) part("Floor")).setMaterial(red);
        });
        menu("Add", "Shape", "Sphere");
        step(() -> selected().setLocalTranslation(1.5f, 2, 1));
        menu("Add", "Light", "Light probe");
        picture("l0-light-from-below");
        step(() -> editor.getWindow().newScene());
        menu("Add", "Shape", "Floor");
        menu("Add", "Light", "Sun");
        step(() -> editor.getWindow().insert("Models/Ferrari/Car.j3o", new Vector3f(0, 0, 0)));
        picture("l1-without-probe");
        menu("Add", "Light", "Light probe");
        step(() -> expect(((LightHandle) selected()).getLight() instanceof LightProbe, "There is no probe"));
        picture("l2-with-probe");
        step(() -> clickText("Look at the scene again", 0));
        step(() -> clickText("Lighting", 0));
        picture("l3-no-settings");
        step(() -> clickText("Save settings with the scene", 0));
        picture("l4-settings");
        // Closed, so that all of the others can be seen without scrolling.
        step(() -> clickText("Sky", 0));
        step(() -> clickText("Shadows", 0));
        choose("Fog and beams", "Volumetric light");
        choose("Reflections", "Screen space");
        step(() -> clickSection("Air"));
        step(() -> clickSection("Lighting"));
        choose("Exposure", "Automatic");
        step(() -> clickSwitch("Color grading"));
        step(() -> clickSection("Lighting"));
        picture("l5-more-effects");
        step(() -> {
            FrameGraph graph = SceneDocument.lightingOf(editor.getWindow().getDocument().getRoot());
            graph.getTechnique(ColorGrading.class).setSaturation(0.2f);
            graph.getTechnique(VolumetricLight.class).setDensity(0.03f);
        });
        picture("l6-foggy");
        choose("Reflections", "None");
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        // A technique is chosen with the keys, and comes back with its fallback.
        step(() -> clickSwitch("Technique"));
        step(() -> key(KeyInput.KEY_UP, 0));
        step(() -> key(KeyInput.KEY_RETURN, 0));
        step(() -> expect(SceneDocument.lightingOf(editor.getWindow().getDocument().getRoot())
                .getTechnique(DeferredLighting.class) == null, "The technique has not changed"));
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> expect(SceneDocument.lightingOf(editor.getWindow().getDocument().getRoot())
                .getTechnique(DeferredLighting.class) != null, "Undo did not bring the technique back"));
        step(() -> write("Scenes/Light.j3o"));
        picture("l7-saved");
        step(() -> editor.getWindow().newScene());
        step(() -> editor.getWindow().open("Scenes/Light.j3o"));
        picture("l8-opened");
        step(() -> {
            FrameGraph graph = SceneDocument.lightingOf(editor.getWindow().getDocument().getRoot());
            expect(graph.getTechnique(ColorGrading.class).getSaturation() == 0.2f, "The saturation is lost");
            expect(graph.getTechnique(ScreenSpaceReflections.class) != null, "Undo did not bring reflections back");
            expect(graph.getTechnique(CascadedSunShadows.class).getLight()
                    == editor.getWindow().getDocument().getSun(), "The shadows belong to another sun");
        });
        step(() -> expectSavedUnchanged("Scenes/Light.j3o"));
        step(() -> key(KeyInput.KEY_F5, 0));
        picture("l9-playing");
        step(() -> key(KeyInput.KEY_F5, 0));
        step(() -> clickText("Remove these settings", 0));
        picture("l10-removed");
    }

    /** Tries every technique for every stage of the picture. */
    private void planStages() {
        menu("Add", "Shape", "Floor");
        step(() -> {
            Material smooth = new Material(editor.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
            smooth.setColor("BaseColor", new ColorRGBA(0.3f, 0.3f, 0.32f, 1));
            smooth.setFloat("Metallic", 1);
            smooth.setFloat("Roughness", 0.08f);
            ((Geometry) part("Floor")).setMaterial(smooth);
        });
        picture("t0-floor");
        step(() -> clickSwitch("Flat mirror"));
        picture("t1-mirror-hint");
        menu("Add", "Light", "Sun");
        step(() -> editor.getWindow().insert("Models/Ferrari/Car.j3o", new Vector3f(0, 0, 0)));
        menu("Add", "Light", "Light probe");
        step(() -> editor.getWindow().getDocument().getSelection().clear());
        step(() -> clickText("Lighting", 0));
        step(() -> clickText("Save settings with the scene", 0));
        step(() -> clickText("Sky", 0));
        picture("t2-stages");
        step(() -> clickText("Shadows", 0));
        step(() -> clickText("Air", 0));
        choose("Reflections", "Flat mirrors");
        step(() -> clickSwitch("Other surfaces too"));
        picture("t4-mirror");
        choose("Reflections", "Ray traced");
        choose("Picture quality", "High");
        picture("t5-ray-traced");
        // Closes the first section, so that the last ones can be reached.
        step(() -> clickSection("Lighting"));
        choose("Glow", "Neon");
        picture("t5b-camera");
        step(() -> {
            FrameGraph graph = lighting();
            expect(graph.getQuality() == Quality.HIGH, "The quality has not changed");
            expect(graph.getTechnique(ThresholdBloom.class) != null, "There is no neon glow");
            expect(new TechniqueChoices(graph).getAllWanted(RenderSlots.REFLECTIONS).size() == 1,
                    "Another technique for reflections is left");
        });
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> {
            FrameGraph graph = lighting();
            expect(graph.getQuality() == Quality.MEDIUM && graph.getTechnique(MipBloom.class) != null
                    && graph.getTechnique(PlanarReflections.class) != null
                    && graph.getTechnique(ScreenSpaceReflections.class) != null, "Undo did not bring all back");
        });
        // The grid must also stay behind the car if the picture is made larger.
        for (String edges : new String[]{"Temporal", "SMAA", "Upscaling only"}) {
            step(() -> {
                lighting().setRenderScale(0.5f);
                stages.use(lighting(), RenderSlots.ANTI_ALIASING,
                        stages.getCatalog().find(RenderSlots.ANTI_ALIASING, edges));
            });
            picture("t6-half-" + edges.replace(" ", "-"));
        }
        for (float scale : new float[]{0.5f, 2}) {
            step(() -> {
                lighting().setRenderScale(scale);
                stages.use(lighting(), RenderSlots.ANTI_ALIASING, null);
            });
            picture("t6-not-smooth-" + scale);
        }
        step(() -> lighting().setRenderScale(1));
        // The fallback is what this computer shows, so it follows.
        step(() -> clickSection("Lighting"));
        choose("Ambient occlusion", "Ray traced");
        step(() -> setNumber("Radius", "3"));
        step(() -> expect(lighting().getTechnique(GroundTruthAmbientOcclusion.class).getRadius() == 3,
                "The fallback has another radius"));
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> expect(lighting().getTechnique(GroundTruthAmbientOcclusion.class).getRadius() == 1,
                "Undo has not changed the fallback"));
        for (String light : new String[]{"Forward", "Deferred"}) {
            step(() -> stages.use(lighting(), RenderSlots.LIGHTING,
                    stages.getCatalog().find(RenderSlots.LIGHTING, light)));
            for (RenderSlot slot : stages.getCatalog().getSlots()) {
                if (slot == RenderSlots.LIGHTING) {
                    continue;
                }
                for (TechniqueCatalog.Choice choice : stages.getCatalog().getChoices(slot)) {
                    step(() -> {
                        System.out.println(light + ", " + choice);
                        lighting().setRenderScale(1);
                        lighting().setQuality(Quality.LOW);
                        stages.use(lighting(), slot, choice);
                        wait = 2;
                    });
                }
            }
        }
        picture("t7-last-of-all");
        step(() -> write("Scenes/Stages.j3o"));
        step(() -> editor.getWindow().newScene());
        step(() -> editor.getWindow().open("Scenes/Stages.j3o"));
        picture("t8-opened");
        step(() -> expect(lighting().getTechnique(LensEffects.class) != null
                && lighting().getQuality() == Quality.LOW && Mirrors.isMirror(part("Floor")), "Something is lost"));
        step(() -> expectSavedUnchanged("Scenes/Stages.j3o"));
    }

    private FrameGraph lighting() {
        return SceneDocument.lightingOf(editor.getWindow().getDocument().getRoot());
    }

    private void clickSection(String title) {
        UiElement found = null;
        for (int i = 0; find(title, i) != null; i++) {
            if (((UiElement) find(title, i).getParent()).getElements().get(0) instanceof Icon) {
                found = find(title, i);
            }
        }
        expect(found != null, "There is no section " + title);
        click(found);
    }

    /** Chooses from a list, like a person. */
    private void choose(String row, String option) {
        step(() -> clickSwitch(row));
        step(() -> clickText(option, 0));
    }

    /** Makes a material file, and changes one that two objects use. */
    private void planMaterial() {
        menu("Add", "Shape", "Sphere");
        step(() -> selected().setLocalTranslation(-1, 1, 0));
        step(() -> ((Geometry) selected()).getMaterial().setColor("BaseColor", ColorRGBA.Orange));
        step(() -> clickText("Make a material file", 0));
        picture("j1-name");
        step(() -> key(KeyInput.KEY_ESCAPE, 0));
        step(() -> editor.getWindow().writeMaterial(List.of((Geometry) selected()), "Materials/Orange.j3m",
                assets.get(0).resolve("Materials/Orange.j3m")));
        menu("Add", "Shape", "Box");
        step(() -> selected().setLocalTranslation(1, 0.5f, 0));
        step(() -> editor.getWindow().paint((Geometry) part("Box"), "Materials/Orange.j3m"));
        picture("j2-two-objects-one-file");
        step(() -> clickText("Edit the file", 0));
        step(() -> { });
        step(() -> {
            Material shared = ((Geometry) part("Box")).getMaterial();
            expect(shared == ((Geometry) part("Sphere")).getMaterial(), "The objects do not share the file");
            shared.setFloat("Metallic", 1);
            shared.setFloat("Roughness", 0.2f);
        });
        picture("j3-edited");
        step(() -> clickText("Save the file", 0));
        step(() -> expect(editor.getAssetManager().loadMaterial("Materials/Orange.j3m")
                .<Float>getParamValue("Roughness") == 0.2f, "The file was not saved"));
        step(() -> write("Scenes/Orange.j3o"));
        step(() -> editor.getWindow().open("Scenes/Orange.j3o"));
        picture("j4-opened");
        step(() -> expectSavedUnchanged("Scenes/Orange.j3o"));
        // Another program changes the file while it is edited.
        step(() -> editor.getWindow().getDocument().getSelection().set(part("Box")));
        step(() -> { });
        step(() -> clickText("Edit the file", 0));
        step(() -> { });
        step(() -> ((Geometry) part("Box")).getMaterial().setFloat("Roughness", 0.7f));
        step(() -> {
            try {
                Files.writeString(assets.get(0).resolve("Materials/Orange.j3m"), "// mine\n", StandardOpenOption.APPEND);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        });
        step(() -> write("Scenes/Orange.j3o"));
        picture("j5-changed-by-another-program");
        step(() -> clickText("Discard my changes to it", 0));
        step(() -> { });
        step(() -> expect(((Geometry) part("Box")).getMaterial().<Float>getParamValue("Roughness") == 0.2f,
                "The change is still there"));
    }

    /** Puts pictures on surfaces, by dragging them from the assets. */
    private void planDecal() {
        Path file = assets.get(0).resolve("Decals/Signs.png");
        // Before the editor starts, so that it finds the file.
        drawSigns(file);
        menu("Add", "Shape", "Floor");
        menu("Add", "Shape", "Box");
        step(() -> selected().setLocalScale(2));
        step(() -> selected().setLocalTranslation(0, 1, 0));
        menu("Add", "Light", "Sun");
        step(() -> doubleClickText("Decals"));
        step(() -> wait = 20);
        step(() -> dropOn("Signs.png", new Vector3f(0.4f, 1.3f, 1)));
        step(() -> expect(selected() instanceof Decal, "There is no decal"));
        step(() -> expect(selected().getLocalTranslation().distance(new Vector3f(0.4f, 1.3f, 1)) < 0.05f,
                "It is at " + selected().getLocalTranslation()));
        // The left one of two pictures.
        step(() -> setNumber("Columns", "2"));
        step(() -> ((Decal) selected()).setSize(0.8f, 0.8f, 0.3f));
        picture("d1-on-the-box");
        step(() -> dropOn("Signs.png", new Vector3f(2.2f, 0.1f, 2)));
        step(() -> setNumber("Columns", "2"));
        step(() -> setNumber("Picture", "2"));
        step(() -> ((Decal) selected()).setSize(1.5f, 1.5f, 0.3f));
        picture("d2-on-the-floor");
        step(() -> selected().setLocalTranslation(-2.5f, 2, 2));
        menu("Edit", "Put on what is below");
        step(() -> expect(Math.abs(selected().getLocalTranslation().y - 0.1f) < 0.01f, "It is not on the floor"));
        step(() -> write("Scenes/Signs.j3o"));
        step(() -> editor.getWindow().open("Scenes/Signs.j3o"));
        picture("d3-opened");
        step(() -> expectSavedUnchanged("Scenes/Signs.j3o"));
        menu("View", "Modern lighting");
        picture("d4-plain");
    }

    private void planTerrain() {
        menu("Add", "Light", "Sun");
        menu("Add", "Terrain...");
        picture("t1-panel");
        step(() -> clickText("Add", 0));
        step(() -> expect(terrain().getTotalSize() == 257, "There is no terrain"));
        step(() -> {
            editor.getWindow().getView().getCamera().setLocation(new Vector3f(0, 60, 110));
            editor.getWindow().getView().lookAt(new Vector3f());
        });
        picture("t2-hills");
        step(() -> clickText("Raise", 0));
        step(() -> before = terrain().getHeightMap());
        step(() -> hold(new Vector3f(0, height(0, 0), 0), 0));
        step(() -> wait = 40);
        picture("t3-raising");
        step(this::release);
        step(() -> expect(height(0, 0) > before[128 * 257 + 128] + 2, "The hill is " + height(0, 0)));
        step(() -> after = terrain().getHeightMap());
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> expect(Arrays.equals(before, terrain().getHeightMap()), "Undo has left something"));
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL | KeyEvent.SHIFT));
        step(() -> expect(Arrays.equals(after, terrain().getHeightMap()), "Redo has made something else"));
        step(() -> clickText("Flatten", 0));
        step(() -> hold(new Vector3f(30, height(30, 0), 0), 0));
        step(() -> wait = 40);
        step(this::release);
        picture("t4-flat-place");
        // Earth on the hill, and a picture on a part of the plain.
        step(() -> clickText("Paint", 0));
        step(() -> hold(new Vector3f(0, height(0, 0), 0), 0));
        step(() -> wait = 40);
        step(this::release);
        step(() -> clickText("3", 0));
        step(() -> hold(new Vector3f(30, height(30, 0), 0), 0));
        step(() -> wait = 40);
        step(this::release);
        picture("t4b-painted");
        step(() -> {
            editor.getWindow().getView().getCamera().setLocation(new Vector3f(35, 20, 40));
            editor.getWindow().getView().lookAt(new Vector3f(25, 5, 0));
        });
        picture("t4b-near");
        choosePicture("Picture", "Pond.jpg");
        picture("t4b-pond");
        choosePicture("Normal map", "Pond_normal.png");
        step(() -> expect(terrain().getMaterial().getParam("NormalMap_2") != null, "There is no normal map"));
        step(() -> key(KeyInput.KEY_ESCAPE, 0));
        picture("t4c-pictures");
        step(() -> key(KeyInput.KEY_ESCAPE, 0));
        // Writing the backup must not disturb the picture.
        step(() -> editor.getWindow().autosaveSoon());
        step(() -> write("Scenes/Hills.j3o"));
        step(() -> editor.getWindow().open("Scenes/Hills.j3o"));
        step(() -> {
            editor.getWindow().getView().getCamera().setLocation(new Vector3f(0, 60, 110));
            editor.getWindow().getView().lookAt(new Vector3f());
        });
        picture("t5-opened");
        step(() -> expectSavedUnchanged("Scenes/Hills.j3o"));
        step(() -> key(KeyInput.KEY_F5, 0));
        step(() -> wait = 30);
        picture("t6-playing");
        step(() -> key(KeyInput.KEY_F5, 0));
        step(() -> editor.getWindow().paint(patch(), "Textures/Terrain/BrickWall/BrickWall.j3m"));
        step(() -> clickText("Terrain", 0));
        picture("t7-other-material");
        step(() -> clickText("Give it layers", 0));
        step(() -> expect(terrain().getMaterial().getParam("NormalMap_2") != null, "The layers are lost"));
        picture("t8-layers-again");
    }

    /** From morning to night, and then with clouds and haze. */
    private void planSky() {
        menu("Add", "Sky");
        menu("Add", "Terrain...");
        step(() -> clickText("Add", 0));
        step(() -> clickText("Lighting", 0));
        step(() -> editor.getWindow().insert("Models/Ferrari/Car.j3o", new Vector3f(0, height(0, 0), 0)));
        step(() -> editor.getWindow().getDocument().getSelection().clear());
        step(() -> {
            editor.getWindow().getView().getCamera().setLocation(new Vector3f(6, height(0, 0) + 3, 14));
            editor.getWindow().getView().lookAt(new Vector3f(0, height(0, 0) + 2.5f, 0));
        });
        picture("s1-morning");
        step(() -> setNumber("Sun at noon", "120"));
        step(() -> setClock(12));
        picture("s2-noon");
        step(() -> setClock(17.3f));
        step(() -> setNumber("Turned by", "-120"));
        picture("s3-evening");
        step(() -> setClock(22));
        picture("s4-night");
        menu("View", "Grid");
        step(() -> clickSwitch("Moon and stars"));
        step(() -> setNumber("Size of the moon", "3"));
        step(() -> setClock(19.7f));
        step(() -> {
            Vector3f place = editor.getWindow().getView().getCamera().getLocation();
            Vector3f moon = SceneSky.of(editor.getWindow().getDocument()).getLightDirection(null);
            editor.getWindow().getView().lookAt(place.add(moon.mult(10)).subtract(0, 2, 0));
        });
        step(() -> wait = 3 * FRAMES);
        picture("s4-moon");
        step(() -> setNumber("Age of the moon", "9"));
        step(() -> wait = 3 * FRAMES);
        picture("s4-moon-other");
        menu("View", "Grid");
        step(() -> editor.getWindow().getView().lookAt(new Vector3f(0, height(0, 0) + 2.5f, 0)));
        for (int i = 0; i < 5; i++) {
            step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        }
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> clickSwitch("Clouds"));
        step(() -> { });
        step(() -> clickSwitch("Their shadows"));
        step(() -> setClock(15));
        step(() -> wait = 3 * FRAMES);
        picture("s5-clouds");
        step(() -> clickSwitch("Haze far away"));
        step(() -> { });
        step(() -> setNumber("Units in 1 km", "50"));
        step(() -> setNumber("Haze", "6"));
        step(() -> wait = 3 * FRAMES);
        picture("s6-haze");
        step(() -> write("Scenes/Sky.j3o"));
        step(() -> editor.getWindow().open("Scenes/Sky.j3o"));
        step(() -> wait = 3 * FRAMES);
        picture("s7-opened");
        step(() -> expectSavedUnchanged("Scenes/Sky.j3o"));
        step(() -> key(KeyInput.KEY_F5, 0));
        step(() -> wait = 3 * FRAMES);
        picture("s8-playing");
        step(() -> key(KeyInput.KEY_F5, 0));
        menu("Add", "Light", "Light probe");
        picture("s9-light-probe");
        step(() -> clickText("Lighting", 0));
        step(() -> clickText("Remove the sky", 0));
        picture("s10-removed");
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> { });
        step(() -> expect(SceneSky.of(editor.getWindow().getDocument()) != null, "The sky is lost"));
    }

    /** Clicks on the slider. */
    private void setClock(float hours) {
        UiElement slider = (UiElement) find("Time of day", 0).getParent().getChildren().get(1);
        Vector3f corner = slider.localToWorld(Vector3f.ZERO, null);
        float x = corner.x + slider.getWidth() * hours / 24;
        float y = corner.y - slider.getHeight() / 2;
        input().pointerMoved(x, y);
        input().pointerButton(PointerEvent.PRIMARY, true, x, y);
        input().pointerButton(PointerEvent.PRIMARY, false, x, y);
        float time = SceneSky.getTime(editor.getWindow().getDocument());
        expect(Math.abs(time - hours) < 1, "It is " + time + " and not " + hours);
    }

    /** Grass on the first layer, and trees that stay where nobody has painted anything else. */
    private void planPlants() {
        menu("Add", "Light", "Sun");
        menu("Add", "Plants...");
        picture("p1-no-terrain");
        menu("Add", "Terrain...");
        step(() -> clickText("Add", 0));
        step(() -> clickText("Plants", 0));
        step(() -> clickText("Add grass", 0));
        // Without a graphics card, a whole field would take minutes.
        step(() -> { });
        step(() -> Plants.setDistances(plants().getTypes().get(0), new float[] {8, 40, 0}));
        step(() -> plants().refresh());
        step(this::lookAtMiddle);
        step(() -> plants().loadNow());
        picture("p2-grass");
        step(() -> expect(plants().isFullyLoaded(), "The grass is not there"));
        // Under the panel Terrain, earth goes where the grass is.
        step(() -> clickText("Terrain", 0));
        step(() -> clickText("Paint", 0));
        step(() -> hold(new Vector3f(0, height(0, 0), 0), 0));
        step(() -> wait = 15);
        step(this::release);
        step(() -> key(KeyInput.KEY_ESCAPE, 0));
        step(() -> clickText("Plants", 0));
        step(() -> clickText("Everywhere", 0));
        step(() -> clickText("Layer 1", 0));
        step(() -> plants().loadNow());
        picture("p3-on-one-layer");
        choosePicture("Add a model", "Tree.mesh.j3o");
        step(() -> expect(plants().getTypes().size() == 2, "There are " + plants().getTypes().size() + " kinds of plants"));
        step(() -> plants().loadNow());
        picture("p4-trees");
        step(() -> clickText("Flat pictures far away", 0));
        step(() -> { });
        step(() -> expect(plants().getTypes().get(1).getImpostor() != null, "There are no pictures"));
        step(() -> {
            editor.getWindow().getView().getCamera().setLocation(new Vector3f(0, height(0, 0) + 40, 130));
            editor.getWindow().getView().lookAt(new Vector3f(0, height(0, 0), 0));
        });
        step(() -> plants().loadNow());
        picture("p4b-flat-pictures");
        step(() -> write("Scenes/Plants.j3o"));
        step(() -> editor.getWindow().open("Scenes/Plants.j3o"));
        step(this::lookAtMiddle);
        step(() -> plants().loadNow());
        picture("p5-opened");
        step(() -> expectSavedUnchanged("Scenes/Plants.j3o"));
        step(() -> key(KeyInput.KEY_F5, 0));
        step(() -> wait = 15);
        picture("p6-playing");
        step(() -> key(KeyInput.KEY_F5, 0));
        step(() -> editor.getWindow().getDocument().getSelection().set(terrain()));
        step(() -> key(KeyInput.KEY_DELETE, 0));
        step(() -> { });
        step(() -> expect(editor.getWindow().getDocument().getPlants().isEmpty(), "Plants grow on nothing"));
        step(() -> key(KeyInput.KEY_Z, KeyEvent.CTRL));
        step(() -> { });
        step(() -> expect(plants().getTerrain() == terrain(), "The plants are lost"));
    }

    private void lookAtMiddle() {
        editor.getWindow().getView().getCamera().setLocation(new Vector3f(0, height(0, 0) + 12, 34));
        editor.getWindow().getView().lookAt(new Vector3f(0, height(0, 0), 0));
    }

    private Vegetation plants() {
        return editor.getWindow().getDocument().getPlants().get(0);
    }

    private Geometry patch() {
        return editor.getWindow().getDocument().getTerrains().get(0).getPatches().get(36);
    }

    /** Looks for a picture in the list that a row opens. */
    private void choosePicture(String row, String file) {
        step(() -> click((UiElement) find(row, 0).getParent().getChildren().get(1)));
        step(() -> clickText("Search", 0));
        step(() -> input().text(file));
        step(() -> wait = 5);
        step(() -> clickText(file, 0));
        step(() -> key(KeyInput.KEY_ESCAPE, 0));
    }

    /** Presses the button on a point of the scene. */
    private void hold(Vector3f world, int modifiers) {
        held = inWindow(world);
        input().setModifiers(modifiers);
        input().pointerMoved(held.x, held.y);
        input().pointerButton(PointerEvent.PRIMARY, true, held.x, held.y);
    }

    private void release() {
        input().pointerButton(PointerEvent.PRIMARY, false, held.x, held.y);
        input().setModifiers(0);
    }

    private TerrainQuad terrain() {
        return editor.getWindow().getDocument().getTerrains().get(0).getTerrain();
    }

    private float height(float x, float z) {
        return terrain().getHeight(new Vector2f(x, z));
    }

    /** Two pictures in one file: a round sign and an arrow. */
    private static void drawSigns(Path file) {
        BufferedImage image = new BufferedImage(512, 256, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(200, 30, 20));
        g.fillOval(8, 8, 240, 240);
        g.setColor(Color.WHITE);
        g.fillRect(48, 104, 160, 48);
        g.setColor(new Color(250, 200, 30));
        g.fillPolygon(new int[] {384, 484, 424, 424, 344, 344, 284}, new int[] {16, 126, 126, 240, 240, 126, 126}, 7);
        g.dispose();
        try {
            Files.createDirectories(file.getParent());
            ImageIO.write(image, "png", file.toFile());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private void setNumber(String row, String text) {
        click((UiElement) find(row, 0).getParent().getChildren().get(1));
        key(KeyInput.KEY_A, KeyEvent.CTRL);
        input().text(text);
        key(KeyInput.KEY_RETURN, 0);
    }

    /** Drags an asset to a point of the scene. */
    private void dropOn(String asset, Vector3f world) {
        // The name can also be in the properties, which are on the right.
        UiElement from = null;
        for (int i = 0; find(asset, i) != null; i++) {
            UiElement next = find(asset, i);
            from = from == null || next.getWorldTranslation().x < from.getWorldTranslation().x ? next : from;
        }
        expect(from != null, "There is no " + asset);
        Vector2f end = inWindow(world);
        Vector3f start = from.localToWorld(new Vector3f(from.getWidth() / 2, -from.getHeight() / 2, 0), null);
        drag(new Vector2f(start.x, start.y), end.x - start.x, end.y - start.y);
    }

    private Vector2f inWindow(Vector3f world) {
        SceneView view = editor.getWindow().getView();
        Vector3f to = view.getCamera().getScreenCoordinates(world);
        float scale = view.getCamera().getWidth() / view.getWidth();
        Vector3f end = view.localToWorld(new Vector3f(to.x / scale, to.y / scale - view.getHeight(), 0), null);
        return new Vector2f(end.x, end.y);
    }

    private void clickSwitch(String name) {
        click((UiElement) find(name, 0).getParent().getChildren().get(1));
    }

    /** Turns something, as a game could do. */
    public static final class RotateControl extends AbstractControl {
        @Override
        protected void controlUpdate(float tpf) {
            spatial.rotate(0, tpf, 0);
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
            // It only turns.
        }
    }

    /** A control that needs the game that it is made for. */
    public static final class FailingControl extends AbstractControl {
        @Override
        protected void controlUpdate(float tpf) {
            throw new IllegalStateException("There is no game");
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
            // It never gets here.
        }
    }

    /** A control that fails while it is drawn, once it was updated. */
    public static final class FailingRenderControl extends AbstractControl {
        private boolean updated;

        @Override
        protected void controlUpdate(float tpf) {
            updated = true;
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
            if (updated) {
                throw new IllegalStateException("There is no game to draw");
            }
        }
    }

    /** Opens a scene of a game, and saves it under another name. */
    private void planTour() {
        step(() -> timed("Opening", () -> editor.getWindow().open(scene)));
        picture("t1-scene");
        step(() -> {
            Node root = (Node) editor.getWindow().getDocument().getRoot();
            timed("Selecting", () -> editor.getWindow().getDocument().getSelection().set(root.getChild(0)));
        });
        picture("t2-selected");
        step(() -> {
            List<Spatial> empty = editor.getWindow().getDocument().getEmptyNodes();
            System.out.println(empty.size() + " empty nodes");
            if (!empty.isEmpty()) {
                editor.getWindow().getDocument().getSelection()
                        .set(empty.subList(empty.size() / 2, Math.min(empty.size(), empty.size() / 2 + 20)));
            }
        });
        step(() -> key(KeyInput.KEY_F, 0));
        picture("t2b-empty-node");
        step(() -> timed("Saving", () -> write("Scenes/Tour.j3o")));
        picture("t3-saved");
        step(() -> timed("Opening the copy", () -> editor.getWindow().open("Scenes/Tour.j3o")));
        picture("t4-copy");
        timeFrames("with");
        menu("View", "Empty nodes");
        timeFrames("without");
    }

    private void timeFrames(String how) {
        long[] start = new long[1];
        step(() -> start[0] = System.nanoTime());
        step(() -> wait = 30);
        step(() -> System.out.printf("30 frames %s markers take %.0f ms%n", how, (System.nanoTime() - start[0]) / 1e6));
    }

    private static void timed(String what, Runnable command) {
        long start = System.nanoTime();
        command.run();
        System.out.printf("%s takes %.0f ms%n", what, (System.nanoTime() - start) / 1e6);
    }

    /** Moves slowly past a scene, to see noise and flicker. */
    private void planMotion() {
        menu("Add", "Shape", "Floor");
        menu("Add", "Light", "Sun");
        step(() -> editor.getWindow().insert("Models/Ferrari/Car.j3o", new Vector3f(0, 0, 0)));
        step(() -> editor.getWindow().getDocument().getSelection().clear());
        step(() -> wait = 2 * FRAMES);
        Vector2f place = new Vector2f(500, 500);
        step(() -> {
            input().pointerMoved(place.x, place.y);
            input().pointerButton(PointerEvent.SECONDARY, true, place.x, place.y);
            // Far enough to count as dragging.
            input().pointerMoved(place.x += 10, place.y);
        });
        for (int i = 0; i < 10; i++) {
            int number = i;
            step(() -> {
                save("m" + number);
                input().pointerMoved(++place.x, place.y);
                wait = 1;
            });
        }
        step(() -> {
            save("m10");
            input().pointerButton(PointerEvent.SECONDARY, false, place.x, place.y);
            wait = 3 * FRAMES;
        });
        // The first one shows the same view as the last one of the motion.
        for (int i = 0; i < 4; i++) {
            int number = i;
            step(() -> {
                save("still" + number);
                wait = 1;
            });
        }
    }

    private void expectSavedUnchanged(String model) {
        try {
            write("Scenes/Copy.j3o");
            SceneFiles files = new SceneFiles(editor.getAssetManager());
            Spatial original = files.open(model).scene;
            Spatial copy = files.open("Scenes/Copy.j3o").scene;
            for (Spatial scene : List.of(original, copy)) {
                // Some files hold no bounds, which every update computes again.
                scene.updateGeometricState();
                // Every start of a game sets how the buffers of animated meshes are uploaded.
                scene.depthFirstTraversal(new SceneGraphVisitorAdapter() {
                    @Override
                    public void visit(Geometry geometry) {
                        if (geometry.getMesh().isAnimated()) {
                            geometry.getMesh().prepareForAnim(false);
                        }
                    }
                });
            }
            String difference = SceneComparison.compare(original, copy);
            expect(difference == null, "Saving has changed " + difference + " of " + model);
        } catch (IOException | SceneFiles.SceneFileException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void write(String name) {
        editor.getWindow().write(name, assets.get(0).resolve(name), () -> { });
    }

    private Spatial part(String name) {
        return ((Node) editor.getWindow().getDocument().getRoot()).getChild(name);
    }

    private void doubleClickText(String text) {
        clickText(text, 0);
        clickText(text, 0);
    }

    private void step(Runnable command) {
        steps.add(command);
    }

    private void picture(String name) {
        // One more step, so that everything before it is shown.
        steps.add(() -> wait = FRAMES);
        steps.add(() -> save(name));
    }

    private void menu(String... texts) {
        for (String text : texts) {
            step(() -> clickText(text, 0));
        }
    }

    private static void expect(boolean right, String message) {
        if (!right) {
            throw new AssertionError(message);
        }
    }

    private Spatial selected() {
        return editor.getWindow().getDocument().getSelection().getLast();
    }

    private Vector2f gizmoTip(Vector3f axis) {
        Camera camera = editor.getWindow().getView().getCamera();
        UiElement view = editor.getWindow().getView();
        Vector3f middle = camera.getScreenCoordinates(selected().getWorldTranslation());
        Vector3f beside = camera.getScreenCoordinates(selected().getWorldTranslation().add(axis));
        Vector2f direction = new Vector2f(beside.x - middle.x, beside.y - middle.y).normalizeLocal().multLocal(60);
        Vector3f corner = view.localToWorld(Vector3f.ZERO, null);
        float scale = camera.getWidth() / view.getWidth();
        return new Vector2f(corner.x + (middle.x + direction.x) / scale,
                corner.y - view.getHeight() + (middle.y + direction.y) / scale);
    }

    // ---------------------------------------------------------------- input

    private UiInput input() {
        return editor.getWindow().getScreen().getContext().getInput();
    }

    private void drag(Vector2f from, float dx, float dy) {
        input().pointerMoved(from.x, from.y);
        input().pointerButton(PointerEvent.PRIMARY, true, from.x, from.y);
        for (int i = 1; i <= 10; i++) {
            input().pointerMoved(from.x + dx * i / 10, from.y + dy * i / 10);
        }
        input().pointerButton(PointerEvent.PRIMARY, false, from.x + dx, from.y + dy);
    }

    private void clickText(String text, int index) {
        UiElement found = find(text, index);
        expect(found != null, "There is no text " + text);
        click(found);
    }

    private void click(UiElement e) {
        Vector3f corner = e.localToWorld(Vector3f.ZERO, null);
        float x = corner.x + e.getWidth() / 2;
        float y = corner.y - e.getHeight() / 2;
        input().pointerMoved(x, y);
        input().pointerButton(PointerEvent.PRIMARY, true, x, y);
        input().pointerButton(PointerEvent.PRIMARY, false, x, y);
    }

    private void key(int code, int modifiers) {
        input().setModifiers(modifiers);
        input().key(code, true, false);
        input().key(code, false, false);
        input().setModifiers(0);
    }

    /** Finds a label with a text, the last ones first, because menus are on top. */
    private UiElement find(String text, int index) {
        List<UiElement> found = new ArrayList<>();
        Node top = editor.getWindow().getScreen();
        while (top.getParent() != null) {
            top = top.getParent();
        }
        collect(top, text, found);
        return index < found.size() ? found.get(found.size() - 1 - index) : null;
    }

    private static void collect(Spatial s, String text, List<UiElement> found) {
        if (s instanceof UiElement && !((UiElement) s).isShown()) {
            return;
        }
        if (s instanceof Label && ((Label) s).getText().equals(text)) {
            found.add((UiElement) s);
        }
        if (s instanceof Node) {
            ((Node) s).getChildren().forEach(child -> collect(child, text, found));
        }
    }

    // ------------------------------------------------------------- pictures

    private void save(String name) {
        SimpleApplication app = editor;
        Camera camera = app.getGuiViewPort().getCamera();
        int width = camera.getWidth();
        int height = camera.getHeight();
        ByteBuffer pixels = BufferUtils.createByteBuffer(width * height * 4);
        app.getRenderer().readFrameBuffer((FrameBuffer) null, pixels);
        try (OutputStream out = Files.newOutputStream(pictures.resolve(name + ".png"))) {
            JmeSystem.writeImageFile(out, "png", pixels, width, height);
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
