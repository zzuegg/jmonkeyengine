package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import monkeykart.track.Track;
import monkeykart.track.TrackPosition;

/** Builds roads that are plank bridges on tall trunks. */
final class Deck {

    private static final int ROWS_PER_PIECE = 60;
    private static final float THICKNESS = 0.55f;
    /** Metres that one copy of the plank pictures covers. */
    private static final float PICTURE = 5f;
    private static final float PILLAR_SPACING = 34f;

    private final Track track;
    private final Terrain terrain;
    private final Material planks;
    private final Material moss;
    private final Material wood;

    Deck(AssetManager assets, Track track, Terrain terrain) {
        this.track = track;
        this.terrain = terrain;
        planks = material(assets, "Planks");
        moss = material(assets, "MossPlanks");
        wood = material(assets, "BridgeWood");
    }

    private Material material(AssetManager assets, String name) {
        Material material = assets.loadMaterial("Materials/" + name + ".j3m");
        TrackView.fog(material, track.definition().theme);
        return material;
    }

    /** @return what the driving surface is made of */
    Material planks() {
        return planks;
    }

    void build(int number, Node parent) {
        Node node = new Node("Deck");
        float length = number == 0 ? track.length() : track.sideRoadLength(number - 1);
        int total = Math.round(length);
        float step = length / total;
        for (int start = 0; start < total; start += ROWS_PER_PIECE) {
            int end = Math.min(start + ROWS_PER_PIECE, total);
            add(node, strip(number, start, end, step, 0), planks);
            add(node, strip(number, start, end, step, -1), moss);
            add(node, strip(number, start, end, step, 1), moss);
            add(node, frame(number, start, end, step), wood);
        }
        parent.attachChild(node);
    }

    private static void add(Node node, MeshData data, Material material) {
        if (!data.isEmpty()) {
            Geometry geometry = new Geometry("Deck", data.build(true));
            geometry.setMaterial(material);
            geometry.setShadowMode(ShadowMode.CastAndReceive);
            node.attachChild(geometry);
        }
    }

    /** @return how far beyond the edge of the main road's driving surface a point of a side road is */
    private float beyondMainRoad(int number, float distance, Vector3f position, TrackPosition store) {
        if (number == 0) {
            return Float.MAX_VALUE;
        }
        track.locate(position, track.mainDistance(distance), 45f, store);
        return Math.abs(store.side) - track.halfWidth(store.distance);
    }

    private void point(float distance, float side, Vector3f store) {
        track.point(distance, side, store);
        store.y = track.roadHeight(distance, side);
    }

    /** @param part 0 for the driving surface, -1 and 1 for the overgrown strips beside it */
    private MeshData strip(int number, int start, int end, float step, int part) {
        MeshData data = new MeshData();
        int across = part == 0 ? 5 : 3;
        Vector3f position = new Vector3f();
        Vector3f normal = new Vector3f();
        TrackPosition place = new TrackPosition();
        boolean[] hidden = new boolean[across];
        for (int i = start; i <= end; i++) {
            float d = track.at(number, 0f) + i * step;
            float half = track.halfWidth(d);
            float edge = track.barrier(d) + 0.7f;
            boolean[] before = hidden;
            hidden = new boolean[across];
            for (int k = 0; k < across; k++) {
                float t = k / (across - 1f);
                float side = part == 0 ? (2f * t - 1f) * half : part * (part > 0 ? half + (edge - half) * t
                        : edge + (half - edge) * t);
                point(d, side, position);
                // Lies on the shoulder of the main road at both ends, and stops at its driving surface.
                float beyond = beyondMainRoad(number, d, position, place);
                hidden[k] = beyond < -0.4f;
                if (beyond < 9f) {
                    position.y += part == 0 ? 0.03f : 0.015f;
                }
                track.normal(d, FastMath.clamp(side, -half, half), normal);
                data.vertex(position, normal, side / PICTURE, d / PICTURE);
            }
            if (i > start) {
                int last = (i - start - 1) * across;
                for (int k = 0; k < across - 1; k++) {
                    if (!(hidden[k] && hidden[k + 1] && before[k] && before[k + 1])) {
                        data.quad(last + k, last + k + 1, last + across + k + 1, last + across + k);
                    }
                }
            }
        }
        return data;
    }

