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
package com.jme3.parallel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A set of tasks and the order constraints between them. Run it with
 * {@link ParallelExecutor#run(TaskGraph)}, as often as needed. A graph must not
 * be modified while it is being run.
 *
 * <p>A task can only depend on tasks that were added before it, so a graph never
 * contains cycles, and the order in which tasks were added is always a valid
 * sequential order.
 */
public final class TaskGraph {

    private final List<Task> tasks = new ArrayList<>();

    /**
     * Adds a task that can run on any thread.
     *
     * @param task the task (not null)
     * @param dependencies the tasks that must be finished before this one
     * starts, as returned when they were added
     * @return the identifier of the new task
     */
    public int add(Runnable task, int... dependencies) {
        return add(task, false, dependencies);
    }

    /**
     * Adds a task that only runs on the thread that runs the graph, or, if that
     * is a worker thread itself, on the thread that owns its work.
     *
     * @param task the task (not null)
     * @param dependencies the tasks that must be finished before this one
     * starts, as returned when they were added
     * @return the identifier of the new task
     */
    public int addForOwner(Runnable task, int... dependencies) {
        return add(task, true, dependencies);
    }

    /**
     * Returns the number of tasks in the graph.
     *
     * @return the count (&ge;0)
     */
    public int size() {
        return tasks.size();
    }

    private int add(Runnable task, boolean ownerOnly, int... dependencies) {
        if (task == null) {
            throw new IllegalArgumentException("task cannot be null");
        }
        int index = tasks.size();
        for (int dependency : dependencies) {
            if (dependency < 0 || dependency >= index) {
                throw new IllegalArgumentException("Unknown dependency: " + dependency);
            }
        }
        for (int dependency : dependencies) {
            tasks.get(dependency).addDependent(index);
        }
        tasks.add(new Task(task, ownerOnly, dependencies.length));
        return index;
    }

    Runnable getTask(int index) {
        return tasks.get(index).runnable;
    }

    boolean isOwnerOnly(int index) {
        return tasks.get(index).ownerOnly;
    }

    int getDependencyCount(int index) {
        return tasks.get(index).dependencyCount;
    }

    int[] getDependents(int index) {
        return tasks.get(index).dependents;
    }

    private static final class Task {

        private static final int[] NONE = {};

        private final Runnable runnable;
        private final boolean ownerOnly;
        private final int dependencyCount;
        private int[] dependents = NONE;

        Task(Runnable runnable, boolean ownerOnly, int dependencyCount) {
            this.runnable = runnable;
            this.ownerOnly = ownerOnly;
            this.dependencyCount = dependencyCount;
        }

        void addDependent(int index) {
            int[] longer = Arrays.copyOf(dependents, dependents.length + 1);
            longer[dependents.length] = index;
            dependents = longer;
        }
    }
}
