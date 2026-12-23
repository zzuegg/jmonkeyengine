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
package com.jme3.anim.property;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.shader.VarType;
import com.jme3.util.clone.Cloner;
import java.io.IOException;

/**
 * Animates how a texture is placed, with a matrix parameter of one or more
 * materials, such as BaseColorMapTransform of PBRLighting. Has 5 components:
 * the offset (u, v), the rotation in radians and the scale (u, v). The texture
 * coordinates are scaled first, then rotated and moved.
 */
public class TextureTransformProperty implements AnimatedProperty {

    private Material[] materials;
    private String parameter;

    /**
     * Serialization-only. Do not use.
     */
    protected TextureTransformProperty() {
    }

    /**
     * Creates a property.
     *
     * @param parameter the name of a parameter with type Matrix3
     * @param materials the materials to change (at least one, all must declare
     * the parameter)
     */
    public TextureTransformProperty(String parameter, Material... materials) {
        if (materials.length == 0) {
            throw new IllegalArgumentException("Animating a parameter needs a material.");
        }
        for (Material material : materials) {
            if (!supports(material, parameter)) {
                throw new IllegalArgumentException(
                        parameter + " is no matrix in " + material.getMaterialDef().getAssetName());
            }
        }
        this.parameter = parameter;
        this.materials = materials.clone();
    }

    /**
     * Tests whether a material has a parameter that can be animated.
     *
     * @param material the material (not null)
     * @param parameter the name of the parameter
     * @return true if the definition of the material declares the parameter
     * with type Matrix3
     */
    public static boolean supports(Material material, String parameter) {
        MatParam declared = material.getMaterialDef().getMaterialParam(parameter);
        return declared != null && declared.getVarType() == VarType.Matrix3;
    }

    /**
     * Returns the name of the animated parameter.
     *
     * @return the name (not null)
     */
    public String getParameter() {
        return parameter;
    }

    /**
     * Returns the animated materials.
     *
     * @return a new array of the materials
     */
    public Material[] getMaterials() {
        return materials.clone();
    }

    @Override
    public int getComponentCount() {
        return 5;
    }

    @Override
    public void getValue(float[] store) {
        Object value = materials[0].getParamValue(parameter);
        Matrix3f matrix = value instanceof Matrix3f ? (Matrix3f) value : Matrix3f.IDENTITY;
        float a = matrix.get(0, 0);
        float b = matrix.get(0, 1);
        float c = matrix.get(1, 0);
        float d = matrix.get(1, 1);
        float scaleX = FastMath.sqrt(a * a + c * c);
        float rotation = scaleX > 0f ? FastMath.atan2(0f - c, a) : FastMath.atan2(b, d);
        store[0] = matrix.get(0, 2);
        store[1] = matrix.get(1, 2);
        store[2] = rotation;
        store[3] = scaleX;
        // Negative if the texture is mirrored
        store[4] = b * FastMath.sin(rotation) + d * FastMath.cos(rotation);
    }

    @Override
    public void setValue(float[] value) {
        float sin = FastMath.sin(value[2]);
        float cos = FastMath.cos(value[2]);
        for (Material material : materials) {
            material.setParam(parameter, VarType.Matrix3, new Matrix3f(
                    cos * value[3], sin * value[4], value[0],
                    0f - sin * value[3], cos * value[4], value[1],
                    0f, 0f, 1f));
        }
    }

    @Override
    public void blendValues(float[] store, float[] other, float weight) {
        if (store[3] * other[3] < 0f) {
            // The same transform with other signs
            store[2] += FastMath.PI;
            store[3] = -store[3];
            store[4] = -store[4];
        }
        // Full turns can't be seen, so the texture takes the shortest way.
        float turn = (other[2] - store[2]) / FastMath.TWO_PI;
        store[2] += FastMath.TWO_PI * Math.round(turn);
        AnimatedProperty.super.blendValues(store, other, weight);
    }

    @Override
    public AnimatedProperty[] split() {
        AnimatedProperty[] result = new AnimatedProperty[materials.length];
        for (int i = 0; i < result.length; ++i) {
            result[i] = new TextureTransformProperty(parameter, materials[i]);
        }
        return result;
    }

    @Override
    public boolean isSameProperty(AnimatedProperty other) {
        if (!(other instanceof TextureTransformProperty)) {
            return false;
        }
        TextureTransformProperty property = (TextureTransformProperty) other;
        if (property.materials.length != materials.length || !property.parameter.equals(parameter)) {
            return false;
        }
        for (int i = 0; i < materials.length; ++i) {
            if (property.materials[i] != materials[i]) {
                return false;
            }
        }
        return true;
    }

    @Override
    public TextureTransformProperty jmeClone() {
        try {
            return (TextureTransformProperty) super.clone();
        } catch (CloneNotSupportedException exception) {
            throw new AssertionError(exception);
        }
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        // The cloner decides whether the clone of the model shares its materials.
        materials = materials.clone();
        for (int i = 0; i < materials.length; ++i) {
            materials[i] = cloner.clone(materials[i]);
        }
    }

    @Override
    public void write(JmeExporter exporter) throws IOException {
        OutputCapsule capsule = exporter.getCapsule(this);
        capsule.write(materials, "materials", null);
        capsule.write(parameter, "parameter", null);
    }

    @Override
    public void read(JmeImporter importer) throws IOException {
        InputCapsule capsule = importer.getCapsule(this);
        Savable[] savables = capsule.readSavableArray("materials", new Savable[0]);
        materials = new Material[savables.length];
        System.arraycopy(savables, 0, materials, 0, savables.length);
        parameter = capsule.readString("parameter", null);
    }
}
