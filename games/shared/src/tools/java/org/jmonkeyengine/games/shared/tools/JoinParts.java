package org.jmonkeyengine.games.shared.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Joins the parts of a glTF model that are drawn the same way, because every part costs time in every frame. These are
 * parts of one mesh with the same material, and skinned nodes next to each other with the same material and the same
 * bones, such as the head and the hands of a character. The first of them keeps its name and the names of the others
 * are gone.
 */
final class JoinParts {

    private static final int BYTE = 5121;
    private static final int SHORT = 5123;
    private static final int INT = 5125;
    private static final int TRIANGLES = 4;
    /** More vertices than 16 bits can count would need larger indices. */
    private static final int MAX_VERTICES = 65535;
    private static final Set<String> SIMPLE_NODE = Set.of("name", "mesh", "skin");
    private static final Set<String> SIMPLE_PRIMITIVE = Set.of("attributes", "indices", "material", "mode");

    private final JsonObject doc;
    private final JsonArray nodes;
    private final JsonArray meshes;
    private final JsonArray accessors;
    private final JsonArray views;
    /** How many accessors use each buffer view. */
    private final int[] users;

    private JoinParts(JsonObject doc) {
        this.doc = doc;
        nodes = arrayOf(doc, "nodes");
        meshes = arrayOf(doc, "meshes");
        accessors = arrayOf(doc, "accessors");
        views = arrayOf(doc, "bufferViews");
        users = new int[views.size()];
        for (JsonElement accessor : accessors) {
            if (accessor.getAsJsonObject().has("bufferView")) {
                users[accessor.getAsJsonObject().get("bufferView").getAsInt()]++;
            }
        }
    }

    /**
     * Whether a model has parts to join.
     *
     * @param doc the model, compressed or not
     * @param blended tells which primitives something shines through; they stay apart, because they are sorted by
     *     distance
     * @param apart names of nodes that stay as they are
     */
    static boolean isNeeded(JsonObject doc, Predicate<JsonObject> blended, Set<String> apart) {
        JoinParts parts = new JoinParts(doc);
        return !parts.findInMeshes(blended).isEmpty() || !parts.findNodes(blended, apart).isEmpty();
    }

    /**
     * Joins all parts that fit together.
     *
     * @param doc the model, not compressed, which is changed
     * @param data the content of its only buffer
     * @param blended see {@link #isNeeded}
     * @param apart see {@link #isNeeded}
     * @return the new content of the buffer
     */
    static byte[] join(JsonObject doc, byte[] data, Predicate<JsonObject> blended, Set<String> apart) {
        JoinParts parts = new JoinParts(doc);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(data);
        for (List<JsonObject> group : parts.findInMeshes(blended)) {
            parts.join(group, data, out);
            for (JsonElement mesh : parts.meshes) {
                JsonArray primitives = mesh.getAsJsonObject().getAsJsonArray("primitives");
                for (int i = primitives.size() - 1; i >= 0; i--) {
                    JsonObject primitive = primitives.get(i).getAsJsonObject();
                    if (group.stream().skip(1).anyMatch(p -> p == primitive)) {
                        primitives.remove(i);
                    }
                }
            }
        }
        // what was just joined may be a part of what comes now
        byte[] now = out.toByteArray();
        parts = new JoinParts(doc);
        Set<Integer> gone = new HashSet<>();
        for (List<Integer> group : parts.findNodes(blended, apart)) {
            parts.join(group.stream().map(parts::primitiveOf).toList(), now, out);
            gone.addAll(group.subList(1, group.size()));
        }
        parts.removeNodes(gone);
        return parts.removeUnused(out.toByteArray());
    }

    private List<List<JsonObject>> findInMeshes(Predicate<JsonObject> blended) {
        List<List<JsonObject>> found = new ArrayList<>();
        for (JsonElement mesh : meshes) {
            Map<String, List<JsonObject>> groups = new LinkedHashMap<>();
            for (JsonElement e : mesh.getAsJsonObject().getAsJsonArray("primitives")) {
                JsonObject primitive = e.getAsJsonObject();
                if (isJoinable(primitive) && !blended.test(primitive)) {
                    groups.computeIfAbsent(describe(primitive), k -> new ArrayList<>()).add(primitive);
                }
            }
            found.addAll(limit(groups.values(), p -> p));
        }
        return found;
    }

