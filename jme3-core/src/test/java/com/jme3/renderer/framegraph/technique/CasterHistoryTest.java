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
package com.jme3.renderer.framegraph.technique;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.material.Material;
import com.jme3.material.MaterialDef;
import com.jme3.material.TechniqueDef;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import java.nio.FloatBuffer;
import org.junit.jupiter.api.Test;

/**
 * Tests if {@link CasterHistory} notices changes of meshes.
 */
public class CasterHistoryTest {

    private final Geometry geometry = new Geometry("box", new Box(1f, 1f, 1f));
    private final CasterHistory first = new CasterHistory(10);
    private final CasterHistory second = new CasterHistory(10);

    private static long update(CasterHistory history, Geometry geometry) {
        history.beginFrame();
        long state = history.update(geometry).state;
        history.endFrame();
        return state;
    }

    /** What the renderer does for the first view that shows a mesh. */
    private static void upload(Mesh mesh) {
        for (VertexBuffer buffer : mesh.getBufferList()) {
            buffer.clearUpdateNeeded();
        }
    }

    @Test
    void dataThatIsNeverUploadedIsNoChange() {
        assertEquals(update(first, geometry), update(first, geometry));
    }

    @Test
    void uploadingIsNoChange() {
        long state = update(first, geometry);
        upload(geometry.getMesh());
        assertEquals(state, update(first, geometry));
    }

    @Test
    void allViewsNoticeNewData() {
        for (VertexBuffer.Type type : new VertexBuffer.Type[]{VertexBuffer.Type.Position, VertexBuffer.Type.TexCoord}) {
            long state1 = update(first, geometry);
            long state2 = update(second, geometry);
            VertexBuffer buffer = geometry.getMesh().getBuffer(type);
            buffer.updateData((FloatBuffer) buffer.getData());
            assertNotEquals(state1, update(first, geometry), "first view, " + type);
            upload(geometry.getMesh());
            assertNotEquals(state2, update(second, geometry), "second view, " + type);
        }
    }

    @Test
    void replacedBuffersAreNoticed() {
        long state = update(first, geometry);
        Mesh mesh = geometry.getMesh();
        VertexBuffer copy = mesh.getBuffer(VertexBuffer.Type.Position).clone();
        mesh.clearBuffer(VertexBuffer.Type.Position);
        mesh.setBuffer(copy);
        assertNotEquals(state, update(first, geometry));
    }

    /** Such as leaves in the wind. */
    @Test
    void objectsThatTheirShaderMovesAlwaysChange() {
        MaterialDef definition = new MaterialDef(new DesktopAssetManager(), "test");
        geometry.setMaterial(new Material(definition));
        first.beginFrame();
        assertNotNull(first.update(geometry));
        definition.addTechniqueDef(new TechniqueDef(MotionVectors.TECHNIQUE, 1));
        first.beginFrame();
        assertNull(first.update(geometry));
    }
}
