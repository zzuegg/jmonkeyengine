/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package org.jmonkeyengine.screenshottests.navigation;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.navigation.NavAgent;
import com.jme3.navigation.NavLink;
import com.jme3.navigation.NavMeshSettings;
import com.jme3.navigation.NavigationState;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import org.jmonkeyengine.screenshottests.testframework.desktop.DesktopRunner;
import org.jmonkeyengine.screenshottests.testframework.desktop.ScreenshotTestDesktopBase;
import org.junit.jupiter.api.Test;

import static org.jmonkeyengine.screenshottests.testframework.ScreenshotTestBase.screenshotTest;

/**
 * Two groups that have met in a door, after some seconds: the red ones come from the back and the
 * blue ones from the front. Both keep to their right. The green ones climb onto a platform, and
 * one after another uses the ladder. The white noses show where they look.
 */
public class TestNavAgents extends ScreenshotTestDesktopBase {

    private static final float FRAME = 1f / 60f;

    private AssetManager assetManager;

    private Material createMaterial(ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", color);
        material.setColor("Ambient", color);
        return material;
    }

    private void addBox(Node level, ColorRGBA color, Vector3f min, Vector3f max) {
        Geometry box = new Geometry("Box", new Box(min, max));
        box.setMaterial(createMaterial(color));
        level.attachChild(box);
    }

    private void addAgent(Node parent, NavigationState navigation, ColorRGBA color, Vector3f start,
            Vector3f goal) {
        Geometry body = new Geometry("Body", new Cylinder(2, 24, 0.4f, 1.6f, true));
        body.setMaterial(createMaterial(color));
        body.rotate(FastMath.HALF_PI, 0f, 0f);
        body.setLocalTranslation(0f, 0.8f, 0f);
        Geometry nose = new Geometry("Nose", new Box(0.1f, 0.1f, 0.2f));
        nose.setMaterial(createMaterial(ColorRGBA.White));
        nose.setLocalTranslation(0f, 1.5f, 0.45f);
        Node character = new Node("Character");
        character.attachChild(body);
        character.attachChild(nose);
        character.setLocalTranslation(start);
        NavAgent agent = new NavAgent(navigation);
        agent.moveTo(goal);
        character.addControl(agent);
        parent.attachChild(character);
    }

    @Test
    public void testNavAgents() {
        screenshotTest(new BaseAppState() {
            @Override
            protected void initialize(Application app) {
                assetManager = app.getAssetManager();
                show((SimpleApplication) app);
            }

            @Override
            protected void cleanup(Application app) {
            }

            @Override
            protected void onEnable() {
            }

            @Override
            protected void onDisable() {
            }
        }).run(new DesktopRunner());
    }

    private void show(SimpleApplication app) {
        app.getViewPort().setBackgroundColor(new ColorRGBA(0.45f, 0.6f, 0.8f, 1f));
        app.getCamera().setLocation(new Vector3f(-2f, 17f, 15f));
        app.getCamera().lookAt(new Vector3f(1f, 0f, 0f), Vector3f.UNIT_Y);
        Node rootNode = app.getRootNode();
        rootNode.addLight(new DirectionalLight(
                new Vector3f(-0.5f, -1f, -0.4f).normalizeLocal(), ColorRGBA.White));
        rootNode.addLight(new AmbientLight(new ColorRGBA(0.4f, 0.4f, 0.45f, 1f)));

        Node level = new Node("Level");
        ColorRGBA stone = new ColorRGBA(0.52f, 0.5f, 0.46f, 1f);
        addBox(level, new ColorRGBA(0.3f, 0.4f, 0.22f, 1f), new Vector3f(-14f, -1f, -12f),
                new Vector3f(14f, 0f, 12f));
        addBox(level, stone, new Vector3f(-14f, 0f, -0.3f), new Vector3f(-4.5f, 2f, 0.3f));
        addBox(level, stone, new Vector3f(-0.5f, 0f, -0.3f), new Vector3f(6f, 2f, 0.3f));
        addBox(level, stone, new Vector3f(6f, 0f, -6f), new Vector3f(14f, 2.5f, 6f));
        rootNode.attachChild(level);

        NavigationState navigation = new NavigationState(new NavMeshSettings());
        navigation.setExecutor(Runnable::run); // always in the same order
        navigation.addScene(level);
        navigation.getNavMesh().addLink(new NavLink("ladder", new Vector3f(5.4f, 0f, 3.5f),
                new Vector3f(6.6f, 2.5f, 3.5f)));
        navigation.finishUpdates();

        // Isn't attached, so that the picture doesn't depend on the frame rate
        Node characters = new Node("Characters");
        ColorRGBA red = new ColorRGBA(0.8f, 0.15f, 0.1f, 1f);
        ColorRGBA blue = new ColorRGBA(0.1f, 0.25f, 0.8f, 1f);
        ColorRGBA green = new ColorRGBA(0.1f, 0.6f, 0.2f, 1f);
        for (int i = 0; i < 12; ++i) {
            float x = i % 4 * 1.2f - 4.3f;
            float z = 4f + i / 4 * 1.2f;
            addAgent(characters, navigation, red, new Vector3f(x, 0f, -z), new Vector3f(x, 0f, z));
            addAgent(characters, navigation, blue, new Vector3f(x, 0f, z), new Vector3f(x, 0f, -z));
        }
        for (int i = 0; i < 4; ++i) {
            addAgent(characters, navigation, green, new Vector3f(3f - i * 1.2f, 0f, 9f),
                    new Vector3f(11f, 2.5f, i * 2f - 3f));
        }
        for (int i = 0; i < 270; ++i) {
            characters.updateLogicalState(FRAME);
            navigation.update(FRAME);
        }
        navigation.stop();
        rootNode.attachChild(characters);
    }
}