    /** Skinned nodes, whose own places mean nothing. */
    private List<List<Integer>> findNodes(Predicate<JsonObject> blended, Set<String> apart) {
        int[] parents = new int[nodes.size()];
        Arrays.fill(parents, -1);
        Set<Integer> special = new HashSet<>();                // moved by an animation or used as a bone
        Map<Integer, Integer> times = new HashMap<>();
        for (int i = 0; i < parents.length; i++) {
            JsonObject node = nodes.get(i).getAsJsonObject();
            for (JsonElement child : arrayOf(node, "children")) {
                parents[child.getAsInt()] = i;
            }
            if (node.has("mesh")) {
                times.merge(node.get("mesh").getAsInt(), 1, Integer::sum);
            }
        }
        for (JsonElement skin : arrayOf(doc, "skins")) {
            arrayOf(skin.getAsJsonObject(), "joints").forEach(j -> special.add(j.getAsInt()));
        }
        for (JsonObject target : findTargets()) {
            if (target.has("node")) {
                special.add(target.get("node").getAsInt());
            }
        }
        Map<String, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < parents.length; i++) {
            JsonObject node = nodes.get(i).getAsJsonObject();
            if (!node.has("skin") || !node.has("mesh") || parents[i] < 0 || special.contains(i)
                    || node.has("name") && apart.contains(node.get("name").getAsString())
                    || !SIMPLE_NODE.containsAll(node.keySet()) || times.get(node.get("mesh").getAsInt()) > 1
                    || meshes.get(node.get("mesh").getAsInt()).getAsJsonObject().getAsJsonArray("primitives").size() > 1) {
                continue;
            }
            JsonObject primitive = primitiveOf(i);
            if (isJoinable(primitive) && !blended.test(primitive)) {
                String key = parents[i] + " " + node.get("skin") + " " + describe(primitive);
                groups.computeIfAbsent(key, k -> new ArrayList<>()).add(i);
            }
        }
        return limit(groups.values(), this::primitiveOf);
    }

    /** Splits groups that have too many vertices, and drops those that have only one part. */
    private <T> List<List<T>> limit(Collection<List<T>> groups, Function<T, JsonObject> primitive) {
        List<List<T>> result = new ArrayList<>();
        for (List<T> group : groups) {
            List<T> open = new ArrayList<>();
            int vertices = 0;
            for (T part : group) {
                int more = countVertices(primitive.apply(part));
                if (vertices + more > MAX_VERTICES) {
                    result.add(open);
                    open = new ArrayList<>();
                    vertices = 0;
                }
                open.add(part);
                vertices += more;
            }
            result.add(open);
        }
        result.removeIf(g -> g.size() < 2);
        return result;
    }

    private JsonObject primitiveOf(int node) {
        int mesh = nodes.get(node).getAsJsonObject().get("mesh").getAsInt();
        return meshes.get(mesh).getAsJsonObject().getAsJsonArray("primitives").get(0).getAsJsonObject();
    }

    private int countVertices(JsonObject primitive) {
        return accessor(primitive.getAsJsonObject("attributes").get("POSITION").getAsInt()).get("count").getAsInt();
    }

    private JsonObject accessor(int i) {
        return accessors.get(i).getAsJsonObject();
    }

    private boolean isJoinable(JsonObject primitive) {
        if (!SIMPLE_PRIMITIVE.containsAll(primitive.keySet()) || !primitive.has("indices") || !primitive.has("material")
                || primitive.has("mode") && primitive.get("mode").getAsInt() != TRIANGLES
                || !isPlain(primitive.get("indices").getAsInt())) {
            return false;
        }
        return primitive.getAsJsonObject("attributes").entrySet().stream().allMatch(a -> isPlain(a.getValue().getAsInt()));
    }

    /** Whether nothing else is in the same buffer view. */
    private boolean isPlain(int i) {
        JsonObject accessor = accessor(i);
        if (!accessor.has("bufferView") || accessor.has("sparse")
                || accessor.has("byteOffset") && accessor.get("byteOffset").getAsInt() != 0) {
            return false;
        }
        int view = accessor.get("bufferView").getAsInt();
        JsonObject content = views.get(view).getAsJsonObject();
        return users[view] == 1 && !content.has("byteStride")
                && content.get("byteLength").getAsInt() % accessor.get("count").getAsInt() == 0;
    }

    /** The same text for parts that can become one. */
    private String describe(JsonObject primitive) {
        Map<String, String> attributes = new TreeMap<>();
        primitive.getAsJsonObject("attributes").entrySet().forEach(a -> {
            JsonObject accessor = accessor(a.getValue().getAsInt());
            attributes.put(a.getKey(), accessor.get("type") + " " + accessor.get("componentType") + " " + accessor.get("normalized"));
        });
        return primitive.get("material") + " " + attributes;
    }

    /** Puts the data of all parts into the first one. */
    private void join(List<JsonObject> parts, byte[] data, ByteArrayOutputStream out) {
        JsonObject first = parts.get(0);
        JsonObject attributes = first.getAsJsonObject("attributes");
        ByteArrayOutputStream indices = new ByteArrayOutputStream();
        int vertices = 0;
        int count = 0;
        for (JsonObject part : parts) {
            int[] own = readIndices(part.get("indices").getAsInt(), data);
            ByteBuffer moved = ByteBuffer.allocate(own.length * 2).order(ByteOrder.LITTLE_ENDIAN);
            for (int i : own) {
                moved.putShort((short) (i + vertices));
            }
            indices.writeBytes(moved.array());
            vertices += countVertices(part);
            count += own.length;
        }
        for (String name : List.copyOf(attributes.keySet())) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            JsonObject joined = accessor(attributes.get(name).getAsInt()).deepCopy();
            for (JsonObject part : parts) {
                int accessor = part.getAsJsonObject("attributes").get(name).getAsInt();
                all.writeBytes(read(accessor, data));
                widen(joined, accessor(accessor), "min", -1);
                widen(joined, accessor(accessor), "max", 1);
            }
            attributes.addProperty(name, add(joined, vertices, all.toByteArray(), out));
        }
        JsonObject joined = accessor(first.get("indices").getAsInt()).deepCopy();
        joined.addProperty("componentType", SHORT);
        joined.remove("min");
        joined.remove("max");
        first.addProperty("indices", add(joined, count, indices.toByteArray(), out));
    }

    /** Makes a limit fit for another part too, or removes it if the part has none. */
    private static void widen(JsonObject joined, JsonObject part, String key, int sign) {
        if (!joined.has(key) || !part.has(key)) {
            joined.remove(key);
            return;
        }
        JsonArray limits = joined.getAsJsonArray(key);
        JsonArray others = part.getAsJsonArray(key);
        for (int i = 0; i < limits.size(); i++) {
            if ((others.get(i).getAsDouble() - limits.get(i).getAsDouble()) * sign > 0) {
                limits.set(i, others.get(i));
            }
        }
    }

    private byte[] read(int accessor, byte[] data) {
        JsonObject view = views.get(accessor(accessor).get("bufferView").getAsInt()).getAsJsonObject();
        int offset = view.has("byteOffset") ? view.get("byteOffset").getAsInt() : 0;
        return Arrays.copyOfRange(data, offset, offset + view.get("byteLength").getAsInt());
    }

    private int[] readIndices(int accessor, byte[] data) {
        ByteBuffer buffer = ByteBuffer.wrap(read(accessor, data)).order(ByteOrder.LITTLE_ENDIAN);
        int[] result = new int[accessor(accessor).get("count").getAsInt()];
        int type = accessor(accessor).get("componentType").getAsInt();
        for (int i = 0; i < result.length; i++) {
            result[i] = switch (type) {
                case BYTE -> buffer.get() & 0xff;
                case SHORT -> buffer.getShort() & 0xffff;
                case INT -> buffer.getInt();
                default -> throw new IllegalArgumentException("indices of type " + type);
            };
        }
        return result;
    }

    private int add(JsonObject accessor, int count, byte[] content, ByteArrayOutputStream out) {
        while (out.size() % 4 != 0) {
            out.write(0);
        }
        JsonObject view = views.get(accessor.get("bufferView").getAsInt()).getAsJsonObject().deepCopy();
        view.addProperty("byteOffset", out.size());
        view.addProperty("byteLength", content.length);
        out.writeBytes(content);
        accessor.addProperty("bufferView", views.size());
        accessor.addProperty("count", count);
        views.add(view);
        accessors.add(accessor);
        return accessors.size() - 1;
    }

    private void removeNodes(Set<Integer> gone) {
        Set<Integer> goneMeshes = new HashSet<>();
        gone.forEach(i -> goneMeshes.add(nodes.get(i).getAsJsonObject().get("mesh").getAsInt()));
        int[] places = remove(nodes, gone);
        int[] meshPlaces = remove(meshes, goneMeshes);
        for (JsonElement e : nodes) {
            renumber(e.getAsJsonObject(), "mesh", meshPlaces);
            renumber(arrayOf(e.getAsJsonObject(), "children"), places);
        }
        for (JsonElement scene : arrayOf(doc, "scenes")) {
            renumber(arrayOf(scene.getAsJsonObject(), "nodes"), places);
        }
        for (JsonElement skin : arrayOf(doc, "skins")) {
            renumber(skin.getAsJsonObject(), "skeleton", places);
            renumber(arrayOf(skin.getAsJsonObject(), "joints"), places);
        }
        findTargets().forEach(t -> renumber(t, "node", places));
    }

    private List<JsonObject> findTargets() {
        List<JsonObject> targets = new ArrayList<>();
        for (JsonElement animation : arrayOf(doc, "animations")) {
            for (JsonElement channel : animation.getAsJsonObject().getAsJsonArray("channels")) {
                targets.add(channel.getAsJsonObject().getAsJsonObject("target"));
            }
        }
        return targets;
    }

    /**
     * Leaves out the data of the parts as they were. The rest is in the order of its use, with animations at the end,
     * because the art scripts replace all that follows the first of them.
     */
    private byte[] removeUnused(byte[] data) {
        List<JsonObject> holders = new ArrayList<>();          // everything that names accessors, by all of its members
        List<JsonObject> others = new ArrayList<>();
        Set<Integer> used = new LinkedHashSet<>();
        for (JsonElement mesh : meshes) {
            for (JsonElement e : mesh.getAsJsonObject().getAsJsonArray("primitives")) {
                others.add(e.getAsJsonObject());
                holders.add(e.getAsJsonObject().getAsJsonObject("attributes"));
                arrayOf(e.getAsJsonObject(), "targets").forEach(t -> holders.add(t.getAsJsonObject()));
            }
        }
        arrayOf(doc, "skins").forEach(s -> others.add(s.getAsJsonObject()));
        for (JsonElement animation : arrayOf(doc, "animations")) {
            animation.getAsJsonObject().getAsJsonArray("samplers").forEach(s -> others.add(s.getAsJsonObject()));
        }
        List<String> names = List.of("indices", "inverseBindMatrices", "input", "output");
        holders.forEach(h -> h.entrySet().forEach(a -> used.add(a.getValue().getAsInt())));
        for (JsonObject other : others) {
            names.stream().filter(other::has).forEach(n -> used.add(other.get(n).getAsInt()));
        }
        int[] places = arrange(accessors, used);
        holders.forEach(h -> List.copyOf(h.keySet()).forEach(name -> renumber(h, name, places)));
        others.forEach(o -> names.forEach(name -> renumber(o, name, places)));

        Set<Integer> usedViews = new LinkedHashSet<>();
        List<JsonObject> viewers = new ArrayList<>();
        arrayOf(doc, "images").forEach(i -> viewers.add(i.getAsJsonObject()));
        accessors.forEach(a -> viewers.add(a.getAsJsonObject()));
        viewers.stream().filter(v -> v.has("bufferView")).forEach(v -> usedViews.add(v.get("bufferView").getAsInt()));
        int[] viewPlaces = arrange(views, usedViews);
        viewers.forEach(v -> renumber(v, "bufferView", viewPlaces));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (JsonElement e : views) {
            JsonObject view = e.getAsJsonObject();
            int offset = view.has("byteOffset") ? view.get("byteOffset").getAsInt() : 0;
            view.addProperty("byteOffset", out.size());
            out.write(data, offset, view.get("byteLength").getAsInt());
            while (out.size() % 4 != 0) {
                out.write(0);
            }
        }
        arrayOf(doc, "buffers").get(0).getAsJsonObject().addProperty("byteLength", out.size());
        return out.toByteArray();
    }

    private static int[] remove(JsonArray array, Set<Integer> gone) {
        Set<Integer> rest = new LinkedHashSet<>();
        for (int i = 0; i < array.size(); i++) {
            if (!gone.contains(i)) {
                rest.add(i);
            }
        }
        return arrange(array, rest);
    }

    /** Puts elements in a new order without the ones that are not in it, and returns all new places or -1. */
    private static int[] arrange(JsonArray array, Set<Integer> order) {
        int[] places = new int[array.size()];
        Arrays.fill(places, -1);
        JsonArray before = new JsonArray();
        before.addAll(array);
        while (!array.isEmpty()) {
            array.remove(array.size() - 1);
        }
        for (int i : order) {
            places[i] = array.size();
            array.add(before.get(i));
        }
        return places;
    }

    private static void renumber(JsonObject object, String name, int[] places) {
        if (object.has(name)) {
            object.addProperty(name, places[object.get(name).getAsInt()]);
        }
    }

    private static void renumber(JsonArray numbers, int[] places) {
        for (int i = numbers.size() - 1; i >= 0; i--) {
            int place = places[numbers.get(i).getAsInt()];
            if (place < 0) {
                numbers.remove(i);
            } else {
                numbers.set(i, new JsonPrimitive(place));
            }
        }
    }

    private static JsonArray arrayOf(JsonObject object, String name) {
        return object.has(name) ? object.getAsJsonArray(name) : new JsonArray();
    }
}
