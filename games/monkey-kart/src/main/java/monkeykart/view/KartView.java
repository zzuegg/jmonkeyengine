package monkeykart.view;

import com.jme3.anim.AnimComposer;
import com.jme3.anim.tween.action.BlendAction;
import com.jme3.anim.tween.action.BlendableAction;
import com.jme3.anim.tween.action.LinearBlendSpace;
import com.jme3.asset.AssetManager;
import com.jme3.effect.ParticleEmitter;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.util.TempVars;
import monkeykart.race.Ability;
import monkeykart.race.Kart;
import monkeykart.race.Snow;
import monkeykart.race.RaceEvent;
import monkeykart.track.Surface;
import org.jmonkeyengine.games.shared.monkey.Cast;

/** One kart on the screen, with its driver and effects. */
final class KartView {

    private static final ColorRGBA[] DRIFT_COLORS = {
        new ColorRGBA(0.35f, 1f, 0.25f, 1f), new ColorRGBA(1f, 0.75f, 0.1f, 1f), new ColorRGBA(1f, 0.15f, 0.55f, 1f)
    };
    private static final float WHEEL_BASE = 1.38f;

    private final Kart kart;
    private final Driver driver;
    /** On the ground, turned with the kart. */
    private final Node node = new Node("Kart");
    /** Leans and spins on top of the wheels' motion. */
    private final Node chassis = new Node("Chassis");
    private final Spatial[] wheels = new Spatial[4];
    private final Spatial steeringWheel;
    private final Quaternion steeringWheelRest;
    private final Spatial shield;
    private final AnimComposer animations;
    private final LinearBlendSpace steeringBlend = new LinearBlendSpace(-1f, 1f);
    private final ParticleEmitter dust;
    /** For how long tyres smoke after touching lava. */
    private static final float SMOKE_TIME = 1.4f;
    /** Seconds for which they still smoke. */
    private float smoking;
    /** Null on tracks without snow. */
    private Snow snow;
    private final ParticleEmitter sparks;
    private final ParticleEmitter flames;
    private final ParticleEmitter stars;
    private final AbilityView ability;
    /** Beginning of the names of the animations of the driver's ability. */
    private final String abilityClip;
    /** Null for abilities that need nothing but the driver. */
    private final AbilityProp prop;
    private float abilityAge = 100f;
    /** How long the gesture of an ability takes that happens at once. */
    private float gestureTime;

    private String animation = "";
    private float animationTime;
    private float wheelTurn;
    private float roll;
    private float pitch;
    private float drift;
    private final Spring bounce = new Spring(260f, 13f);
    private float lastSpeed;
    private float shieldSize;
    private float squash = 1f;

    KartView(AssetManager assets, Models models, Effects effects, Kart kart, Driver driver, Cast.Member character,
            Node world) {
        this.kart = kart;
        this.driver = driver;
        Spatial model = models.load("Models/Karts/Kart.glb");
        Models.own(model, "Paint").setColor("BaseColor", driver.paint);
        Models.own(model, "PaintTrim").setColor("BaseColor", driver.trim);
        chassis.attachChild(model);
        node.attachChild(chassis);
        String[] names = {"WheelFL", "WheelFR", "WheelBL", "WheelBR"};
        for (int i = 0; i < 4; i++) {
            wheels[i] = part(model, names[i]);
            // The wheels stay on the ground while the body leans.
            Vector3f place = wheels[i].getWorldTranslation().clone();
            node.attachChild(wheels[i]);
            wheels[i].setLocalTranslation(place);
        }
        steeringWheel = part(model, "SteeringWheel");
        steeringWheelRest = steeringWheel.getLocalRotation().clone();

        Spatial monkey = character.loadModel(assets);
        monkey.setLocalScale(0.92f * character.getKartScale());
        monkey.setLocalTranslation(part(model, "DriverSeat").getWorldTranslation().add(0f, -0.10f, 0f));
        chassis.attachChild(monkey);
        animations = findComposer(monkey);
        BlendAction steer = animations.actionBlended("Steer", steeringBlend,
                "Kart_SteerR", "Kart_Idle", "Kart_SteerL");
        steer.setTransitionLength(0.15);

        shield = models.load("Models/Items/LeafShield.glb");
        shield.setCullHint(Spatial.CullHint.Always);
        node.attachChild(shield);
        node.setShadowMode(ShadowMode.CastAndReceive);

        ability = new AbilityView(assets, models, kart, chassis, world);
        abilityClip = "Kart_Ability_" + kart.ability.label.replace(" ", "");
        prop = AbilityProp.create(assets, monkey, driver.character, kart.ability);
        dust = effects.dust();
        sparks = effects.sparks();
        flames = effects.flames();
        stars = effects.stars();
        world.attachChild(node);
        world.attachChild(dust);
        world.attachChild(sparks);
        world.attachChild(flames);
        world.attachChild(stars);
    }

    private static Spatial part(Spatial model, String name) {
        Spatial part = ((Node) model).getChild(name);
        if (part == null) {
            throw new IllegalStateException("The kart model has no " + name);
        }
        return part;
    }

