package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.Spatial;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.texture.Texture;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;
import monkeykart.track.TrackPosition;

/** Everything of a track that can be seen: road, land, water, sky, plants and the sun. */
public final class TrackView {
    /** Half of the width of a fire with its glow, for each metre of its height. */
    private static final float FLAME_WIDTH = 0.8f;
    /** Shadows have faded out at this distance. */
    private static final float SHADOW_DISTANCE = 150f;
    /** The wheels of a kart reach a little further than the circle that it collides with. */
    private static final float FENCE_GAP = 0.45f;

    private static final float ROW = 1f;
    /** The directions in which lava runs down a volcano. */
    private static final float[] STREAMS = {0.5f, 2.5f, 3.9f, 5.3f};
    private static final float SCENERY_CELL = 90f;

    private final AssetManager assets;
    private final Track track;
    private final TrackDefinition definition;
    private final Terrain terrain;
    private final Node node = new Node("Track");
    private final Node sky = new Node("Sky");
    private final DirectionalLight sun = new DirectionalLight();
    /**
     * The fences across the side roads that are not open. The one at the beginning of the first side
     * road comes first, then the one at its end, and so on.
     */
    private final Map<Integer, Geometry> gates = new HashMap<>();
    /** One bit for each side road that is open or has karts on it. */
    private int usedRoads;
    /** Holds what sinks into the mist when a side road is closed, by the number of the road. */
    private final Map<Integer, Bridge> bridges = new HashMap<>();
    private final List<Patch> patches = new ArrayList<>();
    private final List<Spatial> bells = new ArrayList<>();
    private final List<Moving> moving = new ArrayList<>();
    /** Null on tracks without water. */
    private Geometry water;
    /** How far the water has fallen. */
    private final List<Lamp> lamps = new ArrayList<>();
    private boolean areLampsLit = true;
    /** Null if nothing burns. */
    private Material fire;
    private float tide;
    private final Material ground;
    /** The main road where snow lies on it, otherwise the same as the ground. */
    private final Material snowyGround;
    private final List<Material> icyGrounds = new ArrayList<>();
    private Material heaven;
    /** Null on tracks without bridges of planks. */
    private final Material planks;
    private final ColorRGBA dryPlanks;
    private final float dryRoughness;
    /** The color of the haze without rain. */
    private final Map<Material, ColorRGBA> dry = new HashMap<>();
    private float wet;

    public TrackView(AssetManager assets, Track track) {
        this.assets = assets;
        this.track = track;
        this.definition = track.definition();
        this.terrain = new Terrain(track);

        TrackDefinition.Theme theme = definition.theme;
        ColorRGBA light = color(theme.sunColor);
        sun.setDirection(new Vector3f(theme.sunDirection[0], theme.sunDirection[1], theme.sunDirection[2])
                .normalizeLocal());
        sun.setColor(light.mult(theme.sunBrightness));

        ground = Blending.load(assets, theme.groundMaterial);
        fog(ground);
        if (definition.lava) {
            ground.setFloat("LavaHeight", theme.waterHeight);
        }
        snowyGround = definition.snow ? ground.clone() : ground;
        Node land = new Node("Land");
        for (Mesh mesh : terrain.buildMeshes()) {
            add(land, "Terrain", mesh, ground, ShadowMode.CastAndReceive);
        }
        node.attachChild(land);
        Deck deck = theme.raised ? new Deck(assets, track, terrain) : null;
        planks = deck == null ? null : deck.planks();
        dryPlanks = planks == null ? null : planks.<ColorRGBA>getParamValue("BaseColor").clone();
        dryRoughness = planks == null ? 0f : planks.<Float>getParamValue("Roughness");
        for (int road = 0; road <= track.sideRoadCount(); road++) {
            Node parent = node;
            if (isSwitched(road)) {
                parent = new Node("Bridge");
                node.attachChild(parent);
                bridges.put(road, new Bridge(parent, buildLamp(road)));
            }
            if (theme.raised) {
                deck.build(road, parent);
            } else {
                buildRoad(road == 0 ? snowyGround : isIce(road) ? icyGround(road) : ground, road);
            }
            buildKerbs(road, parent);
            buildBarriers(road, parent);
            buildColumns(road);
            if (road > 0) {
                buildSign(road);
            }
        }
        buildMarkings();
        buildRampsAndPads();
        buildSky(light);
        scatterScenery();
        buildRows();
        buildLandmarks();
        buildMist();
        buildPeaks();
        buildArch();
    }

    public Node node() {
        return node;
    }

    /** @return the sky, which also lights the scene */
    public Node sky() {
        return sky;
    }

    public DirectionalLight sun() {
        return sun;
    }

    /** @param wet from 0 for the usual weather of this track to 1 for rain */
    public void setWet(float wet) {
        if (wet == this.wet) {
            return;
        }
        this.wet = wet;
        TrackDefinition.Theme theme = definition.theme;
        sun.setColor(color(theme.sunColor).mult(theme.sunBrightness * (1f - 0.5f * wet)));
        ground.setFloat("Wet", wet);
        snowyGround.setFloat("Wet", wet);
        icyGrounds.forEach(ice -> ice.setFloat("Wet", wet));
        heaven.setFloat("Rain", wet);
        if (dry.isEmpty()) {
            node.depthFirstTraversal(new SceneGraphVisitorAdapter() {
                @Override
                public void visit(Geometry geometry) {
                    Material material = geometry.getMaterial();
                    if (material != null && material.getParam("FogColor") != null) {
                        dry.put(material, material.<ColorRGBA>getParamValue("FogColor").clone());
                    }
                }
            });
        }
        // The distance turns gray, like the sky.
        dry.forEach((material, fog) -> {
            float gray = 0.3f * fog.r + 0.55f * fog.g + 0.15f * fog.b;
            ColorRGBA rain = new ColorRGBA(0.62f, 0.7f, 0.8f, 1f).multLocal(0.14f + 0.36f * gray);
            material.setColor("FogColor", new ColorRGBA().interpolateLocal(fog, rain, 0.9f * wet));
        });
        if (water != null) {
            water.getMaterial().setColor("SunColor", color(theme.sunColor).mult(1f - 0.85f * wet));
        }
        if (planks != null) {
            planks.setColor("BaseColor", dryPlanks.mult(1f - 0.4f * wet));
            planks.setFloat("Roughness", dryRoughness * (1f - 0.6f * wet));
        }
    }

