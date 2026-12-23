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

import com.jme3.app.SimpleApplication;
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
import com.jme3.math.Vector3f;
import com.jme3.navigation.NavArea;
import com.jme3.navigation.NavFilter;
import com.jme3.navigation.NavLink;
import com.jme3.navigation.NavMesh;
import com.jme3.navigation.NavMeshBuilder;
import com.jme3.navigation.NavMeshSettings;
import com.jme3.navigation.NavMeshView;
import com.jme3.navigation.NavPath;
import com.jme3.math.Ray;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.util.BufferUtils;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds paths through a small level with stairs, a house, mud, a ladder and a jump.
 *
 * <p>Click to choose the goal, with the right button to choose the start. M shows or hides the
 * navigation mesh, and L pulls up the ladder.
 */
public class TestNavMesh extends SimpleApplication implements ActionListener {

    private static final int MUD = 2;
    private static final int LADDER = 3;

    private static float groundHeight(float x, float z) {
        float hills = 1.3f + 1.3f * FastMath.sin(x * 0.17f + 2f) * FastMath.cos(z * 0.14f);
        float edge = FastMath.clamp((Math.max(Math.abs(x), Math.abs(z)) - 13f) / 9f, 0f, 1f);
        return hills * edge * edge; // flat in the middle
    }

    private void addBox(Node level, String name, ColorRGBA color, Vector3f min, Vector3f max) {
        Geometry box = new Geometry(name, new Box(min, max));
        box.setMaterial(createMaterial(color));
        level.attachChild(box);
    }

    private Material createMaterial(ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", color);
        material.setColor("Ambient", color);
        return material;
    }

    private Node createLevel() {
        Node level = new Node("Level");
        ColorRGBA grass = new ColorRGBA(0.32f, 0.42f, 0.2f, 1f);
        ColorRGBA stone = new ColorRGBA(0.55f, 0.52f, 0.47f, 1f);
        ColorRGBA wood = new ColorRGBA(0.42f, 0.25f, 0.12f, 1f);

        int size = 65;
        float[] heights = new float[size * size];
        for (int z = 0; z < size; ++z) {
            for (int x = 0; x < size; ++x) {
                heights[z * size + x] = groundHeight(x - size / 2, z - size / 2);
            }
        }
        TerrainQuad ground = new TerrainQuad("Ground", 33, size, heights);
        ground.setMaterial(createMaterial(grass));
        level.attachChild(ground);

        // Stairs to a wall that can be walked on, with a gap
        for (int i = 0; i < 10; ++i) {
            addBox(level, "Step", stone, new Vector3f(-12f + i * 0.5f, 0f, -9f),
                    new Vector3f(-11.5f + i * 0.5f, 0.3f * (i + 1), -6f));
        }
        addBox(level, "Wall", stone, new Vector3f(-7f, 0f, -9f), new Vector3f(1f, 3f, -6f));
        addBox(level, "Wall", stone, new Vector3f(3.5f, 0f, -9f), new Vector3f(12f, 3f, -6f));

        // A house with a door
        addBox(level, "House", wood, new Vector3f(3f, 0f, 2f), new Vector3f(3.3f, 2.5f, 10f));
        addBox(level, "House", wood, new Vector3f(10.7f, 0f, 2f), new Vector3f(11f, 2.5f, 10f));
        addBox(level, "House", wood, new Vector3f(3f, 0f, 9.7f), new Vector3f(11f, 2.5f, 10f));
        addBox(level, "House", wood, new Vector3f(3f, 0f, 2f), new Vector3f(6f, 2.5f, 2.3f));
        addBox(level, "House", wood, new Vector3f(7.6f, 0f, 2f), new Vector3f(11f, 2.5f, 2.3f));
        addBox(level, "Table", wood, new Vector3f(5.5f, 0f, 5.5f), new Vector3f(8f, 0.8f, 7f));
        NavArea.set(level.getChild("Table"), NavArea.NOT_WALKABLE);

        // Mud to walk around, and some columns
        addBox(level, "Mud", new ColorRGBA(0.2f, 0.13f, 0.08f, 1f),
                new Vector3f(-9f, -0.5f, -2f), new Vector3f(-1f, 0.02f, 4f));
        NavArea.set(level.getChild("Mud"), MUD);
        for (int i = 0; i < 4; ++i) {
            Geometry column = new Geometry("Column", new Cylinder(2, 16, 0.5f, 3f, true));
            column.setMaterial(createMaterial(stone));
            column.rotate(FastMath.HALF_PI, 0f, 0f);
            column.setLocalTranslation(-10f + i * 3f, 1.5f, 8f);
            level.attachChild(column);
        }
        return level;
    }

    private final NavFilter filter = new NavFilter();
    private final Vector3f start = new Vector3f(-10f, 0f, 1f);
    private final Vector3f goal = new Vector3f(9.5f, 0f, 8.5f);
    private final Node pathNode = new Node("Path");
    private Node level;
    private NavMesh navMesh;
    private NavMeshView view;
    private NavLink ladder;
    private BitmapText text;

