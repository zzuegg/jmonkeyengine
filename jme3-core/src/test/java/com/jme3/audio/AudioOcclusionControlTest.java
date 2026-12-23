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
package com.jme3.audio;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Tests {@link AudioOcclusionControl}.
 */
public class AudioOcclusionControlTest {

    private final Listener listener = new Listener();
    private final Node walls = new Node("walls");
    private final AudioNode sound = new AudioNode();

    private void init() {
        addWall(0f);
        listener.setLocation(new Vector3f(-5f, 0f, 0f));
        sound.setLocalTranslation(5f, 0f, 0f);
        sound.addControl(new AudioOcclusionControl(listener, walls));
        sound.setStatus(AudioSource.Status.Playing);
        update(0.01f);
    }

    private void addWall(float x) {
        Geometry wall = new Geometry("wall", new Box(0.1f, 2f, 2f));
        wall.setLocalTranslation(x, 0f, 0f);
        walls.attachChild(wall);
        walls.updateGeometricState();
    }

    private void update(float tpf) {
        sound.updateLogicalState(tpf);
        sound.updateGeometricState();
    }

    @Test
    public void soundStartsBehindTheWall() {
        init();

        assertEquals(0.6f, sound.getOcclusion(), 1e-4f);
    }

    @Test
    public void everyWallBlocksSomeOfTheRest() {
        addWall(3f);
        addWall(8f); // behind the sound
        init();

        assertEquals(1f - 0.4f * 0.4f, sound.getOcclusion(), 1e-4f);
    }

    @Test
    public void occlusionFadesWhenTheListenerMoves() {
        init();

        listener.setLocation(new Vector3f(1f, 0f, 0f));
        update(0.1f);
        assertEquals(0.1f, sound.getOcclusion(), 0.01f);
        update(0.1f);
        assertEquals(0f, sound.getOcclusion(), 1e-4f);
    }

    @Test
    public void soundPassesWithoutObstacles() {
        init();
        sound.getControl(AudioOcclusionControl.class).setObstacles(null);
        update(1f);
        update(1f);

        assertEquals(0f, sound.getOcclusion(), 1e-4f);
    }

    @Test
    public void occlusionIsKnownBeforeASoundIsPlayed() {
        init();
        sound.setStatus(AudioSource.Status.Stopped);
        listener.setLocation(new Vector3f(1f, 0f, 0f));
        sound.setAudioData(new AudioBuffer(), new AudioKey("test"));
        sound.getAudioData().setupFormat(1, 16, 44100);
        AudioContext.setAudioRenderer(Mockito.mock(AudioRenderer.class));
        try {
            sound.playInstance();
            assertEquals(0f, sound.getOcclusion(), 1e-4f);

            listener.setLocation(new Vector3f(-5f, 0f, 0f));
            sound.playInstance();
            assertEquals(0.6f, sound.getOcclusion(), 1e-4f);
        } finally {
            AudioContext.setAudioRenderer(null);
        }
    }

    @Test
    public void soundPassesWhenTheControlIsDisabledOrRemoved() {
        init();
        AudioOcclusionControl control = sound.getControl(AudioOcclusionControl.class);
        control.setEnabled(false);
        assertEquals(0f, sound.getOcclusion());

        control.setEnabled(true);
        update(0.01f);
        assertEquals(0.6f, sound.getOcclusion(), 1e-4f);
        sound.removeControl(control);
        assertEquals(0f, sound.getOcclusion());
    }

    @Test
    public void soundsAreSavedWithTheirGroupAndPriority() {
        init();
        sound.setGroup(AudioGroup.get("Test effects"));
        sound.setPriority(3);

        AudioNode loaded = BinaryExporter.saveAndLoad(new DesktopAssetManager(), sound);

        assertSame(sound.getGroup(), loaded.getGroup());
        assertEquals(3, loaded.getPriority());
        assertEquals(0.6f, loaded.getControl(AudioOcclusionControl.class).getAbsorption());
        assertEquals("walls", loaded.getControl(AudioOcclusionControl.class).getObstacles().getName());
    }
}
