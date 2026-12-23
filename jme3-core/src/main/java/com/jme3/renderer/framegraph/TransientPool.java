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

import com.jme3.texture.Texture2D;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * The textures behind transient handles. Within one plan, handles that are never in
 * use at the same time share a texture. Different plans never run at the same time,
 * so they share textures too.
 */
final class TransientPool {

    private static final class Entry {
        final TextureDesc desc;
        final Texture2D texture;
        int plans;

        Entry(TextureDesc desc) {
            this.desc = desc;
            texture = createTexture(desc);
        }
    }

    final class Plan {
        private final Set<Entry> used = new HashSet<>();
        private final Set<Entry> busy = new HashSet<>();

        Texture2D acquire(TextureDesc desc) {
            Entry entry = null;
            for (int i = 0; i < entries.size() && entry == null; i++) {
                Entry candidate = entries.get(i);
                if (candidate.desc.equals(desc) && !busy.contains(candidate)) {
                    entry = candidate;
                }
            }
            if (entry == null) {
                entry = new Entry(desc);
                entries.add(entry);
            }
            busy.add(entry);
            if (used.add(entry)) {
                entry.plans++;
            }
            return entry.texture;
        }

        void release(Texture2D texture) {
            busy.removeIf(entry -> entry.texture == texture);
        }

        int size() {
            return used.size();
        }

        void dispose() {
            for (Entry entry : used) {
                entry.plans--;
            }
            used.clear();
            busy.clear();
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    static Texture2D createTexture(TextureDesc desc) {
        Texture2D texture = new Texture2D(desc.getWidth(), desc.getHeight(), desc.getSamples(), desc.getFormat());
        desc.applySampler(texture);
        return texture;
    }

    Plan newPlan() {
        return new Plan();
    }

    /**
     * Frees the textures that no plan uses anymore.
     */
    void trim() {
        for (Iterator<Entry> it = entries.iterator(); it.hasNext();) {
            Entry entry = it.next();
            if (entry.plans == 0) {
                entry.texture.getImage().dispose();
                it.remove();
            }
        }
    }

    int size() {
        return entries.size();
    }
}
