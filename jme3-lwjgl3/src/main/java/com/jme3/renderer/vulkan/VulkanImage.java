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

import java.nio.LongBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.vulkan.VkImageCreateInfo;
import org.lwjgl.vulkan.VkImageFormatListCreateInfo;
import org.lwjgl.vulkan.VkImageViewCreateInfo;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.util.vma.Vma.*;
import static org.lwjgl.vulkan.VK13.*;

/**
 * An image, its memory and views, and what each of its levels and layers was
 * last used for.
 */
final class VulkanImage {

    /** What an image is used for. Changing it needs a barrier. */
    enum Use {
        Undefined(VK_IMAGE_LAYOUT_UNDEFINED, 0L, 0L, 0L),
        Sampled(VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VulkanCommands.ALL_SHADERS,
                VK_ACCESS_2_SHADER_SAMPLED_READ_BIT, 0L),
        ColorAttachment(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL,
                VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT,
                VK_ACCESS_2_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT,
                VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT),
        DepthAttachment(VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL,
                VK_PIPELINE_STAGE_2_EARLY_FRAGMENT_TESTS_BIT | VK_PIPELINE_STAGE_2_LATE_FRAGMENT_TESTS_BIT,
                VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_READ_BIT | VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT,
                VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT),
        /** Used for the depth test and sampled at the same time. */
        DepthReadOnly(VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL,
                VK_PIPELINE_STAGE_2_EARLY_FRAGMENT_TESTS_BIT | VK_PIPELINE_STAGE_2_LATE_FRAGMENT_TESTS_BIT
                | VulkanCommands.ALL_SHADERS,
                VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_READ_BIT | VK_ACCESS_2_SHADER_SAMPLED_READ_BIT, 0L),
        /** Written as an attachment and sampled in the same pass, which OpenGL tolerates. */
        Feedback(VK_IMAGE_LAYOUT_GENERAL, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT, VK_ACCESS_2_MEMORY_WRITE_BIT),
        Storage(VK_IMAGE_LAYOUT_GENERAL, VulkanCommands.ALL_SHADERS,
                VK_ACCESS_2_SHADER_STORAGE_READ_BIT | VK_ACCESS_2_SHADER_STORAGE_WRITE_BIT,
                VK_ACCESS_2_SHADER_STORAGE_WRITE_BIT),
        CopySource(VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT,
                VK_ACCESS_2_TRANSFER_READ_BIT, 0L),
        CopyDestination(VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT,
                VK_ACCESS_2_TRANSFER_WRITE_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT);

        final int layout;
        final long stages;
        final long access;
        final long writeAccess;

        Use(int layout, long stages, long access, long writeAccess) {
            this.layout = layout;
            this.stages = stages;
            this.access = access;
            this.writeAccess = writeAccess;
        }
    }

    private final VulkanDevice device;
    /** A number that is never reused, unlike the handle. */
    final long id;
    /** The mipmap level of the texture that is stored in level 0. Larger levels are not in memory. */
    int firstLevel;
    final VulkanFormat format;
    /**
     * The format of the image itself, which decides if copies that scale or
     * convert treat it as sRGB. Views can use the other variant.
     */
    final int storedFormat;
    final int width;
    final int height;
    final int depth;
    final int levels;
    final int layers;
    final int samples;
    final int usage;
    /** One of VK_IMAGE_VIEW_TYPE_*, for the view that covers the whole image. */
    final int viewType;
    private static final AtomicInteger lastNumber = new AtomicInteger();

    /** Different for each image, while handles are used again after an image was destroyed. */
    final int number = lastNumber.incrementAndGet();
    final long handle;
    private final long allocation;
    private final Map<Long, Long> views = new HashMap<>();
    private long sampledView;

    /** The use of every level and layer if they all agree, else null. */
    private Use commonUse = Use.Undefined;
    private Use[] uses;
    /** The {@link VulkanCommands#recordingId()} when the main commands used the image last. */
    long usedIn = -1;

    VulkanImage(VulkanDevice device, VulkanFormat format, int storedFormat, int viewType, int width, int height, int depth,
            int levels, int layers, int samples, int usage) {
        this.device = device;
        this.id = device.nextId();
        this.format = format;
        this.storedFormat = storedFormat;
        this.viewType = viewType;
        this.width = width;
        this.height = height;
        this.depth = depth;
        this.levels = levels;
        this.layers = layers;
        this.samples = samples;
        this.usage = usage;
        try (MemoryStack stack = stackPush()) {
            int flags = 0;
            if (viewType == VK_IMAGE_VIEW_TYPE_CUBE) {
                flags |= VK_IMAGE_CREATE_CUBE_COMPATIBLE_BIT;
            }
            VkImageCreateInfo info = VkImageCreateInfo.calloc(stack).sType$Default();
            if (format.format != format.linearFormat
                    && (usage & (VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_STORAGE_BIT)) != 0) {
                flags |= VK_IMAGE_CREATE_MUTABLE_FORMAT_BIT | VK_IMAGE_CREATE_EXTENDED_USAGE_BIT;
                // Drivers can keep the image compressed if they know all formats.
                info.pNext(VkImageFormatListCreateInfo.calloc(stack).sType$Default()
                        .pViewFormats(stack.ints(format.format, format.linearFormat)));
            }
            if (viewType == VK_IMAGE_VIEW_TYPE_3D && (usage & VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT) != 0) {
                flags |= VK_IMAGE_CREATE_2D_ARRAY_COMPATIBLE_BIT;
            }
            info
                    .flags(flags)
                    .imageType(viewType == VK_IMAGE_VIEW_TYPE_3D ? VK_IMAGE_TYPE_3D : VK_IMAGE_TYPE_2D)
                    .format(storedFormat)
                    .mipLevels(levels).arrayLayers(layers).samples(samples)
                    .tiling(VK_IMAGE_TILING_OPTIMAL).usage(usage);
            info.extent().set(width, height, depth);
            boolean attachment = (usage & (VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT
                    | VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT)) != 0;
            VmaAllocationCreateInfo allocationInfo = VmaAllocationCreateInfo.calloc(stack)
                    .usage(VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE)
                    .flags(attachment && (long) width * height > 1 << 20
                            ? VMA_ALLOCATION_CREATE_DEDICATED_MEMORY_BIT : 0);
            LongBuffer pImage = stack.mallocLong(1);
            PointerBuffer pAllocation = stack.mallocPointer(1);
            VulkanDevice.check(vmaCreateImage(device.allocator, info, allocationInfo, pImage, pAllocation, null),
                    "allocate a " + width + "x" + height + " image");
            handle = pImage.get(0);
            allocation = pAllocation.get(0);
        }
    }

