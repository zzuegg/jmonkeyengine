/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.renderer.vulkan;

import com.jme3.texture.FrameBuffer.RenderBuffer;
import com.jme3.texture.Image;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.vulkan.VK13.VK_IMAGE_ASPECT_STENCIL_BIT;
import static org.lwjgl.vulkan.VK13.VK_IMAGE_VIEW_TYPE_3D;

/**
 * The images that a framebuffer renders to.
 */
final class VulkanTarget {

    /** One color or depth attachment. */
    static final class Attachment {
        final VulkanImage image;
        /** The engine image, or null if the framebuffer owns the attachment. */
        final Image source;
        final RenderBuffer renderBuffer;
        final int level;
        final int layer;
        /** The slice of a 3D image, which has only one layer. */
        final int slice;
        final boolean srgb;

        Attachment(VulkanImage image, Image source, RenderBuffer renderBuffer, int level, int layer,
                boolean srgb) {
            this.image = image;
            this.source = source;
            this.renderBuffer = renderBuffer;
            this.level = level;
            boolean volume = image.viewType == VK_IMAGE_VIEW_TYPE_3D;
            this.layer = volume ? 0 : layer;
            this.slice = volume ? layer : 0;
            this.srgb = srgb;
        }

        long view() {
            return image.attachmentView(level, layer + slice, srgb);
        }

        int format() {
            return srgb ? image.format.format : image.format.linearFormat;
        }
    }

    final int width;
    final int height;
    /** The attachments that are drawn to, in the order of the shader outputs. */
    final List<Attachment> colors = new ArrayList<>();
    Attachment depth;
    int samples = 1;

    // Clears that were requested but not recorded yet.
    boolean clearColor;
    boolean clearDepth;
    float clearDepthValue = 1f;
    boolean clearStencil;
    final float[] clearValue = new float[4];

    VulkanTarget(int width, int height) {
        this.width = width;
        this.height = height;
    }

    boolean hasPendingClear() {
        return clearColor || clearDepth || clearStencil;
    }

    boolean hasStencil() {
        return depth != null && (depth.image.format.aspect
                & VK_IMAGE_ASPECT_STENCIL_BIT) != 0;
    }

    boolean isColor(VulkanImage image) {
        for (int i = 0; i < colors.size(); i++) {
            if (colors.get(i).image == image) {
                return true;
            }
        }
        return false;
    }

    boolean isDepth(VulkanImage image) {
        return depth != null && depth.image == image;
    }
}
