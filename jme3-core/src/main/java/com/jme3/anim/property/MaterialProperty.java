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
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector4f;
import com.jme3.shader.VarType;
import com.jme3.util.clone.Cloner;
import java.io.IOException;

/**
 * Animates a number or color parameter of one or more materials.
 */
public class MaterialProperty implements AnimatedProperty {

    private Material[] materials;
    private String parameter;
    private int componentCount;

    /**
     * Serialization-only. Do not use.
     */
    protected MaterialProperty() {
    }

    /**
     * Creates a property.
     *
     * @param parameter the name of a parameter with type Float, or type Vector4
     * for a color
     * @param componentCount 1 for a number, 3 for a color that keeps its alpha,
     * or 4 for a color with alpha
     * @param materials the materials to change (at least one, all must declare
     * the parameter)
     */
    public MaterialProperty(String parameter, int componentCount, Material... materials) {
        if (materials.length == 0) {
            throw new IllegalArgumentException("Animating a parameter needs a material.");
        }
        for (Material material : materials) {
            if (!supports(material, parameter, componentCount)) {
                throw new IllegalArgumentException("Can't animate " + componentCount + " component(s) of "
                        + parameter + " in " + material.getMaterialDef().getAssetName());
            }
        }
        this.parameter = parameter;
        this.componentCount = componentCount;
        this.materials = materials.clone();
    }

    /**
     * Tests whether a material has a parameter that can be animated.
     *
     * @param material the material (not null)
     * @param parameter the name of the parameter
     * @param componentCount 1 for a number, 3 or 4 for a color
     * @return true if the definition of the material declares the parameter
     * with a type that fits
     */
    public static boolean supports(Material material, String parameter, int componentCount) {
        MatParam declared = material.getMaterialDef().getMaterialParam(parameter);
        if (declared == null) {
            return false;
        }
        return componentCount == 1 ? declared.getVarType() == VarType.Float
                : (componentCount == 3 || componentCount == 4) && declared.getVarType() == VarType.Vector4;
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
        return componentCount;
    }

    @Override
    public void getValue(float[] store) {
        Object value = materials[0].getParamValue(parameter);
        if (value instanceof Float) {
            store[0] = (Float) value;
        } else if (value instanceof ColorRGBA) {
            ColorRGBA color = (ColorRGBA) value;
            store[0] = color.r;
            store[1] = color.g;
            store[2] = color.b;
            if (componentCount == 4) {
                store[3] = color.a;
            }
        } else if (value instanceof Vector4f) {
            Vector4f vector = (Vector4f) value;
            for (int i = 0; i < componentCount; ++i) {
                store[i] = vector.get(i);
            }
        }
    }

    @Override
    public void setValue(float[] value) {
        for (Material material : materials) {
            if (componentCount == 1) {
                material.setFloat(parameter, value[0]);
            } else {
                float alpha = componentCount == 4 ? value[3] : getAlpha(material);
                material.setColor(parameter, new ColorRGBA(value[0], value[1], value[2], alpha));
            }
        }
    }

    private float getAlpha(Material material) {
        Object value = material.getParamValue(parameter);
        if (value instanceof ColorRGBA) {
            return ((ColorRGBA) value).a;
        }
        return value instanceof Vector4f ? ((Vector4f) value).w : 1f;
    }

    @Override
    public AnimatedProperty[] split() {
        AnimatedProperty[] result = new AnimatedProperty[materials.length];
        for (int i = 0; i < result.length; ++i) {
            result[i] = new MaterialProperty(parameter, componentCount, materials[i]);
        }
        return result;
    }

    @Override
    public boolean isSameProperty(AnimatedProperty other) {
        if (!(other instanceof MaterialProperty)) {
            return false;
        }
        MaterialProperty property = (MaterialProperty) other;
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
    public MaterialProperty jmeClone() {
        try {
            return (MaterialProperty) super.clone();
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
        capsule.write(componentCount, "componentCount", 1);
    }

    @Override
    public void read(JmeImporter importer) throws IOException {
        InputCapsule capsule = importer.getCapsule(this);
        Savable[] savables = capsule.readSavableArray("materials", new Savable[0]);
        materials = new Material[savables.length];
        System.arraycopy(savables, 0, materials, 0, savables.length);
        parameter = capsule.readString("parameter", null);
        componentCount = capsule.readInt("componentCount", 1);
    }
}