    public static void main(String[] args) {
        new TestNavMesh().start();
    }

    @Override
    public void simpleInitApp() {
        viewPort.setBackgroundColor(new ColorRGBA(0.45f, 0.6f, 0.8f, 1f));
        flyCam.setDragToRotate(true);
        flyCam.setMoveSpeed(15f);
        cam.setLocation(new Vector3f(-3f, 22f, 24f));
        cam.lookAt(new Vector3f(0f, 0f, 1f), Vector3f.UNIT_Y);

        level = createLevel();
        level.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
        rootNode.attachChild(level);
        DirectionalLight sun = new DirectionalLight(
                new Vector3f(-0.5f, -1f, -0.4f).normalizeLocal(), ColorRGBA.White);
        rootNode.addLight(sun);
        rootNode.addLight(new AmbientLight(new ColorRGBA(0.4f, 0.4f, 0.45f, 1f)));
        DirectionalLightShadowRenderer shadows =
                new DirectionalLightShadowRenderer(assetManager, 2048, 3);
        shadows.setLight(sun);
        viewPort.addProcessor(shadows);

        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings());
        builder.addScene(level);
        builder.addLink(new NavLink("jump", new Vector3f(0.4f, 3f, -7.5f),
                new Vector3f(4.1f, 3f, -7.5f)));
        ladder = new NavLink("ladder", new Vector3f(9f, 0f, -5.4f), new Vector3f(9f, 3f, -6.6f));
        ladder.setArea(LADDER);
        builder.addLink(ladder);
        navMesh = builder.build();
        filter.setCost(MUD, 4f);
        filter.setCost(LADDER, 2f); // climbing is slow

        view = new NavMeshView(assetManager, navMesh);
        rootNode.attachChild(view);
        rootNode.attachChild(pathNode);

        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);

        inputManager.addMapping("goal", new MouseButtonTrigger(MouseInput.BUTTON_LEFT));
        inputManager.addMapping("start", new MouseButtonTrigger(MouseInput.BUTTON_RIGHT));
        inputManager.addMapping("mesh", new KeyTrigger(KeyInput.KEY_M));
        inputManager.addMapping("ladder", new KeyTrigger(KeyInput.KEY_L));
        inputManager.addListener(this, "goal", "start", "mesh", "ladder");
        showPath();
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        switch (name) {
            case "mesh":
                if (view.getParent() == null) {
                    rootNode.attachChild(view);
                } else {
                    view.removeFromParent();
                }
                break;
            case "ladder":
                navMesh.setLinkEnabled(ladder, !navMesh.isLinkEnabled(ladder));
                break;
            default:
                Vector3f origin = cam.getWorldCoordinates(inputManager.getCursorPosition(), 0f);
                Vector3f direction = cam.getWorldCoordinates(inputManager.getCursorPosition(), 1f)
                        .subtractLocal(origin).normalizeLocal();
                CollisionResults hits = new CollisionResults();
                level.collideWith(new Ray(origin, direction), hits);
                CollisionResult hit = hits.getClosestCollision();
                if (hit != null) {
                    (name.equals("goal") ? goal : start).set(hit.getContactPoint());
                }
        }
        showPath();
    }

    private void showPath() {
        pathNode.detachAllChildren();
        addMarker(start, ColorRGBA.Green);
        addMarker(goal, ColorRGBA.Red);
        NavPath path = navMesh.findPath(start, goal, filter);
        String result = "The start or the goal is not on the navigation mesh";
        if (path != null) {
            result = String.format("%.1f units%s", path.getLength(),
                    path.isComplete() ? "" : ", but the goal can't be reached");
            addLine(path.getPositions());
        }
        text.setText(result + "\nLeft click: goal, right click: start, M: navigation mesh, L: ladder");
    }

    private void addMarker(Vector3f position, ColorRGBA color) {
        Geometry marker = new Geometry("Marker", new Sphere(12, 16, 0.25f));
        marker.setMaterial(createMaterial(color));
        marker.setLocalTranslation(position.add(0f, 0.25f, 0f));
        pathNode.attachChild(marker);
    }

    private void addLine(List<Vector3f> corners) {
        List<Vector3f> points = new ArrayList<>();
        for (Vector3f corner : corners) {
            points.add(corner.addLocal(0f, 0.2f, 0f));
        }
        Mesh mesh = new Mesh();
        mesh.setMode(Mesh.Mode.LineStrip);
        mesh.setBuffer(VertexBuffer.Type.Position, 3,
                BufferUtils.createFloatBuffer(points.toArray(new Vector3f[0])));
        mesh.updateBound();
        Geometry line = new Geometry("Line", mesh);
        line.setMaterial(new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md"));
        line.getMaterial().setColor("Color", ColorRGBA.Yellow);
        line.getMaterial().getAdditionalRenderState().setDepthTest(false);
        line.setQueueBucket(RenderQueue.Bucket.Translucent);
        pathNode.attachChild(line);
    }
}
