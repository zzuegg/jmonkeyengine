package org.jmonkeyengine.games.jaime.player;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.Armature;
import com.jme3.anim.ArmatureMask;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.graph.AnimationEventListener;
import com.jme3.anim.graph.AnimationGraphControl;
import com.jme3.anim.graph.BlendSpace1D;
import com.jme3.anim.graph.ClipNode;
import com.jme3.anim.graph.LayerNode;
import com.jme3.anim.graph.PoseNode;
import com.jme3.anim.graph.SpringNode;
import com.jme3.anim.graph.StateMachineNode;
import com.jme3.asset.AssetManager;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.jmonkeyengine.games.jaime.world.Hook;
import org.jmonkeyengine.games.jaime.world.Water;
import org.jmonkeyengine.games.shared.monkey.Fur;
import org.jmonkeyengine.games.shared.monkey.Prop;

/** Shows Jaime: picks the animation for what the body does, and adds leaning and a soft step up. */
public final class PlayerView {

    /** Distance covered by one animation cycle, in metres: the speed at which feet do not slip. */
    private static final float WALK_STRIDE = .26f / .60f;
    private static final float RUN_STRIDE = .45f / .36f;

    private static final List<String> LOOPING = List.of("Idle", "Climb", "ClimbIdle", "Swim", "Fall", "Crouch", "WallSlide",
            "PoundFall", "Swing");
    private static final String MOVE = "Move";
    /** How far in front of him a rope hangs that he holds. */
    private static final float HAND_DISTANCE = .17f;
    private static final Vector3f MIDDLE = new Vector3f(0, .55f, 0);
    private static final Map<Ability, String> MASKS = Map.of(Ability.CHEST_DRUM, "MaskGogo", Ability.ACORN_COPTER, "MaskPip",
            Ability.NOSE_BALLOON, "MaskLulu", Ability.STRIPE_RUSH, "MaskDash", Ability.QUICK_FIX, "MaskNanaOrang",
            Ability.TAIL_HOOK, "MaskKiki");

    private static final String WINGS = "LeafWings";

    private final Node node = new Node("Jaime");
    private final Node lean = new Node("Lean");
    private final Spatial model;
    private final StateMachineNode states = new StateMachineNode();
    private final AnimationGraphControl animation = new AnimationGraphControl(states);
    private final List<SpringNode> springs = new ArrayList<>();
    private final ClipNode walk = new ClipNode("Walk");
    private final ClipNode run = new ClipNode("Run");
    private final float walkLength;
    private final float runLength;
    private final Worn wings;
    private final Worn balloon;
    private final Worn cap;
    private final Map<Ability, Worn> masks = new EnumMap<>(Ability.class);
    private final Spatial rope;
    private final Spatial rotor;
    private float rotorSpeed;
    private float rotorAngle;
    private float size = 1;
    private float wobble;
    private boolean flap;
    private boolean riding;
    private String playing = "";
    private boolean finished;
    private final Vector3f shown = new Vector3f();
    private float smoothY;
    private float yaw;
    private float roll;
    private float pitch;
    private float floating;
    private final Quaternion lying = new Quaternion();
    private Move last;
    private float idleTime;
    private float blink;
    private Runnable onStep = () -> { };

