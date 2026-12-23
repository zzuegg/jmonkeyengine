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
package com.jme3.anim.graph;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.MorphTrack;
import com.jme3.anim.PropertyTrack;
import com.jme3.anim.TransformTrack;
import com.jme3.anim.property.AnimatedProperty;
import com.jme3.anim.util.HasLocalTransform;
import com.jme3.math.Transform;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Assigns a place in a {@link Pose} to each joint, animated spatial, morph
 * target and animated property of a model. The joints come first, in the order of the armature, so
 * the index of a joint is its id.
 */
public final class PoseLayout {

    private final HasLocalTransform[] targets;
    private final int[] parents;
    private final int[] updateOrder;
    private final Map<Object, Integer> indices = new IdentityHashMap<>();
    private final Geometry[] morphGeometries;
    private final int[] morphOffsets;
    private final Map<Geometry, Integer> morphIndices = new IdentityHashMap<>();
    private final float[][] morphScratch;
    private final Transform transform = new Transform();
    final float[] restTransforms;
    final float[] restMorphWeights;
    private final AnimatedProperty[] properties;
    private final int[] propertyOffsets;
    private final float[] propertyScratch;
    final float[] restPropertyValues;

    /**
     * Creates a layout. The current transforms of animated spatials, the
     * current weights of morph targets and the current values of animated
     * properties become the rest pose. Joints rest in their initial pose. A
     * property without a value, such as a material parameter that isn't set,
     * rests at the first keyframe.
     *
     * @param armature the armature of the model, or null if it has none
     * @param clips the animations that will be played (not null)
     */
    public PoseLayout(Armature armature, Collection<AnimClip> clips) {
        this(armature, clips, new IdentityHashMap<>(), new IdentityHashMap<>(), new ArrayList<>());
    }

    /**
     * Creates a layout, using the rest pose of an earlier one.
     *
     * @param restSpatials the transforms of spatials at rest. Spatials that are
     * missing get added.
     * @param restWeights the weights of morph targets at rest. Geometries that
     * are missing get added.
     * @param restProperties the properties at rest. Those that are missing get
     * added.
     */
    PoseLayout(Armature armature, Collection<AnimClip> clips, Map<HasLocalTransform, Transform> restSpatials,
            Map<Geometry, float[]> restWeights, List<RestProperty> restProperties) {
        List<HasLocalTransform> targetList = new ArrayList<>();
        if (armature != null) {
            for (Joint joint : armature.getJointList()) {
                indices.put(joint, targetList.size());
                targetList.add(joint);
            }
        }
        List<Geometry> geometryList = new ArrayList<>();
        List<RestProperty> propertyList = new ArrayList<>();
        for (AnimClip clip : clips) {
            for (AnimTrack<?> track : clip.getTracks()) {
                if (track instanceof TransformTrack) {
                    HasLocalTransform target = ((TransformTrack) track).getTarget();
                    if (!indices.containsKey(target)) {
                        indices.put(target, targetList.size());
                        targetList.add(target);
                    }
                } else if (track instanceof MorphTrack) {
                    Geometry geometry = ((MorphTrack) track).getTarget();
                    if (!morphIndices.containsKey(geometry)) {
                        morphIndices.put(geometry, geometryList.size());
                        geometryList.add(geometry);
                    }
                } else if (track instanceof PropertyTrack) {
                    PropertyTrack propertyTrack = (PropertyTrack) track;
                    RestProperty rest = find(restProperties, propertyTrack.getTarget());
                    if (rest == null) {
                        rest = new RestProperty(propertyTrack);
                        restProperties.add(rest);
                    }
                    if (!propertyList.contains(rest)) {
                        propertyList.add(rest);
                    }
                }
            }
        }

        targets = targetList.toArray(new HasLocalTransform[0]);
        parents = new int[targets.length];
        for (int i = 0; i < targets.length; ++i) {
            Object parent = targets[i] instanceof Joint ? ((Joint) targets[i]).getParent() : null;
            Integer index = parent == null ? null : indices.get(parent);
            parents[i] = index == null ? -1 : index;
        }
        updateOrder = sortParentsFirst(parents);

        morphGeometries = geometryList.toArray(new Geometry[0]);
        morphOffsets = new int[morphGeometries.length + 1];
        morphScratch = new float[morphGeometries.length][];
        for (int i = 0; i < morphGeometries.length; ++i) {
            morphScratch[i] = restWeights.computeIfAbsent(morphGeometries[i],
                    geometry -> geometry.getMorphState().clone()).clone();
            morphOffsets[i + 1] = morphOffsets[i] + morphScratch[i].length;
        }

        restTransforms = new float[(targets.length + 1) * Pose.STRIDE];
        for (int i = 0; i < targets.length; ++i) {
            Transform rest = targets[i] instanceof Joint
                    ? ((Joint) targets[i]).getInitialTransform()
                    : restSpatials.computeIfAbsent(targets[i], target -> target.getLocalTransform().clone());
            Pose.write(restTransforms, i, rest);
        }
        Pose.write(restTransforms, targets.length, Transform.IDENTITY); // no root motion

        restMorphWeights = new float[getMorphWeightCount()];
        for (int i = 0; i < morphScratch.length; ++i) {
            System.arraycopy(morphScratch[i], 0, restMorphWeights, morphOffsets[i], morphScratch[i].length);
        }

        properties = new AnimatedProperty[propertyList.size()];
        propertyOffsets = new int[properties.length + 1];
        int largest = 0;
        for (int i = 0; i < properties.length; ++i) {
            RestProperty rest = propertyList.get(i);
            properties[i] = rest.property;
            propertyOffsets[i + 1] = propertyOffsets[i] + rest.value.length;
            largest = Math.max(largest, rest.value.length);
        }
        propertyScratch = new float[largest];
        restPropertyValues = new float[propertyOffsets[properties.length]];
        for (int i = 0; i < properties.length; ++i) {
            float[] value = propertyList.get(i).value;
            System.arraycopy(value, 0, restPropertyValues, propertyOffsets[i], value.length);
        }
    }

