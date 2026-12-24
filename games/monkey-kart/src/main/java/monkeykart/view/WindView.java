package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import jme3tools.optimize.GeometryBatchFactory;
import monkeykart.race.Race;
import monkeykart.race.Wind;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;

/** Shows where the wind blows to: streamers on poles, lines in the air over open roads, petals, clouds, and the bells. */
final class WindView {

    private static final int PETALS = 60;
    private static final float FALL_SPEED = 0.55f;
    /** Metres a second. */
    private static final float SPEED = 17f;
    private static final float POLE = 6.95f;
    private static final float POLES_APART = 26f;
    private static final ColorRGBA[] CLOTHS = {new ColorRGBA(0.62f, 0.05f, 0.035f, 1f), new ColorRGBA(0.03f, 0.24f, 0.32f, 1f),
        new ColorRGBA(0.85f, 0.42f, 0.04f, 1f), new ColorRGBA(0.10f, 0.28f, 0.08f, 1f)};

    /** The lines over one stretch of road. */
    private static final class Stretch {
        final Material material;
        /** Where the road goes in its middle. */
        final Vector3f along;
        float travel;

        Stretch(Material material, Vector3f along) {
            this.material = material;
            this.along = along;
        }
    }

    private final Race race;
    private final TrackView track;
    private final Weather petals;
    private final Material streamers;
    private final List<Stretch> stretches = new ArrayList<>();
    private final Vector3f wind = new Vector3f();
    private final Vector2f moved = new Vector2f();
    private float flutter;
    private float swing;

    WindView(AssetManager assets, Models models, Node world, Race race, TrackView track) {
        this.race = race;
        this.track = track;
        TrackDefinition definition = race.track().definition();
        Material petal = new Material(assets, "MatDefs/Snowfall.j3md");
        petal.setColor("Color", new ColorRGBA(0.95f, 0.55f, 0.62f, 0.95f));
        petal.setFloat("Size", 0.055f);
        petal.setBoolean("Petal", true);
        Blending.cover(petal);
        petals = new Weather("Petals", world, Weather.flakes(PETALS, 23L), petal, FALL_SPEED);

        streamers = new Material(assets, "MatDefs/Streamer.j3md");
        float[] sun = definition.theme.sunDirection;
        streamers.setVector3("SunDirection", new Vector3f(-sun[0], -sun[1], -sun[2]).normalizeLocal());
        float[] light = definition.theme.sunColor;
        streamers.setColor("SunColor", new ColorRGBA(light[0], light[1], light[2], 1f));
        float[] fog = definition.theme.fogColor;
        streamers.setColor("FogColor", new ColorRGBA(fog[0], fog[1], fog[2], 1f));
        streamers.setFloat("FogDensity", definition.theme.fogDensity);

        MeshData cloth = new MeshData();
        Node poles = new Node("Poles");
        Spatial pole = models.load("Models/Scenery/StreamerPole.glb");
        TrackView.fogAll(pole, definition.theme);
        Random random = new Random(5L);
        for (TrackDefinition.Range range : definition.wind.open) {
            float from = race.track().at(0, range.from);
            raise(cloth, poles, pole, from, (range.to - range.from) * race.track().length(), random);
            addLines(assets, world, from, (range.to - range.from) * race.track().length(), random);
        }
        for (int road = 1; road <= race.track().sideRoadCount(); road++) {
            if (definition.sideRoads.get(road - 1).windy) {
                float length = race.track().sideRoadLength(road - 1);
                raise(cloth, poles, pole, race.track().at(road, 0f), length, random);
                addLines(assets, world, race.track().at(road, 0f), length, random);
            }
        }
        GeometryBatchFactory.optimize(poles);
        poles.setShadowMode(ShadowMode.CastAndReceive);
        world.attachChild(poles);
        Mesh mesh = cloth.build(false);
        // The shader moves them away from their poles.
        BoundingBox tops = (BoundingBox) mesh.getBound();
        mesh.setBound(new BoundingBox(tops.getCenter(), tops.getXExtent() + 6f, tops.getYExtent() + 6f, tops.getZExtent() + 6f));
        Geometry flags = new Geometry("Streamers", mesh);
        flags.setMaterial(streamers);
        flags.setShadowMode(ShadowMode.Off);
        world.attachChild(flags);
    }

    /** Puts poles beside a stretch of road, on both sides in turn. */
    private void raise(MeshData cloth, Node poles, Spatial pole, float from, float length, Random random) {
        Track road = race.track();
        Vector3f position = new Vector3f();
        int count = Math.max(2, Math.round(length / POLES_APART));
        for (int i = 0; i < count; i++) {
            float d = road.wrap(from + (i + 0.5f) * length / count);
            int side = i % 2 == 0 ? 1 : -1;
            road.point(d, side * (road.barrier(d) + 1.3f), position);
            if (road.otherRoadAt(position, d, 1f) >= 0) {
                side = -side;
                road.point(d, side * (road.barrier(d) + 1.3f), position);
                if (road.otherRoadAt(position, d, 1f) >= 0) {
                    continue;
                }
            }
            position.y = road.roadHeight(d, side * road.barrier(d)) - 0.2f;
            Spatial copy = pole.clone(false);
            copy.setLocalTranslation(position);
            poles.attachChild(copy);
            addStreamer(cloth, position.add(0f, POLE, 0f), 4.6f + random.nextFloat(), CLOTHS[i % CLOTHS.length], random.nextFloat());
        }
    }

