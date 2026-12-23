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
package com.jme3.effect.gpu;

import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Limits;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.RendererException;
import com.jme3.renderer.TextureUnitException;
import com.jme3.shader.Shader;
import com.jme3.shader.ShaderBufferBlock.BufferType;
import com.jme3.shader.VarType;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.texture.Texture2D;
import com.jme3.texture.TextureImage;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Sorts particles with compute shaders. The time grows in line with the number
 * of particles, and the number of steps hardly grows at all. The buffers are
 * only used during a sort, so all emitters share them.
 */
final class ParticleRadixSort {

    private static final int BLOCK = 256;
    private static final int DIGITS = 16;
    private static final int DIGIT_BITS = 4;
    private static final int KEY_BITS = 24;
    private static final int ENTRY_BYTES = 8;
    private static final String SHADER = "Common/MatDefs/Effect/GpuParticleRadixSort.comp";

    private static final Map<AssetManager, ParticleRadixSort> INSTANCES = new WeakHashMap<>();

    private final Shader keys;
    private final Shader count;
    private final Shader scan;
    private final Shader add;
    private final Shader scatter;
    private final Shader order;
    private BufferObject entries;
    private BufferObject sorted;
    private BufferObject counts;
    private int size;

    private ParticleRadixSort(AssetManager assetManager) {
        String source = (String) assetManager.loadAsset(new AssetKey<>(SHADER));
        keys = load(source, "KEYS");
        count = load(source, "COUNT");
        scan = load(source, "SCAN");
        add = load(source, "ADD");
        scatter = load(source, "SCATTER");
        order = load(source, "ORDER");
    }

    private static Shader load(String source, String stage) {
        Shader shader = new Shader();
        shader.addSource(Shader.ShaderType.Compute, SHADER + " " + stage, source,
                "#define " + stage + " 1\n", "GLSL430");
        return shader;
    }

    static ParticleRadixSort get(AssetManager assetManager) {
        synchronized (INSTANCES) {
            return INSTANCES.computeIfAbsent(assetManager, ParticleRadixSort::new);
        }
    }

    static boolean isSupported(Renderer renderer, int particles) {
        if (!renderer.getCaps().contains(Caps.ComputeShader)
                || !renderer.getCaps().contains(Caps.ShaderStorageBufferObject)) {
            return false;
        }
        Integer largest = renderer.getLimits().get(Limits.ShaderStorageBufferObjectMaxBlockSize);
        // a negative limit is one above the range of int
        return largest == null || largest < 0 || (long) particles * ENTRY_BYTES <= largest;
    }

    /**
     * Writes the slots of particles from far to near.
     *
     * @param stateA position and age
     * @param stateB velocity and lifetime
     * @param capacity the number of slots
     * @param first the first slot in use
     * @param particles the number of slots in use (more than 0)
     * @param depthPlane gives the distance of a position
     * @param result the texture to write to, with one texel for each particle
     */
    void sort(Renderer renderer, Texture2D stateA, Texture2D stateB, int capacity, int first,
            int particles, Vector4f depthPlane, Texture2D result) {
        int blocks = groups(particles);
        reserve(particles);

        try {
            renderer.setTexture(0, stateA);
            renderer.setTexture(1, stateB);
        } catch (TextureUnitException exception) {
            throw new RendererException(exception);
        }
        set(keys, "m_StateA", 0);
        set(keys, "m_StateB", 1);
        set(keys, "m_Capacity", capacity);
        set(keys, "m_First", first);
        keys.getUniform("m_DepthPlane").setValue(VarType.Vector4, depthPlane);
        bind(renderer, keys, 0, "m_Source", entries);
        dispatch(renderer, keys, particles);

        for (int shift = 0; shift < KEY_BITS; shift += DIGIT_BITS) {
            set(count, "m_Blocks", blocks);
            set(count, "m_Shift", shift);
            bind(renderer, count, 0, "m_Source", entries);
            bind(renderer, count, 1, "m_Counts", counts);
            dispatch(renderer, count, particles);

            sumUp(renderer, 0, blocks * DIGITS);

            set(scatter, "m_Blocks", blocks);
            set(scatter, "m_Shift", shift);
            bind(renderer, scatter, 0, "m_Source", entries);
            bind(renderer, scatter, 1, "m_Counts", counts);
            bind(renderer, scatter, 2, "m_Target", sorted);
            dispatch(renderer, scatter, particles);

            BufferObject swap = entries;
            entries = sorted;
            sorted = swap;
        }

        try {
            renderer.setTextureImage(0, new TextureImage(result, TextureImage.Access.WriteOnly));
        } catch (TextureUnitException exception) {
            throw new RendererException(exception);
        }
        set(order, "m_Order", 0);
        bind(renderer, order, 0, "m_Source", entries);
        dispatch(renderer, order, particles);
    }

    /**
     * Replaces each value by the sum of all values before it.
     */
    private void sumUp(Renderer renderer, int offset, int values) {
        boolean single = values <= BLOCK;
        int totals = offset + values;
        bind(renderer, scan, 1, "m_Counts", counts);
        set(scan, "m_Offset", offset);
        set(scan, "m_Totals", single ? -1 : totals);
        dispatch(renderer, scan, values);
        if (!single) {
            sumUp(renderer, totals, groups(values));
            bind(renderer, add, 1, "m_Counts", counts);
            set(add, "m_Offset", offset);
            set(add, "m_Totals", totals);
            dispatch(renderer, add, values);
        }
    }

    private void reserve(int particles) {
        if (particles <= size) {
            return;
        }
        if (entries != null) {
            entries.dispose();
            sorted.dispose();
            counts.dispose();
        }
        size = Math.max(particles, Math.min(size * 2, 1 << 22));
        entries = create("Particle keys A", size * ENTRY_BYTES);
        sorted = create("Particle keys B", size * ENTRY_BYTES);
        int values = groups(size) * DIGITS;
        int all = values;
        while (values > BLOCK) {
            values = groups(values);
            all += values;
        }
        counts = create("Particle digit counts", all * 4);
    }

    private static BufferObject create(String name, int bytes) {
        BufferObject buffer = new BufferObject();
        buffer.setName(name);
        buffer.setAccessHint(BufferObject.AccessHint.Dynamic);
        buffer.setNatureHint(BufferObject.NatureHint.Copy);
        buffer.initializeEmpty(bytes);
        return buffer;
    }

    private static int groups(int values) {
        return (values + BLOCK - 1) / BLOCK;
    }

    private static void set(Shader shader, String name, int value) {
        shader.getUniform(name).setValue(VarType.Int, value);
    }

    private static void bind(Renderer renderer, Shader shader, int point, String name, BufferObject buffer) {
        shader.getBufferBlock(name).setBufferObject(BufferType.ShaderStorageBufferObject, buffer);
        renderer.setShaderStorageBufferObject(point, buffer);
    }

    private static void dispatch(Renderer renderer, Shader shader, int values) {
        set(shader, "m_Count", values);
        renderer.dispatchCompute(shader, groups(values), 1, 1);
    }
}
