package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;
import monkeykart.track.TrackPosition;

/**
 * A snowball at the top of a slope. The first kart that comes near sets it rolling. It grows as long as it finds fresh
 * snow, and where it ends up it blocks a good part of the road. Small ones can be pushed along, into the way of others.
 */
public final class Snowball extends Creature {

    public static final float SMALLEST = 0.75f;
    public static final float LARGEST = 3.3f;
    /** Karts push balls up to this radius, larger ones throw karts over. */
    public static final float PUSHED = 1.15f;
    /** Whoever has pushed a ball can go on with it up to this radius. Then it falls apart without harm. */
    private static final float PUSHED_ON = 2f;
    /** Seconds for which a ball remembers who has pushed it. */
    private static final float PUSHER_TIME = 3f;
    /** How much the radius grows for each metre in fresh snow. */
    private static final float GROWTH = 0.021f;
    private static final float START_REACH = 34f;
    private static final float AWAY_TIME = 7f;
    private static final float REST_TIME = 16f;
    /** How strongly a slope pulls. A real ball would be too fast to follow. */
    private static final float PULL = 18f;

    public float radius;
    /** Metres rolled so far, for the picture. */
    public float rolled;
    /** Seconds since it broke, or negative while it is there. */
    public float broken = -1f;
    /** Metres a second along the road and to its right. */
    private float speed;
    private float drift;
    private boolean isRolling;
    /** How long it lies where it has stopped. */
    private float rest;
    /** Where it was when another computer told about it before. */
    private float followed;
    private Kart pusher;
    private float pusherTime;
    private final Track track;
    private final float startDistance;
    private final float startSide;
    private final TrackPosition place = new TrackPosition();
    private final Vector3f point = new Vector3f();
    private final Vector3f velocity = new Vector3f();

    Snowball(TrackDefinition.Creatures definition, int number, Track track) {
        super(definition);
        this.track = track;
        startDistance = track.wrap(track.at(definition.sideRoad, definition.at) + number * definition.spacing);
        // They start on alternate sides.
        startSide = (number % 2 == 0 ? 1f : -1f) * definition.range * track.halfWidth(startDistance);
        begin();
    }

    private void begin() {
        place.distance = startDistance;
        place.side = startSide;
        radius = SMALLEST;
        broken = -1f;
        speed = 0f;
        drift = 0f;
        rest = 0f;
        pusher = null;
        isRolling = false;
        locate();
    }

    private void locate() {
        track.point(place.distance, place.side, position);
        position.y = track.roadHeight(place.distance, place.side);
        track.direction(place.distance, velocity);
        float x = velocity.x;
        float z = velocity.z;
        yaw = FastMath.atan2(x, z);
        velocity.set(x * speed - z * drift, 0f, z * speed + x * drift);
        danger.distance = place.distance;
        danger.side = place.side;
        dangerReach = broken >= 0f ? 0f : radius + 0.5f;
    }

    /** @return where it is a moment later, for smooth drawing */
    public Vector3f position(float ahead, Vector3f store) {
        return broken >= 0f ? store.set(position) : store.set(velocity).multLocal(ahead).addLocal(position);
    }

    /** @return the direction in which it rolls, on the ground */
    public Vector3f velocity() {
        return velocity;
    }

    @Override
    float dangerSide(Race race, float seconds) {
        float edge = Math.max(0f, track.barrier(place.distance) - radius);
        return FastMath.clamp(place.side + drift * seconds, -edge, edge);
    }

    @Override
    float reach() {
        return Math.max(super.reach(), radius + 0.5f);
    }

    @Override
    void step(Race race, float dt) {
        if (broken >= 0f) {
            broken += dt;
            if (broken > AWAY_TIME && isFree(race)) {
                begin();
            }
            return;
        }
        if (!isRolling) {
            for (Kart kart : race.karts()) {
                float gap = track.ahead(kart.place.distance, place.distance);
                if (gap > 4f && gap < START_REACH && kart.rescueTime <= 0f && kart.speed() > 8f) {
                    isRolling = true;
                    speed = 5f;
                    drift = -Math.signum(place.side) * 1.1f;
                }
            }
        } else if (roll(race, dt)) {
            rest += dt;
            if (rest > REST_TIME) {
                crumble(race);
                return;
            }
        }
        pusherTime -= dt;
        locate();
        for (Kart kart : race.karts()) {
            meet(race, kart);
            if (broken >= 0f) {
                return;
            }
        }
    }

