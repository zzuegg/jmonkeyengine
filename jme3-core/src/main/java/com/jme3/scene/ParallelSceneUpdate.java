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
package com.jme3.scene;

import com.jme3.parallel.ParallelExecutor;
import com.jme3.scene.control.Control;
import com.jme3.scene.control.ParallelControl;
import com.jme3.scene.threadwarden.SceneGraphThreadWarden;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Updates a scene on several threads. Each instance belongs to one root node.
 *
 * <p>The geometric update splits the scene into branches. This is safe because
 * a spatial depends only on its parent, which is updated before, and because the
 * bounds of a parent are computed after all children are done.
 *
 * <p>The logical update runs the controls. Those that support it run in
 * parallel, in stages: when the next control of a spatial has to run on the
 * owner thread, the spatial waits until no parallel update is running any more.
 * The order of controls on one spatial is kept, and so is the order between a
 * spatial and its descendants. If nothing can run in parallel, the order is the
 * same as without an executor.
 */
final class ParallelSceneUpdate {

    /**
     * Branches with fewer spatials in total are not worth waking up a thread.
     */
    private static final int MIN_SPLIT = 512;
    /**
     * Number of spatials that make up a reasonable amount of work.
     */
    private static final int MIN_CHUNK = 128;
    private static final int MIN_ENTRY_SPLIT = 2;

    private static final Entry[] NO_ENTRIES = {};

    final ParallelExecutor executor;

    private Spatial[] cachedUpdateList;
    private Entry[] topLevel = NO_ENTRIES;
    private final Queue<Entry> newlyBlocked = new ConcurrentLinkedQueue<>();

    ParallelSceneUpdate(ParallelExecutor executor) {
        this.executor = executor;
    }

    /**
     * Drops references to the scene.
     */
    void reset() {
        cachedUpdateList = null;
        topLevel = NO_ENTRIES;
        newlyBlocked.clear();
    }

    // ------------------------------------------------------------------------
    // Geometric state

    /**
     * Updates the geometric state of a node's children.
     *
     * @param node the parent (not null)
     * @param children the node's children (not null, unaffected)
     * @param updateGlobalLights true to refresh the lights of all children
     */
    void updateChildren(Node node, Spatial[] children, boolean updateGlobalLights) {
        if (shouldSplit(children, updateGlobalLights)) {
            int grain = getGrain(children);
            executor.parallelFor(children.length, grain,
                    (from, to) -> updateRange(children, from, to, updateGlobalLights));
        } else {
            updateRange(children, 0, children.length, updateGlobalLights);
        }

        int size = 1;
        for (Spatial child : children) {
            size += sizeOf(child);
        }
        node.branchSize = size;
    }

    private boolean shouldSplit(Spatial[] children, boolean updateGlobalLights) {
        if (children.length < 2 || !executor.hasIdleThreads()) {
            return false;
        }
        int dirty = 0;
        int dirtySize = 0;
        for (Spatial child : children) {
            if (updateGlobalLights || child.refreshFlags != 0) {
                dirty++;
                dirtySize += sizeOf(child);
                if (dirty > 1 && dirtySize >= MIN_SPLIT) {
                    return true;
                }
            }
        }
        return false;
    }

    private int getGrain(Spatial[] children) {
        long size = 0;
        for (Spatial child : children) {
            size += sizeOf(child);
        }
        long grain = MIN_CHUNK * (long) children.length / size;
        long maxGrain = children.length / (executor.getParallelism() * 4L);
        return (int) Math.max(1, Math.min(grain, maxGrain));
    }

    /**
     * Returns the number of spatials in a branch as of its last update.
     */
    private static int sizeOf(Spatial spatial) {
        if (spatial instanceof Node) {
            Node node = (Node) spatial;
            return Math.max(node.branchSize, node.getQuantity() + 1);
        }
        return 1;
    }

    private void updateRange(Spatial[] children, int from, int to, boolean updateGlobalLights) {
        List<Spatial> ownerOnly = null;
        for (int i = from; i < to; i++) {
            Spatial child = children[i];
            if (updateGlobalLights) {
                child.refreshFlags |= Spatial.RF_LIGHTLIST | Spatial.RF_GLOBAL_LIGHTS;
            }

            Class<?> type = child.getClass();
            if (type == Geometry.class) {
                child.updateGeometricState();
            } else if (type == Node.class) {
                ((Node) child).updateGeometricState(this);
            } else {
                SpatialUpdateTraits traits = SpatialUpdateTraits.of(type);
                if (child.refreshFlags == 0 && !traits.customGeometricUpdate) {
                    continue;
                }
                if (traits.geometricUpdateSafe && !(child instanceof GeometryGroupNode
                        && hasUnsafeDescendant((Node) child))) {
                    if (child instanceof Node && !traits.customGeometricUpdate && canSplit((Node) child)) {
                        ((Node) child).updateGeometricState(this);
                    } else {
                        updateCustom(child);
                    }
                } else if (ParallelExecutor.getOwnerThread() == Thread.currentThread()) {
                    updateCustom(child);
                } else {
                    // Going through the owner is slow, so do it only once.
                    if (ownerOnly == null) {
                        ownerOnly = new ArrayList<>();
                    }
                    ownerOnly.add(child);
                }
            }
        }

        if (ownerOnly != null) {
            List<Spatial> spatials = ownerOnly;
            ParallelExecutor.runOnOwner(() -> {
                for (Spatial spatial : spatials) {
                    updateCustom(spatial);
                }
            });
        }
    }

