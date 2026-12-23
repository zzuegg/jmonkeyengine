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
package org.jmonkeyengine.quality;

import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.asset.ModelKey;
import com.jme3.asset.TextureKey;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.Light;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.Transform;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.control.Control;
import com.jme3.system.JmeSystem;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Loads every model, material and texture of the engine's test data through the asset manager and
 * writes down what came out. Comparing the notes of two engine versions shows which existing game
 * files would load differently. Like {@link SceneRecorder} this runs on either version.
 */
final class AssetCheck {

    private static final Pattern MODELS
            = Pattern.compile("(?i).*\\.(j3o|gltf|glb|obj|scene|mesh\\.xml)");
    private static final Pattern MATERIALS = Pattern.compile("(?i).*\\.j3m");
    private static final Pattern TEXTURES = Pattern.compile("(?i).*\\.(png|jpg|jpeg|dds|hdr|tga|gif|bmp|webp|pfm)");

    private final AssetManager assets;
    private final Path output;
    private final List<String> lines = new ArrayList<>();

    private AssetCheck(Path output) {
        URL config = JmeSystem.getPlatformAssetConfigURL();
        this.assets = JmeSystem.newAssetManager(config);
        this.output = output;
    }

    /**
     * Describes all assets in {@code assets.txt}, and saves the models that load as j3o files.
     *
     * @param output the directory to write to
     * @param savedModels a directory of j3o files that another version saved, or null
     */
    static void describe(Path output, Path savedModels) throws IOException {
        AssetCheck check = new AssetCheck(output);
        for (String name : check.assetNames()) {
            check.describe(name);
        }
        if (savedModels != null) {
            check.assets.registerLocator(savedModels.toString(), FileLocator.class);
            try (var files = Files.walk(savedModels)) {
                for (Path file : files.filter(Files::isRegularFile).sorted().collect(Collectors.toList())) {
                    String name = savedModels.relativize(file).toString().replace(File.separatorChar, '/');
                    check.note("saved by the other version: " + name,
                            () -> describeSpatial(check.assets.loadModel(new ModelKey(name))));
                }
            }
        }
        Files.write(output.resolve("assets.txt"), check.lines);
    }

    private List<String> assetNames() throws IOException {
        List<String> names = new ArrayList<>();
        URL marker = AssetCheck.class.getClassLoader().getResource("Models/Oto/Oto.j3o");
        String jar = marker.getPath().replaceFirst("^file:", "").replaceFirst("!.*$", "");
        try (JarFile file = new JarFile(jar)) {
            file.stream().map(entry -> entry.getName()).forEach(names::add);
        }
        Collections.sort(names);
        return names;
    }

    private void describe(String name) {
        if (MODELS.matcher(name).matches()) {
            note(name, () -> {
                // Not every j3o file is a model, light probes are stored in them too.
                AssetKey<?> key = new ModelKey(name);
                Object asset = assets.loadAsset(key);
                if (!(asset instanceof Spatial)) {
                    return asset.getClass().getName();
                }
                Spatial model = (Spatial) asset;
                String description = describeSpatial(model);
                Path file = output.resolve("models").resolve(name + ".j3o");
                Files.createDirectories(file.getParent());
                BinaryExporter.getInstance().save(model, file.toFile());
                return description;
            });
        } else if (MATERIALS.matcher(name).matches()) {
            note(name, () -> describeMaterial(assets.loadMaterial(name)));
        } else if (TEXTURES.matcher(name).matches()) {
            note(name, () -> {
                Image image = assets.loadTexture(new TextureKey(name)).getImage();
                return describeImage(image);
            });
        }
        assets.clearCache();
    }

    private interface Description {
        String get() throws Exception;
    }

    private void note(String name, Description description) {
        String text;
        try {
            text = description.get();
        } catch (Exception | LinkageError | StackOverflowError e) {
            text = "  FAILED " + e.getClass().getName() + "\n";
        }
        for (String line : text.split("\n")) {
            lines.add(name + "\t" + line);
        }
    }

    private static String describeSpatial(Spatial root) {
        StringBuilder text = new StringBuilder();
        describeSpatial(root, "", text);
        return text.toString();
    }

    private static void describeSpatial(Spatial spatial, String indent, StringBuilder text) {
        text.append(indent).append(spatial.getClass().getSimpleName()).append(" '").append(spatial.getName())
                .append("' ").append(describe(spatial.getLocalTransform()))
                .append(' ').append(spatial.getLocalQueueBucket()).append(' ').append(spatial.getLocalShadowMode())
                .append(' ').append(spatial.getLocalCullHint());
        Collection<String> keys = spatial.getUserDataKeys();
        if (!keys.isEmpty()) {
            text.append(" data").append(keys.stream().sorted().collect(Collectors.toList()));
        }
        text.append('\n');
        for (int i = 0; i < spatial.getNumControls(); i++) {
            Control control = spatial.getControl(i);
            text.append(indent).append("  control ").append(control.getClass().getSimpleName()).append('\n');
        }
        // Sorted, because the glTF loader of release 3.10.0 adds lights in no particular order.
        List<String> lights = new ArrayList<>();
        for (Light light : spatial.getLocalLightList()) {
            lights.add("  light " + light.getType() + ' ' + light.getColor() + ' ' + light.getName());
        }
        Collections.sort(lights);
        lights.forEach(light -> text.append(indent).append(light).append('\n'));
        if (spatial instanceof Geometry) {
            Geometry geometry = (Geometry) spatial;
            describeMesh(geometry.getMesh(), indent + "  ", text);
            if (geometry.getMaterial() != null) {
                text.append(describeMaterial(geometry.getMaterial()).indent(indent.length() + 2));
            }
        } else if (spatial instanceof Node) {
            for (Spatial child : ((Node) spatial).getChildren()) {
                describeSpatial(child, indent + "  ", text);
            }
        }
    }

