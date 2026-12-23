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

import java.nio.IntBuffer;
import java.nio.LongBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDependencyInfo;
import org.lwjgl.vulkan.VkExtent2D;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkImageMemoryBarrier2;
import org.lwjgl.vulkan.VkPresentInfoKHR;
import org.lwjgl.vulkan.VkSemaphoreCreateInfo;
import org.lwjgl.vulkan.VkSurfaceCapabilitiesKHR;
import org.lwjgl.vulkan.VkSurfaceFormatKHR;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRSurface.*;
import static org.lwjgl.vulkan.KHRSwapchain.*;
import static org.lwjgl.vulkan.VK13.*;

/**
 * Shows finished frames in the window.
 */
final class VulkanSwapchain {

    private static final int ACQUIRE_SEMAPHORES = 3;

    private final VulkanDevice device;
    private final VulkanSurface window;
    private long swapchain;
    private long[] images = new long[0];
    /** One for each image, signaled when it is ready to be shown. */
    private long[] renderFinished = new long[0];
    private final long[] imageAvailable = new long[ACQUIRE_SEMAPHORES];
    private int acquireIndex;
    private int width;
    private int height;
    private boolean vsync;
    private boolean outdated = true;

    VulkanSwapchain(VulkanDevice device, VulkanSurface window) {
        this.device = device;
        this.window = window;
        for (int i = 0; i < imageAvailable.length; i++) {
            imageAvailable[i] = createSemaphore();
        }
    }

    private long createSemaphore() {
        try (MemoryStack stack = stackPush()) {
            LongBuffer lp = stack.mallocLong(1);
            VulkanDevice.check(vkCreateSemaphore(device.device,
                    VkSemaphoreCreateInfo.calloc(stack).sType$Default(), null, lp), "create a semaphore");
            return lp.get(0);
        }
    }

