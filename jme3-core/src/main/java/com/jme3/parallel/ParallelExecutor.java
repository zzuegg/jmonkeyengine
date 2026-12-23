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

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

/**
 * Runs short pieces of per-frame work on several threads.
 *
 * <p>Every call blocks until all of its work is finished, so to the caller a
 * parallel operation looks like an ordinary method call. The calling thread
 * always takes part in the work. As a consequence, calls can be nested without
 * risk of running out of threads, and everything still works, sequentially, if
 * there are no worker threads or if the executor has been closed.
 *
 * <p>The thread that makes the outermost call is the <i>owner</i> of all work
 * started by it, directly or indirectly. Work that has thread affinity can be
 * sent back to the owner with {@link #runOnOwner(Runnable)}. For work started
 * by an application's update loop, the owner is the application's main thread.
 *
 * <p>Worker threads are daemon threads. They use no CPU time while there is
 * nothing to do. One executor should be shared by everything in an application
 * that has work to spread, so that the threads don't compete for cores.
 */
public final class ParallelExecutor implements AutoCloseable {

    private static final int SPINS = 200;
    private static final long WAIT_NANOS = 50_000L;
    private static final AtomicInteger THREAD_NUMBER = new AtomicInteger();

    private static final ThreadLocal<ThreadState> STATE = ThreadLocal.withInitial(ThreadState::new);

    private final Worker[] workers;
    private final Queue<Work> open = new ConcurrentLinkedQueue<>();
    /**
     * Number of threads that are looking for something to do.
     */
    private final AtomicInteger idle = new AtomicInteger();
    private volatile boolean closed = false;

    /**
     * Creates an executor that uses all available processors: one worker thread
     * for each processor but one, which is left to the calling thread.
     */
    public ParallelExecutor() {
        this(Math.max(0, Runtime.getRuntime().availableProcessors() - 1));
    }

    /**
     * Creates an executor with a specific number of worker threads.
     *
     * @param workerCount the number of threads to create in addition to the
     * calling thread (&ge;0)
     */
    public ParallelExecutor(int workerCount) {
        if (workerCount < 0) {
            throw new IllegalArgumentException("workerCount cannot be negative: " + workerCount);
        }
        workers = new Worker[workerCount];
        for (int i = 0; i < workerCount; i++) {
            workers[i] = new Worker("jME worker " + THREAD_NUMBER.incrementAndGet());
        }
        for (Worker worker : workers) {
            worker.start();
        }
    }

    /**
     * Returns the number of threads that can work at the same time, including
     * the calling thread.
     *
     * @return the number of threads (&ge;1)
     */
    public int getParallelism() {
        return closed ? 1 : workers.length + 1;
    }

    /**
     * Tests whether a thread is currently waiting for work. Recursive
     * algorithms can use this to avoid splitting work that nobody would pick up.
     *
     * @return true if at least one thread is idle
     */
    public boolean hasIdleThreads() {
        return !closed && idle.get() > 0;
    }

    /**
     * Splits the indices from 0 to {@code count - 1} into ranges, processes them
     * on all available threads, and returns when all are done.
     *
     * <p>If a range throws, ranges that haven't been started are skipped, and
     * the exception of the lowest failed range is rethrown to the caller once
     * the running ones have finished.
     *
     * @param count the number of indices (&ge;0)
     * @param grain the number of indices to process at a time (&ge;1). Ranges
     * should take at least a few microseconds each.
     * @param task the work to do (not null)
     */
    public void parallelFor(int count, int grain, RangeTask task) {
        if (grain < 1) {
            throw new IllegalArgumentException("grain must be positive: " + grain);
        }
        if (count <= 0) {
            return;
        }
        if (count <= grain || getParallelism() == 1) {
            task.run(0, count);
            return;
        }
        RangeWork work = new RangeWork(count, grain, task);
        execute(work, (count - 1) / grain);
    }

