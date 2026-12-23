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

import com.jme3.math.Matrix4f;
import com.jme3.raytracing.RayTracingMesh;
import com.jme3.raytracing.RayTracingScene;
import com.jme3.renderer.RendererException;
import java.nio.LongBuffer;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkAccelerationStructureBuildGeometryInfoKHR;
import org.lwjgl.vulkan.VkAccelerationStructureBuildRangeInfoKHR;
import org.lwjgl.vulkan.VkAccelerationStructureBuildSizesInfoKHR;
import org.lwjgl.vulkan.VkAccelerationStructureCreateInfoKHR;
import org.lwjgl.vulkan.VkAccelerationStructureDeviceAddressInfoKHR;
import org.lwjgl.vulkan.VkAccelerationStructureGeometryKHR;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRAccelerationStructure.*;
import static org.lwjgl.vulkan.KHRSynchronization2.*;
import static org.lwjgl.vulkan.VK13.*;

/**
 * Builds the acceleration structures for ray tracing: one for each mesh, and one
 * for each scene, which refers to those of its meshes.
 * <p>
 * All methods that record commands expect that no render pass is active, and that
 * the contents of the input buffers are visible to all commands.
 */
final class VulkanRayTracing {

    private static final int INSTANCE_SIZE = 64;
    /** How often a deforming structure is updated before it is built again, to keep rays fast. */
    private static final int MAX_UPDATES = 64;
    private static final long SCRATCH_SIZE = 16 << 20;

    /** What a mesh structure is built from. New contents come with a new content id, or are announced. */
    static final class Triangles {
        VulkanBuffer vertices;
        private long verticesId;
        int vertexOffset;
        int vertexStride;
        int vertexCount;
        /** Null if every three vertices form a triangle. */
        VulkanBuffer indices;
        private long indicesId;
        int indexType;
        int triangleCount;

        private boolean hasSameTopology(Triangles other) {
            return vertexCount == other.vertexCount && triangleCount == other.triangleCount
                    && indicesId == other.indicesId && indexType == other.indexType;
        }

        boolean isSame(Triangles other) {
            return hasSameTopology(other) && verticesId == other.verticesId && vertexOffset == other.vertexOffset
                    && vertexStride == other.vertexStride;
        }

        void setBuffers(VulkanBuffer vertices, VulkanBuffer indices) {
            this.vertices = vertices;
            this.indices = indices;
            verticesId = vertices.contentId;
            indicesId = indices == null ? 0L : indices.contentId;
        }

        /** Copies what is needed to compare. The buffers may be reused for something else. */
        private void remember(Triangles other) {
            verticesId = other.verticesId;
            vertexOffset = other.vertexOffset;
            vertexStride = other.vertexStride;
            vertexCount = other.vertexCount;
            indicesId = other.indicesId;
            indexType = other.indexType;
            triangleCount = other.triangleCount;
        }
    }

    /** An acceleration structure and its memory. */
    static final class Structure {
        /** A number that is never reused, unlike the handle. */
        final long id;
        long handle;
        long address;
        VulkanBuffer buffer;
        /** For meshes, what it was built from last. */
        final Triangles triangles = new Triangles();
        private boolean deforming;
        private int updates;
        /** Increases with every build. */
        private long version;
        /** For scenes, the different meshes in it, their structures, and which version of them. */
        private RayTracingMesh[] meshes = {};
        private Structure[] meshStructures = {};
        private long[] meshVersions = {};

        private Structure(long id) {
            this.id = id;
        }
    }

    private final VulkanDevice device;
    private final VulkanCommands commands;
    private VulkanBuffer scratch;
    private long scratchUsed;
    private Structure empty;
    private long builds;

    VulkanRayTracing(VulkanDevice device, VulkanCommands commands) {
        this.device = device;
        this.commands = commands;
    }

    /** Waits until earlier frames and commands have stopped using the structures that will be built. */
    void beginBuilds() {
        commands.memoryBarrier(commands.main(),
                VulkanCommands.ALL_SHADERS | VK_PIPELINE_STAGE_2_ACCELERATION_STRUCTURE_BUILD_BIT_KHR,
                VK_ACCESS_2_ACCELERATION_STRUCTURE_WRITE_BIT_KHR,
                VK_PIPELINE_STAGE_2_ACCELERATION_STRUCTURE_BUILD_BIT_KHR,
                VK_ACCESS_2_ACCELERATION_STRUCTURE_READ_BIT_KHR
                | VK_ACCESS_2_ACCELERATION_STRUCTURE_WRITE_BIT_KHR);
        scratchUsed = 0;
    }

