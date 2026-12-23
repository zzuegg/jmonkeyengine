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
package org.jmonkeyengine.quality;

import com.jme3.anim.AnimComposer;
import com.jme3.anim.tween.action.BlendableAction;
import com.jme3.asset.AssetManager;
import com.jme3.environment.EnvironmentProbeControl;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.BloomFilter;
import com.jme3.post.filters.FXAAFilter;
import com.jme3.post.filters.ToneMapFilter;
import com.jme3.post.ssao.SSAOFilter;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.shadow.DirectionalLightShadowFilter;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.shadow.EdgeFilteringMode;
import com.jme3.texture.Texture;
import com.jme3.util.SkyFactory;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;

/**
 * The scenes that come with the tools. Each covers another part of the engine.
 */
public final class Scenes {

    private static final Map<String, Supplier<QualityScene>> SCENES = new LinkedHashMap<>();

    static {
        SCENES.put("pbr", Pbr::new);
        SCENES.put("layers", Layers::new);
        SCENES.put("objects", Objects::new);
        SCENES.put("shadows", Shadows::new);
        SCENES.put("post", Post::new);
        SCENES.put("detail", Detail::new);
        SCENES.put("character", Character::new);
        SCENES.put("crowd", Crowd::new);
    }

    private Scenes() {
    }

    /**
     * Creates a scene.
     *
     * @param name one of {@link #names()}, or the name of a class that implements {@link QualityScene}
     * @return a new scene
     */
    public static QualityScene create(String name) {
        Supplier<QualityScene> known = SCENES.get(name);
        if (known != null) {
            return known.get();
        }
        try {
            return (QualityScene) Class.forName(name).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("No scene called " + name + ". There are: " + names(), e);
        }
    }

    public static Iterable<String> names() {
        return SCENES.keySet();
    }

    /** Swings the camera sideways around a point, fast enough to provoke ghosting. */
    private static void orbit(SceneContext context, Vector3f target, float distance, float height, float time) {
        float angle = 0.6f + 0.5f * FastMath.sin(time * 1.5f);
        Vector3f offset = new Vector3f(FastMath.sin(angle) * distance, height, FastMath.cos(angle) * distance);
        context.getCamera().setLocation(target.add(offset));
        context.getCamera().lookAt(target, Vector3f.UNIT_Y);
    }

    private static DirectionalLight addSun(SceneContext context) {
        DirectionalLight sun = new DirectionalLight(new Vector3f(-0.6f, -1, -0.4f).normalizeLocal(),
                ColorRGBA.White.mult(1.4f));
        context.getRootNode().addLight(sun);
        context.getRootNode().addLight(new AmbientLight(ColorRGBA.White.mult(0.25f)));
        return sun;
    }

    private static Material lit(AssetManager assets, ColorRGBA color) {
        Material material = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", color);
        material.setColor("Ambient", color);
        material.setColor("Specular", ColorRGBA.White.mult(0.3f));
        material.setFloat("Shininess", 32);
        return material;
    }

    private static Geometry floor(Material material, float size) {
        Geometry floor = new Geometry("Floor", new Box(size, 0.1f, size));
        floor.setLocalTranslation(0, -0.1f, 0);
        floor.setMaterial(material);
        floor.setShadowMode(ShadowMode.Receive);
        return floor;
    }

    /** Physically based materials: a textured tank and spheres of varying roughness, lit by a sky. */
    private static final class Pbr implements QualityScene {
        @Override
        public void init(SceneContext context) {
            AssetManager assets = context.getAssetManager();
            Node root = context.getRootNode();
            Spatial sky = SkyFactory.createSky(assets, "Textures/Sky/Path.hdr", SkyFactory.EnvMapType.EquirectMap);
            root.attachChild(sky);
            EnvironmentProbeControl probe = new EnvironmentProbeControl(assets, 64);
            root.addControl(probe);
            probe.tag(sky);
            addSun(context);

            Spatial tank = assets.loadModel("Models/HoverTank/Tank2.j3o");
            MikktspaceTangentGenerator.generate(tank);
            tank.setMaterial(assets.loadMaterial("Models/HoverTank/tank.j3m"));
            root.attachChild(tank);
            Sphere sphere = new Sphere(24, 32, 0.8f);
            for (int i = 0; i < 10; i++) {
                Material material = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
                material.setColor("BaseColor", new ColorRGBA(0.9f, 0.6f, 0.3f, 1));
                material.setFloat("Metallic", i < 5 ? 0 : 1);
                material.setFloat("Roughness", 0.05f + 0.2f * (i % 5));
                Geometry geometry = new Geometry("Sphere " + i, sphere);
                geometry.setMaterial(material);
                geometry.setLocalTranslation((i % 5 - 2) * 2, i < 5 ? 3.5f : 5.4f, 0);
                root.attachChild(geometry);
            }
        }

