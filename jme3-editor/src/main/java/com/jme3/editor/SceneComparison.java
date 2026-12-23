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
package com.jme3.editor;

import com.jme3.anim.Joint;
import com.jme3.animation.Bone;
import com.jme3.atmosphere.CloudParameters;
import com.jme3.decal.Decal;
import com.jme3.export.JmeExporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.util.IntMap;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Proxy;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Compares two scenes by everything that they would write into a file, so also
 * the parts that only their own classes know.
 */
final class SceneComparison {

    /** Computing something again, such as the length of a rotation, changes the last digits. */
    private static final float TOLERANCE = 1e-5f;

    /** What stays of the parameters that hold the pose of a skeleton. */
    private static final Set<String> POSE_FIELDS = Set.of("name", "varType", "enabled");

    /** Keeps what an object writes, instead of turning it into bytes. */
    private static final class Recorder implements JmeExporter {
        private final Map<String, Object> fields = new LinkedHashMap<>();
        // All methods of a capsule are called with a value, a name and a default.
        private final OutputCapsule capsule = (OutputCapsule) Proxy.newProxyInstance(
                OutputCapsule.class.getClassLoader(), new Class<?>[]{OutputCapsule.class}, (proxy, method, args) -> {
                    fields.put((String) args[1], snapshot(args[0]));
                    return null;
                });

        /** Copies lists, because some objects take things out only while they are written. */
        private static Object snapshot(Object value) {
            if (value instanceof IntMap) {
                Map<Integer, Object> copy = new TreeMap<>();
                for (IntMap.Entry<?> entry : (IntMap<?>) value) {
                    copy.put(entry.getKey(), entry.getValue());
                }
                return copy;
            }
            return value instanceof Collection ? new ArrayList<>((Collection<?>) value) : value;
        }

        @Override
        public void save(Savable object, OutputStream out) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void save(Savable object, File file, boolean createDirectories) {
            throw new UnsupportedOperationException();
        }

        @Override
        public OutputCapsule getCapsule(Savable object) {
            return capsule;
        }
    }

    /** Two objects that should be the same, and where they are. */
    private static final class Pair {
        private final Savable first;
        private final Savable second;
        private final String path;

        private Pair(Savable first, Savable second, String path) {
            this.first = first;
            this.second = second;
            this.path = path;
        }
    }

    private final Map<Savable, Savable> partners = new IdentityHashMap<>();
    /** Not a recursion, because joints and nodes can be nested deeply. */
    private final Deque<Pair> open = new ArrayDeque<>();
    /** The numbers that tell which decals are newer, of both scenes. */
    private final Map<String, List<long[]>> ages = new HashMap<>();

    private SceneComparison() {
    }

