package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Surface;
import monkeykart.track.Tile;
import monkeykart.track.Track;
import monkeykart.track.TrackPosition;

/** One kart: its state and how it drives. */
public final class Kart {

    /** Top speed of an average kart on the road, in metres per second. */
    public static final float TOP_SPEED = 27f;
    public static final float RADIUS = 0.85f;
    /** How far beyond an open edge a kart can fly, in metres. */
    private static final float OPEN_EDGE_ROOM = 9f;
    /** How fast a kart is brought back over the barrier, in metres per second. */
    private static final float RETURN_SPEED = 22f;
    /** Seconds of drifting for each boost level. */
    static final float[] DRIFT_LEVELS = {0.7f, 1.5f, 2.5f};
    private static final float[] DRIFT_BOOSTS = {0.7f, 1.2f, 1.9f};
    private static final float GRAVITY = 26f;
    /** How long a kart spins after a hit, in seconds. */
    public static final float SPIN_TIME = 1.1f;
    /** How long a lost kart is out of sight. */
    private static final float LOST_TIME = 0.64f;
    /** How long it takes to lower a kart back onto the road, also when it is carried across the pit. */
    private static final float LOWER_TIME = 0.96f;
    private static final float CARRY_TIME = 2f;
    /** Falls at the same place after which a kart is carried across. */
    private static final int MOST_FALLS = 2;
    private static final float SAME_PLACE = 120f;
    /** Karts drive over steps up to this height. Higher ones are walls. */
    private static final float STEP_HEIGHT = 0.35f;
    /** How fast drums throw karts up, on their beat and otherwise, and the least speed forward. */
    private static final float HIGH_JUMP = 14.5f;
    private static final float LOW_JUMP = 10.5f;
    private static final float JUMP_SPEED = 24f;
    /** How karts hop on lava: the speed up, the speed forward and what is left of a higher speed after each hop. */
    private static final float LAVA_HOP = 6.6f;
    private static final float MOON_LEAP = 5f;
    private static final float LAVA_SPEED = 14f;
    private static final float LAVA_LOSS = 0.72f;
    /** How high above a drum a kart still feels it. */
    private static final float DRUM_REACH = 2.5f;
    /** A jump that ends this little below the far side of a gap still counts. */
    private static final float GAP_HELP = 1.5f;
    /** The steepest slope that throws a kart into the air. */
    private static final float MAX_SLOPE = 0.6f;

    public final int index;
    /** The side that it is on in a heist, 0 or 1. */
    int team;
    /** How fast it drives because of the golden mango of a heist, compared to its usual speed. */
    float pace = 1f;
    public final KartStats stats;
    public final Ability ability;
    public final KartInput input = new KartInput();

    public final Vector3f position = new Vector3f();
    public final Vector3f velocity = new Vector3f();
    /** Upward direction of the ground, smoothed. */
    public final Vector3f up = new Vector3f(Vector3f.UNIT_Y);
    /** Heading in radians: 0 looks along +Z, and it grows to the left. */
    public float yaw;
    public final TrackPosition place = new TrackPosition();
    public Surface surface = Surface.ROAD;
    public boolean grounded = true;

    /** -1 when drifting left, 1 when drifting right, 0 when not drifting. */
    public int driftDirection;
    public float driftTime;
    /** The steering, smoothed, for the front wheels and the driver. */
    public float steering;
    public float boostTime;
    public float spinTime;
    public float slowTime;
    public float chargeTime;
    public float safeTime;
    public float rescueTime;
    /** Where the kart fell last, and how often it did there. */
    private float fellAt = Float.NEGATIVE_INFINITY;
    private int falls;
    /** The road behind the pit it fell into. */
    private float pitEnd;
    private float rescuePlace;
    private float lowerTime = LOWER_TIME;
    public boolean shield;
    public boolean rescued;

    /** The held item, or null. */
    public ItemType item;
    /** While positive, the item box is still choosing. */
    public float itemRoll;

    /** How full the lantern is, from 0 to 1. A full one gives one use of the ability. */
    public float lantern;
    /** While positive, the ability is at work. */
    public float abilityTime;
    /** The kart that the rope is tied to, or null. */
    public Kart hooked;
    /** While positive, a kart in front with Stripe Rush pulls this one along. */
    public float draftTime;
    float closeCallTime;
    /** The kart at the other end of the gum, or null. */
    public Kart gummed;
    float gumTime;
    final RecentPath recent = new RecentPath();

    /** Laps begun, 0 before the start line is crossed for the first time. */
    public int lap;
    /** Distance driven from the start line, which going backwards reduces. */
    public float progress;
    public int rank;
    public boolean finished;
    public float finishTime;
    /** The final place, or 0 while still racing. */
    public int finishPlace;
    public float bestLap = Float.MAX_VALUE;
    /** The time of the lap that ended last. The first lap begins with the start signal. */
    public float lastLap;
    float lapStart;

