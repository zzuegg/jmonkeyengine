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
package org.jmonkeyengine.quality;

import com.jme3.asset.plugins.FileLocator;
import com.jme3.decal.Decal;
import com.jme3.decal.DecalFilter;
import com.jme3.decal.DecalTechnique;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightProbe;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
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
import java.util.Random;

/**
 * Thousands of decals on a floor, walls and round objects, seen by a camera that moves close to
 * the floor. It is not in the list of {@link Scenes} because the released engine cannot draw it:
 * select it by the name of its class.
 */
public class DecalsScene implements QualityScene {

    private static final int DECALS = 3000;

    /** The same scene without decals. */
    public static class Without extends DecalsScene {
        @Override
        protected void addDecals(SceneContext context) {
        }
    }

    /** The same scene with the filter instead of the frame graph. */
    public static class Filter extends DecalsScene {
        @Override
        protected void addEffect(SceneContext context) {
            FilterPostProcessor filters = new FilterPostProcessor(context.getAssetManager());
            filters.addFilter(new DecalFilter());
            context.getViewPort().addProcessor(filters);
        }
    }

    private Node moving;

    @Override
    public void init(SceneContext context) {
        Node root = context.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(-0.6f, -1f, -0.8f).normalizeLocal(), ColorRGBA.White.mult(2f)));
        root.addLight(new AmbientLight(ColorRGBA.White.mult(0.7f)));
        Node probe = (Node) context.getAssetManager().loadModel("Scenes/defaultProbe.j3o");
        root.addLight((LightProbe) probe.getLocalLightList().get(0));
        context.getViewPort().setBackgroundColor(new ColorRGBA(0.3f, 0.4f, 0.6f, 1f));

        Material stone = createMaterial(context, new ColorRGBA(0.5f, 0.5f, 0.48f, 1f));
        Box floorShape = new Box(30f, 0.1f, 30f);
        floorShape.scaleTextureCoordinates(new Vector2f(20f, 20f));
        attach(root, new Geometry("Floor", floorShape), stone, 0f, -0.1f, 0f);
        for (int i = -4; i <= 4; i++) {
            attach(root, new Geometry("Pillar", new Box(0.5f, 2f, 0.5f)), stone, i * 3f, 2f, -4f);
            attach(root, new Geometry("Ball", new Sphere(32, 48, 0.8f)), stone, i * 3f + 1.5f, 0.8f, -1f);
        }
        moving = new Node("Moving");
        attach(moving, new Geometry("Box", new Box(0.6f, 0.6f, 0.6f)), stone, 0f, 0.6f, 0f);
        root.attachChild(moving);
        addDecals(context);
        addEffect(context);
    }

    protected void addEffect(SceneContext context) {
        FrameGraph graph = new FrameGraph(context.getAssetManager());
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.DECALS, new DecalTechnique());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        context.getViewPort().setPipeline(graph);
    }

    protected void addDecals(SceneContext context) {
        context.getAssetManager().registerLocator("jme3-examples/src/main/resources", FileLocator.class);
        Material material = new Material(context.getAssetManager(), Decal.MATERIAL);
        material.setTexture("ColorMap", context.getAssetManager().loadTexture("Textures/Decals/DecalAtlas.png"));
        material.setTexture("NormalMap", context.getAssetManager().loadTexture("Textures/Decals/DecalAtlasNormal.png"));
        material.setFloat("NormalType", 1f);
        material.setFloat("Roughness", 0.5f);
        Random random = new Random(5);
        for (int i = 0; i < DECALS; i++) {
            Decal decal = new Decal("Decal", material, 1f, 1f, 1f);
            decal.setAtlasTile(4, 2, random.nextInt(8));
            decal.setLocalScale(0.3f + random.nextFloat());
            Vector3f normal = i % 3 == 0 ? new Vector3f(0f, 0.3f, 1f) : Vector3f.UNIT_Y;
            decal.placeOn(new Vector3f(random.nextFloat() * 30f - 15f, i % 3 == 0 ? random.nextFloat() * 3f : 0f,
                    i % 3 == 0 ? -3.5f + (i % 2) * 3.3f : random.nextFloat() * 24f - 16f), normal,
                    random.nextFloat() * FastMath.TWO_PI);
            context.getRootNode().attachChild(decal);
        }
        Decal sign = new Decal("Sign", material, 1f, 1f, 0.4f);
        sign.setAtlasTile(4, 2, 5);
        sign.placeOn(new Vector3f(0f, 0.6f, 0.6f), Vector3f.UNIT_Z, 0f);
        moving.attachChild(sign);
    }

    private static Material createMaterial(SceneContext context, ColorRGBA color) {
        Material material = new Material(context.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        Texture texture = context.getAssetManager().loadTexture("Textures/Terrain/Pond/Pond.jpg");
        texture.setWrap(Texture.WrapMode.Repeat);
        material.setTexture("BaseColorMap", texture);
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 0.8f);
        return material;
    }

    private static void attach(Node parent, Geometry geometry, Material material, float x, float y, float z) {
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        parent.attachChild(geometry);
    }

    @Override
    public void update(SceneContext context, float time) {
        moving.setLocalTranslation(-1f + 2f * time, 0f, 2f);
        moving.setLocalRotation(moving.getLocalRotation().fromAngles(0f, 0.8f * time, 0f));
        context.getCamera().setLocation(new Vector3f(-2f + 1.5f * time, 1.5f, 6f - time));
        context.getCamera().lookAt(new Vector3f(0.5f * time, 0.7f, 0f), Vector3f.UNIT_Y);
    }
}
