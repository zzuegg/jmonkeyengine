package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.Random;
import monkeykart.track.Tile;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;

/** Drives a kart with the same controls as a player. */
public final class ComputerDriver {

    /** How far from the middle of a gear the best line is, as a share of its radius. Closer in, it throws karts off. */
    private static final float GEAR_LINE = 0.5f;

    private final Race race;
    private final Kart kart;
    private final float skill;
    private final Random random;
    private final Vector3f target = new Vector3f();
    private final Vector3f point = new Vector3f();
    private final Vector3f drift = new Vector3f();
    /** Where on the road this driver likes to be, so that the field spreads out. */
    private final float preference;
    private float wander;
    /** How far beside its line it drives, to be in a rut. */
    private float rut;
    private float wanderTarget;
    private float decision;
    private float itemDelay = 1f;
    private float abilityDelay = 1f;
    private float stuck;
    /** The side road that the driver has thought about last, and the decision. */
    private int decidedRoad;
    private boolean takesRoad;
    private float reversing;
    /** The kart that should get the parcel, or null. */
    private Kart prey;
    /** Seconds until the driver thinks of throwing the mango. */
    private float throwDelay;

    ComputerDriver(Race race, Kart kart, float skill, long seed) {
        this.race = race;
        this.kart = kart;
        this.skill = FastMath.clamp(skill, 0f, 1f);
        this.random = new Random(seed);
        this.preference = random.nextFloat() * 0.8f - 0.4f;
    }

    public Kart kart() {
        return kart;
    }

    public float skill() {
        return skill;
    }

    void update(float dt) {
        KartInput input = kart.input;
        Track track = race.track();
        input.useItem = false;
        input.useAbility = false;
        input.lookBack = false;
        input.brake = 0f;
        input.throttle = race.isRunning() ? 1f : 0f;
        if (!race.isRunning() || !kart.controllable()) {
            input.steer = 0f;
            input.drift = false;
            return;
        }

        decision -= dt;
        if (decision <= 0f) {
            decision = 1f + random.nextFloat() * 2f;
            wanderTarget = (random.nextFloat() - 0.5f) * (0.7f - 0.4f * skill);
        }
        wander += (wanderTarget - wander) * dt;

        float speed = kart.speed();
        float distance = chooseRoad(track, kart.place.distance);
        float look = 5f + Math.max(0f, speed) * 0.42f;
        if (isOnGears(track, distance)) {
            look = Math.min(look, 9f);
        }
        float ahead = distance + look;
        float bend = averageCurvature(track, ahead, 14f);
        float half = track.halfWidth(ahead);

        // Narrow roads leave less room to cut a bend.
        float inside = 0.62f * Math.min(1f, (half - 2f) / 5f);
        float side = FastMath.clamp(bend * 28f, -inside, inside) * (0.5f + 0.5f * skill)
                + (preference + wander) * 0.55f;
        side = FastMath.clamp(side, -0.75f, 0.75f) * half;
        // The way to a place ahead cuts the bend, which narrow roads have no room for.
        float room = Math.max(0.5f, track.barrier(ahead) - 2.2f - look * look * Math.abs(bend) / 4f);
        side = FastMath.clamp(side, -room, room);
        side = followRuts(track, ahead, side, half, dt);
        side = aimForTurntable(track, side, look);
        side = playWithParcel(track, side, half);
        side = playHeist(track, side, half, dt);
        side = avoid(track, side, half);
        side = staySafeOnTurntable(track, side, look);
        side = aimForRamp(track, side);
        side = aimForTiles(track, side);
        side = aimForGong(track, side);
        if (track.roadAt(track.wrap(ahead)) == 0) {
            side = aimForFork(track, side);
        }

        track.point(ahead, side, target);
        allowForTurning(distance, look, side, look / Math.max(10f, speed));
        float wanted = FastMath.atan2(target.x - kart.position.x, target.z - kart.position.z);
        float heading = kart.yaw;
        if (kart.driftDirection != 0) {
            // While drifting the kart moves outwards from where it points.
            heading = FastMath.atan2(kart.velocity.x, kart.velocity.z);
        }
        float error = FastMath.normalize(heading - wanted, -FastMath.PI, FastMath.PI);
        input.steer = FastMath.clamp(error * 3.2f + 0.6f * kart.turnRate, -1f, 1f);

        drift(track, input, distance, speed, error);
        brakeForBends(track, input, distance, speed);
        unstick(input, dt, speed);
        useItem(track, input, dt);
        useAbility(track, input, dt);
    }

