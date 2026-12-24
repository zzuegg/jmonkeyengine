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
package com.jme3.post.technique;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TechniqueCatalogTest {

    @Test
    void everyChoiceCanBeUsedWithEveryQuality() {
        TechniqueCatalog catalog = new TechniqueCatalog();
        FrameGraph graph = new FrameGraph(new DesktopAssetManager());
        assertFalse(catalog.getSlots().isEmpty());
        for (RenderSlot slot : catalog.getSlots()) {
            for (TechniqueCatalog.Choice choice : catalog.getChoices(slot)) {
                RenderTechnique technique = choice.use(graph);
                assertSame(technique, graph.getTechnique(slot));
                assertNotSame(technique, choice.create());
                for (Quality quality : Quality.values()) {
                    graph.setQuality(quality);
                    assertEquals(quality, technique.getQuality());
                }
            }
        }
    }

    @Test
    void ownTechniquesCanBeAdded() {
        TechniqueCatalog catalog = new TechniqueCatalog();
        int count = catalog.getChoices(RenderSlots.BLOOM).size();
        catalog.add(RenderSlots.BLOOM, "Faint", () -> {
            MipBloom bloom = new MipBloom();
            bloom.setIntensity(0.01f);
            return bloom;
        });
        assertEquals(count + 1, catalog.getChoices(RenderSlots.BLOOM).size());
        assertEquals(0.01f, ((Bloom) catalog.find(RenderSlots.BLOOM, "Faint").create()).getIntensity());
        assertTrue(catalog.remove(RenderSlots.BLOOM, "Faint"));
        assertFalse(catalog.remove(RenderSlots.BLOOM, "Faint"));
        assertNull(catalog.find(RenderSlots.BLOOM, "Faint"));
        assertTrue(catalog.getChoices(new RenderSlot("Unknown")).isEmpty());
    }
}