    /** Makes finished builds available to other builds, and their scratch memory to the next ones. */
    void finishBuilds() {
        commands.memoryBarrier(commands.main(),
                VK_PIPELINE_STAGE_2_ACCELERATION_STRUCTURE_BUILD_BIT_KHR,
                VK_ACCESS_2_ACCELERATION_STRUCTURE_WRITE_BIT_KHR,
                VK_PIPELINE_STAGE_2_ACCELERATION_STRUCTURE_BUILD_BIT_KHR,
                VK_ACCESS_2_ACCELERATION_STRUCTURE_READ_BIT_KHR
                | VK_ACCESS_2_ACCELERATION_STRUCTURE_WRITE_BIT_KHR);
        scratchUsed = 0;
    }

    /** Lets shaders trace rays in the scenes that were built. */
    void endBuilds() {
        commands.memoryBarrier(commands.main(),
                VK_PIPELINE_STAGE_2_ACCELERATION_STRUCTURE_BUILD_BIT_KHR,
                VK_ACCESS_2_ACCELERATION_STRUCTURE_WRITE_BIT_KHR,
                VulkanCommands.ALL_SHADERS, VK_ACCESS_2_ACCELERATION_STRUCTURE_READ_BIT_KHR);
    }

    /**
     * Records building or updating the structure of a mesh.
     *
     * @param old the current structure, or null
     * @param source the triangles, at least one
     * @param deforming true if the positions change often
     * @return the structure to use from now on, which may be the old one
     */
    Structure buildMesh(Structure old, Triangles source, boolean deforming) {
        try (MemoryStack stack = stackPush()) {
            VkAccelerationStructureGeometryKHR.Buffer geometry
                    = VkAccelerationStructureGeometryKHR.calloc(1, stack).sType$Default()
                            .geometryType(VK_GEOMETRY_TYPE_TRIANGLES_KHR)
                            // The instances decide which hits are opaque, by overriding this.
                            .flags(VK_GEOMETRY_NO_DUPLICATE_ANY_HIT_INVOCATION_BIT_KHR);
            geometry.geometry().triangles().sType$Default()
                    .vertexFormat(VK_FORMAT_R32G32B32_SFLOAT)
                    .vertexStride(source.vertexStride)
                    .maxVertex(source.vertexCount - 1)
                    .indexType(source.indices == null ? VK_INDEX_TYPE_NONE_KHR : source.indexType);
            geometry.geometry().triangles().vertexData().deviceAddress(source.vertices.deviceAddress() + source.vertexOffset);
            geometry.geometry().triangles().indexData().deviceAddress(
                    source.indices == null ? 0L : source.indices.deviceAddress());

            boolean update = old != null && deforming && old.deforming && old.updates < MAX_UPDATES
                    && old.triangles.hasSameTopology(source);
            int flags = deforming ? VK_BUILD_ACCELERATION_STRUCTURE_PREFER_FAST_BUILD_BIT_KHR
                    | VK_BUILD_ACCELERATION_STRUCTURE_ALLOW_UPDATE_BIT_KHR
                    : VK_BUILD_ACCELERATION_STRUCTURE_PREFER_FAST_TRACE_BIT_KHR;
            Structure result = build(stack, old, VK_ACCELERATION_STRUCTURE_TYPE_BOTTOM_LEVEL_KHR, geometry,
                    source.triangleCount, flags, update);
            result.version = ++builds;
            result.updates = update ? result.updates + 1 : 0;
            result.deforming = deforming;
            result.triangles.remember(source);
            return result;
        }
    }

    /**
     * Records building the structure of a scene. Those of its meshes must be finished.
     *
     * @param old the current structure, or null
     * @param instances the objects in the scene
     * @param meshes the structure of each instance, null for those without triangles
     * @return the structure to use from now on, which may be the old one
     */
    Structure buildScene(Structure old, List<RayTracingScene.Instance> instances, Structure[] meshes) {
        int count = instances.size();
        if (count > device.maxInstanceCount) {
            throw new RendererException(device.deviceName + " supports up to " + device.maxInstanceCount
                    + " instances in a ray tracing scene, not " + count);
        }
        long data = commands.allocate(Math.max(1, count) * (long) INSTANCE_SIZE, 16);
        long address = commands.chunk.buffer.deviceAddress() + commands.chunkOffset;
        for (int i = 0; i < count; i++) {
            writeInstance(data + i * (long) INSTANCE_SIZE, instances.get(i), meshes[i]);
        }
        try (MemoryStack stack = stackPush()) {
            VkAccelerationStructureGeometryKHR.Buffer geometry
                    = VkAccelerationStructureGeometryKHR.calloc(1, stack).sType$Default()
                            .geometryType(VK_GEOMETRY_TYPE_INSTANCES_KHR);
            geometry.geometry().instances().sType$Default().data().deviceAddress(address);
            Structure result = build(stack, old, VK_ACCELERATION_STRUCTURE_TYPE_TOP_LEVEL_KHR, geometry, count,
                    VK_BUILD_ACCELERATION_STRUCTURE_PREFER_FAST_TRACE_BIT_KHR, false);
            rememberMeshes(result, instances, meshes);
            return result;
        }
    }

