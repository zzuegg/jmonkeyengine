/*
 * Copyright (c) 2009-2025 jMonkeyEngine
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
package com.jme3.anim;

import com.jme3.animation.Bone;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Saving and loading must not change the order of the children.
 */
public class ChildOrderTest {

    private final AssetManager assetManager = new DesktopAssetManager(true);

    @Test
    public void jointsKeepTheirOrder() throws Exception {
        Joint root = new Joint("root");
        for (int i = 0; i < 3; i++) {
            root.addChild(new Joint("child" + i));
        }
        Joint loaded = BinaryExporter.saveAndLoad(assetManager, root);
        assertEquals(3, loaded.getChildren().size());
        for (int i = 0; i < 3; i++) {
            assertEquals("child" + i, loaded.getChildren().get(i).getName());
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    public void bonesKeepTheirOrder() throws Exception {
        Bone root = createBone("root");
        for (int i = 0; i < 3; i++) {
            root.addChild(createBone("child" + i));
        }
        Bone loaded = BinaryExporter.saveAndLoad(assetManager, root);
        assertEquals(3, loaded.getChildren().size());
        for (int i = 0; i < 3; i++) {
            assertEquals("child" + i, loaded.getChildren().get(i).getName());
        }
    }

    @SuppressWarnings("deprecation")
    private static Bone createBone(String name) {
        Bone bone = new Bone(name);
        bone.setBindTransforms(new Vector3f(), new Quaternion(), new Vector3f(1f, 1f, 1f));
        return bone;
    }
}