    /** Looks for snow that others have pressed down, close to where the driver wants to be. */
    private float followRuts(Track track, float ahead, float side, float half, float dt) {
        if (race.snow() == null || track.roadAt(track.wrap(ahead)) != 0) {
            return side;
        }
        float best = race.snow().bestNear(track.wrap(ahead), side, 1f + 1.6f * skill, half - 1.2f);
        rut += (best - rut) * Math.min(1f, dt * 5f);
        return side + rut;
    }

    /** Turning ground carries the kart aside on the way to the target, so the driver aims beside it. */
    private void allowForTurning(float distance, float look, float side, float time) {
        if (race.turntables().isEmpty() || !kart.grounded) {
            return;
        }
        int parts = 4;
        for (int i = 0; i < parts; i++) {
            float share = (i + 0.5f) / parts;
            float along = distance + share * look;
            float across = FastMath.interpolateLinear(share, kart.place.side, side);
            Turntable turntable = race.turntableAt(race.track().wrap(along), across);
            if (turntable != null) {
                race.track().point(along, across, point);
                turntable.speedAt(point, drift);
                target.subtractLocal(drift.x * time / parts, 0f, drift.z * time / parts);
            }
        }
    }

    private void useAbility(Track track, KartInput input, float dt) {
        if (kart.lantern < 1f || kart.abilityTime > 0f) {
            abilityDelay = 0.8f + random.nextFloat() * 4f * (1.3f - skill);
            return;
        }
        abilityDelay -= dt;
        if (abilityDelay > 0f) {
            return;
        }
        float distance = kart.place.distance;
        boolean straight = Math.abs(averageCurvature(track, distance + 25f, 40f)) < 0.012f;
        switch (kart.ability) {
            case CHEST_DRUM:
                int near = 0;
                for (Kart other : race.karts()) {
                    if (other != kart && other.position.distanceSquared(kart.position) < 9f * 9f) {
                        near++;
                    }
                }
                input.useAbility = near > 1 || near == 1 && abilityDelay < -6f;
                break;
            case LANTERN_WINGS:
            case STRIPE_RUSH:
                input.useAbility = straight && kart.grounded;
                break;
            case QUICK_FIX:
                input.useAbility = straight && race.canBuild(kart) && Math.abs(kart.place.side) < track.halfWidth(distance) - 1.5f
                        && !track.isOpenEdge(distance);
                break;
            case TAIL_HOOK:
            case HAT_TRICK:
            case SNATCH:
                Kart target = race.targetOf(kart);
                boolean fair = kart.ability == Ability.SNATCH ? kart.item == null
                        : target != null && track.ahead(distance, target.place.distance) > 9f && kart.grounded
                        && !track.isOpenEdge(distance);
                input.useAbility = target != null && fair;
                break;
            default:
                input.useAbility = true;
                break;
        }
    }

    /** @param ahead metres to the fork @return whether to leave the main road there */
    private boolean wantsRoad(Track track, int road, float ahead) {
        float luck = random.nextFloat();
        TrackDefinition.SideRoad definition = track.definition().sideRoads.get(road - 1);
        float speed = Math.max(18f, kart.speed());
        if (!holds(track, road, ahead, speed)) {
            return false;
        }
        if (race.wind() != null && definition.windy) {
            // Good drivers have listened to the bells.
            boolean isFast = race.wind().gain(road, ahead / speed, speed) > 0.05f;
            return isFast == luck < 0.55f + 0.45f * skill;
        }
        return luck < 0.3f + 0.5f * skill + definition.draw;
    }

