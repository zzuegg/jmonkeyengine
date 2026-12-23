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
package org.jmonkeyengine.screenshottests.testframework;

import com.jme3.app.Application;

/**
 * Lets tests lose the OpenGL context before a picture is taken, as it happens on Android
 * when the user switches to another application and back. Everything has to look the same.
 * Only with the system property jme.screenshot.loseContext, which the Gradle property
 * screenshot.loseContext of the task screenshotTestAndroidGl sets.
 */
public final class ContextLoss {

    private static final int FRAMES = Integer.getInteger("jme.screenshot.loseContext", 0);
    private static final boolean ENABLED = FRAMES > 0;

    private ContextLoss() {
    }

    /**
     * Loses the context in one of the frames, if the tests run in this mode. Call this before
     * each frame.
     *
     * @param app the application (not null)
     * @param frame the number of the next frame (0 or more)
     * @param last the number of the last frame
     */
    public static void update(Application app, int frame, int last) {
        if (!ENABLED || frame != Math.max(Math.min(last, 1), last + 1 - FRAMES)) {
            return;
        }
        try {
            Class.forName("com.jme3.renderer.lwjgl.LwjglGLES").getMethod("loseContext").invoke(null);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("These tests cannot lose the context", ex);
        }
        app.getRenderer().resetGLObjects(); // as OGLESContext does
    }
}
