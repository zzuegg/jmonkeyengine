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
package com.jme3.terrain.vegetation;

import java.io.IOException;

/**
 * Supplies the height of the ground that plants grow on. {@link Vegetation} brings its own for
 * terrains. Implement this to grow plants on something else.
 */
public interface VegetationGround {

    /**
     * Returns the distance over which the slope is measured.
     *
     * @return the distance between two samples of the ground, in world units (&gt;0)
     */
    public float getSampleDistance();

    /**
     * Creates an object that reads heights. It is only used by one thread, but several of them
     * may be in use at the same time.
     *
     * @return a new instance
     */
    public Reader createReader();

    /**
     * Reads heights near each other.
     */
    public interface Reader {
        /**
         * Returns the height of the ground.
         *
         * @param x the X coordinate in world space
         * @param z the Z coordinate in world space
         * @return the Y coordinate in world space, or NaN if there is no ground
         * @throws IOException if the height can't be read
         */
        public float getHeight(double x, double z) throws IOException;
    }
}
