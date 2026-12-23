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

import com.jme3.renderer.RendererException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.vma.VmaAllocatorCreateInfo;
import org.lwjgl.util.vma.VmaVulkanFunctions;
import org.lwjgl.vulkan.VK;
import org.lwjgl.vulkan.VkApplicationInfo;
import org.lwjgl.vulkan.VkDebugUtilsMessengerCallbackDataEXT;
import org.lwjgl.vulkan.VkDebugUtilsMessengerCallbackEXT;
import org.lwjgl.vulkan.VkDebugUtilsMessengerCreateInfoEXT;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBindingFlagsCreateInfo;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkDeviceCreateInfo;
import org.lwjgl.vulkan.VkDeviceQueueCreateInfo;
import org.lwjgl.vulkan.VkExtensionProperties;
import org.lwjgl.vulkan.VkFormatProperties;
import org.lwjgl.vulkan.VkImageFormatProperties;
import org.lwjgl.vulkan.VkInstance;
import org.lwjgl.vulkan.VkInstanceCreateInfo;
import org.lwjgl.vulkan.VkLayerProperties;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceAccelerationStructureFeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceAccelerationStructurePropertiesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceDepthClipControlFeaturesEXT;
import org.lwjgl.vulkan.VkPhysicalDeviceFeatures;
import org.lwjgl.vulkan.VkPhysicalDeviceFeatures2;
import org.lwjgl.vulkan.VkPhysicalDeviceMaintenance5FeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceMeshShaderFeaturesEXT;
import org.lwjgl.vulkan.VkPhysicalDeviceLimits;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties2;
import org.lwjgl.vulkan.VkPhysicalDeviceRayQueryFeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceRayTracingPipelineFeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceRayTracingPipelinePropertiesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceVertexAttributeDivisorFeaturesEXT;
import org.lwjgl.vulkan.VkPhysicalDeviceVulkan11Features;
import org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features;
import org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Properties;
import org.lwjgl.vulkan.VkPhysicalDeviceVulkan13Features;
import org.lwjgl.vulkan.VkQueue;
import org.lwjgl.vulkan.VkQueueFamilyProperties;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.util.vma.Vma.*;
import static org.lwjgl.vulkan.EXTMeshShader.VK_EXT_MESH_SHADER_EXTENSION_NAME;
import static org.lwjgl.vulkan.EXTDebugUtils.*;
import static org.lwjgl.vulkan.EXTDepthClipControl.VK_EXT_DEPTH_CLIP_CONTROL_EXTENSION_NAME;
import static org.lwjgl.vulkan.EXTVertexAttributeDivisor.VK_EXT_VERTEX_ATTRIBUTE_DIVISOR_EXTENSION_NAME;
import static org.lwjgl.vulkan.KHRAccelerationStructure.VK_KHR_ACCELERATION_STRUCTURE_EXTENSION_NAME;
import static org.lwjgl.vulkan.KHRDeferredHostOperations.VK_KHR_DEFERRED_HOST_OPERATIONS_EXTENSION_NAME;
import static org.lwjgl.vulkan.KHRPortabilityEnumeration.*;
import static org.lwjgl.vulkan.KHRMaintenance5.VK_KHR_MAINTENANCE_5_EXTENSION_NAME;
import static org.lwjgl.vulkan.KHRRayQuery.VK_KHR_RAY_QUERY_EXTENSION_NAME;
import static org.lwjgl.vulkan.KHRRayTracingPipeline.VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME;
import static org.lwjgl.vulkan.KHRSurface.*;
import static org.lwjgl.vulkan.KHRSwapchain.VK_KHR_SWAPCHAIN_EXTENSION_NAME;
import static org.lwjgl.vulkan.VK13.*;

/**
 * Owns the Vulkan instance, the logical device, its queue and the memory
 * allocator. Vulkan 1.3 is the minimum version.
 */
final class VulkanDevice {

    /** How deep hit shaders can trace further rays, if the device supports it. */
    private static final int RAY_RECURSION = 2;
    private static final Set<String> RAY_QUERY_EXTENSIONS = Set.of(
            VK_KHR_ACCELERATION_STRUCTURE_EXTENSION_NAME, VK_KHR_RAY_QUERY_EXTENSION_NAME,
            VK_KHR_DEFERRED_HOST_OPERATIONS_EXTENSION_NAME);
    private static final Logger logger = Logger.getLogger(VulkanDevice.class.getName());
    private static final String VALIDATION_LAYER = "VK_LAYER_KHRONOS_validation";
    /**
     * Set to true to convert the depth range in the shaders even when the
     * driver could do it. Meant for testing that path.
     */
    private static final boolean FORCE_SHADER_DEPTH_CLIP
            = Boolean.getBoolean("jme.vulkan.shaderDepthClip");

    /**
     * Set to false to ignore that the device supports ray tracing. Meant for
     * testing how an application looks without it.
     */
    private static final boolean ALLOW_RAY_TRACING
            = !"false".equals(System.getProperty("jme.vulkan.rayTracing"));

