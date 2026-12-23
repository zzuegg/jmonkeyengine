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

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.TransformTrack;
import com.jme3.light.PointLight;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.parallel.ParallelExecutor;
import com.jme3.scene.shape.Box;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Measures updates of a whole scene, with and without an executor.
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Measurement(iterations = 5, time = 500, timeUnit = TimeUnit.MILLISECONDS)
@Fork(2)
@State(Scope.Thread)
public class SceneUpdateBenchmark {

    private static final int JOINTS = 60;
    private static final int FRAMES = 30;

    /**
     * The total number of threads, or 0 for no executor.
     */
    @Param({"0", "1", "2", "4"})
    public int threads;

    private ParallelExecutor executor;
    private Node objects;
    private Node small;
    private Node characters;

    @Setup(Level.Trial)
    public void setup() {
        objects = createObjects(200, 100);
        small = createObjects(10, 10);
        characters = createCharacters(200);
        if (threads > 0) {
            executor = new ParallelExecutor(threads - 1);
            objects.setUpdateExecutor(executor);
            small.setUpdateExecutor(executor);
            characters.setUpdateExecutor(executor);
        }
    }

    @TearDown(Level.Trial)
    public void tearDown() {
        if (executor != null) {
            executor.close();
        }
    }

    /**
     * 20,000 geometries in 200 nodes, with 4 lights. Everything moves.
     */
    @Benchmark
    public void manyMovingObjects() {
        update(objects);
    }

    /**
     * 100 geometries. Too few to gain anything, so this shows the overhead.
     */
    @Benchmark
    public void fewMovingObjects() {
        update(small);
    }

    /**
     * 200 characters with 60 animated joints each.
     */
    @Benchmark
    public void animatedCharacters() {
        update(characters);
    }

    private static void update(Node root) {
        root.move(0.01f, 0f, 0f);
        root.updateLogicalState(0.01f);
        root.updateGeometricState();
    }

    private static Node createObjects(int nodes, int geometriesPerNode) {
        Node root = new Node("root");
        Box box = new Box(1f, 1f, 1f);
        for (int i = 0; i < 4; i++) {
            root.addLight(new PointLight(new Vector3f(i * 100f, 10f, 0f)));
        }
        for (int i = 0; i < nodes; i++) {
            Node node = new Node("node");
            node.setLocalTranslation(i, 0f, 0f);
            for (int j = 0; j < geometriesPerNode; j++) {
                Geometry geometry = new Geometry("geometry", box);
                geometry.setLocalTranslation(0f, 0f, j);
                node.attachChild(geometry);
            }
            root.attachChild(node);
        }
        root.updateGeometricState();
        return root;
    }

    private static Node createCharacters(int count) {
        Node root = new Node("root");
        float[] times = new float[FRAMES];
        Quaternion[] rotations = new Quaternion[FRAMES];
        for (int i = 0; i < FRAMES; i++) {
            times[i] = i / 30f;
            rotations[i] = new Quaternion().fromAngles(i * 0.1f, 0f, 0f);
        }
        for (int c = 0; c < count; c++) {
            Joint[] joints = new Joint[JOINTS];
            AnimTrack<?>[] tracks = new AnimTrack<?>[JOINTS];
            for (int j = 0; j < JOINTS; j++) {
                joints[j] = new Joint("joint" + j);
                joints[j].setLocalTranslation(new Vector3f(0f, 0.1f, 0f));
                if (j > 0) {
                    joints[(j - 1) / 2].addChild(joints[j]);
                }
                tracks[j] = new TransformTrack(joints[j], times, null, rotations, null);
            }
            AnimClip clip = new AnimClip("clip");
            clip.setTracks(tracks);
            AnimComposer composer = new AnimComposer();
            composer.addAnimClip(clip);
            composer.setCurrentAction("clip");

            Node character = new Node("character");
            character.addControl(composer);
            character.addControl(new SkinningControl(new Armature(joints)));
            root.attachChild(character);
        }
        root.updateGeometricState();
        return root;
    }
}
