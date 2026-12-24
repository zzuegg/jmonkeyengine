package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackPosition;

/**
 * Two teams and one golden mango. It appears in front of most karts, and whoever brings it over the line gets a point for
 * the team. Whoever has it is a bit slower and uses no items, but can throw it to a partner. An opponent steals it by
 * touching the carrier, and a carrier who is hit drops it.
 */
public final class Heist {

    /** The points that win. */
    public static final int GOAL = 3;
    /** After this many seconds the team with more points wins, or whoever gets the next one. */
    public static final float LIMIT = 240f;
    /** If it is still a draw then, the team wins that has the mango or is closest to it. */
    public static final float LAST_LIMIT = 360f;
    /** How fast the carrier drives, compared to everybody else. */
    private static final float CARRIER_PACE = 0.91f;
    /** Metres above a kart. */
    private static final float CARRIED_HEIGHT = 2.1f;
    private static final float LYING_HEIGHT = 1.1f;
    /** A new carrier can't be robbed for so many seconds, and who has lost it can't take it again. */
    private static final float PAUSE = 1.2f;
    private static final float THROW_SPEED = 45f;
    private static final float THROW_REACH = 60f;
    private static final float THROW_ALONE = 24f;
    private static final float THROW_HEIGHT = 3f;
    /** It does not wait longer than this for somebody to come by. */
    private static final float PATIENCE = 12f;
    /** Karts this close to each other are a group. */
    private static final float GROUP = 60f;
    /** It appears so far in front of them. */
    private static final float IN_FRONT = 110f;
    /** Whoever is farther behind the mango than this drives faster, up to the last number, to have a part in it again. */
    private static final float LEFT_BEHIND = 50f;
    private static final float CATCH_UP = 0.22f;

    private final Race race;
    private final int[] points = new int[2];
    private final int[] deliveries;
    /** Where the mango is. */
    public final Vector3f position = new Vector3f();
    public final TrackPosition place = new TrackPosition();
    private final Vector3f start = new Vector3f();
    private final Vector3f end = new Vector3f();
    /** A place on the road where it could be put down. */
    private final TrackPosition safe = new TrackPosition();
    private Kart carrier;
    private Kart thrower;
    private Kart catcher;
    /** How far it has come on the way to the line, in metres, a lap being the line. */
    private float way;
    private float flight = -1f;
    private float flightTime;
    private float pause;
    private float lying;
    private int winner = -1;

    /** @param teams 0 or 1 for each kart */
    Heist(Race race, int[] teams) {
        this.race = race;
        for (Kart kart : race.karts()) {
            kart.team = teams[kart.index];
        }
        deliveries = new int[race.karts().size()];
        appear(IN_FRONT);
    }

    /** @return 0 or 1 */
    public static int teamOf(Kart kart) {
        return kart.team;
    }

    public static boolean isTogether(Kart a, Kart b) {
        return teamOf(a) == teamOf(b);
    }

    /** @return who has the mango, or null */
    public Kart carrier() {
        return carrier;
    }

    /** @return the partner that the mango is flying to, or null */
    public Kart catcher() {
        return catcher;
    }

    public boolean isFlying() {
        return flight >= 0f;
    }

    public int points(int team) {
        return points[team];
    }

    /** @return how often a kart has brought the mango over the line */
    public int deliveries(Kart kart) {
        return deliveries[kart.index];
    }

    /** @return the team that has won, or -1 */
    public int winner() {
        return winner;
    }

    /** @return how far the mango still is from the line, in metres */
    public float distanceLeft() {
        return race.track().length() - way;
    }

    /** @return how fast a kart is because of the mango, compared to its usual speed */
    float paceOf(Kart kart) {
        if (kart == carrier) {
            return CARRIER_PACE;
        }
        return 1f + CATCH_UP * FastMath.clamp((gapFrom(kart) - LEFT_BEHIND) / 100f, 0f, 1f);
    }

    /** Writes down what others have to know. */
    public void save(HeistState state) {
        state.position.set(position);
        state.place.distance = place.distance;
        state.place.side = place.side;
        state.carrier = indexOf(carrier);
        state.thrower = indexOf(thrower);
        state.catcher = indexOf(catcher);
        state.winner = winner;
        state.flying = isFlying();
        state.way = way;
        System.arraycopy(points, 0, state.points, 0, points.length);
        System.arraycopy(deliveries, 0, state.deliveries, 0, deliveries.length);
    }

    /** Takes over what was saved, in a race that runs on another computer. The karts must be where they are shown. */
    public void load(HeistState state) {
        carrier = kartAt(state.carrier);
        thrower = kartAt(state.thrower);
        catcher = kartAt(state.catcher);
        winner = state.winner;
        flight = state.flying ? 0f : -1f;
        way = state.way;
        System.arraycopy(state.points, 0, points, 0, points.length);
        System.arraycopy(state.deliveries, 0, deliveries, 0, deliveries.length);
        if (carrier != null) {
            follow(carrier);
        } else {
            position.set(state.position);
            place.distance = state.place.distance;
            place.side = state.place.side;
        }
    }