    /** @return false if the window has no area to draw to at the moment */
    private boolean recreate() {
        device.waitIdle();
        try (MemoryStack stack = stackPush()) {
            VkSurfaceCapabilitiesKHR caps = VkSurfaceCapabilitiesKHR.calloc(stack);
            VulkanDevice.check(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(device.physicalDevice, device.surface,
                    caps), "query the window surface");
            VkExtent2D current = caps.currentExtent();
            int newWidth = current.width();
            int newHeight = current.height();
            if (newWidth == -1) {
                newWidth = clamp(window.getWidth(), caps.minImageExtent().width(), caps.maxImageExtent().width());
                newHeight = clamp(window.getHeight(), caps.minImageExtent().height(),
                        caps.maxImageExtent().height());
            }
            if (newWidth == 0 || newHeight == 0) {
                return false;
            }

            int imageCount = Math.max(3, caps.minImageCount());
            if (caps.maxImageCount() != 0) {
                imageCount = Math.min(imageCount, caps.maxImageCount());
            }
            VkSurfaceFormatKHR format = chooseFormat(stack);
            int alpha = (caps.supportedCompositeAlpha() & VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR) != 0
                    ? VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR
                    : Integer.lowestOneBit(caps.supportedCompositeAlpha());
            vsync = window.isVSync();
            long old = swapchain;
            VkSwapchainCreateInfoKHR info = VkSwapchainCreateInfoKHR.calloc(stack).sType$Default()
                    .surface(device.surface).minImageCount(imageCount)
                    .imageFormat(format.format()).imageColorSpace(format.colorSpace())
                    .imageArrayLayers(1).imageUsage(VK_IMAGE_USAGE_TRANSFER_DST_BIT)
                    .imageSharingMode(VK_SHARING_MODE_EXCLUSIVE)
                    .preTransform(caps.currentTransform()).compositeAlpha(alpha)
                    .presentMode(choosePresentMode(stack)).clipped(true).oldSwapchain(old);
            info.imageExtent().set(newWidth, newHeight);
            LongBuffer lp = stack.mallocLong(1);
            VulkanDevice.check(vkCreateSwapchainKHR(device.device, info, null, lp), "create the swapchain");
            swapchain = lp.get(0);
            if (old != 0L) {
                vkDestroySwapchainKHR(device.device, old, null);
            }
            width = newWidth;
            height = newHeight;

            IntBuffer count = stack.mallocInt(1);
            VulkanDevice.check(vkGetSwapchainImagesKHR(device.device, swapchain, count, null),
                    "list swapchain images");
            LongBuffer handles = stack.mallocLong(count.get(0));
            VulkanDevice.check(vkGetSwapchainImagesKHR(device.device, swapchain, count, handles),
                    "list swapchain images");
            images = new long[count.get(0)];
            handles.get(images);
            for (long semaphore : renderFinished) {
                vkDestroySemaphore(device.device, semaphore, null);
            }
            renderFinished = new long[images.length];
            for (int i = 0; i < images.length; i++) {
                renderFinished[i] = createSemaphore();
            }
        }
        outdated = false;
        return true;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Prefers formats without sRGB conversion, since the engine writes final colors. */
    private VkSurfaceFormatKHR chooseFormat(MemoryStack stack) {
        IntBuffer count = stack.mallocInt(1);
        VulkanDevice.check(vkGetPhysicalDeviceSurfaceFormatsKHR(device.physicalDevice, device.surface, count,
                null), "list surface formats");
        VkSurfaceFormatKHR.Buffer formats = VkSurfaceFormatKHR.calloc(count.get(0), stack);
        VulkanDevice.check(vkGetPhysicalDeviceSurfaceFormatsKHR(device.physicalDevice, device.surface, count,
                formats), "list surface formats");
        VkSurfaceFormatKHR best = formats.get(0);
        for (int i = 1; i < formats.capacity(); i++) {
            VkSurfaceFormatKHR format = formats.get(i);
            if (rate(format.format(), format.colorSpace()) > rate(best.format(), best.colorSpace())) {
                best = format;
            }
        }
        return best;
    }

    /**
     * Rates how well a format shows final colors. Drivers that offer an sRGB
     * format have to offer the same one without conversion too.
     */
    static int rate(int format, int colorSpace) {
        int rating;
        switch (format) {
            case VK_FORMAT_B8G8R8A8_UNORM:
            case VK_FORMAT_R8G8B8A8_UNORM:
            case VK_FORMAT_A8B8G8R8_UNORM_PACK32:
                rating = 3;
                break;
            case VK_FORMAT_A2B10G10R10_UNORM_PACK32:
            case VK_FORMAT_A2R10G10B10_UNORM_PACK32:
                rating = 2;
                break;
            case VK_FORMAT_B8G8R8A8_SRGB:
            case VK_FORMAT_R8G8B8A8_SRGB:
            case VK_FORMAT_A8B8G8R8_SRGB_PACK32:
            case VK_FORMAT_R8G8B8_SRGB:
            case VK_FORMAT_B8G8R8_SRGB:
                rating = 0;
                break;
            default:
                rating = 1;
        }
        return rating + (colorSpace == VK_COLOR_SPACE_SRGB_NONLINEAR_KHR ? 4 : 0);
    }

    private int choosePresentMode(MemoryStack stack) {
        if (vsync) {
            return VK_PRESENT_MODE_FIFO_KHR;
        }
        IntBuffer count = stack.mallocInt(1);
        vkGetPhysicalDeviceSurfacePresentModesKHR(device.physicalDevice, device.surface, count, null);
        IntBuffer modes = stack.mallocInt(count.get(0));
        vkGetPhysicalDeviceSurfacePresentModesKHR(device.physicalDevice, device.surface, count, modes);
        int best = VK_PRESENT_MODE_FIFO_KHR;
        for (int i = 0; i < modes.capacity(); i++) {
            if (modes.get(i) == VK_PRESENT_MODE_IMMEDIATE_KHR) {
                return VK_PRESENT_MODE_IMMEDIATE_KHR;
            } else if (modes.get(i) == VK_PRESENT_MODE_MAILBOX_KHR) {
                best = VK_PRESENT_MODE_MAILBOX_KHR;
            }
        }
        return best;
    }

    /**
     * Submits all recorded commands and shows an image. The image is stored
     * bottom row first and is turned over on the way.
     */
    void present(VulkanCommands commands, VulkanImage source) {
        if (window.isVSync() != vsync || device.surface != 0L && sizeChanged()) {
            outdated = true;
        }
        try (MemoryStack stack = stackPush()) {
            IntBuffer pIndex = stack.mallocInt(1);
            long available = imageAvailable[acquireIndex];
            for (int attempt = 0;; attempt++) {
                if (outdated) {
                    commands.submit(0L, 0L);
                    if (!recreate()) {
                        return;
                    }
                }
                int result = vkAcquireNextImageKHR(device.device, swapchain, -1L, available, VK_NULL_HANDLE,
                        pIndex);
                if (result == VK_ERROR_OUT_OF_DATE_KHR) {
                    outdated = true;
                    if (attempt == 2) {
                        commands.submit(0L, 0L);
                        return;
                    }
                    continue;
                }
                VulkanDevice.check(result, "acquire a window image");
                break;
            }
            acquireIndex = (acquireIndex + 1) % imageAvailable.length;

            int index = pIndex.get(0);
            commands.transition(source, VulkanImage.Use.CopySource);
            commands.flushBarriers();
            VkCommandBuffer cmd = commands.main();
            barrier(stack, cmd, images[index], VK_IMAGE_LAYOUT_UNDEFINED,
                    VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 0L, VK_ACCESS_2_TRANSFER_WRITE_BIT);
            VkImageBlit.Buffer region = VkImageBlit.calloc(1, stack);
            region.srcSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1);
            region.dstSubresource().set(VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1);
            region.srcOffsets(0).set(0, source.height, 0);
            region.srcOffsets(1).set(source.width, 0, 1);
            region.dstOffsets(1).set(width, height, 1);
            boolean scaled = source.width != width || source.height != height;
            vkCmdBlitImage(cmd, source.handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    images[index], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region,
                    scaled ? VK_FILTER_LINEAR : VK_FILTER_NEAREST);
            barrier(stack, cmd, images[index], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                    VK_IMAGE_LAYOUT_PRESENT_SRC_KHR, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0L);
            commands.submit(available, renderFinished[index]);

            int result = vkQueuePresentKHR(device.queue, VkPresentInfoKHR.calloc(stack).sType$Default()
                    .pWaitSemaphores(stack.longs(renderFinished[index]))
                    .swapchainCount(1).pSwapchains(stack.longs(swapchain)).pImageIndices(pIndex));
            if (result == VK_ERROR_OUT_OF_DATE_KHR || result == VK_SUBOPTIMAL_KHR) {
                outdated = true;
            } else {
                VulkanDevice.check(result, "present a frame");
            }
        }
    }

