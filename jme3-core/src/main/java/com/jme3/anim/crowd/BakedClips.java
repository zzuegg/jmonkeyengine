/*
 * Copyright (c) 2026 jMonkeyEngine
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
package com.jme3.anim.crowd;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.TransformTrack;
import com.jme3.math.Matrix4f;
import com.jme3.math.Transform;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Animation clips of a model, sampled at a fixed rate into skinning matrices.
 *
 * <p>A {@link CrowdNode} can draw any number of characters from the same baked
 * clips. The shaders then blend the samples, so that the CPU doesn't compute the
 * joints of these characters. Baking takes a moment, so do it once for each
 * model, while loading.
 *
 * <p>Each sample of each joint takes 48 bytes. For example, 20 clips of 2 seconds
 * for 60 joints take 3.5 MB at 30 samples per second.
 */
public final class BakedClips {

    /**
     * Where to find the samples of a clip.
     */
    static final class Clip {
        final int index;
        final double length;
        final int firstSample;
        final int numSamples;

        Clip(int index, double length, int firstSample, int numSamples) {
            this.index = index;
            this.length = length;
            this.firstSample = firstSample;
            this.numSamples = numSamples;
        }
    }

    /**
     * The samples of one armature.
     */
    static final class Skeleton {
        private final String[] jointNames;
        /**
         * The upper three rows of each skinning matrix, in the layout of
         * {@link JointPalette}.
         */
        final float[] rows;

        /**
         * For each clip, how much its skinning matrices enlarge a mesh at most.
         */
        private final float[] maxScales;

        Skeleton(Armature armature, int numSamples, int numClips) {
            jointNames = getJointNames(armature);
            maxScales = new float[numClips];
            rows = new float[numSamples * jointNames.length * JointPalette.FLOATS_PER_JOINT];
        }

        int getNumJoints() {
            return jointNames.length;
        }

        float getMaxScale(Clip clip) {
            return maxScales[clip.index];
        }

        boolean matches(Armature armature) {
            return Arrays.equals(jointNames, getJointNames(armature));
        }

        /**
         * Adds a sampled skinning matrix to another matrix.
         */
        void addMatrix(int sample, int joint, float weight, Matrix4f store) {
            int i = (sample * jointNames.length + joint) * JointPalette.FLOATS_PER_JOINT;
            store.m00 += rows[i] * weight;
            store.m01 += rows[i + 1] * weight;
            store.m02 += rows[i + 2] * weight;
            store.m03 += rows[i + 3] * weight;
            store.m10 += rows[i + 4] * weight;
            store.m11 += rows[i + 5] * weight;
            store.m12 += rows[i + 6] * weight;
            store.m13 += rows[i + 7] * weight;
            store.m20 += rows[i + 8] * weight;
            store.m21 += rows[i + 9] * weight;
            store.m22 += rows[i + 10] * weight;
            store.m23 += rows[i + 11] * weight;
        }

        private static String[] getJointNames(Armature armature) {
            String[] names = new String[armature.getJointCount()];
            for (int i = 0; i < names.length; i++) {
                names[i] = armature.getJoint(i).getName();
            }
            return names;
        }
    }

    private final Map<String, Clip> clips = new LinkedHashMap<>();
    private final List<Skeleton> skeletons = new ArrayList<>();
    private final float samplesPerSecond;

    private BakedClips(float samplesPerSecond) {
        this.samplesPerSecond = samplesPerSecond;
    }