    private boolean driftHeld;
    /** Seconds until a drum works again. */
    private float drumPause;
    private float airTime;
    private int driftLevel;
    private float lastSafeDistance;
    /** The speed of the turning ground below, which comes on top of the velocity. */
    final Vector3f carried = new Vector3f();
    private Turntable ground;
    /** Radians per second that the ground below turns by. */
    public float turnRate;
    private final Vector3f forward = new Vector3f();
    private final Vector3f right = new Vector3f();
    private final Vector3f normal = new Vector3f();

    public Kart(int index, KartStats stats, Ability ability) {
        this.index = index;
        this.stats = stats;
        this.ability = ability;
    }

    /** @return the direction the kart points in on the ground plane */
    public Vector3f forward(Vector3f store) {
        return store.set(FastMath.sin(yaw), 0f, FastMath.cos(yaw));
    }

    /** @return the speed along the direction the kart points in, negative in reverse */
    public float speed() {
        return velocity.x * FastMath.sin(yaw) + velocity.z * FastMath.cos(yaw);
    }

    /** @return the boost earned so far by drifting, from 0 to 3 */
    public int driftLevel() {
        return driftLevel;
    }

    public boolean controllable() {
        return spinTime <= 0f && rescueTime <= 0f;
    }

    /** @return whether an ability is at work */
    public boolean uses(Ability which) {
        return ability == which && abilityTime > 0f;
    }

    /** @return whether the kart floats above the ground */
    public boolean isHovering() {
        return abilityTime > 0f && ability.height > 0f;
    }

    /** Writes everything down that decides how the kart goes on. */
    public void save(Race race, KartState state) {
        state.position.set(position);
        state.velocity.set(velocity);
        state.up.set(up);
        state.carried.set(carried);
        state.distance = place.distance;
        state.side = place.side;
        state.driftTime = driftTime;
        state.steering = steering;
        state.boostTime = boostTime;
        state.spinTime = spinTime;
        state.slowTime = slowTime;
        state.chargeTime = chargeTime;
        state.safeTime = safeTime;
        state.rescueTime = rescueTime;
        state.fellAt = fellAt;
        state.pitEnd = pitEnd;
        state.rescuePlace = rescuePlace;
        state.lowerTime = lowerTime;
        state.itemRoll = itemRoll;
        state.lantern = lantern;
        state.abilityTime = abilityTime;
        state.draftTime = draftTime;
        state.closeCallTime = closeCallTime;
        state.gumTime = gumTime;
        state.progress = progress;
        state.drumPause = drumPause;
        state.airTime = airTime;
        state.pace = pace;
        state.lastSafeDistance = lastSafeDistance;
        state.turnRate = turnRate;
        state.yaw = yaw;
        state.driftDirection = driftDirection;
        state.driftLevel = driftLevel;
        state.falls = falls;
        state.lap = lap;
        state.grounded = grounded;
        state.shield = shield;
        state.rescued = rescued;
        state.driftHeld = driftHeld;
        state.finished = finished;
        state.surface = surface;
        state.item = item;
        state.hooked = hooked == null ? -1 : hooked.index;
        state.gummed = gummed == null ? -1 : gummed.index;
        state.ground = ground == null ? -1 : race.turntables().indexOf(ground);
    }

    /** Continues from a state that was saved. */
    public void load(Race race, KartState state) {
        position.set(state.position);
        velocity.set(state.velocity);
        up.set(state.up);
        carried.set(state.carried);
        place.distance = state.distance;
        place.side = state.side;
        driftTime = state.driftTime;
        steering = state.steering;
        boostTime = state.boostTime;
        spinTime = state.spinTime;
        slowTime = state.slowTime;
        chargeTime = state.chargeTime;
        safeTime = state.safeTime;
        rescueTime = state.rescueTime;
        fellAt = state.fellAt;
        pitEnd = state.pitEnd;
        rescuePlace = state.rescuePlace;
        lowerTime = state.lowerTime;
        itemRoll = state.itemRoll;
        lantern = state.lantern;
        abilityTime = state.abilityTime;
        draftTime = state.draftTime;
        closeCallTime = state.closeCallTime;
        gumTime = state.gumTime;
        progress = state.progress;
        drumPause = state.drumPause;
        airTime = state.airTime;
        pace = state.pace;
        lastSafeDistance = state.lastSafeDistance;
        turnRate = state.turnRate;
        yaw = state.yaw;
        driftDirection = state.driftDirection;
        driftLevel = state.driftLevel;
        falls = state.falls;
        lap = state.lap;
        grounded = state.grounded;
        shield = state.shield;
        rescued = state.rescued;
        driftHeld = state.driftHeld;
        finished = state.finished;
        surface = state.surface;
        item = state.item;
        hooked = state.hooked < 0 ? null : race.karts().get(state.hooked);
        gummed = state.gummed < 0 ? null : race.karts().get(state.gummed);
        ground = state.ground < 0 ? null : race.turntables().get(state.ground);
    }

