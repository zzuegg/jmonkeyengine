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
package com.jme3.bullet.collision.shapes;

import com.github.stephengold.joltjni.HeightFieldShapeConstants;
import com.github.stephengold.joltjni.HeightFieldShapeSettings;
import com.github.stephengold.joltjni.Quat;
import com.github.stephengold.joltjni.RotatedTranslatedShape;
import com.github.stephengold.joltjni.ShapeRefC;
import com.github.stephengold.joltjni.Vec3;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import java.io.IOException;

/**
 * Uses Bullet Physics Heightfield terrain collision system. This is MUCH faster
 * than using a regular mesh.
 * There are a couple tricks though:
 *	-No rotation or translation is supported.
 *	-The collision bbox must be centered around 0,0,0 with the height above and below the y-axis being
 *	equal on either side. If not, the whole collision box is shifted vertically and objects don't collide
 *	as they should.
 *
 * @author Brent Owens
 */
public class HeightfieldCollisionShape extends CollisionShape {

    /**
     * side length of the blocks that the native shape is divided into
     */
    private static final int BLOCK_SIZE = 4;
    private static final float SQRT_HALF = (float) Math.sqrt(0.5);

    protected int heightStickWidth;
    protected int heightStickLength;
    protected float[] heightfieldData;
    protected float heightScale;
    protected float minHeight;
    protected float maxHeight;
    protected int upAxis;
    protected boolean flipQuadEdges;

    /**
     * No-argument constructor needed by SavableClassUtil. Do not invoke
     * directly!
     */
    protected HeightfieldCollisionShape() {
    }

    /**
     * Instantiate a new shape for the specified height map.
     *
     * @param heightmap (not null, length&ge;4, length a perfect square)
     */
    public HeightfieldCollisionShape(float[] heightmap) {
        createCollisionHeightfield(heightmap, Vector3f.UNIT_XYZ);
    }

    /**
     * Instantiate a new shape for the specified height map and scale vector.
     *
     * @param heightmap (not null, length&ge;4, length a perfect square)
     * @param scale (not null, no negative component, unaffected, default=1,1,1)
     */
    public HeightfieldCollisionShape(float[] heightmap, Vector3f scale) {
        createCollisionHeightfield(heightmap, scale);
    }

    protected void createCollisionHeightfield(float[] heightmap, Vector3f worldScale) {
        this.scale = worldScale.clone();
        this.heightScale = 1;
        this.heightfieldData = heightmap;

        float limit = 0f;
        for (float height : heightfieldData) {
            limit = Math.max(limit, Math.abs(height));
        }
        this.minHeight = -limit;
        this.maxHeight = limit;

        this.upAxis = 1;
        this.flipQuadEdges = false;

        heightStickWidth = (int) FastMath.sqrt(heightfieldData.length);
        heightStickLength = heightStickWidth;
    }

    /**
     * Does nothing.
     *
     * @return null
     */
    public Mesh createJmeMesh() {
        //TODO return Converter.convert(bulletMesh);
        return null;
    }

    @Override
    public boolean isConvex() {
        return false;
    }

    @Override
    public boolean isStaticOnly() {
        return true;
    }

    @Override
    protected ShapeRefC createNativeShape(boolean dynamic) {
        int width = heightStickWidth;
        int length = heightStickLength;
        int longest = Math.max(width, length);
        // Terrains have one sample more than a multiple of the block size, so
        // fill up the last blocks with holes.
        int count = Math.max(2 * BLOCK_SIZE, (longest + BLOCK_SIZE - 1) / BLOCK_SIZE * BLOCK_SIZE);

        // The native engine splits each square along the other diagonal, so
        // the samples get turned by 90 degrees, and the shape turns them back.
        float[] samples = new float[count * count];
        for (int z = 0; z < count; ++z) {
            for (int x = 0; x < count; ++x) {
                int oldX = width - 1 - z;
                samples[z * count + x] = x < length && oldX >= 0
                        ? heightfieldData[x * width + oldX]
                        : HeightFieldShapeConstants.cNoCollisionValue;
            }
        }
        Vec3 offset = new Vec3(-0.5f * (length - 1), 0f, -0.5f * (width - 1));
        HeightFieldShapeSettings settings
                = new HeightFieldShapeSettings(samples, offset, new Vec3(1f, 1f, 1f), count);
        settings.setBlockSize(BLOCK_SIZE);
        float maxError = 1e-3f * Math.max(1f, 1e-2f * (maxHeight - minHeight));
        settings.setBitsPerSample(Math.max(1, settings.calculateBitsPerSampleForError(maxError)));
        Quat turn = new Quat(0f, -SQRT_HALF, 0f, SQRT_HALF);
        return new RotatedTranslatedShape(new Vec3(), turn, build(settings)).toRefC();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(heightStickWidth, "heightStickWidth", 0);
        capsule.write(heightStickLength, "heightStickLength", 0);
        capsule.write(heightScale, "heightScale", 0);
        capsule.write(minHeight, "minHeight", 0);
        capsule.write(maxHeight, "maxHeight", 0);
        capsule.write(upAxis, "upAxis", 1);
        capsule.write(heightfieldData, "heightfieldData", new float[0]);
        capsule.write(flipQuadEdges, "flipQuadEdges", false);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);
        heightStickWidth = capsule.readInt("heightStickWidth", 0);
        heightStickLength = capsule.readInt("heightStickLength", 0);
        heightScale = capsule.readFloat("heightScale", 0);
        minHeight = capsule.readFloat("minHeight", 0);
        maxHeight = capsule.readFloat("maxHeight", 0);
        upAxis = capsule.readInt("upAxis", 1);
        heightfieldData = capsule.readFloatArray("heightfieldData", new float[0]);
        flipQuadEdges = capsule.readBoolean("flipQuadEdges", false);
    }
}