    private static ColorRGBA color(float[] c) {
        return new ColorRGBA(c[0], c[1], c[2], 1f);
    }

    private void fog(Material material) {
        fog(material, definition.theme);
    }

    static void fog(Material material, TrackDefinition.Theme theme) {
        material.setBoolean("UseFog", true);
        material.setColor("FogColor", color(theme.fogColor));
        material.setFloat("ExpSqFog", theme.fogDensity);
    }

    private Material material(String name) {
        Material material = Blending.load(assets, "Materials/" + name + ".j3m");
        if (material.getMaterialDef().getMaterialParam("UseFog") != null) {
            fog(material);
        }
        return material;
    }

    private static Geometry add(Node parent, String name, Mesh mesh, Material material, ShadowMode shadows) {
        Geometry geometry = new Geometry(name, mesh);
        geometry.setMaterial(material);
        geometry.setShadowMode(shadows);
        parent.attachChild(geometry);
        return geometry;
    }

    /** A place on the road without ramps. */
    private Vector3f surface(float distance, float side, float lift, Vector3f store) {
        track.point(distance, side, store);
        store.y = track.roadHeight(distance, side) + lift;
        return store;
    }

    private float lengthOf(int road) {
        return road == 0 ? track.length() : track.sideRoadLength(road - 1);
    }

    private boolean isAsphalt(int road) {
        return road == 0 || definition.sideRoads.get(road - 1).ground.equals("asphalt");
    }

    private Material icyGround(int road) {
        Material ice = ground.clone();
        ice.setVector2("Icy", new Vector2f(track.at(road, 0f), lengthOf(road)));
        icyGrounds.add(ice);
        return ice;
    }

    private boolean isIce(int road) {
        return road > 0 && definition.sideRoads.get(road - 1).ground.equals("ice");
    }

    /**
     * Shows how far the snow on the main road is pressed down.
     *
     * @param map the way along the road from bottom to top, and to the right from left to right
     * @param width metres from the left to the right edge of the map
     */
    void showSnow(Texture map, float width) {
        snowyGround.setTexture("SnowMap", map);
        snowyGround.setVector2("SnowSize", new Vector2f(width, track.length()));
    }

    private void buildRoad(Material ground, int number) {
        Node road = new Node("Road");
        int rowsPerPiece = 60;
        float length = lengthOf(number);
        int total = Math.round(length / ROW);
        boolean isAsphalt = isAsphalt(number);
        boolean isRock = number > 0 && definition.sideRoads.get(number - 1).ground.equals("rock");
        TrackPosition place = new TrackPosition();
        boolean[] hidden = new boolean[13];
        for (int start = 0; start < total; start += rowsPerPiece) {
            MeshData data = new MeshData();
            Vector3f position = new Vector3f();
            Vector3f normal = new Vector3f();
            int across = 13;
            int previous = -1;
            for (int i = start; i <= Math.min(start + rowsPerPiece, total); i++) {
                float d = track.at(number, 0f) + i * length / total;
                boolean gap = track.isGap(d);
                boolean edgeBefore = previous < 0 && i > start && !gap;
                boolean edgeAfter = previous >= 0 && gap;
                if (gap && !edgeAfter) {
                    previous = -1;
                    continue;
                }
                float half = track.halfWidth(d);
                float barrier = track.barrier(d);
                float[] sides = {-barrier - 2.5f, -barrier - 0.6f, -barrier * 0.5f - half * 0.5f, -half - 0.7f,
                    -half, -half * 0.5f, 0f, half * 0.5f, half, half + 0.7f, barrier * 0.5f + half * 0.5f,
                    barrier + 0.6f, barrier + 2.5f};
                int first = -1;
                boolean[] hiddenBefore = hidden;
                hidden = new boolean[across];
                for (int k = 0; k < across; k++) {
                    surface(d, sides[k], k == 0 || k == across - 1 ? -1.7f : 0f, position);
                    if (number > 0) {
                        // Lies on the shoulder of the main road at both ends, and stops at its asphalt.
                        track.locate(position, track.mainDistance(d), 45f, place);
                        float beyond = Math.abs(place.side) - track.halfWidth(place.distance);
                        hidden[k] = beyond < -0.4f;
                        if (k > 0 && k < across - 1 && beyond < definition.sideRoads.get(number - 1).shoulder + 6f) {
                            position.y += 0.03f;
                        }
                    }
                    track.normal(d, FastMath.clamp(sides[k], -half, half), normal);
                    int v = data.vertex(position, normal, sides[k], d);
                    if (k == 0) {
                        first = v;
                    }
                    boolean asphalt = Math.abs(sides[k]) <= half + 0.01f;
                    float grass = FastMath.clamp(0.4f + terrain.noise(position.x * 0.12f, position.z * 0.12f)
                            * 1.6f, 0f, 1f) * (Math.abs(sides[k]) > half + 1f ? 1f : 0f);
                    if (isAsphalt || !asphalt) {
                        data.color(asphalt ? 1f : 0f, asphalt ? 0f : 1f - grass, asphalt ? 0f : grass, 0f);
                    } else {
                        data.color(0f, isRock ? 0.25f : 1f, 0f, isRock ? 0.75f : 0f);
                    }
                }
                if (previous >= 0) {
                    for (int k = 0; k < across - 1; k++) {
                        if (hidden[k] && hidden[k + 1] && hiddenBefore[k] && hiddenBefore[k + 1]) {
                            continue;
                        }
                        // Sides grow to the right, so this order faces up.
                        data.quad(previous + k, previous + k + 1, first + k + 1, first + k);
                    }
                }
                if (edgeBefore || edgeAfter) {
                    cliff(data, d, sides, edgeAfter);
                }
                previous = gap ? -1 : first;
            }
            if (!data.isEmpty()) {
                // Its low edge on the snow must not look like a step.
                add(road, "Road", data.build(false), ground, isIce(number) ? ShadowMode.Receive : ShadowMode.CastAndReceive);
            }
        }
        node.attachChild(road);
    }

