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
package org.jmonkeyengine.screenshottests.framegraph;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.anim.SkinningControl;
import com.jme3.anim.util.AnimMigrationUtils;
import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.RayTracedProbeSource;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.framegraph.technique.ProbeBatch;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.system.AppSettings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * All tests of global illumination again, with probes that trace rays.
 */
@Tag("integration")
class TestRayTracedProbes extends TestGlobalIllumination {

    /** Tells whether it was used, because without ray tracing the probes draw the scene. */
    private static final class CheckedSource extends RayTracedProbeSource {
        private boolean used;

        @Override
        public void build(FrameGraphBuilder builder, ProbeBatch batch) {
            used = true;
            super.build(builder, batch);
        }
    }

    private CheckedSource source;

    @BeforeEach
    void requireVulkan() {
        Assumptions.assumeTrue(AppSettings.LWJGL_VULKAN.equals(System.getProperty("jme.screenshot.renderer")));
    }

    @Override
    ProbeGlobalIllumination createIllumination() {
        source = new CheckedSource();
        ProbeGlobalIllumination illumination = super.createIllumination();
        illumination.setSource(source);
        return illumination;
    }

    /**
     * Not a test here. It compares how materials read the probes, which is the same for all
     * sources, and relies on probes that keep their light because few of them are drawn. Rays
     * ignore that limit, and need Slang.
     */
    @Override
    void lightsForwardObjects(boolean slang, boolean isPhong, boolean hasLightProbe) {
    }

    /**
     * Compares rays with drawing in a scene with many kinds of objects. Most of them are behind
     * the camera, which looks at the walls that they light.
     */
    @Test
    void allKindsOfObjectsReflectLight() throws Exception {
        List<HdrRenderer.Frame> pictures = new ArrayList<>();
        ProbeGlobalIllumination[] variants = {new ProbeGlobalIllumination(), createIllumination(), null};
        for (ProbeGlobalIllumination illumination : variants) {
            List<HdrRenderer.Frame> frames = HdrRenderer.render(320, 180, app -> setUp(app, illumination),
                    Collections.nCopies(60, app -> { }));
            pictures.add(frames.get(59));
        }
        pictures.get(0).save("gi-objects-drawn", 1f);
        pictures.get(1).save("gi-objects-rays", 1f);
        double all = getDifference(pictures.get(0), pictures.get(2));
        double difference = getDifference(pictures.get(0), pictures.get(1));
        System.out.printf("objects: %.4f of %.4f different%n", difference, all);
        assertTrue(all > 0.05, "There is no bounced light");
        assertTrue(difference < 0.04 * all, "Rays find other surfaces: " + difference + " of " + all);
    }

    private static void setUp(SimpleApplication app, ProbeGlobalIllumination illumination) {
        AssetManager assets = app.getAssetManager();
        app.getViewPort().setBackgroundColor(ColorRGBA.Black);
        app.getCamera().setFrustumPerspective(75f, 320f / 180f, 0.1f, 100f);
        app.getCamera().setLocation(new Vector3f(0f, 1.8f, 0.5f));
        app.getCamera().lookAtDirection(new Vector3f(0f, -0.1f, -1f), Vector3f.UNIT_Y);
        Node root = app.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(0.1f, -0.8f, 1f).normalizeLocal(), ColorRGBA.White.mult(6f)));
        add(root, new Box(new Vector3f(-4f, -0.2f, -4f), new Vector3f(4f, 0f, 6f)), createMaterial(assets, ColorRGBA.LightGray));
        add(root, new Box(new Vector3f(-4f, 0f, -4.2f), new Vector3f(4f, 2.2f, -4f)), createMaterial(assets, ColorRGBA.White));
        add(root, new Box(new Vector3f(-4.2f, 0f, -4f), new Vector3f(-4f, 4f, 6f)), createMaterial(assets, ColorRGBA.White));

        // A textured wall
        Material bricks = createMaterial(assets, ColorRGBA.White);
        bricks.setTexture("BaseColorMap", assets.loadTexture("Textures/Terrain/BrickWall/BrickWall.jpg"));
        add(root, new Box(new Vector3f(-4f, 0f, 6f), new Vector3f(-1.5f, 4f, 6.2f)), bricks);
        // Two sheets, one with holes. The sun shines on the back of both. Only the second one is
        // lit there, because the first one has the normal of its front on both sides.
        Material sheet = createMaterial(assets, ColorRGBA.Red);
        sheet.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
        addSheet(root, sheet, 1.1f, 5f);
        Material leaves = createMaterial(assets, ColorRGBA.White);
        leaves.setTexture("BaseColorMap", assets.loadTexture("Models/Tree/Leaves.png"));
        leaves.setFloat("AlphaDiscardThreshold", 0.5f);
        leaves.setBoolean("TwoSidedLighting", true);
        leaves.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
        addSheet(root, leaves, 3.8f, 4.5f);
        // Older materials
        Material phong = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
        phong.setBoolean("UseMaterialColors", true);
        phong.setColor("Diffuse", ColorRGBA.Green);
        add(root, new Sphere(16, 16, 0.7f), phong).setLocalTranslation(2.8f, 0.7f, 2.5f);
        Material lamp = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        lamp.setColor("Color", new ColorRGBA(2f, 1f, 4f, 1f));
        add(root, new Box(0.3f, 0.3f, 0.3f), lamp).setLocalTranslation(-3.4f, 0.4f, -2.5f);
        // Instances, larger and mirrored
        InstancedNode instances = new InstancedNode("Instances");
        Material blue = createMaterial(assets, ColorRGBA.Blue);
        blue.setBoolean("UseInstancing", true);
        Mesh box = new Box(0.4f, 0.4f, 0.4f);
        for (int i = 0; i < 3; i++) {
            Geometry geometry = add(instances, box, blue);
            geometry.setLocalScale(i == 1 ? -1f : 1f, 1f + i * 0.5f, 1f);
            geometry.setLocalTranslation(3.4f, 0.4f + i * 0.2f, -3.2f + i * 1.3f);
        }
        instances.instance();
        root.attachChild(instances);
        Node jaime = (Node) assets.loadModel("Models/Jaime/Jaime.j3o");
        AnimMigrationUtils.migrate(jaime);
        jaime.setLocalScale(1.5f);
        jaime.setLocalTranslation(-2.5f, 0f, 1.5f);
        jaime.getControl(SkinningControl.class).setHardwareSkinningPreferred(true);
        root.attachChild(jaime);

        FrameGraph graph = new FrameGraph(assets);
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        if (illumination != null) {
            illumination.setProbesPerFrame(320);
            illumination.setDrawCallsPerFrame(100000);
            illumination.setReactionTime(0f);
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
        }
        app.getViewPort().setPipeline(graph);
    }

    /** Adds a sheet with its back to the sun. */
    private static void addSheet(Node parent, Material material, float x, float z) {
        Geometry sheet = add(parent, new Quad(2.5f, 3f), material);
        sheet.setLocalTranslation(x, 0f, z);
    }

    private static Material createMaterial(AssetManager assets, ColorRGBA color) {
        Material material = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 1f);
        return material;
    }

    private static Geometry add(Node parent, Mesh mesh, Material material) {
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        parent.attachChild(geometry);
        return geometry;
    }

    @AfterEach
    void checkSource() {
        assertTrue(source == null || source.used, "The driver can't trace rays");
    }
}
