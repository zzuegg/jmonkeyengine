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
import java.nio.IntBuffer;

import static android.opengl.AndroidBuffers.address;
import static android.opengl.AndroidBuffers.bytes;
import static android.opengl.AndroidBuffers.elements;

/**
 * The part of Android's OpenGL ES 3.0 bindings that AndroidGL calls, on top of LWJGL.
 */
public class GLES30 extends GLES20 {

    public static void glReadBuffer(int src) {
        org.lwjgl.opengles.GLES30.glReadBuffer(src);
    }

    public static void glDrawRangeElements(int mode, int start, int end, int count, int type, int indices) {
        org.lwjgl.opengles.GLES30.nglDrawRangeElements(mode, start, end, count, type, indices);
    }

    public static void glTexImage3D(int target, int level, int internalformat, int width, int height,
            int depth, int border, int format, int type, Buffer pixels) {
        org.lwjgl.opengles.GLES30.nglTexImage3D(target, level, internalformat, width, height, depth,
                border, format, type, address(pixels));
    }

    public static void glTexImage3D(int target, int level, int internalformat, int width, int height,
            int depth, int border, int format, int type, int pixels) {
        org.lwjgl.opengles.GLES30.nglTexImage3D(target, level, internalformat, width, height, depth,
                border, format, type, pixels);
    }

    public static void glTexSubImage3D(int target, int level, int xoffset, int yoffset, int zoffset,
            int width, int height, int depth, int format, int type, Buffer pixels) {
        org.lwjgl.opengles.GLES30.nglTexSubImage3D(target, level, xoffset, yoffset, zoffset, width, height,
                depth, format, type, address(pixels));
    }

    public static void glTexSubImage3D(int target, int level, int xoffset, int yoffset, int zoffset,
            int width, int height, int depth, int format, int type, int pixels) {
        org.lwjgl.opengles.GLES30.nglTexSubImage3D(target, level, xoffset, yoffset, zoffset, width, height,
                depth, format, type, pixels);
    }

    public static void glCompressedTexImage3D(int target, int level, int internalformat, int width,
            int height, int depth, int border, int imageSize, Buffer data) {
        org.lwjgl.opengles.GLES30.nglCompressedTexImage3D(target, level, internalformat, width, height,
                depth, border, imageSize, bytes(data, imageSize));
    }

    public static void glCompressedTexImage3D(int target, int level, int internalformat, int width,
            int height, int depth, int border, int imageSize, int data) {
        org.lwjgl.opengles.GLES30.nglCompressedTexImage3D(target, level, internalformat, width, height,
                depth, border, imageSize, data);
    }

    public static void glCompressedTexSubImage3D(int target, int level, int xoffset, int yoffset,
            int zoffset, int width, int height, int depth, int format, int imageSize, Buffer data) {
        org.lwjgl.opengles.GLES30.nglCompressedTexSubImage3D(target, level, xoffset, yoffset, zoffset,
                width, height, depth, format, imageSize, bytes(data, imageSize));
    }

    public static void glCompressedTexSubImage3D(int target, int level, int xoffset, int yoffset,
            int zoffset, int width, int height, int depth, int format, int imageSize, int data) {
        org.lwjgl.opengles.GLES30.nglCompressedTexSubImage3D(target, level, xoffset, yoffset, zoffset,
                width, height, depth, format, imageSize, data);
    }

    public static void glGenQueries(int n, IntBuffer ids) {
        org.lwjgl.opengles.GLES30.nglGenQueries(n, elements(ids, n));
    }

    public static void glBeginQuery(int target, int id) {
        org.lwjgl.opengles.GLES30.glBeginQuery(target, id);
    }

    public static void glEndQuery(int target) {
        org.lwjgl.opengles.GLES30.glEndQuery(target);
    }

    public static void glGetQueryObjectuiv(int id, int pname, IntBuffer params) {
        org.lwjgl.opengles.GLES30.nglGetQueryObjectuiv(id, pname, address(params));
    }