    public PlayerView(AssetManager assets, Camera camera) {
        model = assets.loadModel("Models/Monkey/Monkey.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        AnimComposer composer = composer(model);
        composer.setEnabled(false);
        for (AnimClip clip : composer.getAnimClips()) {
            String name = clip.getName();
            if (!name.equals("Walk") && !name.equals("Run") && !name.startsWith("Kart")) {
                states.addState(name, name, LOOPING.contains(name) || name.endsWith("Loop") || name.endsWith("Glide")
                        || name.endsWith("_Swing") || name.contains("WallRun"));
            }
        }
        states.addState(MOVE, new BlendSpace1D("run").add(0, walk).add(1, run));
        walkLength = steps(composer.getAnimClip("Walk"));
        runLength = steps(composer.getAnimClip("Run"));
        animation.addListener(new AnimationEventListener() {
            @Override
            public void onAnimationEvent(AnimationGraphControl control, AnimClip clip, String event, float weight) {
                if (event.equals("step") && weight > .5f) {
                    onStep.run();
                }
            }

            @Override
            public void onClipFinished(AnimationGraphControl control, AnimClip clip) {
                finished |= clip.getName().equals(playing);
            }
        });
        animation.setRoot(body(composer));
        model.addControl(animation);
        model.addControl(new Fur(assets, camera));
        lean.attachChild(model);
        Map<String, Prop> props = Prop.load(assets);
        wings = new Worn(assets, props.get(WINGS));
        balloon = new Worn(assets, props.get("NoseBalloon"));
        cap = new Worn(assets, props.get("AcornCap"));
        rotor = ((Node) cap.model).getChild("Rotor");
        for (Ability a : MASKS.keySet()) {
            masks.put(a, new Worn(assets, props.get(MASKS.get(a)), "up"));
        }
        rope = props.get("Rope").loadModel(assets);
        rope.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(rope);
        node.attachChild(lean);
    }

    /** What his states do not decide: arms that carry something, and hair, scarf and tail that follow by themselves. */
    private PoseNode body(AnimComposer composer) {
        Armature armature = composer.getSpatial().getControl(SkinningControl.class).getArmature();
        ArmatureMask arms = new ArmatureMask();
        arms.addFromJoint(armature, "shoulder_L");
        arms.addFromJoint(armature, "shoulder_R");
        LayerNode carrying = new LayerNode(states, new ClipNode("Carry")).setMask(arms).setWeightParameter("carry").setFadeTime(.12f);
        SpringNode tail = new SpringNode(carrying, "tail2");
        SpringNode ears = new SpringNode(tail, "ear_L", "ear_R");
        ears.setFrequency(5);
        ears.setMaxAngle(.4f);
        SpringNode scarf = new SpringNode(ears, "scarf1_L", "scarf1_R");
        scarf.setFrequency(3);
        scarf.setDrag(.5f);
        scarf.setRadius(.015f);
        scarf.addCollider("chest", new Vector3f(0, -.03f, 0), new Vector3f(0, .06f, 0), .085f);
        springs.addAll(List.of(tail, ears, scarf));
        return scarf;
    }

    private static AnimComposer composer(Spatial model) {
        AnimComposer[] found = new AnimComposer[1];
        model.depthFirstTraversal(s -> {
            if (s.getControl(AnimComposer.class) != null) {
                found[0] = s.getControl(AnimComposer.class);
            }
        });
        return found[0];
    }

    /** Marks where the feet touch the ground, and returns the length of the clip. */
    private static float steps(AnimClip clip) {
        // the clips are shared by all copies of the model
        if (clip.getEventCount() == 0) {
            clip.addEvent(0, "step");
            clip.addEvent((float) clip.getLength() / 2, "step");
        }
        return (float) clip.getLength();
    }

    /** Starts a clip unless it is the one that is playing. */
    private void play(String name, float fade) {
        if (!playing.equals(name)) {
            restart(name, fade);
        }
    }

    private void restart(String name, float fade) {
        states.enter(name, playing.isEmpty() ? 0 : fade);
        playing = name;
        finished = false;
    }

    private void setSpeed(float speed) {
        ((ClipNode) states.getState(playing)).setSpeed(speed);
    }

    /** @param previous where the body was before its last step; the view is between the two */
    public void update(PlayerBody body, Vector3f previous, float previousYaw, float alpha, float tpf) {
        shown.interpolateLocal(previous, body.getPosition(), alpha);
        if (shown.distanceSquared(node.getLocalTranslation()) > 9) {
            smoothY = 0;
            springs.forEach(SpringNode::resetMotion);
        } else if (body.isGrounded() && Math.abs(body.getVelocity().y) < .01f) {
            // small steps appear at once in the simulation; the eye should see them rise
            float jump = shown.y - (node.getLocalTranslation().y - smoothY);
            float slope = body.horizontalSpeed() * tpf * 1.2f;
            float tiny = body.isTiny() ? body.getSize() : 1;
            if (Math.abs(jump) > slope + .02f * tiny && Math.abs(jump) < .4f * tiny) {
                smoothY -= jump;
            }
        }
        smoothY *= (float) Math.exp(-16 * tpf);
        node.setLocalTranslation(shown.x, shown.y + smoothY, shown.z);

        float wanted = previousYaw + FastMath.normalize(body.getFacing() - previousYaw, -FastMath.PI, FastMath.PI) * alpha;
        float turn = FastMath.normalize(wanted - yaw, -FastMath.PI, FastMath.PI);
        yaw = wanted;
        node.setLocalRotation(new Quaternion().fromAngleAxis(yaw, Vector3f.UNIT_Y));

        float speed = body.toOwnSpeed(body.horizontalSpeed());
        float rollTarget = 0;
        float pitchTarget = 0;
        if (body.getMove() == Move.GROUND && tpf > 0) {
            rollTarget = FastMath.clamp(-turn / tpf * speed * .012f, -.32f, .32f);
            // runs a little into the hill
            Vector3f n = body.getGroundNormal();
            pitchTarget = FastMath.clamp(-(n.x * FastMath.sin(yaw) + n.z * FastMath.cos(yaw)), -.5f, .5f) * -.25f;
        } else if (body.getMove() == Move.CLIMB && body.getVine() != null) {
            float x = body.getVine().getLeanX();
            float z = body.getVine().getLeanZ();
            pitchTarget = -FastMath.atan(x * FastMath.sin(yaw) + z * FastMath.cos(yaw));
            rollTarget = FastMath.atan(x * FastMath.cos(yaw) - z * FastMath.sin(yaw));
        }
        if (body.getMove() == Move.WINGS) {
            pitchTarget = -body.getFlyPitch();
            rollTarget = FastMath.clamp(-body.getFlyTurn() * .5f, -.9f, .9f);
        }
        if (body.getMove() == Move.WIND) {
            pitchTarget = -FastMath.atan2(body.getVelocity().y, body.horizontalSpeed() + 2) * .8f;
            rollTarget = tpf > 0 ? FastMath.clamp(-turn / tpf * .16f, -.6f, .6f) : 0;
        }
        Hook hook = body.getHook();
        if (hook != null) {
            // hangs along the rope
            Vector3f up = hook.position.subtract(body.getPosition()).normalizeLocal();
            pitchTarget = FastMath.atan2(up.x * FastMath.sin(yaw) + up.z * FastMath.cos(yaw), up.y);
            rollTarget = -FastMath.atan2(up.x * FastMath.cos(yaw) - up.z * FastMath.sin(yaw), up.y);
        }
        Vector3f wall = body.getRushWall();
        if (wall != null) {
            rollTarget = 0;                                    // the clip already leans away from the wall
        } else if (body.getMove() == Move.RUSH) {
            rollTarget = tpf > 0 ? FastMath.clamp(-turn / tpf * .12f, -.45f, .45f) : 0;
        }
        showRope(hook);
        showProps(body, tpf);
        float k = 1 - (float) Math.exp(-10 * tpf);
        roll += (rollTarget - roll) * k;
        pitch += (pitchTarget - pitch) * k;
        lean.setLocalRotation(new Quaternion().fromAngles(pitch, 0, roll));
        lieInWater(body, tpf);

        animate(body, speed, tpf);
        blink += tpf;
        boolean visible = !body.isSafe() || body.getMove() == Move.HURT || blink % .16f < .10f;
        model.setCullHint(visible ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
    }

    /** Turns him around his middle, so that his back points out of the water. */
    private void lieInWater(PlayerBody body, float tpf) {
        Water water = body.getWater();
        floating += ((water == null ? 0 : 1) - floating) * (1 - (float) Math.exp(-(water == null ? 12 : 9) * tpf));
        if (water != null) {
            Quaternion wanted = new Quaternion().lookAt(body.getHeading(), body.getWaterOut());
            wanted = node.getLocalRotation().inverse().multLocal(wanted);
            lying.slerp(wanted, 1 - (float) Math.exp(-9 * tpf));
        }
        if (floating < .01f) {
            lying.loadIdentity();
            lean.setLocalTranslation(0, 0, 0);
            return;
        }
        Quaternion r = lean.getLocalRotation().clone();
        r.slerp(lying, floating);
        lean.setLocalRotation(r);
        lean.setLocalTranslation(MIDDLE.subtract(r.mult(MIDDLE)));
    }

    /** Something on his body that has its own animation and can be hidden. */
    private final class Worn {
        private final Prop prop;
        private final Spatial model;
        private final AnimComposer clips;
        private String place;

        Worn(AssetManager assets, Prop prop) {
            this(assets, prop, "worn");
        }

        Worn(AssetManager assets, Prop prop, String place) {
            this.prop = prop;
            this.place = place;
            model = prop.attach(assets, PlayerView.this.model, "Jaime", place);
            model.setShadowMode(ShadowMode.CastAndReceive);
            clips = composer(model);
            show(false);
        }

        void show(boolean visible) {
            model.setCullHint(visible ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        }

        void play(String clip) {
            if (clips.getAction(clip) != clips.getCurrentAction()) {
                clips.setCurrentAction(clip);
            }
        }

        void put(String next) {
            if (!next.equals(place)) {
                place = next;
                prop.move(model, PlayerView.this.model, "Jaime", next);
            }
        }
    }

    private void showProps(PlayerBody body, float tpf) {
        Move move = body.getMove();
        size += (body.getSize() - size) * (1 - (float) Math.exp(-14 * tpf));
        wobble = Math.max(0, wobble - 2.5f * tpf);
        float puff = 1 + .22f * wobble * FastMath.sin(wobble * 16);
        lean.setLocalScale(size / FastMath.sqrt(puff), size * puff, size / FastMath.sqrt(puff));
        cap.show(size < .95f);
        rotorSpeed += ((move == Move.COPTER ? 34 : 3) - rotorSpeed) * Math.min(1, 9 * tpf);
        rotorAngle = (rotorAngle + rotorSpeed * tpf) % FastMath.TWO_PI;
        rotor.setLocalRotation(new Quaternion().fromAngleAxis(rotorAngle, Vector3f.UNIT_Y));

        wings.show(move == Move.WINGS);
        boolean jet = move == Move.JET && body.getMoveTime() < .4f;
        balloon.show(move == Move.BALLOON || jet);
        if (jet) {
            balloon.play("Jet");
        } else if (move == Move.BALLOON) {
            balloon.play(body.getMoveTime() < .38f ? "Start" : "Loop");
        }

        // the mask of his ability sits on his forehead, and over his face while he uses it
        boolean using = switch (move) {
            case DRUM, FIX, HOOKED, BALLOON, JET, RUSH -> true;
            default -> false;
        };
        masks.forEach((ability, mask) -> {
            mask.show(ability == body.getAbility() && size > .95f);
            mask.put(using && ability != Ability.NOSE_BALLOON ? "worn" : "up");
        });
    }

    private void showRope(Hook hook) {
        rope.setCullHint(hook == null ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
        if (hook != null) {
            Vector3f from = node.worldToLocal(lean.localToWorld(new Vector3f(0, .75f, HAND_DISTANCE), null), null);
            Vector3f to = node.worldToLocal(hook.position, null).subtractLocal(from);
            rope.setLocalTranslation(from);
            rope.setLocalScale(1, 1, to.length());
            rope.setLocalRotation(new Quaternion().lookAt(to, Vector3f.UNIT_X));
        }
    }

    /** He tried to change his size, and could not. */
    public void wobble() {
        wobble = 1;
    }

    /** Beats the wings once. */
    public void flap() {
        flap = true;
    }

    /** @param carrying true if he holds something over his head */
    public void setCarrying(boolean carrying) {
        animation.setParameter("carry", carrying ? 1 : 0);
    }

    /** @param riding true if he stands on something that slides */
    public void setRiding(boolean riding) {
        this.riding = riding;
    }

    /** Plays one clip from the start, and another one in a loop after it. */
    private void sequence(boolean started, String start, String loop) {
        if (started) {
            restart(start, .06f);
        } else if (!playing.equals(start) || finished) {
            play(loop, .1f);
        }
    }

    private void fly(boolean started) {
        if (flap) {
            flap = false;
            restart("Ability_LanternWings_Flap", .05f);
            wings.clips.setCurrentAction("Flap");
        } else {
            boolean flapping = playing.equals("Ability_LanternWings_Flap") && !finished;
            if (!flapping) {
                sequence(started, "Ability_LanternWings_Start", "Ability_LanternWings_Glide");
                wings.play(playing.endsWith("Start") ? "Start" : "Glide");
            }
        }
    }

    private void animate(PlayerBody body, float speed, float tpf) {
        Move move = body.getMove();
        boolean started = move != last || body.getMoveTime() < tpf * .5f && move != Move.GROUND;
        last = move;
        switch (move) {
            case GROUND -> ground(body, speed, tpf);
            case CLIMB -> {
                float v = body.toOwnSpeed(body.getVelocity().y);
                if (Math.abs(v) < .1f) {
                    play("ClimbIdle", .15f);
                } else {
                    play("Climb", .12f);
                    setSpeed(v / 3.4f * 1.25f);
                }
            }
            case SWIM -> {
                play("Swim", .2f);
                setSpeed(.45f + speed / 4.6f * .75f);
            }
            case FLOAT -> {
                play("Swim", .2f);
                setSpeed(.45f + body.getVelocity().length() / 5 * .75f);
            }
            case RUSH -> {
                Vector3f wall = body.getRushWall();
                if (wall != null) {
                    // the wall is on his left if its normal points to his right
                    boolean left = wall.x * FastMath.cos(yaw) - wall.z * FastMath.sin(yaw) < 0;
                    play(left ? "Ability_StripeRush_WallRunL" : "Ability_StripeRush_WallRunR", .08f);
                } else {
                    play("Ability_StripeRush_Loop", .08f);
                }
            }
            case WINGS -> fly(started);
            case WIND -> play("Ride", .15f);
            case COPTER -> sequence(started, "Ability_AcornCopter_Start", "Ability_AcornCopter_Loop");
            case BALLOON -> sequence(started, "Ability_NoseBalloon_Start", "Ability_NoseBalloon_Loop");
            case HOOKED -> sequence(started, "Ability_TailHook_Throw", "Ability_TailHook_Swing");
            case FALL -> play("Fall", .22f);
            case CROUCH -> play("Crouch", .10f);
            case WALL_SLIDE -> play("WallSlide", .06f);
            case POUND_FALL -> play("PoundFall", .04f);
            default -> {
                if (started) {
                    restart(switch (move) {
                        case SKID -> "Skid";
                        case SLIDE, DIVE -> "Dive";
                        case DRUM -> "Ability_ChestDrum";
                        case FIX -> "Ability_QuickFix";
                        case JET -> "Ability_NoseBalloon_Jet";
                        case POUND_LAND -> "PoundLand";
                        case SPIN, AIR_SPIN -> "Spin";
                        case DOUBLE_JUMP -> "DoubleJump";
                        case TRIPLE_JUMP -> "TripleJump";
                        case BACKFLIP -> "Backflip";
                        case LONG_JUMP -> "LongJump";
                        case POUND_START -> "PoundStart";
                        case HURT -> "Hurt";
                        case SLEEP -> "Defeat";
                        case CELEBRATE -> "Victory";
                        default -> "Jump";
                    }, move == Move.SLEEP ? .2f : .07f);
                    if (move == Move.FIX) {
                        setSpeed(1.5f);
                    }
                }
            }
        }
        if (move != Move.GROUND) {
            idleTime = 0;
        }
    }

    private void ground(PlayerBody body, float speed, float tpf) {
        if (riding) {
            play("Ride", .12f);
            return;
        }
        if (speed > .35f) {
            idleTime = 0;
            float mix = FastMath.clamp((speed - 2.2f) / 3.6f, 0, 1);
            float stride = FastMath.interpolateLinear(mix, WALK_STRIDE, RUN_STRIDE);
            // at top speed real strides get longer, so the legs do not have to spin
            float rate = FastMath.clamp(speed / (stride * (1 + .55f * mix)) / 2, .6f, 2.35f);
            animation.setParameter("run", mix);
            walk.setSpeed(rate * walkLength);
            run.setSpeed(rate * runLength);
            play(MOVE, .12f);
            return;
        }
        if (body.getMoveTime() < .24f && idleTime == 0 && !(playing.equals("Land") && finished)) {
            play("Land", .05f);
            return;
        }
        idleTime += tpf;
        if (idleTime > 9) {
            play("IdleScratch", .25f);
            if (finished) {
                idleTime = .01f;
            }
        } else {
            play("Idle", .18f);
        }
    }

    /** The name of the prop that Jaime wears for an ability. */
    public static String getMask(Ability ability) {
        return MASKS.getOrDefault(ability, WINGS);
    }

    public Node getNode() {
        return node;
    }

    public void setOnStep(Runnable onStep) {
        this.onStep = onStep;
    }
}