    final VkInstance instance;
    final VkPhysicalDevice physicalDevice;
    final VkDevice device;
    final VkQueue queue;
    final int queueFamily;
    final long allocator;
    /** The presentation surface, or 0 when rendering without a window. */
    final long surface;

    /** Whether the viewport can use the OpenGL depth range of -1 to 1. */
    final boolean depthClipControl;
    final boolean vertexAttributeDivisor;
    final boolean debugUtils;
    /** Whether shaders can trace rays with ray queries. */
    final boolean rayQuery;
    final boolean rayTracingPipeline;
    final boolean meshShader;
    /** The size of the handle of a group of shaders in a ray tracing pipeline, in bytes. */
    final int shaderGroupHandleSize;
    final int shaderGroupHandleAlignment;
    final int shaderGroupBaseAlignment;
    final int maxRayRecursion;
    final boolean bindlessTextures;
    final int maxTextureTableSize;
    /** The layout of the descriptor set of all texture tables, or 0 if they are not supported. */
    final long textureTableLayout;

    final boolean wideLines;
    final boolean fillModeNonSolid;
    final boolean samplerAnisotropy;
    final boolean independentBlend;
    final boolean geometryShader;
    final boolean tessellationShader;
    final boolean textureCompressionBC;
    final boolean textureCompressionETC2;
    final boolean textureCompressionASTC;

    final String deviceName;
    final int apiVersion;
    final int driverVersion;
    final int vendorId;
    /** Changes whenever pipelines that the driver compiled before can't be used any more. */
    final String pipelineCacheId;

    // Limits, copied so that no native structure has to be kept.
    final int maxImageDimension2D;
    final int maxImageDimensionCube;
    final int maxVertexInputAttributes;
    final int maxPerStageDescriptorSamplers;
    final int maxPerStageDescriptorStorageBuffers;
    final int maxPerStageDescriptorUniformBuffers;
    final int maxColorAttachments;
    final int maxUniformBufferRange;
    final int maxStorageBufferRange;
    final int colorSampleCounts;
    final int depthSampleCounts;
    final float maxSamplerAnisotropy;
    final float maxSamplerLodBias;
    final float maxLineWidth;
    final float timestampPeriod;
    final int uniformAlignment;
    final int storageAlignment;
    final int scratchAlignment;
    /** The most objects in one ray tracing scene. */
    final int maxInstanceCount;

    private final long debugMessenger;
    private final VkDebugUtilsMessengerCallbackEXT debugCallback;
    private final VkFormatProperties[] formatProperties = new VkFormatProperties[256];
    private final Map<Integer, Integer> sampleCounts = new HashMap<>();
    private long lastId;

