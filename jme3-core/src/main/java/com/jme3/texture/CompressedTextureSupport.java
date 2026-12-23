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

import com.jme3.asset.AssetManager;
import com.jme3.renderer.Caps;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Tells asset loaders which texture formats the GPU supports.
 *
 * <p>Files with Basis Universal textures are converted while they are loaded, and the
 * best format depends on the GPU. Applications register the capabilities of their
 * renderer automatically. Tools that load assets without an application can register
 * the capabilities of the target platform. Otherwise loaders convert such textures to
 * uncompressed formats, which work everywhere.
 */
public final class CompressedTextureSupport {

    private static final Map<AssetManager, Set<Caps>> CAPS = Collections.synchronizedMap(new WeakHashMap<>());

    private CompressedTextureSupport() {
    }

    /**
     * Sets the capabilities of the GPU that will use the textures of an asset manager.
     * Textures that are already loaded don't change.
     *
     * @param assetManager the asset manager (not null)
     * @param caps the capabilities, usually from
     * {@link com.jme3.renderer.Renderer#getCaps()} (not null, copied)
     */
    public static void register(AssetManager assetManager, Collection<Caps> caps) {
        Set<Caps> copy = EnumSet.noneOf(Caps.class);
        copy.addAll(caps);
        CAPS.put(assetManager, Collections.unmodifiableSet(copy));
    }

    /**
     * Returns the capabilities that were registered for an asset manager.
     *
     * @param assetManager the asset manager, or null
     * @return the capabilities, or null if they are not known
     */
    public static Set<Caps> getCaps(AssetManager assetManager) {
        return assetManager == null ? null : CAPS.get(assetManager);
    }
}