    private static void rememberMeshes(Structure scene, List<RayTracingScene.Instance> instances,
            Structure[] structures) {
        Map<RayTracingMesh, Structure> different = new IdentityHashMap<>();
        for (int i = 0; i < structures.length; i++) {
            different.put(instances.get(i).getMesh(), structures[i]);
        }
        int count = different.size();
        scene.meshes = different.keySet().toArray(new RayTracingMesh[count]);
        scene.meshStructures = new Structure[count];
        scene.meshVersions = new long[count];
        for (int i = 0; i < count; i++) {
            Structure structure = different.get(scene.meshes[i]);
            scene.meshStructures[i] = structure;
            scene.meshVersions[i] = structure == null ? 0L : structure.version;
        }
    }

    /**
     * Tests whether a mesh of a scene is different from when the scene was built.
     *
     * @param isCurrent tells whether the structure of a mesh, which may be null, matches the mesh
     */
    static boolean hasChangedMeshes(Structure scene, BiPredicate<RayTracingMesh, Structure> isCurrent) {
        for (int i = 0; i < scene.meshes.length; i++) {
            Structure structure = scene.meshStructures[i];
            // Another scene with the same mesh may have built it again.
            if (structure != null && structure.version != scene.meshVersions[i]
                    || !isCurrent.test(scene.meshes[i], structure)) {
                return true;
            }
        }
        return false;
    }

    /** Writes a VkAccelerationStructureInstanceKHR, whose bit fields are awkward to set otherwise. */
    private static void writeInstance(long dst, RayTracingScene.Instance instance, Structure mesh) {
        Matrix4f m = instance.getTransform();
        MemoryUtil.memPutFloat(dst, m.m00);
        MemoryUtil.memPutFloat(dst + 4, m.m01);
        MemoryUtil.memPutFloat(dst + 8, m.m02);
        MemoryUtil.memPutFloat(dst + 12, m.m03);
        MemoryUtil.memPutFloat(dst + 16, m.m10);
        MemoryUtil.memPutFloat(dst + 20, m.m11);
        MemoryUtil.memPutFloat(dst + 24, m.m12);
        MemoryUtil.memPutFloat(dst + 28, m.m13);
        MemoryUtil.memPutFloat(dst + 32, m.m20);
        MemoryUtil.memPutFloat(dst + 36, m.m21);
        MemoryUtil.memPutFloat(dst + 40, m.m22);
        MemoryUtil.memPutFloat(dst + 44, m.m23);
        int flags = instance.isOpaque() ? VK_GEOMETRY_INSTANCE_FORCE_OPAQUE_BIT_KHR
                : VK_GEOMETRY_INSTANCE_FORCE_NO_OPAQUE_BIT_KHR;
        if (!instance.isFaceCulled()) {
            flags |= VK_GEOMETRY_INSTANCE_TRIANGLE_FACING_CULL_DISABLE_BIT_KHR;
        }
        MemoryUtil.memPutInt(dst + 48, instance.getCustomId() | instance.getMask() << 24);
        MemoryUtil.memPutInt(dst + 52, instance.getHitGroup() | flags << 24);
        // Without a structure the instance is inactive. Flattened ones have no inverse, which isn't allowed.
        boolean active = mesh != null && isInvertible(m);
        MemoryUtil.memPutLong(dst + 56, active ? mesh.address : 0L);
    }

    private static boolean isInvertible(Matrix4f m) {
        float determinant = m.m00 * (m.m11 * m.m22 - m.m12 * m.m21)
                - m.m01 * (m.m10 * m.m22 - m.m12 * m.m20)
                + m.m02 * (m.m10 * m.m21 - m.m11 * m.m20);
        return determinant != 0f && Math.abs(determinant) < Float.POSITIVE_INFINITY;
    }

