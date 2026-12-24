package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import monkeykart.track.Tile;
import monkeykart.track.Track;

/** Shows a tile, and what it is about to do. */
final class TileView {

    /** How deep a floor sinks, in metres. */
    private static final float DEPTH = 7f;
    private static final float THICKNESS = 0.9f;
    private static final ColorRGBA SAFE = new ColorRGBA(0.08f, 0.85f, 0.75f, 1f);
    private static final ColorRGBA WARNING = new ColorRGBA(1f, 0.30f, 0.03f, 1f);

    private static final ColorRGBA MILKY = new ColorRGBA(1f, 0.93f, 0.86f, 1f);
    private static final ColorRGBA EVENING = new ColorRGBA(1f, 0.33f, 0.12f, 1f);

    /** How many beats before it sinks a floor changes its color. */
    private static final float WARNING_BEATS = 2.5f;

    private final Tile tile;
    private final Spatial model;
    /** Changes its glow, or null. */
    private final Material material;
    /** The part of a drum that moves, or null. */
    private final Spatial skin;
    /** Whether it is a floor that wind brings and takes away. */
    private final boolean isCloud;
    /** Where such a floor lies. */
    private Vector3f foot;
    /** What a geyser throws up, or null. */
    private SteamColumn steam;
    /** Seconds since a trampoline threw somebody. */
    private float pushed = 10f;
    private float lastBeat;

    TileView(AssetManager assets, Models models, Track track, Tile tile) {
        this.tile = tile;
        Spatial moving = null;
        isCloud = track.definition().wind != null && tile.kind == Tile.Kind.FLOOR;
        switch (tile.kind) {
            case BOOST:
                material = Blending.load(assets, "Materials/BoostPad.j3m");
                model = pad(track, material, tile.start, tile.side, tile.width, tile.length);
                break;
            case DRUM:
                model = models.load("Models/Scenery/FloorDrum.glb");
                model.setShadowMode(ShadowMode.CastAndReceive);
                material = Models.own(model, "DrumSkin");
                TrackView.fogAll(model, track.definition().theme);
                moving = ((Node) model).getChild("Skin");
                lay(model, track, tile);
                model.setLocalScale(tile.width / 9f, 1f, tile.length / 8f);
                break;
            case TRAMPOLINE:
                model = models.load("Models/Scenery/Trampoline.glb");
                model.setShadowMode(ShadowMode.CastAndReceive);
                material = null;
                TrackView.fogAll(model, track.definition().theme);
                moving = ((Node) model).getChild("Skin");
                lay(model, track, tile);
                model.setLocalScale(tile.width / 2f, 1.6f, tile.length / 2f);
                break;
            case GEYSER:
                Node vent = (Node) models.load("Models/Scenery/Vent.glb");
                material = Models.own(vent, "Magma");
                TrackView.fogAll(vent, track.definition().theme);
                vent.setShadowMode(ShadowMode.Receive);
                lay(vent, track, tile);
                vent.setLocalScale(tile.width / 2f, 1f, tile.length / 2f);
                // As high as it throws karts.
                float height = 0.036f * tile.lift * tile.lift;
                steam = new SteamColumn(assets, tile.width * 0.28f, tile.width * 0.62f, height,
                        new ColorRGBA(0.92f, 0.80f, 0.74f, 1f), new ColorRGBA(1.25f, 0.42f, 0.07f, 1f), 0.42f, 1.9f);
                steam.node().setLocalTranslation(vent.getLocalTranslation());
                Node both = new Node("Geyser");
                both.attachChild(vent);
                both.attachChild(steam.node());
                model = both;
                break;
            default:
                if (isCloud) {
                    model = models.load("Models/Scenery/CloudFloor.glb");
                    material = Models.own(model, "CloudPuff");
                    TrackView.fogAll(model, track.definition().theme);
                    model.setShadowMode(ShadowMode.CastAndReceive);
                    lay(model, track, tile);
                    foot = model.getLocalTranslation().clone();
                    break;
                }
                material = assets.loadMaterial("Materials/FloorStone.j3m");
                TrackView.fog(material, track.definition().theme);
                Geometry floor = new Geometry("Floor", slab(track, tile).build(true));
                floor.setMaterial(material);
                floor.setShadowMode(ShadowMode.CastAndReceive);
                model = floor;
                break;
        }
        skin = moving;
    }

