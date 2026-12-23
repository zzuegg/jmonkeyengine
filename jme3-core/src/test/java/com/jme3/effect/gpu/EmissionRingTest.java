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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the assignment of slots to new particles.
 */
public class EmissionRingTest {

    @Test
    public void emitsOnlyIntoFreeSlots() {
        EmissionRing ring = new EmissionRing(100);
        assertEquals(60, ring.emit(60, 0.0, 1.0));
        assertEquals(40, ring.emit(60, 0.5, 1.0));
        assertEquals(0, ring.emit(1, 0.5, 1.0));
        ring.expire(0.99);
        assertEquals(100, ring.getCount());
        ring.expire(1.0);
        assertEquals(40, ring.getCount());
        assertEquals(60, ring.getFirst());
        // wraps around
        assertEquals(60, ring.emit(80, 1.0, 1.0));
        ring.expire(1.5);
        assertEquals(0, ring.getFirst());
        assertEquals(60, ring.getCount());
    }

    @Test
    public void neverFreesLivingParticles() {
        EmissionRing ring = new EmissionRing(4000);
        double[] death = new double[4000];
        int inUse = 0;
        for (int frame = 0; frame < 20000; frame++) {
            double now = frame * 0.003;
            ring.expire(now);
            // the lifetime setting changes while particles are alive
            double life = frame % 5000 < 2500 ? 2.0 : 0.5;
            int start = (ring.getFirst() + ring.getCount()) % 4000;
            int emitted = ring.emit(3, now, life);
            for (int i = 0; i < emitted; i++) {
                int slot = (start + i) % 4000;
                assertTrue(death[slot] <= now, "slot " + slot + " is still in use");
                death[slot] = now + life;
            }
            inUse = Math.max(inUse, ring.getCount());
        }
        // 1000 per second for 2 seconds, with little waste
        assertTrue(inUse >= 2000 && inUse < 2100, "slots in use: " + inUse);
        ring.expire(1000.0);
        assertEquals(0, ring.getCount());
    }

    @Test
    public void clearFreesEverything() {
        EmissionRing ring = new EmissionRing(10);
        ring.emit(7, 0.0, 5.0);
        ring.clear();
        assertEquals(0, ring.getCount());
        assertEquals(10, ring.emit(10, 0.0, 5.0));
    }
}