    private Structure build(MemoryStack stack, Structure old, int type,
            VkAccelerationStructureGeometryKHR.Buffer geometry, int primitives, int flags, boolean update) {
        VkAccelerationStructureBuildGeometryInfoKHR.Buffer info
                = VkAccelerationStructureBuildGeometryInfoKHR.calloc(1, stack).sType$Default()
                        .type(type).flags(flags)
                        .mode(update ? VK_BUILD_ACCELERATION_STRUCTURE_MODE_UPDATE_KHR
                                : VK_BUILD_ACCELERATION_STRUCTURE_MODE_BUILD_KHR)
                        .geometryCount(1).pGeometries(geometry);
        VkAccelerationStructureBuildSizesInfoKHR sizes
                = VkAccelerationStructureBuildSizesInfoKHR.calloc(stack).sType$Default();
        vkGetAccelerationStructureBuildSizesKHR(device.device, VK_ACCELERATION_STRUCTURE_BUILD_TYPE_DEVICE_KHR,
                info.get(0), stack.ints(primitives), sizes);

        Structure result = old;
        if (!update && (old == null || old.buffer.size < sizes.accelerationStructureSize())) {
            // Scenes grow a bit more than needed, because objects are often added one by one.
            long size = sizes.accelerationStructureSize();
            result = create(stack, type, type == VK_ACCELERATION_STRUCTURE_TYPE_TOP_LEVEL_KHR
                    ? size + size / 2 : size);
            if (old != null) {
                destroyLater(old);
            }
        }
        info.dstAccelerationStructure(result.handle);
        if (update) {
            info.srcAccelerationStructure(result.handle);
        }
        info.scratchData().deviceAddress(allocateScratch(
                update ? sizes.updateScratchSize() : sizes.buildScratchSize()));
        VkAccelerationStructureBuildRangeInfoKHR.Buffer range
                = VkAccelerationStructureBuildRangeInfoKHR.calloc(1, stack).primitiveCount(primitives);
        PointerBuffer ranges = stack.pointers(range.address());
        vkCmdBuildAccelerationStructuresKHR(commands.main(), info, ranges);
        return result;
    }

    private Structure create(MemoryStack stack, int type, long size) {
        Structure result = new Structure(device.nextId());
        result.buffer = new VulkanBuffer(device, size, VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_STORAGE_BIT_KHR
                | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT, VulkanBuffer.Memory.Private);
        LongBuffer pStructure = stack.mallocLong(1);
        VulkanDevice.check(vkCreateAccelerationStructureKHR(device.device,
                VkAccelerationStructureCreateInfoKHR.calloc(stack).sType$Default()
                        .buffer(result.buffer.handle).size(result.buffer.size).type(type), null, pStructure),
                "create an acceleration structure");
        result.handle = pStructure.get(0);
        result.address = vkGetAccelerationStructureDeviceAddressKHR(device.device,
                VkAccelerationStructureDeviceAddressInfoKHR.calloc(stack).sType$Default()
                        .accelerationStructure(result.handle));
        return result;
    }

    /** Returns the address of memory that a build can use until the next {@link #finishBuilds()}. */
    private long allocateScratch(long size) {
        int alignment = device.scratchAlignment;
        long offset = scratchUsed + alignment - 1 & -alignment;
        if (scratch != null && offset > 0 && offset + size + alignment > scratch.size) {
            finishBuilds();
            offset = 0;
        }
        if (scratch == null || size + alignment > scratch.size) {
            if (scratch != null) {
                commands.whenUnused(scratch::destroy);
            }
            scratch = new VulkanBuffer(device, Math.max(SCRATCH_SIZE, size + size / 2 + alignment),
                    VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT,
                    VulkanBuffer.Memory.Private);
        }
        scratchUsed = offset + size;
        return (scratch.deviceAddress() + alignment - 1 & -alignment) + offset;
    }

    boolean hasEmpty() {
        return empty != null;
    }

    /** Returns a structure without any objects, for shaders whose scene is not set. */
    Structure empty() {
        if (empty == null) {
            beginBuilds();
            empty = buildScene(null, List.of(), new Structure[0]);
            endBuilds();
        }
        return empty;
    }

    void destroyLater(Structure structure) {
        long handle = structure.handle;
        VulkanBuffer buffer = structure.buffer;
        commands.whenUnused(() -> {
            vkDestroyAccelerationStructureKHR(device.device, handle, null);
            buffer.destroy();
        });
    }

    /** Releases what doesn't belong to a scene or mesh. The commands must be destroyed after this. */
    void destroy() {
        if (scratch != null) {
            commands.whenUnused(scratch::destroy);
            scratch = null;
        }
        if (empty != null) {
            destroyLater(empty);
            empty = null;
        }
    }
}