        @Override
        public void update(SceneContext context, float time) {
            orbit(context, new Vector3f(0, 2.4f, 0), 13, 2, time);
        }
    }

    /** Many simple objects with a material each. Measures what the engine and the driver do per object. */
    private static final class Objects implements QualityScene {

        private static final int ROWS = 20;

        @Override
        public void init(SceneContext context) {
            addSun(context);
            Box box = new Box(0.3f, 0.3f, 0.3f);
            for (int i = 0; i < ROWS * ROWS; i++) {
                Material material = new Material(context.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
                material.setColor("BaseColor", new ColorRGBA(i % 7 / 6f, i % 5 / 4f, i % 3 / 2f, 1));
                material.setFloat("Metallic", 0);
                material.setFloat("Roughness", 0.2f + i % 4 * 0.2f);
                Geometry geometry = new Geometry("Box " + i, box);
                geometry.setMaterial(material);
                geometry.setLocalTranslation(i % ROWS - ROWS / 2f, 0, i / ROWS - ROWS / 2f);
                context.getRootNode().attachChild(geometry);
            }
        }

        @Override
        public void update(SceneContext context, float time) {
            orbit(context, Vector3f.ZERO, 14, 14, time);
        }
    }

    /**
     * Bumpy spheres with the layers that physically based materials can have: a clear coat, fibers, brushed
     * metal, a thin film and reflectors. Engine versions without them show the spheres below.
     */
    private static final class Layers implements QualityScene {
        @Override
        public void init(SceneContext context) {
            AssetManager assets = context.getAssetManager();
            Node root = context.getRootNode();
            Spatial sky = SkyFactory.createSky(assets, "Textures/Sky/Path.hdr", SkyFactory.EnvMapType.EquirectMap);
            root.attachChild(sky);
            EnvironmentProbeControl probe = new EnvironmentProbeControl(assets, 64);
            root.addControl(probe);
            probe.tag(sky);
            addSun(context);

            Sphere sphere = new Sphere(48, 64, 0.9f);
            sphere.setTextureMode(Sphere.TextureMode.Projected);
            sphere.scaleTextureCoordinates(new Vector2f(3, 3));
            Texture normals = assets.loadTexture("Textures/Terrain/BrickWall/BrickWall_normal.jpg");
            normals.setWrap(Texture.WrapMode.Repeat);
            for (int i = 0; i < 10; i++) {
                Material material = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
                material.setColor("BaseColor", new ColorRGBA(0.6f, 0.2f, 0.1f, 1));
                material.setFloat("Metallic", i % 5 < 2 ? 0 : 1);
                material.setFloat("Roughness", 0.4f);
                if (i >= 5) {
                    material.setTexture("NormalMap", normals);
                }
                addLayer(material, i % 5);
                Geometry geometry = new Geometry("Sphere " + i, sphere);
                MikktspaceTangentGenerator.generate(geometry);
                geometry.setMaterial(material);
                geometry.setLocalTranslation((i % 5 - 2) * 2, i < 5 ? 1.2f : 3.2f, 0);
                root.attachChild(geometry);
            }
        }

        private static void addLayer(Material material, int layer) {
            if (material.getMaterialDef().getMaterialParam("Clearcoat") == null) {
                return;
            }
            switch (layer) {
                case 0:
                    material.setFloat("Clearcoat", 1);
                    material.setFloat("ClearcoatRoughness", 0.05f);
                    break;
                case 1:
                    material.setColor("SheenColor", ColorRGBA.White);
                    material.setFloat("SheenRoughness", 0.3f);
                    break;
                case 2:
                    material.setFloat("AnisotropyStrength", 0.9f);
                    break;
                case 3:
                    material.setFloat("Iridescence", 1);
                    material.setFloat("IridescenceThicknessMax", 450);
                    break;
                default:
                    material.setFloat("Retroreflection", 0.8f);
            }
        }

        @Override
        public void update(SceneContext context, float time) {
            orbit(context, new Vector3f(0, 2.2f, 0), 11, 1, time);
        }
    }

