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
package jme3test.ui;

import com.jme3.app.SimpleApplication;
import com.jme3.light.AmbientLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.control.BillboardControl;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.UiState;
import com.jme3.ui.event.Interaction;
import com.jme3.ui.event.UiAction;
import com.jme3.ui.game.RadialMenu;
import com.jme3.ui.game.Subtitles;
import com.jme3.ui.style.Paint;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Icon;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.ProgressBar;
import com.jme3.ui.widget.RichText;
import com.jme3.ui.widget.Slider;
import com.jme3.ui.widget.Switch;
import com.jme3.ui.widget.Window;
import java.util.ArrayList;
import java.util.List;

/**
 * The user interface of a small game: a display with its own style, a control
 * panel that stands in the 3D world, and lanterns that react to the mouse in the
 * same way as buttons do.
 */
public class TestUiGame extends SimpleApplication {

    private static final int NUM_LANTERNS = 5;

    private final Node world = new Node("World");
    private final PointLight moon = new PointLight();
    private final AmbientLight ambient = new AmbientLight();
    private final ProgressBar energy = new ProgressBar(1);
    private final Label score = new Label("");
    private final List<Lantern> lanterns = new ArrayList<>();
    private final Subtitles subtitles = new Subtitles();
    private Window pause;
    private UiElement hud;
    private int numLit;
    private float brightness = 0.5f;
    private boolean turning = true;

    /**
     * Starts the example.
     *
     * @param args not used
     */
    public static void main(String[] args) {
        new TestUiGame().start();
    }

    @Override
    public void simpleInitApp() {
        flyCam.setEnabled(false);
        inputManager.deleteMapping(INPUT_MAPPING_EXIT);
        setDisplayStatView(false);
        setDisplayFps(false);
        cam.setLocation(new Vector3f(0, 3.2f, 9));
        cam.lookAt(new Vector3f(0, 1.1f, 0), Vector3f.UNIT_Y);
        viewPort.setBackgroundColor(new ColorRGBA(0.008f, 0.012f, 0.03f, 1));
        rootNode.attachChild(world);
        moon.setPosition(new Vector3f(3, 9, 5));
        rootNode.addLight(moon);
        rootNode.addLight(ambient);

        // The widgets only exist once the state has been initialized.
        UiState ui = new UiState() {
            @Override
            protected void onEnable() {
                super.onEnable();
                if (hud == null) {
                    getContext().addStyleSheet("Interface/Ui/game.jss");
                    makeHud(this);
                    makeWorld(this);
                }
            }
        };
        stateManager.attach(ui);
    }

    // ------------------------------------------------------------- display

    private void makeHud(UiState ui) {
        UiRoot screen = ui.getScreen();
        hud = new UiElement().id("hud");
        UiElement player = new UiElement().addClass("player").add(
                new UiElement().addClass("portrait").add(new Icon("eye")),
                new UiElement().addClass("bars").add(new Label("Keeper of the lanterns").addClass("name"),
                        new ProgressBar(0.8f).addClass("health"), energy));
        UiElement goal = new UiElement().addClass("goal").add(new Label("Light all lanterns").addClass("name"), score);
        hud.add(new UiElement().addClass("top").add(player, goal));

        UiElement skills = new UiElement().addClass("skills").add(
                new Skill(ui, "light", "1", 2, () -> lightNext()),
                new Skill(ui, "rotate", "2", 1, () -> turning = !turning),
                new Skill(ui, "undo", "3", 5, () -> putOut()));
        hud.add(skills);
        screen.add(hud, subtitles);
        RichText hint = new RichText("Click the <color=#ffcc66>lanterns</color> to light them, or press "
                + "<key name=\"Q\"/> for <b>magic</b>.").typeOut(45, null);
        subtitles.show("Keeper", hint, 6);
        RadialMenu menu = new RadialMenu().option("light", "Light all", this::lightAll)
                .option("plus", "Light one", this::lightNext).option("rotate", "Turn", () -> turning = !turning)
                .option("undo", "Put out", this::putOut);
        ui.getInput().addAction(new UiAction("Magic", () -> menu.open(screen)).shortcut("q"));
        updateScore();

        pause = new Window("Paused");
        Slider scale = new Slider(0.75f, 1.5f, 0.05f, 1);
        scale.onChange(ui::setScale);
        Switch turn = new Switch("Turn the world", true);
        turn.bind(() -> turning, on -> turning = on);
        pause.getContent().add(turn, new Label("Size of the interface"), scale,
                new UiElement().addClass("row").css("justify-content: end").add(
                        new Button("Quit").onClick(e -> stop()),
                        new Button("Continue").addClass("primary").onClick(e -> pause.close())));
        ui.getInput().addAction(new UiAction("Pause", () -> pause.openModal(screen)).shortcut("escape"));
    }

    private void updateScore() {
        score.setText(numLit == NUM_LANTERNS ? "The night is bright!" : numLit + " of " + NUM_LANTERNS);
        if (numLit == NUM_LANTERNS) {
            subtitles.show("Keeper", "The night is bright! Thank you.");
        }
        energy.setValue(1 - 0.15f * numLit);
    }

    /** A round button that has to rest after each use. */
    private static class Skill extends UiElement implements UiRoot.Updating {
        private final float rest;
        private float left;

        Skill(UiState ui, String icon, String key, float rest, Runnable effect) {
            super("skill");
            this.rest = rest;
            add(new Icon(icon), new Label(key).addClass("key"));
            UiAction action = new UiAction(icon, () -> {
                if (left <= 0) {
                    left = rest;
                    setState("resting", true);
                    getRoot().addUpdating(this);
                    effect.run();
                }
            });
            action.shortcut(key);
            getInteraction().setAction(action);
            ui.getInput().addAction(action);
        }