    private static int indexOf(Kart kart) {
        return kart == null ? -1 : kart.index;
    }

    private Kart kartAt(int index) {
        return index < 0 ? null : race.karts().get(index);
    }

    /** @return metres from a kart to the mango along the road, negative if the mango is behind it */
    public float gapFrom(Kart kart) {
        return race.track().ahead(kart.place.distance, place.distance);
    }

    /** Puts it on the road at a place on the main road, or a little further. */
    private void appear(float distance) {
        Track track = race.track();
        float d = distance;
        while (!isSolid(d, 0f) && d < distance + track.length()) {
            d += 3f;
        }
        carrier = null;
        thrower = null;
        lay(track.wrap(d), 0f);
        way = place.distance;
        race.emit(RaceEvent.Type.HEIST_APPEARED, null, null, position, 1f);
    }

    private boolean isSolid(float distance, float side) {
        Track track = race.track();
        return !track.isGap(distance) && !track.isOpenEdge(distance) && track.tileAt(track.wrap(distance), side) == null
                && race.turntableAt(track.wrap(distance), side) == null;
    }

    private void lay(float distance, float side) {
        place.distance = distance;
        float room = race.track().halfWidth(distance) - 1.5f;
        place.side = FastMath.clamp(side, -room, room);
        safe.distance = place.distance;
        safe.side = place.side;
        race.track().point(place.distance, place.side, position);
        position.y = Math.max(race.lavaHeight(), race.track().roadHeight(place.distance, place.side)) + LYING_HEIGHT;
        flight = -1f;
        catcher = null;
        lying = 0f;
    }

    /** Lets the carrier throw instead of using items. @return whether this kart is the carrier */
    boolean control(Kart kart) {
        if (kart != carrier) {
            return false;
        }
        kart.item = null;
        kart.itemRoll = 0f;
        if (kart.input.useItem && pause <= 0f && kart.controllable()) {
            throwIt(kart);
        }
        return true;
    }

    /** @return the partner that a throw would reach, or null */
    public Kart partnerOf(Kart kart) {
        Kart best = null;
        float shortest = THROW_REACH;
        for (Kart other : race.karts()) {
            float gap = race.track().ahead(kart.place.distance, other.place.distance);
            float distance = Math.max(Math.abs(gap), kart.position.distance(other.position));
            // Rather to somebody in front.
            float cost = gap < 0f ? distance + 15f : distance;
            if (other != kart && isTogether(kart, other) && other.controllable() && cost < shortest) {
                shortest = cost;
                best = other;
            }
        }
        return best;
    }

    private void throwIt(Kart kart) {
        Track track = race.track();
        Kart partner = partnerOf(kart);
        if (partner == null) {
            float distance = track.wrap(kart.place.distance + (kart.input.lookBack ? -THROW_ALONE : THROW_ALONE));
            if (!isSolid(distance, kart.place.side)) {
                race.emit(RaceEvent.Type.ABILITY_REFUSED, kart, null, kart.position, 1f);
                return;
            }
            track.point(distance, kart.place.side, end);
            end.y = Math.max(race.lavaHeight(), end.y) + LYING_HEIGHT;
            safe.distance = distance;
            safe.side = kart.place.side;
        } else {
            end.set(partner.position).addLocal(0f, CARRIED_HEIGHT, 0f);
        }
        start.set(position);
        catcher = partner;
        thrower = kart;
        carrier = null;
        flight = 0f;
        flightTime = Math.max(0.35f, start.distance(end) / THROW_SPEED);
        race.emit(RaceEvent.Type.HEIST_THROWN, kart, null, position, 1f);
    }

    private void take(Kart kart, boolean isStolen) {
        carrier = kart;
        thrower = null;
        catcher = null;
        flight = -1f;
        pause = PAUSE;
        kart.item = null;
        kart.itemRoll = 0f;
        kart.endAbility(race);
        race.emit(isStolen ? RaceEvent.Type.HEIST_STOLEN : RaceEvent.Type.HEIST_TAKEN, kart, null, position, 1f);
    }

    /** Two karts touch each other. */
    void touch(Kart a, Kart b) {
        Kart other = carrier == a ? b : carrier == b ? a : null;
        if (other != null && pause <= 0f && !isTogether(carrier, other) && other.controllable()) {
            thrower = carrier;
            take(other, true);
        }
    }

    void step(float dt) {
        if (winner < 0) {
            play(dt);
        }
        for (Kart kart : race.karts()) {
            kart.pace = winner < 0 ? paceOf(kart) : 1f;
        }
    }

