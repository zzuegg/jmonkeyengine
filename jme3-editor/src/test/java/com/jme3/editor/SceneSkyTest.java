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

import com.jme3.asset.AssetManager;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.atmosphere.AerialPerspectiveTechnique;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.atmosphere.CloudShadowTechnique;
import com.jme3.atmosphere.CloudsTechnique;
import com.jme3.atmosphere.NightSky;
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightProbe;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.system.JmeSystem;
import com.jme3.system.NullRenderer;
import com.jme3.ui.UiContext;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.ValueElement;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Changes the sky without a window. */
class SceneSkyTest {

    @TempDir
    private Path folder;
    private AssetManager assetManager;
    private SceneDocument document;
    private SceneLook look;
    private SkyPanel panel;
    private UiRoot screen;
    private Node root;

    @BeforeEach
    void setUp() {
        assetManager = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        assetManager.registerLocator(folder.toString(), FileLocator.class);
        root = new Node("Scene");
        document = new SceneDocument();
        document.open(root, null, List.of(), null);
        look = new SceneLook(document, new ViewPort("View", new Camera(8, 8)), new RenderManager(new NullRenderer()),
                assetManager, LightProbe::new, sky -> new LightProbe());
        panel = new SkyPanel(document, look, assetManager, new NullRenderer());
        screen = new UiRoot(new UiContext(assetManager), 800, 1600);
        screen.add(panel.getPanel());
        frame();
    }

    private void frame() {
        document.update();
        look.update();
        panel.update();
        screen.update(0.02f);
    }