    /**
     * How a property was before its first animation.
     */
    static final class RestProperty {
        final AnimatedProperty property;
        final float[] value;

        RestProperty(PropertyTrack track) {
            property = track.getTarget();
            value = Arrays.copyOf(track.getValues(), property.getComponentCount());
            property.getValue(value);
        }

        RestProperty(AnimatedProperty property, float[] value) {
            this.property = property;
            this.value = value;
        }
    }

    private static RestProperty find(List<RestProperty> list, AnimatedProperty property) {
        for (RestProperty rest : list) {
            if (rest.property.isSameProperty(property)) {
                return rest;
            }
        }
        return null;
    }

    private static int[] sortParentsFirst(int[] parents) {
        int[] order = new int[parents.length];
        boolean[] done = new boolean[parents.length];
        int count = 0;
        while (count < order.length) {
            int before = count;
            for (int i = 0; i < parents.length; ++i) {
                if (!done[i] && (parents[i] < 0 || done[parents[i]])) {
                    done[i] = true;
                    order[count++] = i;
                }
            }
            if (count == before) {
                throw new IllegalArgumentException("The joints of the armature form a cycle.");
            }
        }
        return order;
    }

    /**
     * Returns the number of joints and animated spatials.
     *
     * @return the count (&ge;0)
     */
    public int getTargetCount() {
        return targets.length;
    }

    /**
     * Returns a joint or spatial.
     *
     * @param index the index in this layout
     * @return the pre-existing instance (not null)
     */
    public HasLocalTransform getTarget(int index) {
        return targets[index];
    }

    /**
     * Finds the index of a joint or spatial.
     *
     * @param target the target to look for
     * @return the index, or -1 if the target isn't in this layout
     */
    public int indexOf(HasLocalTransform target) {
        Integer result = indices.get(target);
        return result == null ? -1 : result;
    }

    /**
     * Finds the index of a joint or spatial by its name.
     *
     * @param name the name to look for
     * @return the index, or -1 if there is no such target
     */
    public int indexOf(String name) {
        for (int i = 0; i < targets.length; ++i) {
            String targetName = targets[i] instanceof Joint
                    ? ((Joint) targets[i]).getName() : ((Spatial) targets[i]).getName();
            if (name.equals(targetName)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Returns the index of the parent joint.
     *
     * @param index the index of a joint or spatial
     * @return the index of the parent, or -1 for root joints and spatials
     */
    public int getParent(int index) {
        return parents[index];
    }

    /**
     * Lists the targets so that each joint comes after its parent, which the
     * order of the armature doesn't guarantee.
     *
     * @param position the position in the list
     * @return the index of a target
     */
    public int getUpdateOrder(int position) {
        return updateOrder[position];
    }

    /**
     * Returns the number of weights for all morph targets.
     *
     * @return the count (&ge;0)
     */
    public int getMorphWeightCount() {
        return morphOffsets[morphGeometries.length];
    }

    /**
     * Finds the first weight of a geometry with morph targets.
     *
     * @param geometry the geometry to look for
     * @return the index of its first weight, or -1 if it isn't in this layout
     */
    public int indexOfMorphWeights(Geometry geometry) {
        Integer result = morphIndices.get(geometry);
        return result == null ? -1 : morphOffsets[result];
    }

    /**
     * Returns the number of animated properties, such as material parameters.
     *
     * @return the count (&ge;0)
     */
    public int getPropertyCount() {
        return properties.length;
    }

    /**
     * Returns an animated property.
     *
     * @param index the index in this layout
     * @return the pre-existing instance (not null)
     */
    public AnimatedProperty getProperty(int index) {
        return properties[index];
    }

    /**
     * Finds the index of an animated property.
     *
     * @param property the property, or one that changes the same thing
     * @return the index, or -1 if the property isn't in this layout
     */
    public int indexOfProperty(AnimatedProperty property) {
        for (int i = 0; i < properties.length; ++i) {
            if (properties[i].isSameProperty(property)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Returns where the value of a property starts. The offset after the last
     * property is the number of all components.
     */
    int getPropertyOffset(int index) {
        return propertyOffsets[index];
    }

    /**
     * Sets the local transforms, morph weights and properties of the model.
     *
     * @param pose the desired pose, with this layout (not null, unaffected)
     */
    void apply(Pose pose) {
        for (int i = 0; i < targets.length; ++i) {
            targets[i].setLocalTransform(pose.getTransform(i, transform));
        }
        for (int i = 0; i < morphGeometries.length; ++i) {
            float[] weights = morphScratch[i];
            System.arraycopy(pose.morphWeights, morphOffsets[i], weights, 0, weights.length);
            morphGeometries[i].setMorphState(weights);
        }
        for (int i = 0; i < properties.length; ++i) {
            pose.getPropertyValue(i, propertyScratch);
            properties[i].setValue(propertyScratch);
        }
    }
}