    /**
     * Runs all tasks of a graph, respecting their dependencies, and returns when
     * all are done.
     *
     * <p>If a task throws, tasks that haven't been started are skipped, and the
     * exception of the failed task that was added first is rethrown to the
     * caller once the running ones have finished.
     *
     * @param graph the tasks to run (not null, unaffected)
     */
    public void run(TaskGraph graph) {
        if (graph.size() == 0) {
            return;
        }
        GraphWork work = new GraphWork(this, graph);
        execute(work, work.readyCount() - 1);
    }

    /**
     * Runs a task on the thread that owns the current work, and returns when it
     * is done. Outside of parallel work, and on the owner itself, the task is
     * simply run.
     *
     * @param task the task to run (not null)
     */
    public static void runOnOwner(Runnable task) {
        Work work = STATE.get().work;
        if (work == null || work.scope.owner == Thread.currentThread()) {
            task.run();
            return;
        }
        OwnerTask ownerTask = new OwnerTask(task, work);
        work.scope.ownerTasks.add(ownerTask);
        LockSupport.unpark(work.scope.owner);
        ownerTask.await();
    }

    /**
     * Returns the thread on whose behalf the current thread is working.
     *
     * @return the owner of the current work, or the current thread if it isn't
     * executing parallel work (not null)
     */
    public static Thread getOwnerThread() {
        Work work = STATE.get().work;
        return work == null ? Thread.currentThread() : work.scope.owner;
    }

    /**
     * Stops the worker threads. Work in progress is completed. The executor can
     * still be used afterwards, but it runs everything on the calling thread.
     */
    @Override
    public void close() {
        closed = true;
        for (Worker worker : workers) {
            LockSupport.unpark(worker);
        }
    }

    /**
     * Returns the object set by {@link #setContext(java.lang.Object)}.
     *
     * @return the current context, or null if none
     */
    public static Object getContext() {
        return STATE.get().context;
    }

    /**
     * Attaches an object to the current thread that is also visible to all work
     * started from here, on whatever thread it runs. When a piece of work ends,
     * the previous context of its thread is restored.
     *
     * @param context the new context, or null for none
     */
    public static void setContext(Object context) {
        STATE.get().context = context;
    }

    private void execute(Work work, int helpers) {
        Work parent = STATE.get().work;
        work.parent = parent;
        work.scope = parent == null ? new Scope(Thread.currentThread()) : parent.scope;
        work.waiter = Thread.currentThread();
        work.context = getContext();

        // Even without workers, the owner has to be able to find this.
        open.add(work);
        wakeWorkers(helpers);
        try {
            boolean waiting = false;
            int spins = 0;
            while (!work.isDone()) {
                if (work.runSome() || runOwnerTask(work) || helpDescendant(work)) {
                    if (waiting) {
                        idle.decrementAndGet();
                        waiting = false;
                    }
                    spins = 0;
                    continue;
                }
                if (!waiting) {
                    idle.incrementAndGet();
                    waiting = true;
                }
                if (spins < SPINS) {
                    spins++;
                    Thread.onSpinWait();
                } else {
                    // Woken explicitly when the work is done or an owner task
                    // arrives. The timeout lets this thread notice nested work.
                    LockSupport.parkNanos(this, WAIT_NANOS);
                }
            }
            if (waiting) {
                idle.decrementAndGet();
            }
        } finally {
            open.remove(work);
        }
        work.rethrow();
    }

    /**
     * Runs a waiting owner task if the current thread is the owner. Only tasks
     * that were started from within the awaited work are eligible: whatever the
     * caller is in the middle of must not be interleaved with unrelated work.
     */
    private boolean runOwnerTask(Work awaited) {
        Scope scope = awaited.scope;
        if (scope.owner != Thread.currentThread() || scope.ownerTasks.isEmpty()) {
            return false;
        }
        for (OwnerTask task : scope.ownerTasks) {
            if (task.work.isWithin(awaited) && scope.ownerTasks.remove(task)) {
                task.run();
                return true;
            }
        }
        return false;
    }

    private boolean helpDescendant(Work awaited) {
        for (Work work : open) {
            if (work != awaited && work.isWithin(awaited) && work.runSome()) {
                return true;
            }
        }
        return false;
    }