        @Override
        public void update(float tpf) {
            left -= tpf;
            requestPaint();
            if (left <= 0) {
                setState("resting", false);
                getRoot().removeUpdating(this);
            }
        }

        @Override
        protected void paintContent(Painter painter) {
            if (left > 0) {
                float r = getWidth() * 0.5f;
                float part = left / rest;
                painter.ring(r, r, r - 5, r - 1, 360 * (1 - part), 360 * part, true,
                        Paint.color(getStyle(Styles.COLOR)));
            }
        }
    }

    // --------------------------------------------------------------- world

    private Geometry geometry(String name, Mesh mesh, ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", color);
        material.setColor("Ambient", color);
        material.setColor("GlowColor", ColorRGBA.Black);
        Geometry geometry = new Geometry(name, mesh);
        geometry.setMaterial(material);
        return geometry;
    }

    private void makeWorld(UiState ui) {
        Geometry ground = geometry("Ground", new Cylinder(2, 96, 5, 0.3f, true), new ColorRGBA(0.05f, 0.09f, 0.08f, 1));
        ground.rotate(FastMath.HALF_PI, 0, 0);
        ground.move(0, -0.15f, 0);
        world.attachChild(ground);
        for (int i = 0; i < NUM_LANTERNS; i++) {
            float angle = FastMath.TWO_PI * i / NUM_LANTERNS;
            Lantern lantern = new Lantern(ui, i + 1);
            lantern.setLocalTranslation(FastMath.sin(angle) * 3.6f, 0, FastMath.cos(angle) * 3.6f);
            lanterns.add(lantern);
            world.attachChild(lantern);
        }

        // Any panel can stand in the world. One meter has a hundred units here.
        UiRoot console = new UiRoot(ui.getContext(), 260, 170);
        console.addClass("console");
        console.setPixelsPerUnit(0);
        Slider light = new Slider(0, 1, brightness);
        light.bind(() -> brightness, v -> brightness = v);
        console.add(new Label("Moonlight").addClass("name"), light,
                new UiElement().addClass("row").add(
                        new Button("Light all").addClass("primary").onClick(e -> lightAll()),
                        new Button("Put out").onClick(e -> putOut())));
        console.setLocalScale(0.01f);
        console.setLocalTranslation(-1.3f, 2.1f, 0.4f);
        console.setLocalRotation(new Quaternion().fromAngles(-0.25f, 0, 0));
        console.setQueueBucket(Bucket.Transparent);
        rootNode.attachChild(console);
    }

    /** Something in the world that can be clicked. */
    private final class Lantern extends Node {
        private final Geometry glass;
        private final PointLight light = new PointLight();
        private boolean lit;

        Lantern(UiState ui, int number) {
            super("Lantern " + number);
            Geometry post = geometry("Post", new Box(0.06f, 0.6f, 0.06f), new ColorRGBA(0.09f, 0.06f, 0.04f, 1));
            post.move(0, 0.6f, 0);
            glass = geometry("Glass", new Sphere(24, 32, 0.26f), new ColorRGBA(0.12f, 0.14f, 0.2f, 1));
            glass.move(0, 1.42f, 0);
            attachChild(post);
            attachChild(glass);
            light.setColor(new ColorRGBA(1.6f, 0.8f, 0.25f, 1));
            light.setRadius(5);

            UiRoot sign = new UiRoot(ui.getContext(), 130, 34);
            sign.addClass("sign");
            sign.setPixelsPerUnit(0);
            sign.add(new Label("Light me").addClass("name"));
            sign.setLocalScale(0.01f);
            sign.setLocalTranslation(-0.65f, 0.17f, 0);
            sign.setQueueBucket(Bucket.Transparent);
            Node holder = new Node("Sign");
            holder.setLocalTranslation(0, 2.05f, 0);
            holder.attachChild(sign);
            holder.addControl(new BillboardControl());
            holder.setCullHint(CullHint.Always);
            attachChild(holder);

            // The same events and states that elements have.
            Interaction.of(this)
                    .onState("hover", on -> {
                        holder.setCullHint(on && !lit ? CullHint.Inherit : CullHint.Always);
                        glass.setLocalScale(on ? 1.12f : 1);
                    })
                    .onClick(e -> {
                        setLit(!lit);
                        holder.setCullHint(CullHint.Always);
                    });
        }

        void setLit(boolean on) {
            if (on == lit) {
                return;
            }
            lit = on;
            numLit += on ? 1 : -1;
            glass.getMaterial().setColor("Ambient", on ? new ColorRGBA(30, 14, 4, 1) : new ColorRGBA(0.12f, 0.14f, 0.2f, 1));
            if (on) {
                TestUiGame.this.rootNode.addLight(light);
            } else {
                TestUiGame.this.rootNode.removeLight(light);
            }
            updateScore();
        }

        void update() {
            light.setPosition(glass.getWorldTranslation());
        }
    }

    private void lightNext() {
        for (Lantern lantern : lanterns) {
            if (!lantern.lit) {
                lantern.setLit(true);
                return;
            }
        }
    }

    private void lightAll() {
        lanterns.forEach(lantern -> lantern.setLit(true));
    }

    private void putOut() {
        lanterns.forEach(lantern -> lantern.setLit(false));
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (turning && (pause == null || pause.getParent() == null)) {
            world.rotate(0, tpf * 0.12f, 0);
        }
        moon.setColor(new ColorRGBA(0.75f, 0.85f, 1.3f, 1).multLocal(0.1f + 1.6f * brightness));
        ambient.setColor(new ColorRGBA(0.1f, 0.12f, 0.2f, 1).multLocal(0.3f + brightness));
        lanterns.forEach(Lantern::update);
    }
}