    /** Fills the lantern. */
    void light(Race race, float share) {
        if (abilityTime > 0f || lantern >= 1f || finished) {
            return;
        }
        float strength = race.meddler() == null ? 1f : race.meddler().light();
        lantern = Math.min(1f, lantern + share * strength);
        if (lantern >= 0.999f) {
            lantern = 1f;
            race.emit(RaceEvent.Type.ABILITY_READY, this, null, position, 1f);
        }
    }

    void endAbility(Race race) {
        if (abilityTime > 0f) {
            abilityTime = 0f;
            hooked = null;
            race.emit(RaceEvent.Type.ABILITY_ENDED, this, null, position, 1f);
        }
    }

    /** Swaps where two karts are and how they move. */
    void trade(Track track, Kart other) {
        float gap = track.ahead(place.distance, other.place.distance);
        progress += gap;
        other.progress -= gap;
        swap(position, other.position);
        swap(velocity, other.velocity);
        swap(carried, other.carried);
        Turntable turning = ground;
        ground = other.ground;
        other.ground = turning;
        swap(up, other.up);
        float number = yaw;
        yaw = other.yaw;
        other.yaw = number;
        number = place.distance;
        place.distance = other.place.distance;
        other.place.distance = number;
        number = place.side;
        place.side = other.place.side;
        other.place.side = number;
        number = lastSafeDistance;
        lastSafeDistance = other.lastSafeDistance;
        other.lastSafeDistance = number;
        boolean ground = grounded;
        grounded = other.grounded;
        other.grounded = ground;
        Surface under = surface;
        surface = other.surface;
        other.surface = under;
        endDrift();
        other.endDrift();
        recent.clear();
        other.recent.clear();
    }

    private static void swap(Vector3f a, Vector3f b) {
        float x = a.x;
        float y = a.y;
        float z = a.z;
        a.set(b);
        b.set(x, y, z);
    }

    /** @return how fast the kart moves in the world, which on turning ground is not its velocity */
    public Vector3f worldVelocity(Vector3f store) {
        return store.set(velocity).addLocal(carried);
    }

    /** Where a moment later it will be, for smooth drawing. */
    public Vector3f positionAhead(float seconds, Vector3f store) {
        return worldVelocity(store).multLocal(seconds).addLocal(position);
    }

    void placeAt(Track track, float distance, float side) {
        recent.clear();
        track.point(distance, side, position);
        track.direction(distance, forward);
        yaw = FastMath.atan2(forward.x, forward.z);
        place.distance = track.wrap(distance);
        place.side = side;
        lastSafeDistance = place.distance;
        velocity.zero();
        carried.zero();
        ground = null;
        track.normal(distance, side, up);
        grounded = true;
        surface = track.surface(distance, side);
        driftDirection = 0;
        driftTime = 0f;
        driftLevel = 0;
    }

    /** Ties two karts together. */
    void tie(Kart other, float seconds) {
        gummed = other;
        gumTime = seconds;
        other.gummed = this;
        other.gumTime = seconds;
    }

    void tearGum(Race race) {
        if (gummed != null) {
            race.emit(RaceEvent.Type.GUM_TORN, this, null, position, 1f);
            if (!race.isAlone()) {
                gummed.gummed = null;
            }
            gummed = null;
        }
    }

    /** @return how much the gum changes the top speed: it pulls the one behind and holds the one in front */
    private float pullOfGum(Track track) {
        if (gummed == null) {
            return 1f;
        }
        float gap = track.ahead(place.distance, gummed.place.distance);
        float pull = FastMath.clamp((Math.abs(gap) - 5f) / 18f, 0f, 1f);
        return gap > 0f ? 1f + 0.24f * pull : 1f - 0.14f * pull;
    }

    void boost(Race race, float usual) {
        float seconds = race.meddler() == null ? usual : usual * race.meddler().boost();
        boostAlone(race, seconds);
        if (gummed != null && gummed.controllable() && !race.isAlone()) {
            gummed.boostAlone(race, seconds);
        }
    }

    private void boostAlone(Race race, float seconds) {
        if (seconds > boostTime) {
            if (boostTime <= 0f) {
                race.emit(RaceEvent.Type.BOOST, this, null, position, seconds);
            }
            boostTime = seconds;
        }
        if (grounded && isLight(race) && !isNearGap(race.track())) {
            // So light that every push lifts it off the road.
            velocity.y += MOON_LEAP;
            grounded = false;
            airTime = 0f;
        }
        forward(forward);
        float target = TOP_SPEED * stats.speed * 1.2f;
        float missing = target - speed();
        if (missing > 0f) {
            velocity.addLocal(forward.x * missing * 0.5f, 0f, forward.z * missing * 0.5f);
        }
    }