    private void play(float dt) {
        Track track = race.track();
        pause = Math.max(0f, pause - dt);
        float before = track.mainDistance(place.distance);
        if (carrier != null) {
            carry();
        } else if (flight >= 0f) {
            fly(dt);
        } else {
            wait(dt);
            if (carrier == null) {
                // It may have appeared somewhere else, which is not a part of the way.
                before = track.mainDistance(place.distance);
            }
        }
        // Whoever goes back has to bring it here again.
        way += track.ahead(before, track.mainDistance(place.distance));
        if (carrier != null && way >= track.length()) {
            deliver();
        }
        if (winner < 0 && race.clock() > LIMIT && points[0] != points[1]) {
            end(points[0] > points[1] ? 0 : 1);
        }
        if (winner < 0 && race.clock() > LAST_LIMIT) {
            end(teamOf(carrier != null ? carrier : nearest()));
        }
    }

    private Kart nearest() {
        Kart best = race.karts().get(0);
        for (Kart kart : race.karts()) {
            if (kart.position.distanceSquared(position) < best.position.distanceSquared(position)) {
                best = kart;
            }
        }
        return best;
    }

    private void carry() {
        if (!carrier.controllable() || carrier.slowTime > 0f) {
            Kart loser = carrier;
            carrier = null;
            thrower = loser;
            pause = PAUSE;
            lay(safe.distance, safe.side);
            race.emit(RaceEvent.Type.HEIST_DROPPED, loser, null, position, 1f);
            return;
        }
        follow(carrier);
        // Karts that hop on lava are never on the ground, but a mango can lie there as well.
        boolean landed = carrier.grounded || race.isBelowLava(race.track().roadHeight(place.distance, place.side));
        if (landed && isSolid(place.distance, place.side)) {
            safe.distance = place.distance;
            safe.side = place.side;
        }
    }

    private void follow(Kart kart) {
        position.set(kart.position).addLocal(0f, CARRIED_HEIGHT, 0f);
        place.distance = kart.place.distance;
        place.side = kart.place.side;
    }

    private void fly(float dt) {
        flight += dt / flightTime;
        if (catcher != null) {
            end.set(catcher.position).addLocal(0f, CARRIED_HEIGHT, 0f);
        }
        float t = Math.min(1f, flight);
        position.interpolateLocal(start, end, t);
        position.y += THROW_HEIGHT * 4f * t * (1f - t);
        race.track().locate(position, place.distance, 80f, place);
        for (Kart kart : race.karts()) {
            // It can be caught on its way, but not right in front of the one who throws.
            if (kart != thrower && kart != catcher && !isTogether(kart, thrower) && flight * flightTime > 0.12f
                    && isReached(kart, 1.7f, 3f)) {
                take(kart, true);
                return;
            }
        }
        if (flight < 1f) {
            return;
        }
        if (catcher != null && catcher.controllable()) {
            take(catcher, false);
        } else if (catcher != null) {
            lay(isSolid(catcher.place.distance, 0f) ? catcher.place.distance : safe.distance, 0f);
        } else {
            lay(safe.distance, safe.side);
        }
    }

    private boolean isReached(Kart kart, float reach, float height) {
        float ex = kart.position.x - position.x;
        float ez = kart.position.z - position.z;
        return ex * ex + ez * ez < reach * reach && Math.abs(kart.position.y - position.y) < height
                && kart.controllable() && !kart.finished;
    }

    private void wait(float dt) {
        lying += dt;
        // Lava lifts it up while it rises.
        position.y = Math.max(position.y, race.lavaHeight() + LYING_HEIGHT);
        for (Kart kart : race.karts()) {
            // Whoever is slowed would only drop it again.
            if (kart.slowTime <= 0f && isReached(kart, 2f, 2.2f) && (kart != thrower || pause <= 0f)) {
                take(kart, false);
                return;
            }
        }
        if (race.isRunning() && race.clock() > PATIENCE && lying > PATIENCE) {
            appear(inFrontOfMost());
        }
    }

    /** @return a place that many karts come to soon */
    private float inFrontOfMost() {
        Track track = race.track();
        int most = 0;
        float best = 0f;
        for (Kart kart : race.karts()) {
            int near = 0;
            for (Kart other : race.karts()) {
                float gap = track.ahead(other.place.distance, kart.place.distance);
                near += gap >= 0f && gap < GROUP ? 1 : 0;
            }
            if (near > most) {
                most = near;
                best = track.mainDistance(kart.place.distance);
            }
        }
        float distance = track.wrap(best + IN_FRONT);
        // Not so close to the line that whoever finds it has won already.
        return distance > 0.8f * track.length() ? 0.15f * track.length() : distance;
    }

    private void deliver() {
        int team = teamOf(carrier);
        points[team]++;
        deliveries[carrier.index]++;
        carrier.boost(race, 1.5f);
        race.emit(RaceEvent.Type.HEIST_DELIVERED, carrier, null, carrier.position, points[team]);
        boolean isOver = points[team] >= GOAL || race.clock() > LIMIT && points[0] != points[1];
        if (isOver) {
            end(team);
            return;
        }
        race.enterStage(1 + Math.max(points[0], points[1]));
        appear(inFrontOfMost());
    }

    private void end(int team) {
        winner = team;
        carrier = null;
        race.endHeist(this);
    }
}
