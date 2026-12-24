package monkeykart.view;

import com.jme3.anim.AnimComposer;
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
import java.util.ArrayList;
import java.util.List;
import monkeykart.race.Hoop;
import monkeykart.race.Kart;
import monkeykart.race.Race;
import monkeykart.race.RaceEvent;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;
import org.jmonkeyengine.games.shared.monkey.Cast;

/** The burning hoops, the lights that sweep through the tent and the giant Baron in its ring, who watches the leader. */
final class CircusView {

    /** Metres between two flames of a hoop. */
    private static final float FLAMES_APART = 0.75f;
    private static final float ROPE = 34f;
    /** Seconds of a gesture before he goes back to waiting. */
    private static final float GESTURE = 3.2f;
    private static final float BEAM_LENGTH = 62f;
    private static final float BEAM_RADIUS = 7.5f;
    private static final ColorRGBA[] LIGHTS = {new ColorRGBA(1f, 0.80f, 0.50f, 1f), new ColorRGBA(1f, 0.36f, 0.26f, 1f),
        new ColorRGBA(0.55f, 0.72f, 1f, 1f)};

    private final Race race;
    private final List<Spatial> beams = new ArrayList<>();
    /** Movements of the Baron. */
    static final String IDLE = "Idle";
    static final String LAUGH = "Laugh";
    static final String CHEER = "Victory";
    static final String WAVE = "Wave";

    private final Quaternion turn = new Quaternion();
    private final Vector3f towards = new Vector3f();
    /** Null on a track without him. */
    private final Spatial master;
    private final AnimComposer gestures;
    private String gesture = "";
    private float gestureTime;
    private float yaw;
    private float time;

    CircusView(AssetManager assets, Models models, Node world, Race race, TrackView track) {
        this.race = race;
        TrackDefinition definition = race.track().definition();
        buildHoops(assets, models, world, track);
        TrackDefinition.Landmark place = definition.ringMaster;
        master = place == null ? null : Cast.load(assets).get("BaronMandrill").loadModel(assets);
        gestures = master == null ? null : KartView.findComposer(master);
        if (master != null) {
            master.setLocalTranslation(place.x, place.y, place.z);
            master.setLocalScale(place.scale);
            master.setShadowMode(ShadowMode.CastAndReceive);
            TrackView.fogAll(master, definition.theme);
            world.attachChild(master);
            play(IDLE, 0f);
        }
        int count = 0;
        for (TrackDefinition.Landmark landmark : definition.landmarks) {
            if (landmark.model.endsWith("TentMast.glb")) {
                for (int i = 0; i < 2; i++) {
                    Spatial beam = beam(assets, LIGHTS[count % LIGHTS.length]);
                    beam.setLocalTranslation(landmark.x, landmark.y + 48f * landmark.scale, landmark.z);
                    world.attachChild(beam);
                    beams.add(beam);
                    count++;
                }
            }
        }
        update(0f);
    }

    private void buildHoops(AssetManager assets, Models models, Node world, TrackView view) {
        Track track = race.track();
        TrackDefinition.Theme theme = track.definition().theme;
        Spatial model = models.load("Models/Scenery/FireHoop.glb");
        TrackView.fogAll(model, theme);
        model.setShadowMode(ShadowMode.Cast);
        MeshData flames = new MeshData();
        MeshData ropes = new MeshData();
        for (Hoop hoop : race.hoops()) {
            Vector3f middle = track.point(hoop.distance, hoop.side, new Vector3f());
            middle.y = track.roadHeight(hoop.distance, hoop.side) + hoop.height;
            Vector3f along = track.direction(hoop.distance, new Vector3f());
            Vector3f right = new Vector3f(-along.z, 0f, along.x);
            Spatial ring = model.clone(false);
            ring.setLocalTranslation(middle);
            ring.setLocalRotation(new Quaternion().lookAt(along.negate(), Vector3f.UNIT_Y));
            ring.setLocalScale(hoop.radius);
            world.attachChild(ring);

            TrackDefinition.Lamp fire = new TrackDefinition.Lamp();
            fire.flame = 1.7f;
            fire.flameFoot = 0f;
            int count = Math.round(FastMath.TWO_PI * hoop.radius / FLAMES_APART);
            for (int i = 0; i < count; i++) {
                float angle = FastMath.TWO_PI * i / count;
                Vector3f foot = middle.add(right.mult(1.05f * hoop.radius * FastMath.sin(angle)))
                        .addLocal(0f, 1.05f * hoop.radius * FastMath.cos(angle) - 0.12f, 0f);
                TrackView.addFlame(flames, fire, foot);
            }
            for (int side = -1; side <= 1; side += 2) {
                Vector3f knot = middle.add(right.mult(side * 0.74f * hoop.radius)).addLocal(0f, 0.8f * hoop.radius, 0f);
                addRope(ropes, knot, right, along);
            }
            TrackDefinition.Lamp glow = new TrackDefinition.Lamp();
            glow.height = 0f;
            glow.radius = 13f;
            glow.brightness = 22f;
            view.addLamp(glow, middle);
        }
        if (flames.isEmpty()) {
            return;
        }
        Geometry fire = new Geometry("Hoop flames", flames.build(false));
        fire.setMaterial(Blending.load(assets, "Materials/Flame.j3m"));
        fire.setShadowMode(ShadowMode.Off);
        fire.setQueueBucket(Bucket.Transparent);
        world.attachChild(fire);
        Geometry lines = new Geometry("Hoop ropes", ropes.build(false));
        Material rope = Blending.load(assets, "Materials/Rope.j3m");
        TrackView.fog(rope, theme);
        lines.setMaterial(rope);
        lines.setShadowMode(ShadowMode.Off);
        world.attachChild(lines);
    }

