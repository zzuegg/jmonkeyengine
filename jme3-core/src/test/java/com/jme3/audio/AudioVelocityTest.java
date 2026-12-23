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

import com.jme3.app.LegacyApplication;
import com.jme3.app.state.AppStateManager;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests the velocities that sources and the listener derive from their motion.
 */
public class AudioVelocityTest {

    private final Node root = new Node("root");
    private final AudioNode node = new AudioNode();

    @BeforeEach
    public void setUp() {
        AudioContext.setAudioRenderer(mock(AudioRenderer.class, Mockito.RETURNS_DEFAULTS));
        node.setVelocityFromTranslation(true);
        root.attachChild(node);
        node.setChannel(0);
        frame(0.1f);
    }

    @AfterEach
    public void tearDown() {
        AudioContext.setAudioRenderer(null);
    }

    @Test
    public void movingSourceHasAVelocity() {
        node.setLocalTranslation(1, 0, 0);
        frame(0.1f);

        assertEquals(10f, node.getVelocity().x, 1e-4f);
    }

    @Test
    public void sourceThatStopsMovingHasNoVelocity() {
        node.setLocalTranslation(1, 0, 0);
        frame(0.1f);
        // It could still move until the end of the next frame.
        frame(0.1f);
        frame(0.1f);

        assertEquals(new Vector3f(), node.getVelocity());
    }

    @Test
    public void motionWhileSilentDoesNotCount() {
        node.setChannel(-1);
        node.setLocalTranslation(500, 0, 0);
        frame(0.1f);

        node.setChannel(0);
        node.setLocalTranslation(501, 0, 0);
        frame(0.1f);

        assertEquals(10f, node.getVelocity().x, 1e-3f);
    }

    @Test
    public void motionInAFrameWithoutTimeIsNoVelocity() {
        node.setLocalTranslation(1, 0, 0);
        frame(0f);

        assertEquals(new Vector3f(), node.getVelocity());
    }

    @Test
    public void listenerMotionInAFrameWithoutTimeIsNoVelocity() {
        Listener listener = new Listener();
        Camera camera = new Camera(10, 10);
        LegacyApplication app = mock(LegacyApplication.class);
        when(app.getListener()).thenReturn(listener);
        when(app.getCamera()).thenReturn(camera);
        AudioListenerState state = new AudioListenerState();
        state.initialize(new AppStateManager(app), app);

        camera.setLocation(new Vector3f(1, 0, 0));
        state.update(0f);
        state.render(null);

        assertEquals(new Vector3f(), listener.getVelocity());
        assertEquals(new Vector3f(1, 0, 0), listener.getLocation());
    }

    private void frame(float tpf) {
        root.updateLogicalState(tpf);
        root.updateGeometricState();
    }
}
