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
package com.jme3.app.state;

import com.jme3.app.Application;
import com.jme3.parallel.ParallelExecutor;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;

/**
 * Makes an application use several threads for its updates. To turn it on:
 *
 * <pre>stateManager.attach(new MultiThreadingAppState());</pre>
 *
 * <p>While this state is attached and enabled,
 * <ul>
 * <li>the scenes of the application's main viewport are updated in parallel, as
 * described in {@link Node#setUpdateExecutor}, and
 * <li>app states that implement {@link ParallelAppState} are updated in parallel.
 * </ul>
 * Ordinary controls and app states still run on the main thread.
 *
 * <p>Scenes that are attached to the viewport later on, or that belong to other
 * viewports, can be given the same executor with {@code setUpdateExecutor()}.
 */
public class MultiThreadingAppState extends BaseAppState {

    private final ParallelExecutor sharedExecutor;
    private ParallelExecutor executor;
    private final List<Node> scenes = new ArrayList<>();

    /**
     * Creates a state that uses all available processors.
     */
    public MultiThreadingAppState() {
        this(null);
    }

    /**
     * Creates a state that uses an existing executor.
     *
     * @param executor the executor to use (alias created, not closed by this
     * state), or null to create one when the state is initialized
     */
    public MultiThreadingAppState(ParallelExecutor executor) {
        this.sharedExecutor = executor;
    }

    /**
     * Returns the executor. It can be used for other work, too.
     *
     * @return the executor, or null if the state isn't initialized and wasn't
     * created with one
     */
    public ParallelExecutor getExecutor() {
        return executor == null ? sharedExecutor : executor;
    }

    @Override
    protected void initialize(Application app) {
        executor = sharedExecutor == null ? new ParallelExecutor() : sharedExecutor;
    }

    @Override
    protected void cleanup(Application app) {
        if (sharedExecutor == null) {
            executor.close();
        }
        executor = null;
    }

    @Override
    protected void onEnable() {
        getStateManager().setParallelExecutor(executor);
        ViewPort viewPort = getApplication().getViewPort();
        if (viewPort != null) {
            for (Spatial scene : viewPort.getScenes()) {
                if (scene instanceof Node && ((Node) scene).getUpdateExecutor() == null) {
                    ((Node) scene).setUpdateExecutor(executor);
                    scenes.add((Node) scene);
                }
            }
        }
    }

    @Override
    protected void onDisable() {
        if (getStateManager().getParallelExecutor() == executor) {
            getStateManager().setParallelExecutor(null);
        }
        for (Node scene : scenes) {
            if (scene.getUpdateExecutor() == executor) {
                scene.setUpdateExecutor(null);
            }
        }
        scenes.clear();
    }
}