    /**
     * Calls the public update method, which may be overridden, in a way that
     * still allows Node's implementation to run in parallel.
     */
    private void updateCustom(Spatial spatial) {
        Object previousPermit = SceneGraphThreadWarden.permitBranch(spatial);
        try {
            if (spatial instanceof Node && canSplit((Node) spatial)) {
                Node node = (Node) spatial;
                ParallelSceneUpdate previous = node.parallelUpdate;
                node.parallelUpdate = this;
                try {
                    node.updateGeometricState();
                } finally {
                    node.parallelUpdate = previous;
                }
            } else {
                spatial.updateGeometricState();
            }
        } finally {
            SceneGraphThreadWarden.restorePermit(previousPermit);
        }
    }

    /**
     * Tests for descendants with unknown update methods. Needed for branches that
     * are updated as a whole.
     */
    private static boolean hasUnsafeDescendant(Node node) {
        for (Spatial child : node.children.getArray()) {
            Class<?> type = child.getClass();
            if (type == Geometry.class) {
                continue;
            }
            if (type != Node.class && !SpatialUpdateTraits.of(type).geometricUpdateSafe) {
                return true;
            }
            if (child instanceof Node && hasUnsafeDescendant((Node) child)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tests whether the children of a node are independent of each other.
     */
    static boolean canSplit(Node node) {
        return !(node instanceof GeometryGroupNode);
    }

    // ------------------------------------------------------------------------
    // Logical state

    /**
     * Updates the logical state of all spatials in a root node's update list.
     *
     * @param updateList the spatials to update, parents first (not null)
     * @param tpf time per frame (in seconds)
     */
    void updateLogicalState(Spatial[] updateList, float tpf) {
        if (cachedUpdateList != updateList) {
            buildEntries(updateList);
            cachedUpdateList = updateList;
        }

        boolean completed = false;
        try {
            runStages(tpf);
            completed = true;
        } finally {
            if (!completed) {
                // The entries are in an undefined state.
                reset();
            }
        }
    }

    private void buildEntries(Spatial[] updateList) {
        List<Entry> top = new ArrayList<>();
        List<Entry> path = new ArrayList<>();
        for (int i = 0; i < updateList.length; i++) {
            Entry entry = new Entry(updateList[i], i);
            while (!path.isEmpty() && !isAncestor(path.get(path.size() - 1).spatial, entry.spatial)) {
                path.remove(path.size() - 1).finishBuilding();
            }
            if (path.isEmpty()) {
                top.add(entry);
            } else {
                path.get(path.size() - 1).childList.add(entry);
            }
            path.add(entry);
        }
        for (int i = path.size() - 1; i >= 0; i--) {
            path.get(i).finishBuilding();
        }
        topLevel = top.toArray(NO_ENTRIES);
    }

    private static boolean isAncestor(Spatial ancestor, Spatial spatial) {
        return ancestor instanceof Node && spatial.hasAncestor((Node) ancestor);
    }

    private void runStages(float tpf) {
        List<Entry> ready = new ArrayList<>(topLevel.length);
        List<Entry> blocked = new ArrayList<>();
        for (Entry entry : topLevel) {
            (entry.isKnownToBlock() ? blocked : ready).add(entry);
        }

        while (true) {
            if (!ready.isEmpty()) {
                runInParallel(ready.toArray(NO_ENTRIES), tpf);
                ready.clear();
                if (!newlyBlocked.isEmpty()) {
                    blocked.addAll(newlyBlocked);
                    newlyBlocked.clear();
                    blocked.sort(Comparator.comparingInt(entry -> entry.index));
                }
            }
            if (blocked.isEmpty()) {
                return;
            }
            for (Entry entry : blocked) {
                runOnOwner(entry, tpf, ready);
            }
            blocked.clear();
        }
    }

    private void runInParallel(Entry[] entries, float tpf) {
        // World transforms are computed on demand. Do it now for the spatials
        // that several entries depend on.
        for (Entry entry : entries) {
            Node parent = entry.spatial.getParent();
            if (parent != null) {
                parent.checkDoTransformUpdate();
            }
        }

        if (entries.length < MIN_ENTRY_SPLIT) {
            for (Entry entry : entries) {
                runParallelPart(entry, tpf);
            }
            return;
        }

        int grain = Math.max(1, entries.length / (executor.getParallelism() * 8));
        Spatial.beginConcurrentUpdate();
        try {
            executor.parallelFor(entries.length, grain, (from, to) -> {
                for (int i = from; i < to; i++) {
                    runParallelPart(entries[i], tpf);
                }
            });
        } finally {
            Spatial.endConcurrentUpdate();
        }
    }

    /**
     * Runs the controls of an entry and its descendants up to the first one that
     * has to run on the owner thread.
     */
    private void runParallelPart(Entry entry, float tpf) {
        Object previousPermit = SceneGraphThreadWarden.permitBranch(entry.spatial);
        try {
            entry.start();
            if (entry.custom) {
                if (!entry.isCustomUpdateSafe()) {
                    newlyBlocked.add(entry);
                    return;
                }
                entry.spatial.updateLogicalState(tpf);
            } else {
                while (entry.hasNext()) {
                    if (!entry.isNextSafe()) {
                        newlyBlocked.add(entry);
                        return;
                    }
                    entry.runNext(tpf);
                }
            }
            entry.finish();

            if (entry.children.length >= MIN_ENTRY_SPLIT && executor.hasIdleThreads()) {
                runInParallel(entry.children, tpf);
            } else {
                for (Entry child : entry.children) {
                    runParallelPart(child, tpf);
                }
            }
        } finally {
            SceneGraphThreadWarden.restorePermit(previousPermit);
        }
    }

    /**
     * Runs the controls of an entry and its descendants, up to those that can
     * run in parallel again.
     */
    private void runOnOwner(Entry entry, float tpf, List<Entry> ready) {
        entry.start();
        if (entry.custom) {
            entry.spatial.updateLogicalState(tpf);
        } else {
            // The first one is known to be unsafe.
            while (entry.hasNext()) {
                entry.runNext(tpf);
                if (entry.hasNext() && entry.isNextCandidate()) {
                    ready.add(entry);
                    return;
                }
            }
        }
        entry.finish();

        for (Entry child : entry.children) {
            if (child.isKnownToBlock()) {
                runOnOwner(child, tpf, ready);
            } else {
                ready.add(child);
            }
        }
    }

    /**
     * A spatial that needs logical updates, and the progress made on it.
     */
    private static final class Entry {

        final Spatial spatial;
        final int index;
        final boolean custom;
        private final boolean customSafe;
        /**
         * True if the spatial is below a group node. Changes to a grouped
         * geometry also change the group node, which others depend on.
         */
        private final boolean ownerOnly;
        /**
         * The closest descendants that need logical updates.
         */
        Entry[] children = NO_ENTRIES;
        List<Entry> childList = new ArrayList<>(0);
        /**
         * The controls to update in this frame, or null if not started.
         */
        private Control[] controls;
        private int next;

        Entry(Spatial spatial, int index) {
            this.spatial = spatial;
            this.index = index;
            SpatialUpdateTraits traits = SpatialUpdateTraits.of(spatial.getClass());
            this.custom = traits.customLogicalUpdate;
            this.ownerOnly = hasGroupAncestor(spatial);
            this.customSafe = traits.logicalUpdateSafe && !ownerOnly;
        }

        void finishBuilding() {
            children = childList.toArray(NO_ENTRIES);
            childList = null;
        }

        void start() {
            if (controls == null) {
                controls = spatial.controls.getArray();
                next = 0;
            }
        }

        void finish() {
            controls = null;
        }

        boolean hasNext() {
            return next < controls.length;
        }

        void runNext(float tpf) {
            controls[next++].update(tpf);
        }

        /**
         * Tests cheaply whether the next control could possibly run in parallel.
         */
        boolean isNextCandidate() {
            return !ownerOnly && controls[next] instanceof ParallelControl;
        }

        boolean isNextSafe() {
            return !ownerOnly && isSafe(controls[next]);
        }

        boolean isCustomUpdateSafe() {
            if (!customSafe) {
                return false;
            }
            for (Control control : controls) {
                if (!isSafe(control)) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Tests cheaply whether an entry that hasn't been started needs the
         * owner thread right away.
         */
        boolean isKnownToBlock() {
            if (custom) {
                return !customSafe;
            }
            // Don't start yet: the controls may still change until then.
            Control[] current = spatial.controls.getArray();
            return current.length > 0 && (ownerOnly || !(current[0] instanceof ParallelControl));
        }

        private static boolean hasGroupAncestor(Spatial spatial) {
            for (Node node = spatial.getParent(); node != null; node = node.getParent()) {
                if (node instanceof GeometryGroupNode) {
                    return true;
                }
            }
            return false;
        }

        private static boolean isSafe(Control control) {
            return control instanceof ParallelControl && ((ParallelControl) control).canUpdateInParallel();
        }
    }
}
