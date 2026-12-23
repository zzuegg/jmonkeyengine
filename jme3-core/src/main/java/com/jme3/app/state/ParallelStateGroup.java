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
import com.jme3.parallel.TaskGraph;
import com.jme3.profile.AppProfiler;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Spatial;
import com.jme3.scene.threadwarden.SceneGraphThreadWarden;
import java.util.Arrays;
import java.util.List;

/**
 * A sequence of parallel states without an ordinary state in between.
 */
final class ParallelStateGroup {

    private final Application app;
    private final ParallelAppState[] states;
    private final AppStateAccess[] accesses;
    /**
     * Whether each state has been updated in the current frame.
     */
    private final boolean[] updated;
    private final TaskGraph graph = new TaskGraph();
    private final boolean prepareScene;
    private float tpf;

    ParallelStateGroup(Application app, List<ParallelAppState> stateList) {
        this.app = app;
        int count = stateList.size();
        states = stateList.toArray(new ParallelAppState[0]);
        accesses = new AppStateAccess[count];
        updated = new boolean[count];

        int sceneReaders = 0;
        for (int i = 0; i < count; i++) {
            accesses[i] = new AppStateAccess(states[i]);
            states[i].declareAccess(accesses[i]);
            if (accesses[i].readsScene()) {
                sceneReaders++;
            }

            int[] dependencies = new int[i];
            int dependencyCount = 0;
            for (int j = 0; j < i; j++) {
                if (accesses[i].conflictsWith(accesses[j])) {
                    dependencies[dependencyCount++] = j;
                }
            }
            dependencies = Arrays.copyOf(dependencies, dependencyCount);

            int index = i;
            Runnable task = () -> updateInParallel(index);
            if (accesses[i].isMainThread()) {
                graph.addForOwner(task, dependencies);
            } else {
                graph.add(task, dependencies);
            }
        }
        prepareScene = sceneReaders > 1;
    }

    /**
     * Updates all enabled states.
     *
     * @param executor the executor to use, or null for sequential updates
     * @param tpf time per frame (in seconds)
     */
    void update(ParallelExecutor executor, float tpf) {
        this.tpf = tpf;
        AppProfiler profiler = app == null ? null : app.getAppProfiler();
        if (executor == null) {
            for (int i = 0; i < states.length; i++) {
                updated[i] = states[i].isEnabled();
                if (updated[i]) {
                    if (profiler != null) {
                        profiler.appSubStep(states[i].getClass().getSimpleName());
                    }
                    states[i].update(tpf);
                }
            }
        } else {
            if (profiler != null) {
                // Profilers only know about one thread.
                profiler.appSubStep("ParallelAppStates");
            }
            if (prepareScene) {
                prepareSceneForReaders();
            }
            executor.run(graph);
        }

        for (int i = 0; i < states.length; i++) {
            if (updated[i]) {
                states[i].applyUpdate(tpf);
            }
        }
    }

    private void updateInParallel(int index) {
        ParallelAppState state = states[index];
        updated[index] = state.isEnabled();
        if (!updated[index]) {
            return;
        }
        boolean writesScene = accesses[index].writesScene();
        Object previousPermit = writesScene
                ? SceneGraphThreadWarden.permitAll()
                : SceneGraphThreadWarden.permitNothing();
        try {
            state.update(tpf);
            if (writesScene && prepareScene) {
                prepareSceneForReaders();
            }
        } finally {
            SceneGraphThreadWarden.restorePermit(previousPermit);
        }
    }

    /**
     * World transforms and bounds are computed on demand, which modifies the
     * scene. Do it now, so that several threads can read them.
     */
    private void prepareSceneForReaders() {
        if (app == null || app.getRenderManager() == null) {
            return;
        }
        RenderManager renderManager = app.getRenderManager();
        prepareScenes(renderManager.getPreViews());
        prepareScenes(renderManager.getMainViews());
        prepareScenes(renderManager.getPostViews());
    }

    private static void prepareScenes(List<ViewPort> viewPorts) {
        for (ViewPort viewPort : viewPorts) {
            for (Spatial scene : viewPort.getScenes()) {
                scene.getWorldBound();
            }
        }
    }
}