    public static boolean glUnmapBuffer(int target) {
        return org.lwjgl.opengles.GLES30.glUnmapBuffer(target);
    }

    public static void glDrawBuffers(int n, IntBuffer bufs) {
        org.lwjgl.opengles.GLES30.nglDrawBuffers(n, elements(bufs, n));
    }

    public static void glBlitFramebuffer(int srcX0, int srcY0, int srcX1, int srcY1, int dstX0,
            int dstY0, int dstX1, int dstY1, int mask, int filter) {
        org.lwjgl.opengles.GLES30.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1,
                mask, filter);
    }

    public static void glRenderbufferStorageMultisample(int target, int samples, int internalformat,
            int width, int height) {
        org.lwjgl.opengles.GLES30.glRenderbufferStorageMultisample(target, samples, internalformat, width,
                height);
    }

    public static void glFramebufferTextureLayer(int target, int attachment, int texture, int level,
            int layer) {
        org.lwjgl.opengles.GLES30.glFramebufferTextureLayer(target, attachment, texture, level, layer);
    }

    public static Buffer glMapBufferRange(int target, int offset, int length, int access) {
        return org.lwjgl.opengles.GLES30.glMapBufferRange(target, offset, length, access, null);
    }

    public static void glBindVertexArray(int array) {
        org.lwjgl.opengles.GLES30.glBindVertexArray(array);
    }

    public static void glDeleteVertexArrays(int n, IntBuffer arrays) {
        org.lwjgl.opengles.GLES30.nglDeleteVertexArrays(n, elements(arrays, n));
    }

    public static void glGenVertexArrays(int n, IntBuffer arrays) {
        org.lwjgl.opengles.GLES30.nglGenVertexArrays(n, elements(arrays, n));
    }

    public static void glBindBufferRange(int target, int index, int buffer, int offset, int size) {
        org.lwjgl.opengles.GLES30.glBindBufferRange(target, index, buffer, offset, size);
    }

    public static void glBindBufferBase(int target, int index, int buffer) {
        org.lwjgl.opengles.GLES30.glBindBufferBase(target, index, buffer);
    }

    public static String glGetStringi(int name, int index) {
        return org.lwjgl.opengles.GLES30.glGetStringi(name, index);
    }

    public static int glGetUniformBlockIndex(int program, String uniformBlockName) {
        return org.lwjgl.opengles.GLES30.glGetUniformBlockIndex(program, uniformBlockName);
    }

    public static void glUniformBlockBinding(int program, int uniformBlockIndex, int uniformBlockBinding) {
        org.lwjgl.opengles.GLES30.glUniformBlockBinding(program, uniformBlockIndex, uniformBlockBinding);
    }

    public static void glDrawArraysInstanced(int mode, int first, int count, int instancecount) {
        org.lwjgl.opengles.GLES30.glDrawArraysInstanced(mode, first, count, instancecount);
    }

    public static void glDrawElementsInstanced(int mode, int count, int type, int indices,
            int instancecount) {
        org.lwjgl.opengles.GLES30.nglDrawElementsInstanced(mode, count, type, indices, instancecount);
    }

    public static long glFenceSync(int condition, int flags) {
        return org.lwjgl.opengles.GLES30.glFenceSync(condition, flags);
    }

    public static void glDeleteSync(long sync) {
        org.lwjgl.opengles.GLES30.glDeleteSync(sync);
    }

    public static int glClientWaitSync(long sync, int flags, long timeout) {
        return org.lwjgl.opengles.GLES30.glClientWaitSync(sync, flags, timeout);
    }

    public static void glVertexAttribDivisor(int index, int divisor) {
        org.lwjgl.opengles.GLES30.glVertexAttribDivisor(index, divisor);
    }

    public static void glReadPixels(int x, int y, int width, int height, int format, int type, int pixels) {
        org.lwjgl.opengles.GLES30.glReadPixels(x, y, width, height, format, type, pixels);
    }
}
