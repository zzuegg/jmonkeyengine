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
package com.jme3.terrain.vegetation;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.Vector3f;
import com.jme3.texture.Texture2D;
import java.io.IOException;

/**
 * Pictures of a model from many directions, which replace it in the distance. Unlike a plain
 * billboard, an impostor turns smoothly when the camera moves around it, and is lit like the
 * model. It is made by {@link ImpostorBaker}, and can be saved as a .j3o file so that games load
 * it with the asset manager:
 *
 * <pre>Impostor impostor = (Impostor) assetManager.loadAsset("Models/Oak/OakImpostor.j3o");</pre>
 */
public class Impostor implements Savable {

    private Texture2D colorMap;
    private Texture2D surfaceMap;
    private int framesPerSide;
    private Vector3f center;
    private float radius;
    private float roughness;

    /**
     * For serialization only. Do not use.
     */
    protected Impostor() {
    }

    Impostor(Texture2D colorMap, Texture2D surfaceMap, int framesPerSide, Vector3f center,
            float radius, float roughness) {
        this.colorMap = colorMap;
        this.surfaceMap = surfaceMap;
        this.framesPerSide = framesPerSide;
        this.center = center.clone();
        this.radius = radius;
        this.roughness = roughness;
    }

    /**
     * Returns the colors and the opacity.
     *
     * @return the pre-existing texture
     */
    public Texture2D getColorMap() {
        return colorMap;
    }

    /**
     * Returns the shape: the X and Y components of the normal in red and green, the depth in blue
     * and the translucency in alpha.
     *
     * @return the pre-existing texture
     */
    public Texture2D getSurfaceMap() {
        return surfaceMap;
    }

    /**
     * Returns the number of pictures along each edge of the textures.
     *
     * @return the number of pictures
     */
    public int getFramesPerSide() {
        return framesPerSide;
    }

    /**
     * Returns the center of the sphere that encloses the model.
     *
     * @return the pre-existing vector, in model space
     */
    public Vector3f getCenter() {
        return center;
    }

    /**
     * Returns the radius of the sphere that encloses the model.
     *
     * @return the radius in model space
     */
    public float getRadius() {
        return radius;
    }

    /**
     * Returns the roughness of the whole model.
     *
     * @return the roughness, from 0 to 1
     */
    public float getRoughness() {
        return roughness;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        // A texture that was loaded from an asset would only save its name, but these have none.
        capsule.write(colorMap, "colorMap", null);
        capsule.write(surfaceMap, "surfaceMap", null);
        capsule.write(framesPerSide, "framesPerSide", 0);
        capsule.write(center, "center", null);
        capsule.write(radius, "radius", 0f);
        capsule.write(roughness, "roughness", 1f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        colorMap = (Texture2D) capsule.readSavable("colorMap", null);
        surfaceMap = (Texture2D) capsule.readSavable("surfaceMap", null);
        framesPerSide = capsule.readInt("framesPerSide", 0);
        center = (Vector3f) capsule.readSavable("center", null);
        radius = capsule.readFloat("radius", 0f);
        roughness = capsule.readFloat("roughness", 1f);
    }
}
