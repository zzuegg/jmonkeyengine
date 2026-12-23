package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import monkeykart.track.Surface;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;

/**
 * The rules of a race. It advances in fixed steps and draws random numbers only from its seed,
 * so the same inputs always give the same race.
 */
public final class Race {

    public static final float STEP = 1f / 120f;
    private static final float COUNTDOWN = 4f;
    private static final float ROLL_TIME = 1.4f;
    private static final float COCONUT_SPEED = 40f;
    private static final float PARROT_SPEED = 38f;

    private final Track track;
    private final List<Kart> karts = new ArrayList<>();
    private final List<Kart> standings = new ArrayList<>();
    private final List<ComputerDriver> computers = new ArrayList<>();
    private final List<Projectile> projectiles = new ArrayList<>();
    private final List<ItemBox> boxes = new ArrayList<>();
    private final List<RaceEvent> events = new ArrayList<>();
    private final Random random;
    private final Vector3f temp = new Vector3f();

    private float clock = -COUNTDOWN;
    private float leftover;
    private int countdownShown = 4;
    private int finishers;

    public Race(Track track, long seed) {
        this.track = track;
        this.random = new Random(seed);
        for (TrackDefinition.BoxRow row : track.definition().itemBoxes) {
            float distance = row.at * track.length();
            float half = track.halfWidth(distance);
            for (int i = 0; i < row.count; i++) {
                ItemBox box = new ItemBox();
                float side = row.count == 1 ? 0f : (i / (row.count - 1f) * 2f - 1f) * half * 0.75f;
                track.point(distance, side, box.position);
                boxes.add(box);
            }
        }
    }

    /** Adds a kart on the next free starting place. */
    public Kart addKart(KartStats stats) {
        Kart kart = new Kart(karts.size(), stats);
        int place = karts.size();
        float distance = track.gridDistance(place);
        kart.placeAt(track, distance, track.gridSide(place));
        kart.progress = distance - track.length();
        kart.rank = place + 1;
        karts.add(kart);
        standings.add(kart);
        return kart;
    }

    /** Lets the computer drive a kart. */
    public ComputerDriver addComputer(Kart kart, float skill) {
        ComputerDriver driver = new ComputerDriver(this, kart, skill, random.nextLong());
        computers.add(driver);
        return driver;
    }

    public Track track() {
        return track;
    }

    public List<Kart> karts() {
        return Collections.unmodifiableList(karts);
    }

    /** @return the karts, the leader first */
    public List<Kart> standings() {
        return Collections.unmodifiableList(standings);
    }

    public List<Projectile> projectiles() {
        return Collections.unmodifiableList(projectiles);
    }

    public List<ItemBox> boxes() {
        return Collections.unmodifiableList(boxes);
    }

    /** @return what happened since the last {@link #clearEvents()} */
    public List<RaceEvent> events() {
        return Collections.unmodifiableList(events);
    }

    public void clearEvents() {
        events.clear();
    }

    /** @return seconds since the start signal, negative during the countdown */
    public float clock() {
        return clock;
    }

    public boolean isRunning() {
        return clock >= 0f;
    }

    public boolean isOver() {
        return finishers == karts.size();
    }

    /**
     * Advances the race by whole steps.
     *
     * @return how far the time is into the next step, from 0 to 1, for smooth drawing
     */
    public float update(float seconds) {
        // After a long pause the race continues instead of catching up.
        leftover += Math.min(seconds, 0.25f);
        while (leftover >= STEP) {
            leftover -= STEP;
            step();
        }
        return leftover / STEP;
    }

    public void step() {
        clock += STEP;
        if (clock < 0f) {
            int number = (int) FastMath.ceil(-clock);
            if (number < countdownShown) {
                countdownShown = number;
                emit(RaceEvent.Type.COUNTDOWN, null, null, Vector3f.ZERO, number);
            }
        } else if (countdownShown > 0) {
            countdownShown = 0;
            emit(RaceEvent.Type.GO, null, null, Vector3f.ZERO, 0f);
        }
        for (ComputerDriver driver : computers) {
            driver.update(STEP);
        }
        for (Kart kart : karts) {
            kart.step(this, STEP);
            stepItem(kart);
            // One press uses one item, however many steps a frame takes.
            kart.input.useItem = false;
            countLaps(kart);
        }
        collideKarts();
        stepBoxes();
        stepProjectiles();
        rank();
    }

