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
package com.jme3.renderer.framegraph.technique;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.environment.FastLightProbeFactory;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.light.LightProbe;
import com.jme3.light.OrientedBoxProbeArea;
import com.jme3.material.Material;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Limits;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.GBufferObjects;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.ReflectionProbes;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.scene.Spatial;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.TextureCubeMap;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.NativeObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lets each room reflect itself. For {@link RenderSlots#LOCAL_REFLECTIONS}, together with
 * {@link DeferredLighting}:
 * <pre>
 * graph.setTechnique(RenderSlots.LOCAL_REFLECTIONS, new LocalReflections());
 * </pre>
 * It uses the {@link LightProbe}s of the scene. {@link #createRoomProbe} makes one
 * for a room. Others need an area with the size of the room, in the middle of which they were
 * made. One more probe with a large area is for everything outside.
 * <p>
 * Without this technique, an object is lit by the three closest probes at most, and all of
 * it by the same. With it there can be many probes, and each pixel uses those whose area it
 * is in. If one area lies in another one, the inner one counts. Neighbors that touch are
 * mixed where they meet. The probe with the largest area also lights what is in no area at
 * all.
 * <p>
 * An area should end at the inner sides of the walls. If the areas of two rooms touch in the
 * middle of a thin wall, a little light of the next room shows on the floor at its foot.
 * <p>
 * Objects that deferred lighting draws with their own materials, and transparent ones, use
 * the closest probes as before.
 */
public class LocalReflections extends RenderTechnique {

    /** The number of roughnesses, as in LocalReflections.glsllib. */
    private static final int LEVELS = 8;
    private static final int MAX_COLUMNS = 4;
    /** How long a new probe takes to appear, in seconds. */
    private static final float FADE_TIME = 0.3f;

    /** A place in the texture. */
    private static final class Tile {
        final int index;
        LightProbe probe;
        /** What was copied, to notice when a probe was made again. */
        Image source;
        int sourceId;
        Vector3f[] coefficients;
        float strength;
        long lastUse;

        Tile(int index) {
            this.index = index;
        }

        boolean isCurrent() {
            Image image = probe.getPrefilteredEnvMap().getImage();
            // The same image gets a new id if the graphics card has lost it.
            return source == image && sourceId == image.getId() && coefficients == probe.getShCoeffs();
        }
    }

    private float blendDistance = 0.3f;
    private int resolution = 512;
    private int maxProbes = 32;
    private int copiesPerFrame = 2;

    /** Only for the size of the texture. */
    private final Camera camera = new Camera(1, 1);
    private Material material;
    private TileMesh mesh;
    private Texture2D map;
    private int columns;
    /** The number of tiles that fit into the largest texture of the hardware. */
    private int tileLimit;
    private FrameBuffer frameBuffer;
    private final List<Tile> tiles = new ArrayList<>();
    private final Map<LightProbe, Tile> tileOfProbe = new IdentityHashMap<>();
    private final Map<LightProbe, Float> distances = new IdentityHashMap<>();
    private final Map<LightProbe, Integer> layers = new IdentityHashMap<>();
    private final List<LightProbe> wanted = new ArrayList<>();
    private final List<LightProbe> probes = new ArrayList<>();
    private final List<float[]> records = new ArrayList<>();
    private int maxTextureSize;
    private long frame;

    /**
     * Takes the picture that a room reflects, which means to draw the scene from its middle.
     * Add the result to the lights of the scene. Call this on the render thread, when the
     * scene is complete, and again if the room has changed a lot.
     *
     * @param renderManager the render manager (not null)
     * @param assetManager the asset manager (not null)
     * @param room the space between the walls, floor and ceiling (not null, unaffected)
     * @param scene what the room can see, usually the root node (not null)
     * @return a new light probe with the area of the room
     */
    public static LightProbe createRoomProbe(RenderManager renderManager, AssetManager assetManager,
            BoundingBox room, Spatial scene) {
        Vector3f extent = room.getExtent(null);
        float near = Math.max(0.01f, 0.02f * Math.min(extent.x, Math.min(extent.y, extent.z)));
        LightProbe probe = FastLightProbeFactory.makeProbe(renderManager, assetManager, 256, room.getCenter().clone(),
                near, near * 20000f, scene);
        probe.setAreaType(LightProbe.AreaType.OrientedBox);
        ((OrientedBoxProbeArea) probe.getArea()).setExtent(extent);
        return probe;
    }

    public float getBlendDistance() {
        return blendDistance;
    }

    /**
     * Sets how far reflections reach out of the area of a light probe while they fade, for
     * example in a door. More than the thickness of the walls lets reflections of a room
     * show in the next one, on the floor close to the wall.
     *
     * @param distance in world units (&ge;0, default 0.3)
     */
    public void setBlendDistance(float distance) {
        if (!(distance >= 0f && distance < Float.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("distance must not be negative: " + distance);
        }
        blendDistance = distance;
    }

    public int getResolution() {
        return resolution;
    }

    /**
     * Sets how sharp the reflections of smooth surfaces are. A probe needs 12 bytes for each
     * pixel of its tile, which are 3 MB with the default, as much as a cube map with 256 pixels.
     * The texture has room for at least 8 probes.
     *
     * @param resolution the width and height of a tile: 64, 128, 256 or 512 (default 512)
     */
    public void setResolution(int resolution) {
        if (resolution < 64 || resolution > 512 || Integer.bitCount(resolution) != 1) {
            throw new IllegalArgumentException("resolution must be 64, 128, 256 or 512: " + resolution);
        }
        this.resolution = resolution;
        releaseMap();
    }

    public int getMaxProbes() {
        return maxProbes;
    }

    /**
     * Sets how many light probes are used at the same time. If there are more, those that are
     * close to the camera are chosen.
     *
     * @param maxProbes the number of probes (2 to 64, default 32)
     */
    public void setMaxProbes(int maxProbes) {
        if (maxProbes < 2 || maxProbes > 64) {
            throw new IllegalArgumentException("maxProbes must be between 2 and 64: " + maxProbes);
        }
        this.maxProbes = maxProbes;
        releaseMap();
    }

    public int getCopiesPerFrame() {
        return copiesPerFrame;
    }

    /**
     * Sets how many light probes that are new or were made again are taken over in a frame.
     *
     * @param copies the number of probes (&ge;1, default 2)
     */
    public void setCopiesPerFrame(int copies) {
        if (copies < 1) {
            throw new IllegalArgumentException("copies must be positive: " + copies);
        }
        copiesPerFrame = copies;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return GBufferGeometry.isGBufferSupported(renderer)
                && renderer.getCaps().contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        Integer size = renderManager.getRenderer().getLimits().get(Limits.TextureSize);
        maxTextureSize = size == null ? 2048 : size;
        material = new Material(assetManager, "Common/MatDefs/FrameGraph/ReflectionTile.j3md");
        mesh = new TileMesh();
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        GBufferObjects objects = builder.find(FrameKeys.GBUFFER_OBJECTS);
        if (objects == null) {
            return;
        }
        objects.setProbesPerPixel(true);
        if (map == null) {
            createMap(8);
        }
        FrameTexture handle = builder.importTexture("Local reflections", map);
        ReflectionProbes result = new ReflectionProbes(handle, probes, records);
        // The texture is drawn to with a frame buffer of its own, because it can grow.
        builder.addPass("Local reflections").keep().execute(context -> {
            result.setBlendDistance(blendDistance);
            update(context, objects.getLightProbes());
        });
        builder.publish(FrameKeys.LOCAL_REFLECTIONS, result);
    }

    private int getCellWidth() {
        return resolution * 3 / 2;
    }

    private void createMap(int capacity) {
        columns = Math.min(MAX_COLUMNS, maxTextureSize / getCellWidth());
        int maxRows = maxTextureSize / resolution;
        tileLimit = columns * maxRows;
        int rows = Math.min(maxRows, (capacity + columns - 1) / columns);
        Image image = new Image(Format.RGBA16F, columns * getCellWidth(), rows * resolution, null,
                ColorSpace.Linear);
        if (map == null) {
            map = new Texture2D(image);
            map.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
            map.setMagFilter(Texture.MagFilter.Bilinear);
            map.setWrap(Texture.WrapMode.EdgeClamp);
        } else {
            // The graph keeps the texture.
            map.getImage().dispose();
            map.setImage(image);
            frameBuffer.dispose();
        }
        frameBuffer = new FrameBuffer(image.getWidth(), image.getHeight(), 1);
        frameBuffer.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(map));
        while (tiles.size() < rows * columns) {
            tiles.add(new Tile(tiles.size()));
        }
        for (Tile tile : tiles) {
            tile.source = null;
        }
    }

    private void releaseMap() {
        if (map != null) {
            map.getImage().dispose();
            frameBuffer.dispose();
            map = null;
            frameBuffer = null;
            tiles.clear();
            tileOfProbe.clear();
            invalidate();
        }
    }

    private void update(PassContext context, List<LightProbe> all) {
        frame++;
        LightProbe largest = chooseProbes(context.getCamera().getLocation(), all);
        boolean first = tileOfProbe.isEmpty();
        // The graphics card can lose the texture.
        boolean grown = !first && map.getImage().getId() == NativeObject.INVALID_ID;
        if (grown) {
            for (Tile tile : tiles) {
                tile.source = null;
            }
        }
        if (wanted.size() > tiles.size()) {
            int capacity = tiles.size();
            while (capacity < wanted.size()) {
                capacity *= 2;
            }
            createMap(Math.min(capacity, maxProbes));
            grown = true;
        }
        // Those that are in use must not lose their place.
        for (LightProbe probe : wanted) {
            Tile tile = tileOfProbe.get(probe);
            if (tile != null) {
                tile.lastUse = frame;
            }
        }
        int copies = 0;
        for (LightProbe probe : wanted) {
            Tile tile = tileOfProbe.get(probe);
            boolean isNew = tile == null;
            // What was visible before the texture was replaced must not disappear.
            boolean urgent = first || grown && !isNew || probe == largest && isNew;
            if ((isNew || !tile.isCurrent()) && (copies < copiesPerFrame || urgent)) {
                if (isNew) {
                    tile = claimTile(probe);
                    tile.strength = first || probe == largest ? 1f : 0f;
                }
                copy(context, tile);
                copies++;
            }
        }

        probes.clear();
        records.clear();
        findLayers(largest);
        wanted.sort(Comparator.<LightProbe>comparingInt(layers::get).thenComparingDouble(LocalReflections::getVolume));
        for (LightProbe probe : wanted) {
            Tile tile = tileOfProbe.get(probe);
            if (tile != null && probe != largest) {
                addRecord(tile);
                tile.strength = Math.min(1f, tile.strength + context.getTpf() / FADE_TIME);
            }
        }
        if (largest != null) {
            addRecord(tileOfProbe.get(largest));
        }
    }

    /** Finds the probes for this frame, the closest ones first, and returns the largest one. */
    private LightProbe chooseProbes(Vector3f camera, List<LightProbe> all) {
        wanted.clear();
        distances.clear();
        LightProbe largest = null;
        for (int i = 0; i < all.size(); i++) {
            LightProbe probe = all.get(i);
            if (probe.getPrefilteredEnvMap() == null || probe.getShCoeffs() == null) {
                continue;
            }
            wanted.add(probe);
            distances.put(probe, probe.getPosition().distance(camera) - getReach(probe));
            if (largest == null || getVolume(probe) > getVolume(largest)) {
                largest = probe;
            }
        }
        if (largest != null) {
            distances.put(largest, Float.NEGATIVE_INFINITY);
        }
        wanted.sort(Comparator.comparingDouble(distances::get));
        while (wanted.size() > Math.min(maxProbes, tileLimit)) {
            wanted.remove(wanted.size() - 1);
        }
        return largest;
    }

    /**
     * A probe that contains others comes in a later layer, and gets what light those leave.
     * Neighbors are in the same layer and share the light.
     */
    private void findLayers(LightProbe largest) {
        layers.clear();
        wanted.sort(Comparator.comparingDouble(LocalReflections::getVolume));
        int highest = 0;
        for (int i = 0; i < wanted.size(); i++) {
            LightProbe probe = wanted.get(i);
            int layer = 0;
            for (int j = 0; j < i; j++) {
                LightProbe other = wanted.get(j);
                if (getVolume(other) < getVolume(probe) && contains(probe, other.getPosition())) {
                    layer = Math.max(layer, layers.get(other) + 1);
                }
            }
            layers.put(probe, layer);
            highest = Math.max(highest, layer);
        }
        if (largest != null) {
            layers.put(largest, highest);
        }
    }

    private static boolean contains(LightProbe probe, Vector3f point) {
        Vector3f offset = point.subtract(probe.getPosition());
        if (probe.getArea() instanceof OrientedBoxProbeArea) {
            OrientedBoxProbeArea box = (OrientedBoxProbeArea) probe.getArea();
            box.getRotation().inverse().multLocal(offset);
            Vector3f extent = box.getExtent();
            return Math.abs(offset.x) <= extent.x && Math.abs(offset.y) <= extent.y
                    && Math.abs(offset.z) <= extent.z;
        }
        return offset.length() <= probe.getArea().getRadius();
    }

    private Tile claimTile(LightProbe probe) {
        Tile oldest = null;
        for (Tile tile : tiles) {
            if (oldest == null || tile.lastUse < oldest.lastUse) {
                oldest = tile;
            }
        }
        if (oldest.probe != null) {
            tileOfProbe.remove(oldest.probe);
        }
        oldest.probe = probe;
        oldest.lastUse = frame;
        tileOfProbe.put(probe, oldest);
        return oldest;
    }

    private void copy(PassContext context, Tile tile) {
        TextureCubeMap source = tile.probe.getPrefilteredEnvMap();
        float width = map.getImage().getWidth();
        float height = map.getImage().getHeight();
        int left = tile.index % columns * getCellWidth();
        int bottom = tile.index / columns * resolution;
        int lastLevel = Math.max(0, tile.probe.getNbMipMaps() - 1);
        for (int level = 0; level < LEVELS; level++) {
            // As in LocalReflections.glsllib.
            int size = resolution >> Math.min(level, 3);
            int x = level == 0 ? 0 : level < 3 ? resolution : resolution * 5 / 4 - level / 7 * resolution / 4;
            int y = level < 2 ? 0 : resolution / 2;
            if (level > 2) {
                x += (level - 3) % 2 * size;
                y += (level - 3) / 2 * size;
            }
            mesh.add((left + x) / width, (bottom + y) / height, size / width, size / height, size,
                    size, (float) level / (LEVELS - 1) * lastLevel, 0f, 0f);
        }
        material.setTexture("CubeMap", source);
        context.getRenderer().setFrameBuffer(frameBuffer);
        context.getRenderManager().setCamera(camera, false, map.getImage().getWidth(), map.getImage().getHeight());
        mesh.render(material, context.getRenderManager());
        // Only now, because the first use gives the image its id.
        tile.source = source.getImage();
        tile.sourceId = tile.source.getId();
        tile.coefficients = tile.probe.getShCoeffs();
    }

    private void addRecord(Tile tile) {
        LightProbe probe = tile.probe;
        float[] record = new float[ReflectionProbes.RECORD_LENGTH];
        set(record, 0, probe.getPosition(), tile.strength);
        if (probe.getArea() instanceof OrientedBoxProbeArea) {
            OrientedBoxProbeArea box = (OrientedBoxProbeArea) probe.getArea();
            set(record, 1, box.getExtent(), 1f);
            Quaternion toLocal = box.getRotation().inverse();
            record[8] = toLocal.getX();
            record[9] = toLocal.getY();
            record[10] = toLocal.getZ();
            record[11] = toLocal.getW();
        } else {
            // Larger ones are used by EnvironmentProbeControl, and would overflow.
            float radius = Math.min(probe.getArea().getRadius(), 1e9f);
            set(record, 1, new Vector3f(radius, radius, radius), 0f);
            record[11] = 1f;
        }
        Vector3f[] coefficients = tile.coefficients;
        for (int i = 0; i < 9; i++) {
            set(record, 3 + i, coefficients[i], 0f);
        }
        // Where the tile is, as a part of the texture.
        float width = map.getImage().getWidth();
        float height = map.getImage().getHeight();
        record[15] = tile.index % columns * getCellWidth() / width;
        record[19] = tile.index / columns * resolution / height;
        record[23] = resolution / width;
        record[27] = resolution / height;
        record[31] = resolution;
        record[35] = layers.get(probe);
        records.add(record);
        probes.add(probe);
    }

    private static void set(float[] record, int texel, Vector3f value, float w) {
        record[texel * 4] = value.x;
        record[texel * 4 + 1] = value.y;
        record[texel * 4 + 2] = value.z;
        record[texel * 4 + 3] = w;
    }

    private static double getVolume(LightProbe probe) {
        if (probe.getArea() instanceof OrientedBoxProbeArea) {
            Vector3f extent = ((OrientedBoxProbeArea) probe.getArea()).getExtent();
            return 8.0 * extent.x * extent.y * extent.z;
        }
        double radius = probe.getArea().getRadius();
        return 4.0 / 3.0 * Math.PI * radius * radius * radius;
    }

    /** Returns the radius of a sphere around the area. */
    static float getReach(LightProbe probe) {
        return probe.getArea() instanceof OrientedBoxProbeArea
                ? ((OrientedBoxProbeArea) probe.getArea()).getExtent().length()
                : Math.min(probe.getArea().getRadius(), 1e9f);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        releaseMap();
        probes.clear();
        records.clear();
        wanted.clear();
        distances.clear();
        layers.clear();
        material = null;
        mesh = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(blendDistance, "blendDistance", 0.3f);
        oc.write(resolution, "resolution", 512);
        oc.write(maxProbes, "maxProbes", 32);
        oc.write(copiesPerFrame, "copiesPerFrame", 2);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        blendDistance = ic.readFloat("blendDistance", 0.3f);
        resolution = ic.readInt("resolution", 512);
        maxProbes = ic.readInt("maxProbes", 32);
        copiesPerFrame = ic.readInt("copiesPerFrame", 2);
    }
}