    /** The rock face where the road ends at a gap. */
    private void cliff(MeshData data, float distance, float[] sides, boolean facesForward) {
        Vector3f position = new Vector3f();
        Vector3f normal = track.direction(distance, new Vector3f());
        if (!facesForward) {
            normal.negateLocal();
        }
        int last = -1;
        for (float side : sides) {
            surface(distance, side, 0f, position);
            int top = data.vertex(position, normal, 0f, 0f);
            data.color(0f, 0f, 0f, 1f);
            position.y -= 11f;
            position.addLocal(normal.mult(1.5f));
            int bottom = data.vertex(position, normal, 0f, 0f);
            data.color(0f, 0f, 0f, 1f);
            if (last >= 0) {
                if (facesForward) {
                    data.quad(last, last + 1, bottom, top);
                } else {
                    data.quad(last, top, bottom, last + 1);
                }
            }
            last = top;
        }
    }

    private void buildMarkings() {
        MeshData data = new MeshData();
        int rows = Math.round(track.length() / ROW);
        for (int i = 0; i < rows; i++) {
            float d = i * track.length() / rows;
            float next = (i + 1) * track.length() / rows;
            if (definition.snow || track.isGap(d) || track.isGap(next)) {
                continue;
            }
            float half = track.halfWidth(d);
            float halfNext = track.halfWidth(next);
            for (int s = -1; s <= 1; s += 2) {
                stripe(data, d, next, s * (half - 0.55f), s * (halfNext - 0.55f), 0.09f);
            }
            if (i % 9 < 3) {
                stripe(data, d, next, 0f, 0f, 0.08f);
            }
        }
        // The chequered start line.
        float square = 0.8f;
        float half = track.halfWidth(0f) - 0.7f;
        int count = (int) (2f * half / square);
        for (int row = 0; row < 3; row++) {
            for (int c = 0; c < count; c++) {
                float shade = ((row + c) & 1) == 0 ? 1f : 0.03f;
                float side = -half + (c + 0.5f) * 2f * half / count;
                stripe(data, row * square, (row + 1) * square, side, side, half / count, shade);
            }
        }
        // The starting places.
        for (int place = 0; place < 8; place++) {
            float front = track.gridDistance(place) + 1.6f;
            float side = track.gridSide(place);
            stripe(data, front, front + 0.15f, side, side, 1.2f);
            stripe(data, front - 1.4f, front, side - 1.13f, side - 1.13f, 0.07f);
            stripe(data, front - 1.4f, front, side + 1.13f, side + 1.13f, 0.07f);
        }
        add(node, "Markings", data.build(false), material("RoadMarking"), ShadowMode.Receive);
    }

    private void stripe(MeshData data, float from, float to, float sideFrom, float sideTo, float halfWidth) {
        stripe(data, from, to, sideFrom, sideTo, halfWidth, 1f);
    }

    private void stripe(MeshData data, float from, float to, float sideFrom, float sideTo, float halfWidth,
            float shade) {
        Vector3f position = new Vector3f();
        Vector3f normal = track.normal(from, sideFrom, new Vector3f());
        int[] v = new int[4];
        float[][] corners = {{from, sideFrom - halfWidth}, {from, sideFrom + halfWidth},
            {to, sideTo + halfWidth}, {to, sideTo - halfWidth}};
        for (int k = 0; k < 4; k++) {
            surface(corners[k][0], corners[k][1], 0.012f, position);
            v[k] = data.vertex(position, normal, 0f, 0f);
            data.color(shade, shade, shade, 1f);
        }
        data.quad(v[0], v[1], v[2], v[3]);
    }

    /** Raised stripes along the bends. */
    private void buildKerbs(int number, Node parent) {
        if (!isAsphalt(number)) {
            return;
        }
        MeshData data = new MeshData();
        float[][] profile = {{-0.05f, 0f}, {0.12f, 0.075f}, {0.78f, 0.075f}, {0.95f, -0.02f}};
        float length = lengthOf(number);
        int rows = Math.round(length / ROW);
        Vector3f position = new Vector3f();
        Vector3f direction = new Vector3f();
        Vector3f normal = new Vector3f();
        for (int s = -1; s <= 1; s += 2) {
            int[] previous = null;
            for (int i = 0; i <= rows; i++) {
                float d = track.at(number, 0f) + i * length / rows;
                float bend = Math.max(Math.abs(track.curvature(d)),
                        Math.max(Math.abs(track.curvature(d - 8f)), Math.abs(track.curvature(d + 8f))));
                surface(d, s * track.halfWidth(d), 0f, position);
                if (bend < 0.009f || track.isGap(d) || track.otherRoadAt(position, d, 0f) >= 0) {
                    previous = null;
                    continue;
                }
                track.direction(d, direction);
                int[] row = new int[profile.length * 2];
                float half = track.halfWidth(d);
                for (int k = 0; k < profile.length - 1; k++) {
                    float rise = profile[k + 1][1] - profile[k][1];
                    float run = profile[k + 1][0] - profile[k][0];
                    normal.set(direction.z * rise * s, run, -direction.x * rise * s).normalizeLocal();
                    for (int e = 0; e < 2; e++) {
                        float[] corner = profile[k + e];
                        surface(d, s * (half + corner[0]), corner[1], position);
                        row[2 * k + e] = data.vertex(position, normal, corner[0], d * 0.25f);
                    }
                }
                if (previous != null) {
                    for (int k = 0; k < profile.length - 1; k++) {
                        int a = previous[2 * k];
                        int b = previous[2 * k + 1];
                        int c = row[2 * k + 1];
                        int e = row[2 * k];
                        if (s > 0) {
                            data.quad(a, b, c, e);
                        } else {
                            data.quad(a, e, c, b);
                        }
                    }
                }
                previous = row;
            }
        }
        if (!data.isEmpty()) {
            add(parent, "Kerbs", data.build(true), material("Kerb"), ShadowMode.Receive);
        }
    }

