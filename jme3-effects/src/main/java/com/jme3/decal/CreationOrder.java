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
package com.jme3.decal;

import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import com.jme3.material.Material;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Numbers that tell which one of two decals or materials is newer. They decide what is on top,
 * so they must have the same order in a copy of a scene, or in one that was saved and loaded.
 */
final class CreationOrder {

    private static final Logger logger = Logger.getLogger(CreationOrder.class.getName());
    private static final AtomicLong NEXT = new AtomicLong();
    private static final AtomicLong NEXT_MATERIAL_ID = new AtomicLong();
    private static final Map<Material, MaterialOrder> MATERIALS = new WeakHashMap<>();
    /** By the cloner or importer that makes the copy. */
    private static final Map<Object, Copy> COPIES = new WeakHashMap<>();

    /** What was loaded in place of a saved material. */
    private static final Map<Material, Material> LOADED = new WeakHashMap<>();

    /** The place of a material among the others. */
    static final class MaterialOrder implements Comparable<MaterialOrder> {
        /** Can be the same for materials from different files. */
        final long order;
        private final long id = NEXT_MATERIAL_ID.getAndIncrement();

        private MaterialOrder(long order) {
            this.order = order;
        }

        @Override
        public int compareTo(MaterialOrder other) {
            int result = Long.compare(order, other.order);
            return result != 0 ? result : Long.compare(id, other.id);
        }
    }

    /** Several decals that are copied or loaded together. */
    static final class Copy {
        private boolean started;
        private long offset;

        private Copy() {
        }

        /** Returns the number of the copy of something with the given number. */
        synchronized long map(long original) {
            if (!started) {
                started = true;
                // Newer than what exists already. The others keep their distance to the first one.
                offset = NEXT.get() - original;
            }
            long result = original + offset;
            NEXT.accumulateAndGet(result + 1, Math::max);
            return result;
        }
    }

    private CreationOrder() {
    }

    /** Returns the number for something new. */
    static long next() {
        return NEXT.getAndIncrement();
    }

    /** Returns the copy that a cloner or importer makes. */
    static Copy copyOf(Object source) {
        synchronized (COPIES) {
            return COPIES.computeIfAbsent(source, key -> new Copy());
        }
    }

    /** Returns the place of a material, which is new if it has none yet. */
    static MaterialOrder of(Material material) {
        synchronized (MATERIALS) {
            return MATERIALS.computeIfAbsent(material, key -> new MaterialOrder(next()));
        }
    }

    /** Returns the place of a material, which is a copy of another one if it has none yet. */
    static MaterialOrder of(Material material, Copy copy, long original) {
        synchronized (MATERIALS) {
            return MATERIALS.computeIfAbsent(material, key -> new MaterialOrder(copy.map(original)));
        }
    }

    /**
     * Loads a material from its own file, but only once for all decals of a scene that share it,
     * so that they are still drawn together.
     *
     * @param saved what was saved with the scene. All decals that share it have the same instance.
     * @return the material, or the saved one if the file does not exist
     */
    static Material load(AssetManager assetManager, String name, Material saved) {
        synchronized (LOADED) {
            Material material = LOADED.get(saved);
            if (material != null) {
                return material;
            }
        }
        try {
            Material material = assetManager.loadMaterial(name);
            synchronized (LOADED) {
                LOADED.put(saved, material);
            }
            return material;
        } catch (AssetNotFoundException ex) {
            logger.log(Level.FINE, "Cannot find {0}, using the saved material.", name);
            return saved;
        }
    }
}
