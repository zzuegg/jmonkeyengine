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
package com.jme3.scene.control;

/**
 * A control that can be updated on any thread, at the same time as controls of
 * other spatials. It makes a difference only in scenes that have an executor,
 * see {@link com.jme3.scene.Node#setUpdateExecutor}. Everywhere else, and for
 * all controls that don't implement this interface, updates run one after the
 * other on the thread that updates the scene.
 *
 * <p>While {@link Control#update(float)} runs in parallel, it may
 * <ul>
 * <li>read and modify the spatial it is attached to and everything below it,
 * <li>read the world transform of the spatial's ancestors,
 * <li>use data that nothing else modifies during the scene update.
 * </ul>
 * It must not touch any other part of the scene. In particular, it must not
 * detach its own spatial. With assertions enabled, modifications of other parts
 * of the scene are reported as errors.
 *
 * <p>{@link Control#render} is not affected and always runs on the thread that
 * renders the scene.
 */
public interface ParallelControl extends Control {

    /**
     * Tests whether the next update may run in parallel. This is asked before
     * each update, possibly on another thread than the one that updates the
     * scene. If the answer is false, the update runs on the latter.
     *
     * <p>Classes that are meant to be extended should return false for
     * subclasses they don't know, because those may do anything in their update.
     *
     * @return true if the conditions described above are met
     */
    boolean canUpdateInParallel();
}