    /** @return the first composer in a model, or null */
    static AnimComposer findComposer(Spatial model) {
        AnimComposer[] found = new AnimComposer[1];
        model.depthFirstTraversal(spatial -> {
            AnimComposer composer = spatial.getControl(AnimComposer.class);
            if (composer != null) {
                found[0] = composer;
            }
        });
        return found[0];
    }

    Kart kart() {
        return kart;
    }

    Driver driver() {
        return driver;
    }

    Node node() {
        return node;
    }

    void handle(RaceEvent event) {
        switch (event.type) {
            case SPIN_OUT:
                stars.emitAllParticles();
                play("Kart_Hit", 1.1f);
                break;
            case ITEM_USED:
                play("Kart_Throw", 0.6f);
                break;
            case ABILITY_USED:
                ability.start(event.position);
                abilityAge = 0f;
                if (kart.ability.seconds > 0f) {
                    play(abilityClip + "_Start", 0.25f);
                } else {
                    gestureTime = (float) animations.getAnimClip(abilityClip).getLength();
                    play(abilityClip, gestureTime);
                }
                break;
            case ABILITY_ENDED:
                play(abilityClip + "_End", 0.25f);
                break;
            case FINISH:
                play("Kart_Cheer", 1e9f);
                break;
            case BURNT:
                smoking = SMOKE_TIME;
                bounce.push(-0.7f);
                break;
            case GEYSER:
            case TRAMPOLINE:
                bounce.push(-1.4f);
                break;
            case LAND:
                bounce.push(-Math.min(1.6f, event.value * 0.12f));
                break;
            case BOOST:
                bounce.push(0.3f);
                break;
            default:
                break;
        }
    }

    private void play(String name, float seconds) {
        animationTime = seconds;
        if (!animation.equals(name)) {
            animation = name;
            BlendableAction action = (BlendableAction) animations.action(name);
            action.setTransitionLength(0.12);
            animations.setCurrentAction(name);
        }
    }

    /**
     * @param time how long the kart still spins, which can be a little above the longest time, because times from other
     *     computers are rounded
     * @return how far it is turned
     */
    static float spin(float time) {
        float done = FastMath.clamp(1f - time / Kart.SPIN_TIME, 0f, 1f);
        return done == 1f ? 0f : FastMath.TWO_PI * 2f * (1f - FastMath.pow(done, 0.6f));
    }

