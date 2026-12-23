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

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import org.lwjgl.system.MemoryStack;

import static android.opengl.AndroidBuffers.address;
import static android.opengl.AndroidBuffers.bytes;
import static android.opengl.AndroidBuffers.elements;

/**
 * The part of Android's OpenGL ES 2.0 bindings that AndroidGL calls, on top of LWJGL.
 */
public class GLES20 {

    public static void glActiveTexture(int texture) {
        org.lwjgl.opengles.GLES20.glActiveTexture(texture);
    }

    public static void glAttachShader(int program, int shader) {
        org.lwjgl.opengles.GLES20.glAttachShader(program, shader);
    }

    public static void glBindBuffer(int target, int buffer) {
        org.lwjgl.opengles.GLES20.glBindBuffer(target, buffer);
    }

    public static void glBindFramebuffer(int target, int framebuffer) {
        org.lwjgl.opengles.GLES20.glBindFramebuffer(target, framebuffer);
    }

    public static void glBindRenderbuffer(int target, int renderbuffer) {
        org.lwjgl.opengles.GLES20.glBindRenderbuffer(target, renderbuffer);
    }

    public static void glBindTexture(int target, int texture) {
        org.lwjgl.opengles.GLES20.glBindTexture(target, texture);
    }

    public static void glBlendEquationSeparate(int modeRGB, int modeAlpha) {
        org.lwjgl.opengles.GLES20.glBlendEquationSeparate(modeRGB, modeAlpha);
    }

    public static void glBlendFunc(int sfactor, int dfactor) {
        org.lwjgl.opengles.GLES20.glBlendFunc(sfactor, dfactor);
    }

    public static void glBlendFuncSeparate(int sfactorRGB, int dfactorRGB, int sfactorAlpha,
            int dfactorAlpha) {
        org.lwjgl.opengles.GLES20.glBlendFuncSeparate(sfactorRGB, dfactorRGB, sfactorAlpha, dfactorAlpha);
    }

    public static void glBufferData(int target, int size, Buffer data, int usage) {
        org.lwjgl.opengles.GLES20.nglBufferData(target, size, bytes(data, size), usage);
    }

    public static void glBufferSubData(int target, int offset, int size, Buffer data) {
        org.lwjgl.opengles.GLES20.nglBufferSubData(target, offset, size, bytes(data, size));
    }

    public static int glCheckFramebufferStatus(int target) {
        return org.lwjgl.opengles.GLES20.glCheckFramebufferStatus(target);
    }

    public static void glClear(int mask) {
        org.lwjgl.opengles.GLES20.glClear(mask);
    }

    public static void glClearColor(float red, float green, float blue, float alpha) {
        org.lwjgl.opengles.GLES20.glClearColor(red, green, blue, alpha);
    }