    /**
     * Finds the first difference.
     *
     * @return where it is, such as "children[2]/material/parameters[Color]", or
     *     null if both are the same
     */
    static String compare(Savable first, Savable second) throws IOException {
        SceneComparison comparison = new SceneComparison();
        String difference = comparison.values(first, second, "scene");
        while (difference == null && !comparison.open.isEmpty()) {
            Pair pair = comparison.open.pop();
            Map<String, Object> expected = record(pair.first);
            Map<String, Object> found = record(pair.second);
            if (isPose(pair.first) && isPose(pair.second)) {
                // Drawing a model sets these, and the control of the joints replaces them when it is read.
                expected.keySet().retainAll(POSE_FIELDS);
                found.keySet().retainAll(POSE_FIELDS);
            }
            if (pair.first instanceof Mesh) {
                // The first click on a mesh makes it.
                expected.remove("collisionTree");
                found.remove("collisionTree");
            }
            if (!expected.keySet().equals(found.keySet())) {
                return pair.path;
            }
            for (Map.Entry<String, Object> field : expected.entrySet()) {
                if (pair.first instanceof Spatial && "world_bound".equals(field.getKey())) {
                    // Every update computes it again.
                    continue;
                }
                if (pair.first instanceof CloudParameters && field.getKey().startsWith("drift")) {
                    // The wind moves them all the time.
                    continue;
                }
                if (isWind(pair.first) && field.getKey().startsWith("value")) {
                    // Plants set it whenever they are drawn.
                    continue;
                }
                if (pair.first instanceof Decal
                        && ("sequence".equals(field.getKey()) || "materialOrder".equals(field.getKey()))) {
                    // Only the order of these numbers means something, and they are new after each loading.
                    comparison.ages.computeIfAbsent(field.getKey(), key -> new ArrayList<>()).add(new long[] {(Long) field.getValue(), (Long) found.get(field.getKey())});
                    continue;
                }
                if ((pair.first instanceof Geometry || pair.first instanceof Decal) && "material".equals(field.getKey())
                        && expected.get("materialName") != null) {
                    // Its file is loaded again, whatever the engine has put into it to draw it.
                    continue;
                }
                if (pair.first instanceof InstancedNode && "children".equals(field.getKey())) {
                    difference = comparison.values(instances(field.getValue()), instances(found.get("children")),
                            pair.path + "/children");
                    if (difference != null) {
                        break;
                    }
                    continue;
                }
                if (pair.first instanceof Camera && field.getKey().startsWith("coeff")) {
                    // A camera computes these from its other values, also when it is read.
                    continue;
                }
                if (pair.first instanceof Material && "render_state".equals(field.getKey())) {
                    // Drawing creates the state, which changes nothing.
                    difference = comparison.values(orDefault(field.getValue()), orDefault(found.get("render_state")),
                            pair.path + "/render_state");
                    if (difference != null) {
                        break;
                    }
                    continue;
                }
                if ((pair.first instanceof Joint || pair.first instanceof Bone) && "children".equals(field.getKey())) {
                    // Reading reverses their order, which has no meaning. The joints themselves
                    // are compared with the list of all joints.
                    difference = names(field.getValue()).equals(names(found.get(field.getKey()))) ? null
                            : pair.path + "/children";
                    if (difference == null) {
                        continue;
                    }
                    break;
                }
                difference = comparison.values(field.getValue(), found.get(field.getKey()),
                        pair.path + '/' + field.getKey());
                if (difference != null) {
                    break;
                }
            }
        }
        return difference == null && !comparison.isSameOrder() ? "the order of the decals" : difference;
    }

