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
package com.jme3.anim;

import com.jme3.anim.interpolator.KeyframeInterpolation;
import com.jme3.anim.property.LightProperty;
import com.jme3.anim.property.MaterialProperty;
import com.jme3.anim.property.TextureTransformProperty;
import com.jme3.anim.property.VisibilityProperty;
import com.jme3.anim.tween.action.BlendAction;
import com.jme3.anim.tween.action.ClipAction;
import com.jme3.anim.tween.action.LinearBlendSpace;
import com.jme3.asset.AssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.LightControl;
import com.jme3.scene.shape.Box;
import com.jme3.system.JmeSystem;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests animations of material parameters, visibility and lights.
 */
public class PropertyTrackTest {

    private static final float[] TIMES = {0f, 1f, 2f};

    private final AssetManager assetManager = JmeSystem.newAssetManager(
            PropertyTrackTest.class.getResource("/com/jme3/asset/Desktop.cfg"));

    @Test
    public void interpolatesLikeOtherTracks() {
        PropertyTrack track = new PropertyTrack(new LightProperty(new PointLight(), LightProperty.Type.Range),
                TIMES, new float[] {1f, 3f, 2f});
        assertEquals(1f, sample(track, -1));
        assertEquals(2f, sample(track, 0.5));
        assertEquals(2f, sample(track, 5));

        track.setInterpolation(KeyframeInterpolation.Step);
        assertEquals(1f, sample(track, 0.5));
        assertEquals(3f, sample(track, 1));

        track.setSpline(new float[] {0f, 0f, 0f}, new float[] {4f, 0f, 0f});
        assertEquals(2.5f, sample(track, 0.5), 1e-5f);
        track.setKeyframes(TIMES, new float[] {5f, 5f, 5f});
        assertEquals(KeyframeInterpolation.Linear, track.getInterpolation());

        // The first keyframe can be later than the start of the clip.
        track.setKeyframes(new float[] {1f, 2f}, new float[] {4f, 6f});
        assertEquals(4f, sample(track, 0));
        assertThrows(IllegalArgumentException.class, () -> track.setKeyframes(TIMES, new float[] {1f}));
    }

    private static float sample(PropertyTrack track, double time) {
        float[] store = new float[1];
        track.getDataAtTime(time, store);
        return store[0];
    }

    @Test
    public void keepsAlphaOfColor() {
        Material material = createMaterial(new ColorRGBA(1f, 1f, 1f, 0.25f));
        MaterialProperty property = new MaterialProperty("Color", 3, material);
        property.setValue(new float[] {0.5f, 0f, 1f});
        assertEquals(new ColorRGBA(0.5f, 0f, 1f, 0.25f), material.getParamValue("Color"));
        assertThrows(IllegalArgumentException.class, () -> new MaterialProperty("Color", 1, material));
        assertThrows(IllegalArgumentException.class, () -> new MaterialProperty("Unknown", 1, material));
    }

    /**
     * The value is read from the matrix, so that animations can be blended.
     */
    @Test
    public void animatesTextureTransforms() {
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        TextureTransformProperty property = new TextureTransformProperty("BaseColorMapTransform", material);
        float[] store = new float[5];
        property.getValue(store);
        assertArrayEquals(new float[] {0f, 0f, 0f, 1f, 1f}, store);
        for (float[] value : new float[][] {{1f, 2f, 0.5f, 2f, 3f}, {0f, 0f, -2f, 1f, -1f}, {0f, 0f, 1f, 0f, 2f}}) {
            property.setValue(value);
            property.getValue(store);
            assertArrayEquals(value, store, 1e-5f);
        }
        property.setValue(new float[] {1f, 2f, FastMath.HALF_PI, 2f, 3f});
        Vector3f moved = material.<Matrix3f>getParamValue("BaseColorMapTransform").mult(new Vector3f(1f, 0f, 1f));
        assertTrue(moved.isSimilar(new Vector3f(1f, 0f, 1f), 1e-5f));
        float[] blended = {0f, 0f, -3f, 1f, 1f};
        property.blendValues(blended, new float[] {0f, 0f, 3.5f, 1f, 1f}, 0.5f);
        assertEquals(0.25f + FastMath.PI, blended[2], 1e-5f);
        TextureTransformProperty saved = BinaryExporter.saveAndLoad(assetManager, property);
        saved.getValue(store);
        assertArrayEquals(new float[] {1f, 2f, FastMath.HALF_PI, 2f, 3f}, store, 1e-5f);
        assertTrue(property.isSameProperty(property.split()[0]));
        assertThrows(IllegalArgumentException.class, () -> new TextureTransformProperty("BaseColor", material));
    }

    /**
     * Colors and numbers are blended linearly, while visibility switches.
     */
    @Test
    public void blendsWithWeight() {
        Geometry model = createModel();
        PropertyTrack black = createColorTrack(model, ColorRGBA.Black);
        PropertyTrack white = createColorTrack(model, ColorRGBA.White);
        PropertyTrack hidden = new PropertyTrack(new VisibilityProperty(model), new float[] {0f}, new float[] {0f});
        PropertyTrack visible = new PropertyTrack(new VisibilityProperty(model), new float[] {0f}, new float[] {1f});
        LinearBlendSpace space = new LinearBlendSpace(0f, 1f);
        BlendAction action = new BlendAction(space, new ClipAction(createClip(black, visible)),
                new ClipAction(createClip(white, hidden)));

        space.setValue(0.25f);
        action.interpolate(0.5);
        assertEquals(new ColorRGBA(0.25f, 0.25f, 0.25f, 1f), getColor(model));
        assertEquals(Spatial.CullHint.Inherit, model.getLocalCullHint());

        space.setValue(0.75f);
        action.interpolate(0.5);
        assertEquals(new ColorRGBA(0.75f, 0.75f, 0.75f, 1f), getColor(model));
        assertEquals(Spatial.CullHint.Always, model.getLocalCullHint());
    }

