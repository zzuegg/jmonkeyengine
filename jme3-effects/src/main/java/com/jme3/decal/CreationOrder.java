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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
    /** Room for so many decals and materials in one copy. */
    private static final long STEP = 1L << 23;
    private static final AtomicLong NEXT = new AtomicLong();
    private static final Map<Material, Place> MATERIALS = new WeakHashMap<>();
    /** By the cloner that makes the copy, or by what stands for the file that is loaded. */
    private static final Map<Object, Copy> COPIES = new WeakHashMap<>();

    /** What was loaded in place of a saved material. */
    private static final Map<Material, Material> LOADED = new WeakHashMap<>();

    /** The place of a decal or a material among the others. */
    static final class Place implements Comparable<Place> {
        private final long original;
        private long number;
        /** Null once the number is known. */
        private volatile Copy copy;

        private Place(long number) {
            this.original = number;
            this.number = number;
        }

        private Place(Copy copy, long original) {
            this.copy = copy;
            this.original = original;
        }

        /** Returns the number, which is higher for what is newer. Call this only when the copy is complete. */
        long getNumber() {
            Copy unfinished = copy;
            if (unfinished != null) {
                unfinished.finish();
            }
            return number;
        }

        @Override
        public int compareTo(Place other) {
            return Long.compare(getNumber(), other.getNumber());
        }
    }

    /**
     * Several decals that are copied or loaded together. All of them are newer than what existed
     * before, and keep their order among each other. Nobody can see them before the copy is
     * complete, so the first question for a number tells that it is. If the same cloner makes
     * something else after that, it is a new copy.
     */
    static final class Copy {
        /** In the order in which they were made. Null if there are none without a number. */
        private List<Place> places;
        private long first;

        private Copy() {
        }

        /** Returns the place of the copy of something with the given number. */
        synchronized Place add(long original) {
            if (places == null) {
                places = new ArrayList<>();
                first = nextNumber();
            }
            Place place = new Place(this, original);
            places.add(place);
            return place;
        }

        private synchronized void finish() {
            if (places == null) {
                return;
            }
            places.sort(Comparator.comparingLong(place -> place.original));
            for (int i = 0; i < places.size(); i++) {
                Place place = places.get(i);
                place.number = first + Math.min(i, STEP - 1);
                place.copy = null;
            }
            places = null;
        }
    }

    private CreationOrder() {
    }

    private static long nextNumber() {
        return NEXT.getAndAdd(STEP);
    }

    /** Returns the place of something new. */
    static Place next() {
        return new Place(nextNumber());
    }

    /**
     * Returns the copy that belongs to a source.
     *
     * @param source the cloner, or {@link com.jme3.export.JmeImporter#getLoadId()}
     */
    static Copy copyOf(Object source) {
        synchronized (COPIES) {
            return COPIES.computeIfAbsent(source, key -> new Copy());
        }
    }

    /** Returns the place of a material, which is new if it has none yet. */
    static Place of(Material material) {
        synchronized (MATERIALS) {
            return MATERIALS.computeIfAbsent(material, key -> next());
        }
    }

    /** Returns the place of a material, which is a copy of another one if it has none yet. */
    static Place of(Material material, Copy copy, long original) {
        synchronized (MATERIALS) {
            return MATERIALS.computeIfAbsent(material, key -> copy.add(original));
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
