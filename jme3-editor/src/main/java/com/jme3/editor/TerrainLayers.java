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

import com.jme3.asset.AssetManager;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.AssetLinkNode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.terrain.geomipmap.TerrainPatch;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.texture.Image;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.texture.image.ImageRaster;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The layers of a terrain, such as grass and rock. They lie on each other, and a
 * picture inside of the scene tells how much of each one can be seen where.
 */
final class TerrainLayers {

    /** One picture holds the weights of four. */
    static final int MOST = 4;
    private static final String DEFINITION = "Common/MatDefs/Terrain/PBRTerrain.j3md";
    private static final String WEIGHTS = "AlphaMap";
    /** Grass, earth, rock and sand, until the user chooses pictures. */
    private static final ColorRGBA[] COLORS = {new ColorRGBA(0.10f, 0.16f, 0.04f, 1),
        new ColorRGBA(0.17f, 0.09f, 0.045f, 1), new ColorRGBA(0.2f, 0.2f, 0.21f, 1),
        new ColorRGBA(0.55f, 0.42f, 0.24f, 1)};
    private static final int FLAT = 4;

    private TerrainLayers() {
    }

    private static Material material(AssetManager assetManager, int cells) {
        Material material = new Material(assetManager, DEFINITION);
        material.setTexture(WEIGHTS, weights(Math.min(1024, cells * 2)));
        return material;
    }

    /** Makes the material of a new terrain. */
    static Material create(AssetManager assetManager, int cells, float size) {
        Material material = material(assetManager, cells);
        for (int layer = 0; layer < 3; layer++) {
            fill(material, layer, flat(COLORS[layer]), size / 8);
        }
        return material;
    }

    private static void fill(Material material, int layer, Texture picture, float repeats) {
        material.setTexture(picture(layer), picture);
        material.setFloat(scale(layer), Math.max(1, repeats));
        material.setFloat(roughness(layer), 0.9f);
    }

    static String picture(int layer) {
        return "AlbedoMap_" + layer;
    }

    static String normals(int layer) {
        return "NormalMap_" + layer;
    }

    /** The name of how often the picture fits on the terrain. */
    static String scale(int layer) {
        return "AlbedoMap_" + layer + "_scale";
    }

    static String roughness(int layer) {
        return "Roughness_" + layer;
    }

    /** Makes weights that show only the first layer. */
    private static Texture2D weights(int size) {
        ByteBuffer data = BufferUtils.createByteBuffer(size * size * 4);
        for (int i = 0; i < size * size; i++) {
            data.put(i * 4, (byte) 255);
        }
        return texture(new Image(Format.RGBA8, size, size, data, ColorSpace.Linear));
    }

    private static Texture2D texture(Image image) {
        Texture2D texture = new Texture2D(image);
        texture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        texture.setMagFilter(Texture.MagFilter.Bilinear);
        return texture;
    }

    /** Makes a picture with a single color. */
    static Texture flat(ColorRGBA color) {
        int pixel = color.getAsSrgb().asIntABGR();
        ByteBuffer data = BufferUtils.createByteBuffer(FLAT * FLAT * 4);
        for (int i = 0; i < FLAT * FLAT; i++) {
            data.put(i * 4, (byte) pixel).put(i * 4 + 1, (byte) (pixel >> 8)).put(i * 4 + 2, (byte) (pixel >> 16))
                    .put(i * 4 + 3, (byte) 255);
        }
        Texture2D texture = texture(new Image(Format.RGBA8, FLAT, FLAT, data, ColorSpace.sRGB));
        texture.setWrap(Texture.WrapMode.Repeat);
        return texture;
    }

