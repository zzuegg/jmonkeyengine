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
import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Texture;

/** A street at night with many small lamps and moving things, for the tests of effects. */
final class NightStreet extends Node {

    static final ColorRGBA SKY_COLOR = new ColorRGBA(0.004f, 0.006f, 0.015f, 1f);

    private final AssetManager assetManager;
    private final Node wheel = new Node("Wheel");
    private final Geometry ball;
    private float time;

    NightStreet(AssetManager assetManager) {
        super("Night street");
        this.assetManager = assetManager;
        addLight(new DirectionalLight(new Vector3f(-0.6f, -1f, -0.7f).normalizeLocal(),
                new ColorRGBA(0.5f, 0.6f, 0.9f, 1f)));
        addLight(new AmbientLight(new ColorRGBA(0.06f, 0.07f, 0.12f, 1f)));
        addLight(new PointLight(new Vector3f(2f, 2.5f, 2.5f), new ColorRGBA(3f, 2f, 1.1f, 1f), 12f));

        Node jaime = (Node) assetManager.loadModel("Models/Jaime/Jaime.j3o");
        jaime.setLocalScale(1.1f);
        attachChild(jaime);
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
        attachChild(wheel);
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

    /** Moves the things that move. */
    void update(float tpf) {
        wheel.rotate(0f, 0f, tpf * 9f);
        time += tpf;
        ball.setLocalTranslation(1.6f * FastMath.sin(time * 5f), 0.35f + 0.8f * FastMath.abs(FastMath.sin(time * 6f)), -1.2f);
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
        attachChild(geometry);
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