    void emit(RaceEvent.Type type, Kart kart, ItemType item, Vector3f position, float value) {
        events.add(new RaceEvent(type, kart, item, position, value));
    }

    /** Computer drivers get a little faster when behind the best human and slower when ahead. */
    float speedFactor(Kart kart) {
        ComputerDriver driver = computerOf(kart);
        if (driver == null) {
            return 1f;
        }
        float best = Float.NEGATIVE_INFINITY;
        for (Kart other : karts) {
            if (computerOf(other) == null) {
                best = Math.max(best, other.progress);
            }
        }
        float pace = 0.93f + 0.07f * driver.skill();
        if (best == Float.NEGATIVE_INFINITY) {
            return pace;
        }
        return pace + 0.06f * FastMath.clamp((best - kart.progress) / 120f, -1f, 1f);
    }

    private ComputerDriver computerOf(Kart kart) {
        for (ComputerDriver driver : computers) {
            if (driver.kart() == kart) {
                return driver;
            }
        }
        return null;
    }

    private void countLaps(Kart kart) {
        if (kart.finished) {
            return;
        }
        int lap = (int) FastMath.floor(kart.progress / track.length()) + 1;
        if (lap <= kart.lap) {
            return;
        }
        if (kart.lap > 0) {
            kart.bestLap = Math.min(kart.bestLap, clock - kart.lapStart);
        }
        kart.lapStart = clock;
        kart.lap = lap;
        if (lap > track.definition().laps) {
            kart.finished = true;
            kart.finishTime = clock;
            kart.item = null;
            kart.itemRoll = 0f;
            finishers++;
            kart.finishPlace = finishers;
            emit(RaceEvent.Type.FINISH, kart, null, kart.position, finishers);
            if (computerOf(kart) == null) {
                addComputer(kart, 0.6f);
            }
        } else if (lap > 1) {
            emit(RaceEvent.Type.LAP, kart, null, kart.position, lap);
        }
    }

    private void rank() {
        standings.sort(Comparator
                .comparing((Kart k) -> !k.finished)
                .thenComparing(k -> k.finishPlace)
                .thenComparing(k -> -k.progress));
        for (int i = 0; i < standings.size(); i++) {
            standings.get(i).rank = i + 1;
        }
    }

    private void collideKarts() {
        for (int i = 0; i < karts.size(); i++) {
            for (int j = i + 1; j < karts.size(); j++) {
                collide(karts.get(i), karts.get(j));
            }
        }
    }

    private void collide(Kart a, Kart b) {
        if (a.rescueTime > 0f || b.rescueTime > 0f
                || Math.abs(a.position.y - b.position.y) > 1.2f) {
            return;
        }
        float ex = b.position.x - a.position.x;
        float ez = b.position.z - a.position.z;
        float distance = FastMath.sqrt(ex * ex + ez * ez);
        if (distance >= 2f * Kart.RADIUS) {
            return;
        }
        if (distance < 1e-3f) {
            ex = 1f;
            ez = 0f;
            distance = 1f;
        }
        float nx = ex / distance;
        float nz = ez / distance;
        float massA = a.stats.weight * (a.chargeTime > 0f ? 20f : 1f);
        float massB = b.stats.weight * (b.chargeTime > 0f ? 20f : 1f);
        float shareA = massB / (massA + massB);
        float overlap = 2f * Kart.RADIUS - distance;
        a.position.x -= nx * overlap * shareA;
        a.position.z -= nz * overlap * shareA;
        b.position.x += nx * overlap * (1f - shareA);
        b.position.z += nz * overlap * (1f - shareA);

        float closing = (a.velocity.x - b.velocity.x) * nx + (a.velocity.z - b.velocity.z) * nz;
        if (closing <= 0f) {
            return;
        }
        if (a.chargeTime > 0f && b.chargeTime <= 0f) {
            b.hit(this);
        } else if (b.chargeTime > 0f && a.chargeTime <= 0f) {
            a.hit(this);
        }
        // A small extra push makes light touches readable.
        float impulse = closing * 1.4f + 1.2f;
        a.velocity.x -= nx * impulse * shareA;
        a.velocity.z -= nz * impulse * shareA;
        b.velocity.x += nx * impulse * (1f - shareA);
        b.velocity.z += nz * impulse * (1f - shareA);
        if (closing > 1.5f) {
            emit(RaceEvent.Type.KART_HIT, a, null, a.position, closing);
        }
    }

