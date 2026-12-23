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

import com.jme3.atmosphere.AerialPerspectiveTechnique;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.atmosphere.AtmosphereParameters;
import com.jme3.atmosphere.CloudShadowTechnique;
import com.jme3.atmosphere.CloudsTechnique;
import com.jme3.light.DirectionalLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.scene.Spatial;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The sky of a scene, which is an {@link Atmosphere} in its user data. The sun of
 * the scene decides where the sun is in the sky, and the air decides the color of
 * its light.
 */
final class SceneSky {

    /** The user data of the scene that holds its atmosphere. Games find it under this name. */
    static final String ATMOSPHERE = "Atmosphere";
    /** The highest place of the sun, in degrees above the horizon. Only the editor uses it. */
    private static final String NOON = "SkyNoon";
    /** How far sunrise is turned away from the X axis, in degrees. Only the editor uses it. */
    private static final String TURN = "SkyTurn";
    private static final float USUAL_NOON = 60;
    /** Sunlight that suits the brightness of other lights. */
    private static final float USUAL_BRIGHTNESS = 4;
    private static final float DEGREES_PER_HOUR = 15;
    private static final int SUNRISE = 6;

    private SceneSky() {
    }

    /** Returns the atmosphere that is saved with a scene, or null if it has none. */
    static Atmosphere of(Spatial scene) {
        Object value = scene.getUserData(ATMOSPHERE);
        return value instanceof Atmosphere ? (Atmosphere) value : null;
    }

    static Atmosphere of(SceneDocument document) {
        return of(document.getRoot());
    }

    /** Creates a sky that suits the brightness of other lights. */
    static Atmosphere create(SceneDocument document, Supplier<Atmosphere> maker) {
        FrameGraph graph = SceneDocument.lightingOf(document.getRoot());
        CloudsTechnique clouds = graph == null ? null : graph.getTechnique(CloudsTechnique.class);
        AerialPerspectiveTechnique air = graph == null ? null : graph.getTechnique(AerialPerspectiveTechnique.class);
        if (clouds != null || air != null) {
            // Techniques of a game have an atmosphere already, and there can only be one.
            return clouds != null ? clouds.getAtmosphere() : air.getAtmosphere();
        }
        Atmosphere result = maker.get();
        result.setSunIlluminance(new ColorRGBA(USUAL_BRIGHTNESS, USUAL_BRIGHTNESS, USUAL_BRIGHTNESS, 1));
        return result;
    }

    /** Adds a sky, and a sun if there is none, in one step that can be undone. */
    static void add(SceneDocument document, Atmosphere atmosphere) {
        Spatial root = document.getRoot();
        DirectionalLight present = document.getSun();
        DirectionalLight sun = present == null ? new DirectionalLight() : present;
        if (present == null) {
            sun.setName("Sun");
            sun.setDirection(direction(10, USUAL_NOON, 0).negateLocal());
        }
        Vector3f before = atmosphere.getSunDirection(null);
        ColorRGBA color = sun.getColor().clone();
        document.getHistory().run("add sky", () -> {
            if (present == null) {
                root.addLight(sun);
            }
            root.setUserData(ATMOSPHERE, atmosphere);
        }, () -> {
            root.setUserData(ATMOSPHERE, null);
            atmosphere.setSunDirection(before);
            sun.setColor(color);
            if (present == null) {
                root.removeLight(sun);
            }
        });
        document.update();
        update(document);
    }

    /** Removes the sky and the techniques that belong to it, in one step that can be undone. The sun stays. */
    static void remove(SceneDocument document) {
        Spatial root = document.getRoot();
        List<Object> data = Arrays.asList(of(document), root.getUserData(NOON), root.getUserData(TURN));
        FrameGraph graph = SceneDocument.lightingOf(root);
        TechniqueChoices before = graph == null ? null : new TechniqueChoices(graph);
        if (graph != null) {
            before.getWanted().stream().filter(SceneSky::isPartOf).forEach(graph::removeTechnique);
        }
        TechniqueChoices after = graph == null ? null : new TechniqueChoices(graph);
        document.getHistory().run("remove sky", () -> {
            setData(root, Arrays.asList(null, null, null));
            if (after != null) {
                after.restore();
            }
        }, () -> {
            setData(root, data);
            if (before != null) {
                before.restore();
            }
        });
    }

    private static void setData(Spatial root, List<Object> data) {
        root.setUserData(ATMOSPHERE, data.get(0));
        root.setUserData(NOON, data.get(1));
        root.setUserData(TURN, data.get(2));
    }

    /** Tells whether a technique draws a part of the sky. */
    static boolean isPartOf(RenderTechnique technique) {
        return technique instanceof CloudsTechnique || technique instanceof CloudShadowTechnique
                || technique instanceof AerialPerspectiveTechnique;
    }

    /**
     * Changes the techniques of the sky, in one step that can be undone. A scene
     * without lighting settings gets some.
     *
     * @param first a technique to put in front of the others of a slot, or null
     */
    static void change(SceneDocument document, String name, Supplier<FrameGraph> maker, Consumer<FrameGraph> action,
            RenderSlot slot, RenderTechnique first) {
        FrameGraph present = SceneDocument.lightingOf(document.getRoot());
        FrameGraph graph = present == null ? maker.get() : present;
        TechniqueChoices before = new TechniqueChoices(graph);
        action.accept(graph);
        if (first != null) {
            TechniqueChoices next = new TechniqueChoices(graph);
            next.addFirst(slot, first);
            next.restore();
        }
        TechniqueChoices after = new TechniqueChoices(graph);
        document.getHistory().run(name, () -> {
            after.restore();
            document.setLighting(graph);
        }, () -> {
            before.restore();
            document.setLighting(present);
        });
    }