    private boolean hasOpenWork() {
        for (Work work : open) {
            if (work.hasClaimable()) {
                return true;
            }
        }
        return false;
    }

    private void wakeWorkers(int count) {
        for (int i = 0; i < workers.length && count > 0; i++) {
            Worker worker = workers[i];
            if (worker.parked) {
                worker.parked = false;
                LockSupport.unpark(worker);
                count--;
            }
        }
    }

    private final class Worker extends Thread {

        private volatile boolean parked = false;

        Worker(String name) {
            super(name);
            setDaemon(true);
        }

        @Override
        public void run() {
            int spins = 0;
            idle.incrementAndGet();
            while (!closed) {
                if (hasOpenWork()) {
                    idle.decrementAndGet();
                    for (Work work : open) {
                        while (work.runSome()) {
                            spins = 0;
                        }
                    }
                    idle.incrementAndGet();
                } else if (spins < SPINS) {
                    spins++;
                    Thread.onSpinWait();
                } else {
                    // Announce first, then look again: whoever adds work does
                    // these two steps in the opposite order.
                    parked = true;
                    if (!hasOpenWork() && !closed) {
                        LockSupport.park(ParallelExecutor.this);
                    }
                    parked = false;
                    spins = 0;
                }
            }
            idle.decrementAndGet();
        }
    }

    private static final class ThreadState {
        /**
         * The work that the thread is currently executing, or null.
         */
        private Work work;
        private Object context;
    }

    /**
     * What all work started by one outermost call has in common.
     */
    private static final class Scope {

        private final Thread owner;
        private final Queue<OwnerTask> ownerTasks = new ConcurrentLinkedQueue<>();

        Scope(Thread owner) {
            this.owner = owner;
        }
    }

    private static final class OwnerTask {

        private final Runnable task;
        private final Work work;
        private final Object context = getContext();
        private final Thread submitter = Thread.currentThread();
        private Throwable error;
        private volatile boolean done = false;

        OwnerTask(Runnable task, Work work) {
            this.task = task;
            this.work = work;
        }

        void run() {
            ThreadState state = STATE.get();
            Work previousWork = state.work;
            Object previousContext = state.context;
            state.work = work;
            state.context = context;
            try {
                task.run();
            } catch (Throwable t) {
                error = t;
            } finally {
                state.work = previousWork;
                state.context = previousContext;
                done = true;
                LockSupport.unpark(submitter);
            }
        }

        void await() {
            int spins = 0;
            while (!done) {
                if (spins < SPINS) {
                    spins++;
                    Thread.onSpinWait();
                } else {
                    LockSupport.park(this);
                }
            }
            if (error != null) {
                throw ParallelExecutor.<RuntimeException>sneakyThrow(error);
            }
        }
    }

    /**
     * Something that several threads can contribute to.
     */
    private abstract static class Work {

        private Work parent;
        private Scope scope;
        private Object context;
        private Thread waiter;
        private Throwable error;
        private int errorIndex;

        /**
         * Claims and runs one piece of the work.
         *
         * @return false if there was nothing to claim
         */
        abstract boolean runSome();

        abstract boolean hasClaimable();

        abstract boolean isDone();

        abstract void cancel();

        final boolean isOwnerThread() {
            return scope.owner == Thread.currentThread();
        }

        final void wakeOwner() {
            LockSupport.unpark(scope.owner);
        }

        final void wakeWaiter() {
            LockSupport.unpark(waiter);
        }

