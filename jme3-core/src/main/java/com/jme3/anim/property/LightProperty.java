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
import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.util.clone.Cloner;
import java.io.IOException;

/**
 * Animates a property of a light.
 */
public class LightProperty implements AnimatedProperty {

    /**
     * The properties of lights.
     */
    public enum Type {
        /**
         * The color including the brightness: red, green and blue.
         */
        Color,
        /**
         * The range of a point light or spotlight.
         */
        Range,
        /**
         * The inner angle of a spotlight (in radians).
         */
        InnerAngle,
        /**
         * The outer angle of a spotlight (in radians).
         */
        OuterAngle
    }

    /**
     * SpotLight only accepts angles below 90 degrees.
     */
    private static final float MAX_ANGLE = FastMath.HALF_PI - 0.000001f;

    private Light light;
    private Type type;

    /**
     * Serialization-only. Do not use.
     */
    protected LightProperty() {
    }

    /**
     * Creates a property.
     *
     * @param light the light to change (not null)
     * @param type the property to change, which the light must have
     */
    public LightProperty(Light light, Type type) {
        boolean supported = type == Type.Color || light instanceof SpotLight
                || type == Type.Range && light instanceof PointLight;
        if (!supported) {
            throw new IllegalArgumentException("A light with type " + light.getType() + " has no " + type);
        }
        this.light = light;
        this.type = type;
    }

    /**
     * Returns the animated light.
     *
     * @return the pre-existing light
     */
    public Light getLight() {
        return light;
    }

    /**
     * Returns which property of the light is animated.
     *
     * @return the type (not null)
     */
    public Type getType() {
        return type;
    }

    @Override
    public int getComponentCount() {
        return type == Type.Color ? 3 : 1;
    }

    @Override
    public void getValue(float[] store) {
        switch (type) {
            case Color:
                ColorRGBA color = light.getColor();
                store[0] = color.r;
                store[1] = color.g;
                store[2] = color.b;
                break;
            case Range:
                store[0] = light instanceof SpotLight ? ((SpotLight) light).getSpotRange()
                        : ((PointLight) light).getRadius();
                break;
            case InnerAngle:
                store[0] = ((SpotLight) light).getSpotInnerAngle();
                break;
            default:
                store[0] = ((SpotLight) light).getSpotOuterAngle();
        }
    }

    @Override
    public void setValue(float[] value) {
        switch (type) {
            case Color:
                light.setColor(new ColorRGBA(value[0], value[1], value[2], light.getColor().a));
                break;
            case Range:
                float range = Math.max(value[0], 0f);
                if (light instanceof SpotLight) {
                    ((SpotLight) light).setSpotRange(range);
                } else {
                    ((PointLight) light).setRadius(range);
                }
                break;
            case InnerAngle:
                ((SpotLight) light).setSpotInnerAngle(FastMath.clamp(value[0], 0f, MAX_ANGLE));
                break;
            default:
                ((SpotLight) light).setSpotOuterAngle(FastMath.clamp(value[0], 0f, MAX_ANGLE));
        }
    }

    @Override
    public boolean isSameProperty(AnimatedProperty other) {
        return other instanceof LightProperty && ((LightProperty) other).light == light
                && ((LightProperty) other).type == type;
    }

    @Override
    public LightProperty jmeClone() {
        try {
            return (LightProperty) super.clone();
        } catch (CloneNotSupportedException exception) {
            throw new AssertionError(exception);
        }
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        light = cloner.clone(light);
    }

    @Override
    public void write(JmeExporter exporter) throws IOException {
        OutputCapsule capsule = exporter.getCapsule(this);
        capsule.write(light, "light", null);
        capsule.write(type, "type", null);
    }

    @Override
    public void read(JmeImporter importer) throws IOException {
        InputCapsule capsule = importer.getCapsule(this);
        light = (Light) capsule.readSavable("light", null);
        type = capsule.readEnum("type", Type.class, null);
    }
}
