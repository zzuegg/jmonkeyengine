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
import com.jme3.light.Light;
import com.jme3.light.LightList;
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
import com.jme3.renderer.ViewPort;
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
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Lets each room reflect itself. For {@link RenderSlots#LOCAL_REFLECTIONS}, together with
 * {@link DeferredLighting} or {@link ForwardPlusLighting}:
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
 * Objects that are drawn with their own materials, such as transparent ones, need the material
 * PBRLighting or one with the same parameters, and the lighting techniques above. The others
 * use the closest probes as before, and so do objects below nodes with light probes of their
 * own.
 */
public class LocalReflections extends RenderTechnique {

    /** The number of roughnesses, as in LocalReflections.glsllib. */
    private static final int LEVELS = 8;
    private static final int MAX_COLUMNS = 4;
    /** How long a new probe takes to appear, in seconds. */
    private static final float FADE_TIME = 0.3f;

    /** For how many frames a probe keeps its place without being used. */
    private static final int KEEP_FRAMES = 300;

    /** A place in the texture. */
    private static final class Tile {
        final int index;
        LightProbe probe;
        /** What was copied, to notice when a probe was made again, or null for nothing. */
        Image source;
        int sourceId;
        Vector3f[] coefficients;
        float strength;
        /** The frames of the last use, the last copy, and the last change of the strength. */
        long lastUse;
        long lastCopy;
        long lastFade;
        final float[] record = new float[ReflectionProbes.RECORD_LENGTH];

        Tile(int index) {
            this.index = index;
        }

        boolean isCurrent() {
            Image image = probe.getPrefilteredEnvMap().getImage();
            // The same image gets a new id if the graphics card has lost it.
            return source == image && sourceId == image.getId() && coefficients == probe.getShCoeffs();
        }

        void clear() {
            probe = null;
            source = null;
            coefficients = null;
        }
    }

    /** A probe that this frame can use. */
    private static final class Candidate {
        LightProbe probe;
        double volume;
        float distance;
        int layer;
        /** Null if it has no place in the texture. */
        Tile tile;
    }

    /** What belongs to one view port. All of them share the texture. */
    private static final class View {
        final List<LightProbe> probes = new ArrayList<>();
        final List<float[]> records = new ArrayList<>();
        long lastFrame = -1;
    }

    private static final Comparator<Candidate> BY_DISTANCE = (a, b) -> Float.compare(a.distance, b.distance);
    private static final Comparator<Candidate> BY_VOLUME = (a, b) -> Double.compare(a.volume, b.volume);
    private static final Comparator<Candidate> BY_LAYER = (a, b) -> a.layer != b.layer
            ? Integer.compare(a.layer, b.layer) : Double.compare(a.volume, b.volume);
    /** Those that are waiting for the longest time first. */
    private static final Comparator<Candidate> BY_COPY = (a, b) -> Long.compare(a.tile.lastCopy, b.tile.lastCopy);

    private float blendDistance = 0.3f;
    /** 0 to choose it by the quality. */
    private int resolution;
    /** That of the tiles in the map. */
    private int mapResolution;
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
    private final Map<ViewPort, View> views = new WeakHashMap<>();
    /** Used again in each frame. */
    private final List<Candidate> pool = new ArrayList<>();
    private final List<Candidate> wanted = new ArrayList<>();
    private final List<Candidate> outdated = new ArrayList<>();
    private final Vector3f tempOffset = new Vector3f();
    private final Quaternion tempRotation = new Quaternion();
    private int maxTextureSize;
    /** Counts frames, in each of which every view port is drawn once at most. */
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

    @Override
    protected void qualityChanged() {
        if (map != null && getResolution() != mapResolution) {
            releaseMap();
        }
    }

    public int getResolution() {
        return resolution > 0 ? resolution : byQuality(256, 512, 512, 512);
    }

    /**
     * Sets how sharp the reflections of smooth surfaces are. A probe needs 12 bytes for each
     * pixel of its tile, which are 3 MB with the default, as much as a cube map with 256 pixels.
     * The texture has room for at least 8 probes.
     *
     * @param resolution the width and height of a tile: 64, 128, 256 or 512 (default 512, 256 with low quality)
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
     * close to the camera are chosen. Each view port has this many.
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
        return ClusteredLights.isSupported(renderer)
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
        if (objects != null) {
            objects.setProbesPerPixel(true);
        }
        if (map == null) {
            createMap(8);
        }
        FrameTexture handle = builder.importTexture("Local reflections", map);
        View view = views.computeIfAbsent(builder.getViewPort(), key -> new View());
        ReflectionProbes result = new ReflectionProbes(handle, view.probes, view.records);
        // The texture is drawn to with a frame buffer of its own, because it can grow.
        builder.addPass("Local reflections").keep().execute(context -> {
            result.setBlendDistance(blendDistance);
            if (!result.isUsed()) {
                return;
            }
            // Those of the objects in the G-buffer go first. Without any, all other objects need them too.
            List<LightProbe> all = objects == null || objects.size() == 0
                    ? findProbes(context.getViewPort()) : objects.getLightProbes();
            result.setAvailable(all);
            update(context, view, all);
        });
        builder.publish(FrameKeys.LOCAL_REFLECTIONS, result);
    }

    /** Finds the probes that light a whole scene. */
    private static List<LightProbe> findProbes(ViewPort viewPort) {
        List<LightProbe> result = new ArrayList<>();
        for (Spatial scene : viewPort.getScenes()) {
            LightList lights = scene.getWorldLightList();
            for (int i = 0; i < lights.size(); i++) {
                Light light = lights.get(i);
                if (light instanceof LightProbe && light.isEnabled() && ((LightProbe) light).isReady()) {
                    result.add((LightProbe) light);
                }
            }
        }
        return result;
    }

    private int getCellWidth() {
        return getResolution() * 3 / 2;
    }

    private void createMap(int capacity) {
        mapResolution = getResolution();
        columns = Math.min(MAX_COLUMNS, maxTextureSize / getCellWidth());
        int maxRows = maxTextureSize / getResolution();
        tileLimit = columns * maxRows;
        int rows = Math.min(maxRows, (capacity + columns - 1) / columns);
        Image image = new Image(Format.RGBA16F, columns * getCellWidth(), rows * getResolution(), null,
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
        forgetCopies();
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

    private void update(PassContext context, View view, List<LightProbe> all) {
        if (view.lastFrame == frame) {
            frame++;
        }
        // Nothing needs to fade in if there was no picture before.
        boolean first = view.lastFrame < 0 || view.lastFrame < frame - KEEP_FRAMES;
        view.lastFrame = frame;
        if (map.getImage().getId() == NativeObject.INVALID_ID) {
            // The graphics card has lost the texture, or it is new.
            forgetCopies();
        }
        dropUnusedTiles();
        first |= tileOfProbe.isEmpty();
        Candidate largest = chooseProbes(context.getCamera().getLocation(), all);
        // Those that are in use must not lose their place.
        for (int i = 0; i < wanted.size(); i++) {
            Candidate candidate = wanted.get(i);
            candidate.tile = tileOfProbe.get(candidate.probe);
            if (candidate.tile != null) {
                candidate.tile.lastUse = frame;
            }
        }
        copyTiles(context, largest, first);

        view.probes.clear();
        view.records.clear();
        findLayers(largest);
        wanted.sort(BY_LAYER);
        for (int i = 0; i < wanted.size(); i++) {
            Candidate candidate = wanted.get(i);
            Tile tile = candidate.tile;
            if (tile == null) {
                continue;
            }
            if (candidate == largest) {
                // There is nothing below it to fade from.
                tile.strength = 1f;
            } else if (tile.lastFade != frame) {
                tile.lastFade = frame;
                tile.strength = Math.min(1f, tile.strength + context.getTpf() / FADE_TIME);
            }
            updateRecord(tile, candidate.layer);
            view.records.add(tile.record);
            view.probes.add(tile.probe);
        }
        for (int i = 0; i < pool.size(); i++) {
            // Probes can hold on to a whole scene.
            pool.get(i).probe = null;
            pool.get(i).tile = null;
        }
        wanted.clear();
        outdated.clear();
    }

    /** Copies probes that are new or were made again, but not too many at once. */
    private void copyTiles(PassContext context, Candidate largest, boolean first) {
        int copies = 0;
        // Without a picture of the largest one there would be nothing in many places.
        if (largest != null && largest.tile == null && claimTile(largest)) {
            copies++;
            copy(context, largest.tile);
        }
        for (int i = 0; i < wanted.size(); i++) {
            Candidate candidate = wanted.get(i);
            if (candidate.tile == null && (first || copies < copiesPerFrame) && claimTile(candidate)) {
                candidate.tile.strength = first ? 1f : 0f;
                copies++;
                copy(context, candidate.tile);
            }
        }
        // What was visible before the texture was replaced must not disappear. This includes
        // tiles that were lost while others were claimed.
        for (int i = 0; i < wanted.size(); i++) {
            Tile tile = wanted.get(i).tile;
            if (tile != null && tile.source == null) {
                copies++;
                copy(context, tile);
            } else if (tile != null && !tile.isCurrent()) {
                outdated.add(wanted.get(i));
            }
        }
        outdated.sort(BY_COPY);
        for (int i = 0; i < outdated.size() && copies < copiesPerFrame; i++, copies++) {
            copy(context, outdated.get(i).tile);
        }
    }

    /** Finds the probes for this frame, the closest ones first, and returns the largest one. */
    private Candidate chooseProbes(Vector3f camera, List<LightProbe> all) {
        Candidate largest = null;
        for (int i = 0; i < all.size(); i++) {
            LightProbe probe = all.get(i);
            if (probe.getPrefilteredEnvMap() == null || probe.getShCoeffs() == null) {
                continue;
            }
            if (wanted.size() == pool.size()) {
                pool.add(new Candidate());
            }
            Candidate candidate = pool.get(wanted.size());
            candidate.probe = probe;
            candidate.volume = getVolume(probe);
            candidate.distance = probe.getPosition().distance(camera) - getReach(probe);
            wanted.add(candidate);
            if (largest == null || candidate.volume > largest.volume) {
                largest = candidate;
            }
        }
        if (largest != null) {
            largest.distance = Float.NEGATIVE_INFINITY;
        }
        wanted.sort(BY_DISTANCE);
        while (wanted.size() > Math.min(maxProbes, tileLimit)) {
            wanted.remove(wanted.size() - 1);
        }
        return largest;
    }

    /**
     * A probe that contains others comes in a later layer, and gets what light those leave.
     * Neighbors are in the same layer and share the light.
     */
    private void findLayers(Candidate largest) {
        wanted.sort(BY_VOLUME);
        int highest = 0;
        for (int i = 0; i < wanted.size(); i++) {
            Candidate candidate = wanted.get(i);
            candidate.layer = 0;
            for (int j = 0; j < i; j++) {
                Candidate other = wanted.get(j);
                if (other.volume < candidate.volume && other.layer >= candidate.layer
                        && contains(candidate.probe, other.probe.getPosition())) {
                    candidate.layer = other.layer + 1;
                }
            }
            highest = Math.max(highest, candidate.layer);
        }
        if (largest != null) {
            largest.layer = highest;
        }
    }

    private boolean contains(LightProbe probe, Vector3f point) {
        Vector3f offset = point.subtract(probe.getPosition(), tempOffset);
        if (probe.getArea() instanceof OrientedBoxProbeArea) {
            OrientedBoxProbeArea box = (OrientedBoxProbeArea) probe.getArea();
            tempRotation.set(box.getRotation()).inverseLocal().multLocal(offset);
            Vector3f extent = box.getExtent();
            return Math.abs(offset.x) <= extent.x && Math.abs(offset.y) <= extent.y
                    && Math.abs(offset.z) <= extent.z;
        }
        return offset.length() <= probe.getArea().getRadius();
    }

    /** Gives a probe a place, unless all of them are in use and there is no room for more. */
    private boolean claimTile(Candidate candidate) {
        Tile tile = findFreeTile();
        if (tile == null) {
            // Other view ports can use other probes, so there can be more than maxProbes.
            int capacity = Math.min(tiles.size() * 2, tileLimit);
            if (capacity <= tiles.size()) {
                return false;
            }
            createMap(capacity);
            tile = findFreeTile();
            if (tile == null) {
                return false;
            }
        }
        if (tile.probe != null) {
            tileOfProbe.remove(tile.probe);
        }
        tile.clear();
        tile.probe = candidate.probe;
        tile.lastUse = frame;
        tile.lastFade = frame;
        tileOfProbe.put(candidate.probe, tile);
        candidate.tile = tile;
        return true;
    }

    /** Returns the tile that was not used for the longest time, or null if all are in use. */
    private Tile findFreeTile() {
        Tile oldest = null;
        for (int i = 0; i < tiles.size(); i++) {
            Tile tile = tiles.get(i);
            if (tile.probe == null) {
                return tile;
            }
            // Another view port may have used it in the frame before, and draw later.
            if (tile.lastUse < frame - 1 && (oldest == null || tile.lastUse < oldest.lastUse)) {
                oldest = tile;
            }
        }
        return oldest;
    }

    private void dropUnusedTiles() {
        for (int i = 0; i < tiles.size(); i++) {
            Tile tile = tiles.get(i);
            // Without a copy, one that comes back later is like a new one.
            if (tile.probe != null && tile.lastUse < frame - (tile.source == null ? 1 : KEEP_FRAMES)) {
                tileOfProbe.remove(tile.probe);
                tile.clear();
            }
        }
    }

    private void forgetCopies() {
        for (int i = 0; i < tiles.size(); i++) {
            tiles.get(i).source = null;
        }
    }

    private void copy(PassContext context, Tile tile) {
        TextureCubeMap source = tile.probe.getPrefilteredEnvMap();
        float width = map.getImage().getWidth();
        float height = map.getImage().getHeight();
        int left = tile.index % columns * getCellWidth();
        int bottom = tile.index / columns * getResolution();
        int lastLevel = Math.max(0, tile.probe.getNbMipMaps() - 1);
        for (int level = 0; level < LEVELS; level++) {
            // As in LocalReflections.glsllib.
            int size = getResolution() >> Math.min(level, 3);
            int x = level == 0 ? 0 : level < 3 ? getResolution() : getResolution() * 5 / 4 - level / 7 * getResolution() / 4;
            int y = level < 2 ? 0 : getResolution() / 2;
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
        material.clearParam("CubeMap");
        tile.lastCopy = frame;
        // Only now, because the first use gives the image its id.
        tile.source = source.getImage();
        tile.sourceId = tile.source.getId();
        tile.coefficients = tile.probe.getShCoeffs();
    }

    private void updateRecord(Tile tile, int layer) {
        LightProbe probe = tile.probe;
        float[] record = tile.record;
        set(record, 0, probe.getPosition(), tile.strength);
        if (probe.getArea() instanceof OrientedBoxProbeArea) {
            OrientedBoxProbeArea box = (OrientedBoxProbeArea) probe.getArea();
            set(record, 1, box.getExtent(), 1f);
            Quaternion toLocal = tempRotation.set(box.getRotation()).inverseLocal();
            record[8] = toLocal.getX();
            record[9] = toLocal.getY();
            record[10] = toLocal.getZ();
            record[11] = toLocal.getW();
        } else {
            // Larger ones are used by EnvironmentProbeControl, and would overflow.
            float radius = Math.min(probe.getArea().getRadius(), 1e9f);
            set(record, 1, tempOffset.set(radius, radius, radius), 0f);
            Arrays.fill(record, 8, 11, 0f);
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
        record[19] = tile.index / columns * getResolution() / height;
        record[23] = getResolution() / width;
        record[27] = getResolution() / height;
        record[31] = getResolution();
        record[35] = layer;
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
        views.clear();
        pool.clear();
        material = null;
        mesh = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(blendDistance, "blendDistance", 0.3f);
        oc.write(resolution, "resolution", 0);
        oc.write(maxProbes, "maxProbes", 32);
        oc.write(copiesPerFrame, "copiesPerFrame", 2);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        blendDistance = ic.readFloat("blendDistance", 0.3f);
        resolution = ic.readInt("resolution", 0);
        maxProbes = ic.readInt("maxProbes", 32);
        copiesPerFrame = ic.readInt("copiesPerFrame", 2);
    }
}
