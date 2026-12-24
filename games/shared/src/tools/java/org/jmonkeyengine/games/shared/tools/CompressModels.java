package org.jmonkeyengine.games.shared.tools;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.meshoptimizer.MeshOptimizer;

/**
 * Makes glTF files, .gltf and .glb, several times smaller with EXT_meshopt_compression, which the engine unpacks while loading. Numbers
 * are rounded to a precision that nobody can see. Vertices and triangles are sorted, except where something shines
 * through. Parts that are drawn the same way become one, see {@link JoinParts}. Files that are done already are left
 * alone, so it can run over whole asset folders again after an art script.
 *
 * <p>Arguments: files and folders, and optionally "--expand" to get plain files back, for a script that reads them.
 * "--apart=Hat,Sack" names skinned nodes that a program shows and hides, so they do not become part of another one.
 * Name all folders whose materials the models use, because these tell what shines through.
 */
public final class CompressModels {

    private static final String EXTENSION = "EXT_meshopt_compression";
    private static final int FLOAT = 5126;
    private static final int SHORT = 5123;
    private static final int INT = 5125;
    /** No rounding. */
    private static final int EXACT = Integer.MIN_VALUE;
    private static final Pattern DEFINITION = Pattern.compile(":\\s*(\\S+\\.j3md)");
    /** Light on top of light, which is the same in every order. */
    private static final Pattern ORDERED = Pattern.compile("Blend (?!Additive|AlphaAdditive)");
    private static final int GLB = 0x46546C67;
    private static final int GLB_TEXT = 0x4E4F534A;
    private static final int GLB_DATA = 0x004E4942;
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    /** All materials that something shines through, such as "Nature/Cascade". */
    private final Set<String> blended = new HashSet<>();
    /** Those of them that have to be drawn from the back to the front. */
    private final Set<String> ordered = new HashSet<>();
    private final Set<String> known = new HashSet<>();
    private final Set<String> apart = new HashSet<>();
    private long before;
    private long after;

    private CompressModels() {
    }

    public static void main(String[] args) throws IOException {
        CompressModels tool = new CompressModels();
        boolean expand = List.of(args).contains("--expand");
        for (String arg : args) {
            if (arg.startsWith("--apart=")) {
                tool.apart.addAll(List.of(arg.substring(arg.indexOf('=') + 1).split(",")));
            }
        }
        tool.findBlended(Stream.of(args).filter(a -> !a.startsWith("--")).map(Path::of).toList());
        for (String arg : args) {
            if (!arg.startsWith("--")) {
                try (Stream<Path> files = Files.walk(Path.of(arg))) {
                    files.filter(f -> f.toString().endsWith(".gltf") || f.toString().endsWith(".glb")).sorted().forEach(f -> tool.convert(f, expand));
                }
            }
        }
        System.out.printf("%.1f MB before, %.1f MB after%n", tool.before / 1e6, tool.after / 1e6);
    }

    private void findBlended(List<Path> folders) throws IOException {
        for (Path folder : folders) {
            Path materials = folder.resolve("Materials");
            if (!Files.isDirectory(materials)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(materials)) {
                for (Path file : files.filter(f -> f.toString().endsWith(".j3m")).toList()) {
                    String text = Files.readString(file);
                    Matcher definition = DEFINITION.matcher(text);
                    if (definition.find()) {
                        for (Path other : folders) {
                            Path found = other.resolve(definition.group(1));
                            text += Files.exists(found) ? Files.readString(found) : "";
                        }
                    }
                    String name = materials.relativize(file).toString().replace('\\', '/').replaceFirst("\\.j3m$", "");
                    known.add(name);
                    if (text.contains("Blend ")) {
                        blended.add(name);
                        if (ORDERED.matcher(text).find()) {
                            ordered.add(name);
                        }
                    }
                }
            }
        }
    }