    /** @return whether all floors of a side road are there when this kart crosses them */
    private boolean holds(Track track, int road, float ahead, float speed) {
        for (Tile tile : track.tiles()) {
            if (tile.kind != Tile.Kind.FLOOR || track.roadAt(tile.start) != road) {
                continue;
            }
            float way = ahead + tile.start - track.at(road, 0f);
            float arrival = race.beat() + way / speed * race.beatRate();
            // Some time is left for bends and for whoever is in the way.
            if (!tile.isOn(arrival - 0.5f, arrival + (tile.length / speed + 0.12f * way / speed) * race.beatRate() + 0.5f)) {
                return false;
            }
        }
        return true;
    }

    /** Decides at each fork which way to go. @return the place as a distance on the chosen road */
    private float chooseRoad(Track track, float distance) {
        if (track.roadAt(distance) > 0) {
            return distance;
        }
        for (int r = 1; r <= track.sideRoadCount(); r++) {
            float ahead = track.ahead(distance, track.at(r, 0f));
            if (ahead < -25f || ahead > 70f || (race.openRoads() >> r - 1 & 1) == 0) {
                continue;
            }
            if (decidedRoad != r) {
                decidedRoad = r;
                takesRoad = wantsRoad(track, r, Math.max(0f, ahead));
            }
            return takesRoad ? track.at(r, 0f) - ahead : distance;
        }
        decidedRoad = 0;
        return distance;
    }

    private static float averageCurvature(Track track, float distance, float span) {
        float sum = 0f;
        for (int i = -2; i <= 2; i++) {
            sum += track.curvature(distance + i * span / 4f);
        }
        return sum / 5f;
    }

    private void drift(Track track, KartInput input, float distance, float speed, float error) {
        float near = averageCurvature(track, distance + speed * 0.35f, 10f);
        float far = averageCurvature(track, distance + speed * 1.1f, 10f);
        if (kart.driftDirection == 0) {
            boolean bendAhead = Math.abs(near) > 0.021f && near * far > 0f && Math.abs(far) > 0.014f;
            boolean pointingRight = Math.abs(error) < 0.5f && input.steer * near > 0.25f * Math.abs(near);
            input.drift = skill > 0.25f && bendAhead && pointingRight && speed > Kart.TOP_SPEED * 0.7f;
        } else {
            boolean bendOver = near * kart.driftDirection < 0.009f;
            boolean tooFarIn = error * kart.driftDirection < -0.35f;
            input.drift = !bendOver && !tooFarIn;
        }
    }

    private void brakeForBends(Track track, KartInput input, float distance, float speed) {
        float sharpest = 0f;
        for (float d = 4f; d < speed * 0.9f; d += 4f) {
            sharpest = Math.max(sharpest, Math.abs(track.curvature(distance + d)));
        }
        // The turn rate at speed is about 1.3 radians per second, more when drifting.
        float limit = 1.45f / Math.max(sharpest, 0.001f);
        if (speed > limit * 1.15f && speed > 10f) {
            input.throttle = 0f;
            input.brake = speed > limit * 1.4f ? 0.7f : 0f;
        }
    }

