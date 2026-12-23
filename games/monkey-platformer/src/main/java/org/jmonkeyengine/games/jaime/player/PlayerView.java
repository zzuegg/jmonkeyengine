package org.jmonkeyengine.games.jaime.player;

import com.jme3.asset.AssetManager;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;

/** Shows Jaime: picks the animation for what the body does, and adds leaning and a soft step up. */
public final class PlayerView {

    /** Distance covered by one animation cycle, in metres: the speed at which feet do not slip. */
    private static final float WALK_STRIDE = .26f / .60f;
    private static final float RUN_STRIDE = .45f / .36f;

    private final Node node = new Node("Jaime");
    private final Node lean = new Node("Lean");
    private final Spatial model;
    private final ClipPlayer clips;
    private final Vector3f shown = new Vector3f();
    private float smoothY;
    private float yaw;
    private float roll;
    private float pitch;
    private Move last;
    private float idleTime;
    private float blink;
    private float lastPhase;
    private Runnable onStep = () -> { };

    public PlayerView(AssetManager assets) {
        model = assets.loadModel("Models/Monkey/Monkey.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        clips = new ClipPlayer(model);
        model.addControl(clips);
        lean.attachChild(model);
        node.attachChild(lean);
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
        float k = 1 - (float) Math.exp(-10 * tpf);
        roll += (rollTarget - roll) * k;
        pitch += (pitchTarget - pitch) * k;
        lean.setLocalRotation(new Quaternion().fromAngles(pitch, 0, roll));

        animate(body, speed, tpf);
        blink += tpf;
        boolean visible = !body.isSafe() || body.getMove() == Move.HURT || blink % .16f < .10f;
        model.setCullHint(visible ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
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
                    clips.play("ClimbIdle", true, .15f);
                } else {
                    clips.play("Climb", true, .12f);
                    clips.setSpeed(v / 3.4f * 1.25f);
                }
            }
            case SWIM -> {
                clips.play("Swim", true, .2f);
                clips.setSpeed(.45f + speed / 4.6f * .75f);
            }
            case FALL -> clips.play("Fall", true, .22f);
            case CROUCH -> clips.play("Crouch", true, .10f);
            case WALL_SLIDE -> clips.play("WallSlide", true, .06f);
            case POUND_FALL -> clips.play("PoundFall", true, .04f);
            default -> {
                if (started) {
                    clips.restart(switch (move) {
                        case SKID -> "Skid";
                        case SLIDE, DIVE -> "Dive";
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
                    }, false, move == Move.SLEEP ? .2f : .07f);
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
            clips.cycle("Walk", "Run", mix, rate * (mix < .5f ? 1 : 1), .12f);
            float phase = clips.getPhase();
            if ((int) (phase * 2) != (int) (lastPhase * 2)) {
                onStep.run();
            }
            lastPhase = phase;
            return;
        }
        if (body.getMoveTime() < .24f && idleTime == 0 && !clips.isFinished()) {
            clips.play("Land", false, .05f);
            return;
        }
        idleTime += tpf;
        if (idleTime > 9) {
            clips.play("IdleScratch", false, .25f);
            if (clips.isFinished()) {
                idleTime = .01f;
            }
        } else {
            clips.play("Idle", true, .18f);
        }
    }

    public Node getNode() {
        return node;
    }

    public void setOnStep(Runnable onStep) {
        this.onStep = onStep;
    }
}