    private void stepBoxes() {
        for (ItemBox box : boxes) {
            if (box.away > 0f) {
                box.away = Math.max(0f, box.away - STEP);
                continue;
            }
            for (Kart kart : karts) {
                float ex = kart.position.x - box.position.x;
                float ez = kart.position.z - box.position.z;
                if (ex * ex + ez * ez < 1.9f && Math.abs(kart.position.y - box.position.y) < 2f) {
                    box.away = 3f;
                    emit(RaceEvent.Type.BOX_TAKEN, kart, null, box.position, 1f);
                    if (kart.item == null && !kart.finished) {
                        float standing = karts.size() < 2 ? 0f
                                : (kart.rank - 1f) / (karts.size() - 1f);
                        kart.item = ItemType.pick(standing, random.nextFloat());
                        kart.itemRoll = ROLL_TIME;
                    }
                    break;
                }
            }
        }
    }

    private void stepItem(Kart kart) {
        if (kart.item == null) {
            return;
        }
        if (kart.itemRoll > 0f) {
            kart.itemRoll -= STEP;
            if (kart.itemRoll <= 0f) {
                kart.itemRoll = 0f;
                emit(RaceEvent.Type.ITEM_READY, kart, kart.item, kart.position, 1f);
            }
            return;
        }
        if (kart.input.useItem && kart.controllable() && isRunning() && !kart.finished) {
            ItemType item = kart.item;
            kart.item = null;
            use(kart, item);
        }
    }

    /** Gives a kart an item at once, for tests and debugging. */
    public void give(Kart kart, ItemType item) {
        kart.item = item;
        kart.itemRoll = 0f;
    }

    private void use(Kart kart, ItemType item) {
        emit(RaceEvent.Type.ITEM_USED, kart, item, kart.position, 1f);
        switch (item) {
            case CHILI:
                kart.boost(this, 1.8f);
                break;
            case LEAF_SHIELD:
                kart.shield = true;
                break;
            case RHINO_CHARGE:
                kart.chargeTime = 5f;
                break;
            case THUNDER_DRUM:
                for (Kart other : karts) {
                    if (other.rank < kart.rank && !other.finished
                            && other.chargeTime <= 0f && other.rescueTime <= 0f) {
                        if (other.shield) {
                            other.shield = false;
                            emit(RaceEvent.Type.SHIELD_BROKEN, other, null, other.position, 1f);
                        } else {
                            other.slowTime = 2.5f + 0.35f * other.rank;
                            other.item = null;
                            other.itemRoll = 0f;
                            emit(RaceEvent.Type.SLOWED, other, null, other.position, 1f);
                        }
                    }
                }
                break;
            default:
                launch(kart, item);
                break;
        }
    }

    private void launch(Kart kart, ItemType item) {
        Kart target = null;
        if (item == ItemType.PARROT && kart.rank > 1) {
            Kart next = standings.get(kart.rank - 2);
            target = next.finished ? null : next;
        }
        Projectile p = new Projectile(item, kart, target);
        boolean back = item == ItemType.BANANA_PEEL ? !kart.input.lookBack : kart.input.lookBack;
        kart.forward(temp);
        float direction = back ? -1f : 1f;
        p.position.set(kart.position).addLocal(temp.x * 2.2f * direction, 0.5f,
                temp.z * 2.2f * direction);
        p.place.distance = kart.place.distance;
        if (item == ItemType.BANANA_PEEL) {
            if (back) {
                p.velocity.set(0f, 0f, 0f);
            } else {
                p.velocity.set(kart.velocity).addLocal(temp.x * 14f, 9f, temp.z * 14f);
            }
        } else {
            float speed = item == ItemType.COCONUT ? COCONUT_SPEED : PARROT_SPEED;
            p.velocity.set(temp).multLocal(speed * direction);
        }
        track.locate(p.position, p.place.distance, p.place);
        projectiles.add(p);
    }

    private void stepProjectiles() {
        for (Projectile p : projectiles) {
            p.age += STEP;
            switch (p.type) {
                case BANANA_PEEL:
                    stepPeel(p);
                    break;
                case COCONUT:
                    stepCoconut(p);
                    break;
                default:
                    stepParrot(p);
                    break;
            }
            if (!p.gone) {
                hitKarts(p);
            }
        }
        for (int i = 0; i < projectiles.size(); i++) {
            for (int j = i + 1; j < projectiles.size(); j++) {
                Projectile a = projectiles.get(i);
                Projectile b = projectiles.get(j);
                if (!a.gone && !b.gone && !(a.resting && b.resting)
                        && a.position.distanceSquared(b.position) < 1f) {
                    a.gone = true;
                    b.gone = true;
                    emit(RaceEvent.Type.BOUNCE, null, a.type, a.position, 1f);
                }
            }
        }
        projectiles.removeIf(p -> p.gone);
    }

