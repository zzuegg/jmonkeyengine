package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.effect.ParticleEmitter;
import com.jme3.material.Material;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.shape.Torus;
import monkeykart.race.Bomb;
import monkeykart.race.Crab;
import monkeykart.race.Creature;
import monkeykart.race.Pendulum;
import monkeykart.race.Race;
import monkeykart.race.SkyLantern;
import monkeykart.race.Snapvine;
import monkeykart.race.Snowball;
import monkeykart.race.Totem;
import monkeykart.race.Toucan;
import monkeykart.track.Track;

/** Shows a creature on the track and moves its parts. The models are those of the platformer, but larger. */
abstract class CreatureView {

    final Node node = new Node("Creature");
    final Node model;
    final Quaternion turn = new Quaternion();

    private CreatureView(AssetManager assets, String name, float size) {
        model = (Node) assets.loadModel("Models/Creatures/" + name + ".gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        model.scale(size);
        node.attachChild(model);
    }

    /** For creatures that are made for this game only. */
    private CreatureView(Spatial model) {
        this.model = new Node("Model");
        this.model.attachChild(model);
        this.model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(this.model);
    }

    static CreatureView create(AssetManager assets, Creature creature, Track track) {
        if (creature instanceof Crab) {
            return new CrabView(assets, (Crab) creature);
        }
        if (creature instanceof Snapvine) {
            return new SnapvineView(assets, (Snapvine) creature);
        }
        if (creature instanceof Pendulum) {
            return new PendulumView(assets, (Pendulum) creature, track);
        }
        if (creature instanceof Snowball) {
            return new SnowballView(assets, (Snowball) creature, track);
        }
        if (creature instanceof Bomb) {
            return new BombView(assets, (Bomb) creature, track);
        }
        if (creature instanceof SkyLantern) {
            return new SkyLanternView(assets, (SkyLantern) creature, track);
        }
        if (creature instanceof Totem) {
            return new TotemView(assets, (Totem) creature);
        }
        return new ToucanView(assets, (Toucan) creature);
    }

    /** @param ahead seconds that the picture is ahead of the last step of the race */
    abstract void update(Race race, float tpf, float time, float ahead, float timeAhead);

    private static final class CrabView extends CreatureView {
        private static final float SIZE = 2.1f;

        private final Crab crab;
        private final Spatial body;
        private final Vector3f bodyRest;
        private final Spatial[] legs = new Spatial[6];
        private final Spatial[] claws = new Spatial[2];
        private final Spatial[] jaws = new Spatial[2];
        private float threat;

        CrabView(AssetManager assets, Crab crab) {
            super(assets, "Crab/Crab", SIZE);
            this.crab = crab;
            body = model.getChild("Body");
            bodyRest = body.getLocalTranslation().clone();
            for (int s = 0; s < 2; s++) {
                String side = s == 0 ? "L" : "R";
                claws[s] = model.getChild("Claw" + side);
                jaws[s] = model.getChild("Claw" + side + "Jaw");
                for (int i = 0; i < 3; i++) {
                    legs[s * 3 + i] = model.getChild("Leg" + side + i);
                }
            }
        }

        @Override
        void update(Race race, float tpf, float time, float ahead, float timeAhead) {
            boolean flying = crab.flying >= 0f;
            node.setCullHint(crab.isOut(race) && crab.flying < 2.5f ? CullHint.Inherit : CullHint.Always);
            node.setLocalTranslation(crab.position(ahead, new Vector3f()));
            node.setLocalRotation(turn.fromAngles(flying ? crab.flying * 13f : 0f, crab.yaw,
                    flying ? crab.flying * 5f : 0f));
            float pace = crab.walked * 5f;
            for (int i = 0; i < 6; i++) {
                float phase = (flying ? time * 30f : pace) + i * 2.1f;
                legs[i].setLocalRotation(new Quaternion().fromAngles(0f, 0.35f * FastMath.sin(phase),
                        (i < 3 ? 1f : -1f) * 0.28f * Math.max(0f, FastMath.cos(phase))));
            }
            body.setLocalTranslation(bodyRest.x, bodyRest.y + 0.025f * FastMath.sin(pace * 2f), bodyRest.z);
            body.setLocalRotation(new Quaternion().fromAngles(-0.12f * threat, 0f, 0.07f * FastMath.sin(pace)));
            threat += ((crab.pause > 0f || flying ? 1f : 0f) - threat) * Math.min(1f, tpf * 12f);
            for (int s = 0; s < 2; s++) {
                float raise = -0.1f + 0.07f * FastMath.sin(time * 2f + s)
                        - threat * (0.8f - 0.2f * FastMath.sin(time * 14f + s));
                claws[s].setLocalRotation(new Quaternion().fromAngles(raise, s == 0 ? -0.25f : 0.25f, 0f));
                float snap = 0.12f + threat * (0.25f + 0.35f * FastMath.sin(time * 22f + s * 2f));
                jaws[s].setLocalRotation(new Quaternion().fromAngles(snap, 0f, 0f));
            }
        }
    }

    private static final class SnapvineView extends CreatureView {
        private static final float SIZE = 2.3f;
        private static final int SEGMENTS = 8;

        private final Snapvine vine;
        private final Spatial bud;
        private final Spatial upper;
        private final Spatial lower;
        private final Spatial[] stem = new Spatial[SEGMENTS];
        /** All of these are relative to the root, in the size of the model. */
        private final Vector3f head = new Vector3f(0f, 1.3f, 0f);
        private final Vector3f wanted = new Vector3f();
        private float facing;
        private float jaw;

        SnapvineView(AssetManager assets, Snapvine vine) {
            super(assets, "Snapvine/Snapvine", SIZE);
            this.vine = vine;
            facing = vine.yaw;
            bud = model.getChild("Head");
            upper = model.getChild("Upper");
            lower = model.getChild("Lower");
            Spatial piece = model.getChild("Stem");
            Node parent = piece.getParent();
            for (int i = 0; i < SEGMENTS; i++) {
                stem[i] = i == 0 ? piece : piece.clone();
                parent.attachChild(stem[i]);
            }
            node.setLocalTranslation(vine.position);
        }

        @Override
        void update(Race race, float tpf, float time, float ahead, float timeAhead) {
            node.setCullHint(vine.isOut(race) ? CullHint.Inherit : CullHint.Always);
            facing += FastMath.normalize(vine.yaw - facing, -FastMath.PI, FastMath.PI) * Math.min(1f, tpf * 14f);
            float x = FastMath.sin(facing);
            float z = FastMath.cos(facing);
            boolean out = vine.mood == Snapvine.Mood.BITE || vine.mood == Snapvine.Mood.DAZED;
            float open = 0.12f + 0.1f * FastMath.sin(time * 3f);
            float nod = 0.15f + 0.1f * FastMath.sin(time * 2f);
            float stiff = 9f;
            if (out) {
                wanted.set(vine.target).subtractLocal(vine.position).divideLocal(SIZE);
                wanted.y += 0.3f;
                stiff = vine.mood == Snapvine.Mood.BITE ? 32f : 9f;
                open = vine.mood == Snapvine.Mood.BITE && vine.moodTime < 0.08f ? 0.95f : 0.08f;
                nod = vine.mood == Snapvine.Mood.BITE ? 0.5f : 0.25f;
            } else if (vine.mood == Snapvine.Mood.AIM) {
                float back = Math.min(1f, vine.moodTime / Snapvine.AIM_TIME * 1.6f);
                wanted.set(x * -0.8f * back, 1.6f, z * -0.8f * back);
                stiff = 14f;
                open = 0.95f;
                nod = -0.6f;
            } else {
                wanted.set(x * 0.55f + 0.18f * FastMath.sin(time * 1.1f), 1.35f + 0.1f * FastMath.sin(time * 1.7f),
                        z * 0.55f + 0.18f * FastMath.cos(time * 0.9f));
            }
            head.interpolateLocal(wanted, 1f - FastMath.exp(-stiff * tpf));
            jaw += (open - jaw) * Math.min(1f, tpf * 30f);

            // The stem leaves the ground upwards and reaches the head from behind.
            Vector3f back = head.add(-x * 0.5f, out ? 0.7f : 0.05f, -z * 0.5f);
            Vector3f low = new Vector3f(-x * 0.25f, 0.8f, -z * 0.25f);
            Vector3f from = new Vector3f();
            for (int i = 0; i < SEGMENTS; i++) {
                float t = (i + 1f) / SEGMENTS;
                float u = 1f - t;
                Vector3f to = low.mult(3f * u * u * t).addLocal(back.mult(3f * u * t * t)).addLocal(head.mult(t * t * t));
                Vector3f way = to.subtract(from);
                float length = Math.max(0.01f, way.length());
                float thick = 1.15f - 0.45f * i / SEGMENTS;
                stem[i].setLocalTranslation(from);
                stem[i].setLocalRotation(new Quaternion().lookAt(way,
                        Math.abs(way.y) > 0.9f * length ? Vector3f.UNIT_X : Vector3f.UNIT_Y));
                stem[i].setLocalScale(thick, thick, length * 1.12f);
                from = to;
            }
            bud.setLocalTranslation(head);
            bud.setLocalRotation(new Quaternion().fromAngles(nod, facing,
                    vine.mood == Snapvine.Mood.DAZED ? 0.12f * FastMath.sin(time * 9f) : 0f));
            upper.setLocalRotation(new Quaternion().fromAngles(-jaw, 0f, 0f));
            lower.setLocalRotation(new Quaternion().fromAngles(jaw * 0.7f, 0f, 0f));
        }
    }

    /** A warning on the road. */
    static Geometry ring(AssetManager assets) {
        Geometry ring = new Geometry("Mark", new Torus(28, 5, 0.09f, 1f));
        Material material = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", new ColorRGBA(1f, 0.28f, 0.02f, 1f));
        material.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
        ring.setMaterial(material);
        ring.setShadowMode(ShadowMode.Off);
        return ring;
    }

    /** Lays a ring flat on the road. */
    static void lay(Spatial ring, Vector3f place, Vector3f normal) {
        ring.setLocalTranslation(place.x, place.y + 0.08f, place.z);
        Quaternion tilt = new Quaternion();
        Vector3f axis = Vector3f.UNIT_Y.cross(normal);
        if (axis.lengthSquared() > 1e-6f) {
            tilt.fromAngleAxis(FastMath.acos(FastMath.clamp(normal.y, -1f, 1f)), axis);
        }
        ring.setLocalRotation(tilt.mult(new Quaternion().fromAngles(-FastMath.HALF_PI, 0f, 0f)));
    }

    /** Hangs from a gate that spans the road. */
    private static final class PendulumView extends CreatureView {
        private final Pendulum pendulum;

        PendulumView(AssetManager assets, Pendulum pendulum, Track track) {
            super(new Models(assets).load("Models/Scenery/Pendulum.glb"));
            this.pendulum = pendulum;
            Spatial frame = new Models(assets).load("Models/Scenery/PendulumFrame.glb");
            frame.setLocalTranslation(0f, -pendulum.pivot.y + track.roadHeight(pendulum.distance(), 0f), 0f);
            frame.setLocalScale((track.barrier(pendulum.distance()) + 1.2f) / 9.9f, 1f, 1f);
            frame.setShadowMode(ShadowMode.CastAndReceive);
            node.attachChild(frame);
            node.setLocalTranslation(pendulum.pivot);
            node.setLocalRotation(turn.fromAngles(0f, pendulum.yaw, 0f).clone());
            TrackView.fogAll(node, track.definition().theme);
        }

        @Override
        void update(Race race, float tpf, float time, float ahead, float timeAhead) {
            // To the right of the road is -X here.
            model.setLocalRotation(turn.fromAngles(0f, 0f, -pendulum.angle(race, timeAhead)));
        }
    }

    private static final class SnowballView extends CreatureView {
        private final Snowball ball;
        private final Quaternion rolled = new Quaternion();
        private final Vector3f axis = new Vector3f();
        private float before;

        SnowballView(AssetManager assets, Snowball ball, Track track) {
            super(new Models(assets).load(track.definition().snow ? "Models/Scenery/Snowball.glb" : "Models/Scenery/CircusBall.glb"));
            this.ball = ball;
            before = ball.rolled;
            TrackView.fogAll(node, track.definition().theme);
        }

        @Override
        void update(Race race, float tpf, float time, float ahead, float timeAhead) {
            node.setCullHint(ball.isOut(race) && ball.broken < 0f ? CullHint.Inherit : CullHint.Always);
            Vector3f place = ball.position(ahead, new Vector3f());
            place.y += ball.radius * 0.93f;
            node.setLocalTranslation(place);
            node.setLocalScale(ball.radius);
            Vector3f way = ball.velocity();
            if (ball.rolled > before && way.x * way.x + way.z * way.z > 0.01f) {
                axis.set(way.z, 0f, -way.x).normalizeLocal();
                rolled.set(turn.fromAngleNormalAxis((ball.rolled - before) / ball.radius, axis).mult(rolled)).normalizeLocal();
                model.setLocalRotation(rolled);
            }
            before = ball.rolled;
        }
    }

    private static final class BombView extends CreatureView {
        private static final float SIZE = 1.25f;

        private final Bomb bomb;
        private final Geometry ring;
        private final ParticleEmitter trail;

        BombView(AssetManager assets, Bomb bomb, Track track) {
            super(new Models(assets).load("Models/Scenery/Bomb.glb"));
            this.bomb = bomb;
            ring = ring(assets);
            node.attachChild(ring);
            trail = new Effects(assets).trail();
            node.attachChild(trail);
            TrackView.fogAll(model, track.definition().theme);
        }

        @Override
        void update(Race race, float tpf, float time, float ahead, float timeAhead) {
            boolean isOut = bomb.isOut(race);
            // It breaks into small pieces before it is gone.
            float lying = (Bomb.BEATS - bomb.until) / Bomb.LYING;
            boolean isThere = isOut && (bomb.isFalling() || lying < 1f);
            node.setCullHint(isOut ? CullHint.Inherit : CullHint.Always);
            model.setCullHint(isThere ? CullHint.Inherit : CullHint.Always);
            float size = SIZE * (lying < 1f ? Math.min(1f, 3f * (1f - lying)) : 1f);
            model.setLocalScale(Math.max(0.01f, size));
            Vector3f place = bomb.position(race, timeAhead, new Vector3f());
            place.y += 0.55f * size;
            model.setLocalTranslation(place);
            float turned = bomb.isFalling() ? bomb.until * 4f : 0f;
            model.setLocalRotation(turn.fromAngles(turned, turned * 0.6f, 0f));
            trail.setLocalTranslation(place);
            trail.setParticlesPerSec(isOut && bomb.isFalling() ? 60f : 0f);
            boolean warns = isOut && bomb.until < Bomb.WARNING;
            ring.setCullHint(warns ? CullHint.Inherit : CullHint.Always);
            if (warns) {
                float wide = Bomb.SHOCK_REACH * (1f + 0.35f * bomb.until / Bomb.WARNING);
                ring.setLocalScale(wide, wide, wide);
                lay(ring, bomb.mark, bomb.markNormal);
            }
        }
    }

    private static final class TotemView extends CreatureView {
        private static final float SIZE = 1.7f;

        private final Totem totem;
        private final Geometry ring;
        private float squash;
        private float fallen;

        TotemView(AssetManager assets, Totem totem) {
            super(assets, "Totem/Totem", SIZE);
            this.totem = totem;
            // Weathered stone would be too bright beside a road in the evening sun.
            Models.own(model, "Totem0").setColor("BaseColor", new ColorRGBA(0.42f, 0.33f, 0.27f, 1f));
            Material eyes = Models.own(model, "Totem1");
            eyes.setColor("BaseColor", ColorRGBA.Black);
            eyes.setColor("Emissive", new ColorRGBA(1f, 0.3f, 0.02f, 1f));
            eyes.setFloat("EmissiveIntensity", 1.6f);
            ring = ring(assets);
            node.attachChild(ring);
        }

        @Override
        void update(Race race, float tpf, float time, float ahead, float timeAhead) {
            node.setCullHint(totem.isOut(race) && !totem.away ? CullHint.Inherit : CullHint.Always);
            boolean down = totem.down >= 0f;
            float t = totem.phase / Totem.STANDING;
            // Crouches before the jump, stretches in the air and gives way at the landing.
            float wanted = 0f;
            if (!down && t < 1f) {
                wanted = t < 0.3f ? -0.28f * FastMath.sin(t / 0.3f * FastMath.PI)
                        : -0.22f * FastMath.clamp((t - 0.6f) / 0.4f, 0f, 1f);
            } else if (!down) {
                wanted = 0.12f;
            }
            squash += (wanted - squash) * Math.min(1f, tpf * 28f);
            fallen += ((down ? 1f : 0f) - fallen) * Math.min(1f, tpf * (down ? 7f : 12f));
            model.setLocalTranslation(totem.position);
            float wide = 1f - squash * 0.5f;
            model.setLocalScale(SIZE * wide, SIZE * (1f + squash), SIZE * wide);
            float sway = totem.isHopping() ? 0.10f * FastMath.sin((t - 1f) * FastMath.TWO_PI) : 0f;
            model.setLocalRotation(turn.fromAngles(-1.45f * fallen, totem.yaw, sway));
            boolean warns = !down && totem.phase > 0.3f;
            ring.setCullHint(warns ? CullHint.Inherit : CullHint.Always);
            if (warns) {
                float size = Totem.SHOCK_REACH * (1.3f - 0.3f * (totem.phase - 0.3f) / 0.7f);
                ring.setLocalScale(size, size, size);
                lay(ring, totem.mark, totem.markNormal);
            }
        }
    }

    private static final class SkyLanternView extends CreatureView {
        private static final float SIZE = 1.45f;

        private final SkyLantern lantern;
        private final Material paper;

        SkyLanternView(AssetManager assets, SkyLantern lantern, Track track) {
            super(new Models(assets).load("Models/Scenery/SkyLantern.glb"));
            this.lantern = lantern;
            paper = Models.own(model, "LanternPaper");
            TrackView.fogAll(model, track.definition().theme);
        }

        @Override
        void update(Race race, float tpf, float time, float ahead, float timeAhead) {
            float shown = lantern.shown();
            node.setCullHint(lantern.isOut(race) && shown > 0.01f ? CullHint.Inherit : CullHint.Always);
            node.setLocalTranslation(lantern.position);
            node.setLocalScale(SIZE * Math.max(0.05f, shown));
            // It leans to where it is carried, and its flame flickers.
            Vector3f wind = race.wind().at(race.beat(), new Vector3f());
            turn.fromAngles(0.16f * wind.z + 0.05f * FastMath.sin(time * 1.7f + lantern.yaw), 0f,
                    -0.16f * wind.x + 0.05f * FastMath.cos(time * 1.3f + lantern.yaw));
            node.setLocalRotation(turn.multLocal(new Quaternion().fromAngles(0f, lantern.yaw, 0f)));
            paper.setFloat("EmissiveIntensity", 0.85f + 0.12f * FastMath.sin(time * 9f + lantern.yaw * 5f));
        }
    }

    private static final class ToucanView extends CreatureView {
        private static final float SIZE = 2.4f;

        private final Toucan toucan;
        private final Spatial head;
        private final Spatial load;
        private final Spatial[] wings = new Spatial[2];
        private final Spatial gourd;
        private final Geometry ring;
        private float bank;
        private float lastYaw;

        ToucanView(AssetManager assets, Toucan toucan) {
            super(assets, "Toucan/Toucan", SIZE);
            this.toucan = toucan;
            head = model.getChild("Head");
            load = model.getChild("Load");
            wings[0] = model.getChild("WingL");
            wings[1] = model.getChild("WingR");
            // The gourd and its mark do not follow the bird.
            gourd = assets.loadModel("Models/Creatures/Toucan/Gourd.gltf");
            gourd.setShadowMode(ShadowMode.Cast);
            gourd.setLocalScale(SIZE);
            ring = ring(assets);
            node.attachChild(gourd);
            node.attachChild(ring);
        }

        @Override
        void update(Race race, float tpf, float time, float ahead, float timeAhead) {
            node.setCullHint(toucan.isOut(race) ? CullHint.Inherit : CullHint.Always);
            float turned = FastMath.normalize(toucan.yaw - lastYaw, -FastMath.PI, FastMath.PI);
            lastYaw = toucan.yaw;
            if (tpf > 0f) {
                bank += (FastMath.clamp(-turned / tpf * 0.4f, -0.7f, 0.7f) - bank) * Math.min(1f, tpf * 5f);
            }
            model.setLocalTranslation(toucan.position.add(toucan.velocity.mult(ahead)));
            float pace = FastMath.sqrt(FastMath.sqr(toucan.velocity.x) + FastMath.sqr(toucan.velocity.z));
            model.setLocalRotation(turn.fromAngles(0.06f + 0.012f * pace, toucan.yaw, bank));
            float beat = FastMath.sin(time * (8f + pace * 0.4f)) * 0.75f;
            wings[0].setLocalRotation(new Quaternion().fromAngles(0f, 0f, beat));
            wings[1].setLocalRotation(new Quaternion().fromAngles(0f, 0f, -beat));
            head.setLocalRotation(new Quaternion().fromAngles(0.2f, 0.2f * FastMath.sin(time * 1.1f), 0f));
            load.setLocalScale(FastMath.clamp(1.2f - toucan.reload, 0.01f, 1f));

            boolean falls = toucan.falling >= 0f;
            gourd.setCullHint(falls ? CullHint.Inherit : CullHint.Always);
            ring.setCullHint(falls ? CullHint.Inherit : CullHint.Always);
            if (falls) {
                gourd.setLocalTranslation(toucan.gourd.x, toucan.gourd.y - toucan.fallSpeed() * ahead, toucan.gourd.z);
                gourd.setLocalRotation(new Quaternion().fromAngles(toucan.falling * 5f, toucan.falling * 2f, 0f));
                // Closes in while the gourd comes down.
                float size = Toucan.GOURD_REACH * (1.5f - 0.5f * Math.min(1f, toucan.falling));
                ring.setLocalScale(size, size, size);
                lay(ring, toucan.mark,
                        race.track().normal(toucan.markPlace().distance, toucan.markPlace().side, new Vector3f()));
            }
        }
    }
}
