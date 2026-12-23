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
package jme3test.navigation;

import com.jme3.anim.AnimComposer;
import com.jme3.anim.tween.action.Action;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.MultiThreadingAppState;
import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.MouseInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.input.controls.MouseButtonTrigger;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.navigation.NavAgent;
import com.jme3.navigation.NavAgentListener;
import com.jme3.navigation.NavArea;
import com.jme3.navigation.NavLink;
import com.jme3.navigation.NavLinkMotion;
import com.jme3.navigation.NavMeshSettings;
import com.jme3.navigation.NavMeshView;
import com.jme3.navigation.NavigationState;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import com.jme3.scene.shape.Box;
import com.jme3.shadow.DirectionalLightShadowRenderer;

/**
 * Robots that wander around, meet in doors, climb a ladder and jump down from a platform.
 *
 * <p>Click to send all of them to a place, and press the space bar to close or open one of the
 * doors. M shows the navigation mesh, which changes with the door.
 */
public class TestNavCrowd extends SimpleApplication implements ActionListener {

    private static final int NUM_ROBOTS = 40;

    private final Node level = new Node("Level");
    private final Node robots = new Node("Robots");
    private NavigationState navigation;
    private NavMeshView view;
    private Geometry door;
    private boolean doorClosed;

    public static void main(String[] args) {
        new TestNavCrowd().start();
    }

    /**
     * Plays the animation that fits to what the agent does.
     */
    private static class WalkAnimation extends AbstractControl {
        private final AnimComposer composer;
        private final NavAgent agent;
        private String current;

        WalkAnimation(AnimComposer composer, NavAgent agent) {
            this.composer = composer;
            this.agent = agent;
        }

        @Override
        protected void controlUpdate(float tpf) {
            float speed = agent.getVelocity().length();
            // Two limits, so that it doesn't switch back and forth
            boolean walking = speed > ("Walk".equals(current) ? 0.2f : 0.5f);
            String next = walking ? "Walk" : "stand";
            if (!next.equals(current)) {
                current = next;
                composer.setCurrentAction(next);
            }
            if (walking) {
                Action walk = composer.getCurrentAction();
                walk.setSpeed(speed * 0.55f); // so that the feet don't slide
            }
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
        }
    }

    /**
     * Goes somewhere else after each arrival.
     */
    private class Wander implements NavAgentListener {
        @Override
        public void arrived(NavAgent agent, boolean atGoal) {
            agent.moveTo(navigation.getNavMesh().findRandomPoint(null));
        }
    }

    private Geometry addBox(String name, ColorRGBA color, float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ) {
        Vector3f center = new Vector3f(minX + maxX, minY + maxY, minZ + maxZ).multLocal(0.5f);
        Geometry box = new Geometry(name, new Box(maxX - center.x, maxY - center.y, maxZ - center.z));
        box.setLocalTranslation(center);
        Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", color);
        material.setColor("Ambient", color);
        box.setMaterial(material);
        level.attachChild(box);
        return box;
    }

    private void createLevel() {
        ColorRGBA grass = new ColorRGBA(0.3f, 0.4f, 0.22f, 1f);
        ColorRGBA stone = new ColorRGBA(0.52f, 0.5f, 0.46f, 1f);
        ColorRGBA wood = new ColorRGBA(0.45f, 0.28f, 0.13f, 1f);
        addBox("Ground", grass, -18f, -1f, -18f, 18f, 0f, 18f);

        // A wall with two doors
        addBox("Wall", stone, -18f, 0f, -0.4f, -8f, 2.5f, 0.4f);
        addBox("Wall", stone, -5f, 0f, -0.4f, 4f, 2.5f, 0.4f);
        addBox("Wall", stone, 7f, 0f, -0.4f, 18f, 2.5f, 0.4f);

        // A platform with a ladder. The other side is for jumping down.
        addBox("Platform", stone, 6f, 0f, -14f, 15f, 2.5f, -6f);
        for (int i = 0; i < 7; ++i) {
            NavArea.set(addBox("Rung", wood, 5.8f, 0.3f + i * 0.35f, -10.4f,
                    5.95f, 0.36f + i * 0.35f, -9.6f), NavArea.IGNORED);
        }
        navigation.getNavMesh().addLink(new NavLink("ladder", new Vector3f(5.4f, 0f, -10f),
                new Vector3f(6.6f, 2.5f, -10f)));
        NavLink drop = new NavLink("drop", new Vector3f(11f, 2.5f, -13.5f),
                new Vector3f(11f, 0f, -15.5f));
        drop.setTwoWay(false);
        navigation.getNavMesh().addLink(drop);

        for (int i = 0; i < 4; ++i) {
            addBox("Crate", wood, -13f + i * 5f, 0f, 7f + i % 2 * 3f, -11.4f + i * 5f, 1.6f,
                    8.6f + i % 2 * 3f);
        }
    }