    /**
     * Samples the clips of a model.
     *
     * <p>The shaders blend neighboring samples, so 30 samples per second look
     * smooth for most clips. Clips with very fast motion may need more.
     * Keyframes that hold their value until the next one change over the time of
     * one sample instead of at once.
     *
     * <p>Joints that a clip doesn't move have the initial pose of the model
     * while the clip plays. An {@link AnimComposer} leaves them as they were.
     * What a clip changes beside joints is not sampled, and still runs on the
     * CPU.
     *
     * @param model a model with an {@link AnimComposer} and at least one
     * {@link SkinningControl} (not null, unaffected)
     * @param samplesPerSecond the number of samples for each second (&gt;0)
     * @param clipNames the clips to sample, or none to sample all
     * @return a new instance
     */
    public static BakedClips bake(Spatial model, float samplesPerSecond, String... clipNames) {
        if (!(samplesPerSecond > 0f)) {
            throw new IllegalArgumentException("samplesPerSecond must be greater than 0");
        }
        Spatial actor = CrowdNode.cloneCharacter(model);
        AnimComposer composer = findComposer(actor);
        List<SkinningControl> skinnings = new ArrayList<>();
        findSkinnings(actor, skinnings);
        if (composer == null || skinnings.isEmpty()) {
            throw new IllegalArgumentException(model + " has no AnimComposer or no SkinningControl");
        }

        // The order doesn't depend on hashes, so that results can be compared.
        Collection<String> names = new TreeSet<>(composer.getAnimClipsNames());
        if (clipNames.length > 0) {
            names.clear();
            Collections.addAll(names, clipNames);
        }
        BakedClips result = new BakedClips(samplesPerSecond);
        int numSamples = 0;
        for (String name : names) {
            AnimClip source = composer.getAnimClip(name);
            if (source == null) {
                throw new IllegalArgumentException(model + " has no clip named " + name);
            }
            double length = source.getLength();
            // One sample at both ends, and nothing in between for a pose.
            int count = length > 0.0 ? Math.max(2, (int) Math.ceil(length * samplesPerSecond - 0.001) + 1) : 1;
            result.clips.put(name, new Clip(result.clips.size(), length, numSamples, count));
            numSamples += count;
        }
        for (SkinningControl skinning : skinnings) {
            result.skeletons.add(new Skeleton(skinning.getArmature(), numSamples, result.clips.size()));
        }
        for (Map.Entry<String, Clip> entry : result.clips.entrySet()) {
            result.sample(composer.getAnimClip(entry.getKey()), entry.getValue(), skinnings);
        }
        return result;
    }

    private void sample(AnimClip source, Clip clip, List<SkinningControl> skinnings) {
        // Clips don't have to move all joints.
        for (SkinningControl skinning : skinnings) {
            skinning.getArmature().applyInitialPose();
        }
        List<TransformTrack> tracks = new ArrayList<>();
        for (AnimTrack<?> track : source.getTracks()) {
            if (track instanceof TransformTrack && ((TransformTrack) track).getTarget() instanceof Joint) {
                tracks.add((TransformTrack) track);
            }
        }
        Transform transform = new Transform();
        for (int i = 0; i < clip.numSamples; i++) {
            double time = clip.numSamples == 1 ? 0.0 : clip.length * i / (clip.numSamples - 1);
            for (TransformTrack track : tracks) {
                transform.set(track.getTarget().getLocalTransform());
                track.getDataAtTime(time, transform);
                track.getTarget().setLocalTransform(transform);
            }
            for (int s = 0; s < skinnings.size(); s++) {
                Armature armature = skinnings.get(s).getArmature();
                armature.update();
                Skeleton skeleton = skeletons.get(s);
                Matrix4f[] matrices = armature.computeSkinningMatrices();
                skeleton.maxScales[clip.index] = Math.max(skeleton.maxScales[clip.index],
                        JointBounds.getMaxScale(matrices));
                JointPalette.copy(matrices, skeleton.rows,
                        (clip.firstSample + i) * skeleton.getNumJoints() * JointPalette.FLOATS_PER_JOINT);
            }
        }
    }

    /**
     * Finds the control that plays the clips of a character. Models that are
     * attached to it may have more.
     */
    static AnimComposer findComposer(Spatial spatial) {
        AnimComposer result = spatial.getControl(AnimComposer.class);
        if (result == null && spatial instanceof Node) {
            for (Spatial child : ((Node) spatial).getChildren()) {
                result = findComposer(child);
                if (result != null) {
                    break;
                }
            }
        }
        return result;
    }

    private static void findSkinnings(Spatial spatial, List<SkinningControl> store) {
        SkinningControl skinning = spatial.getControl(SkinningControl.class);
        if (skinning != null) {
            store.add(skinning);
        }
        if (spatial instanceof Node) {
            for (Spatial child : ((Node) spatial).getChildren()) {
                findSkinnings(child, store);
            }
        }
    }

    List<Skeleton> getSkeletons() {
        return skeletons;
    }

    /**
     * Finds the samples of a clip. Clones of a model have clones of its clips,
     * so this goes by name.
     *
     * @return the samples, or null if the clip was not baked
     */
    Clip getClip(AnimClip source) {
        Clip clip = clips.get(source.getName());
        return clip != null && clip.length == source.getLength() ? clip : null;
    }

    int getNumClips() {
        return clips.size();
    }

    /**
     * @return the names of the clips, in an unmodifiable collection
     */
    public Collection<String> getClipNames() {
        return Collections.unmodifiableCollection(clips.keySet());
    }

    /**
     * @return the number of samples for each second
     */
    public float getSamplesPerSecond() {
        return samplesPerSecond;
    }

    /**
     * Determines how much memory the samples take on the GPU.
     *
     * @return the size in bytes
     */
    public long getSize() {
        long result = 0;
        for (Skeleton skeleton : skeletons) {
            result += (long) skeleton.rows.length * Float.BYTES;
        }
        return result;
    }
}