    /** Puts the sun of the sky where the light of the scene says, and gives this light its color. */
    static void update(SceneDocument document) {
        Atmosphere atmosphere = of(document.getShown());
        DirectionalLight sun = document.getSun();
        if (atmosphere == null || sun == null) {
            return;
        }
        Vector3f direction = sun.getDirection().negate();
        if (direction.distanceSquared(atmosphere.getSunDirection(null)) > 1e-12f) {
            atmosphere.setSunDirection(direction);
        }
        ColorRGBA color = atmosphere.getSunLightColor(atmosphere.getGroundHeight(), null);
        if (!color.equals(sun.getColor())) {
            sun.setColor(color);
        }
    }

    // ---------------------------------------------------------- time of day

    /** Returns the direction towards the sun at a time. It rises at 6 and sets at 18 o'clock. */
    static Vector3f direction(float hours, float noon, float turn) {
        float angle = (hours - SUNRISE) * DEGREES_PER_HOUR * FastMath.DEG_TO_RAD;
        float height = noon * FastMath.DEG_TO_RAD;
        Vector3f result = new Vector3f(FastMath.cos(angle), FastMath.sin(angle) * FastMath.sin(height),
                FastMath.sin(angle) * FastMath.cos(height));
        return new Quaternion().fromAngleAxis(turn * FastMath.DEG_TO_RAD, Vector3f.UNIT_Y).mult(result)
                .normalizeLocal();
    }

    /** Returns the hours since midnight. */
    static float getTime(SceneDocument document) {
        Vector3f sun = turnedBack(document);
        float side = (float) Math.sqrt(sun.y * sun.y + sun.z * sun.z);
        float angle = FastMath.atan2(sun.y < 0 ? -side : side, sun.x) * FastMath.RAD_TO_DEG;
        float hours = angle / DEGREES_PER_HOUR + SUNRISE;
        return hours < 0 ? hours + 24 : hours;
    }

    static void setTime(SceneDocument document, float hours) {
        place(document, hours, getNoon(document), getTurn(document));
    }

    /** Returns the highest place of the sun in degrees. With more than 90, it stands on the other side. */
    static float getNoon(SceneDocument document) {
        Object saved = document.getRoot().getUserData(NOON);
        float noon = saved instanceof Float ? (Float) saved : USUAL_NOON;
        Vector3f sun = turnedBack(document);
        Vector3f expected = direction(getTime(document), noon, 0);
        if (sun.distance(expected) < 1e-3f) {
            return noon;
        }
        // The user has turned the light, so this is another path.
        return FastMath.atan2(Math.abs(sun.y), sun.y < 0 ? -sun.z : sun.z) * FastMath.RAD_TO_DEG;
    }

    static void setNoon(SceneDocument document, float noon) {
        place(document, getTime(document), noon, getTurn(document));
    }

    static float getTurn(SceneDocument document) {
        Object saved = document.getRoot().getUserData(TURN);
        return saved instanceof Float ? (Float) saved : 0;
    }

    static void setTurn(SceneDocument document, float turn) {
        place(document, getTime(document), getNoon(document), turn);
    }

    private static Vector3f turnedBack(SceneDocument document) {
        DirectionalLight light = document.getSun();
        Vector3f sun = light == null ? of(document).getSunDirection(null) : light.getDirection().negate();
        return new Quaternion().fromAngleAxis(-getTurn(document) * FastMath.DEG_TO_RAD, Vector3f.UNIT_Y).mult(sun);
    }

    private static void place(SceneDocument document, float hours, float noon, float turn) {
        Vector3f direction = direction(hours, noon, turn);
        setPlace(document, Arrays.asList(direction, direction.negate(), noon, turn));
    }

    /** Returns everything that decides where the sun is. */
    static List<Object> getPlace(SceneDocument document) {
        DirectionalLight light = document.getSun();
        Spatial root = document.getRoot();
        return Arrays.asList(of(document).getSunDirection(null), light == null ? null : light.getDirection().clone(),
                root.getUserData(NOON), root.getUserData(TURN));
    }

    static void setPlace(SceneDocument document, List<Object> place) {
        DirectionalLight light = document.getSun();
        of(document).setSunDirection((Vector3f) place.get(0));
        if (light != null && place.get(1) != null) {
            light.setDirection(((Vector3f) place.get(1)).clone());
        }
        document.getRoot().setUserData(NOON, place.get(2));
        document.getRoot().setUserData(TURN, place.get(3));
    }

    // ----------------------------------------------------------------- haze

    /** Returns the haze as a multiple of a clear day. */
    static float getHaze(AtmosphereParameters air) {
        return air.getMieScattering(null).x / new AtmosphereParameters().getMieScattering(null).x;
    }

    static List<Vector3f> getDust(AtmosphereParameters air) {
        return List.of(air.getMieScattering(null), air.getMieAbsorption(null));
    }

    static void setDust(AtmosphereParameters air, List<Vector3f> dust) {
        air.setMieScattering(dust.get(0));
        air.setMieAbsorption(dust.get(1));
    }
}
