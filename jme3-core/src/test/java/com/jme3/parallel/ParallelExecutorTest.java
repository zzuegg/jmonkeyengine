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
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Tests {@link ParallelExecutor} and {@link TaskGraph}.
 */
@Timeout(value = 60, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class ParallelExecutorTest {

    private static final int[] WORKER_COUNTS = {0, 1, 3, 9};

    @Test
    public void testEveryIndexRunsExactlyOnce() {
        for (int workers : WORKER_COUNTS) {
            try (ParallelExecutor executor = new ParallelExecutor(workers)) {
                for (int count = 0; count < 200; count++) {
                    for (int grain : new int[]{1, 3, 64, Integer.MAX_VALUE}) {
                        AtomicIntegerArray hits = new AtomicIntegerArray(count);
                        executor.parallelFor(count, grain, (from, to) -> {
                            for (int i = from; i < to; i++) {
                                hits.incrementAndGet(i);
                            }
                        });
                        for (int i = 0; i < count; i++) {
                            Assertions.assertEquals(1, hits.get(i));
                        }
                    }
                }
            }
        }
    }

    @Test
    public void testNestedCalls() {
        for (int workers : WORKER_COUNTS) {
            try (ParallelExecutor executor = new ParallelExecutor(workers)) {
                for (int run = 0; run < 200; run++) {
                    AtomicInteger sum = new AtomicInteger();
                    recurse(executor, 4, sum);
                    Assertions.assertEquals(625, sum.get());
                }
            }
        }
    }

    private static void recurse(ParallelExecutor executor, int depth, AtomicInteger sum) {
        if (depth == 0) {
            sum.incrementAndGet();
            return;
        }
        executor.parallelFor(5, 1, (from, to) -> {
            for (int i = from; i < to; i++) {
                recurse(executor, depth - 1, sum);
            }
        });
    }

    @Test
    public void testWorkIsSpreadOverThreads() {
        try (ParallelExecutor executor = new ParallelExecutor(3)) {
            // Passes only if all four threads are inside the task together.
            CyclicBarrier barrier = new CyclicBarrier(4);
            executor.parallelFor(4, 1, (from, to) -> {
                try {
                    barrier.await(20, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        }
    }

    @Test
    public void testOwnerTasks() {
        Thread main = Thread.currentThread();
        for (int workers : WORKER_COUNTS) {
            try (ParallelExecutor executor = new ParallelExecutor(workers)) {
                for (int run = 0; run < 100; run++) {
                    int[] unguarded = {0};
                    executor.parallelFor(8, 1, (a, b) -> executor.parallelFor(8, 1, (from, to) -> {
                        Assertions.assertSame(main, ParallelExecutor.getOwnerThread());
                        ParallelExecutor.runOnOwner(() -> {
                            Assertions.assertSame(main, Thread.currentThread());
                            // The owner can start more parallel work from here.
                            executor.parallelFor(3, 1, (x, y) -> Thread.yield());
                            unguarded[0]++;
                        });
                    }));
                    // Without workers, everything is a single range.
                    Assertions.assertEquals(workers > 0 ? 64 : 1, unguarded[0]);
                }
            }
        }
        Assertions.assertSame(main, ParallelExecutor.getOwnerThread());
    }

    @Test
    public void testExceptionsReachTheCaller() {
        for (int workers : WORKER_COUNTS) {
            try (ParallelExecutor executor = new ParallelExecutor(workers)) {
                for (int run = 0; run < 100; run++) {
                    IllegalStateException thrown = Assertions.assertThrows(IllegalStateException.class,
                            () -> executor.parallelFor(50, 1, (from, to) -> {
                                if (from <= 10 && to > 10) {
                                    throw new IllegalStateException("expected");
                                }
                            }));
                    Assertions.assertEquals("expected", thrown.getMessage());

                    Assertions.assertThrows(IllegalStateException.class,
                            () -> executor.parallelFor(10, 1, (from, to) ->
                                    ParallelExecutor.runOnOwner(() -> {
                                        throw new IllegalStateException("expected");
                                    })));

                    // Still usable
                    AtomicInteger sum = new AtomicInteger();
                    executor.parallelFor(10, 1, (from, to) -> sum.addAndGet(to - from));
                    Assertions.assertEquals(10, sum.get());
                }
            }
        }
    }

    @Test
    public void testGraphRespectsDependencies() {
        Random random = new Random(42);
        Thread main = Thread.currentThread();
        for (int workers : WORKER_COUNTS) {
            try (ParallelExecutor executor = new ParallelExecutor(workers)) {
                for (int run = 0; run < 300; run++) {
                    int size = 1 + random.nextInt(40);
                    boolean[] done = new boolean[size];
                    AtomicInteger total = new AtomicInteger();
                    TaskGraph graph = new TaskGraph();
                    for (int i = 0; i < size; i++) {
                        int[] dependencies = random.ints(i == 0 ? 0 : random.nextInt(4), 0, Math.max(1, i))
                                .toArray();
                        int index = i;
                        boolean owner = random.nextInt(4) == 0;
                        Runnable task = () -> {
                            for (int dependency : dependencies) {
                                Assertions.assertTrue(done[dependency]);
                            }
                            if (owner) {
                                Assertions.assertSame(main, Thread.currentThread());
                            }
                            done[index] = true;
                            total.incrementAndGet();
                        };
                        int id = owner ? graph.addForOwner(task, dependencies) : graph.add(task, dependencies);
                        Assertions.assertEquals(i, id);
                    }
                    // Graphs are reusable, also from within other work.
                    executor.run(graph);
                    Assertions.assertEquals(size, total.get());
                    Arrays.fill(done, false);
                    AtomicInteger claimed = new AtomicInteger();
                    executor.parallelFor(4, 1, (from, to) -> {
                        if (claimed.getAndIncrement() == 0) {
                            executor.run(graph);
                        }
                    });
                    Assertions.assertEquals(2 * size, total.get());
                }
            }
        }
    }

    /**
     * A task for the owner doesn't keep others from starting at the same time.
     */
    @Test
    public void testOwnerTaskOverlapsWithOthers() {
        try (ParallelExecutor executor = new ParallelExecutor(1)) {
            CyclicBarrier barrier = new CyclicBarrier(2);
            Runnable meet = () -> {
                try {
                    barrier.await(20, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            };
            TaskGraph graph = new TaskGraph();
            int first = graph.addForOwner(() -> {
                try {
                    Thread.sleep(20); // so that the worker is parked
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            });
            graph.addForOwner(meet, first);
            graph.add(meet, first);
            for (int run = 0; run < 5; run++) {
                executor.run(graph);
            }
        }
    }

    /**
     * Nested work inherits the context, wherever it runs.
     */
    @Test
    public void testContext() {
        for (int workers : WORKER_COUNTS) {
            try (ParallelExecutor executor = new ParallelExecutor(workers)) {
                ParallelExecutor.setContext("outer");
                executor.parallelFor(20, 1, (a, b) -> {
                    Assertions.assertEquals("outer", ParallelExecutor.getContext());
                    ParallelExecutor.setContext(a);
                    executor.parallelFor(20, 1, (from, to) -> {
                        Assertions.assertEquals(a, ParallelExecutor.getContext());
                        ParallelExecutor.runOnOwner(
                                () -> Assertions.assertEquals(a, ParallelExecutor.getContext()));
                    });
                });
                if (workers > 0) {
                    Assertions.assertEquals("outer", ParallelExecutor.getContext());
                }
                ParallelExecutor.setContext(null);
            }
        }
    }

    @Test
    public void testGraphException() {
        try (ParallelExecutor executor = new ParallelExecutor(3)) {
            List<String> ran = Collections.synchronizedList(new ArrayList<>());
            TaskGraph graph = new TaskGraph();
            int first = graph.add(() -> {
                throw new IllegalStateException("first");
            });
            graph.add(() -> ran.add("dependent"), first);
            IllegalStateException thrown = Assertions.assertThrows(IllegalStateException.class,
                    () -> executor.run(graph));
            Assertions.assertEquals("first", thrown.getMessage());
            Assertions.assertTrue(ran.isEmpty());
        }
        TaskGraph graph = new TaskGraph();
        Assertions.assertThrows(IllegalArgumentException.class, () -> graph.add(() -> { }, 0));
    }

    @Test
    public void testClosedExecutorRunsInline() {
        ParallelExecutor executor = new ParallelExecutor(3);
        executor.close();
        Thread main = Thread.currentThread();
        AtomicInteger sum = new AtomicInteger();
        executor.parallelFor(10, 1, (from, to) -> {
            Assertions.assertSame(main, Thread.currentThread());
            sum.addAndGet(to - from);
        });
        TaskGraph graph = new TaskGraph();
        graph.add(sum::incrementAndGet, graph.addForOwner(sum::incrementAndGet));
        executor.run(graph);
        Assertions.assertEquals(12, sum.get());
        Assertions.assertEquals(1, executor.getParallelism());
    }

    @Test
    public void testSeveralOwners() throws InterruptedException {
        try (ParallelExecutor executor = new ParallelExecutor(3)) {
            AtomicInteger failures = new AtomicInteger();
            Thread[] owners = new Thread[4];
            for (int t = 0; t < owners.length; t++) {
                owners[t] = new Thread(() -> {
                    Thread self = Thread.currentThread();
                    for (int run = 0; run < 500; run++) {
                        executor.parallelFor(16, 1, (from, to) -> ParallelExecutor.runOnOwner(() -> {
                            if (Thread.currentThread() != self) {
                                failures.incrementAndGet();
                            }
                        }));
                    }
                });
                owners[t].start();
            }
            for (Thread owner : owners) {
                owner.join();
            }
            Assertions.assertEquals(0, failures.get());
        }
    }
}
