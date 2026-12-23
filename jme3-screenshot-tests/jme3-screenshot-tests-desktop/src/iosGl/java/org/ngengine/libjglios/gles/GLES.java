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
package org.ngengine.libjglios.gles;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * The part of the OpenGL ES bindings for iOS that IosGL calls, on top of LWJGL.
 */
public final class GLES {

    private GLES() {
    }

    private static long address(Buffer buffer, long byteOffset) {
        if (buffer == null) {
            return MemoryUtil.NULL;
        }
        if (!buffer.isDirect()) {
            throw new IllegalArgumentException("The buffer must be direct");
        }
        return MemoryUtil.memAddress0(buffer) + byteOffset;
    }

    private static byte[] bytes(String text) {
        return text == null ? null : (text + "\0").getBytes(StandardCharsets.UTF_8);
    }

    private static String string(byte[] text) {
        int length = 0;
        while (text[length] != 0) {
            length++;
        }
        return new String(text, 0, length, StandardCharsets.US_ASCII);
    }

    public static void glActiveTexture(int texture) {
        org.lwjgl.opengles.GLES20.glActiveTexture(texture);
    }

    public static void glAttachShader(int program, int shader) {
        org.lwjgl.opengles.GLES20.glAttachShader(program, shader);
    }

    public static void glBeginQuery(int target, int id) {
        org.lwjgl.opengles.GLES30.glBeginQuery(target, id);
    }

    public static void glBindBuffer(int target, int buffer) {
        org.lwjgl.opengles.GLES20.glBindBuffer(target, buffer);
    }

    public static void glBindBufferBase(int target, int index, int buffer) {
        org.lwjgl.opengles.GLES30.glBindBufferBase(target, index, buffer);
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

    public static void glBindVertexArray(int array) {
        org.lwjgl.opengles.GLES30.glBindVertexArray(array);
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

    public static void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0,
            int dstY0, int dstX1, int dstY1, int mask, int filter) {
        org.lwjgl.opengles.GLES30.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1,
                mask, filter);
    }

    public static void glBufferData(int target, long size, long data, int usage) {
        org.lwjgl.opengles.GLES20.nglBufferData(target, size, data, usage);
    }

    public static void glBufferData(int target, long size, Buffer data, long byteOffset, int usage) {
        org.lwjgl.opengles.GLES20.nglBufferData(target, size, address(data, byteOffset), usage);
    }

    public static void glBufferSubData(int target, long offset, long size, long data) {
        org.lwjgl.opengles.GLES20.nglBufferSubData(target, offset, size, data);
    }

    public static void glBufferSubData(int target, long offset, long size, Buffer data, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglBufferSubData(target, offset, size, address(data, byteOffset));
    }