    /** @return whether somebody who flies on from here could miss the road */
    private boolean isNearGap(Track track) {
        for (float ahead = 0f; ahead < 60f; ahead += 4f) {
            if (track.isGap(place.distance + ahead) || track.isOpenEdge(place.distance + ahead)) {
                return true;
            }
        }
        return false;
    }

    /** @return whether every push lifts it off the road */
    private boolean isLight(Race race) {
        return race.meddler() != null && race.meddler().rule() == Meddler.Card.MOON || race.trick(this) == Trick.FEATHER;
    }

    /** @return whether the hit had an effect */
    boolean hit(Race race) {
        boolean spins = hitAlone(race);
        if (spins && gummed != null) {
            gummed.hitAlone(race);
        }
        return spins;
    }

    private boolean hitAlone(Race race) {
        if (uses(Ability.NOSE_BALLOON) || safeTime > 0f || chargeTime > 0f || rescueTime > 0f) {
            return false;
        }
        if (shield) {
            shield = false;
            safeTime = 0.6f;
            race.emit(RaceEvent.Type.SHIELD_BROKEN, this, null, position, 1f);
            return false;
        }
        spinTime = SPIN_TIME;
        safeTime = SPIN_TIME + 1.5f;
        boostTime = 0f;
        endDrift();
        endAbility(race);
        light(race, 0.3f);
        velocity.x *= 0.45f;
        velocity.z *= 0.45f;
        race.emit(RaceEvent.Type.SPIN_OUT, this, null, position, 1f);
        return true;
    }

    private void endDrift() {
        driftDirection = 0;
        driftTime = 0f;
        driftLevel = 0;
    }

