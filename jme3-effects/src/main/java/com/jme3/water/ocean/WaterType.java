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

import com.jme3.math.Vector3f;

/**
 * Typical colors and clarities of water, described by how much light it absorbs
 * and scatters per meter in red, green and blue.
 */
public enum WaterType {
    /**
     * Very clear water over a bright bottom, turquoise in the shallows
     */
    Tropical(new Vector3f(0.30f, 0.045f, 0.022f), new Vector3f(0.0025f, 0.0050f, 0.0060f)),
    /**
     * Deep blue water far from land
     */
    OpenOcean(new Vector3f(0.34f, 0.068f, 0.030f), new Vector3f(0.0018f, 0.0036f, 0.0055f)),
    /**
     * Greener and less clear, as in the North Sea
     */
    Coastal(new Vector3f(0.45f, 0.12f, 0.16f), new Vector3f(0.011f, 0.019f, 0.016f)),
    /**
     * Brown-green water that hides the bottom after a meter or two
     */
    Murky(new Vector3f(0.90f, 0.65f, 1.10f), new Vector3f(0.10f, 0.11f, 0.07f));

    private final Vector3f absorption;
    private final Vector3f scattering;

    WaterType(Vector3f absorption, Vector3f scattering) {
        this.absorption = absorption;
        this.scattering = scattering;
    }

    /**
     * @return the share of light absorbed per meter, by color (a new vector)
     */
    public Vector3f getAbsorption() {
        return absorption.clone();
    }

    /**
     * @return the share of light scattered per meter, by color (a new vector)
     */
    public Vector3f getScattering() {
        return scattering.clone();
    }
}
