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
package android.opengl;

import java.nio.FloatBuffer;

import static android.opengl.AndroidBuffers.address;

/**
 * The part of Android's OpenGL ES 3.1 bindings that AndroidGL calls, on top of LWJGL.
 */
public class GLES31 extends GLES30 {

    public static void glDispatchCompute(int num_groups_x, int num_groups_y, int num_groups_z) {
        org.lwjgl.opengles.GLES31.glDispatchCompute(num_groups_x, num_groups_y, num_groups_z);
    }

    public static void glDispatchComputeIndirect(long indirect) {
        org.lwjgl.opengles.GLES31.glDispatchComputeIndirect(indirect);
    }

    public static void glDrawArraysIndirect(int mode, long indirect) {
        org.lwjgl.opengles.GLES31.nglDrawArraysIndirect(mode, indirect);
    }

    public static void glDrawElementsIndirect(int mode, int type, long indirect) {
        org.lwjgl.opengles.GLES31.nglDrawElementsIndirect(mode, type, indirect);
    }

    public static int glGetProgramResourceIndex(int program, int programInterface, String name) {
        return org.lwjgl.opengles.GLES31.glGetProgramResourceIndex(program, programInterface, name);
    }

    public static void glGetProgramResourceiv(int program, int programInterface, int index, int propCount,
            int[] props, int propsOffset, int bufSize, int[] length, int lengthOffset, int[] params,
            int paramsOffset) {
        if (propsOffset != 0 || lengthOffset != 0 || paramsOffset != 0 || propCount != props.length
                || bufSize != params.length) {
            throw new UnsupportedOperationException("Not needed so far");
        }
        org.lwjgl.opengles.GLES31.glGetProgramResourceiv(program, programInterface, index, props, length,
                params);
    }

    public static void glBindImageTexture(int unit, int texture, int level, boolean layered, int layer,
            int access, int format) {
        org.lwjgl.opengles.GLES31.glBindImageTexture(unit, texture, level, layered, layer, access, format);
    }

    public static void glMemoryBarrier(int barriers) {
        org.lwjgl.opengles.GLES31.glMemoryBarrier(barriers);
    }

    public static void glTexStorage2DMultisample(int target, int samples, int internalformat, int width,
            int height, boolean fixedsamplelocations) {
        org.lwjgl.opengles.GLES31.glTexStorage2DMultisample(target, samples, internalformat, width, height,
                fixedsamplelocations);
    }

    public static void glGetMultisamplefv(int pname, int index, FloatBuffer val) {
        org.lwjgl.opengles.GLES31.nglGetMultisamplefv(pname, index, address(val));
    }
}