    /** A rope that goes up into the dark, with four sides. */
    private static void addRope(MeshData data, Vector3f knot, Vector3f right, Vector3f along) {
        float thick = 0.05f;
        for (int i = 0; i < 4; i++) {
            float a = i * FastMath.HALF_PI;
            Vector3f out = right.mult(FastMath.cos(a)).addLocal(along.mult(FastMath.sin(a)));
            Vector3f across = right.mult(-FastMath.sin(a)).addLocal(along.mult(FastMath.cos(a))).multLocal(thick);
            Vector3f low = knot.add(out.mult(thick));
            Vector3f high = low.add(0f, ROPE, 0f);
            data.quad(data.vertex(low.subtract(across), out, 0f, 0f), data.vertex(low.add(across), out, 1f, 0f),
                    data.vertex(high.add(across), out, 1f, ROPE), data.vertex(high.subtract(across), out, 0f, ROPE));
        }
    }

    /** A cone of light that points along +Z. */
    private static Spatial beam(AssetManager assets, ColorRGBA color) {
        MeshData data = new MeshData();
        int parts = 28;
        for (int i = 0; i <= parts; i++) {
            float a = FastMath.TWO_PI * i / parts;
            Vector3f out = new Vector3f(FastMath.cos(a), FastMath.sin(a), -BEAM_RADIUS / BEAM_LENGTH).normalizeLocal();
            Vector3f edge = new Vector3f(FastMath.cos(a), FastMath.sin(a), 0f);
            int near = data.vertex(edge.mult(0.5f), out, i / (float) parts, 0f);
            int far = data.vertex(edge.mult(BEAM_RADIUS).addLocal(0f, 0f, BEAM_LENGTH), out, i / (float) parts, 1f);
            if (i > 0) {
                data.quad(near - 2, far - 2, far, near);
            }
        }
        Geometry beam = new Geometry("Beam", data.build(false));
        Material material = Blending.own(new Material(assets, "MatDefs/Beam.j3md"));
        material.setColor("Color", color);
        beam.setMaterial(material);
        beam.setShadowMode(ShadowMode.Off);
        beam.setQueueBucket(Bucket.Transparent);
        return beam;
    }

    void handle(RaceEvent event) {
        switch (event.type) {
            case STAGE:
                play(CHEER, GESTURE);
                break;
            case HOOP:
                play(WAVE, GESTURE);
                break;
            case SPIN_OUT:
            case FELL:
                if (gestureTime <= 0f) {
                    play(LAUGH, 1.8f);
                }
                break;
            default:
                break;
        }
    }

    private void play(String name, float seconds) {
        gestureTime = seconds;
        if (gestures != null && !gesture.equals(name)) {
            gesture = name;
            gestures.setCurrentAction(name);
        }
    }

    void update(float tpf) {
        time += tpf;
        for (int i = 0; i < beams.size(); i++) {
            // Each goes its own way, all of them slowly.
            float around = 0.21f * time * (i % 2 == 0 ? 1f : -1f) + 2.4f * i;
            float down = 0.95f + 0.22f * FastMath.sin(0.37f * time + 1.7f * i);
            beams.get(i).setLocalRotation(turn.fromAngles(down, around, 0f));
        }
        if (master == null) {
            return;
        }
        gestureTime -= tpf;
        if (gestureTime <= 0f) {
            play(IDLE, 0f);
        }
        Kart leader = race.standings().get(0);
        towards.set(leader.position).subtractLocal(master.getLocalTranslation());
        float wanted = FastMath.atan2(towards.x, towards.z);
        float missing = FastMath.normalize(wanted - yaw, -FastMath.PI, FastMath.PI);
        yaw = tpf <= 0f ? wanted : yaw + missing * (1f - FastMath.exp(-1.6f * tpf));
        master.setLocalRotation(turn.fromAngles(0f, yaw, 0f));
    }
}
