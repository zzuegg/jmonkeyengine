/*
 * Copyright (c) 2009-2024 jMonkeyEngine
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

import com.jme3.anim.tween.Tweens;
import com.jme3.anim.tween.action.Action;
import com.jme3.math.Vector3f;
import com.jme3.util.clone.Cloner;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * @author Remy Van Doosselaer
 */
public class AnimComposerTest {

    private int ticks;

    @Test
    public void testGetAnimClips() {
        AnimComposer composer = new AnimComposer();

        assertNotNull(composer.getAnimClips());
        assertEquals(0, composer.getAnimClips().size());
    }

    @Test
    public void testGetAnimClipsNames() {
        AnimComposer composer = new AnimComposer();

        assertNotNull(composer.getAnimClipsNames());
        assertEquals(0, composer.getAnimClipsNames().size());
    }

    @Test
    public void testMakeLayer() {
        AnimComposer composer = new AnimComposer();

        final String layerName = "TestLayer";

        composer.makeLayer(layerName, null);

        final Set<String> layers = new TreeSet<>();
        layers.add("Default");
        layers.add(layerName);

        assertNotNull(composer.getLayer(layerName));
        assertEquals(layers, composer.getLayerNames());
    }

    @Test
    public void testMakeAction() {
        AnimComposer composer = new AnimComposer();

        final String animName = "TestClip";

        final AnimClip anim = new AnimClip(animName);
        composer.addAnimClip(anim);

        final Action action = composer.makeAction(animName);

        assertNotNull(action);
    }

    @Test
    public void testGetAnimClipsIsNotModifiable() {
        AnimComposer composer = new AnimComposer();

        assertThrows(UnsupportedOperationException.class,
                () -> composer.getAnimClips().add(new AnimClip("test")));
    }

    @Test
    public void testGetAnimClipsNamesIsNotModifiable() {
        AnimComposer composer = new AnimComposer();

        assertThrows(UnsupportedOperationException.class,
                () -> composer.getAnimClipsNames().add("test"));
    }

    @Test
    public void testHasDefaultLayer() {
        AnimComposer composer = new AnimComposer();

        AnimLayer defaultLayer = composer.getLayer("Default");
        assertNotNull(defaultLayer);
    }

    @Test
    /**
     * https://github.com/jMonkeyEngine/jmonkeyengine/issues/2341
     *
     */
    public void testMissingDefaultLayerIssue2341() {
        AnimComposer composer = new AnimComposer();
        composer.removeLayer(AnimComposer.DEFAULT_LAYER);

        AnimComposer clone = (AnimComposer) composer.jmeClone();
        clone.cloneFields(new Cloner(), composer);
        assertNotNull(clone.getLayer(AnimComposer.DEFAULT_LAYER));
    }

    /**
     * The time that passes the end of a looping action must carry over into the
     * next cycle, otherwise the loop gets longer when the frame rate drops.
     */
    @Test
    public void testLoopKeepsOvershoot() {
        Joint joint = new Joint("joint");
        TransformTrack track = new TransformTrack(joint, new float[]{0f, 1f},
                new Vector3f[]{new Vector3f(0f, 0f, 0f), new Vector3f(1f, 0f, 0f)}, null, null);
        AnimClip clip = new AnimClip("clip");
        clip.setTracks(new AnimTrack[]{track});

        AnimComposer composer = new AnimComposer();
        composer.addAnimClip(clip);
        composer.setCurrentAction("clip");

        for (int i = 0; i < 10; ++i) {
            composer.controlUpdate(0.375f);
        }

        assertEquals(0.75, composer.getTime(), 1e-6);
    }

    /**
     * A looping sequence must run its callbacks in each cycle, even when a
     * cycle is hardly longer than a frame.
     */
    @Test
    public void testShortLoopRunsCallbacks() {
        AnimComposer composer = new AnimComposer();
        composer.actionSequence("tick", Tweens.delay(0.02), Tweens.callMethod(this, "tick"));
        composer.setCurrentAction("tick");

        for (int i = 0; i < 10; ++i) {
            composer.controlUpdate(0.0167f);
        }

        assertEquals(5, ticks);
    }

    public void tick() {
        ++ticks;
    }

    /**
     * An action that is started by a callback at the end of a non-looping
     * action must not be removed along with the action that ended.
     */
    @Test
    public void testActionStartedByCallback() {
        AnimComposer composer = new AnimComposer();
        composer.actionSequence("second", Tweens.delay(1));
        composer.actionSequence("first", Tweens.delay(0.5), Tweens.callMethod(this, "startSecond", composer));
        composer.setCurrentAction("first", AnimComposer.DEFAULT_LAYER, false);

        composer.controlUpdate(0.4f);
        composer.controlUpdate(0.4f);

        assertEquals(composer.getAction("second"), composer.getCurrentAction());
    }

    /**
     * The callback may also start the action that just ended.
     */
    @Test
    public void testActionRestartedByCallback() {
        AnimComposer composer = new AnimComposer();
        composer.actionSequence("again", Tweens.delay(0.5), Tweens.callMethod(this, "startAgain", composer));
        composer.setCurrentAction("again", AnimComposer.DEFAULT_LAYER, false);

        composer.controlUpdate(0.4f);
        composer.controlUpdate(0.4f);

        assertEquals(composer.getAction("again"), composer.getCurrentAction());
        assertEquals(0.0, composer.getTime());
    }

    public void startAgain(AnimComposer composer) {
        composer.setCurrentAction("again", AnimComposer.DEFAULT_LAYER, false);
    }

    public void startSecond(AnimComposer composer) {
        composer.setCurrentAction("second", AnimComposer.DEFAULT_LAYER, false);
    }
}
