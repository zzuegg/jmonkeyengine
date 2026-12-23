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
package jme3test.effect;

import com.jme3.app.SimpleApplication;
import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.decal.Decal;
import com.jme3.decal.DecalFilter;
import com.jme3.decal.DecalLayers;
import com.jme3.decal.DecalTechnique;
import com.jme3.font.BitmapText;
import com.jme3.input.MouseInput;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.input.controls.MouseButtonTrigger;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Texture;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;

/**
 * Shoots decals at walls, a ball and a box that turns. The gray ball receives none.
 */
public class TestDecals extends SimpleApplication implements ActionListener {

    private static final String[] NAMES = {
        "bullet hole", "cracks", "dirt", "puddle", "footprint", "sign", "stripes", "paint"
    };
    private static final float[] SIZES = {0.3f, 1.5f, 2f, 2f, 0.5f, 1.2f, 1.5f, 1.2f};

    private final Material[] materials = new Material[NAMES.length];
    private final Node targets = new Node("Targets");
    private Geometry turning;
    private BitmapText text;
    private FilterPostProcessor filters;
    private int tile;
    private int count;

    public static void main(String[] args) {
        new TestDecals().start();
    }

    @Override
    public void simpleInitApp() {
        rootNode.addLight(((Node) assetManager.loadModel("Scenes/defaultProbe.j3o")).getLocalLightList().get(0));
        rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.7f)));
        rootNode.addLight(new DirectionalLight(new Vector3f(-0.6f, -1f, -0.8f).normalizeLocal(), ColorRGBA.White.mult(2f)));
        rootNode.attachChild(targets);

        Material brick = createMaterial(ColorRGBA.White);
        brick.setTexture("BaseColorMap", loadRepeated("Textures/Terrain/BrickWall/BrickWall.jpg"));
        brick.setTexture("NormalMap", loadRepeated("Textures/Terrain/BrickWall/BrickWall_normal.jpg"));
        Material gray = createMaterial(new ColorRGBA(0.4f, 0.4f, 0.4f, 1f));
        addBox(brick, 0f, 2f, -3f, 6f, 2f, 0.2f);
        addBox(gray, 0f, -0.1f, 1f, 6f, 0.1f, 4f);
        turning = addBox(brick, -2f, 1f, 0f, 0.7f, 0.7f, 0.7f);
        Geometry ball = addBall(createMaterial(new ColorRGBA(0.7f, 0.6f, 0.3f, 1f)), 1f);
        ball.setName("Ball");
        DecalLayers.receiveNone(addBall(gray, 3.2f));

        // All decals of a kind share a material, so that they are drawn together.
        Material thin = new Material(assetManager, Decal.MATERIAL);
        thin.setTexture("ColorMap", assetManager.loadTexture("Textures/Decals/DecalAtlas.png"));
        thin.setTexture("NormalMap", assetManager.loadTexture("Textures/Decals/DecalAtlasNormal.png"));
        thin.setFloat("NormalType", 1f);
        Material wet = thin.clone();
        wet.setFloat("Roughness", 0.08f);
        Material plate = thin.clone();
        plate.setFloat("SurfaceBumps", 0f);
        plate.setFloat("Roughness", 0.4f);
        for (int i = 0; i < materials.length; i++) {
            materials[i] = i == 3 ? wet : i == 5 ? plate : thin;
        }

        filters = new FilterPostProcessor(assetManager);
        filters.addFilter(new DecalFilter());
        useFrameGraph(true);

        cam.setLocation(new Vector3f(0f, 2f, 6f));
        cam.lookAt(new Vector3f(0f, 1.2f, 0f), Vector3f.UNIT_Y);
        flyCam.setMoveSpeed(4f);
        inputManager.addMapping("shoot", new MouseButtonTrigger(MouseInput.BUTTON_LEFT));
        inputManager.addMapping("next", new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addMapping("filter", new KeyTrigger(KeyInput.KEY_F));
        inputManager.addListener(this, "shoot", "next", "filter");
        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        BitmapText cross = new BitmapText(guiFont);
        cross.setText("+");
        cross.setLocalTranslation((cam.getWidth() - cross.getLineWidth()) / 2f,
                (cam.getHeight() + cross.getLineHeight()) / 2f, 0f);
        guiNode.attachChild(cross);
        updateText();
    }

    private void useFrameGraph(boolean use) {
        if (use) {
            FrameGraph graph = new FrameGraph(assetManager);
            graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
            graph.setTechnique(RenderSlots.DECALS, new DecalTechnique());
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
            viewPort.removeProcessor(filters);
            viewPort.setPipeline(graph);
        } else {
            viewPort.setPipeline(null);
            viewPort.addProcessor(filters);
        }
    }

    private Material createMaterial(ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 0.8f);
        return material;
    }

    private Texture loadRepeated(String name) {
        Texture texture = assetManager.loadTexture(name);
        texture.setWrap(Texture.WrapMode.Repeat);
        return texture;
    }

    private Geometry addBox(Material material, float x, float y, float z, float width, float height, float depth) {
        Box box = new Box(width, height, depth);
        box.scaleTextureCoordinates(new Vector2f(width, height));
        Geometry geometry = new Geometry("Box", box);
        MikktspaceTangentGenerator.generate(geometry);
        geometry.setMaterial(material);
        Node node = new Node("Target");
        node.setLocalTranslation(x, y, z);
        node.attachChild(geometry);
        targets.attachChild(node);
        return geometry;
    }

    private Geometry addBall(Material material, float x) {
        Geometry ball = new Geometry("Plain ball", new Sphere(48, 64, 0.8f));
        ball.setMaterial(material);
        ball.setLocalTranslation(x, 0.8f, 0f);
        targets.attachChild(ball);
        return ball;
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        if (name.equals("next")) {
            tile = (tile + 1) % NAMES.length;
        } else if (name.equals("filter")) {
            useFrameGraph(viewPort.getPipeline() == null || !(viewPort.getPipeline() instanceof FrameGraph));
        } else {
            shoot();
        }
        updateText();
    }

    private void shoot() {
        CollisionResults results = new CollisionResults();
        targets.collideWith(new Ray(cam.getLocation(), cam.getDirection()), results);
        CollisionResult hit = results.getClosestCollision();
        if (hit == null) {
            return;
        }
        Decal decal = new Decal(NAMES[tile], materials[tile], SIZES[tile], SIZES[tile], 0.5f);
        decal.setAtlasTile(4, 2, tile);
        decal.setFadeInTime(0.1f);
        decal.setLifetime(60f, 5f);
        float angle = tile == 5 || tile == 6 ? 0f : FastMath.nextRandomFloat() * FastMath.TWO_PI;
        // It moves with the parent of what was hit.
        Node parent = hit.getGeometry().getParent();
        Quaternion toLocal = parent.getWorldRotation().inverse();
        decal.placeOn(parent.worldToLocal(hit.getContactPoint(), null), toLocal.mult(hit.getContactNormal()), angle);
        parent.attachChild(decal);
        count++;
    }

    private void updateText() {
        text.setText("Click: " + NAMES[tile] + " (" + count + " so far)\nSpace: next decal\nF: "
                + (viewPort.getPipeline() instanceof FrameGraph ? "frame graph" : "filter"));
    }

    @Override
    public void simpleUpdate(float tpf) {
        turning.getParent().setLocalRotation(new Quaternion().fromAngles(0f, 0.3f * timer.getTimeInSeconds(), 0f));
    }
}
