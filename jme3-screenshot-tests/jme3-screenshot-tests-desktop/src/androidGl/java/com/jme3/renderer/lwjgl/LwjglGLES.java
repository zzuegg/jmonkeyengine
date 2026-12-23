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
package com.jme3.renderer.lwjgl;

import com.jme3.renderer.android.AndroidGL;
import org.lwjgl.opengles.GLES20;
import org.lwjgl.opengles.GLES30;

/**
 * Takes the place of the OpenGL ES bindings of jme3-lwjgl3, so that tests on a
 * desktop computer run the code that calls OpenGL ES on Android.
 */
public class LwjglGLES extends AndroidGL {

    private static final int LARGEST_NAME = 20000;

    /**
     * Deletes all objects of the current context and some of its state, as when Android
     * destroys the context of an application in the background. Called through reflection
     * by ContextLoss.
     */
    public static void loseContext() {
        for (int name = 1; name <= LARGEST_NAME; name++) {
            GLES20.glDeleteTextures(name);
            GLES20.glDeleteBuffers(name);
            GLES20.glDeleteFramebuffers(name);
            GLES20.glDeleteRenderbuffers(name);
            GLES30.glDeleteVertexArrays(name);
            GLES30.glDeleteSamplers(name);
            GLES30.glDeleteQueries(name);
            if (GLES20.glIsProgram(name)) {
                GLES20.glDeleteProgram(name);
            } else if (GLES20.glIsShader(name)) {
                GLES20.glDeleteShader(name);
            }
        }
        GLES20.glUseProgram(0);
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 4);
        while (GLES20.glGetError() != GLES20.GL_NO_ERROR) {
            // the names that were not in use don't matter
        }
    }
}
