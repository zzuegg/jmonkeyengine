package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import monkeykart.race.Turntable;
import monkeykart.track.TrackDefinition;

/** The floor of a carousel, or a gear with its teeth. Glowing arrows show which way it turns. */
final class TurntableView {

    private static final int ARROWS = 8;
    private static final float THICKNESS = 1.6f;
    private static final float ROOT = 0.25f;
    private static final float TIP = 0.19f;
    /** Half the size of the wood texture on the ground of a fence, in metres. */
    private static final float PLANKS = 2f;
    /** The heights of the rails of a fence, the highest first. */
    private static final float[] RAILS = {0.95f, 0.5f};

    private final Node node = new Node("Turntable");
    /** What stands still. */
    private final Node root = new Node("TurntablePlace");
    private final Turntable turntable;
    private final Geometry leftArrows;
    private final Geometry rightArrows;
    private final Quaternion turn = new Quaternion();

    TurntableView(AssetManager assets, Models models, TrackDefinition.Theme theme, Turntable turntable) {
        this.turntable = turntable;
        boolean isGear = turntable.teeth > 0;
        Material material = material(assets, theme, isGear ? "GearPlate" : "CarouselFloor");
        add("Floor", isGear ? gear() : disc(), material, ShadowMode.CastAndReceive);
        if (isGear) {
            MeshData axle = new MeshData();
            axle.tube(new Vector3f(0f, -30f, 0f), new Vector3f(0f, -THICKNESS, 0f), 1.6f, 20, 0.2f);
            axle.tube(new Vector3f(0f, -THICKNESS - 1f, 0f), new Vector3f(0f, -THICKNESS, 0f), 3.4f, 28, 0.2f);
            add("Axle", axle, material(assets, theme, "DarkMetal"), ShadowMode.CastAndReceive);
        } else {
            Spatial hub = models.load("Models/Scenery/Carousel.glb");
            TrackView.fogAll(hub, theme);
            hub.setLocalScale(turntable.hub / 6f);
            hub.setShadowMode(ShadowMode.CastAndReceive);
            node.attachChild(hub);
        }
        Material light = material(assets, theme, "ArrowLight");
        leftArrows = add("Arrows", arrows(1f), light, ShadowMode.Off);
        rightArrows = add("Arrows", arrows(-1f), light, ShadowMode.Off);
        root.attachChild(node);
        if (turntable.isFenced()) {
            addFence(assets, theme);
        }
        root.setLocalTranslation(turntable.position);
        update(0f);
    }

    Node node() {
        return root;
    }

    /** Rails along both sides, and a ring below the teeth that closes the gaps between them. */
    private void addFence(AssetManager assets, TrackDefinition.Theme theme) {
        float reach = turntable.reach();
        float radius = reach + 0.25f;
        MeshData ring = new MeshData();
        MeshData rails = new MeshData();
        MeshData posts = new MeshData();
        float first = FastMath.asin(Math.min(1f, turntable.openBehind / reach));
        float last = FastMath.PI - FastMath.asin(Math.min(1f, turntable.openBefore / reach));
        int parts = 24;
        for (int s = -1; s <= 1; s += 2) {
            for (int i = 0; i < parts; i++) {
                float from = s * FastMath.interpolateLinear(i / (float) parts, first, last);
                float to = s * FastMath.interpolateLinear((i + 1f) / parts, first, last);
                for (float height : RAILS) {
                    rails.tube(onCircle(from, radius, height), onCircle(to, radius, height), 0.09f, 8, 0.5f);
                }
            }
            for (int i = 0; i <= parts; i += 3) {
                float angle = s * FastMath.interpolateLinear(i / (float) parts, first, last);
                posts.tube(onCircle(angle, radius, -THICKNESS), onCircle(angle, radius, RAILS[0] + 0.1f), 0.13f, 8, 0.5f);
            }
        }
        int steps = 96;
        float height = -0.05f;
        for (int i = 0; i < steps; i++) {
            float from = i * FastMath.TWO_PI / steps;
            float to = (i + 1) * FastMath.TWO_PI / steps;
            float inner = turntable.radius - 0.1f;
            ring.quad(corner(ring, from, inner, height, Vector3f.UNIT_Y, PLANKS),
                    corner(ring, from, radius, height, Vector3f.UNIT_Y, PLANKS),
                    corner(ring, to, radius, height, Vector3f.UNIT_Y, PLANKS),
                    corner(ring, to, inner, height, Vector3f.UNIT_Y, PLANKS));
        }
        if (turntable.endsBefore) {
            addApron(ring, rails, posts, -1f, turntable.openBefore);
        }
        if (turntable.endsBehind) {
            addApron(ring, rails, posts, 1f, turntable.openBehind);
        }
        Node fence = new Node("Fence");
        fence.setLocalRotation(new Quaternion().fromAngles(0f, turntable.yaw, 0f));
        add(fence, "Ring", ring, material(assets, theme, "Planks"), ShadowMode.Receive);
        add(fence, "Posts", posts, material(assets, theme, "DarkMetal"), ShadowMode.CastAndReceive);
        add(fence, "Rails", rails, material(assets, theme, "Bulb"), ShadowMode.Cast);
        root.attachChild(fence);
    }

