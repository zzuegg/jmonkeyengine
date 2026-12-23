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

    /** How many beats before it sinks a floor changes its color. */
    private static final float WARNING_BEATS = 2.5f;

    private final Tile tile;
    private final Spatial model;
    /** Changes its glow, or null. */
    private final Material material;
    /** The part of a drum that moves, or null. */
    private final Spatial skin;

    TileView(AssetManager assets, Models models, Track track, Tile tile) {
        this.tile = tile;
        Spatial moving = null;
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
                float middle = tile.start + tile.length / 2f;
                track.point(middle, tile.side, model.getLocalTranslation());
                Vector3f normal = track.normal(middle, tile.side, new Vector3f());
                Vector3f direction = track.direction(middle, new Vector3f());
                direction.y = (track.roadHeight(middle + 1f, tile.side) - track.roadHeight(middle - 1f, tile.side)) / 2f;
                model.setLocalRotation(new Quaternion().lookAt(direction, normal));
                model.setLocalScale(tile.width / 9f, 1f, tile.length / 8f);
                break;
            default:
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

    void update(float beat) {
        switch (tile.kind) {
            case FLOOR:
                updateFloor(beat);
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
            default:
                break;
        }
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
