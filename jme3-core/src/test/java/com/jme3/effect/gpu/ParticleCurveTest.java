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

import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.ColorRGBA;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests curves and gradients over the life of a particle.
 */
public class ParticleCurveTest {

    @Test
    public void interpolatesBetweenKeys() {
        ParticleCurve curve = ParticleCurve.of(0.2f, 1f, 0.6f, 3f, 0.6f, 5f, 1f, 0f);
        assertEquals(1f, curve.sample(0f));
        assertEquals(2f, curve.sample(0.4f), 1e-5f);
        assertEquals(5f, curve.sample(0.6f), 1e-5f);
        assertEquals(2.5f, curve.sample(0.8f), 1e-5f);
        assertEquals(0f, curve.sample(1f));
        assertEquals(5f, curve.getMax());
        assertEquals(0f, curve.getMin());
        assertEquals(4f, ParticleCurve.constant(4f).sample(0.7f));
    }

    @Test
    public void rejectsInvalidKeys() {
        assertThrows(IllegalArgumentException.class, () -> ParticleCurve.of(0f, 1f, 2f));
        assertThrows(IllegalArgumentException.class, () -> ParticleCurve.of(0.5f, 1f, 0.2f, 1f));
        assertThrows(IllegalArgumentException.class, () -> ParticleCurve.of(0f, 1f, 1.2f, 1f));
        assertThrows(IllegalArgumentException.class, () -> ParticleGradient.of());
    }

    @Test
    public void gradientsInterpolateAndSave() {
        ParticleGradient gradient = ParticleGradient.of(ColorRGBA.Red, ColorRGBA.Green, ColorRGBA.Blue);
        assertEquals(new ColorRGBA(0.5f, 0.5f, 0f, 1f), gradient.sample(0.25f, null));
        assertEquals(ColorRGBA.Blue, gradient.sample(1f, null));
        assertEquals(gradient, BinaryExporter.saveAndLoad(new DesktopAssetManager(), gradient));
        ParticleCurve curve = ParticleCurve.linear(1f, 2f);
        assertEquals(curve, BinaryExporter.saveAndLoad(new DesktopAssetManager(), curve));
    }
}