    private boolean isSameOrder() {
        for (List<long[]> numbers : ages.values()) {
            numbers.sort((a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[1], b[1]));
            for (int i = 1; i < numbers.size(); i++) {
                if (numbers.get(i)[1] < numbers.get(i - 1)[1]) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Leaves out what the node makes itself to draw the others, again after each loading. */
    private static List<Object> instances(Object children) {
        List<Object> result = new ArrayList<>();
        if (children != null) {
            result.addAll((Collection<?>) children);
            result.removeIf(child -> child instanceof InstancedGeometry);
        }
        return result;
    }

    private static Object orDefault(Object renderState) {
        return renderState == null ? RenderState.ADDITIONAL : renderState;
    }

    private static boolean isPose(Savable object) {
        if (!(object instanceof MatParamOverride)) {
            return false;
        }
        String name = ((MatParamOverride) object).getName();
        return "BoneMatrices".equals(name) || "NumberOfBones".equals(name);
    }

    private static boolean isWind(Savable object) {
        return object instanceof MatParamOverride && ((MatParamOverride) object).getName().startsWith("Vegetation");
    }

    private static List<String> names(Object joints) {
        List<String> names = new ArrayList<>();
        for (Object joint : (Collection<?>) joints) {
            names.add(String.valueOf(joint instanceof Joint ? ((Joint) joint).getName() : ((Bone) joint).getName()));
        }
        names.sort(null);
        return names;
    }

    static Map<String, Object> record(Savable object) throws IOException {
        Recorder recorder = new Recorder();
        object.write(recorder);
        return recorder.fields;
    }

    private String values(Object a, Object b, String path) {
        if (a == b) {
            return null;
        }
        if (a == null || b == null) {
            return isEmpty(a) && isEmpty(b) ? null : path;
        }
        if (a instanceof Savable && b instanceof Savable) {
            return objects((Savable) a, (Savable) b, path);
        }
        if (a instanceof Number && b instanceof Number) {
            return near(((Number) a).doubleValue(), ((Number) b).doubleValue()) ? null : path;
        }
        if (a instanceof Map && b instanceof Map) {
            return maps((Map<?, ?>) a, (Map<?, ?>) b, path);
        }
        if (a instanceof Collection && b instanceof Collection) {
            return lists((Collection<?>) a, (Collection<?>) b, path);
        }
        if (a.getClass().isArray() && b.getClass().isArray()) {
            return arrays(a, b, path);
        }
        if (a instanceof Buffer && b instanceof Buffer) {
            return buffers((Buffer) a, (Buffer) b) ? null : path;
        }
        return Objects.equals(a, b) ? null : path;
    }

    /** Nothing and an empty list are the same in a file. */
    private static boolean isEmpty(Object o) {
        return o == null || o instanceof Collection && ((Collection<?>) o).isEmpty()
                || o instanceof Map && ((Map<?, ?>) o).isEmpty();
    }

    private String objects(Savable a, Savable b, String path) {
        if (a.getClass() != b.getClass()) {
            return path;
        }
        Savable partner = partners.putIfAbsent(a, b);
        if (partner == null) {
            open.push(new Pair(a, b, path));
        }
        // What is shared in one scene can be there twice in the other, which looks the same.
        // Then the second one still has to be compared.
        else if (partner != b && partners.putIfAbsent(b, a) == null) {
            open.push(new Pair(a, b, path));
        }
        return null;
    }

    private String maps(Map<?, ?> a, Map<?, ?> b, String path) {
        if (!a.keySet().equals(b.keySet())) {
            return path;
        }
        for (Map.Entry<?, ?> entry : a.entrySet()) {
            String difference = values(entry.getValue(), b.get(entry.getKey()), path + '[' + entry.getKey() + ']');
            if (difference != null) {
                return difference;
            }
        }
        return null;
    }

    private String lists(Collection<?> a, Collection<?> b, String path) {
        if (a.size() != b.size()) {
            return path;
        }
        Iterator<?> other = b.iterator();
        int index = 0;
        for (Object item : a) {
            String difference = values(item, other.next(), path + '[' + index + ']');
            if (difference != null) {
                return difference;
            }
            index++;
        }
        return null;
    }

    private String arrays(Object a, Object b, String path) {
        int length = Array.getLength(a);
        if (length != Array.getLength(b)) {
            return path;
        }
        for (int i = 0; i < length; i++) {
            String difference = values(Array.get(a, i), Array.get(b, i), path + '[' + i + ']');
            if (difference != null) {
                return difference;
            }
        }
        return null;
    }

    private static boolean buffers(Buffer a, Buffer b) {
        // Files hold everything up to the limit, wherever the position is.
        if (a.limit() != b.limit()) {
            return false;
        }
        if (a instanceof FloatBuffer && b instanceof FloatBuffer) {
            for (int i = 0; i < a.limit(); i++) {
                if (!near(((FloatBuffer) a).get(i), ((FloatBuffer) b).get(i))) {
                    return false;
                }
            }
            return true;
        }
        Buffer first = a.duplicate().rewind();
        Buffer second = b.duplicate().rewind();
        if (first instanceof ByteBuffer && second instanceof ByteBuffer) {
            return ((ByteBuffer) first).mismatch((ByteBuffer) second) < 0;
        }
        return first.equals(second);
    }

    private static boolean near(double a, double b) {
        return Double.compare(a, b) == 0 || Math.abs(a - b) <= TOLERANCE * Math.max(1, Math.abs(a));
    }
}