    /** Returns the color of a picture from {@link #flat}, or null if it is another one. */
    static ColorRGBA colorOf(Texture picture) {
        Image image = picture == null || picture.getKey() != null ? null : picture.getImage();
        if (image == null || image.getWidth() != FLAT || image.getHeight() != FLAT || image.getFormat() != Format.RGBA8) {
            return null;
        }
        ByteBuffer data = image.getData(0);
        for (int i = 0; i < FLAT * FLAT; i++) {
            if (data.getInt(i * 4) != data.getInt(0) || data.get(i * 4 + 3) != -1) {
                return null;
            }
        }
        return new ColorRGBA().setAsSrgb((data.get(0) & 255) / 255f, (data.get(1) & 255) / 255f,
                (data.get(2) & 255) / 255f, 1);
    }

    /** Returns how many layers there are. */
    static int count(Material material) {
        int count = 0;
        while (count < MOST && material.getMaterialDef().getMaterialParam(picture(count)) != null
                && material.getParam(picture(count)) != null) {
            count++;
        }
        return count;
    }

    private static boolean hasLayers(Material material) {
        return material != null && DEFINITION.equals(material.getMaterialDef().getAssetName()) && count(material) > 0;
    }

    /** Tells whether there are more layers than the brush can change. */
    static boolean hasTooMany(TerrainGround ground) {
        return ground.getPatches().stream().map(TerrainPatch::getMaterial)
                .anyMatch(material -> hasLayers(material) && material.getParam(picture(MOST)) != null);
    }

