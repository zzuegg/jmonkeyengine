package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;
import monkeykart.track.TrackPosition;

/**
 * A toucan that guards a stretch of the road. It flies to where the first kart is going to be and lets a gourd fall
 * there, which bursts. A ring on the road shows the place a second before.
 */
public final class Toucan extends Creature {

    public static final float HEIGHT = 7f;
    public static final float GOURD_REACH = 2.4f;
    private static final float GRAVITY = 14f;
    private static final float SPEED = 27f;
    private static final float RELOAD = 2.4f;

    /** The falling gourd, if {@link #falling} is not negative. */
    public final Vector3f gourd = new Vector3f();
    /** Where the gourd is going to burst. */
    public final Vector3f mark = new Vector3f();
    /** Seconds since the gourd was dropped, or negative when there is none. */
    public float falling = -1f;
    /** Until it has the next gourd, in seconds. */
    public float reload;
    public final Vector3f velocity = new Vector3f();
    private final Track track;
    private final float home;
    private final float range;
    private final Vector3f goal = new Vector3f();
    private float goalDistance;
    private float goalSide;
    private float shaken;
    private float age;

    Toucan(TrackDefinition.Creatures definition, Track track) {
        super(definition);
        this.track = track;
        home = track.at(definition.sideRoad, definition.at);
        range = definition.range;
        track.point(home, 0f, position);
        position.y += HEIGHT;
    }

    @Override
    void step(Race race, float dt) {
        age += dt;
        reload = Math.max(0f, reload - dt);
        shaken = Math.max(0f, shaken - dt);
        fly(race, dt);
        if (falling >= 0f) {
            falling += dt;
            gourd.y -= GRAVITY * falling * dt;
            if (gourd.y <= mark.y + 0.3f) {
                burst(race);
            }
        }
    }

    /** @return where on the track the gourd is going to burst */
    public TrackPosition markPlace() {
        return danger;
    }

    private Kart findTarget(Race race) {
        Kart best = null;
        float farthest = -range;
        for (Kart kart : race.karts()) {
            float gap = track.ahead(home, kart.place.distance);
            if (kart.rescueTime <= 0f && Math.abs(gap) < range && gap > farthest && kart.speed() > 6f) {
                farthest = gap;
                best = kart;
            }
        }
        return best;
    }

    private void fly(Race race, float dt) {
        Kart target = shaken > 0f || !race.isRunning() || !isOut(race) ? null : findTarget(race);
        // The gourd takes this long to fall.
        float fall = FastMath.sqrt(2f * HEIGHT / GRAVITY);
        if (target != null) {
            goalDistance = track.wrap(target.place.distance + target.speed() * (fall + 0.12f));
            goalSide = target.place.side * 0.8f;
        } else {
            goalDistance = track.wrap(home + FastMath.sin(age * 0.7f) * 12f);
            goalSide = FastMath.sin(age * 1.4f) * 7f;
        }
        track.point(goalDistance, goalSide, goal);
        goal.y += HEIGHT;
        float ex = goal.x - position.x;
        float ez = goal.z - position.z;
        float far = FastMath.sqrt(ex * ex + ez * ez);
        // In a straight line, and never faster than a toucan can chase a kart.
        float pace = Math.min(target == null ? 9f : SPEED, far * 5f);
        float hold = Math.min(1f, dt * 5f);
        // Close to its goal it flies along with the kart, otherwise it would always lag behind.
        float along = target == null ? 0f : FastMath.clamp(1.4f - far / 15f, 0f, 1f);
        float alongX = target == null ? 0f : target.velocity.x * along;
        float alongZ = target == null ? 0f : target.velocity.z * along;
        velocity.x += (ex / Math.max(far, 0.01f) * pace + alongX - velocity.x) * hold;
        velocity.z += (ez / Math.max(far, 0.01f) * pace + alongZ - velocity.z) * hold;
        velocity.y = (goal.y + 0.3f * FastMath.sin(age * 2f) - position.y) * 3f;
        position.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
        if (velocity.x * velocity.x + velocity.z * velocity.z > 1f) {
            float turn = FastMath.normalize(FastMath.atan2(velocity.x, velocity.z) - yaw,
                    -FastMath.PI, FastMath.PI);
            yaw += turn * Math.min(1f, dt * 6f);
        }
        if (target != null && reload <= 0f && falling < 0f && far < 3.5f && !track.isGap(goalDistance)) {
            drop(race);
        }
    }

    /** @return how fast the gourd falls */
    public float fallSpeed() {
        return falling < 0f ? 0f : GRAVITY * falling;
    }

    private void drop(Race race) {
        reload = RELOAD;
        falling = 0f;
        gourd.set(position);
        gourd.y -= 0.6f;
        track.locate(position, goalDistance, danger);
        track.point(danger.distance, danger.side, mark);
        dangerReach = GOURD_REACH;
        race.emit(RaceEvent.Type.GOURD_DROPPED, null, null, position, 1f);
    }

    private void burst(Race race) {
        falling = -1f;
        dangerReach = 0f;
        race.emit(RaceEvent.Type.GOURD_BURST, null, null, mark, 1f);
        for (Kart kart : race.karts()) {
            if (kart.rescueTime > 0f || Math.abs(kart.position.y - mark.y) > 2f) {
                continue;
            }
            float gap = distance(kart, mark);
            if (gap < GOURD_REACH) {
                kart.hit(race);
            } else {
                if (gap < 4.1f) {
                    race.rewardCloseCall(kart);
                }
            }
        }
    }

    @Override
    void knock(Race race, Vector3f push) {
        shaken = 6f;
        reload = 6f;
        velocity.addLocal(push.x, 0f, push.z);
        if (falling >= 0f) {
            falling = -1f;
            dangerReach = 0f;
        }
        race.emit(RaceEvent.Type.CREATURE_KNOCKED, null, null, position, 1f);
    }

    @Override
    public void save(CreatureState state) {
        super.save(state);
        state.velocity.set(velocity);
        state.other.set(gourd);
        state.mood = falling < 0f ? 0 : 1;
        state.a = Math.max(0f, falling);
        state.b = reload;
        state.c = danger.distance;
        state.d = danger.side;
    }

    @Override
    public void load(CreatureState state) {
        super.load(state);
        velocity.set(state.velocity);
        gourd.set(state.other);
        falling = state.mood == 0 ? -1f : state.a;
        reload = state.b;
        danger.distance = track.wrap(state.c);
        danger.side = state.d;
        track.point(danger.distance, danger.side, mark);
    }
}
