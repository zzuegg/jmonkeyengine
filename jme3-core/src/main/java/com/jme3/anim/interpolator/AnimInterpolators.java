/*
 * Copyright (c) 2009-2021 jMonkeyEngine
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
package com.jme3.anim.interpolator;

import com.jme3.math.*;
import com.jme3.util.TempVars;

import static com.jme3.anim.interpolator.FrameInterpolator.TrackDataReader;
import static com.jme3.anim.interpolator.FrameInterpolator.TrackTimeReader;

/**
 * Created by nehon on 15/04/17.
 */
public class AnimInterpolators {

    // The interpolators are shared by all threads, so they must not have any
    // state that changes during interpolation.

    /**
     * Temporary quaternions of each thread, for SQuad.
     */
    private static final ThreadLocal<Quaternion[]> SQUAD_QUATERNIONS = ThreadLocal.withInitial(() -> {
        Quaternion[] quaternions = new Quaternion[6];
        for (int i = 0; i < quaternions.length; i++) {
            quaternions[i] = new Quaternion();
        }
        return quaternions;
    });

    //Rotation interpolators

    public static final AnimInterpolator<Quaternion> NLerp = new AnimInterpolator<Quaternion>() {
        @Override
        public Quaternion interpolate(float t, int currentIndex, TrackDataReader<Quaternion> data, TrackTimeReader times, Quaternion store) {
            TempVars vars = TempVars.get();
            Quaternion next = vars.quat1;
            data.getEntryClamp(currentIndex, store);
            data.getEntryClamp(currentIndex + 1, next);
            store.nlerp(next, t);
            vars.release();
            return store;
        }
    };

    public static final AnimInterpolator<Quaternion> SLerp = new AnimInterpolator<Quaternion>() {
        @Override
        public Quaternion interpolate(float t, int currentIndex, TrackDataReader<Quaternion> data, TrackTimeReader times, Quaternion store) {
            TempVars vars = TempVars.get();
            Quaternion next = vars.quat1;
            data.getEntryClamp(currentIndex, store);
            data.getEntryClamp(currentIndex + 1, next);
            //MathUtils.slerpNoInvert(store, next, t, store);
            MathUtils.slerp(store, next, t, store);
            vars.release();
            return store;
        }
    };

    public static final AnimInterpolator<Quaternion> SQuad = new AnimInterpolator<Quaternion>() {
        @Override
        public Quaternion interpolate(float t, int currentIndex, TrackDataReader<Quaternion> data, TrackTimeReader times, Quaternion store) {
            Quaternion[] quaternions = SQUAD_QUATERNIONS.get();
            Quaternion q0 = quaternions[0];
            Quaternion q1 = quaternions[1];
            Quaternion q2 = quaternions[2];
            Quaternion q3 = quaternions[3];
            Quaternion a = quaternions[4];
            Quaternion b = quaternions[5];
            data.getEntryModSkip(currentIndex - 1, q0);
            data.getEntryModSkip(currentIndex, q1);
            data.getEntryModSkip(currentIndex + 1, q2);
            data.getEntryModSkip(currentIndex + 2, q3);
            MathUtils.squad(q0, q1, q2, q3, a, b, t, store);
            return store;
        }
    };

    //Position / Scale interpolators
    public static final AnimInterpolator<Vector3f> LinearVec3f = new AnimInterpolator<Vector3f>() {
        @Override
        public Vector3f interpolate(float t, int currentIndex, TrackDataReader<Vector3f> data, TrackTimeReader times, Vector3f store) {
            TempVars vars = TempVars.get();
            Vector3f next = vars.vect1;
            data.getEntryClamp(currentIndex, store);
            data.getEntryClamp(currentIndex + 1, next);
            store.interpolateLocal(next, t);
            vars.release();
            return store;
        }
    };
    /**
     * CatmullRom interpolation
     */
    public static final CatmullRomInterpolator CatmullRom = new CatmullRomInterpolator();

    public static class CatmullRomInterpolator extends AnimInterpolator<Vector3f> {
        private float tension = 0.7f;

        public CatmullRomInterpolator(float tension) {
            this.tension = tension;
        }

        public CatmullRomInterpolator() {
        }

        @Override
        public Vector3f interpolate(float t, int currentIndex, TrackDataReader<Vector3f> data, TrackTimeReader times, Vector3f store) {
            TempVars vars = TempVars.get();
            Vector3f p0 = vars.vect1;
            Vector3f p1 = vars.vect2;
            Vector3f p2 = vars.vect3;
            Vector3f p3 = vars.vect4;
            data.getEntryModSkip(currentIndex - 1, p0);
            data.getEntryModSkip(currentIndex, p1);
            data.getEntryModSkip(currentIndex + 1, p2);
            data.getEntryModSkip(currentIndex + 2, p3);

            FastMath.interpolateCatmullRom(t, tension, p0, p1, p2, p3, store);
            vars.release();
            return store;
        }
    }

    //Time Interpolators

    public static class TimeInterpolator extends AnimInterpolator<Float> {
        final private EaseFunction ease;

        public TimeInterpolator(EaseFunction ease) {
            this.ease = ease;
        }

        @Override
        public Float interpolate(float t, int currentIndex, TrackDataReader<Float> data, TrackTimeReader times, Float store) {
            return ease.apply(t);
        }
    }

    //in
    public static final TimeInterpolator easeInQuad = new TimeInterpolator(Easing.inQuad);
    public static final TimeInterpolator easeInCubic = new TimeInterpolator(Easing.inCubic);
    public static final TimeInterpolator easeInQuart = new TimeInterpolator(Easing.inQuart);
    public static final TimeInterpolator easeInQuint = new TimeInterpolator(Easing.inQuint);
    public static final TimeInterpolator easeInBounce = new TimeInterpolator(Easing.inBounce);
    public static final TimeInterpolator easeInElastic = new TimeInterpolator(Easing.inElastic);

    //out
    public static final TimeInterpolator easeOutQuad = new TimeInterpolator(Easing.outQuad);
    public static final TimeInterpolator easeOutCubic = new TimeInterpolator(Easing.outCubic);
    public static final TimeInterpolator easeOutQuart = new TimeInterpolator(Easing.outQuart);
    public static final TimeInterpolator easeOutQuint = new TimeInterpolator(Easing.outQuint);
    public static final TimeInterpolator easeOutBounce = new TimeInterpolator(Easing.outBounce);
    public static final TimeInterpolator easeOutElastic = new TimeInterpolator(Easing.outElastic);

    //inout
    public static final TimeInterpolator easeInOutQuad = new TimeInterpolator(Easing.inOutQuad);
    public static final TimeInterpolator easeInOutCubic = new TimeInterpolator(Easing.inOutCubic);
    public static final TimeInterpolator easeInOutQuart = new TimeInterpolator(Easing.inOutQuart);
    public static final TimeInterpolator easeInOutQuint = new TimeInterpolator(Easing.inOutQuint);
    public static final TimeInterpolator easeInOutBounce = new TimeInterpolator(Easing.inOutBounce);
    public static final TimeInterpolator easeInOutElastic = new TimeInterpolator(Easing.inOutElastic);

    //extra
    public static final TimeInterpolator smoothStep = new TimeInterpolator(Easing.smoothStep);
    public static final TimeInterpolator smootherStep = new TimeInterpolator(Easing.smootherStep);

    public static final TimeInterpolator constant = new TimeInterpolator(Easing.constant);

    /**
     * A private constructor to inhibit instantiation of this class.
     */
    private AnimInterpolators() {
    }
}