    private boolean sizeChanged() {
        return swapchain != 0L && (window.getWidth() != width || window.getHeight() != height)
                && window.getWidth() > 0 && window.getHeight() > 0 && surfaceSizeDiffers();
    }

    private boolean surfaceSizeDiffers() {
        try (MemoryStack stack = stackPush()) {
            VkSurfaceCapabilitiesKHR caps = VkSurfaceCapabilitiesKHR.calloc(stack);
            if (vkGetPhysicalDeviceSurfaceCapabilitiesKHR(device.physicalDevice, device.surface, caps) < 0) {
                return true;
            }
            int surfaceWidth = caps.currentExtent().width();
            return surfaceWidth == -1 || surfaceWidth != width || caps.currentExtent().height() != height;
        }
    }

    private static void barrier(MemoryStack stack, VkCommandBuffer cmd, long image, int from, int to,
            long srcAccess, long dstAccess) {
        VkImageMemoryBarrier2.Buffer barrier = VkImageMemoryBarrier2.calloc(1, stack).sType$Default()
                .srcStageMask(VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT).srcAccessMask(srcAccess)
                .dstStageMask(VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT).dstAccessMask(dstAccess)
                .oldLayout(from).newLayout(to)
                .srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED)
                .image(image);
        barrier.subresourceRange().set(VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1);
        vkCmdPipelineBarrier2(cmd, VkDependencyInfo.calloc(stack).sType$Default()
                .pImageMemoryBarriers(barrier));
    }

    void destroy() {
        if (swapchain != 0L) {
            vkDestroySwapchainKHR(device.device, swapchain, null);
        }
        for (long semaphore : renderFinished) {
            vkDestroySemaphore(device.device, semaphore, null);
        }
        for (long semaphore : imageAvailable) {
            vkDestroySemaphore(device.device, semaphore, null);
        }
    }
}