    /** Steers around peels, and around slower karts. */
    private float avoid(Track track, float side, float half) {
        float result = side;
        for (Projectile p : race.projectiles()) {
            float gap = track.ahead(kart.place.distance, p.place.distance);
            if (p.resting && sameRoad(track, p.place.distance) && gap > 0f && gap < 10f + 16f * skill
                    && isInTheWay(p.place.side, result)) {
                // Past it on the side where the kart is, but always on the road.
                float away = kart.place.side >= p.place.side ? 1f : -1f;
                if (Math.abs(p.place.side + away * 2.6f) > half * 0.85f) {
                    away = -away;
                }
                result = p.place.side + away * 2.6f;
            }
        }
        for (Projectile p : race.projectiles()) {
            float gap = track.ahead(kart.place.distance, p.place.distance);
            if (p.type == ItemType.ECHO_MASK && p.owner != kart && gap > 0f && gap < 14f + 30f * skill
                    && sameRoad(track, p.place.distance) && Math.abs(p.place.side - result) < 2.8f) {
                float away = kart.place.side >= p.place.side ? 1f : -1f;
                if (Math.abs(p.place.side + away * 2.8f) > half * 0.85f) {
                    away = -away;
                }
                result = p.place.side + away * 2.8f;
            }
        }
        for (Creature creature : race.creatures()) {
            float gap = track.ahead(kart.place.distance, creature.danger.distance);
            // Drivers cut it close at a snapvine, which often misses.
            float room = creature instanceof Snapvine ? creature.dangerReach * (0.55f + 0.35f * skill)
                    : creature.dangerReach + 0.5f;
            float danger = creature.dangerSide(race, Math.max(0f, gap) / Math.max(8f, kart.speed()));
            float apart = danger - result;
            if (creature.dangerReach > 0f && creature.isOut(race) && gap > -1f && gap < 12f + 18f * skill
                    && Math.abs(apart) < room && sameRoad(track, creature.danger.distance)) {
                // Past it on the nearer side, but always on the road.
                float away = apart > 0f ? -1f : 1f;
                if (Math.abs(danger + away * room) > half * 0.9f) {
                    away = -away;
                }
                result = danger + away * room;
            }
        }
        for (Kart other : race.karts()) {
            float gap = track.ahead(kart.place.distance, other.place.distance);
            if (other != kart && other != prey && gap > 0.5f && gap < 7f && sameRoad(track, other.place.distance)
                    && other.speed() < kart.speed() + 0.5f
                    && Math.abs(other.place.side - kart.place.side) < 1.7f) {
                float away = kart.place.side >= other.place.side ? 1f : -1f;
                result = other.place.side + away * 2.3f;
            }
        }
        return FastMath.clamp(result, -half * 0.85f, half * 0.85f);
    }

    /** Whoever has the parcel wants to touch somebody, and everybody else wants to be far away at the end. */
    private float playWithParcel(Track track, float side, float half) {
        prey = null;
        Parcel parcel = race.parcel();
        if (parcel == null || !parcel.isDelivered()) {
            return side;
        }
        float room = half * 0.85f;
        if (parcel.holder != kart) {
            Kart holder = parcel.holder;
            float gap = track.ahead(kart.place.distance, holder.place.distance);
            if (Math.abs(gap) < 9f && sameRoad(track, holder.place.distance)
                    && Math.abs(holder.place.side - side) < 3.5f) {
                float away = kart.place.side >= holder.place.side ? 3.5f : -3.5f;
                if (Math.abs(holder.place.side + away) > room) {
                    away = -away;
                }
                return holder.place.side + away;
            }
            return side;
        }
        float shortest = 22f;
        for (Kart other : race.karts()) {
            float gap = track.ahead(kart.place.distance, other.place.distance);
            if (other != kart && !other.finished && other.rescueTime <= 0f && Math.abs(gap) < shortest
                    && sameRoad(track, other.place.distance)) {
                shortest = Math.abs(gap);
                prey = other;
            }
        }
        if (prey == null) {
            return side;
        }
        if (track.ahead(kart.place.distance, prey.place.distance) < -1.5f && parcel.fuse < 4f + 4f * skill
                && canWait(track)) {
            // Waits for whoever is behind.
            kart.input.throttle = 0f;
        }
        return FastMath.clamp(prey.place.side, -room, room);
    }