    int levelWidth(int level) {
        return Math.max(1, width >> level);
    }

    int levelHeight(int level) {
        return Math.max(1, height >> level);
    }

    int levelDepth(int level) {
        return Math.max(1, depth >> level);
    }

    /** @return the view used to sample the whole image */
    long sampledView() {
        if (sampledView == 0L) {
            sampledView = createView(viewType, format.format, 0, levels, 0, layers,
                    format.isDepth() ? VK_IMAGE_ASPECT_DEPTH_BIT : format.aspect, true,
                    VK_IMAGE_USAGE_SAMPLED_BIT);
        }
        return sampledView;
    }

    /**
     * @param srgb true to encode written colors as sRGB, if this is an sRGB image
     * @param layer the array layer, or the slice of a 3D image
     * @return a view of one level and layer, for rendering
     */
    long attachmentView(int level, int layer, boolean srgb) {
        int viewFormat = srgb ? format.format : format.linearFormat;
        return cachedView(0, VK_IMAGE_VIEW_TYPE_2D, viewFormat, level, layer, 1,
                format.isDepth() ? VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT
                        : VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT);
    }

    /**
     * @param layer the layer, or a negative number for all of them
     * @return a view for reading and writing one level in a shader
     */
    long storageView(int level, int layer) {
        boolean all = layer < 0 || viewType == VK_IMAGE_VIEW_TYPE_3D;
        int type = !all ? VK_IMAGE_VIEW_TYPE_2D
                : viewType == VK_IMAGE_VIEW_TYPE_CUBE ? VK_IMAGE_VIEW_TYPE_2D_ARRAY : viewType;
        return cachedView(1, type, format.linearFormat, level, all ? 0 : layer, all ? layers : 1,
                VK_IMAGE_USAGE_STORAGE_BIT);
    }

    private long cachedView(int kind, int type, int viewFormat, int level, int layer, int layerCount,
            int viewUsage) {
        long key = kind | type << 1 | (long) level << 8 | (long) viewFormat << 16
                | (long) layer << 32 | (long) layerCount << 48;
        Long view = views.get(key);
        if (view == null) {
            view = createView(type, viewFormat, level, 1, layer, layerCount, format.aspect, false, viewUsage);
            views.put(key, view);
        }
        return view;
    }

    private long createView(int type, int viewFormat, int level, int levelCount, int layer, int layerCount,
            int aspect, boolean swizzled, int viewUsage) {
        try (MemoryStack stack = stackPush()) {
            org.lwjgl.vulkan.VkImageViewUsageCreateInfo usageInfo
                    = org.lwjgl.vulkan.VkImageViewUsageCreateInfo.calloc(stack).sType$Default().usage(viewUsage);
            VkImageViewCreateInfo info = VkImageViewCreateInfo.calloc(stack).sType$Default()
                    .pNext(usageInfo)
                    .image(handle).viewType(type).format(viewFormat);
            info.subresourceRange().set(aspect, level, levelCount, layer, layerCount);
            if (swizzled) {
                info.components().set(format.swizzle(0), format.swizzle(1), format.swizzle(2), format.swizzle(3));
            }
            LongBuffer pView = stack.mallocLong(1);
            VulkanDevice.check(vkCreateImageView(device.device, info, null, pView), "create an image view");
            return pView.get(0);
        }
    }

    /** @return the common use of all levels and layers, or null if they differ */
    Use getUse() {
        return commonUse;
    }

    Use getUse(int level, int layer) {
        return commonUse != null ? commonUse : uses[level * layers + layer];
    }

    void setUse(int level, int levelCount, int layer, int layerCount, Use use) {
        if (levelCount == levels && layerCount == layers) {
            commonUse = use;
            return;
        }
        if (commonUse != null) {
            if (commonUse == use) {
                return;
            }
            if (uses == null) {
                uses = new Use[levels * layers];
            }
            Arrays.fill(uses, commonUse);
            commonUse = null;
        }
        for (int i = level; i < level + levelCount; i++) {
            Arrays.fill(uses, i * layers + layer, i * layers + layer + layerCount, use);
        }
        for (Use u : uses) {
            if (u != use) {
                return;
            }
        }
        commonUse = use;
    }

    void destroy() {
        if (sampledView != 0L) {
            vkDestroyImageView(device.device, sampledView, null);
        }
        for (long view : views.values()) {
            vkDestroyImageView(device.device, view, null);
        }
        vmaDestroyImage(device.allocator, handle, allocation);
    }
}
