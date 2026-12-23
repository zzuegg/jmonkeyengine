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
package com.jme3.water.ocean;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class OceanFilterTest {

    @Test
    public void testSaveAndLoad() {
        OceanFilter filter = new OceanFilter();
        filter.getOcean().setHazeDistance(3000f);
        filter.setEnabled(false);
        OceanFilter copy = BinaryExporter.saveAndLoad(new DesktopAssetManager(), filter);
        Assertions.assertEquals("OceanFilter", copy.getName());
        Assertions.assertEquals(3000f, copy.getOcean().getHazeDistance(), 0f);
        Assertions.assertFalse(copy.isEnabled());
    }

    @Test
    public void techniqueSavesAndLoads() {
        OceanTechnique technique = new OceanTechnique();
        technique.getOcean().setHazeDistance(3000f);
        technique.setEnabled(false);
        OceanTechnique copy = BinaryExporter.saveAndLoad(new DesktopAssetManager(), technique);
        Assertions.assertEquals(3000f, copy.getOcean().getHazeDistance(), 0f);
        Assertions.assertFalse(copy.isEnabled());
    }
}