    /**
     * Moves the picture to where the kart is.
     *
     * @param ahead seconds since the last step of the race
     * @param hooked where the kart that this one is tied to is drawn, or null
     */
    void update(float tpf, float ahead, Vector3f hooked) {
        float speed = kart.speed();
        Vector3f position = node.getLocalTranslation();
        kart.positionAhead(ahead, position);
        if (kart.rescueTime > 0f && kart.rescued) {
            // Lowered back onto the road.
            position.y += kart.rescueTime * 2.2f;
        }
        node.setLocalTranslation(position);

        TempVars vars = TempVars.get();
        Vector3f forward = vars.vect1.set(FastMath.sin(kart.yaw), 0f, FastMath.cos(kart.yaw));
        Vector3f left = vars.vect2.set(kart.up).crossLocal(forward).normalizeLocal();
        forward.set(left).crossLocal(kart.up);
        node.setLocalRotation(vars.quat1.fromAxes(left, kart.up, forward));

        float follow = 1f - FastMath.exp(-9f * tpf);
        drift += (kart.driftDirection * 0.14f - drift) * follow;
        float pace = FastMath.clamp(speed / Kart.TOP_SPEED, 0f, 1.3f);
        roll += (kart.steering * 0.075f * pace + kart.driftDirection * 0.05f - roll) * follow;
        float push = tpf > 0f ? FastMath.clamp((speed - lastSpeed) / tpf, -40f, 40f) : 0f;
        lastSpeed = speed;
        pitch += (-push * 0.0035f - pitch) * follow * 0.6f;
        bounce.update(tpf, 0f);
        float shake = race01(kart.index, position) * 0.004f * pace;

        float spin = spin(kart.spinTime);
        chassis.setLocalTranslation(0f, Math.max(-0.07f, bounce.value()) + shake, 0f);
        chassis.setLocalRotation(vars.quat1.fromAngles(pitch, -drift + spin, roll));

        float target = kart.slowTime > 0f ? 0.55f : kart.chargeTime > 0f ? 1.3f : 1f;
        squash += (target - squash) * Math.min(1f, tpf * 8f);
        node.setLocalScale(squash);

        wheelTurn += speed * tpf / 0.26f;
        for (int i = 0; i < 4; i++) {
            float steer = i < 2 ? -kart.steering * 0.42f + drift * 0.6f : 0f;
            vars.quat1.fromAngles(0f, steer - drift + spin, 0f);
            vars.quat2.fromAngles(wheelTurn % FastMath.TWO_PI, 0f, 0f);
            wheels[i].setLocalRotation(vars.quat1.multLocal(vars.quat2));
        }
        vars.quat1.set(steeringWheelRest);
        vars.quat2.fromAngles(0f, kart.steering * 1.1f, 0f);
        steeringWheel.setLocalRotation(vars.quat1.multLocal(vars.quat2));

        animate(tpf);
        abilityAge += tpf;
        if (prop != null) {
            prop.update(tpf, abilityAge, kart.abilityTime > 0f || abilityAge < gestureTime);
        }
        shieldSize += ((kart.shield ? 1f : 0f) - shieldSize) * Math.min(1f, tpf * 10f);
        shield.setCullHint(shieldSize > 0.03f ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        shield.setLocalScale(Math.max(0.03f, shieldSize));
        shield.rotate(0f, tpf * 2.6f, 0f);

        effects(vars, speed, tpf);
        vars.release();
        ability.update(tpf, node.getLocalTranslation(), node.getLocalRotation(), hooked);
    }

    /** A small engine tremble that depends only on the place, so that it stops with the kart. */
    private static float race01(int index, Vector3f position) {
        return FastMath.sin(position.x * 9f + index) * FastMath.cos(position.z * 11f);
    }

    private void animate(float tpf) {
        animationTime -= tpf;
        steeringBlend.setValue(FastMath.clamp(-kart.steering - kart.driftDirection * 0.3f, -1f, 1f));
        if (animationTime <= 0f) {
            if (kart.abilityTime > 0f) {
                play(abilityClip + "_Loop", 0f);
            } else if (kart.input.lookBack && !kart.finished) {
                play("Kart_LookBack", 0f);
            } else if (!animation.equals("Steer")) {
                animation = "Steer";
                animations.setCurrentAction("Steer");
            }
        }
    }

    /** @param snow the snow on the road, or null */
    void setSnow(Snow snow) {
        this.snow = snow;
    }

    private void effects(TempVars vars, float speed, float tpf) {
        Quaternion rotation = node.getLocalRotation();
        Vector3f rear = rotation.mult(vars.vect3.set(0f, 0.08f, -WHEEL_BASE * 0.5f), vars.vect3)
                .addLocal(node.getLocalTranslation());
        dust.setLocalTranslation(rear);
        boolean onDirt = kart.surface == Surface.SHOULDER;
        boolean windy = kart.uses(Ability.ACORN_COPTER);
        boolean moving = kart.grounded && Math.abs(speed) > 5f;
        boolean inSnow = snow != null;
        // Fresh snow flies, ice does not.
        float powder = !inSnow ? 0f : (onDirt ? 1f : 1f - snow.below(kart))
                * Math.min(1f, Math.abs(speed) / 14f);
        dust.setParticlesPerSec(moving && inSnow ? 8f + 64f * powder + (kart.driftDirection != 0 ? 24f : 0f)
                : moving && onDirt ? 46f : moving && kart.driftDirection != 0 || windy ? 26f : 0f);
        smoking = Math.max(0f, smoking - tpf);
        if (smoking > 0f) {
            // Black smoke from tyres that touched lava.
            dust.setParticlesPerSec(60f * smoking / SMOKE_TIME);
            dust.setStartColor(new ColorRGBA(0.10f, 0.08f, 0.08f, 0.6f));
            dust.setEndColor(new ColorRGBA(0.22f, 0.19f, 0.18f, 0f));
        } else if (inSnow) {
            dust.setStartColor(new ColorRGBA(1f, 1f, 1f, 0.75f));
            dust.setEndColor(new ColorRGBA(1f, 1f, 1f, 0f));
        } else if (onDirt) {
            dust.setStartColor(new ColorRGBA(0.62f, 0.50f, 0.33f, 0.55f));
            dust.setEndColor(new ColorRGBA(0.70f, 0.60f, 0.44f, 0f));
        } else {
            dust.setStartColor(new ColorRGBA(0.85f, 0.85f, 0.88f, 0.34f));
            dust.setEndColor(new ColorRGBA(0.95f, 0.95f, 0.97f, 0f));
        }

        int level = kart.driftLevel();
        sparks.setLocalTranslation(rear);
        sparks.setParticlesPerSec(level > 0 && kart.grounded ? 130f : 0f);
        if (level > 0) {
            ColorRGBA color = DRIFT_COLORS[level - 1];
            sparks.setStartColor(Effects.brightest(color));
            sparks.setEndColor(new ColorRGBA(color.r, color.g, color.b, 0f));
            sparks.getParticleInfluencer().setInitialVelocity(
                    kart.worldVelocity(vars.vect4).multLocal(0.72f).addLocal(0f, 3.4f, 0f));
        }

        Vector3f pipes = rotation.mult(vars.vect5.set(0f, 0.68f, -1.08f), vars.vect5)
                .addLocal(node.getLocalTranslation());
        flames.setLocalTranslation(pipes);
        boolean burning = kart.boostTime > 0f || kart.chargeTime > 0f || kart.uses(Ability.STRIPE_RUSH);
        flames.setParticlesPerSec(burning ? 150f : 0f);
        flames.getParticleInfluencer().setInitialVelocity(
                kart.worldVelocity(vars.vect4).multLocal(0.80f).addLocal(0f, 0.8f, 0f));
        stars.setLocalTranslation(vars.vect6.set(node.getLocalTranslation()).addLocal(0f, 1.3f, 0f));
    }
}
