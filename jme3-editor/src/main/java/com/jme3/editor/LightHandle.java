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

import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.function.BooleanSupplier;

/**
 * Stands for a light, so that it can be selected, moved and turned like a part
 * of the scene. It is never in the scene itself, and never saved.
 */
final class LightHandle extends Node {

    private final Light light;
    private Spatial owner;
    private final String firstName;
    /** The color without the brightness, so that a dark one can be chosen and stays. */
    private final ColorRGBA hue = new ColorRGBA();
    private float brightness;
    /** The color that the light has got from these two. */
    private final ColorRGBA mixed = new ColorRGBA(Float.NaN, 0, 0, 0);
    /** The transform that the light has already got. */
    private final Transform applied = new Transform();
    /** Whether something else decides where the light shines. */
    private BooleanSupplier turnedElsewhere = () -> false;

    /**
     * Creates a handle.
     *
     * @param light the light
     * @param owner the part of the scene that has the light
     * @param place where to show it if the light itself has no place
     */
    LightHandle(Light light, Spatial owner, Vector3f place) {
        super("Light");
        this.light = light;
        this.owner = owner;
        firstName = light.getName();
        setLocalTranslation(place);
        Vector3f direction = getDirection();
        if (direction != null) {
            setLocalRotation(towards(direction));
        }
        pull();
        applied.set(getLocalTransform());
    }

    Light getLight() {
        return light;
    }

    Spatial getOwner() {
        return owner;
    }

    void setOwner(Spatial owner) {
        this.owner = owner;
    }

    /** Returns the color with 1 as its largest part, or a darker one if the user has chosen it. */
    ColorRGBA getHue() {
        separate();
        return hue;
    }

    float getBrightness() {
        separate();
        return brightness;
    }

    void setHue(ColorRGBA next) {
        separate();
        hue.set(next);
        mix();
    }

    void setBrightness(float next) {
        separate();
        brightness = next;
        mix();
    }

    private void mix() {
        mixed.set(hue.r * brightness, hue.g * brightness, hue.b * brightness, light.getColor().a);
        light.setColor(mixed.clone());
    }

    /** Finds both again if the color of the light was changed elsewhere. */
    private void separate() {
        ColorRGBA c = light.getColor();
        if (c.equals(mixed)) {
            return;
        }
        mixed.set(c);
        brightness = Math.max(c.r, Math.max(c.g, c.b));
        if (brightness > 0) {
            hue.set(c.r / brightness, c.g / brightness, c.b / brightness, 1);
        } else {
            hue.set(1, 1, 1, 1);
            brightness = 0;
        }
    }

    @Override
    public String getName() {
        return light == null || light.getName() == null || light.getName().isEmpty() ? describe(light)
                : light.getName();
    }

    @Override
    public void setName(String name) {
        super.setName(name);
        if (light != null) {
            // A light without a name is only shown with one.
            boolean none = (firstName == null || firstName.isEmpty()) && describe(light).equals(name);
            light.setName(none ? firstName : name);
        }
    }

    /** Tells what kind of light it is. */
    static String describe(Light light) {
        if (light == null) {
            return "Light";
        }
        switch (light.getType()) {
            case Directional:
                return "Sun";
            case Point:
                return "Point light";
            case Spot:
                return "Spot light";
            case Ambient:
                return "Ambient light";
            case Probe:
                return "Light probe";
            default:
                return light.getClass().getSimpleName().replace("Light", " light");
        }
    }

    /** Sets who knows whether something else decides where the light shines. Then turning this handle does nothing. */
    void setTurnedElsewhere(BooleanSupplier turnedElsewhere) {
        this.turnedElsewhere = turnedElsewhere;
    }

    /** Tells whether the light is somewhere, and does not only have a direction. */
    boolean hasPlace() {
        return getPlace() != null;
    }

    /**
     * Gives the light the transform of this handle if the user has changed it,
     * or else takes over what has changed about the light. Call it once a frame
     * and before the scene is saved.
     */
    void sync() {
        if (!getLocalScale().equals(Vector3f.UNIT_XYZ)) {
            // When it is scaled together with other parts of the scene.
            setLocalScale(1);
        }
        Transform now = getLocalTransform();
        if (!now.getTranslation().equals(applied.getTranslation())) {
            setPlace(now.getTranslation().clone());
        }
        if (!now.getRotation().equals(applied.getRotation()) && !turnedElsewhere.getAsBoolean()) {
            setDirection(now.getRotation());
        }
        pull();
        applied.set(getLocalTransform());
    }

    /** Only takes over real changes, because turning a direction into angles and back is not exact. */
    private void pull() {
        Vector3f place = getPlace();
        if (place != null && !place.equals(getLocalTranslation())) {
            setLocalTranslation(place);
        }
        if (light instanceof AreaLight) {
            if (!((AreaLight) light).getRotation().equals(getLocalRotation())) {
                setLocalRotation(((AreaLight) light).getRotation());
            }
            return;
        }
        Vector3f direction = getDirection();
        if (direction != null && direction.distance(getLocalRotation().mult(Vector3f.UNIT_Z)) > 1e-4f) {
            setLocalRotation(towards(direction));
        }
    }

    private Vector3f getPlace() {
        if (light instanceof PointLight) {
            return ((PointLight) light).getPosition();
        } else if (light instanceof SpotLight) {
            return ((SpotLight) light).getPosition();
        } else if (light instanceof AreaLight) {
            return ((AreaLight) light).getPosition();
        }
        return light instanceof LightProbe ? ((LightProbe) light).getPosition() : null;
    }

    private void setPlace(Vector3f place) {
        if (light instanceof PointLight) {
            ((PointLight) light).setPosition(place);
        } else if (light instanceof SpotLight) {
            ((SpotLight) light).setPosition(place);
        } else if (light instanceof AreaLight) {
            ((AreaLight) light).setPosition(place);
        } else if (light instanceof LightProbe) {
            ((LightProbe) light).setPosition(place);
        }
    }

    /** Returns where the light shines, or null if it shines everywhere. */
    Vector3f getDirection() {
        if (light instanceof DirectionalLight) {
            return ((DirectionalLight) light).getDirection();
        } else if (light instanceof SpotLight) {
            return ((SpotLight) light).getDirection();
        }
        return light instanceof AreaLight ? ((AreaLight) light).getRotation().mult(Vector3f.UNIT_Z) : null;
    }

    private void setDirection(Quaternion rotation) {
        if (light instanceof DirectionalLight) {
            ((DirectionalLight) light).setDirection(rotation.mult(Vector3f.UNIT_Z));
        } else if (light instanceof SpotLight) {
            ((SpotLight) light).setDirection(rotation.mult(Vector3f.UNIT_Z));
        } else if (light instanceof AreaLight) {
            ((AreaLight) light).setRotation(rotation.clone());
        }
    }

    private static Quaternion towards(Vector3f direction) {
        Vector3f up = Math.abs(direction.y) > 0.99f * direction.length() ? Vector3f.UNIT_Z : Vector3f.UNIT_Y;
        return new Quaternion().lookAt(direction, up);
    }
}
