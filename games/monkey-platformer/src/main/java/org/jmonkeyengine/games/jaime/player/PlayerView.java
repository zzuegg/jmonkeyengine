package org.jmonkeyengine.games.jaime.player;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.graph.AnimationEventListener;
import com.jme3.anim.graph.AnimationGraphControl;
import com.jme3.anim.graph.BlendSpace1D;
import com.jme3.anim.graph.ClipNode;
import com.jme3.anim.graph.StateMachineNode;
import com.jme3.asset.AssetManager;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.List;
import org.jmonkeyengine.games.jaime.world.Hook;
import org.jmonkeyengine.games.jaime.world.Playground;
import org.jmonkeyengine.games.shared.monkey.Fur;

/** Shows Jaime: picks the animation for what the body does, and adds leaning and a soft step up. */
public final class PlayerView {

    /** Distance covered by one animation cycle, in metres: the speed at which feet do not slip. */
    private static final float WALK_STRIDE = .26f / .60f;
    private static final float RUN_STRIDE = .45f / .36f;

    private static final List<String> LOOPING = List.of("Idle", "Climb", "ClimbIdle", "Swim", "Fall", "Crouch", "WallSlide",
            "PoundFall", "Swing");
    private static final String MOVE = "Move";

    private final Node node = new Node("Jaime");
    private final Node lean = new Node("Lean");
    private final Spatial model;
    private final StateMachineNode states = new StateMachineNode();
    private final AnimationGraphControl animation = new AnimationGraphControl(states);
    private final ClipNode walk = new ClipNode("Walk");
    private final ClipNode run = new ClipNode("Run");
    private final float walkLength;
    private final float runLength;
    private final Spatial wings;
    private final Spatial[] wing = new Spatial[2];
    private float wingsOpen;
    private final Spatial rope;
    private final Spatial balloon;
    private final Spatial cap;
    private final Spatial rotor;
    private float rotorSpeed;
    private float rotorAngle;
    private float air;
    private float size = 1;
    private float flap;
    private float flapTime;
    private String playing = "";
    private boolean finished;
    private final Vector3f shown = new Vector3f();
    private float smoothY;
    private float yaw;
    private float roll;
    private float pitch;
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
                states.addState(name, name, LOOPING.contains(name));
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
        model.addControl(animation);
        model.addControl(new Fur(assets, camera));
        lean.attachChild(model);
        wings = assets.loadModel("Models/Wings/Wings.gltf");
        wings.setShadowMode(ShadowMode.Cast);
        wings.setLocalTranslation(0, .62f, -.10f);
        wing[0] = ((Node) wings).getChild("WingL");
        wing[1] = ((Node) wings).getChild("WingR");
        lean.attachChild(wings);
        rope = Playground.rope(assets, 1);
        node.attachChild(rope);
        balloon = assets.loadModel("Models/NoseBalloon/NoseBalloon.gltf");
        balloon.setShadowMode(ShadowMode.CastAndReceive);
        balloon.setLocalTranslation(0, .90f, .22f);
        lean.attachChild(balloon);
        cap = assets.loadModel("Models/AcornCap/AcornCap.gltf");
        cap.setShadowMode(ShadowMode.CastAndReceive);
        cap.setLocalTranslation(0, 1.10f, -.01f);
        rotor = ((Node) cap).getChild("Rotor");
        lean.attachChild(cap);
        node.attachChild(lean);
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
        } else if (body.isGrounded() && Math.abs(body.getVelocity().y) < .01f) {
            // small steps appear at once in the simulation; the eye should see them rise
            float jump = shown.y - (node.getLocalTranslation().y - smoothY);
            float slope = body.horizontalSpeed() * tpf * 1.2f;
            if (Math.abs(jump) > slope + .02f && Math.abs(jump) < .4f) {
                smoothY -= jump;
            }
        }
        smoothY *= (float) Math.exp(-16 * tpf);
        node.setLocalTranslation(shown.x, shown.y + smoothY, shown.z);

        float wanted = previousYaw + FastMath.normalize(body.getFacing() - previousYaw, -FastMath.PI, FastMath.PI) * alpha;
        float turn = FastMath.normalize(wanted - yaw, -FastMath.PI, FastMath.PI);
        yaw = wanted;
        node.setLocalRotation(new Quaternion().fromAngleAxis(yaw, Vector3f.UNIT_Y));

        float speed = body.horizontalSpeed();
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
        Hook hook = body.getHook();
        if (hook != null) {
            // hangs along the rope
            Vector3f up = hook.position.subtract(body.getPosition()).normalizeLocal();
            pitchTarget = FastMath.atan2(up.x * FastMath.sin(yaw) + up.z * FastMath.cos(yaw), up.y);
            rollTarget = -FastMath.atan2(up.x * FastMath.cos(yaw) - up.z * FastMath.sin(yaw), up.y);
        }
        Vector3f wall = body.getRushWall();
        if (wall != null) {
            rollTarget = .75f * Math.signum(wall.x * FastMath.cos(yaw) - wall.z * FastMath.sin(yaw)) * -1;
        } else if (body.getMove() == Move.RUSH) {
            rollTarget = tpf > 0 ? FastMath.clamp(-turn / tpf * .12f, -.45f, .45f) : 0;
            pitchTarget = .18f;
        }
        showRope(hook);
        showProps(body, tpf);
        showWings(body.getMove() == Move.WINGS, tpf);
        float k = 1 - (float) Math.exp(-10 * tpf);
        roll += (rollTarget - roll) * k;
        pitch += (pitchTarget - pitch) * k;
        lean.setLocalRotation(new Quaternion().fromAngles(pitch, 0, roll));

        animate(body, speed, tpf);
        blink += tpf;
        boolean visible = !body.isSafe() || body.getMove() == Move.HURT || blink % .16f < .10f;
        model.setCullHint(visible ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
    }

    private void showProps(PlayerBody body, float tpf) {
        size += (body.getSize() - size) * (1 - (float) Math.exp(-14 * tpf));
        lean.setLocalScale(size);
        cap.setCullHint(size < .95f ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        rotorSpeed += ((body.getMove() == Move.COPTER ? 34 : 3) - rotorSpeed) * Math.min(1, 9 * tpf);
        rotorAngle = (rotorAngle + rotorSpeed * tpf) % FastMath.TWO_PI;
        rotor.setLocalRotation(new Quaternion().fromAngleAxis(rotorAngle, Vector3f.UNIT_Y));
        boolean full = body.getMove() == Move.BALLOON;
        air += ((full ? 1 : 0) - air) * (1 - (float) Math.exp((full ? -5 : -16) * tpf));
        balloon.setCullHint(air > .03f ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        flapTime += full ? tpf : 0;
        balloon.setLocalScale(Math.max(.01f, air * (1 + .04f * FastMath.sin(flapTime * 7))));
    }

    private void showRope(Hook hook) {
        rope.setCullHint(hook == null ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
        if (hook != null) {
            Vector3f from = lean.localToWorld(new Vector3f(0, 1.05f, .05f), null);
            Vector3f to = node.worldToLocal(hook.position, null).subtractLocal(node.worldToLocal(from, null));
            rope.setLocalTranslation(node.worldToLocal(from, null).addLocal(to.mult(.5f)));
            rope.setLocalScale(1, 1, to.length());
            rope.setLocalRotation(new Quaternion().lookAt(to, Vector3f.UNIT_Y));
        }
    }

    private void showWings(boolean open, float tpf) {
        wingsOpen = open ? Math.min(1, wingsOpen + tpf * 5) : Math.max(0, wingsOpen - tpf * 6);
        wings.setCullHint(wingsOpen > 0 ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        flap = Math.max(0, flap - tpf * 2.4f);
        flapTime += tpf;
        // one strong beat when he flaps, a slight flutter otherwise
        float beat = FastMath.sin(flap * FastMath.TWO_PI) * .9f * flap + .05f * FastMath.sin(flapTime * 11);
        float size = .2f + .8f * wingsOpen;
        wings.setLocalScale(size);
        for (int s = 0; s < 2; s++) {
            float side = s == 0 ? 1 : -1;
            wing[s].setLocalRotation(new Quaternion().fromAngles(0, side * (1 - wingsOpen) * 1.2f, side * (beat + .12f)));
        }
    }

    /** Beats the wings once. */
    public void flap() {
        flap = 1;
    }

    private void animate(PlayerBody body, float speed, float tpf) {
        Move move = body.getMove();
        boolean started = move != last || body.getMoveTime() < tpf * .5f && move != Move.GROUND;
        last = move;
        switch (move) {
            case GROUND -> ground(body, speed, tpf);
            case CLIMB -> {
                float v = body.getVelocity().y;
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
            case RUSH -> {
                animation.setParameter("run", 1);
                run.setSpeed(2.6f * runLength);
                walk.setSpeed(2.6f * walkLength);
                play(MOVE, .08f);
            }
            case COPTER -> play("Fall", .15f);
            case BALLOON -> play("Swing", .2f);
            case HOOKED -> play("Swing", .12f);
            case FALL -> play("Fall", .22f);
            case CROUCH -> play("Crouch", .10f);
            case WALL_SLIDE -> play("WallSlide", .06f);
            case POUND_FALL -> play("PoundFall", .04f);
            default -> {
                if (started) {
                    restart(switch (move) {
                        case SKID -> "Skid";
                        case SLIDE, DIVE, WINGS -> "Dive";
                        case DRUM -> "Victory";
                        case FIX -> "PunchR";
                        case JET -> "Backflip";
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
                }
            }
        }
        if (move != Move.GROUND) {
            idleTime = 0;
        }
    }

    private void ground(PlayerBody body, float speed, float tpf) {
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

    public Node getNode() {
        return node;
    }

    public void setOnStep(Runnable onStep) {
        this.onStep = onStep;
    }
}