    /** Puts a model on the road, in the middle of the tile. */
    private static void lay(Spatial model, Track track, Tile tile) {
        float middle = tile.start + tile.length / 2f;
        track.point(middle, tile.side, model.getLocalTranslation());
        Vector3f normal = track.normal(middle, tile.side, new Vector3f());
        Vector3f direction = track.direction(middle, new Vector3f());
        direction.y = (track.roadHeight(middle + 1f, tile.side) - track.roadHeight(middle - 1f, tile.side)) / 2f;
        model.setLocalRotation(new Quaternion().lookAt(direction, normal));
    }

    Spatial node() {
        return model;
    }

    /** Arrows that lie on the road. */
    static Geometry pad(Track track, Material material, float start, float centre, float width, float length) {
        MeshData data = new MeshData();
        Vector3f position = new Vector3f();
        Vector3f normal = new Vector3f();
        int steps = Math.max(2, Math.round(length));
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            float d = start + t * length;
            track.normal(d, centre, normal);
            for (int k = 0; k < 2; k++) {
                float side = centre + (k - 0.5f) * width;
                track.point(d, side, position);
                position.y = track.roadHeight(d, side) + 0.025f;
                data.vertex(position, normal, k, t * length / 7f);
            }
            if (i > 0) {
                int row = 2 * i;
                data.quad(row - 2, row - 1, row + 1, row);
            }
        }
        Geometry geometry = new Geometry("BoostPad", data.build(false));
        geometry.setMaterial(material);
        geometry.setShadowMode(ShadowMode.Off);
        geometry.setQueueBucket(Bucket.Transparent);
        return geometry;
    }

    /** A thick stone that follows the road, with one sign, or several on a long one. */
    private static MeshData slab(Track track, Tile tile) {
        MeshData data = new MeshData();
        float joint = 0.12f;
        float half = tile.width / 2f - joint;
        float length = tile.length - 2f * joint;
        int steps = Math.max(2, Math.round(tile.length / 1.5f));
        float repeat = Math.max(1f, Math.round(tile.length / tile.width / 1.6f));
        Vector3f position = new Vector3f();
        Vector3f up = new Vector3f();
        int[] last = null;
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            float d = tile.start + joint + t * length;
            float v = t * repeat;
            track.normal(d, tile.side, up);
            Vector3f along = track.direction(d, new Vector3f());
            Vector3f right = new Vector3f(-along.z, 0f, along.x);
            int[] row = new int[6];
            for (int k = 0; k < 2; k++) {
                float side = tile.side + (k == 0 ? -half : half);
                track.point(d, side, position);
                position.y = track.roadHeight(d, side);
                row[k] = data.vertex(position, up, k, v);
                Vector3f out = k == 0 ? right.negate() : right;
                row[2 + 2 * k] = data.vertex(position, out, v, 0.05f);
                position.y -= THICKNESS;
                row[3 + 2 * k] = data.vertex(position, out, v, 0f);
            }
            if (last != null) {
                data.quad(last[0], last[1], row[1], row[0]);
                data.quad(last[2], row[2], row[3], last[3]);
                data.quad(last[4], last[5], row[5], row[4]);
            }
            if (i == 0 || i == steps) {
                Vector3f out = i == 0 ? along.negate() : along;
                int[] face = new int[4];
                for (int k = 0; k < 4; k++) {
                    float side = tile.side + (k == 0 || k == 3 ? -half : half);
                    track.point(d, side, position);
                    position.y = track.roadHeight(d, side) - (k < 2 ? 0f : THICKNESS);
                    face[k] = data.vertex(position, out, k == 0 || k == 3 ? 0f : 1f, k < 2 ? 0.05f : 0f);
                }
                if (i == 0) {
                    data.quad(face[0], face[3], face[2], face[1]);
                } else {
                    data.quad(face[0], face[1], face[2], face[3]);
                }
            }
            last = row;
        }
        return data;
    }

    /** Lets a trampoline swing if somebody was thrown from it. */
    void push(Vector3f place) {
        if (tile.kind == Tile.Kind.TRAMPOLINE && model.getLocalTranslation().distanceSquared(place) < tile.length * tile.length) {
            pushed = 0f;
        }
    }

    void update(float beat) {
        switch (tile.kind) {
            case FLOOR:
                if (isCloud) {
                    updateCloud(beat);
                } else {
                    updateFloor(beat);
                }
                break;
            case BOOST:
                float glow = tile.isOn(beat) ? 2.6f : 0.12f;
                material.setFloat("Glow", glow);
                break;
            case DRUM:
                float since = tile.sinceBeat(beat);
                float next = FastMath.ceil(beat);
                // Bright as long as a hit counts, growing before that.
                float light = tile.isOn(beat) ? 1f : tile.isOn(next) ? 0.2f * (1f - next + beat) : 0f;
                material.setFloat("EmissiveIntensity", 2f * light);
                skin.setLocalScale(1f, 1f + 1.6f * FastMath.exp(-3.5f * since) * FastMath.cos(since * 22f), 1f);
                break;
            case TRAMPOLINE:
                // It swings with the music, and much more after it has thrown somebody.
                pushed += (beat - lastBeat) * 0.4f;
                lastBeat = beat;
                float swing = FastMath.exp(-3f * (beat - FastMath.floor(beat))) * 0.5f;
                float thrown = 7f * FastMath.exp(-4f * pushed) * FastMath.cos(pushed * 24f);
                skin.setLocalScale(1f, 1f + swing + thrown, 1f);
                break;
            case GEYSER:
                updateGeyser(beat);
                break;
            default:
                break;
        }
    }

    private void updateGeyser(float beat) {
        float until = tile.untilChange(beat);
        if (tile.isOn(beat)) {
            boolean isEndless = until > 1000f;
            float up = isEndless ? 1f : Math.min(1f, 4f * tile.sinceStart(beat));
            float end = Math.min(1f, until * 2.5f);
            steam.set(0.35f + 0.65f * up, end);
            material.setFloat("EmissiveIntensity", 1.3f);
            return;
        }
        // Small clouds and a growing glow tell which one is next.
        float near = FastMath.clamp(1f - until / WARNING_BEATS, 0f, 1f);
        steam.set(0.05f + 0.12f * near, 0.25f + 0.6f * near);
        material.setFloat("EmissiveIntensity", 0.2f + 1.1f * near * near);
    }

    /** It grows out of the haze, glows red like clouds in the evening before it goes, and thins out. */
    private void updateCloud(float beat) {
        float until = tile.untilChange(beat);
        float size = 1f;
        float glow = 0.12f;
        ColorRGBA light = MILKY;
        if (tile.isOn(beat)) {
            if (until < 2f * WARNING_BEATS) {
                light = EVENING;
                glow = 0.24f + 0.20f * FastMath.abs(FastMath.cos(until * FastMath.PI));
            }
        } else {
            float gone = FastMath.clamp((tile.sinceBeat(beat) - 1f) / 0.8f, 0f, 1f);
            float back = FastMath.clamp(1f - until / 1.5f, 0f, 1f);
            size = Math.max(1f - gone, back * back * (3f - 2f * back));
        }
        material.setColor("Emissive", light);
        material.setFloat("EmissiveIntensity", glow);
        float wide = 0.35f + 0.65f * size;
        model.setLocalScale(tile.width * wide, 9f * Math.max(0.02f, size), tile.length * wide);
        model.setLocalTranslation(foot.x, foot.y - 1.6f * (1f - size), foot.z);
        model.setCullHint(size <= 0.02f ? CullHint.Always : CullHint.Inherit);
    }

    private void updateFloor(float beat) {
        float until = tile.untilChange(beat);
        float depth = 0f;
        float tremble = 0f;
        if (tile.isOn(beat)) {
            // Red long enough ahead to choose another way, and blinking on the last beat before it falls.
            boolean leaving = until < 1f;
            boolean warned = until < WARNING_BEATS;
            float pulse = leaving ? 0.35f + 0.65f * FastMath.abs(FastMath.cos(until * FastMath.TWO_PI)) : 0.7f;
            tremble = leaving ? 0.035f * (1f - until) * FastMath.sin(beat * 90f) : 0f;
            material.setColor("Emissive", warned ? WARNING : SAFE);
            material.setFloat("EmissiveIntensity", warned ? 3f * pulse : 1.3f * pulse);
        } else {
            float gone = FastMath.clamp((tile.sinceBeat(beat) - 1f) / 0.7f, 0f, 1f);
            float back = FastMath.clamp(1f - until / 0.9f, 0f, 1f);
            depth = DEPTH * Math.min(gone * gone, (1f - back) * (1f - back));
            material.setColor("Emissive", SAFE);
            material.setFloat("EmissiveIntensity", back * 0.9f);
        }
        model.setLocalTranslation(0f, tremble - depth, 0f);
        model.setCullHint(depth >= DEPTH - 0.01f ? CullHint.Always : CullHint.Inherit);
    }
}