    public static void glGetBufferSubData(int target, long offset, long size, Buffer data, long byteOffset) {
        long source = org.lwjgl.opengles.GLES30.nglMapBufferRange(target, offset, size,
                org.lwjgl.opengles.GLES30.GL_MAP_READ_BIT);
        MemoryUtil.memCopy(source, address(data, byteOffset), size);
        org.lwjgl.opengles.GLES30.glUnmapBuffer(target);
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

    public static int glClientWaitSync(long sync, int flags, long timeout) {
        return org.lwjgl.opengles.GLES30.glClientWaitSync(sync, flags, timeout);
    }

    public static void glColorMask(byte red, byte green, byte blue, byte alpha) {
        org.lwjgl.opengles.GLES20.glColorMask(red != 0, green != 0, blue != 0, alpha != 0);
    }

    public static void glCompileShader(int shader) {
        org.lwjgl.opengles.GLES20.glCompileShader(shader);
    }

    public static void glCompressedTexImage2D(int target, int level, int internalformat, int width,
            int height, int border, int imageSize, long data) {
        org.lwjgl.opengles.GLES20.nglCompressedTexImage2D(target, level, internalformat, width, height,
                border, imageSize, data);
    }

    public static void glCompressedTexImage2D(int target, int level, int internalformat, int width,
            int height, int border, int imageSize, Buffer data, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglCompressedTexImage2D(target, level, internalformat, width, height,
                border, imageSize, address(data, byteOffset));
    }

    public static void glCompressedTexImage3D(int target, int level, int internalformat, int width,
            int height, int depth, int border, int imageSize, long data) {
        org.lwjgl.opengles.GLES30.nglCompressedTexImage3D(target, level, internalformat, width, height,
                depth, border, imageSize, data);
    }

    public static void glCompressedTexImage3D(int target, int level, int internalformat, int width,
            int height, int depth, int border, int imageSize, Buffer data, long byteOffset) {
        org.lwjgl.opengles.GLES30.nglCompressedTexImage3D(target, level, internalformat, width, height,
                depth, border, imageSize, address(data, byteOffset));
    }

    public static void glCompressedTexSubImage2D(int target, int level, int xoffset, int yoffset,
            int width, int height, int format, int imageSize, long data) {
        org.lwjgl.opengles.GLES20.nglCompressedTexSubImage2D(target, level, xoffset, yoffset, width,
                height, format, imageSize, data);
    }

    public static void glCompressedTexSubImage2D(int target, int level, int xoffset, int yoffset,
            int width, int height, int format, int imageSize, Buffer data, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglCompressedTexSubImage2D(target, level, xoffset, yoffset, width,
                height, format, imageSize, address(data, byteOffset));
    }

    public static void glCompressedTexSubImage3D(int target, int level, int xoffset, int yoffset,
            int zoffset, int width, int height, int depth, int format, int imageSize, long data) {
        org.lwjgl.opengles.GLES30.nglCompressedTexSubImage3D(target, level, xoffset, yoffset, zoffset,
                width, height, depth, format, imageSize, data);
    }

    public static void glCompressedTexSubImage3D(int target, int level, int xoffset, int yoffset,
            int zoffset, int width, int height, int depth, int format, int imageSize, Buffer data, long byteOffset) {
        org.lwjgl.opengles.GLES30.nglCompressedTexSubImage3D(target, level, xoffset, yoffset, zoffset,
                width, height, depth, format, imageSize, address(data, byteOffset));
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

    public static void glDeleteBuffers(int count, int[] names) {
        org.lwjgl.opengles.GLES20.glDeleteBuffers(Arrays.copyOf(names, count));
    }

    public static void glDeleteBuffers(int count, IntBuffer names, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglDeleteBuffers(count, address(names, byteOffset));
    }

    public static void glDeleteFramebuffers(int count, int[] names) {
        org.lwjgl.opengles.GLES20.glDeleteFramebuffers(Arrays.copyOf(names, count));
    }

    public static void glDeleteFramebuffers(int count, IntBuffer names, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglDeleteFramebuffers(count, address(names, byteOffset));
    }

    public static void glDeleteProgram(int program) {
        org.lwjgl.opengles.GLES20.glDeleteProgram(program);
    }

    public static void glDeleteRenderbuffers(int count, int[] names) {
        org.lwjgl.opengles.GLES20.glDeleteRenderbuffers(Arrays.copyOf(names, count));
    }

    public static void glDeleteRenderbuffers(int count, IntBuffer names, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglDeleteRenderbuffers(count, address(names, byteOffset));
    }

    public static void glDeleteShader(int shader) {
        org.lwjgl.opengles.GLES20.glDeleteShader(shader);
    }

    public static void glDeleteSync(long sync) {
        org.lwjgl.opengles.GLES30.glDeleteSync(sync);
    }

    public static void glDeleteTextures(int count, int[] names) {
        org.lwjgl.opengles.GLES20.glDeleteTextures(Arrays.copyOf(names, count));
    }

    public static void glDeleteTextures(int count, IntBuffer names, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglDeleteTextures(count, address(names, byteOffset));
    }

    public static void glDeleteVertexArrays(int count, int[] names) {
        org.lwjgl.opengles.GLES30.glDeleteVertexArrays(Arrays.copyOf(names, count));
    }

    public static void glDepthFunc(int func) {
        org.lwjgl.opengles.GLES20.glDepthFunc(func);
    }

    public static void glDepthMask(byte flag) {
        org.lwjgl.opengles.GLES20.glDepthMask(flag != 0);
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

    public static void glDrawArraysInstanced(int mode, int first, int count, int instancecount) {
        org.lwjgl.opengles.GLES30.glDrawArraysInstanced(mode, first, count, instancecount);
    }

    public static void glDrawBuffers(int count, int[] buffers) {
        org.lwjgl.opengles.GLES30.glDrawBuffers(Arrays.copyOf(buffers, count));
    }

    public static void glDrawElementsInstanced(int mode, int count, int type, long indices,
            int instancecount) {
        org.lwjgl.opengles.GLES30.nglDrawElementsInstanced(mode, count, type, indices, instancecount);
    }

    public static void glDrawRangeElements(int mode, int start, int end, int count, int type, long indices) {
        org.lwjgl.opengles.GLES30.nglDrawRangeElements(mode, start, end, count, type, indices);
    }

    public static void glEnable(int cap) {
        org.lwjgl.opengles.GLES20.glEnable(cap);
    }

    public static void glEnableVertexAttribArray(int index) {
        org.lwjgl.opengles.GLES20.glEnableVertexAttribArray(index);
    }

    public static void glEndQuery(int target) {
        org.lwjgl.opengles.GLES30.glEndQuery(target);
    }

    public static long glFenceSync(int condition, int flags) {
        return org.lwjgl.opengles.GLES30.glFenceSync(condition, flags);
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

    public static void glFramebufferTextureLayer(int target, int attachment, int texture, int level,
            int layer) {
        org.lwjgl.opengles.GLES30.glFramebufferTextureLayer(target, attachment, texture, level, layer);
    }

    public static void glGenBuffers(int count, int[] names) {
        int[] result = new int[count];
        org.lwjgl.opengles.GLES20.glGenBuffers(result);
        System.arraycopy(result, 0, names, 0, count);
    }

    public static void glGenBuffers(int count, IntBuffer names, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglGenBuffers(count, address(names, byteOffset));
    }

    public static void glGenFramebuffers(int count, int[] names) {
        int[] result = new int[count];
        org.lwjgl.opengles.GLES20.glGenFramebuffers(result);
        System.arraycopy(result, 0, names, 0, count);
    }

    public static void glGenFramebuffers(int count, IntBuffer names, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglGenFramebuffers(count, address(names, byteOffset));
    }

    public static void glGenQueries(int count, int[] names) {
        int[] result = new int[count];
        org.lwjgl.opengles.GLES30.glGenQueries(result);
        System.arraycopy(result, 0, names, 0, count);
    }

    public static void glGenQueries(int count, IntBuffer names, long byteOffset) {
        org.lwjgl.opengles.GLES30.nglGenQueries(count, address(names, byteOffset));
    }

    public static void glGenRenderbuffers(int count, int[] names) {
        int[] result = new int[count];
        org.lwjgl.opengles.GLES20.glGenRenderbuffers(result);
        System.arraycopy(result, 0, names, 0, count);
    }

    public static void glGenRenderbuffers(int count, IntBuffer names, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglGenRenderbuffers(count, address(names, byteOffset));
    }

    public static void glGenTextures(int count, int[] names) {
        int[] result = new int[count];
        org.lwjgl.opengles.GLES20.glGenTextures(result);
        System.arraycopy(result, 0, names, 0, count);
    }

    public static void glGenTextures(int count, IntBuffer names, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglGenTextures(count, address(names, byteOffset));
    }

    public static void glGenVertexArrays(int count, int[] names) {
        int[] result = new int[count];
        org.lwjgl.opengles.GLES30.glGenVertexArrays(result);
        System.arraycopy(result, 0, names, 0, count);
    }

    public static void glGenerateMipmap(int target) {
        org.lwjgl.opengles.GLES20.glGenerateMipmap(target);
    }

    public static int glGetAttribLocation(int program, byte[] name) {
        return org.lwjgl.opengles.GLES20.glGetAttribLocation(program, string(name));
    }

    public static void glGetBooleanv(int pname, byte[] params) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer values = stack.calloc(16);
            org.lwjgl.opengles.GLES20.glGetBooleanv(pname, values);
            values.get(params);
        }
    }

    public static int glGetError() {
        return org.lwjgl.opengles.GLES20.glGetError();
    }

    public static void glGetFloatv(int pname, float[] data) {
        org.lwjgl.opengles.GLES20.glGetFloatv(pname, data);
    }

    public static void glGetIntegerv(int pname, int[] data) {
        org.lwjgl.opengles.GLES20.glGetIntegerv(pname, data);
    }

    public static void glGetProgramInfoLog(int program, int bufSize, int[] length, byte[] infoLog) {
        byte[] log = bytes(org.lwjgl.opengles.GLES20.glGetProgramInfoLog(program, bufSize));
        System.arraycopy(log, 0, infoLog, 0, Math.min(log.length, infoLog.length));
        if (length != null) {
            length[0] = log.length - 1;
        }
    }

    public static void glGetProgramiv(int program, int pname, int[] params) {
        org.lwjgl.opengles.GLES20.glGetProgramiv(program, pname, params);
    }

    public static void glGetQueryObjectuiv(int id, int pname, int[] params) {
        org.lwjgl.opengles.GLES30.glGetQueryObjectuiv(id, pname, params);
    }

    public static void glGetShaderInfoLog(int shader, int bufSize, int[] length, byte[] infoLog) {
        byte[] log = bytes(org.lwjgl.opengles.GLES20.glGetShaderInfoLog(shader, bufSize));
        System.arraycopy(log, 0, infoLog, 0, Math.min(log.length, infoLog.length));
        if (length != null) {
            length[0] = log.length - 1;
        }
    }

    public static void glGetShaderiv(int shader, int pname, int[] params) {
        org.lwjgl.opengles.GLES20.glGetShaderiv(shader, pname, params);
    }

    public static byte[] glGetString(int name) {
        if (name == org.lwjgl.opengles.GLES20.GL_VERSION) {
            return bytes("OpenGL ES 3.0"); // as with Metal
        }
        return bytes(org.lwjgl.opengles.GLES20.glGetString(name));
    }

    public static byte[] glGetStringi(int name, int index) {
        return bytes(org.lwjgl.opengles.GLES30.glGetStringi(name, index));
    }

    public static int glGetUniformBlockIndex(int program, byte[] uniformBlockName) {
        return org.lwjgl.opengles.GLES30.glGetUniformBlockIndex(program, string(uniformBlockName));
    }

    public static int glGetUniformLocation(int program, byte[] name) {
        return org.lwjgl.opengles.GLES20.glGetUniformLocation(program, string(name));
    }

    public static byte glIsEnabled(int cap) {
        return (byte) (org.lwjgl.opengles.GLES20.glIsEnabled(cap) ? 1 : 0);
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

    public static void glReadBuffer(int src) {
        org.lwjgl.opengles.GLES30.glReadBuffer(src);
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, long pixels) {
        org.lwjgl.opengles.GLES20.nglReadPixels(x, y, width, height, format, type, pixels);
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type,
            Buffer pixels, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglReadPixels(x, y, width, height, format, type, address(pixels,
                byteOffset));
    }

    public static void glRenderbufferStorage(int target, int internalformat, int width, int height) {
        org.lwjgl.opengles.GLES20.glRenderbufferStorage(target, internalformat, width, height);
    }

    public static void glRenderbufferStorageMultisample(int target, int samples, int internalformat,
            int width, int height) {
        org.lwjgl.opengles.GLES30.glRenderbufferStorageMultisample(target, samples, internalformat, width,
                height);
    }

    public static void glScissor(int x, int y, int width, int height) {
        org.lwjgl.opengles.GLES20.glScissor(x, y, width, height);
    }

    public static void glShaderSource(int shader, int count, byte[] source, int[] length) {
        org.lwjgl.opengles.GLES20.glShaderSource(shader, new String(source, 0, length[0],
                StandardCharsets.UTF_8));
    }

    public static void glStencilFuncSeparate(int face, int func, int ref, int mask) {
        org.lwjgl.opengles.GLES20.glStencilFuncSeparate(face, func, ref, mask);
    }

    public static void glStencilOpSeparate(int face, int sfail, int dpfail, int dppass) {
        org.lwjgl.opengles.GLES20.glStencilOpSeparate(face, sfail, dpfail, dppass);
    }

    public static void glTexImage2D(int target, int level, int internalformat, int width, int height,
            int border, int format, int type, long pixels) {
        org.lwjgl.opengles.GLES20.nglTexImage2D(target, level, internalformat, width, height, border,
                format, type, pixels);
    }

    public static void glTexImage2D(int target, int level, int internalformat, int width, int height,
            int border, int format, int type, Buffer pixels, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglTexImage2D(target, level, internalformat, width, height, border,
                format, type, address(pixels, byteOffset));
    }

    public static void glTexImage3D(int target, int level, int internalformat, int width, int height,
            int depth, int border, int format, int type, long pixels) {
        org.lwjgl.opengles.GLES30.nglTexImage3D(target, level, internalformat, width, height, depth,
                border, format, type, pixels);
    }

    public static void glTexImage3D(int target, int level, int internalformat, int width, int height,
            int depth, int border, int format, int type, Buffer pixels, long byteOffset) {
        org.lwjgl.opengles.GLES30.nglTexImage3D(target, level, internalformat, width, height, depth,
                border, format, type, address(pixels, byteOffset));
    }

    public static void glTexParameterf(int target, int pname, float param) {
        org.lwjgl.opengles.GLES20.glTexParameterf(target, pname, param);
    }

    public static void glTexParameteri(int target, int pname, int param) {
        org.lwjgl.opengles.GLES20.glTexParameteri(target, pname, param);
    }

    public static void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width,
            int height, int format, int type, long pixels) {
        org.lwjgl.opengles.GLES20.nglTexSubImage2D(target, level, xoffset, yoffset, width, height, format,
                type, pixels);
    }

    public static void glTexSubImage2D(int target, int level, int xoffset, int yoffset, int width,
            int height, int format, int type, Buffer pixels, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglTexSubImage2D(target, level, xoffset, yoffset, width, height, format,
                type, address(pixels, byteOffset));
    }

    public static void glTexSubImage3D(int target, int level, int xoffset, int yoffset, int zoffset,
            int width, int height, int depth, int format, int type, long pixels) {
        org.lwjgl.opengles.GLES30.nglTexSubImage3D(target, level, xoffset, yoffset, zoffset, width, height,
                depth, format, type, pixels);
    }

    public static void glTexSubImage3D(int target, int level, int xoffset, int yoffset, int zoffset,
            int width, int height, int depth, int format, int type, Buffer pixels, long byteOffset) {
        org.lwjgl.opengles.GLES30.nglTexSubImage3D(target, level, xoffset, yoffset, zoffset, width, height,
                depth, format, type, address(pixels, byteOffset));
    }

    public static void glUniform1f(int location, float v0) {
        org.lwjgl.opengles.GLES20.glUniform1f(location, v0);
    }

    public static void glUniform1fv(int location, int count, float[] value) {
        org.lwjgl.opengles.GLES20.glUniform1fv(location, Arrays.copyOf(value, count));
    }

    public static void glUniform1i(int location, int v0) {
        org.lwjgl.opengles.GLES20.glUniform1i(location, v0);
    }

    public static void glUniform1iv(int location, int count, int[] value) {
        org.lwjgl.opengles.GLES20.glUniform1iv(location, Arrays.copyOf(value, count));
    }

    public static void glUniform2f(int location, float v0, float v1) {
        org.lwjgl.opengles.GLES20.glUniform2f(location, v0, v1);
    }

    public static void glUniform2fv(int location, int count, float[] value) {
        org.lwjgl.opengles.GLES20.glUniform2fv(location, Arrays.copyOf(value, count * 2));
    }

    public static void glUniform2iv(int location, int count, int[] value) {
        org.lwjgl.opengles.GLES20.glUniform2iv(location, Arrays.copyOf(value, count * 2));
    }

    public static void glUniform3f(int location, float v0, float v1, float v2) {
        org.lwjgl.opengles.GLES20.glUniform3f(location, v0, v1, v2);
    }

    public static void glUniform3fv(int location, int count, float[] value) {
        org.lwjgl.opengles.GLES20.glUniform3fv(location, Arrays.copyOf(value, count * 3));
    }

    public static void glUniform3iv(int location, int count, int[] value) {
        org.lwjgl.opengles.GLES20.glUniform3iv(location, Arrays.copyOf(value, count * 3));
    }

    public static void glUniform4f(int location, float v0, float v1, float v2, float v3) {
        org.lwjgl.opengles.GLES20.glUniform4f(location, v0, v1, v2, v3);
    }

    public static void glUniform4fv(int location, int count, float[] value) {
        org.lwjgl.opengles.GLES20.glUniform4fv(location, Arrays.copyOf(value, count * 4));
    }

    public static void glUniform4iv(int location, int count, int[] value) {
        org.lwjgl.opengles.GLES20.glUniform4iv(location, Arrays.copyOf(value, count * 4));
    }

    public static void glUniformBlockBinding(int program, int uniformBlockIndex, int uniformBlockBinding) {
        org.lwjgl.opengles.GLES30.glUniformBlockBinding(program, uniformBlockIndex, uniformBlockBinding);
    }

    public static void glUniformMatrix3fv(int location, int count, byte transpose, float[] value) {
        org.lwjgl.opengles.GLES20.glUniformMatrix3fv(location, transpose != 0, Arrays.copyOf(value,
                count * 9));
    }

    public static void glUniformMatrix4fv(int location, int count, byte transpose, float[] value) {
        org.lwjgl.opengles.GLES20.glUniformMatrix4fv(location, transpose != 0, Arrays.copyOf(value,
                count * 16));
    }

    public static void glUseProgram(int program) {
        org.lwjgl.opengles.GLES20.glUseProgram(program);
    }

    public static void glVertexAttribDivisor(int index, int divisor) {
        org.lwjgl.opengles.GLES30.glVertexAttribDivisor(index, divisor);
    }

    public static void glVertexAttribPointer(int index, int size, int type, byte normalized, int stride,
            long pointer) {
        org.lwjgl.opengles.GLES20.nglVertexAttribPointer(index, size, type, normalized != 0, stride, pointer);
    }

    public static void glVertexAttribPointer(int index, int size, int type, byte normalized, int stride,
            Buffer pointer, long byteOffset) {
        org.lwjgl.opengles.GLES20.nglVertexAttribPointer(index, size, type, normalized != 0, stride,
                address(pointer, byteOffset));
    }

    public static void glViewport(int x, int y, int width, int height) {
        org.lwjgl.opengles.GLES20.glViewport(x, y, width, height);
    }
}