        final boolean isWithin(Work ancestor) {
            for (Work work = this; work != null; work = work.parent) {
                if (work == ancestor) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Runs a piece of this work, and records its exception, if any.
         *
         * @param index the position of the piece in sequential order
         */
        final void runPiece(int index, Runnable piece) {
            ThreadState state = STATE.get();
            Work previousWork = state.work;
            Object previousContext = state.context;
            state.work = this;
            state.context = context;
            try {
                piece.run();
            } catch (Throwable t) {
                fail(index, t);
                cancel();
            } finally {
                state.work = previousWork;
                state.context = previousContext;
            }
        }

        final synchronized void fail(int index, Throwable t) {
            if (error == null) {
                error = t;
                errorIndex = index;
            } else if (index < errorIndex) {
                if (t != error) {
                    t.addSuppressed(error);
                }
                error = t;
                errorIndex = index;
            } else if (t != error) {
                error.addSuppressed(t);
            }
        }

        final synchronized void rethrow() {
            if (error != null) {
                throw ParallelExecutor.<RuntimeException>sneakyThrow(error);
            }
        }
    }

    private static final class RangeWork extends Work {

        private final int count;
        private final int grain;
        private final RangeTask task;
        private final int chunks;
        private final AtomicInteger nextChunk = new AtomicInteger();
        private final AtomicInteger unfinished;
        private volatile boolean cancelled = false;

        RangeWork(int count, int grain, RangeTask task) {
            this.count = count;
            this.grain = grain;
            this.task = task;
            this.chunks = (count - 1) / grain + 1;
            this.unfinished = new AtomicInteger(chunks);
        }

        @Override
        boolean hasClaimable() {
            return nextChunk.get() < chunks;
        }

        @Override
        boolean isDone() {
            return unfinished.get() == 0;
        }

        @Override
        void cancel() {
            cancelled = true;
        }

        @Override
        boolean runSome() {
            // The first check keeps the counter from growing while waiting.
            if (nextChunk.get() >= chunks) {
                return false;
            }
            int chunk = nextChunk.getAndIncrement();
            if (chunk >= chunks) {
                return false;
            }
            if (!cancelled) {
                int from = chunk * grain;
                int to = Math.min(count - from, grain) + from;
                runPiece(chunk, () -> task.run(from, to));
            }
            if (unfinished.decrementAndGet() == 0) {
                wakeWaiter();
            }
            return true;
        }
    }

    private static final class GraphWork extends Work {

        private final ParallelExecutor executor;
        private final TaskGraph graph;
        private final AtomicInteger[] blockers;
        private final Queue<Integer> ready = new ConcurrentLinkedQueue<>();
        private final Queue<Integer> readyForOwner = new ConcurrentLinkedQueue<>();
        private final AtomicInteger unfinished;
        private volatile boolean cancelled = false;

        GraphWork(ParallelExecutor executor, TaskGraph graph) {
            this.executor = executor;
            this.graph = graph;
            int size = graph.size();
            unfinished = new AtomicInteger(size);
            blockers = new AtomicInteger[size];
            for (int i = 0; i < size; i++) {
                int count = graph.getDependencyCount(i);
                blockers[i] = new AtomicInteger(count);
                if (count == 0) {
                    (graph.isOwnerOnly(i) ? readyForOwner : ready).add(i);
                }
            }
        }

        int readyCount() {
            return ready.size() + (readyForOwner.isEmpty() ? 0 : 1);
        }

        @Override
        boolean hasClaimable() {
            return !ready.isEmpty();
        }

        @Override
        boolean isDone() {
            return unfinished.get() == 0;
        }

        @Override
        void cancel() {
            cancelled = true;
        }

        @Override
        boolean runSome() {
            Integer index = isOwnerThread() ? readyForOwner.poll() : null;
            if (index == null) {
                index = ready.poll();
            }
            if (index == null) {
                return false;
            }
            if (!cancelled) {
                runPiece(index, graph.getTask(index));
            }
            int released = 0;
            for (int dependent : graph.getDependents(index)) {
                if (blockers[dependent].decrementAndGet() == 0) {
                    if (graph.isOwnerOnly(dependent)) {
                        readyForOwner.add(dependent);
                        wakeOwner();
                    } else {
                        ready.add(dependent);
                        released++;
                    }
                }
            }
            // This thread takes one of them itself, unless it is needed for
            // something that only the owner can do.
            boolean busy = isOwnerThread() && !readyForOwner.isEmpty();
            executor.wakeWorkers(busy ? released : released - 1);
            if (unfinished.decrementAndGet() == 0) {
                wakeWaiter();
            }
            return true;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> T sneakyThrow(Throwable t) throws T {
        throw (T) t;
    }
}