    /**
     * Masks are about joints and spatials, so they don't stop these tracks. They also never run in parallel,
     * because models can share materials.
     */
    @Test
    public void playsInMaskedLayer() {
        Geometry model = createModel();
        AnimComposer composer = createComposer(model);
        composer.makeLayer("masked", target -> false);
        composer.setCurrentAction("fade", "masked");
        assertFalse(composer.action("fade").canInterpolateInParallel(model));
        model.updateLogicalState(1f);
        model.updateLogicalState(0f);
        assertEquals(ColorRGBA.Black, getColor(model));
    }

    /**
     * A clone animates its own material, unless it shares the material with the original.
     */
    @Test
    public void clonesTargets() {
        Geometry model = createModel();
        createComposer(model);

        play(model.clone(true), ColorRGBA.Black);
        assertEquals(ColorRGBA.White, getColor(model));
        play((Geometry) BinaryExporter.saveAndLoad(assetManager, model), ColorRGBA.Black);
        assertEquals(ColorRGBA.White, getColor(model));
        play(model.clone(false), ColorRGBA.Black);
        assertEquals(ColorRGBA.Black, getColor(model));
    }

    private static void play(Geometry model, ColorRGBA expected) {
        model.getControl(AnimComposer.class).setCurrentAction("fade");
        model.updateLogicalState(1f);
        model.updateLogicalState(0f);
        assertEquals(expected, getColor(model));
    }

    /**
     * Lights don't depend on the cull hint, so they are switched separately.
     */
    @Test
    public void hidesLights() {
        PointLight light = new PointLight();
        Node lamp = new Node();
        lamp.addControl(new LightControl(light));
        Node room = new Node();
        room.attachChild(lamp);

        VisibilityProperty.setVisible(room, false);
        assertFalse(light.isEnabled());
        VisibilityProperty.setVisible(lamp, false);
        VisibilityProperty.setVisible(room, true);
        assertFalse(light.isEnabled());
        VisibilityProperty.setVisible(lamp, true);
        assertTrue(light.isEnabled());
    }

    @Test
    public void animatesCopiesOfLights() {
        SpotLight light = new SpotLight();
        Node lamp = new Node();
        lamp.addLight(light);
        AnimComposer composer = new AnimComposer();
        composer.addAnimClip(createClip(
                new PropertyTrack(new LightProperty(light, LightProperty.Type.Color), new float[] {0f},
                        new float[] {1f, 2f, 3f}),
                new PropertyTrack(new LightProperty(light, LightProperty.Type.Range), new float[] {0f},
                        new float[] {7f}),
                new PropertyTrack(new LightProperty(light, LightProperty.Type.OuterAngle), new float[] {0f},
                        new float[] {0.5f})));
        lamp.addControl(composer);
        light.setSpotRange(1f);

        for (Spatial copy : new Spatial[] {lamp.clone(), BinaryExporter.saveAndLoad(assetManager, lamp)}) {
            copy.getControl(AnimComposer.class).setCurrentAction("fade");
            copy.updateLogicalState(0f);
            SpotLight copiedLight = (SpotLight) copy.getLocalLightList().get(0);
            float[] color = new float[3];
            new LightProperty(copiedLight, LightProperty.Type.Color).getValue(color);
            assertArrayEquals(new float[] {1f, 2f, 3f}, color);
            assertEquals(7f, copiedLight.getSpotRange());
            assertEquals(0.5f, copiedLight.getSpotOuterAngle());
        }
        assertEquals(1f, light.getSpotRange());
        assertThrows(IllegalArgumentException.class,
                () -> new LightProperty(new PointLight(), LightProperty.Type.OuterAngle));
    }

    private Material createMaterial(ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", color.clone());
        return material;
    }

    private Geometry createModel() {
        Geometry model = new Geometry("model", new Box(1f, 1f, 1f));
        model.setMaterial(createMaterial(ColorRGBA.White));
        return model;
    }

    private static ColorRGBA getColor(Geometry model) {
        return model.getMaterial().getParamValue("Color");
    }

    private static PropertyTrack createColorTrack(Geometry model, ColorRGBA color) {
        return new PropertyTrack(new MaterialProperty("Color", 4, model.getMaterial()), new float[] {0f, 1f},
                new float[] {color.r, color.g, color.b, color.a, color.r, color.g, color.b, color.a});
    }

    private static AnimClip createClip(PropertyTrack... tracks) {
        AnimClip clip = new AnimClip("fade");
        clip.setTracks(tracks);
        return clip;
    }

    private static AnimComposer createComposer(Geometry model) {
        AnimComposer composer = new AnimComposer();
        composer.addAnimClip(createClip(createColorTrack(model, ColorRGBA.Black)));
        model.addControl(composer);
        return composer;
    }
}