    /** The ground between the gear and the end of the road, with straight rails. */
    private void addApron(MeshData ground, MeshData rails, MeshData posts, float end, float open) {
        float reach = turntable.reach();
        int steps = 12;
        int[] last = null;
        for (int i = 0; i <= steps; i++) {
            float side = open * (2f * i / steps - 1f);
            float[] along = {turntable.apronStart(side) - 0.1f, reach};
            int[] now = new int[2];
            for (int k = 0; k < 2; k++) {
                now[k] = ground.vertex(new Vector3f(side, -0.05f, along[k] * end), Vector3f.UNIT_Y,
                        0.5f + 0.5f * side / PLANKS, 0.5f + 0.5f * along[k] * end / PLANKS);
            }
            if (last != null) {
                if (end > 0f) {
                    ground.quad(last[0], last[1], now[1], now[0]);
                } else {
                    ground.quad(last[0], now[0], now[1], last[1]);
                }
            }
            last = now;
        }
        float start = turntable.apronStart(open);
        for (int s = -1; s <= 1; s += 2) {
            float side = s * (open + 0.25f);
            for (float height : RAILS) {
                rails.tube(new Vector3f(side, height, start * end), new Vector3f(side, height, reach * end), 0.09f, 8, 0.5f);
            }
            posts.tube(new Vector3f(side, -THICKNESS, reach * end), new Vector3f(side, RAILS[0] + 0.1f, reach * end),
                    0.13f, 8, 0.5f);
        }
    }

    private static Vector3f onCircle(float angle, float radius, float height) {
        return new Vector3f(FastMath.sin(angle) * radius, height, FastMath.cos(angle) * radius);
    }

    private static Material material(AssetManager assets, TrackDefinition.Theme theme, String name) {
        Material material = Blending.load(assets, "Materials/" + name + ".j3m");
        TrackView.fog(material, theme);
        return material;
    }

    private Geometry add(String name, MeshData mesh, Material material, ShadowMode shadows) {
        return add(node, name, mesh, material, shadows);
    }

    private static Geometry add(Node node, String name, MeshData mesh, Material material, ShadowMode shadows) {
        Geometry geometry = new Geometry(name, mesh.build(true));
        geometry.setMaterial(material);
        geometry.setShadowMode(shadows);
        node.attachChild(geometry);
        return geometry;
    }

    /** A corner of the floor, with the texture laid over the whole of it. */
    private static int corner(MeshData data, float angle, float radius, float height, Vector3f normal, float size) {
        float x = FastMath.sin(angle) * radius;
        float z = FastMath.cos(angle) * radius;
        return data.vertex(new Vector3f(x, height, z), normal, 0.5f + 0.5f * x / size, 0.5f + 0.5f * z / size);
    }

    /** Lies on the road, so it only has a thin edge. */
    private MeshData disc() {
        MeshData data = new MeshData();
        int parts = 96;
        float height = 0.035f;
        int centre = corner(data, 0f, 0f, height, Vector3f.UNIT_Y, turntable.radius);
        for (int i = 0; i < parts; i++) {
            float from = i * FastMath.TWO_PI / parts;
            float to = (i + 1) * FastMath.TWO_PI / parts;
            data.triangle(centre, corner(data, from, turntable.radius, height, Vector3f.UNIT_Y, turntable.radius),
                    corner(data, to, turntable.radius, height, Vector3f.UNIT_Y, turntable.radius));
        }
        return data;
    }