    public static void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        org.lwjgl.opengles.GLES20.glColorMask(red, green, blue, alpha);
    }

    public static void glCompileShader(int shader) {
        org.lwjgl.opengles.GLES20.glCompileShader(shader);
    }

    public static void glCompressedTexImage2D(int target, int level, int internalformat, int width,
            int height, int border, int imageSize, Buffer data) {
        org.lwjgl.opengles.GLES20.nglCompressedTexImage2D(target, level, internalformat, width, height,
                border, imageSize, bytes(data, imageSize));
    }

    public static void glCompressedTexSubImage2D(int target, int level, int xoffset, int yoffset,
            int width, int height, int format, int imageSize, Buffer data) {
        org.lwjgl.opengles.GLES20.nglCompressedTexSubImage2D(target, level, xoffset, yoffset, width,
                height, format, imageSize, bytes(data, imageSize));
    }

    public static int glCreateProgram() {
        return org.lwjgl.opengles.GLES20.glCreateProgram();
    }

    public static int glCreateShader(int type) {
        return org.lwjgl.opengles.GLES20.glCreateShader(type);
    }

    public static void glCullFace(int mode) {
        org.lwjgl.opengles.GLES20.glCullFace(mode);
    }

    public static void glDeleteBuffers(int n, IntBuffer buffers) {
        org.lwjgl.opengles.GLES20.nglDeleteBuffers(n, elements(buffers, n));
    }

    public static void glDeleteFramebuffers(int n, IntBuffer framebuffers) {
        org.lwjgl.opengles.GLES20.nglDeleteFramebuffers(n, elements(framebuffers, n));
    }

    public static void glDeleteProgram(int program) {
        org.lwjgl.opengles.GLES20.glDeleteProgram(program);
    }

    public static void glDeleteRenderbuffers(int n, IntBuffer renderbuffers) {
        org.lwjgl.opengles.GLES20.nglDeleteRenderbuffers(n, elements(renderbuffers, n));
    }

    public static void glDeleteShader(int shader) {
        org.lwjgl.opengles.GLES20.glDeleteShader(shader);
    }

    public static void glDeleteTextures(int n, IntBuffer textures) {
        org.lwjgl.opengles.GLES20.nglDeleteTextures(n, elements(textures, n));
    }

    public static void glDepthFunc(int func) {
        org.lwjgl.opengles.GLES20.glDepthFunc(func);
    }

    public static void glDepthMask(boolean flag) {
        org.lwjgl.opengles.GLES20.glDepthMask(flag);
    }

    public static void glDepthRangef(float n, float f) {
        org.lwjgl.opengles.GLES20.glDepthRangef(n, f);
    }

    public static void glDetachShader(int program, int shader) {
        org.lwjgl.opengles.GLES20.glDetachShader(program, shader);
    }

    public static void glDisable(int cap) {
        org.lwjgl.opengles.GLES20.glDisable(cap);
    }

    public static void glDisableVertexAttribArray(int index) {
        org.lwjgl.opengles.GLES20.glDisableVertexAttribArray(index);
    }

    public static void glDrawArrays(int mode, int first, int count) {
        org.lwjgl.opengles.GLES20.glDrawArrays(mode, first, count);
    }

    public static void glEnable(int cap) {
        org.lwjgl.opengles.GLES20.glEnable(cap);
    }

    public static void glEnableVertexAttribArray(int index) {
        org.lwjgl.opengles.GLES20.glEnableVertexAttribArray(index);
    }

    public static void glFramebufferRenderbuffer(int target, int attachment, int renderbuffertarget,
            int renderbuffer) {
        org.lwjgl.opengles.GLES20.glFramebufferRenderbuffer(target, attachment, renderbuffertarget,
                renderbuffer);
    }

    public static void glFramebufferTexture2D(int target, int attachment, int textarget, int texture,
            int level) {
        org.lwjgl.opengles.GLES20.glFramebufferTexture2D(target, attachment, textarget, texture, level);
    }

    public static void glGenBuffers(int n, IntBuffer buffers) {
        org.lwjgl.opengles.GLES20.nglGenBuffers(n, elements(buffers, n));
    }

    public static void glGenerateMipmap(int target) {
        org.lwjgl.opengles.GLES20.glGenerateMipmap(target);
    }

    public static void glGenFramebuffers(int n, IntBuffer framebuffers) {
        org.lwjgl.opengles.GLES20.nglGenFramebuffers(n, elements(framebuffers, n));
    }

    public static void glGenRenderbuffers(int n, IntBuffer renderbuffers) {
        org.lwjgl.opengles.GLES20.nglGenRenderbuffers(n, elements(renderbuffers, n));
    }

    public static void glGenTextures(int n, IntBuffer textures) {
        org.lwjgl.opengles.GLES20.nglGenTextures(n, elements(textures, n));
    }

    public static int glGetAttribLocation(int program, String name) {
        return org.lwjgl.opengles.GLES20.glGetAttribLocation(program, name);
    }

    public static void glGetBooleanv(int pname, boolean[] params, int offset) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer values = stack.calloc(16);
            org.lwjgl.opengles.GLES20.glGetBooleanv(pname, values);
            for (int i = offset; i < params.length; i++) {
                params[i] = values.get(i - offset) != 0;
            }
        }
    }

    public static int glGetError() {
        return org.lwjgl.opengles.GLES20.glGetError();
    }

    public static void glGetFloatv(int pname, FloatBuffer data) {
        org.lwjgl.opengles.GLES20.nglGetFloatv(pname, address(data));
    }

    public static void glGetIntegerv(int pname, IntBuffer data) {
        org.lwjgl.opengles.GLES20.nglGetIntegerv(pname, address(data));
    }

    public static void glGetProgramiv(int program, int pname, IntBuffer params) {
        org.lwjgl.opengles.GLES20.nglGetProgramiv(program, pname, address(params));
    }

    public static String glGetProgramInfoLog(int program) {
        return org.lwjgl.opengles.GLES20.glGetProgramInfoLog(program);
    }

    public static void glGetShaderiv(int shader, int pname, IntBuffer params) {
        org.lwjgl.opengles.GLES20.nglGetShaderiv(shader, pname, address(params));
    }

    public static String glGetShaderInfoLog(int shader) {
        return org.lwjgl.opengles.GLES20.glGetShaderInfoLog(shader);
    }

    public static String glGetString(int name) {
        return org.lwjgl.opengles.GLES20.glGetString(name);
    }

    public static int glGetUniformLocation(int program, String name) {
        return org.lwjgl.opengles.GLES20.glGetUniformLocation(program, name);
    }

    public static boolean glIsEnabled(int cap) {
        return org.lwjgl.opengles.GLES20.glIsEnabled(cap);
    }

    public static void glLineWidth(float width) {
        org.lwjgl.opengles.GLES20.glLineWidth(width);
    }

    public static void glLinkProgram(int program) {
        org.lwjgl.opengles.GLES20.glLinkProgram(program);
    }

    public static void glPixelStorei(int pname, int param) {
        org.lwjgl.opengles.GLES20.glPixelStorei(pname, param);
    }

    public static void glPolygonOffset(float factor, float units) {
        org.lwjgl.opengles.GLES20.glPolygonOffset(factor, units);
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type,
            Buffer pixels) {
        org.lwjgl.opengles.GLES20.nglReadPixels(x, y, width, height, format, type, address(pixels));
    }

    public static void glRenderbufferStorage(int target, int internalformat, int width, int height) {
        org.lwjgl.opengles.GLES20.glRenderbufferStorage(target, internalformat, width, height);
    }

    public static void glScissor(int x, int y, int width, int height) {
        org.lwjgl.opengles.GLES20.glScissor(x, y, width, height);
    }

    public static void glShaderSource(int shader, String string) {
        org.lwjgl.opengles.GLES20.glShaderSource(shader, string);
    }

    public static void glStencilFuncSeparate(int face, int func, int ref, int mask) {
        org.lwjgl.opengles.GLES20.glStencilFuncSeparate(face, func, ref, mask);
    }

    public static void glStencilOpSeparate(int face, int sfail, int dpfail, int dppass) {
        org.lwjgl.opengles.GLES20.glStencilOpSeparate(face, sfail, dpfail, dppass);
    }

    public static void glTexImage2D(int target, int level, int internalformat, int width, int height,
            int border, int format, int type, Buffer pixels) {
        org.lwjgl.opengles.GLES20.nglTexImage2D(target, level, internalformat, width, height, border,
                format, type, address(pixels));
    }

    public static void glTexParameterf(int target, int pname, float param) {
        org.lwjgl.opengles.GLES20.glTexParameterf(target, pname, param);
    }

    public static void glTexParameteri(int target, int pname, int param) {
        org.lwjgl.opengles.GLES20.glTexParameteri(target, pname, param);
    }

    public static void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width,
            int height, int format, int type, Buffer pixels) {
        org.lwjgl.opengles.GLES20.nglTexSubImage2D(target, level, xoffset, yoffset, width, height, format,
                type, address(pixels));
    }

    public static void glUniform1f(int location, float v0) {
        org.lwjgl.opengles.GLES20.glUniform1f(location, v0);
    }

    public static void glUniform1fv(int location, int count, FloatBuffer value) {
        org.lwjgl.opengles.GLES20.nglUniform1fv(location, count, elements(value, count));
    }

    public static void glUniform1i(int location, int v0) {
        org.lwjgl.opengles.GLES20.glUniform1i(location, v0);
    }

    public static void glUniform1iv(int location, int count, IntBuffer value) {
        org.lwjgl.opengles.GLES20.nglUniform1iv(location, count, elements(value, count));
    }

    public static void glUniform2f(int location, float v0, float v1) {
        org.lwjgl.opengles.GLES20.glUniform2f(location, v0, v1);
    }

    public static void glUniform2fv(int location, int count, FloatBuffer value) {
        org.lwjgl.opengles.GLES20.nglUniform2fv(location, count, elements(value, count * 2));
    }

    public static void glUniform2iv(int location, int count, IntBuffer value) {
        org.lwjgl.opengles.GLES20.nglUniform2iv(location, count, elements(value, count * 2));
    }

    public static void glUniform3f(int location, float v0, float v1, float v2) {
        org.lwjgl.opengles.GLES20.glUniform3f(location, v0, v1, v2);
    }

    public static void glUniform3fv(int location, int count, FloatBuffer value) {
        org.lwjgl.opengles.GLES20.nglUniform3fv(location, count, elements(value, count * 3));
    }

    public static void glUniform3iv(int location, int count, IntBuffer value) {
        org.lwjgl.opengles.GLES20.nglUniform3iv(location, count, elements(value, count * 3));
    }

    public static void glUniform4f(int location, float v0, float v1, float v2, float v3) {
        org.lwjgl.opengles.GLES20.glUniform4f(location, v0, v1, v2, v3);
    }

    public static void glUniform4fv(int location, int count, FloatBuffer value) {
        org.lwjgl.opengles.GLES20.nglUniform4fv(location, count, elements(value, count * 4));
    }

    public static void glUniform4iv(int location, int count, IntBuffer value) {
        org.lwjgl.opengles.GLES20.nglUniform4iv(location, count, elements(value, count * 4));
    }

    public static void glUniformMatrix3fv(int location, int count, boolean transpose, FloatBuffer value) {
        org.lwjgl.opengles.GLES20.nglUniformMatrix3fv(location, count, transpose, elements(value, count * 9));
    }

    public static void glUniformMatrix4fv(int location, int count, boolean transpose, FloatBuffer value) {
        org.lwjgl.opengles.GLES20.nglUniformMatrix4fv(location, count, transpose, elements(value,
                count * 16));
    }

    public static void glUseProgram(int program) {
        org.lwjgl.opengles.GLES20.glUseProgram(program);
    }

    public static void glVertexAttribPointer(int index, int size, int type, boolean normalized,
            int stride, int pointer) {
        org.lwjgl.opengles.GLES20.nglVertexAttribPointer(index, size, type, normalized, stride, pointer);
    }

    public static void glViewport(int x, int y, int width, int height) {
        org.lwjgl.opengles.GLES20.glViewport(x, y, width, height);
    }
}