    void step(Race race, float dt) {
        Track track = race.track();
        boostTime = Math.max(0f, boostTime - dt);
        spinTime = Math.max(0f, spinTime - dt);
        slowTime = Math.max(0f, slowTime - dt);
        chargeTime = Math.max(0f, chargeTime - dt);
        safeTime = Math.max(0f, safeTime - dt);
        draftTime = Math.max(0f, draftTime - dt);
        closeCallTime = Math.max(0f, closeCallTime - dt);
        drumPause = Math.max(0f, drumPause - dt);
        if (abilityTime > 0f && abilityTime <= dt) {
            endAbility(race);
        }
        abilityTime = Math.max(0f, abilityTime - dt);
        if (gummed != null) {
            gumTime -= dt;
            if (gumTime <= 0f || rescueTime > 0f || finished || position.distanceSquared(gummed.position) > 60f * 60f) {
                tearGum(race);
            }
        }

        if (rescueTime > 0f) {
            rescueTime -= dt;
            if (!rescued && rescueTime < lowerTime) {
                rescued = true;
                float target = rescuePlace;
                progress += track.ahead(place.distance, target);
                placeAt(track, target, 0f);
                safeTime = 2.5f;
                race.emit(RaceEvent.Type.RESCUED, this, null, position, 1f);
            }
            if (!rescued) {
                velocity.y -= weight(race) * dt;
                position.addLocal(velocity.x * dt, velocity.y * dt, velocity.z * dt);
            }
            return;
        }

        boolean active = race.isRunning() && spinTime <= 0f;
        float throttle = active ? input.throttle : 0f;
        float brake = active ? input.brake : 0f;
        float steer = active ? FastMath.clamp(input.steer, -1f, 1f) : 0f;
        Trick trick = race.trick(this);
        if (trick == Trick.NO_BRAKES && active && (brake <= 0f || speed() > Trick.CRAWL)) {
            throttle = 1f;
            brake = 0f;
        }
        steering += (steer - steering) * Math.min(1f, dt * 10f);
        boolean canDrift = !uses(Ability.LANTERN_WINGS) && !uses(Ability.ACORN_COPTER);
        boolean driftPressed = active && input.drift && canDrift;
        // A floating kart is driven like one on the road.
        boolean driving = grounded || isHovering();

        forward(forward);
        right.set(-forward.z, 0f, forward.x);
        float ahead = velocity.x * forward.x + velocity.z * forward.z;
        float slip = velocity.x * right.x + velocity.z * right.z;

        if (driftPressed && !driftHeld && grounded) {
            velocity.y += isLight(race) && !isNearGap(race.track()) ? 6.2f : 3.6f;
            grounded = false;
            airTime = 0f;
            race.emit(RaceEvent.Type.HOP, this, null, position, 1f);
        }
        if (driftPressed && driftDirection == 0 && Math.abs(steer) > 0.3f
                && ahead > TOP_SPEED * 0.45f && spinTime <= 0f) {
            driftDirection = steer > 0f ? 1 : -1;
        }
        boolean onSlowGround = surface == Surface.SHOULDER && chargeTime <= 0f && boostTime <= 0f
                && !isHovering() && !uses(Ability.STRIPE_RUSH);
        if (driftDirection != 0) {
            if (!driftPressed) {
                int level = driftLevel;
                endDrift();
                if (level > 0) {
                    boost(race, DRIFT_BOOSTS[level - 1]);
                    light(race, 0.15f * level);
                    ahead = velocity.x * forward.x + velocity.z * forward.z;
                }
            } else if (ahead < TOP_SPEED * 0.35f || spinTime > 0f) {
                endDrift();
            } else if (grounded && !onSlowGround) {
                // Steering into the bend charges faster.
                float charge = race.meddler() == null ? 1f : race.meddler().charge();
                driftTime += dt * charge * (1f + 0.35f * steer * driftDirection);
                if (driftLevel < DRIFT_LEVELS.length && driftTime >= DRIFT_LEVELS[driftLevel]) {
                    driftLevel++;
                    race.emit(RaceEvent.Type.DRIFT_LEVEL, this, null, position, driftLevel);
                }
            }
        }
        driftHeld = driftPressed;

        float grip = isHovering() ? 0.45f : grounded ? surface.grip() : 0.12f;
        if (grounded && race.meddler() != null) {
            grip *= race.meddler().grip();
        }
        boolean inSnow = race.snow() != null && grounded && !isHovering();
        if (inSnow) {
            grip *= race.snow().grip(this);
        }
        if (driving) {
            float top = TOP_SPEED * stats.speed * race.speedFactor(this);
            if (chargeTime > 0f) {
                top *= 1.35f;
            } else {
                if (boostTime > 0f) {
                    top *= 1.32f;
                } else {
                    top *= isHovering() ? 1f : surface.speed();
                    if (inSnow) {
                        top *= race.snow().speed(this);
                    }
                }
                if (slowTime > 0f) {
                    top *= 0.6f;
                }
            }
            if (trick == Trick.NO_BRAKES) {
                top *= Trick.RUSH;
            }
            if (race.wind() != null) {
                top *= race.wind().pace(this, forward);
            }
            if (uses(Ability.STRIPE_RUSH)) {
                top = Math.max(top, TOP_SPEED * 1.45f);
            } else if (uses(Ability.LANTERN_WINGS)) {
                top = Math.max(top, TOP_SPEED * 1.12f);
            } else if (uses(Ability.ACORN_COPTER)) {
                top = Math.max(top, TOP_SPEED * 1.1f);
            } else if (draftTime > 0f) {
                top *= 1.12f;
            }
            top *= pullOfGum(track);
            if (hooked != null) {
                top = Math.max(top, hooked.speed() + 14f);
            }
            float power = 15f * stats.acceleration * (boostTime > 0f || chargeTime > 0f ? 3f : 1f);
            if (hooked != null || uses(Ability.STRIPE_RUSH)) {
                power *= 3f;
                throttle = active ? 1f : 0f;
            }
            if (boostTime > 0f || chargeTime > 0f) {
                throttle = Math.max(throttle, active ? 1f : 0f);
            }
            if (ahead > top) {
                ahead = Math.max(top, ahead - (onSlowGround ? 30f : 9f) * dt);
            } else if (throttle > 0f) {
                float share = Math.max(0f, ahead) / top;
                ahead = Math.min(top, ahead + throttle * power * (1.06f - share * share) * dt);
            }
            if (brake > 0f) {
                ahead = ahead > 0f
                        ? Math.max(0f, ahead - 34f * brake * dt)
                        : Math.max(-7f, ahead - 9f * brake * dt);
            } else if (throttle <= 0f) {
                float drag = (spinTime > 0f ? 14f : 6f) * dt;
                ahead = Math.abs(ahead) <= drag ? 0f : ahead - Math.signum(ahead) * drag;
            }
        }

        float turn;
        if (driftDirection != 0) {
            turn = driftDirection * (1.05f + 0.75f * steer * driftDirection);
        } else {
            float pace = Math.abs(ahead) / TOP_SPEED;
            // Turning needs some speed, and gets wider near the top speed.
            turn = steering * Math.min(1f, pace * 5f) * (2.1f - 0.75f * Math.min(1.2f, pace));
            if (ahead < 0f) {
                turn = -turn;
            }
        }
        float agility = driving ? 1f : 0.45f;
        if (uses(Ability.LANTERN_WINGS) || uses(Ability.NOSE_BALLOON)) {
            agility = 0.8f;
        }
        turn *= stats.handling * agility;
        yaw -= turn * dt;
        yaw += towardsHook(track) * dt;
        yaw = FastMath.normalize(yaw, -FastMath.PI, FastMath.PI);

        if (driving) {
            // Tyres push the motion back towards where the kart points. Most of the energy is kept.
            float hold = (driftDirection != 0 ? 4.6f : 9.5f) * grip;
            float before = slip * slip;
            slip *= FastMath.exp(-hold * dt);
            if (ahead > 1f) {
                float regained = driftDirection != 0 ? 0.92f : 0.75f;
                ahead = FastMath.sqrt(ahead * ahead + (before - slip * slip) * regained);
            }
        }
        velocity.x = forward.x * ahead + right.x * slip;
        velocity.z = forward.z * ahead + right.z * slip;

        if (race.wind() != null) {
            race.wind().push(this, dt);
        }
        move(race, track, dt);
        if (!race.isReplaying()) {
            recent.record(this, dt);
        }
    }