    private void buildBarriers(int number, Node parent) {
        Node barriers = new Node("Barriers");
        Material bamboo = material("Fence");
        float length = lengthOf(number);
        int posts = Math.round(length / 3.2f);
        MeshData[] closed = new MeshData[2 * track.sideRoadCount()];
        int perPiece = 20;
        for (int start = 0; start < posts; start += perPiece) {
            MeshData fence = new MeshData();
            Vector3f a = new Vector3f();
            Vector3f b = new Vector3f();
            for (int i = start; i < Math.min(start + perPiece, posts); i++) {
                float d = track.at(number, 0f) + i * length / posts;
                float next = track.at(number, 0f) + (i + 1) * length / posts;
                if (track.isOpenEdge(d)) {
                    continue;
                }
                for (int s = -1; s <= 1; s += 2) {
                    float side = s * (track.barrier(d) + FENCE_GAP);
                    float sideNext = s * (track.barrier(next) + FENCE_GAP);
                    surface(d, side, 0f, a);
                    int fork = track.otherRoadAt(a, d, 0.3f);
                    if (fork < 0) {
                        surface(next, sideNext, 0f, a);
                        fork = track.otherRoadAt(a, next, 0.3f);
                    }
                    if (number > 0 && fork == 0) {
                        continue;
                    }
                    MeshData data = fence;
                    if (fork > 0) {
                        // This piece disappears when the side road opens.
                        float past = track.ahead(track.at(fork, 0f), d);
                        float left = track.ahead(d, track.at(fork, 1f));
                        int gate = 2 * (fork - 1) + (past > left ? 1 : 0);
                        if (closed[gate] == null) {
                            closed[gate] = new MeshData();
                        }
                        data = closed[gate];
                    }
                    surface(d, side, -0.7f, a);
                    surface(d, side, 1.25f, b);
                    data.tube(a, b, 0.13f, 10, 0.5f);
                    if (track.isOpenEdge(next)) {
                        continue;
                    }
                    for (int rail = 0; rail < 2; rail++) {
                        float height = 0.45f + 0.5f * rail;
                        surface(d, side - s * 0.16f, height, a);
                        surface(next, sideNext - s * 0.16f, height, b);
                        Vector3f overlap = b.subtract(a).normalizeLocal().multLocal(0.22f);
                        data.tube(a.subtract(overlap), b.add(overlap), 0.10f, 10, 0.45f);
                    }
                }
            }
            if (!fence.isEmpty()) {
                add(barriers, "Barrier", fence.build(true), bamboo, ShadowMode.CastAndReceive);
            }
        }
        for (int r = 0; r < closed.length; r++) {
            if (closed[r] != null && (definition.sideRoads.get(r / 2).fromLap > 1 || isSwitched(r / 2 + 1))) {
                gates.put(r, add(node, "Gate", closed[r].build(true), bamboo, ShadowMode.CastAndReceive));
            }
        }
        parent.attachChild(barriers);
    }

    private boolean isSwitched(int road) {
        return definition.switches.stream().anyMatch(pair -> pair.first == road || pair.second == road);
    }

    /** @return a lamp at the start of a side road that shows whether it is open */
    private Material buildLamp(int number) {
        float outside = Math.signum(definition.sideRoads.get(number - 1).fromSide);
        float distance = track.at(number, 0f) + 9f;
        Spatial lamp = new Models(assets).load("Models/Scenery/SignalLamp.glb");
        Material light = Models.own(lamp, "SignalLight");
        fogAll(lamp);
        lamp.setLocalTranslation(surface(distance, outside * (track.barrier(distance) + 0.7f), 0f, new Vector3f()));
        lamp.setLocalRotation(new Quaternion().lookAt(track.direction(distance, new Vector3f()), Vector3f.UNIT_Y));
        lamp.setLocalScale(1.3f);
        lamp.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(lamp);
        if (definition.theme.raised) {
            // Its own trunk, because it stays when the bridge is gone.
            MeshData trunk = new MeshData();
            Vector3f top = lamp.getLocalTranslation().add(0f, 0.2f, 0f);
            trunk.tube(new Vector3f(top.x, Math.min(top.y, terrain.height(top.x, top.z)) - 1f, top.z), top, 0.24f, 10, 0.4f);
            add(node, "Post", trunk.build(true), material("BridgeWood"), ShadowMode.CastAndReceive);
        }
        return light;
    }

    /** A side road that comes and goes. */
    private static final class Bridge {
        static final ColorRGBA OPEN = new ColorRGBA(0.10f, 1f, 0.20f, 1f);
        static final ColorRGBA CLOSED = new ColorRGBA(1f, 0.08f, 0.03f, 1f);

        final Node node;
        final Material lamp;
        final Sinking sinking = new Sinking();

        Bridge(Node node, Material lamp) {
            this.node = node;
            this.lamp = lamp;
        }

        void update(float tpf, boolean open, boolean inUse) {
            sinking.update(tpf, inUse);
            node.setLocalTranslation(0f, -sinking.depth(), 0f);
            sinking.hide(node);
            lamp.setColor("Emissive", open ? OPEN : CLOSED);
        }
    }

    /** Layers of mist that hide the ground far below bridges. */
    private void buildMist() {
        TrackDefinition.Theme theme = definition.theme;
        for (int i = 0; i < theme.mistLayers; i++) {
            Material mist = Blending.load(assets, "Materials/Mist.j3m");
            mist.setColor("FogColor", color(theme.fogColor));
            mist.setFloat("FogDensity", theme.fogDensity);
            float angle = 0.6f + i * 0.5f;
            mist.setVector2("Wind", new Vector2f(FastMath.cos(angle), FastMath.sin(angle)).multLocal(1.2f + 0.3f * i));
            Geometry layer = add(node, "Mist", terrain.buildLayer(theme.mistHeight - 1.7f * i), mist, ShadowMode.Off);
            layer.setQueueBucket(Bucket.Transparent);
        }
    }

    /** An arrow where the fence between the main road and a side road begins. */
    private void buildSign(int number) {
        float side = definition.sideRoads.get(number - 1).fromSide < 0f ? 1f : -1f;
        Vector3f position = new Vector3f();
        for (float s = 4f; s < lengthOf(number) / 2f; s += 0.5f) {
            float d = track.at(number, 0f) + s;
            surface(d, side * (track.barrier(d) + 0.7f), 0f, position);
            if (track.otherRoadAt(position, d, -0.7f) < 0) {
                Spatial sign = new Models(assets).load("Models/Scenery/Sign.glb");
                fogAll(sign);
                sign.setLocalTranslation(position);
                Vector3f back = track.direction(track.mainDistance(d), new Vector3f()).negateLocal();
                sign.setLocalRotation(new Quaternion().lookAt(back, Vector3f.UNIT_Y));
                // The arrow points to the left of whoever drives towards it.
                ((Node) sign).getChild(side > 0f ? "ArrowRight" : "ArrowLeft").removeFromParent();
                sign.setShadowMode(ShadowMode.CastAndReceive);
                node.attachChild(sign);
                return;
            }
        }
    }

