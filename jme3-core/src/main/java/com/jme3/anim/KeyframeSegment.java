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
package com.jme3.anim;

/**
 * Finds the pair of keyframes around a time and weighs their values. An
 * instance is only valid until the next {@link #locate(float[], float)}, so
 * each thread uses its own.
 */
final class KeyframeSegment {

    private static final ThreadLocal<KeyframeSegment> THREAD_LOCAL
            = ThreadLocal.withInitial(KeyframeSegment::new);

    /**
     * index of the keyframe before the time
     */
    int start;
    /**
     * index of the keyframe after the time, or {@link #start} past the last
     * keyframe
     */
    int end;
    /**
     * position between the 2 keyframes: 0 at the start, 1 at the end
     */
    float blend;
    /**
     * weights of the start value, start tangent, end value and end tangent of
     * a cubic Hermite spline
     */
    float startValue, startTangent, endValue, endTangent;

    private KeyframeSegment() {
    }

    static KeyframeSegment get() {
        return THREAD_LOCAL.get();
    }

    /**
     * Finds the keyframes around the specified time.
     *
     * @param times the times of at least 2 keyframes, in ascending order
     * @param time the time to look for
     */
    void locate(float[] times, float time) {
        int last = times.length - 1;
        if (time >= times[last]) {
            start = last;
            end = last;
            // Custom interpolators may extrapolate beyond the last keyframe.
            float interval = times[last] - times[last - 1];
            blend = interval > 0f ? (time - times[last]) / interval : 0f;
            return;
        }

        // Find the last keyframe before the specified time.
        int low = 0;
        int high = last;
        while (high - low > 1) {
            int middle = (low + high) >>> 1;
            if (times[middle] < time) {
                low = middle;
            } else {
                high = middle;
            }
        }
        start = low;
        end = low + 1;
        float interval = times[end] - times[start];
        blend = interval > 0f ? (time - times[start]) / interval : 0f;
    }

    /**
     * Returns the keyframe to hold for step interpolation.
     *
     * @return the index of the keyframe
     */
    int stepIndex() {
        return blend >= 1f ? end : start;
    }

    /**
     * Calculates the spline weights for the current segment.
     *
     * @param times the times that were passed to
     * {@link #locate(float[], float)}
     */
    void computeSplineWeights(float[] times) {
        float t = start == end ? 0f : Math.max(blend, 0f);
        float interval = times[end] - times[start];
        float t2 = t * t;
        float t3 = t2 * t;
        endValue = 3f * t2 - 2f * t3;
        startValue = 1f - endValue;
        startTangent = (t3 - 2f * t2 + t) * interval;
        endTangent = (t3 - t2) * interval;
    }
}