    /** The sides and the bottom of the planks, the logs below them and the trunks that carry everything. */
    private MeshData frame(int number, int start, int end, float step) {
        MeshData data = new MeshData();
        TrackPosition place = new TrackPosition();
        Vector3f position = new Vector3f();
        Vector3f direction = new Vector3f();
        Vector3f normal = new Vector3f();
        int[] last = null;
        for (int i = start; i <= end; i++) {
            float d = track.at(number, 0f) + i * step;
            float edge = track.barrier(d) + 0.7f;
            point(d, 0f, position);
            if (beyondMainRoad(number, d, position, place) < edge + 3f) {
                last = null;
                continue;
            }
            track.direction(d, direction);
            int[] row = new int[6];
            for (int s = -1; s <= 1; s += 2) {
                int k = s < 0 ? 0 : 2;
                normal.set(-direction.z * s, 0f, direction.x * s);
                point(d, s * edge, position);
                row[k] = data.vertex(position, normal, 0f, d * 0.4f);
                position.y -= THICKNESS;
                row[k + 1] = data.vertex(position, normal, 0.15f, d * 0.4f);
                row[4 + k / 2] = data.vertex(position, Vector3f.UNIT_Y.negate(), s * edge * 0.2f, d * 0.2f);
            }
            if (last != null) {
                data.quad(last[0], row[0], row[1], last[1]);
                data.quad(last[2], last[3], row[3], row[2]);
                data.quad(last[4], row[4], row[5], last[5]);
            }
            last = row;
        }
        Vector3f a = new Vector3f();
        Vector3f b = new Vector3f();
        for (int i = start; i < end; i += 4) {
            float d = track.at(number, 0f) + i * step;
            float next = track.at(number, 0f) + Math.min(i + 4, end) * step;
            float edge = track.barrier(d);
            point(d, 0f, position);
            if (beyondMainRoad(number, d, position, place) < edge + 5f) {
                continue;
            }
            for (int s = -1; s <= 1; s += 2) {
                point(d, s * edge * 0.62f, a);
                point(next, s * track.barrier(next) * 0.62f, b);
                a.y -= THICKNESS + 0.3f;
                b.y -= THICKNESS + 0.3f;
                data.tube(a, b, 0.42f, 10, 0.3f);
            }
        }
        float length = (end - start) * step;
        int pillars = Math.max(1, Math.round(length / PILLAR_SPACING));
        for (int i = 0; i < pillars; i++) {
            pillar(data, number, track.at(number, 0f) + start * step + (i + 0.5f) * length / pillars, place);
        }
        return data;
    }

    private void pillar(MeshData data, int number, float distance, TrackPosition place) {
        Vector3f top = new Vector3f();
        Vector3f foot = new Vector3f();
        float edge = track.barrier(distance);
        point(distance, 0f, top);
        if (beyondMainRoad(number, distance, top, place) < edge + 5f) {
            return;
        }
        Vector3f[] tops = new Vector3f[2];
        Vector3f[] feet = new Vector3f[2];
        for (int k = 0; k < 2; k++) {
            float s = k == 0 ? -1f : 1f;
            point(distance, s * edge * 0.62f, top);
            point(distance, s * edge * 0.95f, foot);
            if (track.otherRoadAt(foot, distance, 1.5f) >= 0) {
                return;
            }
            top.y -= THICKNESS + 0.5f;
            foot.y = Math.min(terrain.height(foot.x, foot.z) - 1f, top.y - 6f);
            tops[k] = top.clone();
            feet[k] = foot.clone();
        }
        data.tube(feet[0], tops[0], 0.75f, 12, 0.2f);
        data.tube(feet[1], tops[1], 0.75f, 12, 0.2f);
        Vector3f overhang = tops[1].subtract(tops[0]).multLocal(0.22f);
        data.tube(tops[0].subtract(overhang), tops[1].add(overhang), 0.4f, 10, 0.3f);
        // Crossed braces.
        float drop = Math.min(0.7f, 9f / Math.max(9f, tops[0].y - feet[0].y));
        for (int k = 0; k < 2; k++) {
            Vector3f low = tops[k].clone().interpolateLocal(feet[k], drop);
            data.tube(low, tops[1 - k], 0.25f, 8, 0.3f);
        }
    }
}