    /** Models along both sides of a side road. */
    private void buildColumns(int number) {
        if (number == 0 || definition.sideRoads.get(number - 1).columns == null) {
            return;
        }
        TrackDefinition.SideRoad road = definition.sideRoads.get(number - 1);
        Spatial model = new Models(assets).load(road.columns);
        fogAll(model);
        model.setShadowMode(ShadowMode.CastAndReceive);
        Random random = new Random(number);
        Vector3f position = new Vector3f();
        for (float s = 12f; s < lengthOf(number) - 12f; s += road.columnSpacing) {
            float d = track.at(number, 0f) + s;
            for (int k = -1; k <= 1; k += 2) {
                surface(d, k * (track.barrier(d) + 1.1f), -0.3f, position);
                if (track.otherRoadAt(position, d, -2f) >= 0) {
                    continue;
                }
                Spatial copy = model.clone(false);
                copy.setLocalTranslation(position);
                copy.setLocalScale(1.3f, 1f + 0.7f * random.nextFloat(), 1.3f);
                copy.setLocalRotation(new Quaternion().fromAngles((random.nextFloat() - 0.5f) * 0.12f,
                        random.nextFloat() * FastMath.TWO_PI, (random.nextFloat() - 0.5f) * 0.12f));
                node.attachChild(copy);
            }
        }
    }

    /**
     * Raises and sinks the bridges that gongs switch.
     *
     * @param openRoads one bit for each side road that is open
     * @param usedRoads one bit for each side road that is open or has karts on it
     */
    public void updateBridges(float tpf, int openRoads, int usedRoads) {
        this.usedRoads = usedRoads;
        for (Map.Entry<Integer, Bridge> entry : bridges.entrySet()) {
            int bit = entry.getKey() - 1;
            entry.getValue().update(tpf, (openRoads >> bit & 1) != 0, (usedRoads >> bit & 1) != 0);
        }
    }