    /**
     * Turning ground carries the kart along. The velocity is measured against that ground, so it
     * changes when the kart gets on or off, and whoever leaves in the direction of the turn is faster.
     */
    private void ride(Race race, float dt) {
        Turntable now = grounded && !isHovering() ? race.turntableAt(place.distance, place.side) : null;
        if (now != ground) {
            velocity.addLocal(carried.x, 0f, carried.z);
            if (now == null) {
                carried.zero();
            } else {
                now.speedAt(position, carried);
                velocity.subtractLocal(carried.x, 0f, carried.z);
            }
            ground = now;
        }
        turnRate = 0f;
        if (now == null) {
            return;
        }
        now.speedAt(position, carried);
        turnRate = now.rate;
        float turned = now.rate * dt;
        yaw = FastMath.normalize(yaw + turned, -FastMath.PI, FastMath.PI);
        float x = velocity.x;
        velocity.x = x + velocity.z * turned;
        velocity.z -= x * turned;
    }

    /** What stands in the middle of a carousel pushes the kart away. */
    private void collideWithHub(Race race, Track track) {
        for (Turntable turntable : race.turntables()) {
            // The ground there never moves inwards, so the frame of the velocity does not matter.
            float inward = Math.max(turntable.keepOut(position, velocity, RADIUS, 0.3f),
                    turntable.keepIn(position, velocity, RADIUS, 0.1f));
            if (inward < 0f) {
                continue;
            }
            if (inward > 3f) {
                endDrift();
                race.emit(RaceEvent.Type.WALL_HIT, this, null, position, inward);
            }
        }
    }

    private void move(Race race, Track track, float dt) {
        float before = place.distance;
        float sideBefore = place.side;
        ride(race, dt);
        position.x += (velocity.x + carried.x) * dt;
        position.z += (velocity.z + carried.z) * dt;
        collideWithHub(race, track);
        track.locate(position, before, place);
        track.changeRoad(position, place, race.openRoads());

        collideWithBarrier(race, track, dt);
        collideWithStep(race, track, before, sideBefore);

        progress += track.ahead(before, place.distance);
        surface = race.surface(place.distance, place.side, position.y);
        for (Hoop hoop : race.hoops()) {
            if (hoop.isEntered(this, before)) {
                boost(race, Hoop.BOOST);
                light(race, Hoop.LIGHT);
                race.emit(RaceEvent.Type.HOOP, this, null, position, 1f);
            }
        }
        if (isHovering()) {
            hover(race, dt);
            return;
        }
        if (surface == Surface.NONE) {
            grounded = false;
        }
        if (!grounded) {
            fall(race, dt);
            if (position.y < track.definition().rescueHeight
                    || position.y < track.roadHeight(place.distance, 0f) - 14f) {
                startRescue(race, track);
                endDrift();
                boostTime = 0f;
                chargeTime = 0f;
                endAbility(race);
                race.emit(RaceEvent.Type.FELL, this, null, position, 1f);
                return;
            }
        }
        if (surface == Surface.NONE) {
            return;
        }

        float ground = track.height(place.distance, place.side);
        // Before the lava, which may lie over the mouth of a geyser.
        Tile tile = track.tileAt(place.distance, place.side);
        if (tile != null && tile.throwsFar() && tile.isOn(race.beat()) && drumPause <= 0f
                && position.y - Math.max(ground, race.lavaHeight()) < DRUM_REACH) {
            fly(race, track, tile);
            return;
        }
        if (race.isBelowLava(ground) && position.y <= race.lavaHeight()) {
            hopOnLava(race);
            return;
        }
        if (grounded) {
            float free = position.y + velocity.y * dt - 0.5f * weight(race) * dt * dt;
            if (free > ground + 0.03f) {
                grounded = false;
                airTime = 0f;
                fall(race, dt);
            } else {
                float pace = FastMath.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
                velocity.y = FastMath.clamp((ground - position.y) / dt, -16f, pace * MAX_SLOPE);
                position.y = ground;
            }
        } else {
            if (position.y <= ground) {
                float impact = -velocity.y;
                position.y = ground;
                velocity.y = 0f;
                grounded = true;
                if (impact > 4f) {
                    race.emit(RaceEvent.Type.LAND, this, null, position, impact);
                }
                // For a light kart every hop is long, which is no jump yet.
                float jump = 0.7f * GRAVITY / weight(race);
                if (airTime > jump && controllable()) {
                    boost(race, 0.6f);
                    light(race, 0.12f);
                }
                airTime = 0f;
            }
        }
        if (grounded) {
            track.normal(place.distance, place.side, normal);
            if (!track.isOpenEdge(place.distance)) {
                lastSafeDistance = place.distance;
            }
            if (surface == Surface.BOOST) {
                boost(race, 1.1f);
            }
        } else {
            normal.set(Vector3f.UNIT_Y);
        }
        // Drums also catch karts that hop or bounce over them, which would land in the pit.
        if (tile != null && tile.kind == Tile.Kind.DRUM && drumPause <= 0f && position.y - ground < DRUM_REACH) {
            jump(race, track, tile.isOn(race.beat()));
        }
        float follow = Math.min(1f, dt * (grounded ? 14f : 2f));
        up.interpolateLocal(normal, follow).normalizeLocal();
    }