    VulkanDevice(VulkanSurface window, boolean debug) {
        // Releases what was created when a later step fails.
        Deque<Runnable> undo = new ArrayDeque<>();
        try (MemoryStack stack = stackPush()) {
            if (VK.getInstanceVersionSupported() < VK_API_VERSION_1_3) {
                throw new RendererException("Vulkan 1.3 is required, but the Vulkan loader is older.");
            }

            Set<String> available = instanceExtensions(stack);
            Set<String> extensions = new HashSet<>(window.getRequiredExtensions());
            debugUtils = debug && available.contains(VK_EXT_DEBUG_UTILS_EXTENSION_NAME);
            if (debugUtils) {
                extensions.add(VK_EXT_DEBUG_UTILS_EXTENSION_NAME);
            }
            boolean portability = available.contains(VK_KHR_PORTABILITY_ENUMERATION_EXTENSION_NAME);
            if (portability) {
                extensions.add(VK_KHR_PORTABILITY_ENUMERATION_EXTENSION_NAME);
            }
            boolean validation = debug && hasValidationLayer(stack);
            if (debug && !validation) {
                logger.log(Level.WARNING, "{0} is not installed, Vulkan calls are not validated.",
                        VALIDATION_LAYER);
            }

            VkInstanceCreateInfo instanceInfo = VkInstanceCreateInfo.calloc(stack).sType$Default()
                    .flags(portability ? VK_INSTANCE_CREATE_ENUMERATE_PORTABILITY_BIT_KHR : 0)
                    .pApplicationInfo(VkApplicationInfo.calloc(stack).sType$Default()
                            .pEngineName(stack.UTF8("jMonkeyEngine"))
                            .apiVersion(VK_API_VERSION_1_3))
                    .ppEnabledExtensionNames(pointers(stack, extensions))
                    .ppEnabledLayerNames(validation ? stack.pointers(stack.UTF8(VALIDATION_LAYER)) : null);
            PointerBuffer pp = stack.mallocPointer(1);
            check(vkCreateInstance(instanceInfo, null, pp), "create the Vulkan instance");
            VkInstance created = new VkInstance(pp.get(0), instanceInfo);
            undo.push(() -> vkDestroyInstance(created, null));
            instance = created;

            if (debugUtils) {
                VkDebugUtilsMessengerCallbackEXT callback
                        = VkDebugUtilsMessengerCallbackEXT.create(VulkanDevice::onDebugMessage);
                undo.push(callback::free);
                debugCallback = callback;
                VkDebugUtilsMessengerCreateInfoEXT messengerInfo = VkDebugUtilsMessengerCreateInfoEXT
                        .calloc(stack).sType$Default()
                        .messageSeverity(VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT
                                | VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT)
                        .messageType(VK_DEBUG_UTILS_MESSAGE_TYPE_VALIDATION_BIT_EXT
                                | VK_DEBUG_UTILS_MESSAGE_TYPE_GENERAL_BIT_EXT)
                        .pfnUserCallback(debugCallback);
                LongBuffer lp = stack.mallocLong(1);
                check(vkCreateDebugUtilsMessengerEXT(instance, messengerInfo, null, lp),
                        "create the debug messenger");
                long messenger = lp.get(0);
                undo.push(() -> vkDestroyDebugUtilsMessengerEXT(created, messenger, null));
                debugMessenger = messenger;
            } else {
                debugCallback = null;
                debugMessenger = 0L;
            }

            long windowSurface = window.createSurface(instance);
            if (windowSurface != 0L) {
                undo.push(() -> vkDestroySurfaceKHR(created, windowSurface, null));
            }
            surface = windowSurface;
            int[] family = new int[1];
            physicalDevice = choosePhysicalDevice(stack, family);
            queueFamily = family[0];

            VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.calloc(stack);
            vkGetPhysicalDeviceProperties(physicalDevice, properties);
            deviceName = properties.deviceNameString();
            apiVersion = properties.apiVersion();
            driverVersion = properties.driverVersion();
            vendorId = properties.vendorID();
            StringBuilder cacheId = new StringBuilder(Integer.toHexString(vendorId)).append('-')
                    .append(Integer.toHexString(properties.deviceID())).append('-')
                    .append(Integer.toHexString(driverVersion)).append('-');
            for (int i = 0; i < VK_UUID_SIZE; i++) {
                cacheId.append(String.format("%02x", properties.pipelineCacheUUID(i)));
            }
            pipelineCacheId = cacheId.toString();
            VkPhysicalDeviceLimits limits = properties.limits();
            maxImageDimension2D = limits.maxImageDimension2D();
            maxImageDimensionCube = limits.maxImageDimensionCube();
            maxVertexInputAttributes = limits.maxVertexInputAttributes();
            maxPerStageDescriptorSamplers = clampUnsigned(limits.maxPerStageDescriptorSampledImages());
            maxPerStageDescriptorStorageBuffers
                    = clampUnsigned(limits.maxPerStageDescriptorStorageBuffers());
            maxPerStageDescriptorUniformBuffers
                    = clampUnsigned(limits.maxPerStageDescriptorUniformBuffers());
            maxColorAttachments = limits.maxColorAttachments();
            maxUniformBufferRange = clampUnsigned(limits.maxUniformBufferRange());
            maxStorageBufferRange = clampUnsigned(limits.maxStorageBufferRange());
            colorSampleCounts = limits.framebufferColorSampleCounts()
                    & limits.sampledImageColorSampleCounts();
            depthSampleCounts = limits.framebufferDepthSampleCounts()
                    & limits.sampledImageDepthSampleCounts();
            maxSamplerAnisotropy = limits.maxSamplerAnisotropy();
            maxSamplerLodBias = limits.maxSamplerLodBias();
            maxLineWidth = limits.lineWidthRange(1);
            timestampPeriod = limits.timestampPeriod();
            uniformAlignment = (int) limits.minUniformBufferOffsetAlignment();
            storageAlignment = (int) limits.minStorageBufferOffsetAlignment();

            // Device
            Set<String> deviceExtensions = deviceExtensions(stack, physicalDevice);
            Set<String> enabled = new HashSet<>();
            if (surface != 0L) {
                enabled.add(VK_KHR_SWAPCHAIN_EXTENSION_NAME);
            }
            if (deviceExtensions.contains("VK_KHR_portability_subset")) {
                enabled.add("VK_KHR_portability_subset");
            }

            VkPhysicalDeviceVulkan13Features has13
                    = VkPhysicalDeviceVulkan13Features.calloc(stack).sType$Default();
            VkPhysicalDeviceVulkan12Features has12
                    = VkPhysicalDeviceVulkan12Features.calloc(stack).sType$Default();
            VkPhysicalDeviceVulkan11Features has11
                    = VkPhysicalDeviceVulkan11Features.calloc(stack).sType$Default();
            VkPhysicalDeviceDepthClipControlFeaturesEXT hasClip
                    = VkPhysicalDeviceDepthClipControlFeaturesEXT.calloc(stack).sType$Default();
            VkPhysicalDeviceVertexAttributeDivisorFeaturesEXT hasDivisor
                    = VkPhysicalDeviceVertexAttributeDivisorFeaturesEXT.calloc(stack).sType$Default();
            VkPhysicalDeviceMaintenance5FeaturesKHR hasMaintenance5
                    = VkPhysicalDeviceMaintenance5FeaturesKHR.calloc(stack).sType$Default();
            VkPhysicalDeviceFeatures2 has = VkPhysicalDeviceFeatures2.calloc(stack).sType$Default()
                    .pNext(has13).pNext(has12).pNext(has11);
            if (deviceExtensions.contains(VK_EXT_DEPTH_CLIP_CONTROL_EXTENSION_NAME)) {
                has.pNext(hasClip);
            }
            if (deviceExtensions.contains(VK_EXT_VERTEX_ATTRIBUTE_DIVISOR_EXTENSION_NAME)) {
                has.pNext(hasDivisor);
            }
            if (deviceExtensions.contains(VK_KHR_MAINTENANCE_5_EXTENSION_NAME)) {
                has.pNext(hasMaintenance5);
            }
            boolean rayExtensions = ALLOW_RAY_TRACING && deviceExtensions.containsAll(RAY_QUERY_EXTENSIONS);
            VkPhysicalDeviceAccelerationStructureFeaturesKHR hasStructures
                    = VkPhysicalDeviceAccelerationStructureFeaturesKHR.calloc(stack).sType$Default();
            VkPhysicalDeviceRayQueryFeaturesKHR hasRayQuery
                    = VkPhysicalDeviceRayQueryFeaturesKHR.calloc(stack).sType$Default();
            if (rayExtensions) {
                has.pNext(hasStructures).pNext(hasRayQuery);
            }
            VkPhysicalDeviceRayTracingPipelineFeaturesKHR hasRayPipeline
                    = VkPhysicalDeviceRayTracingPipelineFeaturesKHR.calloc(stack).sType$Default();
            if (rayExtensions && deviceExtensions.contains(VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME)) {
                has.pNext(hasRayPipeline);
            }
            VkPhysicalDeviceMeshShaderFeaturesEXT hasMeshShader
                    = VkPhysicalDeviceMeshShaderFeaturesEXT.calloc(stack).sType$Default();
            if (deviceExtensions.contains(VK_EXT_MESH_SHADER_EXTENSION_NAME)) {
                has.pNext(hasMeshShader);
            }
            vkGetPhysicalDeviceFeatures2(physicalDevice, has);

            VkPhysicalDeviceFeatures f = has.features();
            wideLines = f.wideLines();
            fillModeNonSolid = f.fillModeNonSolid();
            samplerAnisotropy = f.samplerAnisotropy();
            independentBlend = f.independentBlend();
            geometryShader = f.geometryShader();
            tessellationShader = f.tessellationShader();
            textureCompressionBC = f.textureCompressionBC();
            textureCompressionETC2 = f.textureCompressionETC2();
            textureCompressionASTC = f.textureCompressionASTC_LDR();
            depthClipControl = hasClip.depthClipControl() && !FORCE_SHADER_DEPTH_CLIP;
            vertexAttributeDivisor = hasDivisor.vertexAttributeInstanceRateDivisor();
            rayQuery = hasRayQuery.rayQuery() && hasStructures.accelerationStructure()
                    && has12.bufferDeviceAddress();
            rayTracingPipeline = rayQuery && hasRayPipeline.rayTracingPipeline();
            // Their depth can't be converted.
            meshShader = hasMeshShader.meshShader() && hasMeshShader.taskShader() && depthClipControl;
            bindlessTextures = has12.runtimeDescriptorArray() && has12.descriptorBindingPartiallyBound()
                    && has12.descriptorBindingVariableDescriptorCount()
                    && has12.descriptorBindingSampledImageUpdateAfterBind()
                    && has12.descriptorBindingUpdateUnusedWhilePending()
                    && has12.shaderSampledImageArrayNonUniformIndexing();
            VkPhysicalDeviceVulkan12Properties limits12
                    = VkPhysicalDeviceVulkan12Properties.calloc(stack).sType$Default();
            vkGetPhysicalDeviceProperties2(physicalDevice, VkPhysicalDeviceProperties2.calloc(stack)
                    .sType$Default().pNext(limits12));
            // Some of the stage's textures are in other sets.
            maxTextureTableSize = Math.min(1 << 16, Math.min(
                    Math.min(clampUnsigned(limits12.maxDescriptorSetUpdateAfterBindSampledImages()),
                            clampUnsigned(limits12.maxDescriptorSetUpdateAfterBindSamplers())),
                    Math.min(clampUnsigned(limits12.maxPerStageDescriptorUpdateAfterBindSampledImages()),
                            Math.min(clampUnsigned(limits12.maxPerStageDescriptorUpdateAfterBindSamplers()),
                                    clampUnsigned(limits12.maxPerStageUpdateAfterBindResources())))) / 2);
            VkPhysicalDeviceAccelerationStructurePropertiesKHR structureLimits
                    = VkPhysicalDeviceAccelerationStructurePropertiesKHR.calloc(stack).sType$Default();
            if (rayQuery) {
                vkGetPhysicalDeviceProperties2(physicalDevice, VkPhysicalDeviceProperties2.calloc(stack)
                        .sType$Default().pNext(structureLimits));
            }
            VkPhysicalDeviceRayTracingPipelinePropertiesKHR pipelineLimits
                    = VkPhysicalDeviceRayTracingPipelinePropertiesKHR.calloc(stack).sType$Default();
            if (rayTracingPipeline) {
                vkGetPhysicalDeviceProperties2(physicalDevice, VkPhysicalDeviceProperties2.calloc(stack)
                        .sType$Default().pNext(pipelineLimits));
            }
            shaderGroupHandleSize = pipelineLimits.shaderGroupHandleSize();
            shaderGroupHandleAlignment = pipelineLimits.shaderGroupHandleAlignment();
            shaderGroupBaseAlignment = pipelineLimits.shaderGroupBaseAlignment();
            maxRayRecursion = Math.min(RAY_RECURSION, pipelineLimits.maxRayRecursionDepth());
            scratchAlignment = Math.max(1, structureLimits.minAccelerationStructureScratchOffsetAlignment());
            maxInstanceCount = (int) Math.min(Integer.MAX_VALUE, structureLimits.maxInstanceCount() & Long.MAX_VALUE);

            VkPhysicalDeviceVulkan13Features use13
                    = VkPhysicalDeviceVulkan13Features.calloc(stack).sType$Default()
                            .dynamicRendering(true).synchronization2(true)
                            .shaderDemoteToHelperInvocation(has13.shaderDemoteToHelperInvocation())
                            .maintenance4(has13.maintenance4());
            VkPhysicalDeviceVulkan12Features use12
                    = VkPhysicalDeviceVulkan12Features.calloc(stack).sType$Default()
                            .timelineSemaphore(true).hostQueryReset(true)
                            .scalarBlockLayout(has12.scalarBlockLayout())
                            .bufferDeviceAddress(has12.bufferDeviceAddress())
                            .samplerFilterMinmax(has12.samplerFilterMinmax())
                            .descriptorIndexing(has12.descriptorIndexing())
                            .runtimeDescriptorArray(bindlessTextures)
                            .descriptorBindingPartiallyBound(bindlessTextures)
                            .descriptorBindingVariableDescriptorCount(bindlessTextures)
                            .descriptorBindingSampledImageUpdateAfterBind(bindlessTextures)
                            .descriptorBindingUpdateUnusedWhilePending(bindlessTextures)
                            .shaderSampledImageArrayNonUniformIndexing(bindlessTextures);
            VkPhysicalDeviceVulkan11Features use11
                    = VkPhysicalDeviceVulkan11Features.calloc(stack).sType$Default()
                            .shaderDrawParameters(has11.shaderDrawParameters())
                            .multiview(has11.multiview());
            VkPhysicalDeviceFeatures2 use = VkPhysicalDeviceFeatures2.calloc(stack).sType$Default()
                    .pNext(use13).pNext(use12).pNext(use11);
            use.features()
                    .wideLines(wideLines).fillModeNonSolid(fillModeNonSolid)
                    .samplerAnisotropy(samplerAnisotropy).independentBlend(independentBlend)
                    .geometryShader(geometryShader).tessellationShader(tessellationShader)
                    .textureCompressionBC(textureCompressionBC)
                    .textureCompressionETC2(textureCompressionETC2)
                    .textureCompressionASTC_LDR(textureCompressionASTC)
                    .largePoints(f.largePoints())
                    .sampleRateShading(f.sampleRateShading())
                    .depthClamp(f.depthClamp())
                    .imageCubeArray(f.imageCubeArray())
                    .fullDrawIndexUint32(f.fullDrawIndexUint32())
                    .multiDrawIndirect(f.multiDrawIndirect())
                    .shaderClipDistance(f.shaderClipDistance())
                    .shaderCullDistance(f.shaderCullDistance())
                    .shaderInt64(f.shaderInt64())
                    .shaderImageGatherExtended(f.shaderImageGatherExtended())
                    .shaderStorageImageExtendedFormats(f.shaderStorageImageExtendedFormats())
                    .shaderStorageImageReadWithoutFormat(f.shaderStorageImageReadWithoutFormat())
                    .shaderStorageImageWriteWithoutFormat(f.shaderStorageImageWriteWithoutFormat())
                    .shaderTessellationAndGeometryPointSize(f.shaderTessellationAndGeometryPointSize())
                    .fragmentStoresAndAtomics(f.fragmentStoresAndAtomics())
                    .vertexPipelineStoresAndAtomics(f.vertexPipelineStoresAndAtomics());
            if (depthClipControl) {
                enabled.add(VK_EXT_DEPTH_CLIP_CONTROL_EXTENSION_NAME);
                use.pNext(hasClip.pNext(0L));
            }
            if (vertexAttributeDivisor) {
                enabled.add(VK_EXT_VERTEX_ATTRIBUTE_DIVISOR_EXTENSION_NAME);
                use.pNext(hasDivisor.pNext(0L));
            }
            if (hasMaintenance5.maintenance5()) {
                // Points have a size of one if a shader doesn't set it, as in OpenGL.
                enabled.add(VK_KHR_MAINTENANCE_5_EXTENSION_NAME);
                use.pNext(hasMaintenance5.pNext(0L));
            }
            if (rayQuery) {
                enabled.addAll(RAY_QUERY_EXTENSIONS);
                use.pNext(VkPhysicalDeviceAccelerationStructureFeaturesKHR.calloc(stack).sType$Default()
                        .accelerationStructure(true));
                use.pNext(VkPhysicalDeviceRayQueryFeaturesKHR.calloc(stack).sType$Default().rayQuery(true));
            }
            if (meshShader) {
                enabled.add(VK_EXT_MESH_SHADER_EXTENSION_NAME);
                use.pNext(VkPhysicalDeviceMeshShaderFeaturesEXT.calloc(stack).sType$Default()
                        .meshShader(true).taskShader(true));
            }
            if (rayTracingPipeline) {
                enabled.add(VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME);
                use.pNext(VkPhysicalDeviceRayTracingPipelineFeaturesKHR.calloc(stack).sType$Default()
                        .rayTracingPipeline(true));
            }

            VkDeviceCreateInfo deviceInfo = VkDeviceCreateInfo.calloc(stack).sType$Default()
                    .pNext(use.address()) // the typed method would drop the rest of the chain
                    .pQueueCreateInfos(VkDeviceQueueCreateInfo.calloc(1, stack).sType$Default()
                            .queueFamilyIndex(queueFamily)
                            .pQueuePriorities(stack.floats(1f)))
                    .ppEnabledExtensionNames(pointers(stack, enabled));
            check(vkCreateDevice(physicalDevice, deviceInfo, null, pp), "create the Vulkan device");
            VkDevice createdDevice = new VkDevice(pp.get(0), physicalDevice, deviceInfo, VK_API_VERSION_1_3);
            undo.push(() -> vkDestroyDevice(createdDevice, null));
            device = createdDevice;
            vkGetDeviceQueue(device, queueFamily, 0, pp);
            queue = new VkQueue(pp.get(0), device);

            VmaAllocatorCreateInfo allocatorInfo = VmaAllocatorCreateInfo.calloc(stack)
                    .instance(instance).physicalDevice(physicalDevice).device(device)
                    .vulkanApiVersion(VK_API_VERSION_1_3)
                    .flags(has12.bufferDeviceAddress() ? VMA_ALLOCATOR_CREATE_BUFFER_DEVICE_ADDRESS_BIT : 0)
                    .pVulkanFunctions(VmaVulkanFunctions.calloc(stack).set(instance, device));
            check(vmaCreateAllocator(allocatorInfo, pp), "create the memory allocator");
            allocator = pp.get(0);
            textureTableLayout = bindlessTextures ? createTextureTableLayout(stack) : VK_NULL_HANDLE;
        } catch (RuntimeException | Error exception) {
            undo.forEach(Runnable::run);
            throw exception;
        }
    }

