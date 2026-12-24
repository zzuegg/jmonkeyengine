package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.Random;
import monkeykart.track.Surface;
import monkeykart.track.Tile;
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
    /** How much faster the music and everything that moves with it is on the last lap. */
    private static final float LAST_LAP_PACE = 1.122f;
    private static final float EASY_TURNING = 0.35f;
    private static final float DRUM_REACH = 14f;
    /** The height of the lava where there is none, and how fast it rises, in metres a second. */
    private static final float NO_LAVA = -1e6f;
    private static final float LAVA_PACE = 0.8f;
    private static final float GUM_REACH = 45f;
    /** The last seconds of the absence of a box or mango, in which it grows back. */
    private static final float GROWING = 0.4f;
    /** Stands for an absence whose end only another computer knows. */
    private static final float GONE = 100f;
    private static final float GUM_TIME = 5f;
    /** How fast an echo drives compared with its owner. */
    private static final float ECHO_PACE = 0.75f;

    private final Track track;
    private final List<Kart> karts = new ArrayList<>();
    private final List<Kart> standings = new ArrayList<>();
    private final List<ComputerDriver> computers = new ArrayList<>();
    private final List<Projectile> projectiles = new ArrayList<>();
    private final List<ItemBox> boxes = new ArrayList<>();
    private final List<Mango> mangoes = new ArrayList<>();
    private final List<Gadget> gadgets = new ArrayList<>();
    private final List<Creature> creatures = new ArrayList<>();
    /** Null on tracks without snow. */
    private final Snow snow;
    /** Null on tracks without wind. */
    private final Wind wind;
    private final List<RaceEvent> events = new ArrayList<>();
    private final Random random;
    private final Vector3f temp = new Vector3f();
    private final Vector3f temp2 = new Vector3f();

    /** Steps since the countdown began. */
    private int tick;
    private float leftover;
    private double beat;
    /** The time at which the leader began each lap, which decides how everything has turned since. */
    private final float[] stageStart;
    /** Whether steps are only repeated, so that nothing they do is news. */
    private boolean isReplaying;
    /** Whether only one kart drives on, so that nobody else may change. */
    private boolean isAlone;
    /** The kart whose driving is computed now, or null. */
    private Kart driving;
    private int countdownShown = 4;
    private int finishers;
    /** The lap that the leader is in. */
    private int stage = 1;
    private int openRoads;
    /** Whether the second road of each switch is open instead of the first. */
    private final boolean[] turned;
    /** When each switch was turned last. */
    private final float[] turnedAt;
    /** The one that is ticking, or null. */
    private Parcel parcel;
    /** Null in an ordinary race. */
    private Heist heist;
    /** Null in an ordinary race. */
    private Meddler meddler;
    private final List<Gong> gongs = new ArrayList<>();
    private final List<Turntable> turntables = new ArrayList<>();
    private final List<Hoop> hoops = new ArrayList<>();
    /** What Baron Mandrill changes, for each lap, or nothing. */
    private final List<Trick> tricks = new ArrayList<>();
    private boolean easy;

    public Race(Track track, long seed) {
        this(track, seed, true);
    }

    /** @param withItems false for a race against the clock, where luck would be unfair */
    public Race(Track track, long seed, boolean withItems) {
        this.track = track;
        this.random = new Random(seed);
        stageStart = new float[Math.max(1, track.definition().laps) + 1];
        stageStart[1] = -COUNTDOWN;
        turned = new boolean[track.definition().switches.size()];
        turnedAt = new float[turned.length];
        Arrays.fill(turnedAt, Float.NEGATIVE_INFINITY);
        for (int i = 0; i < turned.length; i++) {
            for (TrackDefinition.Gong gong : track.definition().switches.get(i).gongs) {
                gongs.add(new Gong(gong, i, track));
            }
        }
        for (TrackDefinition.Turntable turntable : track.definition().turntables) {
            turntables.add(new Turntable(turntable, track));
        }
        for (TrackDefinition.Hoop hoop : track.definition().hoops) {
            hoops.add(new Hoop(hoop, track));
        }
        for (String trick : track.definition().tricks) {
            tricks.add(Trick.valueOf(trick));
        }
        openRoads = roadsOpenAt(clock());
        for (TrackDefinition.BoxRow row : withItems ? track.definition().itemBoxes
                : List.<TrackDefinition.BoxRow>of()) {
            float distance = track.at(row.sideRoad, row.at);
            float half = track.halfWidth(distance);
            for (int i = 0; i < row.count; i++) {
                ItemBox box = new ItemBox();
                float side = row.count == 1 ? 0f : (i / (row.count - 1f) * 2f - 1f) * half * 0.75f;
                track.point(distance, side, box.position);
                boxes.add(box);
            }
        }
        snow = track.definition().snow ? new Snow(track) : null;
        wind = track.definition().wind == null ? null : new Wind(this);
        for (TrackDefinition.MangoRow row : track.definition().mangoes) {
            for (int i = 0; i < row.count; i++) {
                float t = row.count == 1 ? 0f : i / (row.count - 1f);
                float distance = track.at(row.sideRoad, row.at) + i * row.spacing;
                float side = (row.from + (row.to - row.from) * t) * track.halfWidth(distance);
                Mango mango = new Mango();
                mango.road = row.sideRoad;
                track.point(distance, side, mango.position);
                mango.position.y = track.roadHeight(distance, side) + 0.6f + row.arc * 4f * t * (1f - t);
                mangoes.add(mango);
            }
        }
        for (TrackDefinition.Creatures group : track.definition().creatures) {
            for (int i = 0; i < group.count; i++) {
                creatures.add(Creature.create(group, i, track));
            }
        }
    }

    /** Makes the race easier for beginners: gears turn slowly behind fences, and whoever falls is carried across. */
    public void makeEasy() {
        easy = true;
        for (Turntable turntable : turntables) {
            if (turntable.teeth > 0) {
                turntable.fence(fenceStart(turntable, -1f), neighbour(turntable, -1f) == null,
                        fenceStart(turntable, 1f), neighbour(turntable, 1f) == null);
            }
        }
        slowTurntables(EASY_TURNING);
    }

    /** @param share how fast carousels and gears turn, compared to what the track asks for */
    public void slowTurntables(float share) {
        for (Turntable turntable : turntables) {
            turntable.slowDown(share);
        }
    }

    /** @return whether beginners get help */
    public boolean isEasy() {
        return easy;
    }

    /** @return how far beside the road the fence of a gear begins, at its near side for -1 or its far side for 1 */
    private float fenceStart(Turntable turntable, float end) {
        Turntable other = neighbour(turntable, end);
        if (other == null) {
            return Math.min(track.barrier(track.wrap(turntable.distance + end * turntable.reach())),
                    0.9f * turntable.reach());
        }
        // Where the fences of the two meet.
        float gap = track.ahead(turntable.distance, other.distance);
        float along = (gap * gap + turntable.reach() * turntable.reach() - other.reach() * other.reach())
                / (2f * Math.abs(gap));
        return FastMath.sqrt(turntable.reach() * turntable.reach() - along * along);
    }

    /** @return the gear that touches another one, before it for -1 or behind it for 1, or null */
    private Turntable neighbour(Turntable turntable, float end) {
        for (Turntable other : turntables) {
            float gap = track.ahead(turntable.distance, other.distance) * end;
            if (other.teeth > 0 && gap > 0f && gap < turntable.reach() + other.reach()) {
                return other;
            }
        }
        return null;
    }

    private boolean isApron(float distance, float side) {
        for (Turntable turntable : turntables) {
            if (turntable.isApron(distance, side)) {
                return true;
            }
        }
        return false;
    }

    /** Adds a kart on the next free starting place. */
    public Kart addKart(KartStats stats, Ability ability) {
        Kart kart = new Kart(karts.size(), stats, ability);
        int place = karts.size();
        float distance = track.gridDistance(place);
        kart.placeAt(track, distance, track.gridSide(place));
        kart.progress = distance - track.length();
        kart.rank = place + 1;
        karts.add(kart);
        standings.add(kart);
        return kart;
    }

    /** Makes two teams fight for a mango, instead of a race. All karts must have been added. */
    public Heist startHeist() {
        return startHeist(IntStream.range(0, karts.size()).map(i -> i % 2).toArray());
    }

    /** @param teams 0 or 1 for each kart */
    public Heist startHeist(int[] teams) {
        heist = new Heist(this, teams);
        return heist;
    }

    /** @return the fight for the mango, or null in an ordinary race */
    public Heist heist() {
        return heist;
    }

    /** Lets the last driver change the race, again and again. */
    public Meddler startMeddler() {
        meddler = new Meddler(this, random.nextLong());
        return meddler;
    }

    /** @return the cards of the last driver, or null in an ordinary race */
    public Meddler meddler() {
        return meddler;
    }

    /** @return whether two karts are partners, which only exist in a heist */
    boolean isTogether(Kart a, Kart b) {
        return heist != null && Heist.isTogether(a, b);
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

    public List<Mango> mangoes() {
        return Collections.unmodifiableList(mangoes);
    }

    /** @return the wind over the track, or null */
    public Wind wind() {
        return wind;
    }

    /** @return the snow on the road, or null */
    public Snow snow() {
        return snow;
    }

    public List<Creature> creatures() {
        return Collections.unmodifiableList(creatures);
    }

    public List<Gadget> gadgets() {
        return Collections.unmodifiableList(gadgets);
    }

    /** @return the parcel that is on its way or ticking, or null */
    public Parcel parcel() {
        return parcel;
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
        return tick * STEP - COUNTDOWN;
    }

    /** @return the number of steps since the countdown began */
    public int tick() {
        return tick;
    }

    /** @return the number of beats of the music since the start signal */
    public float beat() {
        return (float) beat;
    }

    /** @return beats in a second, or 0 on a track that does not move with the music */
    public float beatRate() {
        return track.definition().tempo / 60f * musicPace();
    }

    /** @return how fast the music plays */
    public float musicPace() {
        return stage >= track.definition().laps ? LAST_LAP_PACE : 1f;
    }

    /**
     * Finds what there is to drive on now.
     *
     * @param height where the kart is, because a floor does not lift karts that have fallen below it
     */
    Surface surface(float distance, float side, float height) {
        Tile tile = track.tileAt(distance, side);
        if (tile != null) {
            boolean above = height > track.roadHeight(distance, side) - 1.2f;
            switch (tile.kind) {
                case FLOOR:
                    return above && tile.isOn(beat()) ? Surface.ROAD : Surface.NONE;
                case LEDGE:
                    return above ? Surface.SHOULDER : Surface.NONE;
                case BOOST:
                    if (tile.isOn(beat())) {
                        return Surface.BOOST;
                    }
                    break;
                default:
                    break;
            }
        }
        Surface surface = track.surface(distance, side);
        if (surface == Surface.NONE && (turntableAt(distance, side) != null || isApron(distance, side))
                && height > track.roadHeight(distance, side) - 1.2f) {
            return Surface.ROAD;
        }
        return surface;
    }

    /** @return how high the lava is now, or a very low number on tracks without it */
    public float lavaHeight() {
        TrackDefinition definition = track.definition();
        if (!definition.lava) {
            return NO_LAVA;
        }
        float clock = clock();
        int lap = lapAt(clock);
        float height = definition.theme.waterHeight - definition.theme.tide * (lap - 1);
        if (lap == 1) {
            return height;
        }
        // It takes some seconds to rise after the leader has begun the lap.
        float before = height + definition.theme.tide;
        return Math.min(height, before + LAVA_PACE * Math.max(0f, clock - stageStart[lap]));
    }

    /** @return whether lava lies over ground at this height, deep enough to be felt */
    boolean isBelowLava(float ground) {
        return ground < lavaHeight() - 0.1f;
    }

    /** @return the turning ground at a place, or null */
    Turntable turntableAt(float distance, float side) {
        for (Turntable turntable : turntables) {
            if (turntable.covers(distance, side)) {
                return turntable;
            }
        }
        return null;
    }

    public List<Hoop> hoops() {
        return Collections.unmodifiableList(hoops);
    }

    /** @return the rules of the laps, one after the other, or none on an ordinary track */
    public List<Trick> tricks() {
        return Collections.unmodifiableList(tricks);
    }

    /** @return the rule that counts for a kart now, or null */
    public Trick trick(Kart kart) {
        if (tricks.isEmpty()) {
            return null;
        }
        // In a heist nobody counts laps, and every point changes the rule for all.
        int lap = heist != null ? lapNow() : (int) FastMath.floor(kart.progress / track.length()) + 1;
        return tricks.get(Math.max(1, Math.min(lap, tricks.size())) - 1);
    }

    public List<Turntable> turntables() {
        return Collections.unmodifiableList(turntables);
    }

    public boolean isRunning() {
        return clock() >= 0f;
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
        tick++;
        float clock = clock();
        countDown();
        float beatBefore = (float) beat;
        beat = beatAt(clock);
        if (wind != null && clock > 0f && wind.isRinging((float) beat) && !wind.isRinging(beatBefore)) {
            emit(RaceEvent.Type.BELLS, null, null, Vector3f.ZERO, 1f);
        }
        for (ComputerDriver driver : computers) {
            driver.update(STEP);
        }
        for (Turntable turntable : turntables) {
            turntable.turnTo(clock, stage, stageStart);
        }
        int stageBefore = stage;
        for (Kart kart : karts) {
            driving = kart;
            kart.step(this, STEP);
            driving = null;
            stepItem(kart);
            stepAbility(kart);
            // One press uses one item, however many steps a frame takes.
            kart.input.useItem = false;
            kart.input.useAbility = false;
            countLaps(kart);
        }
        if (stage != stageBefore) {
            // Not before everybody has moved, so that a step is the same for all of them.
            openRoads = roadsOpenAt(Float.POSITIVE_INFINITY);
        }
        if (snow != null) {
            snow.step(karts, STEP);
        }
        collideKarts();
        if (parcel != null && parcel.step(this, STEP)) {
            parcel = null;
        }
        if (heist != null) {
            int before = stage;
            heist.step(STEP);
            if (stage != before) {
                openRoads = roadsOpenAt(Float.POSITIVE_INFINITY);
            }
        }
        stepBoxes();
        stepMangoes();
        stepGadgets();
        stepProjectiles();
        stepCreatures();
        for (Gong gong : gongs) {
            gong.step(this, STEP);
        }
        rank();
        if (meddler != null) {
            meddler.step(STEP);
        }
    }

    /** Tells about the seconds before the start signal, each of them once. */
    private void countDown() {
        float clock = clock();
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
    }

    private double beatAt(float clock) {
        int laps = track.definition().laps;
        double time = Math.max(0f, clock);
        if (stage >= laps) {
            time += (LAST_LAP_PACE - 1.0) * Math.max(0f, clock - Math.max(0f, stageStart[laps]));
        }
        return track.definition().tempo / 60.0 * time;
    }

    /**
     * Moves everything that only depends on the time to another moment: the music, the turning ground and the tide.
     *
     * @param tick steps since the countdown began
     */
    public void setMoment(int tick) {
        this.tick = tick;
        float clock = clock();
        beat = beatAt(clock);
        for (Turntable turntable : turntables) {
            turntable.turnTo(clock, stage, stageStart);
        }
        openRoads = roadsOpenAt(clock);
    }

    /**
     * Drives one kart on by a step, without items or laps. Nobody else moves or changes. For a player whose race runs on another
     * computer, so that the own kart does not have to wait for it.
     *
     * @param tick the number of the step
     * @param isReplay true to repeat a step, without events
     */
    public void drive(Kart kart, int tick, boolean isReplay) {
        setMoment(tick);
        isReplaying = isReplay;
        if (!isReplay) {
            countDown();
        }
        isAlone = true;
        driving = kart;
        try {
            kart.step(this, STEP);
        } finally {
            isReplaying = false;
            isAlone = false;
            driving = null;
        }
    }

    /** Writes down what everybody shares besides karts and moving things. */
    public void save(WorldState state) {
        state.stage = stage;
        for (int lap = 1; lap <= stage; lap++) {
            state.lapStarts[lap] = tickAt(stageStart[lap]);
        }
        state.turned = 0;
        for (int i = 0; i < turned.length; i++) {
            state.turned |= turned[i] ? 1 << i : 0;
            state.turnedAt[i] = turnedAt[i] == Float.NEGATIVE_INFINITY ? WorldState.NEVER : tickAt(turnedAt[i]);
        }
        Arrays.fill(state.boxes, 0);
        for (int i = 0; i < boxes.size(); i++) {
            // They grow back at the end.
            state.boxes[i / 32] |= boxes.get(i).away > GROWING ? 1 << i % 32 : 0;
        }
        Arrays.fill(state.mangoes, 0);
        for (int i = 0; i < mangoes.size(); i++) {
            state.mangoes[i / 32] |= mangoes.get(i).away > GROWING ? 1 << i % 32 : 0;
        }
    }

    /**
     * Takes over what was saved, in a race that runs on another computer.
     *
     * @param seconds the time since the last call, in which boxes and mangoes grow back
     */
    public void load(WorldState state, float seconds) {
        int laps = track.definition().laps;
        stage = Math.max(1, Math.min(laps, state.stage));
        for (int lap = 1; lap <= stage; lap++) {
            stageStart[lap] = clockAt(state.lapStarts[lap]);
        }
        for (int i = 0; i < turned.length; i++) {
            turned[i] = (state.turned >> i & 1) != 0;
            turnedAt[i] = state.turnedAt[i] == WorldState.NEVER ? Float.NEGATIVE_INFINITY
                    : clockAt(state.turnedAt[i]);
        }
        for (int i = 0; i < boxes.size(); i++) {
            boolean gone = (state.boxes[i / 32] >> i % 32 & 1) != 0;
            boxes.get(i).away = gone ? GONE : growBack(boxes.get(i).away, seconds);
        }
        for (int i = 0; i < mangoes.size(); i++) {
            boolean gone = (state.mangoes[i / 32] >> i % 32 & 1) != 0;
            mangoes.get(i).away = gone ? GONE : growBack(mangoes.get(i).away, seconds);
        }
    }

    private static float growBack(float away, float seconds) {
        return Math.max(0f, (away == GONE ? GROWING : away) - seconds);
    }

    private static float clockAt(int tick) {
        return tick * STEP - COUNTDOWN;
    }

    private static int tickAt(float clock) {
        return Math.round((clock + COUNTDOWN) / STEP);
    }

    /** Adds something that was thrown in a race that runs on another computer. */
    public Projectile showProjectile(ItemType type, Kart owner) {
        Projectile projectile = new Projectile(type, owner, null);
        projectiles.add(projectile);
        return projectile;
    }

    public void removeProjectile(Projectile projectile) {
        projectile.gone = true;
        projectiles.remove(projectile);
    }

    /** Adds a ramp that was built in a race that runs on another computer. */
    public Gadget showGadget(Kart owner) {
        Gadget gadget = new Gadget(owner);
        gadgets.add(gadget);
        return gadget;
    }

    public void removeGadget(Gadget gadget) {
        gadget.gone = true;
        gadgets.remove(gadget);
    }

    /**
     * Shows the parcel of a race that runs on another computer.
     *
     * @param holder who has or gets it, or null if there is none
     */
    public void showParcel(Kart holder, Kart sender, float flight, float fuse) {
        if (holder == null) {
            parcel = null;
            return;
        }
        if (parcel == null || parcel.sender != sender) {
            parcel = new Parcel(sender, holder);
        }
        parcel.holder = holder;
        parcel.flight = flight;
        parcel.fuse = fuse;
    }

    /**
     * Hides the mangoes and boxes that a kart touches, in a race that runs on another computer, which has not told
     * about it yet.
     *
     * @param seconds how long to believe it without any news
     */
    public void believeTouches(Kart kart, float seconds) {
        for (Mango mango : mangoes) {
            if (mango.away <= 0f && touches(kart, mango.position, 1.5f, 1.7f)) {
                mango.away = GROWING + seconds;
            }
        }
        for (ItemBox box : boxes) {
            if (box.away <= 0f && touchesBox(kart, box)) {
                box.away = GROWING + seconds;
            }
        }
    }

    /** Lets the computer drive a kart whose player has left. */
    public void letComputerDrive(Kart kart, float skill) {
        if (computerOf(kart) == null) {
            addComputer(kart, skill);
        }
    }

    /** Tells the news of a race that runs on another computer. */
    public void tell(RaceEvent event) {
        if (event.type == RaceEvent.Type.GONG) {
            for (Gong gong : gongs) {
                if (gong.position.distanceSquared(event.position) < 1f) {
                    gong.ringing = 0f;
                }
            }
        }
        events.add(event);
    }

    /** Lets everything that follows the time or the music catch up with {@link #setMoment}. */
    public void followMoment(float seconds) {
        // The other computer has told the places.
        standings.sort(Comparator.comparingInt(k -> k.rank));
        finishers = 0;
        for (Kart kart : karts) {
            finishers += kart.finished ? 1 : 0;
        }
        for (Creature creature : creatures) {
            creature.follow(this);
        }
        if (snow != null) {
            snow.step(karts, seconds);
        }
        for (Gong gong : gongs) {
            gong.ringing += seconds;
        }
    }

    /** @return whether a step is only repeated */
    boolean isReplaying() {
        return isReplaying;
    }

    /** @return whether only one kart drives on, so that it must not change others */
    boolean isAlone() {
        return isAlone;
    }

    void emit(RaceEvent.Type type, Kart kart, ItemType item, Vector3f position, float value) {
        if (!isReplaying) {
            events.add(new RaceEvent(type, kart, item, position, value, kart != null && kart == driving));
        }
    }

    /** Computer drivers get a little faster when behind the best human and slower when ahead. */
    float speedFactor(Kart kart) {
        return heist != null ? heist.paceOf(kart) * paceOf(kart) : paceOf(kart);
    }

    private float paceOf(Kart kart) {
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
        float pace = 0.875f + 0.125f * driver.skill();
        if (best == Float.NEGATIVE_INFINITY || heist != null) {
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

    /** @return the lap of the leader now, also while a step of the past is repeated */
    int lapNow() {
        return lapAt(clock());
    }

    /** @return the lap of the leader at a moment */
    private int lapAt(float clock) {
        int lap = 1;
        while (lap < stage && stageStart[lap + 1] < clock) {
            lap++;
        }
        return lap;
    }

    /** @return the roads that are open in a step, which are those that the steps before it have opened */
    private int roadsOpenAt(float clock) {
        int lap = lapAt(clock);
        int open = 0;
        for (int i = 0; i < track.sideRoadCount(); i++) {
            if (lap >= track.definition().sideRoads.get(i).fromLap) {
                open |= 1 << i;
            }
        }
        for (int i = 0; i < turned.length; i++) {
            TrackDefinition.Switch pair = track.definition().switches.get(i);
            // Nobody can turn a switch twice so fast that the time before the last turn matters.
            boolean isTurned = turned[i] == turnedAt[i] < clock;
            open &= ~(1 << (isTurned ? pair.first : pair.second) - 1);
        }
        return open;
    }

    /** Opens the other road of a switch. Who is on the closed one may finish it. */
    void turn(int number) {
        turned[number] = !turned[number];
        turnedAt[number] = clock();
        openRoads = roadsOpenAt(Float.POSITIVE_INFINITY);
    }

    public List<Gong> gongs() {
        return Collections.unmodifiableList(gongs);
    }

    /** @return one bit for each side road that is open or has a kart or something flying on it */
    public int usedRoads() {
        int used = openRoads;
        for (Kart kart : karts) {
            int road = track.roadAt(kart.place.distance);
            if (road > 0) {
                used |= 1 << road - 1;
            }
        }
        for (Projectile projectile : projectiles) {
            int road = projectile.resting ? 0 : track.roadAt(projectile.place.distance);
            if (road > 0) {
                used |= 1 << road - 1;
            }
        }
        return used;
    }

    /** @return the lap that the leader is in, which some tracks change with */
    public int stage() {
        return stage;
    }

    /** @return one bit for each side road that can be entered, the lowest for the first */
    public int openRoads() {
        return openRoads;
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
            kart.lastLap = clock() - kart.lapStart;
            kart.bestLap = Math.min(kart.bestLap, kart.lastLap);
            kart.lapStart = clock();
        }
        kart.lap = lap;
        if (heist != null) {
            return;
        }
        enterStage(lap);
        if (lap > track.definition().laps) {
            finish(kart);
        } else if (lap > 1) {
            emit(RaceEvent.Type.LAP, kart, null, kart.position, lap);
        }
    }

    /** Changes the track for the next lap of the leader, or after a point in a heist. */
    void enterStage(int lap) {
        if (lap <= stage || lap > track.definition().laps) {
            return;
        }
        for (int s = stage + 1; s <= lap; s++) {
            stageStart[s] = clock();
        }
        stage = lap;
        emit(RaceEvent.Type.STAGE, null, null, Vector3f.ZERO, stage);
        if (!turntables.isEmpty()) {
            emit(RaceEvent.Type.TURNED_AROUND, null, null, Vector3f.ZERO, stage % 2 == 1 ? 1f : -1f);
        }
    }

    private void finish(Kart kart) {
        kart.finished = true;
        kart.finishTime = clock();
        kart.item = null;
        kart.itemRoll = 0f;
        kart.lantern = 0f;
        finishers++;
        kart.finishPlace = finishers;
        emit(RaceEvent.Type.FINISH, kart, null, kart.position, finishers);
        if (computerOf(kart) == null) {
            addComputer(kart, 0.6f);
        }
    }

    /** The winners first, and within a team those who brought the most. */
    void endHeist(Heist over) {
        List<Kart> order = new ArrayList<>(karts);
        order.sort(Comparator.comparing((Kart kart) -> Heist.teamOf(kart) != over.winner())
                .thenComparing(kart -> -over.deliveries(kart)));
        order.forEach(this::finish);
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
            if (distance < 2.7f && a.closeCallTime <= 0f && b.closeCallTime <= 0f && isRunning()) {
                closeCall(a, b);
            }
            return;
        }
        if (parcel != null) {
            parcel.touch(this, a, b);
        }
        if (heist != null) {
            heist.touch(a, b);
        }
        if (distance < 1e-3f) {
            ex = 1f;
            ez = 0f;
            distance = 1f;
        }
        float nx = ex / distance;
        float nz = ez / distance;
        float massA = massOf(a);
        float massB = massOf(b);
        float shareA = massB / (massA + massB);
        float overlap = 2f * Kart.RADIUS - distance;
        a.position.x -= nx * overlap * shareA;
        a.position.z -= nz * overlap * shareA;
        b.position.x += nx * overlap * (1f - shareA);
        b.position.z += nz * overlap * (1f - shareA);

        // One of them may be on turning ground and the other above it.
        a.worldVelocity(temp).subtractLocal(b.velocity).subtractLocal(b.carried);
        float closing = temp.x * nx + temp.z * nz;
        if (closing <= 0f) {
            return;
        }
        if (a.chargeTime > 0f && b.chargeTime <= 0f) {
            b.hit(this);
        } else if (b.chargeTime > 0f && a.chargeTime <= 0f) {
            a.hit(this);
        }
        // A small extra push makes light touches readable.
        boolean isBumper = meddler != null && meddler.active() == Meddler.Card.BUMPERS;
        boolean bouncy = isBumper || a.uses(Ability.NOSE_BALLOON) || b.uses(Ability.NOSE_BALLOON);
        float impulse = bouncy ? closing * 2f + 7f : closing * 1.4f + 1.2f;
        a.velocity.x -= nx * impulse * shareA;
        a.velocity.z -= nz * impulse * shareA;
        b.velocity.x += nx * impulse * (1f - shareA);
        b.velocity.z += nz * impulse * (1f - shareA);
        if (closing > 1.5f) {
            emit(RaceEvent.Type.KART_HIT, a, null, a.position, closing);
        }
    }

    private static float massOf(Kart kart) {
        return kart.stats.weight * (kart.chargeTime > 0f ? 20f : kart.uses(Ability.NOSE_BALLOON) ? 6f : 1f);
    }

    /** Overtaking with little room fills the lantern of the faster kart. */
    private void closeCall(Kart a, Kart b) {
        float difference = a.worldVelocity(temp).dot(a.forward(temp2)) - b.worldVelocity(temp).dot(b.forward(temp2));
        Kart faster = difference > 0f ? a : b;
        if (Math.abs(difference) > 5f && faster.controllable()) {
            a.closeCallTime = 1.5f;
            b.closeCallTime = 1.5f;
            faster.light(this, 0.12f);
            emit(RaceEvent.Type.CLOSE_CALL, faster, null, faster.position, 1f);
        }
    }

    /** Gives light to a kart that has just got past a danger with little room. */
    void passClosely(Kart kart, Vector3f danger, float reach) {
        float ex = kart.position.x - danger.x;
        float ez = kart.position.z - danger.z;
        kart.worldVelocity(temp);
        boolean leaves = ex * temp.x + ez * temp.z > 0f;
        if (leaves && ex * ex + ez * ez < reach * reach) {
            rewardCloseCall(kart);
        }
    }

    void rewardCloseCall(Kart kart) {
        if (kart.closeCallTime <= 0f && kart.grounded && kart.controllable()
                && kart.speed() > Kart.TOP_SPEED * 0.7f) {
            kart.closeCallTime = 1.5f;
            kart.light(this, 0.12f);
            emit(RaceEvent.Type.CLOSE_CALL, kart, null, kart.position, 1f);
        }
    }

    private void stepCreatures() {
        for (Creature creature : creatures) {
            if (creature.isOut(this)) {
                creature.step(this, STEP);
            }
        }
    }

    private void stepMangoes() {
        for (Mango mango : mangoes) {
            if (mango.away > 0f) {
                mango.away = Math.max(0f, mango.away - STEP);
                continue;
            }
            for (Kart kart : karts) {
                if (touches(kart, mango.position, 1.5f, 1.7f)) {
                    mango.away = 8f;
                    kart.light(this, 0.09f);
                    emit(RaceEvent.Type.MANGO_TAKEN, kart, null, mango.position, 1f);
                    break;
                }
            }
        }
    }

    private static boolean touches(Kart kart, Vector3f position, float reach, float height) {
        float ex = kart.position.x - position.x;
        float ez = kart.position.z - position.z;
        return ex * ex + ez * ez < reach * reach && kart.rescueTime <= 0f
                && Math.abs(kart.position.y + 0.4f - position.y) < height;
    }

    private void stepGadgets() {
        for (Gadget gadget : gadgets) {
            gadget.age += STEP;
            gadget.gone |= gadget.age > Gadget.LIFE;
            for (Kart kart : karts) {
                if (!gadget.gone && kart.grounded && gadget.age > 0.2f && touches(kart, gadget.position, 1.7f, 1f)
                        && FastMath.cos(kart.yaw - gadget.yaw) > 0.3f) {
                    kart.grounded = false;
                    kart.velocity.y = 8.5f;
                    kart.boost(this, kart == gadget.owner ? 1.6f : 0.8f);
                    emit(RaceEvent.Type.GADGET_USED, kart, null, gadget.position, 1f);
                }
            }
        }
        gadgets.removeIf(g -> g.gone);
    }

    private void stepAbility(Kart kart) {
        if (kart.hooked != null) {
            Kart other = kart.hooked;
            boolean lost = other.rescueTime > 0f || other.position.distanceSquared(kart.position) > 60f * 60f;
            if (lost || track.ahead(kart.place.distance, other.place.distance) < 1.5f) {
                kart.endAbility(this);
                if (!lost) {
                    kart.boost(this, 1f);
                }
            }
        }
        if (kart.uses(Ability.STRIPE_RUSH)) {
            for (Kart other : karts) {
                float gap = track.ahead(other.place.distance, kart.place.distance);
                if (other != kart && gap > 0f && gap < 32f) {
                    other.draftTime = 0.4f;
                }
            }
        }
        if (!kart.input.useAbility || kart.finished || !isRunning() || !kart.controllable()) {
            return;
        }
        Kart target = targetOf(kart);
        boolean needsTarget = kart.ability == Ability.TAIL_HOOK || kart.ability == Ability.HAT_TRICK
                || kart.ability == Ability.SNATCH;
        boolean blocked = kart.ability == Ability.QUICK_FIX && !canBuild(kart)
                || heist != null && heist.carrier() == kart;
        if (kart.lantern < 1f || kart.abilityTime > 0f || blocked || needsTarget && target == null) {
            emit(RaceEvent.Type.ABILITY_REFUSED, kart, null, kart.position, 1f);
            return;
        }
        kart.lantern = 0f;
        kart.abilityTime = kart.ability.seconds;
        emit(RaceEvent.Type.ABILITY_USED, kart, null, kart.position, 1f);
        use(kart, target);
    }

    /** @return the kart that the ability of a kart would work on now, or null */
    public Kart targetOf(Kart kart) {
        float reach;
        switch (kart.ability) {
            case TAIL_HOOK:
                reach = 40f;
                break;
            case HAT_TRICK:
                reach = 36f;
                break;
            case SNATCH:
                reach = 20f;
                break;
            default:
                return null;
        }
        Kart best = null;
        for (Kart other : karts) {
            if (other == kart || other.finished || other.rescueTime > 0f || isTogether(kart, other)) {
                continue;
            }
            float gap = track.ahead(kart.place.distance, other.place.distance);
            // On another road, a kart can be far away although it is just as far along the track.
            float distance = Math.max(Math.abs(gap), kart.position.distance(other.position));
            if (kart.ability == Ability.TAIL_HOOK
                    && track.roadAt(kart.place.distance) != track.roadAt(other.place.distance)) {
                continue;
            }
            if (kart.ability == Ability.SNATCH ? other.item == null || other.itemRoll > 0f : gap < 4f) {
                continue;
            }
            if (distance < reach) {
                reach = distance;
                best = other;
            }
        }
        return best;
    }

    /** @return where the Quick Fix of a kart would put its ramp */
    private float buildingPlace(Kart kart) {
        return track.wrap(kart.place.distance + 9f + Math.max(0f, kart.speed()) * 0.35f);
    }

    /** @return whether there is ground for the ramp of a Quick Fix, and the kart can drive onto it */
    boolean canBuild(Kart kart) {
        float distance = buildingPlace(kart);
        if (!kart.grounded || track.isOpenEdge(distance) || isBelowLava(track.roadHeight(distance, 0f))) {
            return false;
        }
        for (Turntable turntable : turntables) {
            // A ramp does not turn with the ground.
            if (Math.abs(track.ahead(turntable.distance, distance)) < turntable.radius + 4f) {
                return false;
            }
        }
        // Whoever flies over a drum falls into the pit behind it.
        boolean drum = false;
        for (float d = 0f; d < 40f; d += 2f) {
            Tile tile = track.tileAt(distance + d, 0f);
            drum |= tile != null && tile.kind == Tile.Kind.DRUM;
            if (drum && track.isGap(distance + d)) {
                return false;
            }
        }
        return true;
    }

    private void use(Kart kart, Kart target) {
        switch (kart.ability) {
            case CHEST_DRUM:
                for (Kart other : karts) {
                    temp.set(other.position).subtractLocal(kart.position);
                    float distance = temp.length();
                    if (other != kart && !isTogether(kart, other) && distance < DRUM_REACH && other.rescueTime <= 0f
                            && other.chargeTime <= 0f && !other.uses(Ability.NOSE_BALLOON)) {
                        temp.y = 0f;
                        temp.normalizeLocal().multLocal(13f * (1.15f - distance / DRUM_REACH));
                        other.velocity.addLocal(temp.x, 0f, temp.z);
                        if (other.grounded) {
                            other.grounded = false;
                            other.velocity.y = 4.5f;
                        }
                        other.slowTime = Math.max(other.slowTime, 0.7f);
                        other.endAbility(this);
                    }
                }
                for (Creature creature : creatures) {
                    if (creature.isOut(this) && creature.position.distance(kart.position) < DRUM_REACH) {
                        temp.set(creature.position).subtractLocal(kart.position).setY(0f);
                        creature.knock(this, temp.normalizeLocal().multLocal(12f));
                    }
                }
                for (Projectile p : projectiles) {
                    if (p.position.distance(kart.position) < DRUM_REACH) {
                        p.gone = true;
                        emit(RaceEvent.Type.BOUNCE, null, p.type, p.position, 1f);
                    }
                }
                break;
            case QUICK_FIX:
                Gadget gadget = new Gadget(kart);
                float distance = buildingPlace(kart);
                boolean sameRoad = track.roadAt(distance) == track.roadAt(kart.place.distance);
                float room = track.halfWidth(distance) - 1f;
                float side = sameRoad ? FastMath.clamp(kart.place.side, -room, room) : 0f;
                track.point(distance, side, gadget.position);
                track.direction(distance, temp);
                gadget.yaw = FastMath.atan2(temp.x, temp.z);
                gadget.road = track.roadAt(distance);
                gadgets.add(gadget);
                kart.boost(this, 0.5f);
                break;
            case TAIL_HOOK:
                kart.hooked = target;
                break;
            case HAT_TRICK:
                kart.trade(track, target);
                emit(RaceEvent.Type.ROBBED, target, null, target.position, 1f);
                break;
            case SNATCH:
                kart.item = target.item;
                kart.itemRoll = 0f;
                target.item = null;
                emit(RaceEvent.Type.ROBBED, target, kart.item, target.position, 1f);
                emit(RaceEvent.Type.ITEM_READY, kart, kart.item, kart.position, 1f);
                break;
            default:
                break;
        }
    }

    private void stepBoxes() {
        for (ItemBox box : boxes) {
            if (box.away > 0f) {
                box.away = Math.max(0f, box.away - STEP);
                continue;
            }
            for (Kart kart : karts) {
                if (touchesBox(kart, box)) {
                    box.away = 3f;
                    kart.light(this, 0.06f);
                    emit(RaceEvent.Type.BOX_TAKEN, kart, null, box.position, 1f);
                    if (kart.item == null && !kart.finished && (heist == null || heist.carrier() != kart)) {
                        float standing = standing(kart);
                        kart.item = ItemType.pick(standing, random.nextFloat());
                        kart.itemRoll = ROLL_TIME;
                    }
                    break;
                }
            }
        }
    }

    /** @return how much a kart needs help from its items, from 0 to 1 */
    private float standing(Kart kart) {
        if (heist != null) {
            int team = Heist.teamOf(kart);
            return 0.5f + 0.2f * (heist.points(1 - team) - heist.points(team));
        }
        float standing = karts.size() < 2 ? 0f : (kart.rank - 1f) / (karts.size() - 1f);
        return meddler != null && meddler.active() == Meddler.Card.TOPSY ? 1f - standing : standing;
    }

    private static boolean touchesBox(Kart kart, ItemBox box) {
        float ex = kart.position.x - box.position.x;
        float ez = kart.position.z - box.position.z;
        return ex * ex + ez * ez < 1.9f && Math.abs(kart.position.y - box.position.y) < 2f;
    }

    private void stepItem(Kart kart) {
        if (heist != null && heist.control(kart)) {
            return;
        }
        if (meddler != null && kart.input.useItem && meddler.control(kart)) {
            return;
        }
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
            if (!canUse(kart, kart.item)) {
                emit(RaceEvent.Type.ABILITY_REFUSED, kart, kart.item, kart.position, 1f);
                return;
            }
            ItemType item = kart.item;
            kart.item = null;
            use(kart, item);
        }
    }

    /** Puts a kart somewhere on the track, at speed, for tests and debugging. */
    public void moveTo(Kart kart, float distance, float side) {
        kart.progress += track.ahead(kart.place.distance, distance);
        kart.placeAt(track, distance, side);
        kart.forward(kart.velocity).multLocal(Kart.TOP_SPEED * 0.8f);
    }

    /** Uses the ability of a kart at once, for tests and debugging. */
    public void useAbility(Kart kart) {
        kart.light(this, 1f);
        kart.input.useAbility = true;
        stepAbility(kart);
        kart.input.useAbility = false;
    }

    /** Uses an item at once, for tests and debugging. */
    public void useItem(Kart kart, ItemType item) {
        give(kart, item);
        kart.input.useItem = true;
        stepItem(kart);
        kart.input.useItem = false;
    }

    /** Gives a kart an item at once, for tests and debugging. */
    public void give(Kart kart, ItemType item) {
        kart.item = item;
        kart.itemRoll = 0f;
    }

    /** @return whether an item would do something now. Otherwise the kart keeps it. */
    boolean canUse(Kart kart, ItemType item) {
        switch (item) {
            case STICKY_GUM:
                return kart.gummed == null && gumTarget(kart) != null;
            case TICKING_PARCEL:
                return parcel == null && parcelTarget(kart) != null;
            case ECHO_MASK:
                return kart.recent.seconds() >= 1f;
            default:
                return true;
        }
    }

    /** @return the next kart ahead, or if there is none the next one behind */
    private Kart gumTarget(Kart kart) {
        Kart best = null;
        float shortest = Float.MAX_VALUE;
        for (Kart other : karts) {
            float gap = track.ahead(kart.place.distance, other.place.distance);
            // Two parts of a track can lie close to each other.
            float distance = Math.max(Math.abs(gap), kart.position.distance(other.position));
            if (other == kart || other.finished || other.rescueTime > 0f || other.gummed != null || distance > GUM_REACH
                    || isTogether(kart, other)) {
                continue;
            }
            if (gap < 0f) {
                distance += GUM_REACH;
            }
            if (distance < shortest) {
                shortest = distance;
                best = other;
            }
        }
        return best;
    }

    /** @return the first kart that still drives, except for the one that sends the parcel */
    private Kart parcelTarget(Kart sender) {
        if (heist != null) {
            // To whoever has the mango, or else to the nearest opponent.
            Kart carrier = heist.carrier();
            if (carrier != null && !isTogether(sender, carrier)) {
                return carrier;
            }
            return karts.stream().filter(kart -> !kart.finished && !isTogether(sender, kart)).min(Comparator
                    .comparing(kart -> kart.position.distanceSquared(sender.position))).orElse(null);
        }
        for (Kart kart : standings) {
            if (kart != sender && !kart.finished) {
                return kart;
            }
        }
        return null;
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
                    if ((heist == null ? other.rank < kart.rank : !isTogether(kart, other)) && !other.finished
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
            case STICKY_GUM:
                Kart other = gumTarget(kart);
                kart.tie(other, GUM_TIME);
                emit(RaceEvent.Type.GUMMED, other, item, other.position, 1f);
                break;
            case TICKING_PARCEL:
                parcel = new Parcel(kart, parcelTarget(kart));
                emit(RaceEvent.Type.PARCEL_SENT, parcel.holder, item, kart.position, 1f);
                break;
            case ECHO_MASK:
                Projectile echo = new Projectile(item, kart, null);
                echo.path = kart.recent.backwards();
                echo.position.set(kart.position);
                echo.place.distance = kart.place.distance;
                projectiles.add(echo);
                stepEcho(echo);
                break;
            default:
                launch(kart, item);
                break;
        }
    }

    void launch(Kart kart, ItemType item) {
        Kart target = null;
        if (item == ItemType.PARROT && kart.rank > 1) {
            Kart next = standings.get(kart.rank - 2);
            target = next.finished ? null : next;
        }
        if (item == ItemType.PARROT && heist != null) {
            Kart carrier = heist.carrier();
            target = carrier == null || isTogether(kart, carrier) ? null : carrier;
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
                p.velocity.set(kart.velocity).addLocal(kart.carried).addLocal(temp.x * 14f, 9f, temp.z * 14f);
            }
        } else {
            float speed = item == ItemType.COCONUT ? COCONUT_SPEED : PARROT_SPEED;
            p.velocity.set(temp).multLocal(speed * direction);
        }
        track.locate(p.position, p.place.distance, p.place);
        projectiles.add(p);
    }

    /** Lets a peel fall from the sky. */
    void drop(Kart owner, Vector3f place, float distance) {
        Projectile peel = new Projectile(ItemType.BANANA_PEEL, owner, null);
        peel.position.set(place);
        track.locate(place, distance, peel.place);
        peel.dropped = true;
        projectiles.add(peel);
    }

    /** Takes away what is left of the peels from the sky. */
    void removeDropped() {
        projectiles.removeIf(projectile -> projectile.dropped);
    }

    boolean isComputer(Kart kart) {
        return computerOf(kart) != null;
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
                case ECHO_MASK:
                    stepEcho(p);
                    break;
                default:
                    stepParrot(p);
                    break;
            }
            if (p.type != ItemType.ECHO_MASK && p.position.y < lavaHeight()) {
                p.gone = true;
                emit(RaceEvent.Type.BURNT, null, p.type, p.position, 1f);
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
            // Unless the floor below it is gone.
            if (surface(p.place.distance, p.place.side, p.position.y) != Surface.NONE) {
                Turntable turntable = turntableAt(p.place.distance, p.place.side);
                if (turntable != null) {
                    turntable.carry(p.position, STEP);
                    track.locate(p.position, p.place.distance, p.place);
                    keepInside(p, 0.4f);
                }
                return;
            }
            p.resting = false;
        }
        p.velocity.y -= 26f * STEP;
        advance(p);
        keepInside(p, 0.4f);
        keepOutOfHubs(p, 0.6f);
        if (surface(p.place.distance, p.place.side, p.position.y) == Surface.NONE) {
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
        if (keepInside(p, 0.6f) | keepOutOfHubs(p, 0.6f)) {
            p.bounces++;
            emit(RaceEvent.Type.BOUNCE, null, p.type, p.position, p.bounces);
        }
        if (surface(p.place.distance, p.place.side, p.position.y) == Surface.NONE) {
            p.gone = p.position.y < track.definition().rescueHeight;
        } else {
            float ground = track.height(p.place.distance, p.place.side) + 0.35f;
            if (p.position.y < ground) {
                p.position.y = ground;
                p.velocity.y = 0f;
            }
        }
        for (Creature creature : creatures) {
            if (creature.isOut(this) && creature.dangerReach > 0f && !(creature instanceof Toucan)
                    && creature.position.distance(p.position) < creature.reach()) {
                creature.knock(this, p.velocity.mult(0.4f));
                p.gone = true;
            }
        }
        if (p.age > 8f || p.bounces > 5) {
            p.gone = true;
        }
    }

    /** An echo goes wherever its owner went, even where there is no road any more. */
    private void stepEcho(Projectile p) {
        float at = p.age * RecentPath.RATE * ECHO_PACE;
        int last = p.path.length / RecentPath.SIZE - 1;
        if (at >= last) {
            p.gone = true;
            return;
        }
        int a = (int) at * RecentPath.SIZE;
        int b = a + RecentPath.SIZE;
        temp.set(p.path[a], p.path[a + 1], p.path[a + 2]);
        temp2.set(p.path[b], p.path[b + 1], p.path[b + 2]);
        p.velocity.set(temp2).subtractLocal(temp).multLocal(RecentPath.RATE * ECHO_PACE);
        p.position.interpolateLocal(temp, temp2, at - (int) at);
        float turned = FastMath.normalize(p.path[b + 3] - p.path[a + 3], -FastMath.PI, FastMath.PI);
        p.yaw = FastMath.normalize(p.path[a + 3] + turned * (at - (int) at) + FastMath.PI, -FastMath.PI, FastMath.PI);
        track.locate(p.position, p.place.distance, p.place);
        // Also onto a bridge that was closed in the meantime.
        track.changeRoad(p.position, p.place, ~0);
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
            float beside = sideOfHub(track.wrap(ahead), p.place.side);
            track.point(ahead, beside != 0f ? beside : side, temp);
            temp.y = Math.max(temp.y, lavaHeight()) + 1.1f;
            temp.subtractLocal(p.position);
        }
        temp.normalizeLocal().multLocal(PARROT_SPEED);
        p.velocity.interpolateLocal(temp, Math.min(1f, 9f * STEP));
        advance(p);
        keepOutOfHubs(p, 0.5f);
        if (p.age > 12f) {
            p.gone = true;
        }
    }

    private void advance(Projectile p) {
        p.position.addLocal(p.velocity.x * STEP, p.velocity.y * STEP, p.velocity.z * STEP);
        track.locate(p.position, p.place.distance, p.place);
        track.changeRoad(p.position, p.place, openRoads);
    }

    /** Bounces a projectile off the middle of a carousel. @return whether it touched it */
    private boolean keepOutOfHubs(Projectile p, float radius) {
        for (Turntable turntable : turntables) {
            if (turntable.keepOut(p.position, p.velocity, radius, 1f) >= 0f) {
                track.locate(p.position, p.place.distance, p.place);
                return true;
            }
        }
        return false;
    }

    /** @return the side on which a parrot passes a carousel, or 0 where there is none */
    private float sideOfHub(float distance, float side) {
        for (Turntable turntable : turntables) {
            if (turntable.hub > 0f && track.roadAt(distance) == 0
                    && Math.abs(track.ahead(turntable.distance, distance)) < turntable.radius) {
                return (side < 0f ? -1f : 1f) * (turntable.hub + 2.5f);
            }
        }
        return 0f;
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
        boolean echo = p.type == ItemType.ECHO_MASK;
        for (Kart kart : karts) {
            boolean justLaunched = kart == p.owner && (p.age < 0.6f || echo);
            // Peels are for everybody, but nothing that flies hits a partner.
            boolean isPartner = p.owner != null && kart != p.owner && p.type != ItemType.BANANA_PEEL
                    && isTogether(kart, p.owner);
            if (justLaunched || isPartner || kart.rescueTime > 0f) {
                continue;
            }
            float ex = kart.position.x - p.position.x;
            float ey = kart.position.y + 0.4f - p.position.y;
            float ez = kart.position.z - p.position.z;
            float reach = p.resting ? 0.95f : 1.3f;
            if (ex * ex + ez * ez < (echo ? 2.9f : 1.6f) && Math.abs(ey) < reach) {
                if (echo) {
                    emit(RaceEvent.Type.BOUNCE, null, p.type, p.position, 1f);
                } else if (kart.uses(Ability.NOSE_BALLOON)) {
                    // Back to where it came from.
                    p.velocity.multLocal(-1f, 1f, -1f).addLocal((kart.velocity.x + kart.carried.x) * 1.4f, 0f,
                            (kart.velocity.z + kart.carried.z) * 1.4f);
                    p.velocity.y = Math.max(p.velocity.y, p.type == ItemType.BANANA_PEEL ? 8f : 0f);
                    p.resting = false;
                    p.owner = kart;
                    p.target = null;
                    p.age = 0f;
                    emit(RaceEvent.Type.BOUNCE, null, p.type, p.position, 1f);
                    return;
                }
                kart.hit(this);
                p.gone = true;
                return;
            }
        }
    }
}
