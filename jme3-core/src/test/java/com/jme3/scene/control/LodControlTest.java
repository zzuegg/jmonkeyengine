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
package com.jme3.scene.control;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Format;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.scene.shape.Sphere;
import com.jme3.system.NullRenderer;
import com.jme3.util.BufferUtils;
import org.junit.jupiter.api.Test;

/**
 * Tests which level of detail {@link LodControl} picks.
 */
public class LodControlTest {

    private static int levelAt(float distance, float near) {
        Mesh mesh = new Sphere(64, 64, 1f);
        VertexBuffer[] levels = new VertexBuffer[4];
        levels[0] = mesh.getBuffer(Type.Index);
        int count = levels[0].getData().limit();
        for (int i = 1; i < levels.length; i++) {
            count = count / 12 * 3;
            levels[i] = new VertexBuffer(Type.Index);
            levels[i].setupData(Usage.Static, 3, Format.UnsignedShort,
                    BufferUtils.createShortBuffer(count));
        }
        mesh.setLodLevels(levels);
        Geometry geometry = new Geometry("sphere", mesh);
        LodControl control = new LodControl();
        geometry.addControl(control);
        geometry.updateGeometricState();

        Camera camera = new Camera(640, 480);
        camera.setFrustumPerspective(45f, 640f / 480f, near, 10000f);
        camera.setLocation(new Vector3f(0f, 0f, distance));
        control.render(new RenderManager(new NullRenderer()), new ViewPort("view", camera));
        return geometry.getLodLevel();
    }

    @Test
    public void testLevelDependsOnDistance() {
        assertEquals(0, levelAt(5f, 1f));
        assertEquals(3, levelAt(1000f, 1f));
    }

    @Test
    public void testLevelDoesNotDependOnNearPlane() {
        for (float distance = 5f; distance < 2000f; distance *= 1.3f) {
            int expected = levelAt(distance, 1f);
            assertEquals(expected, levelAt(distance, 0.01f));
            assertEquals(expected, levelAt(distance, 4f));
        }
    }
}