    /** Finds the widget behind a name. */
    private static UiElement find(UiElement in, String name) {
        List<UiElement> elements = in.getElements();
        for (int i = 0; i < elements.size(); i++) {
            if (i > 0 && elements.get(i - 1) instanceof Label && ((Label) elements.get(i - 1)).getText().equals(name)) {
                return elements.get(i);
            }
            UiElement found = find(elements.get(i), name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private void set(String name, Object value) throws Exception {
        UiElement field = find(panel.getPanel(), name);
        assertNotNull(field, name);
        Method edit = ValueElement.class.getDeclaredMethod("edit", Object.class);
        edit.setAccessible(true);
        edit.invoke(field, value);
        Method finish = ValueElement.class.getDeclaredMethod("finishEdit");
        finish.setAccessible(true);
        finish.invoke(field);
        frame();
    }

    private void undo() {
        document.getHistory().undo();
        frame();
    }

    private String state() {
        DirectionalLight sun = document.getSun();
        Atmosphere sky = SceneSky.of(document);
        FrameGraph graph = SceneDocument.lightingOf(root);
        return (sun == null ? "" : sun.getDirection() + " " + sun.getColor()) + (sky == null ? ""
                : " " + SceneSky.getPlace(document) + sky.getSunIlluminance(null) + SceneSky.getDust(sky.getParameters())
                + (sky.getNightSky() == null ? "" : sky.getNightSky().getMoonBrightness() + " "
                + sky.getNightSky().getMoonAngularRadius()))
                + (graph == null ? "" : new TechniqueChoices(graph).getWanted());
    }

    @Test
    void sunFollowsTheClock() {
        for (float turn : new float[] {0, 70, -200}) {
            for (float noon : new float[] {20, 60, 120}) {
                panel.add();
                SceneSky.setTurn(document, turn);
                SceneSky.setNoon(document, noon);
                for (float hours = 0; hours < 24; hours += 0.75f) {
                    SceneSky.setTime(document, hours);
                    assertEquals(hours, SceneSky.getTime(document), 0.01f);
                    assertEquals(noon, SceneSky.getNoon(document), 0.01f);
                    boolean day = hours > 6 && hours < 18;
                    assertEquals(day, document.getSun().getDirection().y < -1e-5f, "at " + hours);
                }
            }
        }
        SceneSky.setTime(document, 12);
        assertEquals(Math.sin(Math.toRadians(60)), -document.getSun().getDirection().y, 1e-4f);
    }

    @Test
    void sunThatWasThereStays() {
        DirectionalLight sun = new DirectionalLight(new Vector3f(0.7f, -1, -0.3f).normalizeLocal(), ColorRGBA.Blue);
        root.addLight(sun);
        frame();
        Vector3f direction = sun.getDirection().clone();
        panel.add();
        frame();
        assertSame(sun, document.getSun());
        assertEquals(direction, sun.getDirection());
        // The same clock leads back to the same place.
        float hours = SceneSky.getTime(document);
        SceneSky.setTime(document, 9);
        SceneSky.setTime(document, hours);
        assertTrue(direction.distance(sun.getDirection()) < 1e-3f, sun.getDirection() + " and not " + direction);
        assertTrue(sun.getColor().r > sun.getColor().b);
        undo();
        assertEquals(ColorRGBA.Blue, sun.getColor());
        assertNull(SceneSky.of(document));
    }

    @Test
    void everythingCanBeUndone() throws Exception {
        List<String> states = new ArrayList<>(List.of(state()));
        panel.add();
        frame();
        states.add(state());
        Object[][] changes = {{"Time of day", 17.5f}, {"Sun at noon", 45.0}, {"Turned by", 33.0}, {"Time of day", 3f},
            {"Brightness", 7.0}, {"Haze", 3.3}, {"Clouds", true}, {"Their shadows", true}, {"Haze far away", true},
            {"Clouds", false}, {"Time of day", 12f}};
        for (Object[] change : changes) {
            set((String) change[0], change[1]);
            states.add(state());
        }
        SceneSky.remove(document);
        frame();
        states.add(state());
        for (int i = states.size() - 2; i >= 0; i--) {
            undo();
            assertEquals(states.get(i), state(), "Step " + i);
        }
        for (int i = 1; i < states.size(); i++) {
            document.getHistory().redo();
            frame();
            assertEquals(states.get(i), state(), "Step " + i);
        }
    }

    /** Directions are normalized again when they come back, which can change the last digit. */
    private String rounded() {
        return Pattern.compile("-?\\d+\\.\\d+(E-?\\d+)?").matcher(state())
                .replaceAll(number -> String.format("%.4f", Double.parseDouble(number.group()) + 0.0));
    }

    private void setNight(boolean wanted) {
        SceneSky.setNight(document, wanted);
        frame();
    }

    @Test
    void moonIsTheLightAtNight() throws Exception {
        panel.add();
        setNight(true);
        Atmosphere sky = SceneSky.of(document);
        for (float turn : new float[] {0, 70}) {
            SceneSky.setTurn(document, turn);
            for (float hours = 0; hours < 24; hours += 0.25f) {
                SceneSky.setTime(document, hours);
                frame();
                frame();
                assertEquals(hours, SceneSky.getTime(document), 0.01f);
                assertEquals(60, SceneSky.getNoon(document), 0.01f);
                Vector3f light = document.getSun().getDirection().negate();
                assertTrue(light.distance(sky.getLightDirection(null)) < 1e-5f, "at " + hours);
                if (hours < 4 || hours > 20) {
                    assertTrue(sky.isMoonlit() && light.y > 0 && document.getSun().getColor().g > 0, "at " + hours);
                }
            }
        }
        // The full moon stands where the sun was half a day before.
        SceneSky.setTime(document, 23);
        Vector3f moon = sky.getLightDirection(null);
        SceneSky.setTime(document, 11);
        assertTrue(moon.distance(sky.getSunDirection(null)) < 1e-4f);
        // Seven days after the new moon it follows the sun by six hours.
        SceneSky.setMoonAge(document, SceneSky.MONTH / 4);
        SceneSky.setTime(document, 18);
        assertTrue(sky.getNightSky().getMoonDirection(null).distance(sky.getSunDirection(null).negate()) > 1);
        assertEquals(Math.sin(Math.toRadians(60)), sky.getNightSky().getMoonDirection(null).y, 1e-3f);
    }

    @Test
    void nightCanBeUndone() throws Exception {
        List<String> states = new ArrayList<>();
        panel.add();
        frame();
        states.add(rounded());
        set("Time of day", 22f);
        states.add(rounded());
        set("Moon and stars", true);
        states.add(rounded());
        Object[][] changes = {{"Age of the moon", 12.0}, {"Moonlight", 0.05}, {"Time of day", 12f},
            {"Time of day", 1f}, {"Size of the moon", 3.0}, {"Turned by", 50.0}, {"Moon and stars", false}};
        for (Object[] change : changes) {
            set((String) change[0], change[1]);
            states.add(rounded());
        }
        assertEquals(1, SceneSky.getTime(document), 0.01f);
        for (int i = states.size() - 2; i >= 0; i--) {
            undo();
            assertEquals(states.get(i), rounded(), "Step " + i);
        }
        for (int i = 1; i < states.size(); i++) {
            document.getHistory().redo();
            frame();
            assertEquals(states.get(i), rounded(), "Step " + i);
        }
    }

    @Test
    void turningTheLightAtNightDoesNotMakeItDay() throws Exception {
        panel.add();
        setNight(true);
        SceneSky.setTime(document, 23);
        frame();
        LightHandle handle = document.getHandle(document.getSun());
        Vector3f direction = document.getSun().getDirection().clone();
        handle.setLocalRotation(new Quaternion().fromAngles(1, 1, 0));
        frame();
        frame();
        assertEquals(23, SceneSky.getTime(document), 0.01f);
        assertTrue(direction.distance(document.getSun().getDirection()) < 1e-5f);
        // By day it moves the sun, also below the horizon, and undo brings it back.
        SceneSky.setTime(document, 12);
        frame();
        Vector3f noon = document.getSun().getDirection().clone();
        handle.setLocalRotation(new Quaternion().lookAt(new Vector3f(0.1f, 1, 0), Vector3f.UNIT_Z));
        frame();
        frame();
        // It stops at dusk, where it is not the moon yet.
        assertEquals(-0.13f, SceneSky.of(document).getSunDirection(null).y, 1e-4f);
        assertTrue(!SceneSky.of(document).isMoonlit());
        handle.setLocalRotation(new Quaternion().lookAt(noon, Vector3f.UNIT_Y));
        frame();
        assertEquals(12, SceneSky.getTime(document), 0.01f);
    }

    @Test
    void theMoonFollowsASunThatIsTurnedByHand() {
        panel.add();
        setNight(true);
        SceneSky.setTime(document, 12);
        frame();
        LightHandle handle = document.getHandle(document.getSun());
        handle.setLocalRotation(new Quaternion().lookAt(new Vector3f(0.4f, -0.5f, 0.7f), Vector3f.UNIT_Y));
        frame();
        Atmosphere sky = SceneSky.of(document);
        // A full moon is on the path of the sun, half a day later.
        assertEquals(-sky.getSunDirection(null).y, sky.getNightSky().getMoonDirection(null).y, 1e-3f);
        assertTrue(sky.getNightSky().getMoonDirection(null).distance(sky.getSunDirection(null).negate()) < 1e-3f);
    }

    @Test
    void theLightCanBeTurnedAgainWithoutASky() {
        panel.add();
        setNight(true);
        SceneSky.setTime(document, 23);
        frame();
        DirectionalLight light = document.getSun();
        SceneSky.remove(document);
        frame();
        document.getHandle(light).setLocalRotation(new Quaternion().lookAt(new Vector3f(0, -1, 1), Vector3f.UNIT_Y));
        frame();
        assertTrue(light.getDirection().distance(new Vector3f(0, -1, 1).normalizeLocal()) < 1e-4f);
    }

    @Test
    void starsTurnWithoutASun() {
        panel.add();
        setNight(true);
        document.getSelection().set(document.getHandle(document.getSun()));
        new SceneCommands(document, assetManager).delete();
        frame();
        NightSky night = SceneSky.of(document).getNightSky();
        Quaternion before = night.getStarRotation(null);
        SceneSky.setTime(document, 23);
        frame();
        assertTrue(Math.abs(before.dot(night.getStarRotation(null))) < 0.9f);
    }

    @Test
    void timeAndTurnComeBackInOneFrame() throws Exception {
        panel.add();
        setNight(true);
        set("Time of day", 12f);
        LightHandle handle = document.getHandle(document.getSun());
        Quaternion before = handle.getLocalRotation().clone();
        Quaternion after = new Quaternion().lookAt(new Vector3f(0.4f, -0.5f, 0.7f), Vector3f.UNIT_Y);
        document.getHistory().run("turn", () -> handle.setLocalRotation(after), () -> handle.setLocalRotation(before));
        frame();
        set("Time of day", 23f);
        document.getHistory().undo();
        document.getHistory().undo();
        frame();
        frame();
        assertEquals(12, SceneSky.getTime(document), 0.01f);
    }

    @Test
    void nightIsSaved() throws Exception {
        panel.add();
        setNight(true);
        SceneSky.setTime(document, 2);
        SceneSky.setMoonAge(document, 10);
        frame();
        look.release();
        SceneFiles files = new SceneFiles(assetManager);
        files.save(root, folder.resolve("Night.j3o"), List.of());
        Spatial read = files.open("Night.j3o").scene;
        assertNull(SceneComparison.compare(root, read));
        document.open(read, "Night.j3o", List.of(), null);
        frame();
        assertNull(SceneComparison.compare(root, read));
        assertEquals(2, SceneSky.getTime(document), 0.01f);
        assertEquals(10, SceneSky.getMoonAge(document));
        assertTrue(SceneSky.of(document).isMoonlit());
    }

    @Test
    void cloudsCastShadowsBeforeTheSun() throws Exception {
        panel.add();
        frame();
        set("Clouds", true);
        set("Their shadows", true);
        List<RenderTechnique> all = new TechniqueChoices(SceneDocument.lightingOf(root)).getWanted();
        int shadows = -1;
        int sun = -1;
        for (int i = 0; i < all.size(); i++) {
            shadows = all.get(i) instanceof CloudShadowTechnique ? i : shadows;
            sun = all.get(i) instanceof CascadedSunShadows ? i : sun;
        }
        assertTrue(shadows >= 0 && shadows < sun, all.toString());
        set("Clouds", false);
        assertNull(SceneDocument.lightingOf(root).getTechnique(CloudShadowTechnique.class));
    }

    @Test
    void skyIsSaved() throws Exception {
        panel.add();
        frame();
        set("Time of day", 8f);
        set("Haze", 4.0);
        set("Clouds", true);
        set("Covered", 0.7);
        set("Their shadows", true);
        set("Haze far away", true);
        look.release();
        SceneFiles files = new SceneFiles(assetManager);
        files.save(root, folder.resolve("Sky.j3o"), List.of());
        Spatial read = files.open("Sky.j3o").scene;
        assertNull(SceneComparison.compare(root, read));
        // A game finds everything, and all of it belongs together.
        Atmosphere sky = assetManager.loadModel("Sky.j3o").getUserData("Atmosphere");
        FrameGraph graph = assetManager.loadModel("Sky.j3o").getUserData("FrameGraph");
        CloudsTechnique clouds = graph.getTechnique(CloudsTechnique.class);
        assertSame(sky, clouds.getAtmosphere());
        assertSame(sky, graph.getTechnique(AerialPerspectiveTechnique.class).getAtmosphere());
        assertSame(clouds, graph.getTechnique(CloudShadowTechnique.class).getClouds());
        assertEquals(0.7f, clouds.getParameters().getCoverage());
        assertEquals(4, SceneSky.getHaze(sky.getParameters()), 1e-4f);
        document.open(read, "Sky.j3o", List.of(), null);
        assertEquals(8, SceneSky.getTime(document), 0.01f);
    }

    @Test
    void otherSunsKeepTheirColor() {
        SceneCommands commands = new SceneCommands(document, assetManager);
        DirectionalLight first = new DirectionalLight(new Vector3f(1, -1, 0).normalizeLocal(), ColorRGBA.White);
        DirectionalLight second = new DirectionalLight(new Vector3f(0, -1, 1).normalizeLocal(), ColorRGBA.Blue);
        root.addLight(first);
        root.addLight(second);
        frame();
        panel.add();
        frame();
        document.getSelection().set(document.getHandle(first));
        commands.delete();
        frame();
        assertEquals(ColorRGBA.Blue, second.getColor());
        SceneSky.useSun(document, second);
        frame();
        assertTrue(second.getColor().r > second.getColor().b);
        assertTrue(second.getDirection().negate().distance(SceneSky.of(document).getSunDirection(null)) < 1e-5f);
        while (document.getHistory().getUndoAction().isEnabled()) {
            undo();
        }
        assertEquals(ColorRGBA.White, first.getColor());
        assertEquals(ColorRGBA.Blue, second.getColor());
    }

    @Test
    void timeComesBackWithADeletedSun() throws Exception {
        panel.add();
        frame();
        set("Time of day", 17f);
        document.getSelection().set(document.getHandle(document.getSun()));
        new SceneCommands(document, assetManager).delete();
        frame();
        // Both in one frame.
        document.getHistory().undo();
        document.getHistory().undo();
        frame();
        assertEquals(10, SceneSky.getTime(document), 0.01f);
    }

    @Test
    void undoWhilePlayingChangesTheScene() throws Exception {
        panel.add();
        frame();
        set("Time of day", 17f);
        ScenePlayer player = new ScenePlayer(document, new SceneFiles(assetManager));
        player.playScene();
        frame();
        document.getHistory().undo();
        player.stop();
        frame();
        assertEquals(10, SceneSky.getTime(document), 0.01f);
    }

    @Test
    void typingAfterUndoIsIgnored() throws Exception {
        panel.add();
        frame();
        UiElement field = find(panel.getPanel(), "Haze");
        document.getHistory().undo();
        Method edit = ValueElement.class.getDeclaredMethod("edit", Object.class);
        edit.setAccessible(true);
        edit.invoke(field, 5.0);
        UiElement clock = find(panel.getPanel(), "Time of day");
        edit.invoke(clock, 5f);
        frame();
        assertNull(SceneSky.of(document));
        assertTrue(document.getHistory().getRedoAction().isEnabled());
    }

    @Test
    void lightWithoutADirectionIsNoSun() {
        DirectionalLight broken = new DirectionalLight();
        broken.setDirection(new Vector3f());
        root.addLight(broken);
        frame();
        panel.add();
        frame();
        assertTrue(SceneSky.sunOf(root) != broken);
        SceneSky.sunOf(root).setDirection(new Vector3f());
        frame();
        look.release();
    }
}