    private static void addStreamer(MeshData cloth, Vector3f top, float length, ColorRGBA color, float own) {
        int rings = 14;
        int sides = 10;
        Vector3f values = new Vector3f();
        int first = 0;
        for (int r = 0; r <= rings; r++) {
            for (int s = 0; s <= sides; s++) {
                values.set(r / (float) rings, s * FastMath.TWO_PI / sides, own);
                int v = cloth.vertex(top, values, length, 0.42f);
                cloth.color(color.r, color.g, color.b, 1f);
                if (r == 0 && s == 0) {
                    first = v;
                }
                if (r > 0 && s > 0) {
                    int i = first + r * (sides + 1) + s;
                    cloth.quad(i - sides - 2, i - sides - 1, i, i - 1);
                }
            }
        }
    }

    /** Lays thin ribbons over a stretch of road, on which the lines fly. */
    private void addLines(AssetManager assets, Node world, float from, float length, Random random) {
        Track road = race.track();
        MeshData data = new MeshData();
        Vector3f position = new Vector3f();
        Vector3f values = new Vector3f();
        int lanes = 22;
        int steps = Math.max(4, Math.round(length / 3f));
        for (int lane = 0; lane < lanes; lane++) {
            float side = (lane + 0.2f + 0.6f * random.nextFloat()) / lanes * 2f - 1f;
            float height = 0.5f + 3.6f * random.nextFloat() * random.nextFloat() + (Math.abs(side) > 0.7f ? 0.8f : 0f);
            float own = random.nextFloat();
            int last = -1;
            for (int i = 0; i <= steps; i++) {
                float s = i * length / steps;
                float d = road.wrap(from + s);
                float reach = road.barrier(d) + 2f;
                float open = FastMath.clamp(Math.min(s, length - s) / 14f, 0f, 1f);
                values.set(own, open, 0f);
                int v = 0;
                for (int k = 0; k < 2; k++) {
                    // They are tilted in different ways, so that some are seen well from everywhere.
                    float across = side * reach + (k - 0.5f) * 0.17f * FastMath.cos(own * 30f);
                    road.point(d, across, position);
                    position.y = road.roadHeight(d, FastMath.clamp(across, -reach + 2f, reach - 2f)) + height + (k - 0.5f) * 0.17f * FastMath.sin(own * 30f)
                            + 0.35f * FastMath.sin(s * 0.13f + own * 9f);
                    v = data.vertex(position, values, s, k);
                }
                if (last >= 0) {
                    data.quad(last - 1, last, v, v - 1);
                }
                last = v;
            }
        }
        Material material = Blending.own(new Material(assets, "MatDefs/WindStreak.j3md"));
        Geometry lines = new Geometry("Wind", data.build(false));
        lines.setMaterial(material);
        lines.setQueueBucket(Bucket.Transparent);
        lines.setShadowMode(ShadowMode.Off);
        world.attachChild(lines);
        stretches.add(new Stretch(material, road.direction(road.wrap(from + length / 2f), new Vector3f())));
    }

    /** @param cameras where the pictures are taken from */
    void surround(float tpf, List<Vector3f> cameras) {
        Wind source = race.wind();
        source.at(race.beat(), wind);
        float strength = source.strength();
        moved.addLocal(wind.x * strength * 2.2f * tpf, wind.z * strength * 2.2f * tpf);
        track.moveClouds(moved);
        flutter = (flutter + tpf * (4f + 7f * wind.length() * strength)) % 1000f;
        streamers.setVector2("Wind", new Vector2f(wind.x, wind.z));
        streamers.setFloat("Flutter", flutter);
        for (Stretch stretch : stretches) {
            float way = FastMath.clamp(1.4f * (wind.x * stretch.along.x + wind.z * stretch.along.z), -1f, 1f);
            stretch.travel += way * SPEED * strength * tpf;
            stretch.material.setFloat("Travel", stretch.travel);
            stretch.material.setFloat("Way", way);
            stretch.material.setFloat("Strength", 0.9f * strength);
        }
        petals.blow(wind.x * strength * 4.5f * tpf, wind.z * strength * 4.5f * tpf);
        petals.update(tpf, cameras);
        // They swing once in two beats, and rest slowly afterwards.
        float wanted = source.isRinging(race.beat()) ? 1f : 0f;
        swing += (wanted - swing) * Math.min(1f, tpf * (wanted > swing ? 5f : 0.8f));
        track.swingBells(0.5f * swing * FastMath.sin(race.beat() * FastMath.PI));
    }
}
