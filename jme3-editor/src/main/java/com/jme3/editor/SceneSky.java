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
import com.jme3.atmosphere.AirShadowTechnique;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.atmosphere.AtmosphereParameters;
import com.jme3.atmosphere.CloudShadowTechnique;
import com.jme3.atmosphere.CloudsTechnique;
import com.jme3.atmosphere.NightSky;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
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
    /** The light that is the sun of the sky. Only the editor uses it, because copies of a scene have other lights. */
    private static final String SUN = "SkySun";
    /** The highest place of the sun, in degrees above the horizon. Only the editor uses it. */
    private static final String NOON = "SkyNoon";
    /** How far sunrise is turned away from the X axis, in degrees. Only the editor uses it. */
    private static final String TURN = "SkyTurn";
    /** Days since the moon stood in front of the sun. Only the editor uses it. */
    private static final String MOON_AGE = "SkyMoonAge";
    private static final float USUAL_NOON = 60;
    /** From one new moon to the next, in days. */
    static final float MONTH = 29.53f;
    private static final float FULL_MOON = MONTH / 2;
    /** Sunlight that suits the brightness of other lights. */
    private static final float USUAL_BRIGHTNESS = 4;
    private static final float DEGREES_PER_HOUR = 15;
    private static final int SUNRISE = 6;
    /** The sine of the lowest height to which the sun can be turned by hand. The moon does not shine yet. */
    private static final float DUSK = -0.13f;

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

    /** Returns the light that is the sun of the sky, or null. It can have been deleted. */
    static DirectionalLight sunOf(Spatial scene) {
        Object value = of(scene) == null ? null : scene.getUserData(SUN);
        return value instanceof DirectionalLight ? (DirectionalLight) value : null;
    }

    /** Tells whether the sky lights the scene with a sun. */
    static boolean hasSun(SceneDocument document) {
        DirectionalLight sun = sunOf(document.getRoot());
        return sun != null && document.getHandle(sun) != null;
    }

    /** Returns a light that can be the sun, or null. Those in linked models can't be changed. */
    static DirectionalLight findSun(SceneDocument document) {
        for (LightHandle handle : document.getHandles()) {
            Light light = handle.getLight();
            if (light instanceof DirectionalLight && light.isEnabled()
                    && isDirection(((DirectionalLight) light).getDirection())) {
                return (DirectionalLight) light;
            }
        }
        return null;
    }

    private static boolean isDirection(Vector3f direction) {
        return Vector3f.isValidVector(direction) && direction.lengthSquared() > 0;
    }

    /** Creates a sky that suits the brightness of other lights. */
    static Atmosphere create(SceneDocument document, Supplier<Atmosphere> maker) {
        FrameGraph graph = SceneDocument.lightingOf(document.getRoot());
        CloudsTechnique clouds = graph == null ? null : graph.getTechnique(CloudsTechnique.class);
        AerialPerspectiveTechnique air = graph == null ? null : graph.getTechnique(AerialPerspectiveTechnique.class);
        AirShadowTechnique beams = graph == null ? null : graph.getTechnique(AirShadowTechnique.class);
        // Techniques of a game have an atmosphere already, and there can only be one.
        Atmosphere present = clouds != null ? clouds.getAtmosphere() : air != null ? air.getAtmosphere()
                : beams != null ? beams.getAtmosphere() : null;
        if (present != null) {
            return present;
        }
        Atmosphere result = maker.get();
        result.setSunIlluminance(new ColorRGBA(USUAL_BRIGHTNESS, USUAL_BRIGHTNESS, USUAL_BRIGHTNESS, 1));
        return result;
    }

    /** Adds a sky, and a sun if there is none, in one step that can be undone. */
    static void add(SceneDocument document, Atmosphere atmosphere) {
        Spatial root = document.getRoot();
        DirectionalLight present = findSun(document);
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
            root.setUserData(SUN, sun);
        }, () -> {
            root.setUserData(ATMOSPHERE, null);
            root.setUserData(SUN, null);
            atmosphere.setSunDirection(before);
            sun.setColor(color);
            if (present == null) {
                root.removeLight(sun);
            }
        });
        document.update();
        update(document);
    }

    /** Makes another light the sun of the sky, in one step that can be undone. */
    static void useSun(SceneDocument document, DirectionalLight sun) {
        Spatial root = document.getRoot();
        Object old = root.getUserData(SUN);
        List<Object> before = getPlace(document);
        ColorRGBA color = sun.getColor().clone();
        document.getHistory().run("use sun", () -> root.setUserData(SUN, sun), () -> {
            root.setUserData(SUN, old);
            setPlace(document, before);
            sun.setColor(color);
        });
    }

    /** Removes the sky and the techniques that belong to it, in one step that can be undone. The sun stays. */
    static void remove(SceneDocument document) {
        Spatial root = document.getRoot();
        List<Object> data = Arrays.asList(of(document), root.getUserData(SUN), root.getUserData(NOON),
                root.getUserData(TURN), root.getUserData(MOON_AGE));
        FrameGraph graph = SceneDocument.lightingOf(root);
        TechniqueChoices before = graph == null ? null : new TechniqueChoices(graph);
        if (graph != null) {
            before.getWanted().stream().filter(SceneSky::isPartOf).forEach(graph::removeTechnique);
        }
        TechniqueChoices after = graph == null ? null : new TechniqueChoices(graph);
        document.getHistory().run("remove sky", () -> {
            setData(root, Arrays.asList(null, null, null, null, null));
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
        root.setUserData(SUN, data.get(1));
        root.setUserData(NOON, data.get(2));
        root.setUserData(TURN, data.get(3));
        root.setUserData(MOON_AGE, data.get(4));
    }

    /** Tells whether a technique draws a part of the sky. */
    static boolean isPartOf(RenderTechnique technique) {
        return technique instanceof CloudsTechnique || technique instanceof CloudShadowTechnique
                || technique instanceof AerialPerspectiveTechnique || technique instanceof AirShadowTechnique;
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
        DirectionalLight sun = sunOf(document.getShown());
        // While the scene is played, the moon and the stars belong to the game.
        NightSky night = atmosphere == null || document.getShown() != document.getRoot() ? null
                : atmosphere.getNightSky();
        follow(document, atmosphere, sun, night);
        if (night != null) {
            turnStars(document, night);
        }
    }

    private static void follow(SceneDocument document, Atmosphere atmosphere, DirectionalLight sun, NightSky night) {
        if (sun == null || !document.getLights().contains(sun) || !isDirection(sun.getDirection())) {
            return;
        }
        Vector3f direction = sun.getDirection().negate();
        boolean moon = isMoon(atmosphere, sun);
        if (!moon && direction.distanceSquared(atmosphere.getSunDirection(null)) > 1e-12f) {
            if (night != null && direction.y < DUSK) {
                // Turning it further would make it the light of the moon, which can't be turned back by hand.
                direction = atDusk(direction);
                sun.setDirection(direction.negate());
            }
            atmosphere.setSunDirection(direction);
            if (night != null) {
                night.setMoonDirection(moonDirection(document, getTime(document), getNoon(document), getTurn(document)));
            }
        }
        float ground = atmosphere.getGroundHeight();
        ColorRGBA color = moon ? atmosphere.getLightColor(ground, null) : atmosphere.getSunLightColor(ground, null);
        if (!color.equals(sun.getColor())) {
            sun.setColor(color);
        }
    }

    /** Tells whether the light of the sky shines from the moon now, and not from the sun. */
    private static boolean isMoon(Atmosphere atmosphere, DirectionalLight light) {
        return atmosphere.isMoonlit()
                && light.getDirection().negate().distance(atmosphere.getLightDirection(null)) < 1e-4f;
    }

    /** Tells whether a light of the scene is the moon now, so that only the sky can turn it. */
    static boolean isMoon(Spatial scene, Light light) {
        return light instanceof DirectionalLight && light == sunOf(scene)
                && isMoon(of(scene), (DirectionalLight) light);
    }

    private static Vector3f atDusk(Vector3f direction) {
        Vector3f side = new Vector3f(direction.x, 0, direction.z);
        if (side.lengthSquared() < 1e-8f) {
            side.set(1, 0, 0);
        }
        side.normalizeLocal().multLocal((float) Math.sqrt(1 - DUSK * DUSK));
        return side.setY(DUSK);
    }

    // ------------------------------------------------------- moon and stars

    /** The moon rises later every day. */
    private static Vector3f moonDirection(SceneDocument document, float hours, float noon, float turn) {
        return direction(hours - getMoonAge(document) * 24 / MONTH, noon, turn);
    }

    /** Adds or removes the moon and the stars, in one step that can be undone. */
    static void setNight(SceneDocument document, boolean wanted) {
        Atmosphere atmosphere = of(document);
        NightSky before = atmosphere.getNightSky();
        NightSky after = wanted ? new NightSky() : null;
        List<Object> place = getPlace(document);
        float hours = getTime(document);
        float noon = getNoon(document);
        document.getHistory().run(wanted ? "add moon and stars" : "remove moon and stars", () -> {
            atmosphere.setNightSky(after);
            // At night, the light goes from the sun to the moon or back.
            place(document, hours, noon, getTurn(document));
        }, () -> {
            atmosphere.setNightSky(before);
            setPlace(document, place);
        });
    }

    /** Returns the days since the last new moon. */
    static float getMoonAge(SceneDocument document) {
        Object saved = document.getRoot().getUserData(MOON_AGE);
        return saved instanceof Float ? (Float) saved : FULL_MOON;
    }

    static void setMoonAge(SceneDocument document, float days) {
        float hours = getTime(document);
        float noon = getNoon(document);
        document.getRoot().setUserData(MOON_AGE, days);
        place(document, hours, noon, getTurn(document));
    }

    /** The stars turn with the sun around the pole of the sky. */
    private static void turnStars(SceneDocument document, NightSky night) {
        float angle = (getTime(document) - SUNRISE) * DEGREES_PER_HOUR * FastMath.DEG_TO_RAD;
        Quaternion pole = new Quaternion().fromAngleAxis(-getNoon(document) * FastMath.DEG_TO_RAD, Vector3f.UNIT_X);
        Quaternion turn = new Quaternion().fromAngleAxis(getTurn(document) * FastMath.DEG_TO_RAD, Vector3f.UNIT_Y);
        Quaternion day = new Quaternion().fromAngleAxis(-angle, Vector3f.UNIT_Y);
        night.setStarRotation(turn.mult(pole).mult(day));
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
        DirectionalLight light = sunOf(document.getRoot());
        Atmosphere atmosphere = of(document);
        Vector3f sun = light == null || isMoon(atmosphere, light) ? atmosphere.getSunDirection(null)
                : light.getDirection().negate();
        return new Quaternion().fromAngleAxis(-getTurn(document) * FastMath.DEG_TO_RAD, Vector3f.UNIT_Y).mult(sun);
    }

    private static void place(SceneDocument document, float hours, float noon, float turn) {
        Vector3f direction = direction(hours, noon, turn);
        DirectionalLight sun = sunOf(document.getRoot());
        Atmosphere atmosphere = of(document);
        atmosphere.setSunDirection(direction);
        Vector3f moon = null;
        if (atmosphere.getNightSky() != null) {
            moon = moonDirection(document, hours, noon, turn);
            atmosphere.getNightSky().setMoonDirection(moon);
        }
        Vector3f light = atmosphere.getLightDirection(null).negateLocal();
        setPlace(document, Arrays.asList(direction, sun, sun == null ? null : light, noon, turn, moon,
                document.getRoot().getUserData(MOON_AGE)));
    }

    /** Returns everything that decides where the sun and the moon are. */
    static List<Object> getPlace(SceneDocument document) {
        Spatial root = document.getRoot();
        DirectionalLight sun = sunOf(root);
        NightSky night = of(document).getNightSky();
        return Arrays.asList(of(document).getSunDirection(null), sun, sun == null ? null : sun.getDirection().clone(),
                root.getUserData(NOON), root.getUserData(TURN), night == null ? null : night.getMoonDirection(null),
                root.getUserData(MOON_AGE));
    }

    static void setPlace(SceneDocument document, List<Object> place) {
        Spatial root = document.getRoot();
        of(document).setSunDirection((Vector3f) place.get(0));
        if (place.get(1) != null) {
            // Also if it is not in the scene now, because undo can bring it back.
            ((DirectionalLight) place.get(1)).setDirection(((Vector3f) place.get(2)).clone());
        }
        root.setUserData(NOON, place.get(3));
        root.setUserData(TURN, place.get(4));
        NightSky night = of(document).getNightSky();
        if (night != null && place.get(5) != null) {
            night.setMoonDirection((Vector3f) place.get(5));
        }
        root.setUserData(MOON_AGE, place.get(6));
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