    /** Cascaded shadows of thin and thick objects on a large floor. */
    private static class Shadows implements QualityScene {

        private Node spinner;

        @Override
        public void init(SceneContext context) {
            AssetManager assets = context.getAssetManager();
            Node root = context.getRootNode();
            DirectionalLight sun = addSun(context);
            root.attachChild(floor(lit(assets, ColorRGBA.LightGray), 40));
            Random random = new Random(7);
            Box post = new Box(0.06f, 1.5f, 0.06f);
            Box crate = new Box(0.6f, 0.6f, 0.6f);
            for (int i = 0; i < 80; i++) {
                boolean thin = i % 2 == 0;
                Geometry geometry = new Geometry("Object " + i, thin ? post : crate);
                geometry.setMaterial(lit(assets, new ColorRGBA(random.nextFloat(), random.nextFloat(),
                        random.nextFloat(), 1)));
                geometry.setLocalTranslation(random.nextFloat() * 24 - 12, thin ? 1.5f : 0.6f,
                        random.nextFloat() * 24 - 12);
                geometry.setShadowMode(ShadowMode.CastAndReceive);
                root.attachChild(geometry);
            }
            spinner = new Node("Spinner");
            Geometry arm = new Geometry("Arm", new Box(3, 0.1f, 0.1f));
            arm.setMaterial(lit(assets, ColorRGBA.Orange));
            arm.setShadowMode(ShadowMode.CastAndReceive);
            spinner.attachChild(arm);
            spinner.setLocalTranslation(0, 3.5f, 0);
            root.attachChild(spinner);
            addShadows(context, sun);
        }

        protected void addShadows(SceneContext context, DirectionalLight sun) {
            DirectionalLightShadowRenderer shadows
                    = new DirectionalLightShadowRenderer(context.getAssetManager(), 1024, 3);
            shadows.setLight(sun);
            shadows.setEdgeFilteringMode(EdgeFilteringMode.PCF4);
            context.getViewPort().addProcessor(shadows);
        }

        @Override
        public void update(SceneContext context, float time) {
            orbit(context, new Vector3f(0, 0.5f, 0), 14, 6, time);
            spinner.setLocalRotation(new Quaternion().fromAngles(0, time * 4, 0));
        }
    }

    /** A chain of the usual filters: shadows, ambient occlusion, bloom, tone mapping and FXAA. */
    private static final class Post extends Shadows {
        @Override
        protected void addShadows(SceneContext context, DirectionalLight sun) {
            AssetManager assets = context.getAssetManager();
            Material glow = lit(assets, ColorRGBA.Cyan);
            glow.setColor("GlowColor", ColorRGBA.Cyan);
            Geometry lamp = new Geometry("Lamp", new Sphere(16, 24, 0.7f));
            lamp.setMaterial(glow);
            lamp.setLocalTranslation(2, 2.4f, 2);
            context.getRootNode().attachChild(lamp);

            FilterPostProcessor processor = new FilterPostProcessor(assets);
            DirectionalLightShadowFilter shadows = new DirectionalLightShadowFilter(assets, 1024, 3);
            shadows.setLight(sun);
            processor.addFilter(shadows);
            processor.addFilter(new SSAOFilter(2, 3, 0.3f, 0.1f));
            processor.addFilter(new BloomFilter(BloomFilter.GlowMode.Objects));
            processor.addFilter(new ToneMapFilter(Vector3f.UNIT_XYZ.mult(3)));
            processor.addFilter(new FXAAFilter());
            context.getViewPort().addProcessor(processor);
        }
    }