    /**
     * Tells whether the terrain can be painted as it is. Others need {@link #prepare} first.
     *
     * @param all the terrains of the scene, because two of them may share what is painted
     */
    static boolean isReady(TerrainGround ground, List<TerrainGround> all) {
        Material material = ground.getMaterial();
        if (!hasOwnWeights(material) || material.getParam(picture(MOST)) != null) {
            return false;
        }
        for (int i = 0; i < count(material); i++) {
            if (material.getParam(scale(i)) == null || material.getParam(roughness(i)) == null) {
                return false;
            }
        }
        for (TerrainPatch patch : ground.getPatches()) {
            if (patch.getMaterial() != material) {
                return false;
            }
        }
        Image image = imageOf(material);
        for (TerrainGround other : all) {
            if (other.getTerrain() == ground.getTerrain()) {
                continue;
            }
            for (TerrainPatch patch : other.getPatches()) {
                Material next = patch.getMaterial();
                if (next == material || hasOwnWeights(next) && imageOf(next) == image) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Tells whether there are weights inside of the scene that a brush can change. */
    private static boolean hasOwnWeights(Material material) {
        if (!hasLayers(material) || material.getKey() != null || !(material.getParamValue(WEIGHTS) instanceof Texture)) {
            return false;
        }
        Texture weights = material.getParamValue(WEIGHTS);
        Image image = weights.getImage();
        return weights.getKey() == null && image != null && image.getFormat() == Format.RGBA8 && !image.hasMipmaps()
                && image.getData().size() == 1 && image.getData(0) != null && image.getWidth() == image.getHeight();
    }

    /** Tells whether the picture is laid on from three sides, by the place and not by the texture coordinates. */
    static boolean isFromThreeSides(Material material, int layer) {
        return Boolean.TRUE.equals(material.getParamValue("useTriPlanarMapping"))
                || Boolean.TRUE.equals(material.getParamValue("UseTriPlanarMapping_" + layer));
    }

    /**
     * Makes a material for a terrain that can be painted. If the terrain has layers
     * of the same kind already, they stay as they are.
     *
     * @throws RuntimeException if the weights that it has can't be read
     */
    static Material prepare(TerrainGround ground, AssetManager assetManager) {
        // A part of it may have been given another material.
        Material old = ground.getPatches().stream().map(TerrainPatch::getMaterial).filter(TerrainLayers::hasLayers)
                .findFirst().orElse(ground.getMaterial());
        int cells = ground.getSize() - 1;
        float size = cells * Math.abs(ground.getScale().x);
        if (!hasLayers(old)) {
            Material material = create(assetManager, cells, size);
            Object color = old == null ? null : old.getParamValue("BaseColor");
            if (color instanceof ColorRGBA) {
                material.setTexture(picture(0), flat((ColorRGBA) color));
            }
            return material;
        }
        Material material = old.clone();
        // A material from a file is loaded again with the scene, so what is painted would be lost.
        material.setKey(null);
        for (int i = 0; i < count(material); i++) {
            if (material.getParam(scale(i)) == null) {
                material.setFloat(scale(i), isFromThreeSides(material, i) ? 1 : Math.max(1, size / 8));
            }
            if (material.getParam(roughness(i)) == null) {
                material.setFloat(roughness(i), 0);
            }
        }
        Texture weights = old.getParamValue(WEIGHTS);
        material.setTexture(WEIGHTS, weights == null ? weights(Math.min(1024, cells * 2)) : readable(weights.getImage()));
        return material;
    }

    private static Texture readable(Image image) {
        int size = Math.max(image.getWidth(), image.getHeight());
        ImageRaster raster = ImageRaster.create(image);
        ByteBuffer data = BufferUtils.createByteBuffer(size * size * 4);
        ColorRGBA color = new ColorRGBA();
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                raster.getPixel(x * image.getWidth() / size, y * image.getHeight() / size, color);
                int i = (y * size + x) * 4;
                data.put(i, toByte(color.r)).put(i + 1, toByte(color.g)).put(i + 2, toByte(color.b))
                        .put(i + 3, toByte(color.a));
            }
        }
        return texture(new Image(Format.RGBA8, size, size, data, ColorSpace.Linear));
    }

    private static byte toByte(float share) {
        return (byte) Math.round(FastMath.clamp(share, 0, 1) * 255);
    }

    /** Puts another layer on the others, or takes the last one away, in one step that can be undone. */
    static void change(TerrainGround ground, SceneDocument document, boolean add) {
        Material material = ground.getMaterial();
        int layer = add ? count(material) : count(material) - 1;
        Image image = imageOf(material);
        byte[] before = new byte[image.getWidth() * image.getHeight()];
        for (int i = 0; i < before.length; i++) {
            before[i] = image.getData(0).get(i * 4 + layer);
        }
        List<MatParam> values = new ArrayList<>();
        for (String name : List.of(picture(layer), normals(layer), scale(layer), roughness(layer), "Metallic_" + layer)) {
            if (material.getParam(name) != null) {
                values.add(material.getParam(name).clone());
            }
        }
        float repeats = ground.getSize() * Math.abs(ground.getScale().x) / 8;
        Texture color = flat(COLORS[layer]);
        // A new layer can't be seen anywhere, whatever an old file has in the unused part of its weights.
        Runnable clear = () -> {
            for (int i = 0; i < before.length; i++) {
                image.getData(0).put(i * 4 + layer, (byte) 0);
            }
            image.setUpdateNeeded();
            Plants.refresh(ground, document);
        };
        Runnable back = () -> {
            for (int i = 0; i < before.length; i++) {
                image.getData(0).put(i * 4 + layer, before[i]);
            }
            image.setUpdateNeeded();
            List.of(picture(layer), normals(layer), scale(layer), roughness(layer), "Metallic_" + layer)
                    .forEach(material::clearParam);
            values.forEach(value -> set(material, value));
            Plants.refresh(ground, document);
        };
        document.getHistory().run(add ? "add a layer" : "remove a layer", () -> {
            clear.run();
            // A new layer must not get what is left of an older one.
            values.forEach(value -> material.clearParam(value.getName()));
            if (add) {
                fill(material, layer, color, repeats);
            }
        }, back);
    }

    private static void set(Material material, MatParam value) {
        if (value.getValue() instanceof Texture) {
            material.setTexture(value.getName(), (Texture) value.getValue());
        } else {
            material.setParam(value.getName(), value.getVarType(), value.getValue());
        }
    }

    private static Image imageOf(Material material) {
        return material.<Texture>getParamValue(WEIGHTS).getImage();
    }

    /** Gives copies their own weights, or else painting one would also paint the others. */
    static final class Separator {
        private final Map<Image, Texture> weights = new IdentityHashMap<>();
        /** What each material became. */
        private final Map<Material, Material> materials = new IdentityHashMap<>();

        /**
         * Changes the materials of a copy.
         *
         * @param original what was copied
         * @param copy the copy, which nobody has changed since
         */
        void separate(Spatial original, Spatial copy) {
            List<TerrainPatch> from = new ArrayList<>();
            List<TerrainPatch> to = new ArrayList<>();
            collect(original, from);
            collect(copy, to);
            for (int i = 0; i < from.size() && i < to.size(); i++) {
                Material old = from.get(i).getMaterial();
                // The engine makes a new material for each patch, even if they had the same.
                to.get(i).setMaterial(hasOwnWeights(old) ? materials.computeIfAbsent(old, this::copy) : old);
            }
        }

        private Material copy(Material old) {
            Image image = imageOf(old);
            for (Map.Entry<Material, Material> other : materials.entrySet()) {
                if (imageOf(other.getKey()) == image && other.getKey().contentEquals(old)) {
                    return other.getValue();
                }
            }
            Material own = old.clone();
            own.setTexture(WEIGHTS, weights.computeIfAbsent(image, key -> {
                Texture texture = old.<Texture>getParamValue(WEIGHTS).clone();
                texture.setImage(new Image(Format.RGBA8, image.getWidth(), image.getHeight(),
                        BufferUtils.clone(image.getData(0)), image.getColorSpace()));
                return texture;
            }));
            return own;
        }

        /** Leaves out what comes from linked files, because nobody can paint it. */
        private static void collect(Spatial part, List<TerrainPatch> result) {
            if (part instanceof TerrainPatch) {
                result.add((TerrainPatch) part);
            } else if (part instanceof Node && !(part instanceof AssetLinkNode)) {
                ((Node) part).getChildren().forEach(child -> collect(child, result));
            }
        }
    }

    /** Some of the weights, by tiles. */
    private static final class Tiles {
        private static final int TILE = 32;

        private final Image image;
        private final List<Integer> tiles = new ArrayList<>();
        private final List<byte[]> values = new ArrayList<>();

        private Tiles(Image image, byte[] all, boolean[] touched) {
            this.image = image;
            for (int i = 0; i < touched.length; i++) {
                if (touched[i]) {
                    tiles.add(i);
                    byte[] tile = new byte[TILE * TILE * 4];
                    int size = image.getWidth();
                    each(i, size, (from, to, length) -> System.arraycopy(all, from, tile, to, length));
                    values.add(tile);
                }
            }
        }

        private interface Row {
            void copy(int image, int tile, int length);
        }

        private static int across(int size) {
            return (size + TILE - 1) / TILE;
        }

        private static void each(int tile, int size, Row row) {
            int left = tile % across(size) * TILE;
            int top = tile / across(size) * TILE;
            for (int y = top; y < Math.min(size, top + TILE); y++) {
                row.copy((y * size + left) * 4, (y - top) * TILE * 4, Math.min(TILE, size - left) * 4);
            }
        }

        private void apply() {
            for (int i = 0; i < tiles.size(); i++) {
                byte[] tile = values.get(i);
                each(tiles.get(i), image.getWidth(), (to, from, length) -> image.getData(0).put(to, tile, from, length));
            }
            image.setUpdateNeeded();
        }
    }

    /** One stroke that shows more or less of a layer. */
    static final class Stroke implements TerrainShaper.Change {
        private final TerrainGround ground;
        private final Image image;
        private final int size;
        private final int layer;
        private final byte[] before;
        /** Finer than the picture, or else a weak brush would do nothing. */
        private final float[] now;
        private final boolean[] touched;
        /** Where the first point is in the picture, and how far it is to the next column and row. */
        private final Vector2f origin = new Vector2f();
        private final Vector2f step = new Vector2f();
        private boolean empty = true;

        Stroke(TerrainGround ground, int layer) {
            this.ground = ground;
            this.layer = layer;
            image = imageOf(ground.getMaterial());
            size = image.getWidth();
            before = new byte[size * size * 4];
            image.getData(0).duplicate().rewind().get(before);
            now = new float[before.length];
            for (int i = 0; i < now.length; i++) {
                now[i] = (before[i] & 255) / 255f;
            }
            touched = new boolean[Tiles.across(size) * Tiles.across(size)];
            ground.findTexture(origin, step);
            origin.multLocal(size);
            step.multLocal(size);
        }

        @Override
        public void apply(TerrainShaper.Tool tool, Vector3f point, float radius, float strength, float seconds) {
            Vector3f middle = ground.toGrid(point);
            Vector3f scale = ground.getScale();
            float x = origin.x + middle.x * step.x - 0.5f;
            float y = origin.y + middle.z * step.y - 0.5f;
            // Never less than a pixel, or else a small brush would do nothing.
            float wide = Math.max(1, Math.abs(radius / scale.x * step.x));
            float high = Math.max(1, Math.abs(radius / scale.z * step.y));
            int x0 = Math.max(0, (int) Math.ceil(x - wide));
            int x1 = Math.min(size - 1, (int) Math.floor(x + wide));
            int y0 = Math.max(0, (int) Math.ceil(y - high));
            int y1 = Math.min(size - 1, (int) Math.floor(y + high));
            if (x0 > x1 || y0 > y1) {
                return;
            }
            float share = 1 - (float) Math.exp(-10 * strength * seconds);
            for (int iy = y0; iy <= y1; iy++) {
                for (int ix = x0; ix <= x1; ix++) {
                    float weight = share * TerrainShaper.weight((ix - x) / wide, (iy - y) / high);
                    if (weight > 0 && paint((iy * size + ix) * 4, weight, tool == TerrainShaper.Tool.ERASE)) {
                        touched[iy / Tiles.TILE * Tiles.across(size) + ix / Tiles.TILE] = true;
                        empty = false;
                    }
                }
            }
            image.setUpdateNeeded();
        }

        /**
         * Changes one point. What lies above the layer has to go too, or else nobody
         * would see it.
         *
         * @return whether the picture is another one now
         */
        private boolean paint(int pixel, float share, boolean erase) {
            if (erase) {
                // There is nothing below the first one.
                return layer > 0 && set(pixel + layer, now[pixel + layer] * (1 - share));
            }
            boolean changed = set(pixel + layer, now[pixel + layer] + (1 - now[pixel + layer]) * share);
            for (int i = layer + 1; i < MOST; i++) {
                changed |= set(pixel + i, now[pixel + i] * (1 - share));
            }
            return changed;
        }

        private boolean set(int index, float value) {
            now[index] = value;
            byte next = toByte(value);
            if (image.getData(0).get(index) == next) {
                return false;
            }
            image.getData(0).put(index, next);
            return true;
        }

        @Override
        public boolean isEmpty() {
            return empty;
        }

        @Override
        public TerrainGround getGround() {
            return ground;
        }

        @Override
        public Runnable getUndo() {
            return new Tiles(image, before, touched)::apply;
        }

        @Override
        public Runnable getRedo() {
            byte[] after = new byte[before.length];
            for (int i = 0; i < after.length; i++) {
                after[i] = toByte(now[i]);
            }
            return new Tiles(image, after, touched)::apply;
        }
    }

    /** Replaces the material of a terrain, in one step that can be undone. */
    static void use(TerrainGround ground, Material material, SceneDocument document) {
        TerrainQuad terrain = ground.getTerrain();
        List<TerrainPatch> patches = ground.getPatches();
        List<Material> before = new ArrayList<>();
        patches.forEach(patch -> before.add(patch.getMaterial()));
        document.getHistory().run("give " + terrain.getName() + " layers",
                () -> {
                    patches.forEach(patch -> patch.setMaterial(material));
                    Plants.refresh(ground, document);
                }, () -> {
                    for (int i = 0; i < before.size(); i++) {
                        patches.get(i).setMaterial(before.get(i));
                    }
                    Plants.refresh(ground, document);
                });
    }
}
