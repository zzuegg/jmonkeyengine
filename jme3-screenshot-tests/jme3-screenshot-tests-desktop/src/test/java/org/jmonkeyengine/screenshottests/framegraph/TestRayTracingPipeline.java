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

import com.jme3.app.SimpleApplication;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.raytracing.RayTracingMesh;
import com.jme3.raytracing.RayTracingScene;
import com.jme3.renderer.Caps;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.shader.VarType;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.texture.TextureImage;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests ray tracing pipelines from the material definition to the picture, with several
 * hit groups and miss shaders. Needs a renderer with ray tracing.
 */
@Tag("integration")
class TestRayTracingPipeline {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;

    @Test
    void eachObjectRunsItsShaders() throws Exception {
        AtomicBoolean supported = new AtomicBoolean(true);
        Texture2D target = new Texture2D(WIDTH, HEIGHT, Image.Format.RGBA16F);
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            if (!app.getRenderer().getCaps().contains(Caps.RayTracingPipeline)) {
                supported.set(false);
                return;
            }
            app.getAssetManager().registerLocator("/", ClasspathLocator.class);
            Material screen = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
            screen.setTexture("ColorMap", target);
            Geometry picture = new Geometry("Picture", new Quad(WIDTH, HEIGHT));
            picture.setMaterial(screen);
            app.getGuiNode().detachAllChildren();
            app.getGuiNode().attachChild(picture);
            app.getGuiViewPort().setOutputFrameBuffer(app.getViewPort().getOutputFrameBuffer());
        }, List.of(app -> trace(app, target)));
        Assumptions.assumeTrue(supported.get(), "Needs ray tracing pipelines");

        Frame frame = frames.get(0);
        frame.save("rt-pipeline", 1f);
        assertColor(frame, 0.5, 0.95, 0.2, 0.4, 0.8, "sky");
        // 0.2 + 0.8 times the cosine of the light, which is 0.842
        assertColor(frame, 0.05, 0.1, 0.961, 0.323, 0.105, "sunny ground");
        // The mirror in the middle shows the sky at its top.
        assertColor(frame, 0.5, 0.62, 0.18, 0.36, 0.72, "mirror");
        // The sphere on the right consists of stripes, and sky or ground is between them.
        int changes = 0;
        for (int y = 1; y < HEIGHT; y++) {
            int x = (int) (WIDTH * 0.8);
            if (Math.abs(frame.get(x, y, 2) - frame.get(x, y - 1, 2)) > 0.05) {
                changes++;
            }
        }
        assertTrue(changes >= 8, "Only " + changes + " edges of stripes");
    }

    private static void trace(SimpleApplication app, Texture2D target) {
        if (!app.getRenderer().getCaps().contains(Caps.RayTracingPipeline)) {
            return;
        }
        RayTracingScene scene = new RayTracingScene();
        RayTracingScene.Instance ground = scene.add(new RayTracingMesh(new Quad(100f, 100f)));
        ground.setTransform(new Matrix4f(1, 0, 0, -50, 0, 0, 1, 0, 0, -1, 0, 50, 0, 0, 0, 1));
        RayTracingMesh sphere = new RayTracingMesh(new Sphere(64, 64, 1f));
        for (int i = 0; i < 3; i++) {
            RayTracingScene.Instance instance = scene.add(sphere);
            instance.setCustomId(i + 1);
            instance.setHitGroup(i);
            instance.setOpaque(i != 2);
            instance.setTransform(new Matrix4f(1, 0, 0, i * 2.5f - 2.5f, 0, 1, 0, 1, 0, 0, 1, 0, 0, 0, 0, 1));
        }

        Material material = new Material(app.getAssetManager(), "TestMatDefs/RayPipeline.j3md");
        material.setParam("Scene", VarType.AccelerationStructure, scene);
        material.setParam("Target", VarType.Image2D, new TextureImage(target, TextureImage.Access.WriteOnly));
        material.setVector3("LightDirection", new Vector3f(-0.4f, -1f, -0.5f).normalizeLocal());
        material.setColor("MatteColor", new ColorRGBA(1.1f, 0.37f, 0.12f, 1f));
        material.setColor("SkyColor", new ColorRGBA(0.2f, 0.4f, 0.8f, 1f));
        material.traceRays(app.getRenderManager(), WIDTH, HEIGHT, 1);
    }

    private static void assertColor(Frame frame, double x, double y, double r, double g, double b, String name) {
        int px = (int) (x * WIDTH);
        int py = (int) (y * HEIGHT);
        assertEquals(r, frame.get(px, py, 0), 0.02, name);
        assertEquals(g, frame.get(px, py, 1), 0.02, name);
        assertEquals(b, frame.get(px, py, 2), 0.02, name);
    }
}