    private MeshData gear() {
        MeshData data = new MeshData();
        float inner = turntable.radius;
        float outer = inner + Turntable.TOOTH;
        float size = inner * 1.1f;
        float pitch = FastMath.TWO_PI / turntable.teeth;
        int centre = corner(data, 0f, 0f, 0f, Vector3f.UNIT_Y, size);
        for (int i = 0; i < turntable.teeth; i++) {
            float middle = i * pitch;
            int parts = 4;
            for (int k = 0; k < parts; k++) {
                float from = middle + (-ROOT + 2f * ROOT * k / parts) * pitch;
                float to = middle + (-ROOT + 2f * ROOT * (k + 1) / parts) * pitch;
                data.triangle(centre, corner(data, from, inner, 0f, Vector3f.UNIT_Y, size),
                        corner(data, to, inner, 0f, Vector3f.UNIT_Y, size));
                from = middle + (ROOT + (1f - 2f * ROOT) * k / parts) * pitch;
                to = middle + (ROOT + (1f - 2f * ROOT) * (k + 1) / parts) * pitch;
                data.triangle(centre, corner(data, from, inner, 0f, Vector3f.UNIT_Y, size),
                        corner(data, to, inner, 0f, Vector3f.UNIT_Y, size));
                wall(data, from, inner, to, inner);
            }
            float root = ROOT * pitch;
            float tip = TIP * pitch;
            data.quad(corner(data, middle - root, inner, 0f, Vector3f.UNIT_Y, size),
                    corner(data, middle - tip, outer, 0f, Vector3f.UNIT_Y, size),
                    corner(data, middle + tip, outer, 0f, Vector3f.UNIT_Y, size),
                    corner(data, middle + root, inner, 0f, Vector3f.UNIT_Y, size));
            wall(data, middle - root, inner, middle - tip, outer);
            wall(data, middle - tip, outer, middle + tip, outer);
            wall(data, middle + tip, outer, middle + root, inner);
        }
        return data;
    }

    /** A piece of the edge. The outside is to the right on the way from one end to the other. */
    private static void wall(MeshData data, float from, float fromRadius, float to, float toRadius) {
        Vector3f a = new Vector3f(FastMath.sin(from) * fromRadius, 0f, FastMath.cos(from) * fromRadius);
        Vector3f b = new Vector3f(FastMath.sin(to) * toRadius, 0f, FastMath.cos(to) * toRadius);
        Vector3f normal = new Vector3f(-(b.z - a.z), 0f, b.x - a.x).normalizeLocal();
        float length = a.distance(b) * 0.1f;
        int topA = data.vertex(a, normal, 0f, 0.02f);
        int topB = data.vertex(b, normal, length, 0.02f);
        a.y = -THICKNESS;
        b.y = -THICKNESS;
        int lowA = data.vertex(a, normal, 0f, 0.10f);
        int lowB = data.vertex(b, normal, length, 0.10f);
        data.quad(topA, lowA, lowB, topB);
    }

    /** @param direction 1 for arrows that point to the left around the middle, -1 for the others */
    private MeshData arrows(float direction) {
        MeshData data = new MeshData();
        boolean isGear = turntable.teeth > 0;
        float lane = isGear ? turntable.radius * 0.80f : turntable.radius * 0.685f;
        float half = isGear ? 0.9f : 1.7f;
        float length = isGear ? 1.0f : 1.6f;
        float height = isGear ? 0.02f : 0.055f;
        for (int i = 0; i < ARROWS; i++) {
            for (int part = 0; part < 2; part++) {
                float middle = i * FastMath.TWO_PI / ARROWS + part * direction * 1.5f * length / lane;
                for (int s = -1; s <= 1; s += 2) {
                    int[] v = new int[4];
                    for (int k = 0; k < 4; k++) {
                        // From the point of the arrow to the end of one arm and back.
                        boolean atPoint = k == 0 || k == 3;
                        float along = (atPoint ? length : 0f) - (k > 1 ? 0.75f * length : 0f);
                        v[k] = corner(data, middle + direction * along / lane, lane + (atPoint ? 0f : s * half),
                                height, Vector3f.UNIT_Y, 1f);
                    }
                    if (s * direction > 0f) {
                        data.quad(v[0], v[3], v[2], v[1]);
                    } else {
                        data.quad(v[0], v[1], v[2], v[3]);
                    }
                }
            }
        }
        return data;
    }

    /** @param ahead seconds that the picture is ahead of the last step of the race */
    void update(float ahead) {
        node.setLocalRotation(turn.fromAngles(0f, turntable.yaw + turntable.angle + turntable.rate * ahead, 0f));
        leftArrows.setCullHint(turntable.rate > 0f ? CullHint.Inherit : CullHint.Always);
        rightArrows.setCullHint(turntable.rate > 0f ? CullHint.Always : CullHint.Inherit);
    }
}
