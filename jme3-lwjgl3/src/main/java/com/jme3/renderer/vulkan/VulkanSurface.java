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

import java.util.Collections;
import java.util.List;
import org.lwjgl.vulkan.VkInstance;

/**
 * Connects a {@link VulkanRenderer} to the window that shows its images. The
 * windowing code implements this, so that the renderer does not depend on a
 * particular window library.
 */
public interface VulkanSurface {

    /**
     * @return the Vulkan instance extensions needed to create the surface
     */
    List<String> getRequiredExtensions();

    /**
     * Creates the presentation surface. The renderer owns the result.
     *
     * @param instance the Vulkan instance
     * @return the VkSurfaceKHR handle, or 0 to render without presenting
     */
    long createSurface(VkInstance instance);

    /**
     * @return the current width of the drawable area, in pixels
     */
    int getWidth();

    /**
     * @return the current height of the drawable area, in pixels
     */
    int getHeight();

    /**
     * @return true to wait for the vertical blank before presenting
     */
    boolean isVSync();

    /**
     * A surface that is never presented, for tests and tools.
     *
     * @param width the width of the main framebuffer in pixels
     * @param height the height of the main framebuffer in pixels
     * @return a new instance
     */
    static VulkanSurface headless(int width, int height) {
        return new VulkanSurface() {
            @Override
            public List<String> getRequiredExtensions() {
                return Collections.emptyList();
            }

            @Override
            public long createSurface(VkInstance instance) {
                return 0L;
            }

            @Override
            public int getWidth() {
                return width;
            }

            @Override
            public int getHeight() {
                return height;
            }

            @Override
            public boolean isVSync() {
                return false;
            }
        };
    }
}