    /** @return whether it lies still */
    private boolean roll(Race race, float dt) {
        float d = place.distance;
        float slope = (track.roadHeight(d + 2f, 0f) - track.roadHeight(d - 2f, 0f)) / 4f;
        speed -= PULL * slope * dt;
        speed -= Math.min(Math.abs(speed), (0.45f + 0.018f * speed * speed * 0.3f) * dt) * Math.signum(speed);
        if (Math.abs(speed) < 0.35f && Math.abs(PULL * slope) < 0.45f) {
            speed = 0f;
            drift = 0f;
            return true;
        }
        float before = d;
        place.distance = track.wrap(d + speed * dt);
        place.side += drift * dt;
        float edge = track.barrier(place.distance) - radius;
        if (Math.abs(place.side) > edge) {
            place.side = Math.signum(place.side) * edge;
            drift = -drift * 0.7f;
        }
        float way = Math.abs(speed) * dt;
        rolled += way;
        if (race.snow() != null) {
            float fresh = 1f - race.snow().below(place.distance, place.side);
            radius = Math.min(LARGEST, radius + GROWTH * way * fresh * fresh);
            race.snow().roll(place, before, radius);
        }
        return false;
    }

    private void meet(Race race, Kart kart) {
        float height = kart.position.y - position.y;
        if (kart.rescueTime > 0f || height > radius * 1.7f || height < -1.5f) {
            return;
        }
        float gap = distance(kart, position);
        if (gap > radius + 0.85f) {
            if (radius > PUSHED) {
                race.passClosely(kart, position, radius + 1.9f);
            }
            return;
        }
        if (kart.chargeTime > 0f || kart.uses(Ability.NOSE_BALLOON)) {
            kart.light(race, 0.12f);
            crumble(race);
        } else if (radius <= PUSHED || kart == pusher && pusherTime > 0f && radius <= PUSHED_ON) {
            // It rolls on ahead of the kart, a little to the side on which it was met.
            float push = Math.max(9f, kart.speed() * 1.22f);
            if (speed < push - 1f) {
                speed = push;
                float off = place.side - kart.place.side;
                drift = Math.signum(off == 0f ? 1f : off) * FastMath.clamp(Math.abs(off) * 2.2f, 0.8f, 3f);
                pusher = kart;
                pusherTime = PUSHER_TIME;
                isRolling = true;
                rest = 0f;
                kart.light(race, 0.06f);
                race.emit(RaceEvent.Type.SNOWBALL_PUSHED, kart, null, position, 1f);
            }
        } else {
            if (kart != pusher || pusherTime <= 0f) {
                kart.hit(race);
            }
            // Whoever comes next finds the way free.
            crumble(race);
        }
    }

    private boolean isFree(Race race) {
        track.point(startDistance, startSide, point);
        for (Kart kart : race.karts()) {
            if (distance(kart, point) < 20f) {
                return false;
            }
        }
        return true;
    }

    private void crumble(Race race) {
        broken = 0f;
        dangerReach = 0f;
        race.emit(RaceEvent.Type.CREATURE_KNOCKED, null, null, position, radius);
    }

    @Override
    void knock(Race race, Vector3f push) {
        if (broken < 0f) {
            crumble(race);
        }
    }

    @Override
    public void save(CreatureState state) {
        super.save(state);
        state.velocity.set(velocity);
        state.a = radius;
        state.b = Math.max(-1f, broken);
        state.c = rolled;
    }

    @Override
    public void load(CreatureState state) {
        boolean isNew = broken >= 0f && state.b < 0f;
        super.load(state);
        velocity.set(state.velocity);
        radius = state.a;
        broken = state.b < 0f ? -1f : state.b;
        rolled = state.c;
        if (isNew) {
            // Back at the start, too far away to be looked for.
            place.distance = startDistance;
        }
        track.locate(position, place.distance, place);
        if (isNew) {
            followed = place.distance;
        }
    }

    /** The race runs on another computer, which only tells where the ball is, and not what it does to the snow. */
    @Override
    void follow(Race race) {
        float way = Math.abs(track.ahead(followed, place.distance));
        if (race.snow() != null && broken < 0f && way > 0f && way < 10f) {
            race.snow().roll(place, followed, radius);
        }
        followed = place.distance;
    }
}
