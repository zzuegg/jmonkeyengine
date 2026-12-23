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
package com.jme3.texture;

import com.jme3.renderer.Renderer;
import com.jme3.util.NativeObject;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Many two-dimensional textures that a shader reads by number. A shader can only have a few
 * textures otherwise, and has to know which ones before it starts, while a ray can hit any
 * object of the scene.
 * <p>
 * Requires {@link com.jme3.renderer.Caps#BindlessTexture}. In a material definition, declare
 * the parameter {@code TextureTable Textures}, and set it with
 * <pre>
 * int number = table.add(texture);
 * material.setParam("Textures", VarType.TextureTable, table);
 * </pre>
 * The shader reads them with the functions of {@code Common/ShaderLib/Bindless.slang}. A
 * shader can use one table.
 */
public final class TextureTable extends NativeObject {

    /** By number, with null for free places. */
    private final List<Texture> textures = new ArrayList<>();
    private final List<Integer> free = new ArrayList<>();
    private final Map<Texture, Integer> numbers = new IdentityHashMap<>();

    /**
     * Creates an empty table.
     */
    public TextureTable() {
    }

    /** For {@link #createDestructableClone()}. */
    private TextureTable(int id) {
        super(id);
    }

    /**
     * Adds a texture. Its image is loaded onto the GPU when the table is used, and again
     * after it has changed.
     *
     * @param texture a two-dimensional texture (not null, alias created)
     * @return its number, which stays the same until it is removed. It is the one from
     *     before if the texture is already in the table.
     */
    public int add(Texture texture) {
        Integer number = numbers.get(texture);
        if (number != null) {
            return number;
        }
        if (Objects.requireNonNull(texture, "texture").getType() != Texture.Type.TwoDimensional
                || texture.getImage().getMultiSamples() > 1) {
            throw new IllegalArgumentException("Only two-dimensional textures without multisampling fit into"
                    + " a table, not " + texture);
        }
        if (free.isEmpty()) {
            number = textures.size();
            textures.add(texture);
        } else {
            number = free.remove(free.size() - 1);
            textures.set(number, texture);
        }
        numbers.put(texture, number);
        return number;
    }

    /**
     * Removes a texture. Another one can get its number afterwards.
     *
     * @param texture the texture (not null)
     * @return false if it was not in the table
     */
    public boolean remove(Texture texture) {
        Integer number = numbers.remove(texture);
        if (number == null) {
            return false;
        }
        textures.set(number, null);
        free.add(number);
        return true;
    }

    /**
     * Returns a texture by its number.
     *
     * @param number at least 0 and less than {@link #size()}
     * @return the texture, or null if the one with this number was removed
     */
    public Texture get(int number) {
        return textures.get(number);
    }

    /**
     * Returns the highest number that was ever used plus 1.
     *
     * @return the size, including free places
     */
    public int size() {
        return textures.size();
    }

    @Override
    public void resetObject() {
        id = INVALID_ID;
        setUpdateNeeded();
    }

    @Override
    public void deleteObject(Object rendererObject) {
        ((Renderer) rendererObject).deleteTextureTable(this);
    }

    @Override
    public NativeObject createDestructableClone() {
        return new TextureTable(id);
    }

    @Override
    public long getUniqueId() {
        return ((long) OBJTYPE_TEXTURETABLE << 32) | (0xffffffffL & (long) id);
    }
}