    /** What aliases most easily: a distant tiled floor, thin wires, and cut-out leaves. */
    private static final class Detail implements QualityScene {
        @Override
        public void init(SceneContext context) {
            AssetManager assets = context.getAssetManager();
            Node root = context.getRootNode();
            addSun(context);
            Geometry floor = floor(assets.loadMaterial("Textures/Terrain/BrickWall/BrickWall.j3m"), 40);
            floor.getMesh().scaleTextureCoordinates(new Vector2f(20, 20));
            MikktspaceTangentGenerator.generate(floor);
            root.attachChild(floor);

            Material wire = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
            wire.setColor("Color", ColorRGBA.White);
            Box strand = new Box(12, 0.012f, 0.012f);
            for (int i = 0; i < 12; i++) {
                Geometry geometry = new Geometry("Wire " + i, strand);
                geometry.setMaterial(wire);
                geometry.setLocalTranslation(0, 2 + i * 0.25f, -3);
                geometry.setLocalRotation(new Quaternion().fromAngles(0, 0, 0.02f * i));
                root.attachChild(geometry);
            }

            Spatial tree = assets.loadModel("Models/Tree/Tree.mesh.j3o");
            tree.setQueueBucket(Bucket.Transparent);
            tree.setLocalTranslation(-3, 0, 0);
            root.attachChild(tree);

            Material glass = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
            glass.setColor("Color", new ColorRGBA(0.2f, 0.5f, 1, 0.4f));
            glass.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
            for (int i = 0; i < 3; i++) {
                Geometry pane = new Geometry("Pane " + i, new Quad(1.5f, 2.5f));
                pane.setMaterial(glass);
                pane.setQueueBucket(Bucket.Transparent);
                pane.setLocalTranslation(2 + i * 0.5f, 0, 2 - i);
                root.attachChild(pane);
            }
        }

        @Override
        public void update(SceneContext context, float time) {
            orbit(context, new Vector3f(0, 2, 0), 11, 2, time);
        }
    }

    /** A skinned, animated character under several point lights. */
    private static final class Character implements QualityScene {

        private final PointLight[] lights = new PointLight[4];
        private AnimComposer composer;
        private double animationLength;

        @Override
        public void init(SceneContext context) {
            AssetManager assets = context.getAssetManager();
            Node root = context.getRootNode();
            root.addLight(new AmbientLight(ColorRGBA.White.mult(0.3f)));
            root.attachChild(floor(lit(assets, ColorRGBA.Gray), 20));
            for (int i = 0; i < lights.length; i++) {
                lights[i] = new PointLight(new Vector3f(), i % 2 == 0 ? ColorRGBA.Orange : ColorRGBA.White, 20);
                root.addLight(lights[i]);
            }
            Spatial character = assets.loadModel("Models/Oto/Oto.j3o");
            character.setLocalTranslation(0, 4.7f, 0);
            root.attachChild(character);
            composer = character.getControl(AnimComposer.class);
            // Fading into an action advances with every frame drawn, however much time has passed.
            ((BlendableAction) composer.action("Walk")).setTransitionLength(0);
            composer.setCurrentAction("Walk");
            // The scene time alone decides the pose, see update().
            composer.setGlobalSpeed(0);
            animationLength = composer.getAnimClip("Walk").getLength();
        }

        @Override
        public void update(SceneContext context, float time) {
            composer.setTime(time % animationLength);
            for (int i = 0; i < lights.length; i++) {
                float angle = time * 2 + i * FastMath.HALF_PI;
                lights[i].setPosition(new Vector3f(FastMath.cos(angle) * 6, 6, FastMath.sin(angle) * 6));
            }
            orbit(context, new Vector3f(0, 4.5f, 0), 17, 3, time);
        }
    }

    /** Thousands of separate objects, half of them moving: what the engine's own code spends time on. */
    private static final class Crowd implements QualityScene {

        private static final int SIDE = 60;
        private final Spatial[] objects = new Spatial[SIDE * SIDE];

        @Override
        public void init(SceneContext context) {
            AssetManager assets = context.getAssetManager();
            addSun(context);
            Material[] materials = new Material[16];
            for (int i = 0; i < materials.length; i++) {
                materials[i] = lit(assets, new ColorRGBA(i % 4 / 3f, i / 4 / 3f, 0.5f, 1));
            }
            Box box = new Box(0.4f, 0.4f, 0.4f);
            for (int i = 0; i < SIDE; i++) {
                Node row = new Node("Row " + i);
                context.getRootNode().attachChild(row);
                for (int j = 0; j < SIDE; j++) {
                    Geometry geometry = new Geometry("Box " + i + " " + j, box);
                    geometry.setMaterial(materials[(i * 7 + j * 3) % materials.length]);
                    geometry.setLocalTranslation(i - SIDE / 2f, 0, j - SIDE / 2f);
                    row.attachChild(geometry);
                    objects[i * SIDE + j] = geometry;
                }
            }
        }

        @Override
        public void update(SceneContext context, float time) {
            for (int i = 0; i < objects.length; i += 2) {
                Vector3f position = objects[i].getLocalTranslation();
                objects[i].setLocalTranslation(position.x, FastMath.sin(time * 3 + i), position.z);
            }
            orbit(context, Vector3f.ZERO, 45, 20, time);
        }
    }
}
