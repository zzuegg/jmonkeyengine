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
package jme3test.model.anim;

import com.jme3.anim.AnimComposer;
import com.jme3.anim.crowd.BakedClips;
import com.jme3.anim.crowd.CrowdLevel;
import com.jme3.anim.crowd.CrowdNode;
import com.jme3.app.SimpleApplication;
import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;

/**
 * A thousand characters with their own animations. Press the space bar to
 * switch between drawing them one by one, as a crowd, as a crowd with levels by
 * distance, and as a crowd that plays baked clips, and watch the frame rate and the number of objects.
 */
public class TestCrowd extends SimpleApplication {

    private static final int SIDE = 32;
    private static final String[] CLIPS = {"Dodge", "Walk", "pull", "push"};

    private static final CrowdLevel[] LEVELS = {new CrowdLevel(0f, 1, false), new CrowdLevel(30f, 2, false),
        new CrowdLevel(45f, 4, false), new CrowdLevel(60f, 4, true)};

    private final List<Spatial> characters = new ArrayList<>();
    private CrowdNode crowd;
    private BitmapText hint;
    private BakedClips bakedClips;
    private Mode mode = Mode.Crowd;

    private enum Mode {
        OneByOne("Drawn one by one"),
        Crowd("Drawn as a crowd"),
        Levels("Drawn as a crowd, with less work for distant characters"),
        BakedCrowd("Drawn as a crowd that plays baked clips");

        final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    public static void main(String[] args) {
        new TestCrowd().start();
    }

    @Override
    public void simpleInitApp() {
        flyCam.setMoveSpeed(30f);
        cam.setLocation(new Vector3f(0f, 25f, 45f));
        cam.lookAt(new Vector3f(0f, 0f, 5f), Vector3f.UNIT_Y);
        viewPort.setBackgroundColor(ColorRGBA.DarkGray);
        rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.4f)));
        rootNode.addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1f).normalizeLocal()));

        crowd = new CrowdNode("crowd");
        rootNode.attachChild(crowd);

        Spatial model = assetManager.loadModel("Models/Oto/Oto.j3o");
        model.setLocalScale(0.2f);
        bakedClips = BakedClips.bake(model, 30f, CLIPS);
        for (int i = 0; i < SIDE * SIDE; i++) {
            Spatial character = CrowdNode.cloneCharacter(model);
            character.setLocalTranslation((i % SIDE - SIDE / 2f) * 2f, 1f, (i / SIDE - SIDE / 2f) * 2f);
            character.rotate(0f, i, 0f);
            crowd.addCharacter(character);
            characters.add(character);

            AnimComposer composer = character.getControl(AnimComposer.class);
            composer.setCurrentAction(CLIPS[i % CLIPS.length]);
            composer.setTime(i * 0.37 % 1.0 * composer.getCurrentAction().getLength());
        }

        hint = new BitmapText(guiFont);
        hint.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(hint);
        updateHint();

        inputManager.addMapping("toggle", new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addListener((ActionListener) (name, isPressed, tpf) -> {
            if (isPressed) {
                toggle();
            }
        }, "toggle");
    }

    private void toggle() {
        mode = Mode.values()[(mode.ordinal() + 1) % Mode.values().length];
        for (Spatial character : characters) {
            if (mode == Mode.OneByOne) {
                crowd.removeCharacter(character);
            } else {
                crowd.addCharacter(character);
                crowd.setBakedClips(character, mode == Mode.Levels || mode == Mode.BakedCrowd ? bakedClips : null);
            }
        }
        crowd.setLevels(cam, mode == Mode.Levels ? LEVELS : new CrowdLevel[0]);
        updateHint();
    }

    private void updateHint() {
        hint.setText(mode.label + ". Press space to switch.");
    }
}