    /** @return a number for a new object that no other object of this device has or had */
    long nextId() {
        return ++lastId;
    }

    private long createTextureTableLayout(MemoryStack stack) {
        VkDescriptorSetLayoutBinding.Buffer binding = VkDescriptorSetLayoutBinding.calloc(1, stack)
                .descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).descriptorCount(maxTextureTableSize)
                .stageFlags(VK_SHADER_STAGE_ALL);
        VkDescriptorSetLayoutBindingFlagsCreateInfo flags = VkDescriptorSetLayoutBindingFlagsCreateInfo
                .calloc(stack).sType$Default().bindingCount(1)
                .pBindingFlags(stack.ints(VK_DESCRIPTOR_BINDING_UPDATE_AFTER_BIND_BIT
                        | VK_DESCRIPTOR_BINDING_UPDATE_UNUSED_WHILE_PENDING_BIT
                        | VK_DESCRIPTOR_BINDING_PARTIALLY_BOUND_BIT
                        | VK_DESCRIPTOR_BINDING_VARIABLE_DESCRIPTOR_COUNT_BIT));
        LongBuffer layout = stack.mallocLong(1);
        check(vkCreateDescriptorSetLayout(device, VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default()
                .pNext(flags).flags(VK_DESCRIPTOR_SET_LAYOUT_CREATE_UPDATE_AFTER_BIND_POOL_BIT)
                .pBindings(binding), null, layout), "create the layout of texture tables");
        return layout.get(0);
    }

    private static int clampUnsigned(int value) {
        return value < 0 ? Integer.MAX_VALUE : value;
    }

    private static int onDebugMessage(int severity, int types, long data, long userData) {
        String message = VkDebugUtilsMessengerCallbackDataEXT.create(data).pMessageString();
        boolean error = (severity & VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT) != 0;
        logger.log(error ? Level.SEVERE : Level.WARNING, "Vulkan: {0}", message);
        return VK_FALSE;
    }

    private static PointerBuffer pointers(MemoryStack stack, Set<String> names) {
        PointerBuffer result = stack.mallocPointer(names.size());
        for (String name : names) {
            result.put(stack.UTF8(name));
        }
        return result.flip();
    }

    private static Set<String> instanceExtensions(MemoryStack stack) {
        IntBuffer count = stack.mallocInt(1);
        check(vkEnumerateInstanceExtensionProperties((ByteBuffer) null, count, null),
                "list instance extensions");
        VkExtensionProperties.Buffer list = VkExtensionProperties.calloc(count.get(0));
        try {
            check(vkEnumerateInstanceExtensionProperties((ByteBuffer) null, count, list),
                    "list instance extensions");
            return names(list);
        } finally {
            list.free();
        }
    }

    private static Set<String> deviceExtensions(MemoryStack stack, VkPhysicalDevice device) {
        IntBuffer count = stack.mallocInt(1);
        check(vkEnumerateDeviceExtensionProperties(device, (ByteBuffer) null, count, null),
                "list device extensions");
        VkExtensionProperties.Buffer list = VkExtensionProperties.calloc(count.get(0));
        try {
            check(vkEnumerateDeviceExtensionProperties(device, (ByteBuffer) null, count, list),
                    "list device extensions");
            return names(list);
        } finally {
            list.free();
        }
    }

    private static Set<String> names(VkExtensionProperties.Buffer list) {
        Set<String> result = new HashSet<>();
        for (int i = 0; i < list.capacity(); i++) {
            result.add(list.get(i).extensionNameString());
        }
        return result;
    }

    private static boolean hasValidationLayer(MemoryStack stack) {
        IntBuffer count = stack.mallocInt(1);
        check(vkEnumerateInstanceLayerProperties(count, null), "list layers");
        VkLayerProperties.Buffer list = VkLayerProperties.calloc(count.get(0));
        try {
            check(vkEnumerateInstanceLayerProperties(count, list), "list layers");
            for (int i = 0; i < count.get(0); i++) {
                if (VALIDATION_LAYER.equals(list.get(i).layerNameString())) {
                    return true;
                }
            }
            return false;
        } finally {
            list.free();
        }
    }

    private VkPhysicalDevice choosePhysicalDevice(MemoryStack stack, int[] family) {
        IntBuffer count = stack.mallocInt(1);
        check(vkEnumeratePhysicalDevices(instance, count, null), "list Vulkan devices");
        PointerBuffer devices = stack.mallocPointer(count.get(0));
        check(vkEnumeratePhysicalDevices(instance, count, devices), "list Vulkan devices");

        VkPhysicalDevice best = null;
        int bestScore = -1;
        StringBuilder rejected = new StringBuilder();
        VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.calloc(stack);
        for (int i = 0; i < devices.capacity(); i++) {
            VkPhysicalDevice candidate = new VkPhysicalDevice(devices.get(i), instance);
            vkGetPhysicalDeviceProperties(candidate, properties);
            int queueIndex = findQueueFamily(stack, candidate);
            String problem = properties.apiVersion() < VK_API_VERSION_1_3 ? "too old"
                    : queueIndex < 0 ? "can't draw to this window" : missingFeature(candidate);
            if (problem != null) {
                rejected.append("\n * ").append(properties.deviceNameString()).append(", Vulkan ")
                        .append(versionString(properties.apiVersion())).append(": ").append(problem);
                continue;
            }
            int score;
            switch (properties.deviceType()) {
                case VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU:
                    score = 4;
                    break;
                case VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU:
                    score = 3;
                    break;
                case VK_PHYSICAL_DEVICE_TYPE_VIRTUAL_GPU:
                    score = 2;
                    break;
                default:
                    score = 1;
            }
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
                family[0] = queueIndex;
            }
        }
        if (best == null) {
            throw new RendererException("No graphics device supports Vulkan 1.3 and this window."
                    + (rejected.length() > 0 ? " Rejected devices:" + rejected : ""));
        }
        return best;
    }

    /** @return the name of something required that a device with Vulkan 1.3 doesn't have, or null */
    private String missingFeature(VkPhysicalDevice candidate) {
        try (MemoryStack stack = stackPush()) {
            if (surface != 0L && !deviceExtensions(stack, candidate).contains(VK_KHR_SWAPCHAIN_EXTENSION_NAME)) {
                return VK_KHR_SWAPCHAIN_EXTENSION_NAME;
            }
            VkPhysicalDeviceVulkan13Features has13
                    = VkPhysicalDeviceVulkan13Features.calloc(stack).sType$Default();
            VkPhysicalDeviceVulkan12Features has12
                    = VkPhysicalDeviceVulkan12Features.calloc(stack).sType$Default();
            vkGetPhysicalDeviceFeatures2(candidate, VkPhysicalDeviceFeatures2.calloc(stack).sType$Default()
                    .pNext(has13).pNext(has12));
            return !has13.dynamicRendering() ? "dynamicRendering" : !has13.synchronization2() ? "synchronization2"
                    : !has12.timelineSemaphore() ? "timelineSemaphore"
                    : !has12.hostQueryReset() ? "hostQueryReset" : null;
        }
    }

    private int findQueueFamily(MemoryStack outer, VkPhysicalDevice candidate) {
        try (MemoryStack stack = outer.push()) {
            IntBuffer count = stack.mallocInt(1);
            vkGetPhysicalDeviceQueueFamilyProperties(candidate, count, null);
            VkQueueFamilyProperties.Buffer families
                    = VkQueueFamilyProperties.malloc(count.get(0), stack);
            vkGetPhysicalDeviceQueueFamilyProperties(candidate, count, families);
            IntBuffer supported = stack.mallocInt(1);
            int required = VK_QUEUE_GRAPHICS_BIT | VK_QUEUE_COMPUTE_BIT;
            for (int i = 0; i < families.capacity(); i++) {
                if ((families.get(i).queueFlags() & required) != required) {
                    continue;
                }
                if (surface != 0L) {
                    check(vkGetPhysicalDeviceSurfaceSupportKHR(candidate, i, surface, supported),
                            "query presentation support");
                    if (supported.get(0) != VK_TRUE) {
                        continue;
                    }
                }
                return i;
            }
            return -1;
        }
    }

    /**
     * @param format a core VkFormat
     * @return its VkFormatFeatureFlags for optimally tiled images
     */
    int imageFeatures(int format) {
        return properties(format).optimalTilingFeatures();
    }

    boolean supportsImage(int format, int features) {
        return (imageFeatures(format) & features) == features;
    }

    boolean supportsVertexFormat(int format) {
        return (properties(format).bufferFeatures() & VK_FORMAT_FEATURE_VERTEX_BUFFER_BIT) != 0;
    }

    /** @return the numbers of samples that images of a format can have as an attachment, as VK_SAMPLE_COUNT_* */
    int sampleCounts(VulkanFormat format) {
        return sampleCounts.computeIfAbsent(format.linearFormat, key -> {
            int usage = VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT
                    | (format.isDepth() ? VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT
                            : VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT);
            try (MemoryStack stack = stackPush()) {
                VkImageFormatProperties properties = VkImageFormatProperties.calloc(stack);
                int result = vkGetPhysicalDeviceImageFormatProperties(physicalDevice, format.linearFormat,
                        VK_IMAGE_TYPE_2D, VK_IMAGE_TILING_OPTIMAL, usage, 0, properties);
                return result == VK_SUCCESS ? properties.sampleCounts() : VK_SAMPLE_COUNT_1_BIT;
            }
        });
    }

    private VkFormatProperties properties(int format) {
        VkFormatProperties result = formatProperties[format];
        if (result == null) {
            result = VkFormatProperties.calloc();
            vkGetPhysicalDeviceFormatProperties(physicalDevice, format, result);
            formatProperties[format] = result;
        }
        return result;
    }

    static String versionString(int version) {
        return VK_API_VERSION_MAJOR(version) + "." + VK_API_VERSION_MINOR(version)
                + "." + VK_API_VERSION_PATCH(version);
    }

    static void check(int result, String action) {
        if (result < 0) {
            throw new RendererException("Unable to " + action + ": " + errorName(result));
        }
    }

    private static String errorName(int result) {
        switch (result) {
            case VK_ERROR_OUT_OF_HOST_MEMORY:
                return "out of host memory";
            case VK_ERROR_OUT_OF_DEVICE_MEMORY:
                return "out of device memory";
            case VK_ERROR_INITIALIZATION_FAILED:
                return "initialization failed";
            case VK_ERROR_DEVICE_LOST:
                return "device lost";
            case VK_ERROR_LAYER_NOT_PRESENT:
                return "layer not present";
            case VK_ERROR_EXTENSION_NOT_PRESENT:
                return "extension not present";
            case VK_ERROR_FEATURE_NOT_PRESENT:
                return "feature not present";
            case VK_ERROR_INCOMPATIBLE_DRIVER:
                return "incompatible driver";
            case VK_ERROR_FORMAT_NOT_SUPPORTED:
                return "format not supported";
            case VK_ERROR_OUT_OF_POOL_MEMORY:
                return "out of pool memory";
            case VK_ERROR_SURFACE_LOST_KHR:
                return "surface lost";
            default:
                return "VkResult " + result;
        }
    }

    void waitIdle() {
        vkDeviceWaitIdle(device);
    }

    void destroy() {
        for (int i = 0; i < formatProperties.length; i++) {
            if (formatProperties[i] != null) {
                formatProperties[i].free();
                formatProperties[i] = null;
            }
        }
        if (textureTableLayout != VK_NULL_HANDLE) {
            vkDestroyDescriptorSetLayout(device, textureTableLayout, null);
        }
        vmaDestroyAllocator(allocator);
        vkDestroyDevice(device, null);
        if (surface != 0L) {
            vkDestroySurfaceKHR(instance, surface, null);
        }
        if (debugMessenger != MemoryUtil.NULL) {
            vkDestroyDebugUtilsMessengerEXT(instance, debugMessenger, null);
            debugCallback.free();
        }
        vkDestroyInstance(instance, null);
    }
}