    private static String describe(Transform transform) {
        var t = transform.getTranslation();
        var r = transform.getRotation();
        var s = transform.getScale();
        return String.format(Locale.ROOT, "at %.3f %.3f %.3f turned %.3f %.3f %.3f %.3f scaled %.3f %.3f %.3f",
                t.x, t.y, t.z, r.getX(), r.getY(), r.getZ(), r.getW(), s.x, s.y, s.z).replace("-0.000", "0.000");
    }

    private static void describeMesh(Mesh mesh, String indent, StringBuilder text) {
        text.append(indent).append("mesh ").append(mesh.getMode()).append(' ').append(mesh.getVertexCount())
                .append(" vertices ").append(mesh.getTriangleCount()).append(" triangles ")
                .append(mesh.getNumLodLevels()).append(" lods\n");
        List<VertexBuffer> buffers = new ArrayList<>(mesh.getBufferList());
        buffers.sort((a, b) -> a.getBufferType().name().compareTo(b.getBufferType().name()));
        for (VertexBuffer buffer : buffers) {
            text.append(indent).append("  ").append(buffer.getBufferType()).append(' ').append(buffer.getFormat())
                    .append(' ').append(buffer.getNumComponents()).append(' ')
                    .append(buffer.getData() == null ? "empty" : checksum(buffer.getData())).append('\n');
        }
    }

    private static String describeMaterial(Material material) {
        StringBuilder text = new StringBuilder("material ").append(material.getMaterialDef().getAssetName())
                .append(material.isTransparent() ? " transparent" : "").append(' ')
                .append(material.getAdditionalRenderState().getBlendMode()).append(' ')
                .append(material.getAdditionalRenderState().getFaceCullMode()).append('\n');
        List<MatParam> parameters = new ArrayList<>(material.getParams());
        parameters.sort((a, b) -> a.getName().compareTo(b.getName()));
        for (MatParam parameter : parameters) {
            Object value = parameter.getValue();
            String shown;
            if (value instanceof Texture) {
                Texture texture = (Texture) value;
                shown = (texture.getKey() == null ? "embedded" : texture.getKey().getName()) + ' '
                        + texture.getMinFilter() + ' ' + texture.getMagFilter() + ' '
                        + texture.getWrap(Texture.WrapAxis.S);
            } else if (value != null && value.getClass().isArray()) {
                shown = value.getClass().getSimpleName();
            } else {
                shown = String.valueOf(value);
            }
            text.append("  ").append(parameter.getVarType()).append(' ').append(parameter.getName()).append(" = ")
                    .append(shown).append('\n');
        }
        return text.toString();
    }

    private static String describeImage(Image image) {
        StringBuilder text = new StringBuilder().append("image ").append(image.getWidth()).append('x')
                .append(image.getHeight()).append(' ').append(image.getFormat()).append(' ')
                .append(image.getColorSpace()).append(' ')
                .append(image.getMipMapSizes() == null ? 1 : image.getMipMapSizes().length).append(" levels");
        for (ByteBuffer data : image.getData()) {
            text.append(' ').append(data == null ? "empty" : checksum(data));
        }
        return text.append('\n').toString();
    }

    private static String checksum(Buffer data) {
        long hash = 1;
        Buffer copy = data instanceof ByteBuffer ? ((ByteBuffer) data).duplicate()
                : data instanceof FloatBuffer ? ((FloatBuffer) data).duplicate()
                : data instanceof ShortBuffer ? ((ShortBuffer) data).duplicate()
                : data instanceof IntBuffer ? ((IntBuffer) data).duplicate() : null;
        if (copy == null) {
            return data.getClass().getSimpleName() + ' ' + data.limit();
        }
        copy.rewind();
        int count = copy.remaining();
        for (int i = 0; i < count; i++) {
            long value;
            if (copy instanceof ByteBuffer) {
                value = ((ByteBuffer) copy).get();
            } else if (copy instanceof FloatBuffer) {
                // Rounded, because generated tangents may differ in the last bits.
                value = Math.round(((FloatBuffer) copy).get() * 1000.0);
            } else if (copy instanceof ShortBuffer) {
                value = ((ShortBuffer) copy).get();
            } else {
                value = ((IntBuffer) copy).get();
            }
            hash = hash * 31 + value;
        }
        return count + ":" + Long.toHexString(hash);
    }
}