    /** Goes for the golden mango, protects a partner who has it, or waits for whoever brings it. */
    private float playHeist(Track track, float side, float half, float dt) {
        Heist heist = race.heist();
        if (heist == null || heist.winner() >= 0) {
            return side;
        }
        float room = half * 0.85f;
        float gap = heist.gapFrom(kart);
        Kart carrier = heist.carrier();
        if (carrier == kart) {
            throwDelay -= dt;
            boolean isChased = false;
            for (Kart other : race.karts()) {
                float behind = track.ahead(other.place.distance, kart.place.distance);
                isChased |= !Heist.isTogether(kart, other) && behind > -1f && behind < 6f
                        && Math.abs(other.place.side - kart.place.side) < 5f;
            }
            if (isChased && throwDelay <= 0f && heist.partnerOf(kart) != null) {
                kart.input.useItem = true;
            }
            return side;
        }
        throwDelay = 0.6f + random.nextFloat() * 3f * (1.3f - skill);
        boolean isOnRoad = sameRoad(track, heist.place.distance);
        if (carrier == null) {
            if (gap > 0f && gap < 50f && isOnRoad && !heist.isFlying()) {
                return FastMath.clamp(heist.place.side, -room, room);
            }
        } else if (!Heist.isTogether(kart, carrier)) {
            if (Math.abs(gap) < 28f && isOnRoad) {
                // Into the way of the carrier, or into its back.
                prey = carrier;
                side = FastMath.clamp(carrier.place.side, -room, room);
            }
        }
        // Nobody wins far in front of the mango.
        float early = carrier != null && Heist.isTogether(kart, carrier) ? 14f : 2f;
        if (gap < -early && canWait(track)) {
            kart.input.throttle = 0f;
        }
        return side;
    }

    /** @return whether nothing lies ahead that needs speed */
    private boolean canWait(Track track) {
        float distance = kart.place.distance;
        if (kart.speed() < 12f || !kart.grounded || isOnGears(track, distance + 20f)) {
            return false;
        }
        for (float d = 0f; d < 50f; d += 4f) {
            if (track.isGap(distance + d) || track.isOpenEdge(distance + d)) {
                return false;
            }
        }
        return true;
    }

    /** @return whether something is where the driver wants to be, or on the way there */
    private boolean isInTheWay(float place, float wanted) {
        return Math.abs(place - wanted) < 1.9f || (place - wanted) * (place - kart.place.side) < 0f;
    }

    private boolean sameRoad(Track track, float distance) {
        return track.roadAt(distance) == track.roadAt(kart.place.distance);
    }

    /** Moves over to the edge at which the chosen side road leaves. */
    private float aimForFork(Track track, float side) {
        if (decidedRoad == 0 || !takesRoad || track.roadAt(kart.place.distance) > 0) {
            return side;
        }
        float fork = track.at(decidedRoad, 0f);
        float gap = track.ahead(kart.place.distance, fork);
        if (gap < -4f || gap > 60f) {
            return side;
        }
        float edge = track.definition().sideRoads.get(decidedRoad - 1).fromSide
                * track.halfWidth(track.mainDistance(fork));
        return side + (edge - side) * FastMath.clamp((60f - gap) / 35f, 0f, 1f);
    }