    private void stepPeel(Projectile p) {
        if (p.resting) {
            return;
        }
        p.velocity.y -= 26f * STEP;
        advance(p);
        keepInside(p, 0.4f);
        if (track.surface(p.place.distance, p.place.side) == Surface.NONE) {
            p.gone = p.position.y < track.definition().rescueHeight;
            return;
        }
        float ground = track.height(p.place.distance, p.place.side);
        if (p.position.y <= ground) {
            p.position.y = ground;
            p.velocity.zero();
            p.resting = true;
        }
    }

    private void stepCoconut(Projectile p) {
        p.velocity.y -= 40f * STEP;
        advance(p);
        if (keepInside(p, 0.6f)) {
            p.bounces++;
            emit(RaceEvent.Type.BOUNCE, null, p.type, p.position, p.bounces);
        }
        if (track.surface(p.place.distance, p.place.side) == Surface.NONE) {
            p.gone = p.position.y < track.definition().rescueHeight;
        } else {
            float ground = track.height(p.place.distance, p.place.side) + 0.35f;
            if (p.position.y < ground) {
                p.position.y = ground;
                p.velocity.y = 0f;
            }
        }
        if (p.age > 8f || p.bounces > 5) {
            p.gone = true;
        }
    }

    private void stepParrot(Projectile p) {
        float side;
        float gap = p.target == null ? Float.MAX_VALUE
                : track.ahead(p.place.distance, p.target.place.distance);
        if (p.target != null && gap > -6f && gap < 14f) {
            temp.set(p.target.position).addLocal(0f, 0.6f, 0f).subtractLocal(p.position);
        } else {
            // Follows the road, cutting the bends a little.
            float ahead = p.place.distance + 8f;
            side = FastMath.clamp(track.curvature(ahead) * 90f, -1f, 1f) * track.halfWidth(ahead) * 0.5f;
            track.point(ahead, side, temp);
            temp.y += 1.1f;
            temp.subtractLocal(p.position);
        }
        temp.normalizeLocal().multLocal(PARROT_SPEED);
        p.velocity.interpolateLocal(temp, Math.min(1f, 9f * STEP));
        advance(p);
        if (p.age > 12f) {
            p.gone = true;
        }
    }

    private void advance(Projectile p) {
        p.position.addLocal(p.velocity.x * STEP, p.velocity.y * STEP, p.velocity.z * STEP);
        track.locate(p.position, p.place.distance, p.place);
    }

    /** Bounces a projectile off the barrier. @return whether it touched it */
    private boolean keepInside(Projectile p, float radius) {
        if (track.isOpenEdge(p.place.distance)) {
            return false;
        }
        float excess = Math.abs(p.place.side) - (track.barrier(p.place.distance) - radius);
        if (excess <= 0f) {
            return false;
        }
        float sign = Math.signum(p.place.side);
        track.direction(p.place.distance, temp);
        float rightX = -temp.z;
        float rightZ = temp.x;
        p.position.x -= rightX * sign * excess;
        p.position.z -= rightZ * sign * excess;
        p.place.side -= sign * excess;
        float outward = (p.velocity.x * rightX + p.velocity.z * rightZ) * sign;
        if (outward <= 0f) {
            return false;
        }
        p.velocity.x -= rightX * sign * outward * 2f;
        p.velocity.z -= rightZ * sign * outward * 2f;
        return true;
    }

    private void hitKarts(Projectile p) {
        for (Kart kart : karts) {
            boolean justLaunched = kart == p.owner && p.age < 0.6f;
            if (justLaunched || kart.rescueTime > 0f) {
                continue;
            }
            float ex = kart.position.x - p.position.x;
            float ey = kart.position.y + 0.4f - p.position.y;
            float ez = kart.position.z - p.position.z;
            if (ex * ex + ez * ez < 1.6f && Math.abs(ey) < 1.3f) {
                kart.hit(this);
                p.gone = true;
                return;
            }
        }
    }
}
