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
package com.jme3.bullet.util;

import com.github.stephengold.joltjni.Quat;
import com.github.stephengold.joltjni.RVec3;
import com.github.stephengold.joltjni.Vec3;
import com.github.stephengold.joltjni.readonly.QuatArg;
import com.github.stephengold.joltjni.readonly.RVec3Arg;
import com.github.stephengold.joltjni.readonly.Vec3Arg;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;

/**
 * Converts between the math classes of jMonkeyEngine and Jolt Physics.
 */
public final class Converter {

    private Converter() {
    }

    /**
     * Converts a vector to a Jolt direction or offset.
     *
     * @param vector the input (not null, unaffected)
     * @return a new vector
     */
    public static Vec3 toVec3(Vector3f vector) {
        return new Vec3(vector.x, vector.y, vector.z);
    }

    /**
     * Converts a vector to a Jolt location.
     *
     * @param vector the input (not null, unaffected)
     * @return a new vector
     */
    public static RVec3 toRVec3(Vector3f vector) {
        return new RVec3(vector.x, vector.y, vector.z);
    }

    /**
     * Converts a rotation to a normalized Jolt quaternion.
     *
     * @param rotation the input (not null, unaffected)
     * @return a new quaternion
     */
    public static Quat toQuat(Quaternion rotation) {
        float x = rotation.getX();
        float y = rotation.getY();
        float z = rotation.getZ();
        float w = rotation.getW();
        float norm = (float) Math.sqrt(x * x + y * y + z * z + w * w);
        if (!(norm > 0f)) {
            return new Quat(0f, 0f, 0f, 1f);
        }
        return new Quat(x / norm, y / norm, z / norm, w / norm);
    }

    public static Vector3f convert(Vec3Arg in, Vector3f out) {
        return out.set(in.getX(), in.getY(), in.getZ());
    }

    public static Vector3f convert(RVec3Arg in, Vector3f out) {
        return out.set((float) in.xx(), (float) in.yy(), (float) in.zz());
    }

    public static Quaternion convert(QuatArg in, Quaternion out) {
        return out.set(in.getX(), in.getY(), in.getZ(), in.getW());
    }
}
