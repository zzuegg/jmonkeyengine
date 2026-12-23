/*
 * Copyright (c) 2026 jMonkeyEngine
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
package com.jme3.renderer.framegraph;

import com.jme3.light.Light;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The shadow maps of point and spot lights, published as {@link FrameKeys#LAMP_SHADOWS}.
 * The techniques for lighting pass them to shaders together with the lights, see
 * {@code Common/ShaderLib/LampShadows.glsllib}.
 */
public final class LampShadowMaps {

    /** The name of the material parameter for the shadow maps. */
    public static final String MAP_PARAM = "LampShadowMap";
    /** The number of values that describe the maps of a light. */
    public static final int RECORD_LENGTH = 12;

    private final FrameTexture map;
    private final Map<Light, float[]> records;
    private final Set<Light> changed;
    private Map<Light, float[]> tiles = Collections.emptyMap();
    private Supplier<float[]> tileTable = () -> null;
    private Consumer<FrameGraphBuilder> observer;

    /**
     * Describes shadow maps.
     *
     * @param map the depth of all maps (not null)
     * @param records {@value #RECORD_LENGTH} values for each light that has shadows, in the
     *     layout of LampShadows.glsllib. The technique updates them before the first pass of
     *     a frame. (not null, alias created)
     * @param changed the lights whose shadows have changed in this frame, updated at the same
     *     time (not null, alias created)
     */
    public LampShadowMaps(FrameTexture map, Map<Light, float[]> records, Set<Light> changed) {
        this.map = Objects.requireNonNull(map, "map");
        this.records = Objects.requireNonNull(records, "records");
        this.changed = Objects.requireNonNull(changed, "changed");
    }

    /**
     * Returns the texture with the depth of all maps.
     *
     * @return the handle (not null)
     */
    public FrameTexture getMap() {
        return map;
    }

    /**
     * Returns what shaders need to find the shadows of a light in this frame.
     *
     * @param light the light (not null)
     * @return {@value #RECORD_LENGTH} values (do not modify), or null if the light has no
     *     shadows
     */
    public float[] getRecord(Light light) {
        return records.get(light);
    }

    /**
     * Tests whether the shadows of a light look different than in the last frame, because the
     * light or an object in it has changed. Techniques that reuse earlier frames need this.
     * Animated objects count as changed in every frame, a new resolution does not count.
     *
     * @param light the light (not null)
     * @return true if the shadows have changed
     */
    public boolean isChanged(Light light) {
        return changed.contains(light);
    }

    /**
     * Adds finer maps for parts of the faces, in the layout of LampShadows.glsllib.
     *
     * @param tiles a multiple of {@value #RECORD_LENGTH} values for lights that have such
     *     parts, updated together with the records (not null, alias created)
     * @param tileTable returns the finer parts of each part, or null if there are none (not
     *     null, alias created)
     * @param observer adds passes to a graph that find out which parts are visible, once the
     *     depth of the scene is known (not null, alias created)
     */
    public void setTiles(Map<Light, float[]> tiles, Supplier<float[]> tileTable, Consumer<FrameGraphBuilder> observer) {
        this.tiles = Objects.requireNonNull(tiles, "tiles");
        this.tileTable = Objects.requireNonNull(tileTable, "tile table");
        this.observer = Objects.requireNonNull(observer, "observer");
    }

    /**
     * Returns what shaders need to find the finer parts of the maps of a light.
     *
     * @param light the light (not null)
     * @return a multiple of {@value #RECORD_LENGTH} values (do not modify), or null
     */
    public float[] getTiles(Light light) {
        return tiles.get(light);
    }

    /**
     * Returns the table of all finer parts.
     *
     * @return four values for each part (do not modify), or null if there are none
     */
    public float[] getTileTable() {
        return tileTable.get();
    }

    /**
     * Finds out which parts of the maps are visible. Techniques that light the scene call this
     * after they have published {@link FrameKeys#SCENE_DEPTH}.
     *
     * @param builder the builder of the technique (not null)
     */
    public void observe(FrameGraphBuilder builder) {
        if (observer != null) {
            observer.accept(builder);
        }
    }

    /**
     * Lets the material of a fullscreen pass read the maps.
     *
     * @param pass a pass with a material that has the parameter {@value #MAP_PARAM} (not null)
     * @return the pass
     */
    public FramePass bind(FramePass pass) {
        return pass.texture(MAP_PARAM, map);
    }

    /**
     * Lets the objects of the scene that a pass draws read the maps, if their materials
     * support it.
     *
     * @param pass a pass that draws objects with their own materials (not null)
     * @return the pass
     */
    public FramePass bindToScene(FramePass pass) {
        return pass.sceneTexture(MAP_PARAM, map);
    }
}