    /** A material of a folder that was not named. Something may shine through it. */
    private boolean isUnknown(String material) {
        return material.indexOf('/') > 0 && !known.contains(material);
    }

    private void convert(Path file, boolean expand) {
        try {
            if (file.toString().endsWith(".glb")) {
                convertSingle(file, expand);
                return;
            }
            JsonObject doc = GSON.fromJson(Files.readString(file), JsonObject.class);
            JsonArray buffers = doc.getAsJsonArray("buffers");
            if (buffers == null) {
                return;
            }
            boolean compressed = isCompressed(doc);
            Predicate<JsonObject> sorted = p -> isBlended(doc, p, n -> ordered.contains(n) || isUnknown(n));
            boolean join = !expand && JoinParts.isNeeded(doc, sorted, apart);
            if (compressed != expand && !join) {
                return;
            }
            Path binary = file.resolveSibling(buffers.get(0).getAsJsonObject().get("uri").getAsString());
            byte[] data = Files.readAllBytes(binary);
            byte[] result = compressed ? expand(doc, data) : data;
            if (join) {
                result = JoinParts.join(doc, result, sorted, apart);
            }
            if (!expand) {
                result = compress(doc, result, n -> blended.contains(n) || isUnknown(n));
            }
            // both are complete before one of them is replaced, because they only fit together
            Path newBinary = binary.resolveSibling(binary.getFileName() + ".new");
            Path newFile = file.resolveSibling(file.getFileName() + ".new");
            Files.write(newBinary, result);
            Files.writeString(newFile, GSON.toJson(doc) + "\n");
            Files.move(newBinary, binary, StandardCopyOption.REPLACE_EXISTING);
            Files.move(newFile, file, StandardCopyOption.REPLACE_EXISTING);
            before += data.length;
            after += result.length;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (RuntimeException e) {
            throw new IllegalStateException("Cannot convert " + file, e);
        }
    }

    /** Converts a .glb file, which holds the description and the data. Its parts stay as they are. */
    private void convertSingle(Path file, boolean expand) throws IOException {
        byte[] all = Files.readAllBytes(file);
        ByteBuffer in = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        int textLength = in.getInt(12);
        JsonObject doc = GSON.fromJson(new String(all, 20, textLength, StandardCharsets.UTF_8), JsonObject.class);
        int dataStart = 20 + textLength + 8;
        if (!doc.has("buffers") || dataStart > all.length || isCompressed(doc) != expand) {
            return;
        }
        if (in.getInt(24 + textLength) != GLB_DATA || dataStart + in.getInt(20 + textLength) != all.length
                || doc.getAsJsonArray("buffers").get(0).getAsJsonObject().has("uri")) {
            throw new IllegalArgumentException("more than a description and its data");
        }
        byte[] data = Arrays.copyOfRange(all, dataStart, dataStart + in.getInt(20 + textLength));
        byte[] result = expand ? expand(doc, data) : compress(doc, data, n -> blended.contains(n) || isUnknown(n));
        byte[] text = GSON.toJson(doc).getBytes(StandardCharsets.UTF_8);
        int textSize = (text.length + 3) / 4 * 4;
        int dataSize = (result.length + 3) / 4 * 4;
        ByteBuffer out = ByteBuffer.allocate(28 + textSize + dataSize).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(GLB).putInt(2).putInt(out.capacity());
        out.putInt(textSize).putInt(GLB_TEXT).put(text);
        while (out.position() < 20 + textSize) {
            out.put((byte) ' ');
        }
        out.putInt(dataSize).putInt(GLB_DATA).put(result);
        Path newFile = file.resolveSibling(file.getFileName() + ".new");
        Files.write(newFile, out.array());
        Files.move(newFile, file, StandardCopyOption.REPLACE_EXISTING);
        before += all.length;
        after += out.capacity();
    }

    private static boolean isCompressed(JsonObject doc) {
        JsonArray used = doc.getAsJsonArray("extensionsUsed");
        if (used != null) {
            for (JsonElement e : used) {
                if (e.getAsString().equals(EXTENSION)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static byte[] compress(JsonObject doc, byte[] data, Predicate<String> blended) {
        if (doc.getAsJsonArray("buffers").size() != 1) {
            throw new IllegalArgumentException("more than one buffer");
        }
        JsonArray views = doc.getAsJsonArray("bufferViews");
        JsonArray accessors = doc.getAsJsonArray("accessors");
        String[] uses = findUses(doc, accessors.size());
        int positions = findPositionExponent(doc, accessors);
        Block[] blocks = new Block[views.size()];
        for (int i = 0; i < blocks.length; i++) {
            blocks[i] = new Block(views.get(i).getAsJsonObject(), data);
        }
        for (int i = 0; i < accessors.size(); i++) {
            JsonObject accessor = accessors.get(i).getAsJsonObject();
            blocks[accessor.get("bufferView").getAsInt()].use(accessor, uses[i], positions);
        }
        for (Block block : blocks) {
            block.prepare();
        }
        if (doc.has("meshes")) {
            sort(doc, blocks, blended);
        }
        Output out = new Output();
        int plainSize = 0;
        for (int i = 0; i < blocks.length; i++) {
            JsonObject view = views.get(i).getAsJsonObject();
            Block block = blocks[i];
            JsonObject packed = block.pack(out);
            if (packed == null) {
                view.addProperty("byteOffset", out.add(block.data));
            } else {
                view.addProperty("buffer", 1);
                view.addProperty("byteOffset", plainSize);
                view.addProperty("byteLength", block.data.length);
                plainSize += (block.data.length + 3) / 4 * 4;
                JsonObject extensions = new JsonObject();
                extensions.add(EXTENSION, packed);
                view.add("extensions", extensions);
            }
        }
        byte[] result = out.toBytes();
        JsonArray buffers = doc.getAsJsonArray("buffers");
        buffers.get(0).getAsJsonObject().addProperty("byteLength", result.length);
        // stands for the unpacked data, which is not in any file
        JsonObject plain = new JsonObject();
        plain.addProperty("byteLength", plainSize);
        JsonObject fallback = new JsonObject();
        fallback.addProperty("fallback", true);
        JsonObject extensions = new JsonObject();
        extensions.add(EXTENSION, fallback);
        plain.add("extensions", extensions);
        buffers.add(plain);
        for (String key : List.of("extensionsUsed", "extensionsRequired")) {
            if (!doc.has(key)) {
                doc.add(key, new JsonArray());
            }
            doc.getAsJsonArray(key).add(EXTENSION);
        }
        return result;
    }

    /** What each accessor is for: the name of an attribute, "indices", "rotation" and so on. */
    private static String[] findUses(JsonObject doc, int count) {
        String[] uses = new String[count];
        if (doc.has("meshes")) {
            for (JsonElement mesh : doc.getAsJsonArray("meshes")) {
                for (JsonElement e : mesh.getAsJsonObject().getAsJsonArray("primitives")) {
                    JsonObject primitive = e.getAsJsonObject();
                    primitive.getAsJsonObject("attributes").entrySet().forEach(a -> uses[a.getValue().getAsInt()] = a.getKey());
                    if (primitive.has("indices") && (!primitive.has("mode") || primitive.get("mode").getAsInt() == 4)) {
                        uses[primitive.get("indices").getAsInt()] = "indices";
                    }
                }
            }
        }
        if (doc.has("animations")) {
            for (JsonElement e : doc.getAsJsonArray("animations")) {
                JsonArray samplers = e.getAsJsonObject().getAsJsonArray("samplers");
                for (JsonElement c : e.getAsJsonObject().getAsJsonArray("channels")) {
                    JsonObject channel = c.getAsJsonObject();
                    JsonObject sampler = samplers.get(channel.get("sampler").getAsInt()).getAsJsonObject();
                    uses[sampler.get("output").getAsInt()] = channel.getAsJsonObject("target").get("path").getAsString();
                }
            }
        }
        return uses;
    }

    /** The same precision for all meshes of a file, so that no gaps open between neighbors: from 0.12 to 0.5 mm. */
    private static int findPositionExponent(JsonObject doc, JsonArray accessors) {
        float farthest = 0;
        for (JsonElement mesh : doc.has("meshes") ? doc.getAsJsonArray("meshes") : new JsonArray()) {
            for (JsonElement p : mesh.getAsJsonObject().getAsJsonArray("primitives")) {
                int position = p.getAsJsonObject().getAsJsonObject("attributes").get("POSITION").getAsInt();
                JsonObject accessor = accessors.get(position).getAsJsonObject();
                for (String key : List.of("min", "max")) {
                    for (JsonElement value : accessor.getAsJsonArray(key)) {
                        farthest = Math.max(farthest, Math.abs(value.getAsFloat()));
                    }
                }
            }
        }
        return farthest < 4 ? -13 : farthest < 32 ? -12 : -11;
    }

    private static int findExponent(String use, int positions) {
        if (use == null) {
            return EXACT;                                      // times and matrices
        }
        if (use.startsWith("TEXCOORD")) {
            return -12;
        }
        return switch (use) {
            case "POSITION" -> positions;
            case "NORMAL", "TANGENT", "COLOR_0" -> -8;
            case "WEIGHTS_0" -> -8;
            case "rotation", "translation" -> -15;
            default -> EXACT;
        };
    }

    /** Sorts the triangles and vertices of every mesh by neighborhood, which also makes them faster to draw. */
    private static void sort(JsonObject doc, Block[] blocks, Predicate<String> blended) {
        JsonArray accessors = doc.getAsJsonArray("accessors");
        Map<Integer, Integer> times = new HashMap<>();
        List<JsonObject> primitives = new ArrayList<>();
        for (JsonElement mesh : doc.getAsJsonArray("meshes")) {
            for (JsonElement e : mesh.getAsJsonObject().getAsJsonArray("primitives")) {
                primitives.add(e.getAsJsonObject());
                findAccessors(e.getAsJsonObject()).forEach(a -> times.merge(a, 1, Integer::sum));
            }
        }
        for (JsonObject primitive : primitives) {
            List<Integer> all = findAccessors(primitive);
            boolean alone = all.stream().allMatch(a -> times.get(a) == 1 && blockOf(accessors, blocks, a).accessors.size() == 1);
            if (!alone || !primitive.has("indices") || primitive.has("targets") || isBlended(doc, primitive, blended)) {
                continue;                                      // what shines through depends on the order of the triangles
            }
            Block indices = blockOf(accessors, blocks, primitive.get("indices").getAsInt());
            List<Block> attributes = new ArrayList<>();
            primitive.getAsJsonObject("attributes").entrySet().forEach(a -> attributes.add(blockOf(accessors, blocks, a.getValue().getAsInt())));
            if (indices.isTriangles() && indices.packable && attributes.stream().allMatch(b -> b.packable)) {
                sort(indices, attributes);
            }
        }
    }

    private static List<Integer> findAccessors(JsonObject primitive) {
        List<Integer> found = new ArrayList<>();
        primitive.getAsJsonObject("attributes").entrySet().forEach(a -> found.add(a.getValue().getAsInt()));
        if (primitive.has("indices")) {
            found.add(primitive.get("indices").getAsInt());
        }
        return found;
    }

    private static Block blockOf(JsonArray accessors, Block[] blocks, int accessor) {
        return blocks[accessors.get(accessor).getAsJsonObject().get("bufferView").getAsInt()];
    }

    private static boolean isBlended(JsonObject doc, JsonObject primitive, Predicate<String> blended) {
        if (!primitive.has("material")) {
            return false;
        }
        JsonObject material = doc.getAsJsonArray("materials").get(primitive.get("material").getAsInt()).getAsJsonObject();
        return material.has("alphaMode") && material.get("alphaMode").getAsString().equals("BLEND")
                || material.has("name") && blended.test(material.get("name").getAsString());
    }

    private static void sort(Block indices, List<Block> attributes) {
        // vertices that are the same now become one
        int count = attributes.get(0).count();
        Map<List<ByteBuffer>, Integer> known = new HashMap<>();
        int[] same = new int[count];
        for (int i = 0; i < count; i++) {
            int vertex = i;
            same[i] = known.computeIfAbsent(attributes.stream().map(a -> a.element(vertex)).toList(), k -> vertex);
        }
        int[] triangles = indices.readIndices();
        int size = 0;
        for (int i = 0; i + 2 < triangles.length; i += 3) {
            int a = same[triangles[i]];
            int b = same[triangles[i + 1]];
            int c = same[triangles[i + 2]];
            if (a != b && b != c && c != a) {
                triangles[size++] = a;
                triangles[size++] = b;
                triangles[size++] = c;
            }
        }
        if (size == 0) {
            return;
        }
        IntBuffer source = MemoryUtil.memAllocInt(size);
        IntBuffer target = MemoryUtil.memAllocInt(size);
        source.put(triangles, 0, size).flip();
        MeshOptimizer.meshopt_optimizeVertexCacheStrip(target, source, count);
        int[] places = new int[count];
        Arrays.fill(places, -1);
        int[] order = new int[count];
        int used = 0;
        int[] result = new int[size];
        for (int i = 0; i < size; i++) {
            int vertex = target.get(i);
            if (places[vertex] < 0) {
                order[used] = vertex;
                places[vertex] = used++;
            }
            result[i] = places[vertex];
        }
        MemoryUtil.memFree(source);
        MemoryUtil.memFree(target);
        indices.writeIndices(result);
        for (Block attribute : attributes) {
            attribute.reorder(order, used);
        }
    }

    /** The data of a buffer view. */
    private static final class Block {
        private final List<JsonObject> accessors = new ArrayList<>();
        private final boolean interleaved;
        private String use;
        private int exponent = EXACT;
        private byte[] data;
        /** Decided once, because sorting can make the data shorter after its numbers have changed their form. */
        private boolean packable;

        Block(JsonObject view, byte[] file) {
            int offset = view.has("byteOffset") ? view.get("byteOffset").getAsInt() : 0;
            data = Arrays.copyOfRange(file, offset, offset + view.get("byteLength").getAsInt());
            interleaved = view.has("byteStride");
        }

        void use(JsonObject accessor, String use, int positions) {
            accessors.add(accessor);
            this.use = use;
            exponent = type() == FLOAT ? findExponent(use, positions) : EXACT;
        }

        int type() {
            return accessors.get(0).get("componentType").getAsInt();
        }

        int count() {
            return accessors.get(0).get("count").getAsInt();
        }

        int stride() {
            return data.length / count();
        }

        boolean isTriangles() {
            return "indices".equals(use) && (type() == SHORT || type() == INT);
        }

        /** Few numbers would only get longer, and data for several things is left alone. */
        private boolean isPackable() {
            return accessors.size() == 1 && !interleaved && !accessors.get(0).has("byteOffset") && data.length >= 64
                    && data.length % count() == 0 && (isTriangles() || stride() % 4 == 0 && stride() <= 256);
        }

        ByteBuffer element(int i) {
            return ByteBuffer.wrap(data, i * stride(), stride());
        }

        private ByteBuffer little() {
            return ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        }

        int[] readIndices() {
            int[] result = new int[count()];
            ByteBuffer buffer = little();
            for (int i = 0; i < result.length; i++) {
                result[i] = type() == SHORT ? buffer.getShort() & 0xffff : buffer.getInt();
            }
            return result;
        }

        void writeIndices(int[] indices) {
            data = new byte[indices.length * (type() == SHORT ? 2 : 4)];
            ByteBuffer buffer = little();
            for (int i : indices) {
                if (type() == SHORT) {
                    buffer.putShort((short) i);
                } else {
                    buffer.putInt(i);
                }
            }
            accessors.get(0).addProperty("count", indices.length);
        }

        void reorder(int[] order, int count) {
            int stride = stride();
            byte[] result = new byte[count * stride];
            for (int i = 0; i < count; i++) {
                System.arraycopy(data, order[i] * stride, result, i * stride, stride);
            }
            data = result;
            accessors.get(0).addProperty("count", count);
        }

        /** Decides what happens to the data, and turns floats into what the filter EXPONENTIAL reads: 8 bits for the exponent and 24 for a whole number. */
        void prepare() {
            packable = isPackable();
            if (!packable || exponent == EXACT) {
                exponent = EXACT;
                return;
            }
            ByteBuffer buffer = little();
            float largest = 0;
            for (int i = 0; i < data.length; i += 4) {
                largest = Math.max(largest, Math.abs(buffer.getFloat(i)));
            }
            if (!Float.isFinite(largest)) {
                throw new IllegalArgumentException("not a number in the data for " + use);
            }
            while (largest * Math.scalb(1f, -exponent) >= (1 << 23) - 1) {
                exponent++;                                    // far away, less precision has to do
            }
            float scale = Math.scalb(1f, -exponent);
            for (int i = 0; i < data.length; i += 4) {
                float value = buffer.getFloat(i) * scale;
                buffer.putInt(i, exponent << 24 | Math.round(value) & 0xffffff);
            }
            if ("WEIGHTS_0".equals(use)) {
                keepSum(buffer);
            }
        }

        /** Weights that don't add up to one would move a vertex, so the largest gets what rounding took. */
        private void keepSum(ByteBuffer buffer) {
            for (int i = 0; i < data.length; i += 16) {
                int sum = 0;
                int largest = i;
                for (int k = i; k < i + 16; k += 4) {
                    sum += buffer.getInt(k) & 0xffffff;
                    largest = (buffer.getInt(k) & 0xffffff) > (buffer.getInt(largest) & 0xffffff) ? k : largest;
                }
                if (sum > 0) {
                    int value = (buffer.getInt(largest) & 0xffffff) + (1 << -exponent) - sum;
                    buffer.putInt(largest, exponent << 24 | value & 0xffffff);
                }
            }
        }

        /** Returns the description of the packed data, or null if this data stays as it is. */
        JsonObject pack(Output out) {
            if (!packable) {
                return null;
            }
            int count = count();
            int stride = stride();
            JsonObject packed = new JsonObject();
            ByteBuffer source = MemoryUtil.memAlloc(isTriangles() ? count * 4 : data.length);
            ByteBuffer target;
            long size;
            if (isTriangles()) {
                source.asIntBuffer().put(readIndices());
                target = MemoryUtil.memAlloc((int) MeshOptimizer.meshopt_encodeIndexBufferBound(count, 1L << 30));
                MeshOptimizer.meshopt_encodeIndexVersion(1);
                size = MeshOptimizer.meshopt_encodeIndexBuffer(target, source.asIntBuffer());
            } else {
                source.put(data).flip();
                target = MemoryUtil.memAlloc((int) MeshOptimizer.meshopt_encodeVertexBufferBound(count, stride));
                MeshOptimizer.meshopt_encodeVertexVersion(0);  // the only one that the extension allows
                size = MeshOptimizer.meshopt_encodeVertexBuffer(target, source, count, stride);
            }
            byte[] result = new byte[(int) size];
            target.get(0, result);
            MemoryUtil.memFree(source);
            MemoryUtil.memFree(target);
            if (size == 0) {
                throw new IllegalStateException("meshoptimizer failed for " + use);
            }
            packed.addProperty("buffer", 0);
            packed.addProperty("byteOffset", out.add(result));
            packed.addProperty("byteLength", size);
            packed.addProperty("byteStride", stride);
            packed.addProperty("count", count);
            packed.addProperty("mode", isTriangles() ? "TRIANGLES" : "ATTRIBUTES");
            if (exponent != EXACT) {
                packed.addProperty("filter", "EXPONENTIAL");
            }
            return packed;
        }
    }

    private static byte[] expand(JsonObject doc, byte[] data) {
        Output out = new Output();
        for (JsonElement e : doc.getAsJsonArray("bufferViews")) {
            JsonObject view = e.getAsJsonObject();
            byte[] raw = new byte[view.get("byteLength").getAsInt()];
            JsonObject extensions = view.getAsJsonObject("extensions");
            if (extensions == null) {
                System.arraycopy(data, view.get("byteOffset").getAsInt(), raw, 0, raw.length);
            } else {
                unpack(extensions.getAsJsonObject(EXTENSION), data, raw);
                view.remove("extensions");
                view.addProperty("buffer", 0);
            }
            view.addProperty("byteOffset", out.add(raw));
        }
        byte[] result = out.toBytes();
        doc.getAsJsonArray("buffers").remove(1);
        doc.getAsJsonArray("buffers").get(0).getAsJsonObject().addProperty("byteLength", result.length);
        for (String key : List.of("extensionsUsed", "extensionsRequired")) {
            JsonArray names = doc.getAsJsonArray(key);
            for (int i = names.size() - 1; i >= 0; i--) {
                if (names.get(i).getAsString().equals(EXTENSION)) {
                    names.remove(i);
                }
            }
            if (names.isEmpty()) {
                doc.remove(key);
            }
        }
        return result;
    }

    private static void unpack(JsonObject packed, byte[] data, byte[] raw) {
        int count = packed.get("count").getAsInt();
        int stride = packed.get("byteStride").getAsInt();
        int length = packed.get("byteLength").getAsInt();
        ByteBuffer source = MemoryUtil.memAlloc(length);
        ByteBuffer target = MemoryUtil.memAlloc(raw.length);
        try {
            source.put(data, packed.get("byteOffset").getAsInt(), length).flip();
            int error = packed.get("mode").getAsString().equals("TRIANGLES")
                    ? MeshOptimizer.meshopt_decodeIndexBuffer(target, count, stride, source)
                    : MeshOptimizer.meshopt_decodeVertexBuffer(target, count, stride, source);
            if (error != 0) {
                throw new IllegalStateException("meshoptimizer error " + error);
            }
            String filter = packed.has("filter") ? packed.get("filter").getAsString() : "NONE";
            if (!filter.equals("NONE") && !filter.equals("EXPONENTIAL")) {
                throw new IllegalArgumentException("made by another program, with the filter " + filter);
            }
            if (filter.equals("EXPONENTIAL")) {
                for (int i = 0; i < raw.length; i += 4) {
                    int value = target.getInt(i);
                    target.putFloat(i, Math.scalb((float) (value << 8 >> 8), value >> 24));
                }
            }
            target.get(0, raw);
        } finally {
            MemoryUtil.memFree(source);
            MemoryUtil.memFree(target);
        }
    }

    /** Collects the data of the new file. Data that is in it already is not stored twice. */
    private static final class Output {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final Map<ByteBuffer, Integer> places = new HashMap<>();

        int add(byte[] data) {
            return places.computeIfAbsent(ByteBuffer.wrap(data), k -> {
                while (bytes.size() % 4 != 0) {
                    bytes.write(0);
                }
                int place = bytes.size();
                bytes.writeBytes(data);
                return place;
            });
        }

        byte[] toBytes() {
            while (bytes.size() % 4 != 0) {
                bytes.write(0);
            }
            return bytes.toByteArray();
        }
    }
}