    /**
     * Changes what depends on the lap.
     *
     * @param stage the lap of the leader
     * @param openRoads one bit for each side road that is open
     */
    public void update(float tpf, int stage, int openRoads) {
        for (Moving part : moving) {
            part.update(tpf);
        }
        float wanted = definition.theme.tide * (stage - 1);
        tide += FastMath.clamp(wanted - tide, -tpf * 0.25f, tpf * 0.25f);
        if (tpf <= 0f) {
            tide = wanted;
        }
        if (water != null && !definition.lava) {
            water.setLocalTranslation(0f, -tide, 0f);
            water.getMaterial().setFloat("Drop", tide / 8f);
        }
        for (Map.Entry<Integer, Geometry> gate : gates.entrySet()) {
            Geometry fence = gate.getValue();
            boolean isExit = gate.getKey() % 2 == 1;
            // Whoever is on a closed road can still leave it.
            boolean open = ((isExit ? openRoads | usedRoads : openRoads) >> gate.getKey() / 2 & 1) != 0;
            float depth = fence.getLocalTranslation().y;
            depth = tpf <= 0f ? (open ? -2.2f : 0f) : Math.max(open ? -2.2f : 0f, depth - tpf * 1.6f);
            fence.setLocalTranslation(0f, depth, 0f);
            fence.setCullHint(depth < -2.1f ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
        }
    }

    /** Swings the bells in their towers. @param angle from their rest, in radians */
    void swingBells(float angle) {
        for (Spatial bell : bells) {
            bell.setLocalRotation(new Quaternion().fromAngles(angle, 0f, 0f));
        }
    }

    /** Lets the wind move the sea of clouds. @param moved how far it has moved so far, in metres along x and z */
    void moveClouds(Vector2f moved) {
        water.getMaterial().setVector2("Moved", moved);
    }

    /** Moves the lava of a track that has some, and heats the ground just above it. */
    void showLava(float height) {
        float risen = height - definition.theme.waterHeight;
        water.setLocalTranslation(0f, risen, 0f);
        water.getMaterial().setFloat("Drop", -risen / 8f);
        ground.setFloat("LavaHeight", height);
    }

    /** What rises from the craters of volcanoes: fountains of lava, and smoke. */
    private void buildPeaks() {
        for (TrackDefinition.Peak peak : definition.theme.peaks) {
            float mouth = terrain.height(peak.x, peak.z);
            ColorRGBA hot = new ColorRGBA(1.5f, 0.42f, 0.04f, 1f);
            SteamColumn fountain = new SteamColumn(assets, 2.2f, 6.5f, 24f, new ColorRGBA(0.75f, 0.10f, 0.015f, 1f), hot, 0.7f, 0.9f);
            SteamColumn smoke = new SteamColumn(assets, 7f, 26f, 120f, new ColorRGBA(0.105f, 0.075f, 0.075f, 1f),
                    new ColorRGBA(0.85f, 0.18f, 0.03f, 1f), 0.30f, 0.09f);
            fountain.node().setLocalTranslation(peak.x, mouth, peak.z);
            smoke.node().setLocalTranslation(peak.x, mouth + 2f, peak.z);
            smoke.lean(34f, -26f);
            node.attachChild(smoke.node());
            node.attachChild(fountain.node());
            if (definition.lava) {
                // They do not rise with the lake.
                Material stream = water.getMaterial().clone();
                for (float angle : STREAMS) {
                    add(node, "Stream", stream(peak, angle), stream, ShadowMode.Off);
                }
            }
        }
    }

    /** Lava that runs down the side of a volcano, from a notch in the edge of its crater. */
    private Mesh stream(TrackDefinition.Peak peak, float angle) {
        MeshData data = new MeshData();
        Vector3f position = new Vector3f();
        int rows = 60;
        int across = 4;
        for (int r = 0; r <= rows; r++) {
            float t = r / (float) rows;
            float away = peak.radius * (0.13f + 0.95f * t);
            // It winds, and gets wider on the way down.
            float a = angle + 0.10f * FastMath.sin(t * 9f + angle * 5f) + 0.05f * FastMath.sin(t * 21f + angle);
            float half = 1.0f + 3.2f * t + 0.6f * FastMath.sin(t * 17f + angle * 3f);
            for (int k = 0; k <= across; k++) {
                float beside = (k / (float) across * 2f - 1f);
                float x = peak.x + FastMath.cos(a) * away - FastMath.sin(a) * beside * half;
                float z = peak.z + FastMath.sin(a) * away + FastMath.cos(a) * beside * half;
                position.set(x, terrain.height(x, z) + 0.45f * (1f - beside * beside) - 0.05f, z);
                data.vertex(position, Vector3f.UNIT_Y, 0f, 0f);
                data.color(0.12f * (1f - beside * beside), 0f, 0f, 1f);
                if (r > 0 && k > 0) {
                    int i = r * (across + 1) + k;
                    data.quad(i - across - 2, i - across - 1, i, i - 1);
                }
            }
        }
        return data.build(false);
    }

    private void buildRampsAndPads() {
        for (TrackDefinition.Ramp ramp : definition.ramps) {
            MeshData data = new MeshData();
            float start = track.at(ramp.sideRoad, ramp.at);
            float centre = ramp.side * track.halfWidth(start);
            float half = ramp.width / 2f;
            int steps = 14;
            Vector3f position = new Vector3f();
            Vector3f normal = new Vector3f();
            int[] last = null;
            for (int i = 0; i <= steps; i++) {
                float t = i / (float) steps;
                float d = start + t * ramp.length;
                float height = Track.rampProfile(ramp, t) + 0.01f;
                track.normal(Math.min(d, start + ramp.length - 0.5f), centre, normal);
                int[] row = new int[6];
                for (int k = 0; k < 2; k++) {
                    float side = centre + (k == 0 ? -half : half);
                    surface(d, side, height, position);
                    row[k] = data.vertex(position, normal, side * 0.25f, t * ramp.length * 0.25f);
                }
                Vector3f right = track.direction(d, new Vector3f());
                right.set(-right.z, 0f, right.x);
                for (int k = 0; k < 2; k++) {
                    float side = centre + (k == 0 ? -half : half);
                    Vector3f out = k == 0 ? right.negate() : right;
                    surface(d, side, height, position);
                    row[2 + 2 * k] = data.vertex(position, out, t * ramp.length * 0.25f, height * 0.25f);
                    surface(d, side, -0.1f, position);
                    row[3 + 2 * k] = data.vertex(position, out, t * ramp.length * 0.25f, 0f);
                }
                if (last != null) {
                    data.quad(last[0], last[1], row[1], row[0]);
                    data.quad(last[2], row[2], row[3], last[3]);
                    data.quad(last[4], last[5], row[5], row[4]);
                }
                last = row;
            }
            // The face at the high end.
            float end = start + ramp.length;
            track.direction(end, normal);
            int[] v = new int[4];
            for (int k = 0; k < 4; k++) {
                float side = centre + (k == 0 || k == 3 ? -half : half);
                surface(end, side, k < 2 ? ramp.height : -0.1f, position);
                v[k] = data.vertex(position, normal, side * 0.25f, k < 2 ? 0.5f : 0f);
            }
            data.quad(v[0], v[1], v[2], v[3]);
            add(node, "Ramp", data.build(true), material("Ramp"), ShadowMode.CastAndReceive);
        }

        Material glowing = material("BoostPad");
        for (TrackDefinition.Pad pad : definition.boostPads) {
            float start = track.at(pad.sideRoad, pad.at);
            float centre = pad.side * track.halfWidth(start);
            Bridge bridge = bridges.get(pad.sideRoad);
            (bridge == null ? node : bridge.node)
                    .attachChild(TileView.pad(track, glowing, start, centre, pad.width, pad.length));
        }
    }

    private void buildSky(ColorRGBA light) {
        TrackDefinition.Theme theme = definition.theme;
        Vector3f toSun = sun.getDirection().negate();
        Material material = Blending.load(assets, theme.skyMaterial);
        heaven = material;
        material.setVector3("SunDirection", toSun);
        material.setColor("SunColor", light);
        Geometry dome = new Geometry("Sky", new Box(10f, 10f, 10f));
        dome.setMaterial(material);
        dome.setQueueBucket(Bucket.Sky);
        sky.setCullHint(Spatial.CullHint.Never);
        dome.setShadowMode(ShadowMode.Off);
        sky.attachChild(dome);

        if (theme.waterMaterial != null) {
            Material water = Blending.load(assets, theme.waterMaterial);
            water.setVector3("SunDirection", toSun);
            water.setColor("SunColor", light);
            water.setColor("FogColor", color(theme.fogColor));
            water.setFloat("FogDensity", theme.fogDensity);
            this.water = add(node, "Water", terrain.buildWater(), water, ShadowMode.Off);
            if (!definition.lava) {
                this.water.setQueueBucket(Bucket.Transparent);
            }
        }
    }

    private void buildArch() {
        Spatial arch = new Models(assets).load("Models/Scenery/Arch.glb");
        arch.setLocalTranslation(surface(1f, 0f, 0f, new Vector3f()));
        Vector3f direction = track.direction(0f, new Vector3f()).negateLocal();
        arch.setLocalRotation(new Quaternion().lookAt(direction, Vector3f.UNIT_Y));
        arch.setLocalScale(2f * (track.barrier(0f) + 1f) / 22.6f, 1f, 1f);
        arch.setShadowMode(ShadowMode.CastAndReceive);
        fogAll(arch);
        node.attachChild(arch);
    }

    private void buildRows() {
        Models models = new Models(assets);
        Vector3f position = new Vector3f();
        Vector3f direction = new Vector3f();
        MeshData flames = new MeshData();
        for (TrackDefinition.Row row : definition.rows) {
            Spatial model = models.load(row.model);
            fogAll(model);
            boolean isBurning = row.lamp != null && row.lamp.flame > 0f;
            if (isBurning) {
                ((Node) model).getChild("Flames").removeFromParent();
            }
            Map<Long, InstancedNode> cells = new HashMap<>();
            LightStrings strings = new LightStrings();
            int count = (int) ((row.to - row.from) * track.length() / row.spacing) + 1;
            for (int i = 0; i < count; i++) {
                float distance = row.from * track.length() + i * row.spacing;
                for (int side = -1; side <= 1; side += 2) {
                    if (row.side == -side) {
                        continue;
                    }
                    surface(distance, side * (track.barrier(distance) + row.beside), 0f, position);
                    if (terrain.roadDistance(position.x, position.z) < row.beside * 0.5f) {
                        strings.interrupt(side);
                        continue;
                    }
                    if (row.lights > 0f) {
                        strings.reach(side, position.add(0f, row.lights, 0f));
                    }
                    if (row.lamp != null) {
                        lamps.add(new Lamp(row.lamp, position));
                        node.addLight(lamps.get(lamps.size() - 1).light);
                        if (isBurning) {
                            addFlame(flames, row.lamp, position);
                        }
                    }
                    track.direction(distance, direction);
                    long cell = (long) Math.floor(position.x / SCENERY_CELL) * 100000L
                            + (long) Math.floor(position.z / SCENERY_CELL);
                    Spatial copy = model.clone(false);
                    copy.setLocalTranslation(position);
                    copy.setLocalScale(row.scale);
                    // The long side of walls follows the road.
                    copy.setLocalRotation(new Quaternion().lookAt(
                            new Vector3f(direction.z * side, 0f, -direction.x * side), Vector3f.UNIT_Y));
                    cells.computeIfAbsent(cell, key -> new InstancedNode("Row")).attachChild(copy);
                }
            }
            addPatches(cells, true, 1000f, node);
            if (!strings.isEmpty()) {
                add(node, "Strings", strings.ropes.build(true), material("DarkMetal"), ShadowMode.Off);
                add(node, "Bulbs", strings.bulbs.build(true), material("Bulb"), ShadowMode.Off);
            }
        }
        if (!flames.isEmpty()) {
            fire = Blending.load(assets, "Materials/Flame.j3m");
            add(node, "Flames", flames.build(false), fire, ShadowMode.Off).setQueueBucket(Bucket.Transparent);
        }
    }

    /** The shader turns the four corners to the camera. */
    static void addFlame(MeshData flames, TrackDefinition.Lamp lamp, Vector3f foot) {
        Vector3f low = foot.add(0f, lamp.flameFoot, 0f);
        Vector3f high = low.add(0f, lamp.flame, 0f);
        Vector3f shape = new Vector3f(lamp.flame * FLAME_WIDTH, Math.floorMod(Math.round(foot.x * 37f + foot.z * 73f), 100) / 100f, 0f);
        flames.quad(flames.vertex(low, shape, -1f, 0f), flames.vertex(low, shape, 1f, 0f),
                flames.vertex(high, shape, 1f, 1f), flames.vertex(high, shape, -1f, 1f));
    }

    /** Lights what is around a point, unless the low picture quality leaves that out. */
    void addLamp(TrackDefinition.Lamp definition, Vector3f foot) {
        Lamp lamp = new Lamp(definition, foot);
        lamp.light.setEnabled(areLampsLit);
        lamps.add(lamp);
        node.addLight(lamp.light);
    }

    /** Switches the light of everything but the sun and the sky. */
    public void setLampsLit(boolean isLit) {
        areLampsLit = isLit;
        for (Lamp lamp : lamps) {
            lamp.light.setEnabled(isLit);
        }
    }

    /** Lets fires flare up with the music. */
    public void setBeat(float beat) {
        // They burn calmly until the music begins.
        float flare = beat > 0f ? FastMath.exp(-3.5f * (beat - FastMath.floor(beat))) : 0.15f;
        if (fire != null) {
            fire.setFloat("Flare", flare);
        }
        for (Lamp lamp : lamps) {
            if (lamp.definition.beat > 0f) {
                lamp.light.setColor(lamp.color.mult(1f + lamp.definition.beat * flare));
            }
        }
    }

    private static final class Lamp {
        final TrackDefinition.Lamp definition;
        final ColorRGBA color;
        final PointLight light = new PointLight();

        Lamp(TrackDefinition.Lamp definition, Vector3f foot) {
            this.definition = definition;
            color = color(definition.color).mult(definition.brightness);
            light.setColor(color);
            light.setRadius(definition.radius);
            light.setPosition(foot.add(0f, definition.height, 0f));
        }
    }

    /** Strings of bulbs along both sides of the road. */
    private static final class LightStrings {
        private static final float SAG = 0.9f;
        private static final int BULBS = 11;

        final MeshData ropes = new MeshData();
        final MeshData bulbs = new MeshData();
        private final Vector3f[] last = new Vector3f[2];

        boolean isEmpty() {
            return ropes.isEmpty();
        }

        void interrupt(int side) {
            last[side > 0 ? 1 : 0] = null;
        }

        void reach(int side, Vector3f top) {
            Vector3f from = last[side > 0 ? 1 : 0];
            last[side > 0 ? 1 : 0] = top;
            if (from == null) {
                return;
            }
            Vector3f before = from;
            for (int i = 1; i <= BULBS + 1; i++) {
                float t = i / (BULBS + 1f);
                Vector3f next = new Vector3f().interpolateLocal(from, top, t);
                next.y -= SAG * 4f * t * (1f - t);
                ropes.tube(before, next, 0.02f, 4, 1f);
                if (i <= BULBS) {
                    bulb(next);
                }
                before = next;
            }
        }

        /** A ball with few corners, which looks round from afar. */
        private void bulb(Vector3f at) {
            float size = 0.13f;
            int sides = 8;
            for (int s = 0; s < sides; s++) {
                float a = s * FastMath.TWO_PI / sides;
                float b = (s + 1) * FastMath.TWO_PI / sides;
                Vector3f u = new Vector3f(FastMath.sin(a), 0f, FastMath.cos(a));
                Vector3f v = new Vector3f(FastMath.sin(b), 0f, FastMath.cos(b));
                int low = vertex(at.add(0f, -size - 0.12f, 0f), Vector3f.UNIT_Y.negate());
                int high = vertex(at.add(0f, size - 0.12f, 0f), Vector3f.UNIT_Y);
                int[] left = new int[2];
                int[] right = new int[2];
                for (int k = 0; k < 2; k++) {
                    float y = (k - 0.5f) * size - 0.12f;
                    left[k] = vertex(at.add(u.x * size * 0.87f, y, u.z * size * 0.87f), u);
                    right[k] = vertex(at.add(v.x * size * 0.87f, y, v.z * size * 0.87f), v);
                }
                bulbs.triangle(low, right[0], left[0]);
                bulbs.quad(left[0], right[0], right[1], left[1]);
                bulbs.triangle(high, left[1], right[1]);
            }
        }

        private int vertex(Vector3f position, Vector3f normal) {
            int number = bulbs.vertex(position, normal, 0f, 0f);
            bulbs.color(1f, 1f, 1f, 1f);
            return number;
        }
    }

    private void buildLandmarks() {
        Models models = new Models(assets);
        for (TrackDefinition.Landmark landmark : definition.landmarks) {
            Spatial model = models.load(landmark.model);
            fogAll(model);
            model.setLocalTranslation(landmark.x, landmark.y, landmark.z);
            model.setLocalScale(landmark.scale);
            model.rotate(0f, landmark.angle * FastMath.DEG_TO_RAD, 0f);
            model.setShadowMode(ShadowMode.CastAndReceive);
            node.attachChild(model);
            model.depthFirstTraversal(part -> {
                String name = part.getName() == null ? "" : part.getName();
                if (part instanceof Node && name.startsWith("Wheel")) {
                    // One turn in 90 seconds.
                    moving.add(new Moving(part, Vector3f.UNIT_Z, FastMath.TWO_PI / 90f, 0f));
                } else if (part instanceof Node && name.startsWith("Bell")
                        && !String.valueOf(part.getParent().getName()).startsWith("Bell")) {
                    // Loaded models have two nodes of this name, one in the other.
                    bells.add(part);
                } else if (part instanceof Node && name.startsWith("Hand")) {
                    // The faces of a clock look away from its middle.
                    Vector3f axis = part.getLocalTranslation().clone().setY(0f).normalizeLocal();
                    boolean isLong = (name.charAt(4) - '0') % 2 == 0;
                    moving.add(new Moving(part, axis, isLong ? -0.10f : -0.10f / 12f, -1.05f));
                }
            });
        }
    }

    /** A part of a landmark that turns. */
    private static final class Moving {
        final Spatial part;
        final Vector3f axis;
        final float rate;
        final Quaternion turn = new Quaternion();
        float angle;

        Moving(Spatial part, Vector3f axis, float rate, float angle) {
            this.part = part;
            this.axis = axis;
            this.rate = rate;
            this.angle = angle;
        }

        void update(float tpf) {
            angle = FastMath.normalize(angle + rate * tpf, -FastMath.PI, FastMath.PI);
            part.setLocalRotation(turn.fromAngleAxis(angle, axis));
        }
    }

    private void fogAll(Spatial model) {
        fogAll(model, definition.theme);
    }

    static void fogAll(Spatial model, TrackDefinition.Theme theme) {
        model.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                Material material = ((Geometry) spatial).getMaterial();
                if (material.getMaterialDef().getMaterialParam("UseFog") != null) {
                    fog(material, theme);
                }
            }
        });
    }

    /** Plants and rocks of one kind that stand close together. */
    private static final class Patch {
        final Node node;
        final boolean castsShadow;
        final float visibleDistance;

        Patch(Node node, boolean castsShadow, float visibleDistance) {
            this.node = node;
            this.castsShadow = castsShadow;
            this.visibleDistance = visibleDistance;
        }
    }

    /** Leaves out what is too far away to matter. @param eyes where the cameras are */
    public void hideDistant(List<Vector3f> eyes) {
        for (Patch patch : patches) {
            BoundingBox bound = (BoundingBox) patch.node.getWorldBound();
            float distance = Float.MAX_VALUE;
            for (Vector3f eye : eyes) {
                distance = Math.min(distance, bound.distanceToEdge(eye));
            }
            patch.node.setCullHint(distance < patch.visibleDistance ? CullHint.Inherit : CullHint.Always);
            patch.node.setShadowMode(patch.castsShadow && distance < SHADOW_DISTANCE
                    ? ShadowMode.CastAndReceive : ShadowMode.Receive);
        }
    }

    /** Places copies of the plants and rocks beside the road, drawn together per area. */
    private void scatterScenery() {
        Node scenery = new Node("Scenery");
        Models models = new Models(assets);
        Vector3f position = new Vector3f();
        Vector3f normal = new Vector3f();
        for (TrackDefinition.Scenery kind : definition.scenery) {
            Spatial model = models.load(kind.model);
            fogAll(model);
            Random random = new Random(kind.seed);
            Map<Long, InstancedNode> cells = new HashMap<>();
            int placed = 0;
            for (int attempt = 0; attempt < kind.count * 6 && placed < kind.count; attempt++) {
                float distance = random.nextFloat() * track.length();
                float range = kind.maxDistance - kind.minDistance;
                float away = kind.minDistance + range * FastMath.pow(random.nextFloat(), 1.6f);
                float side = (random.nextBoolean() ? 1f : -1f) * (track.barrier(distance) + away);
                float scale = kind.minScale + random.nextFloat() * (kind.maxScale - kind.minScale);
                float turn = random.nextFloat() * FastMath.TWO_PI;
                track.point(distance, side, position);
                position.y = terrain.height(position.x, position.z);
                terrain.normal(position.x, position.z, normal);
                if (terrain.roadDistance(position.x, position.z) < kind.minDistance * 0.85f
                        || position.y < definition.theme.waterHeight + 0.7f || normal.y < 0.8f) {
                    continue;
                }
                long cell = (long) Math.floor(position.x / SCENERY_CELL) * 100000L
                        + (long) Math.floor(position.z / SCENERY_CELL);
                InstancedNode group = cells.computeIfAbsent(cell, key -> new InstancedNode("Scenery"));
                Spatial copy = model.clone(false);
                copy.setLocalTranslation(position);
                copy.setLocalScale(scale);
                copy.setLocalRotation(new Quaternion().fromAngles(0f, turn, 0f));
                group.attachChild(copy);
                placed++;
            }
            addPatches(cells, kind.castShadow, kind.visibleDistance, scenery);
        }
        node.attachChild(scenery);
    }

    /** Draws the models of each area together. */
    private void addPatches(Map<Long, InstancedNode> cells, boolean castShadow, float visibleDistance, Node parent) {
        for (InstancedNode group : cells.values()) {
            group.setShadowMode(castShadow ? ShadowMode.CastAndReceive : ShadowMode.Receive);
            group.depthFirstTraversal(spatial -> {
                if (spatial instanceof Geometry) {
                    ((Geometry) spatial).getMaterial().setBoolean("UseInstancing", true);
                }
            });
            group.instance();
            parent.attachChild(group);
            group.updateGeometricState();
            patches.add(new Patch(group, castShadow, visibleDistance));
        }
    }
}