    private void addRobot(Spatial model, Vector3f position) {
        Node robot = new Node("Robot");
        Spatial body = model.clone();
        body.setLocalScale(0.18f);
        body.setLocalTranslation(0f, 0.88f, 0f); // its origin is in the middle
        robot.attachChild(body);
        robot.setLocalTranslation(position);

        NavAgent agent = new NavAgent(navigation);
        agent.setMaxSpeed(2f + FastMath.nextRandomFloat());
        agent.setLinkMotion("drop", NavLinkMotion.JUMP);
        agent.addListener(new Wander());
        agent.moveTo(navigation.getNavMesh().findRandomPoint(null));
        robot.addControl(agent);
        robot.addControl(new WalkAnimation(body.getControl(AnimComposer.class), agent));
        robots.attachChild(robot);
    }

    @Override
    public void simpleInitApp() {
        viewPort.setBackgroundColor(new ColorRGBA(0.45f, 0.6f, 0.8f, 1f));
        flyCam.setDragToRotate(true);
        flyCam.setMoveSpeed(15f);
        cam.setLocation(new Vector3f(-8f, 20f, 27f));
        cam.lookAt(new Vector3f(0f, 0f, 0f), Vector3f.UNIT_Y);
        DirectionalLight sun = new DirectionalLight(
                new Vector3f(-0.5f, -1f, -0.4f).normalizeLocal(), ColorRGBA.White);
        rootNode.addLight(sun);
        rootNode.addLight(new AmbientLight(new ColorRGBA(0.4f, 0.4f, 0.45f, 1f)));
        DirectionalLightShadowRenderer shadows =
                new DirectionalLightShadowRenderer(assetManager, 2048, 3);
        shadows.setLight(sun);
        viewPort.addProcessor(shadows);
        rootNode.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);

        navigation = new NavigationState(new NavMeshSettings());
        createLevel();
        rootNode.attachChild(level);
        navigation.addScene(level);
        // The door isn't part of the level that was added, because it moves
        door = addBox("Door", new ColorRGBA(0.6f, 0.15f, 0.1f, 1f), 4f, -2.6f, -0.2f, 7f, -0.1f, 0.2f);
        NavArea.set(door, NavArea.NOT_WALKABLE);
        navigation.addObstacle(door);
        navigation.finishUpdates();
        stateManager.attach(new MultiThreadingAppState()); // optional
        stateManager.attach(navigation);
        view = new NavMeshView(assetManager, navigation.getNavMesh());

        Spatial model = assetManager.loadModel("Models/Oto/Oto.j3o");
        for (int i = 0; i < NUM_ROBOTS; ++i) {
            addRobot(model, navigation.getNavMesh().findRandomPoint(null));
        }
        rootNode.attachChild(robots);

        BitmapText text = new BitmapText(guiFont);
        text.setText("Click: send all to a place, space: door, M: navigation mesh");
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        inputManager.addMapping("goal", new MouseButtonTrigger(MouseInput.BUTTON_LEFT));
        inputManager.addMapping("door", new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addMapping("mesh", new KeyTrigger(KeyInput.KEY_M));
        inputManager.addListener(this, "goal", "door", "mesh");
    }

    @Override
    public void simpleUpdate(float tpf) {
        float height = door.getLocalTranslation().y;
        float target = doorClosed ? 1.25f : -1.35f;
        door.move(0f, FastMath.clamp(target - height, -3f * tpf, 3f * tpf), 0f);
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        if (name.equals("door")) {
            doorClosed = !doorClosed;
        } else if (name.equals("mesh")) {
            if (view.getParent() == null) {
                rootNode.attachChild(view);
            } else {
                view.removeFromParent();
            }
        } else {
            Vector3f origin = cam.getWorldCoordinates(inputManager.getCursorPosition(), 0f);
            Vector3f direction = cam.getWorldCoordinates(inputManager.getCursorPosition(), 1f)
                    .subtractLocal(origin).normalizeLocal();
            CollisionResults hits = new CollisionResults();
            level.collideWith(new Ray(origin, direction), hits);
            CollisionResult hit = hits.getClosestCollision();
            if (hit != null) {
                for (Spatial robot : robots.getChildren()) {
                    robot.getControl(NavAgent.class).moveTo(hit.getContactPoint());
                }
            }
        }
    }
}