    /** Whoever falls into the same pit again, or any beginner, goes on behind it. */
    private void startRescue(Race race, Track track) {
        // The last safe place may be far away for whoever flew here, or behind the pit for whoever rolled back.
        float start = track.isOpenEdge(place.distance) ? place.distance : lastSafeDistance;
        float behind = track.pointAfterPit(start);
        boolean samePit = progress - fellAt < SAME_PLACE && Math.abs(track.ahead(pitEnd, behind)) < 3f;
        falls = samePit ? falls + 1 : 1;
        fellAt = progress;
        pitEnd = behind;
        boolean carried = falls >= (race.isEasy() ? 1 : MOST_FALLS) && behind != start;
        lowerTime = carried ? CARRY_TIME : LOWER_TIME;
        rescuePlace = carried ? behind : track.rescuePoint(track.isGap(place.distance) ? place.distance : lastSafeDistance);
        if (carried) {
            falls = 0;
        }
        rescueTime = LOST_TIME + lowerTime;
        rescued = false;
    }

    /** A drum throws the kart up, always far enough for the pit behind it. */
    private void jump(Race race, Track track, boolean onBeat) {
        velocity.y = onBeat ? HIGH_JUMP : LOW_JUMP;
        drumPause = 0.6f;
        grounded = false;
        airTime = 0f;
        endDrift();
        track.direction(place.distance, normal);
        float missing = JUMP_SPEED - velocity.x * normal.x - velocity.z * normal.z;
        if (missing > 0f) {
            velocity.addLocal(normal.x * missing, 0f, normal.z * missing);
        }
        race.emit(RaceEvent.Type.DRUM_HIT, this, null, position, onBeat ? 1f : 0f);
    }

    /** A geyser or trampoline throws the kart along the road, whichever way it came. */
    private void fly(Race race, Track track, Tile geyser) {
        velocity.y = geyser.lift;
        drumPause = 0.6f;
        grounded = false;
        airTime = 0f;
        endDrift();
        track.direction(place.distance, normal);
        float pace = Math.max(geyser.pace, velocity.x * normal.x + velocity.z * normal.z);
        velocity.x = normal.x * pace;
        velocity.z = normal.z * pace;
        race.emit(geyser.kind == Tile.Kind.GEYSER ? RaceEvent.Type.GEYSER : RaceEvent.Type.TRAMPOLINE, this, null,
                position, 1f);
    }

    /** Lava throws the kart up again at once. Only somebody in a hurry keeps the speed. */
    private void hopOnLava(Race race) {
        position.y = race.lavaHeight();
        velocity.y = LAVA_HOP;
        grounded = false;
        airTime = 0f;
        endDrift();
        forward(normal);
        float ahead = velocity.x * normal.x + velocity.z * normal.z;
        boolean canDrive = controllable();
        if (boostTime > 0f || chargeTime > 0f || uses(Ability.STRIPE_RUSH)) {
            ahead = Math.max(ahead, TOP_SPEED);
        } else if (canDrive && input.brake > 0f && ahead < 4f) {
            ahead = -6f;
        } else {
            ahead *= LAVA_LOSS;
            if (canDrive && input.throttle > 0f) {
                ahead = Math.max(ahead, LAVA_SPEED * input.throttle);
            }
        }
        velocity.x = normal.x * ahead;
        velocity.z = normal.z * ahead;
        up.set(Vector3f.UNIT_Y);
        race.emit(RaceEvent.Type.BURNT, this, null, position, 1f);
    }

