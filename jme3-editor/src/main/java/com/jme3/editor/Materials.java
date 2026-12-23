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
package com.jme3.editor;

import com.jme3.decal.Decal;
import com.jme3.material.Material;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;

/** The materials of everything that has one: objects, and decals, which are nodes. */
final class Materials {

    private Materials() {
    }

    /** Returns the material, or null if there is none. */
    static Material of(Spatial item) {
        return item instanceof Geometry ? ((Geometry) item).getMaterial()
                : item instanceof Decal ? ((Decal) item).getMaterial() : null;
    }

    /**
     * Changes the material.
     *
     * @throws IllegalArgumentException if it is made for decals and the item is none, or the other way round
     */
    static void set(Spatial item, Material material) {
        if (item instanceof Decal) {
            if (!isForDecals(material)) {
                // It would go to everything that hangs on the decal.
                throw new IllegalArgumentException("This material is not made for decals.");
            }
            ((Decal) item).setMaterial(material);
        } else if (isForDecals(material)) {
            throw new IllegalArgumentException("This material is made for decals.");
        } else {
            item.setMaterial(material);
        }
    }

    /** Games can have definitions of their own for decals, which all need this parameter. */
    static boolean isForDecals(Material material) {
        return material.getMaterialDef().getMaterialParam("WorldToClip") != null;
    }
}