    /** @return whether the kart is among turning teeth, where drivers have to look closely */
    private boolean isOnGears(Track track, float distance) {
        for (Turntable turntable : race.turntables()) {
            if (turntable.teeth > 0 && Math.abs(track.ahead(distance, turntable.distance)) < turntable.radius + 8f
                    && track.roadAt(track.wrap(distance)) == 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Takes the side of a carousel or gear that turns in the direction of the race.
     *
     * @param look how far ahead the driver aims
     */
    private float aimForTurntable(Track track, float side, float look) {
        if (track.roadAt(kart.place.distance) != 0) {
            return side;
        }
        boolean middle = false;
        for (Turntable turntable : race.turntables()) {
            float gap = track.ahead(kart.place.distance, turntable.distance);
            if (turntable.teeth > 0) {
                // The way from one gear to the next is in the middle, where they touch.
                float reach = turntable.radius + 0.5f * Turntable.TOOTH;
                float along = (look - gap) / reach;
                if (Math.abs(along) <= 1f) {
                    return turntable.direction(race) * GEAR_LINE * turntable.radius * (1f - along * along);
                }
                if (along > -2f && along < 1.8f) {
                    // On the way to the first gear or from the last one.
                    middle = true;
                }
                continue;
            }
            if (gap > turntable.radius + 28f || gap < -0.35f * turntable.radius) {
                continue;
            }
            float with = turntable.direction(race);
            if (skill < 0.4f) {
                // Beginners do not notice which way it turns.
                with = kart.place.side >= 0f ? 1f : -1f;
            }
            return with * ((turntable.hub + turntable.radius) / 2f + 0.5f) + 2f * preference;
        }
        return middle ? FastMath.clamp(side, -2f, 2f) : side;
    }

    /** Keeps whoever avoids something away from the middle of carousels and the edges of gears. */
    private float staySafeOnTurntable(Track track, float side, float look) {
        if (track.roadAt(kart.place.distance) != 0) {
            return side;
        }
        for (Turntable turntable : race.turntables()) {
            float gap = track.ahead(kart.place.distance, turntable.distance);
            if (turntable.teeth > 0) {
                float reach = turntable.radius + 0.5f * Turntable.TOOTH;
                float along = Math.min(1f, Math.abs(look - gap) / reach);
                if (along < 1f) {
                    float room = 0.6f * turntable.radius * (1f - along * along) + 0.5f;
                    return FastMath.clamp(side, -room, room);
                }
            } else if (gap < turntable.radius + 15f && gap > -turntable.hub) {
                float room = turntable.hub + 2f;
                if (Math.abs(side) < room) {
                    return kart.place.side < 0f ? -room : room;
                }
            }
        }
        return side;
    }

    /** Drives through a gong to spoil the way of those behind, or leaves it alone. */
    private float aimForGong(Track track, float side) {
        for (Gong gong : race.gongs()) {
            float gap = track.ahead(kart.place.distance, gong.place.distance);
            if (gap < 0f || gap > 30f || !sameRoad(track, gong.place.distance)) {
                continue;
            }
            if (track.roadAt(gong.place.distance) == 0 || isFollowed(track)) {
                return gong.place.side;
            }
            float room = Gong.REACH + 0.5f;
            if (Math.abs(side - gong.place.side) < room) {
                return gong.place.side + (gong.place.side > 0f ? -room : room);
            }
        }
        return side;
    }

    /** @return whether somebody is close enough behind to want the same bridge */
    private boolean isFollowed(Track track) {
        for (Kart other : race.karts()) {
            float gap = track.ahead(other.place.distance, kart.place.distance);
            if (other != kart && gap > 5f && gap < 60f) {
                return true;
            }
        }
        return false;
    }

    /** Chooses the tile that will be on when the kart gets there. */
    private float aimForTiles(Track track, float side) {
        float place = kart.place.distance;
        // The next row, or the one below the kart as long as most of it lies ahead.
        float next = 45f;
        for (Tile tile : track.tiles()) {
            float gap = sameRoad(track, tile.start) ? track.ahead(place, tile.start) : Float.MAX_VALUE;
            if (gap > -0.4f * tile.length && gap < next) {
                next = gap;
            }
        }
        if (next >= 45f) {
            return side;
        }
        float rate = race.beatRate() / Math.max(8f, kart.speed());
        float best = Float.MAX_VALUE;
        float result = side;
        for (Tile tile : track.tiles()) {
            if (!sameRoad(track, tile.start) || Math.abs(track.ahead(place, tile.start) - next) > 0.5f) {
                continue;
            }
            float arrival = race.beat() + Math.max(0f, next) * rate;
            boolean throwsUp = tile.kind == Tile.Kind.DRUM || tile.kind == Tile.Kind.GEYSER;
            boolean works = throwsUp ? tile.isOn(arrival)
                    : tile.isOn(arrival - 0.1f, race.beat() + (next + tile.length) * rate + 0.1f);
            float room = Math.max(0f, tile.width / 2f - 1.4f);
            float there = FastMath.clamp(side, tile.side - room, tile.side + room);
            float cost = Math.abs(there - kart.place.side);
            if (tile.kind == Tile.Kind.LEDGE) {
                // The safe way is slow, so that good drivers trust their sense of rhythm.
                cost += 12f * skill;
            }
            boolean canMiss = tile.kind == Tile.Kind.BOOST || throwsUp;
            if (!works) {
                if (canMiss) {
                    continue;
                }
                cost += 100f;
            } else if (canMiss && cost > 3f + 4f * skill) {
                continue;
            }
            if (cost < best) {
                best = cost;
                result = there;
            }
        }
        return result;
    }

    /** A gap can only be crossed from its ramp. */
    private float aimForRamp(Track track, float side) {
        for (TrackDefinition.Ramp ramp : track.definition().ramps) {
            float start = track.at(ramp.sideRoad, ramp.at);
            float gap = track.ahead(kart.place.distance, start);
            if (track.roadAt(track.wrap(kart.place.distance + Math.max(0f, gap))) != ramp.sideRoad) {
                continue;
            }
            if (gap > -ramp.length && gap < 45f && track.isGap(start + ramp.length + 3f)) {
                float centre = ramp.side * track.halfWidth(start);
                float room = Math.max(0f, ramp.width / 2f - 1.2f);
                return FastMath.clamp(side, centre - room, centre + room);
            }
        }
        return side;
    }

    private void unstick(KartInput input, float dt, float speed) {
        if (reversing > 0f) {
            reversing -= dt;
            input.throttle = 0f;
            input.brake = 1f;
            input.steer = -input.steer;
            input.drift = false;
            return;
        }
        stuck = Math.abs(speed) < 2f ? stuck + dt : 0f;
        if (stuck > 1.2f) {
            stuck = 0f;
            reversing = 0.9f;
        }
    }

    private void useItem(Track track, KartInput input, float dt) {
        if (kart.item == null || kart.itemRoll > 0f) {
            itemDelay = 0.6f + random.nextFloat() * 3f * (1.3f - skill);
            return;
        }
        itemDelay -= dt;
        if (itemDelay > 0f) {
            return;
        }
        float ahead = Float.MAX_VALUE;
        float behind = Float.MAX_VALUE;
        float aheadSide = 0f;
        for (Kart other : race.karts()) {
            if (other == kart || other.finished || race.isTogether(kart, other)) {
                continue;
            }
            float gap = track.ahead(kart.place.distance, other.place.distance);
            if (gap > 0f && gap < ahead) {
                ahead = gap;
                aheadSide = other.place.side - kart.place.side;
            } else if (gap <= 0f && -gap < behind) {
                behind = -gap;
            }
        }
        boolean straight = Math.abs(averageCurvature(track, kart.place.distance + 15f, 24f)) < 0.008f;
        switch (kart.item) {
            case CHILI:
            case RHINO_CHARGE:
                input.useItem = straight || itemDelay < -5f;
                break;
            case COCONUT:
                input.useItem = straight && ahead < 32f && Math.abs(aheadSide) < 2.5f
                        || itemDelay < -14f;
                break;
            case BANANA_PEEL:
                input.useItem = behind < 14f || itemDelay < -9f;
                break;
            case PARROT:
                input.useItem = kart.rank > 1 || itemDelay < -9f;
                break;
            case ECHO_MASK:
                input.useItem = race.canUse(kart, kart.item) && (behind > 6f && behind < 60f || itemDelay < -9f);
                break;
            default:
                input.useItem = race.canUse(kart, kart.item);
                break;
        }
    }
}