    /** Turns the kart to a line that passes beside the kart at the other end of the rope. */
    private float towardsHook(Track track) {
        if (hooked == null) {
            return 0f;
        }
        track.direction(hooked.place.distance, normal);
        float side = place.side >= hooked.place.side ? 2.3f : -2.3f;
        if (Math.abs(hooked.place.side + side) > track.halfWidth(hooked.place.distance)) {
            side = -side;
        }
        float ex = hooked.position.x - normal.z * side - position.x;
        float ez = hooked.position.z + normal.x * side - position.z;
        float error = FastMath.normalize(FastMath.atan2(ex, ez) - yaw, -FastMath.PI, FastMath.PI);
        return FastMath.clamp(error * 5f, -2f, 2f);
    }

    /** Floats above the road, also where the road is missing. */
    private void hover(Race race, float dt) {
        Track track = race.track();
        float floor = surface == Surface.NONE ? track.roadHeight(place.distance, place.side)
                : Math.max(race.lavaHeight(), track.height(place.distance, place.side));
        float wanted = FastMath.clamp((floor + ability.height - position.y) * 6f, -9f, 11f);
        velocity.y += (wanted - velocity.y) * Math.min(1f, dt * 14f);
        position.y = Math.max(floor + 0.05f, position.y + velocity.y * dt);
        grounded = false;
        airTime = 0f;
        up.interpolateLocal(Vector3f.UNIT_Y, Math.min(1f, dt * 5f)).normalizeLocal();
    }

    private float weight(Race race) {
        float share = race.meddler() == null ? 1f : race.meddler().weight();
        if (race.trick(this) == Trick.FEATHER) {
            share = Math.min(share, Trick.WEIGHT);
        }
        return GRAVITY * share;
    }

    private void fall(Race race, float dt) {
        airTime += dt;
        velocity.y -= weight(race) * dt;
        position.y += velocity.y * dt;
    }

    /** Stops the kart at the side of a ramp and at the far side of a gap. */
    private void collideWithStep(Race race, Track track, float distance, float side) {
        if (race.surface(place.distance, place.side, position.y) == Surface.NONE) {
            return;
        }
        float allowed = track.isGap(distance) ? GAP_HELP : STEP_HEIGHT;
        if (track.height(place.distance, place.side) - position.y <= allowed) {
            return;
        }
        float impact;
        if (!track.isGap(distance) && track.height(place.distance, side) - position.y <= allowed) {
            // Only the sideways motion runs into the step, so the kart slides along it.
            track.direction(place.distance, normal);
            float outward = -velocity.x * normal.z + velocity.z * normal.x;
            velocity.x += normal.z * outward * 1.2f;
            velocity.z -= normal.x * outward * 1.2f;
            impact = Math.abs(outward);
            place.side = side;
        } else {
            impact = FastMath.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
            velocity.x *= -0.2f;
            velocity.z *= -0.2f;
            place.distance = distance;
            place.side = side;
        }
        track.point(place.distance, place.side, normal);
        position.x = normal.x;
        position.z = normal.z;
        if (impact > 3f) {
            endDrift();
            race.emit(RaceEvent.Type.WALL_HIT, this, null, position, impact);
        }
    }

    private void collideWithBarrier(Race race, Track track, float dt) {
        // Where there is no barrier, a flying kart still can not leave for good.
        boolean open = track.isOpenEdge(place.distance);
        float limit = track.barrier(place.distance) - RADIUS + (open ? OPEN_EDGE_ROOM : 0f);
        float outside = Math.abs(place.side) - limit;
        if (outside <= 0f) {
            return;
        }
        // One that comes back from beyond an open edge glides in instead of jumping.
        float excess = outside > 0.5f ? Math.min(outside, RETURN_SPEED * dt) : outside;
        float sign = Math.signum(place.side);
        track.direction(place.distance, normal);
        float rightX = -normal.z;
        float rightZ = normal.x;
        position.x -= rightX * sign * excess;
        position.z -= rightZ * sign * excess;
        place.side -= sign * excess;
        float outward = (velocity.x * rightX + velocity.z * rightZ) * sign;
        if (outward > 0f) {
            boolean onWall = uses(Ability.STRIPE_RUSH);
            float push = outward * (onWall ? 1f : 1.3f) * sign;
            velocity.x -= rightX * push;
            velocity.z -= rightZ * push;
            if (outward > 3f && !onWall && !open) {
                float scrub = Math.max(0.6f, 1f - outward * 0.02f);
                velocity.x *= scrub;
                velocity.z *= scrub;
                endDrift();
                race.emit(RaceEvent.Type.WALL_HIT, this, null, position, outward);
            }
        }
    }
}
