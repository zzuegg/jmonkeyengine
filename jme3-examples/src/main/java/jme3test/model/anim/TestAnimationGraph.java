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

import com.jme3.anim.graph.AnimationGraphControl;
import com.jme3.anim.graph.BlendNode;
import com.jme3.anim.graph.BlendSpace1D;
import com.jme3.anim.graph.ClipNode;
import com.jme3.anim.graph.LayerNode;
import com.jme3.anim.graph.StateMachineNode;
import com.jme3.anim.util.AnimMigrationUtils;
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

/**
 * Demonstrates {@link AnimationGraphControl} with a state machine, a blend
 * space and a masked layer.
 */
public class TestAnimationGraph extends SimpleApplication implements ActionListener {

    private AnimationGraphControl animation;

    public static void main(String[] args) {
        new TestAnimationGraph().start();
    }

    @Override
    public void simpleInitApp() {
        flyCam.setEnabled(false);
        setDisplayStatView(false);
        cam.setLocation(new Vector3f(1.5f, 1.5f, 3.5f));
        cam.lookAt(new Vector3f(0f, 0.8f, 0f), Vector3f.UNIT_Y);
        viewPort.setBackgroundColor(ColorRGBA.DarkGray);
        rootNode.addLight(new DirectionalLight(new Vector3f(-1f, -1f, -1f).normalizeLocal()));
        rootNode.addLight(new AmbientLight(ColorRGBA.DarkGray));

        Spatial model = assetManager.loadModel("Models/Jaime/Jaime.j3o");
        AnimMigrationUtils.migrate(model); // needed only for models from before version 3.3
        rootNode.attachChild(model);

        // Walks and runs, depending on the speed.
        BlendNode move = new BlendSpace1D("speed")
                .add(0f, "Idle").add(1f, "Walk").add(2f, "Run").setSmoothingTime(0.4f);

        StateMachineNode states = new StateMachineNode()
                .addState("move", move)
                .addState("jumpStart", "JumpStart", false)
                .addState("jumpEnd", "JumpEnd", false)
                .addState("kick", "SideKick", false);
        states.addTransition("move", "jumpStart", 0.15f).when("jump");
        states.addTransition("jumpStart", "jumpEnd", 0.1f);
        states.addTransition("jumpEnd", "move", 0.2f);
        states.addTransitionFromAny("kick", 0.15f).when("kick");
        states.addTransition("kick", "move", 0.25f);

        // Waves with one arm, whatever the rest of the body does.
        LayerNode layers = new LayerNode(states, new ClipNode("Wave"))
                .setMask("shoulder.R", 1).setWeightParameter("wave").setFadeTime(0.3f);

        animation = new AnimationGraphControl(layers);
        model.addControl(animation);

        addKey("idle", KeyInput.KEY_1);
        addKey("walk", KeyInput.KEY_2);
        addKey("run", KeyInput.KEY_3);
        addKey("jump", KeyInput.KEY_SPACE);
        addKey("kick", KeyInput.KEY_K);
        addKey("wave", KeyInput.KEY_W);
        BitmapText help = new BitmapText(guiFont);
        help.setText("1 idle, 2 walk, 3 run, space jump, K kick, hold W to wave");
        help.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(help);
    }

    private void addKey(String name, int key) {
        inputManager.addMapping(name, new KeyTrigger(key));
        inputManager.addListener(this, name);
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (name.equals("wave")) {
            animation.setParameter("wave", isPressed);
        } else if (isPressed) {
            switch (name) {
                case "idle":
                    animation.setParameter("speed", 0f);
                    break;
                case "walk":
                    animation.setParameter("speed", 1f);
                    break;
                case "run":
                    animation.setParameter("speed", 2f);
                    break;
                default: // jump and kick
                    animation.trigger(name);
            }
        }
    }
}
