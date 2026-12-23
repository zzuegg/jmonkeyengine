/*
 * Copyright (c) 2025 jMonkeyEngine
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
package com.jme3.scene.instancing;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that the {@link InstancedNode} class works correctly.
 *
 * @author copilot
 */
public class InstancedNodeTest {

    private static final AssetManager assetManager = new DesktopAssetManager(true);

    /**
     * Test that InstancedNode serialization preserves the InstanceNodeControl.
     */
    @Test
    public void testSerializationPreservesControl() throws Exception {
        // Create an InstancedNode
        InstancedNode instancedNode = new InstancedNode("test_instanced_node");

        // Verify the control exists before serialization
        assertEquals(1, instancedNode.getNumControls(),
                "InstancedNode should have 1 control before serialization");

        // Serialize and deserialize
        InstancedNode loaded = (InstancedNode) BinaryExporter.saveAndLoad(assetManager, instancedNode);

        // Verify the control exists after deserialization
        assertNotNull(loaded, "Loaded InstancedNode should not be null");
        assertEquals(1, loaded.getNumControls(),
                "InstancedNode should have 1 control after deserialization");
        
        // Verify the control is the right type
        assertNotNull(loaded.getControl(0), "Control should not be null");
    }

    /**
     * Test that a saved InstancedNode still draws its geometries as instances after loading.
     */
    @Test
    public void testSerializationKeepsInstances() throws Exception {
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setBoolean("UseInstancing", true);
        Mesh mesh = new Box(1f, 1f, 1f);
        InstancedNode instancedNode = new InstancedNode("test_instanced_node");
        for (int i = 0; i < 3; i++) {
            Geometry geometry = new Geometry("box" + i, mesh);
            geometry.setMaterial(material);
            geometry.setQueueBucket(Bucket.Transparent);
            geometry.setLocalTranslation(3f * i, 0f, 0f);
            instancedNode.attachChild(geometry);
        }
        instancedNode.instance();
        for (Spatial child : instancedNode.getChildren()) {
            assertEquals(Bucket.Transparent, child.getQueueBucket());
        }

        InstancedNode loaded = (InstancedNode) BinaryExporter.saveAndLoad(assetManager, instancedNode);

        assertEquals(4, loaded.getQuantity(), "3 geometries and 1 InstancedGeometry");
        InstancedGeometry instances = null;
        for (Spatial child : loaded.getChildren()) {
            if (child instanceof InstancedGeometry) {
                instances = (InstancedGeometry) child;
            } else {
                assertTrue(((Geometry) child).isGrouped());
            }
        }
        assertNotNull(instances);
        loaded.updateGeometricState();
        Camera camera = new Camera(100, 100);
        camera.setFrustumPerspective(45f, 1f, 1f, 100f);
        camera.setLocation(new Vector3f(3f, 0f, -20f));
        camera.update();
        instances.updateInstances(camera);
        assertEquals(3, instances.getNumVisibleInstances());
    }

    /**
     * Test that a copy has instances of its own.
     */
    @Test
    public void testCloneKeepsInstances() {
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setBoolean("UseInstancing", true);
        Mesh mesh = new Box(1f, 1f, 1f);
        InstancedNode original = new InstancedNode("test_instanced_node");
        for (int i = 0; i < 3; i++) {
            Geometry geometry = new Geometry("box" + i, mesh);
            geometry.setMaterial(material);
            geometry.setLocalTranslation(3f * i, 0f, 0f);
            original.attachChild(geometry);
        }
        original.instance();

        for (boolean cloneMaterials : new boolean[]{false, true}) {
            InstancedNode clone = original.clone(cloneMaterials);
            assertEquals(1, clone.getNumControls());
            assertEquals(4, clone.getQuantity(), "3 geometries and 1 InstancedGeometry");
            assertEquals(3, countInstances(clone));
            for (Spatial child : clone.getChildren()) {
                assertEquals(!cloneMaterials, ((Geometry) child).getMaterial() == material);
            }

            clone.detachChildNamed("box1");
            assertEquals(2, countInstances(clone));
            assertEquals(3, countInstances(original));
            clone.detachChildNamed("box0");
            clone.detachChildNamed("box2");
            assertEquals(0, countInstances(clone));
        }
    }

    private static int countInstances(InstancedNode node) {
        node.updateGeometricState();
        Camera camera = new Camera(100, 100);
        camera.setFrustumPerspective(45f, 1f, 1f, 100f);
        camera.setLocation(new Vector3f(3f, 0f, -20f));
        camera.update();
        int count = 0;
        for (Spatial child : node.getChildren()) {
            if (child instanceof InstancedGeometry) {
                ((InstancedGeometry) child).updateInstances(camera);
                count += ((InstancedGeometry) child).getNumVisibleInstances();
            }
        }
        return count;
    }
}
