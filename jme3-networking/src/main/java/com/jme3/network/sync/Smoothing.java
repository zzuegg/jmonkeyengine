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
package com.jme3.network.sync;

/**
 * Hides sudden corrections: keeps the difference between what was shown and
 * what is right, and lets it fade away.
 */
final class Smoothing {

    private final SyncSchema schema;
    private final double[] difference;
    private boolean active;

    Smoothing(SyncSchema schema) {
        this.schema = schema;
        this.difference = new double[schema.slots];
    }

    /**
     * Starts from the old values, unless the object was moved without a
     * transition.
     *
     * @param maxDistance differences above this are not hidden
     * @return the largest distance between two vectors
     */
    double start(SyncValues old, SyncValues right, double maxDistance) {
        double distance = 0;
        for (SyncField<?> field : schema.fields) {
            field.difference(old.slots, right.slots, difference);
            distance = Math.max(distance, field.distance(difference));
        }
        active = old.cut == right.cut && distance <= maxDistance;
        return distance;
    }

    void stop() {
        active = false;
    }

    void fade(double seconds, double halfLife) {
        if (active) {
            double part = Math.pow(0.5, seconds / halfLife);
            for (SyncField<?> field : schema.fields) {
                field.scale(difference, part);
            }
        }
    }

    void apply(SyncValues values) {
        if (active) {
            for (SyncField<?> field : schema.fields) {
                field.apply(values.slots, difference);
            }
        }
    }
}
