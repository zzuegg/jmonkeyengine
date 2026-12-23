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
package com.jme3.bullet.jolt;

import com.github.stephengold.joltjni.BroadPhaseLayerInterfaceTable;
import com.github.stephengold.joltjni.ObjectLayerPairFilterTable;
import com.github.stephengold.joltjni.ObjectVsBroadPhaseLayerFilterTable;
import java.util.HashMap;
import java.util.Map;

/**
 * Maps collision groups to Jolt's object layers. Every distinct combination of
 * kind, collision group, and collide-with groups gets a layer of its own, and
 * the native engine then rejects pairs with a table lookup.
 */
public final class CollisionLayers {

    /**
     * What a collision object is, as far as collision filtering is concerned.
     */
    public enum Kind {
        /**
         * a body that never moves
         */
        Static,
        /**
         * a dynamic or kinematic body
         */
        Moving,
        /**
         * a ghost object
         */
        Ghost,
        /**
         * a kinematic character
         */
        Character
    }

    private static final int MAX_LAYERS = 256;
    private static final int BP_STATIC = 0;
    private static final int BP_MOVING = 1;
    private static final int NUM_BP_LAYERS = 2;

    private final Map<Key, Integer> layers = new HashMap<>();
    private final Key[] keys = new Key[MAX_LAYERS];
    private final ObjectLayerPairFilterTable pairFilter = new ObjectLayerPairFilterTable(MAX_LAYERS);
    private final BroadPhaseLayerInterfaceTable layerMap
            = new BroadPhaseLayerInterfaceTable(MAX_LAYERS, NUM_BP_LAYERS);
    private final ObjectVsBroadPhaseLayerFilterTable broadPhaseFilter;

    /**
     * Creates the filters for one physics space.
     */
    public CollisionLayers() {
        for (int i = 0; i < MAX_LAYERS; ++i) {
            layerMap.mapObjectToBroadPhaseLayer(i, BP_MOVING);
        }
        // The broad-phase filter is computed once, here. Layers are assigned
        // later, so it must let everything through.
        for (int i = 0; i < MAX_LAYERS; ++i) {
            pairFilter.enableCollision(i, 0);
        }
        layerMap.mapObjectToBroadPhaseLayer(0, BP_STATIC);
        pairFilter.enableCollision(0, 0);
        for (int i = 1; i < MAX_LAYERS; ++i) {
            pairFilter.enableCollision(i, i);
        }
        broadPhaseFilter = new ObjectVsBroadPhaseLayerFilterTable(
                layerMap, NUM_BP_LAYERS, pairFilter, MAX_LAYERS);
        for (int i = 0; i < MAX_LAYERS; ++i) {
            pairFilter.disableCollision(i, 0);
            pairFilter.disableCollision(i, i);
            layerMap.mapObjectToBroadPhaseLayer(i, BP_MOVING);
        }
    }

    /**
     * Finds or creates the layer for the specified properties.
     *
     * @param kind the kind of object (not null)
     * @param group the collision group that the object belongs to
     * @param collideWith the collision groups that the object collides with
     * @return the layer index (&ge;0)
     */
    public synchronized int getLayer(Kind kind, int group, int collideWith) {
        Key key = new Key(kind, group, collideWith);
        Integer known = layers.get(key);
        if (known != null) {
            return known;
        }
        int layer = layers.size();
        if (layer == MAX_LAYERS) {
            throw new IllegalStateException("A physics space supports at most " + MAX_LAYERS
                    + " different combinations of collision group and collide-with groups.");
        }
        layerMap.mapObjectToBroadPhaseLayer(layer, kind == Kind.Static ? BP_STATIC : BP_MOVING);
        keys[layer] = key;
        layers.put(key, layer);
        for (int other = 0; other <= layer; ++other) {
            if (key.collidesWith(keys[other])) {
                pairFilter.enableCollision(layer, other);
            }
        }
        return layer;
    }

    public BroadPhaseLayerInterfaceTable getLayerMap() {
        return layerMap;
    }

    public ObjectVsBroadPhaseLayerFilterTable getBroadPhaseFilter() {
        return broadPhaseFilter;
    }

    public ObjectLayerPairFilterTable getPairFilter() {
        return pairFilter;
    }

    private static final class Key {

        private final Kind kind;
        private final int group;
        private final int collideWith;

        Key(Kind kind, int group, int collideWith) {
            this.kind = kind;
            this.group = group;
            this.collideWith = collideWith;
        }

        boolean collidesWith(Key other) {
            if (kind == Kind.Static && other.kind == Kind.Static
                    || kind == Kind.Character && other.kind == Kind.Character) {
                return false;
            }
            return (collideWith & other.group) != 0 || (other.collideWith & group) != 0;
        }

        @Override
        public boolean equals(Object object) {
            if (!(object instanceof Key)) {
                return false;
            }
            Key other = (Key) object;
            return kind == other.kind && group == other.group && collideWith == other.collideWith;
        }

        @Override
        public int hashCode() {
            return (kind.ordinal() * 31 + group) * 31 + collideWith;
        }
    }
}
