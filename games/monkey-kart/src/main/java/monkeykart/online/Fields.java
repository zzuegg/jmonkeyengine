package monkeykart.online;

import com.jme3.network.sync.AngleField;
import com.jme3.network.sync.FlagField;
import com.jme3.network.sync.IntegerField;
import com.jme3.network.sync.NumberField;
import com.jme3.network.sync.SyncProtocol;
import com.jme3.network.sync.SyncSchema;
import com.jme3.network.sync.SyncValues;
import com.jme3.network.sync.VectorField;
import java.util.Map;
import monkeykart.race.CreatureState;
import monkeykart.race.Gadget;
import monkeykart.race.HeistState;
import monkeykart.race.ItemType;
import monkeykart.race.Kart;
import monkeykart.race.KartInput;
import monkeykart.race.KartState;
import monkeykart.race.Meddler;
import monkeykart.race.MeddlerState;
import monkeykart.race.Parcel;
import monkeykart.race.Projectile;
import monkeykart.race.Race;
import monkeykart.race.WorldState;
import monkeykart.track.Surface;

/**
 * What the network keeps equal on all computers, and how to get it out of a race and into one. Each schema begins
 * with the number of the race, because the last race may still be fading away when the next one begins.
 */
final class Fields {

    static final int TICKS_PER_SECOND = Math.round(1f / Race.STEP);
    /** So updates go out 30 times a second. */
    private static final int TICKS_PER_UPDATE = 4;
    private static final float SECONDS = 0.002f;
    /** Stands for a time that has not come yet. */
    private static final float NEVER = -100_000f;

    static final SyncSchema INPUT = new SyncSchema("input");
    private static final NumberField THROTTLE = INPUT.number("throttle", 1f / 127f);
    private static final NumberField BRAKE = INPUT.number("brake", 1f / 127f);
    private static final NumberField STEER = INPUT.number("steer", 1f / 127f);
    private static final FlagField DRIFT = INPUT.flag("drift");
    private static final FlagField LOOK_BACK = INPUT.flag("lookBack");
    /** How often the player has pressed these so far. A press can't get lost this way. */
    static final IntegerField ITEMS = INPUT.integer("items");
    static final IntegerField ABILITIES = INPUT.integer("abilities");

    /** Everything that decides how a kart goes on. Guests simulate their own kart from it. */
    static final SyncSchema KART = new SyncSchema("kart");
    private static final IntegerField KART_RACE = KART.integer("race");
    private static final IntegerField KART_INDEX = KART.integer("index");
    private static final VectorField POSITION = KART.vector("position", 0.002f);
    private static final VectorField VELOCITY = KART.vector("velocity", 0.004f);
    private static final VectorField UP = KART.vector("up", 0.001f);
    private static final VectorField CARRIED = KART.vector("carried", 0.004f);
    private static final AngleField YAW = KART.angle("yaw", 16);
    private static final NumberField DISTANCE = KART.number("distance", 0.004f);
    private static final NumberField SIDE = KART.number("side", 0.004f).ownerOnly();
    private static final NumberField PROGRESS = KART.number("progress", 0.004f).ownerOnly();
    private static final NumberField STEERING = KART.number("steering", 0.004f);
    private static final NumberField DRIFT_TIME = KART.number("driftTime", SECONDS).ownerOnly();
    private static final NumberField BOOST_TIME = KART.number("boostTime", SECONDS);
    private static final NumberField SPIN_TIME = KART.number("spinTime", SECONDS);
    private static final NumberField SLOW_TIME = KART.number("slowTime", SECONDS);
    private static final NumberField CHARGE_TIME = KART.number("chargeTime", SECONDS);
    private static final NumberField SAFE_TIME = KART.number("safeTime", SECONDS).ownerOnly();
    private static final NumberField RESCUE_TIME = KART.number("rescueTime", SECONDS);
    private static final NumberField ABILITY_TIME = KART.number("abilityTime", SECONDS);
    private static final NumberField DRAFT_TIME = KART.number("draftTime", SECONDS).ownerOnly();
    private static final NumberField CLOSE_CALL_TIME = KART.number("closeCallTime", SECONDS).ownerOnly();
    private static final NumberField GUM_TIME = KART.number("gumTime", SECONDS).ownerOnly();
    private static final NumberField DRUM_PAUSE = KART.number("drumPause", SECONDS).ownerOnly();
    private static final NumberField AIR_TIME = KART.number("airTime", SECONDS).ownerOnly();
    private static final NumberField PACE = KART.number("pace", 0.0005f).ownerOnly();
    private static final NumberField LOWER_TIME = KART.number("lowerTime", SECONDS).ownerOnly();
    private static final NumberField FELL_AT = KART.number("fellAt", 0.01f).ownerOnly();
    private static final NumberField PIT_END = KART.number("pitEnd", 0.004f).ownerOnly();
    private static final NumberField RESCUE_PLACE = KART.number("rescuePlace", 0.004f).ownerOnly();
    private static final NumberField SAFE_DISTANCE = KART.number("lastSafeDistance", 0.004f).ownerOnly();
    private static final NumberField TURN_RATE = KART.number("turnRate", 0.001f);
    private static final NumberField LANTERN = KART.number("lantern", 0.0005f);
    private static final IntegerField DRIFT_DIRECTION = KART.integer("driftDirection");
    private static final IntegerField DRIFT_LEVEL = KART.integer("driftLevel");
    private static final IntegerField FALLS = KART.integer("falls").ownerOnly();
    private static final IntegerField SURFACE = KART.integer("surface");
    private static final IntegerField HOOKED = KART.integer("hooked");
    private static final IntegerField GUMMED = KART.integer("gummed");
    private static final IntegerField GROUND = KART.integer("ground");
    private static final FlagField GROUNDED = KART.flag("grounded");
    private static final FlagField RESCUED = KART.flag("rescued");
    private static final FlagField DRIFT_HELD = KART.flag("driftHeld").ownerOnly();

    /** What only the host decides about a kart. */
    static final SyncSchema RIDER = new SyncSchema("rider");
    private static final IntegerField RIDER_RACE = RIDER.integer("race");
    private static final IntegerField RIDER_INDEX = RIDER.integer("index");
    private static final IntegerField ITEM = RIDER.integer("item");
    private static final NumberField ITEM_ROLL = RIDER.number("itemRoll", 0.01f).ownerOnly();
    private static final FlagField SHIELD = RIDER.flag("shield");
    private static final FlagField LOOKS_BACK = RIDER.flag("looksBack");
    private static final IntegerField LAP = RIDER.integer("lap");
    private static final IntegerField RANK = RIDER.integer("rank");
    private static final IntegerField FINISH_PLACE = RIDER.integer("finishPlace");
    private static final NumberField FINISH_TIME = RIDER.number("finishTime", SECONDS);
    private static final NumberField BEST_LAP = RIDER.number("bestLap", SECONDS);
    private static final NumberField LAST_LAP = RIDER.number("lastLap", SECONDS);

    static final SyncSchema WORLD = new SyncSchema("world");
    static final IntegerField WORLD_RACE = WORLD.integer("race");
    /** The tick of the network at which the countdown began. */
    static final IntegerField WORLD_START = WORLD.integer("start");
    private static final IntegerField STAGE = WORLD.integer("stage");
    private static final IntegerField[] LAP_STARTS = integers(WORLD, "lapStart", WorldState.MOST_LAPS + 1);
    private static final IntegerField TURNED = WORLD.integer("turned");
    private static final IntegerField[] TURNED_AT = integers(WORLD, "turnedAt", WorldState.MOST_SWITCHES);
    private static final IntegerField[] BOXES = integers(WORLD, "boxes", WorldState.MOST_BOXES / 32);
    private static final IntegerField[] MANGOES = integers(WORLD, "mangoes", WorldState.MOST_MANGOES / 32);
    /** One more than the index of the kart, or 0 if there is no parcel. */
    private static final IntegerField HOLDER = WORLD.integer("holder");
    private static final IntegerField SENDER = WORLD.integer("sender");
    private static final NumberField FLIGHT = WORLD.number("flight", 0.01f);
    private static final NumberField FUSE = WORLD.number("fuse", 0.01f);

    static final SyncSchema PROJECTILE = new SyncSchema("projectile");
    private static final IntegerField PROJECTILE_RACE = PROJECTILE.integer("race");
    private static final IntegerField PROJECTILE_TYPE = PROJECTILE.integer("type");
    private static final IntegerField PROJECTILE_OWNER = PROJECTILE.integer("owner");
    private static final IntegerField PROJECTILE_TARGET = PROJECTILE.integer("target");
    private static final VectorField PROJECTILE_POSITION = PROJECTILE.vector("position", 0.005f);
    private static final VectorField PROJECTILE_VELOCITY = PROJECTILE.vector("velocity", 0.05f);
    private static final NumberField PROJECTILE_DISTANCE = PROJECTILE.number("distance", 0.05f);
    private static final AngleField PROJECTILE_YAW = PROJECTILE.angle("yaw", 10);
    private static final FlagField RESTING = PROJECTILE.flag("resting");

    static final SyncSchema GADGET = new SyncSchema("gadget");
    private static final IntegerField GADGET_RACE = GADGET.integer("race");
    private static final IntegerField GADGET_OWNER = GADGET.integer("owner");
    private static final IntegerField GADGET_ROAD = GADGET.integer("road");
    private static final VectorField GADGET_POSITION = GADGET.vector("position", 0.005f);
    private static final AngleField GADGET_YAW = GADGET.angle("yaw", 12);

    static final SyncSchema CREATURE = new SyncSchema("creature");
    private static final IntegerField CREATURE_RACE = CREATURE.integer("race");
    private static final IntegerField CREATURE_INDEX = CREATURE.integer("index");
    private static final VectorField CREATURE_POSITION = CREATURE.vector("position", 0.005f);
    private static final VectorField CREATURE_VELOCITY = CREATURE.vector("velocity", 0.05f);
    private static final VectorField CREATURE_OTHER = CREATURE.vector("other", 0.01f);
    private static final AngleField CREATURE_YAW = CREATURE.angle("yaw", 10);
    private static final IntegerField MOOD = CREATURE.integer("mood");
    private static final NumberField A = CREATURE.number("a", 0.01f);
    private static final NumberField B = CREATURE.number("b", 0.01f);
    private static final NumberField C = CREATURE.number("c", 0.01f);
    private static final NumberField D = CREATURE.number("d", 0.01f);

    /** The golden mango. Karts are one more than their index, or 0 for nobody. */
    static final SyncSchema HEIST = new SyncSchema("heist");
    static final IntegerField HEIST_RACE = HEIST.integer("race");
    private static final VectorField HEIST_POSITION = HEIST.vector("position", 0.005f);
    private static final NumberField HEIST_DISTANCE = HEIST.number("distance", 0.05f);
    private static final NumberField HEIST_SIDE = HEIST.number("side", 0.05f);
    private static final NumberField HEIST_WAY = HEIST.number("way", 0.1f);
    private static final IntegerField HEIST_CARRIER = HEIST.integer("carrier");
    private static final IntegerField HEIST_THROWER = HEIST.integer("thrower");
    private static final IntegerField HEIST_CATCHER = HEIST.integer("catcher");
    /** One more than the team, or 0. */
    private static final IntegerField HEIST_WINNER = HEIST.integer("winner");
    private static final FlagField HEIST_FLYING = HEIST.flag("flying");
    private static final IntegerField[] HEIST_POINTS = integers(HEIST, "points", 2);
    private static final IntegerField[] HEIST_DELIVERIES = integers(HEIST, "deliveries", HeistState.MOST_KARTS);

    /** The cards of the last driver. Cards and karts are one more than their number, or 0 for none. */
    static final SyncSchema MEDDLER = new SyncSchema("meddler");
    static final IntegerField MEDDLER_RACE = MEDDLER.integer("race");
    private static final IntegerField CHOOSER = MEDDLER.integer("chooser");
    private static final IntegerField[] HAND = integers(MEDDLER, "hand", Meddler.HAND);
    private static final IntegerField DEALT_AT = MEDDLER.integer("dealtAt");
    private static final IntegerField ACTIVE = MEDDLER.integer("active");
    private static final IntegerField BEFORE = MEDDLER.integer("before");
    private static final IntegerField PLAYED_AT = MEDDLER.integer("playedAt");

    private static final Map<SyncSchema, IntegerField> RACES = Map.of(KART, KART_RACE, RIDER, RIDER_RACE,
            WORLD, WORLD_RACE, PROJECTILE, PROJECTILE_RACE, GADGET, GADGET_RACE, CREATURE, CREATURE_RACE,
            HEIST, HEIST_RACE, MEDDLER, MEDDLER_RACE);

    private Fields() {
    }

    private static IntegerField[] integers(SyncSchema schema, String name, int count) {
        IntegerField[] fields = new IntegerField[count];
        for (int i = 0; i < count; i++) {
            fields[i] = schema.integer(name + i);
        }
        return fields;
    }

    static SyncProtocol createProtocol() {
        return new SyncProtocol(TICKS_PER_SECOND, TICKS_PER_UPDATE).add(KART).add(RIDER).add(WORLD).add(PROJECTILE)
                .add(GADGET).add(CREATURE).add(HEIST).add(MEDDLER).setInput(INPUT);
    }

    /** @return the number of the race that something belongs to */
    static int raceOf(SyncValues values) {
        return RACES.get(values.getSchema()).get(values);
    }

    /** @return the index of a kart, of the kart of a rider, or of a creature */
    static int indexOf(SyncValues values) {
        SyncSchema schema = values.getSchema();
        return (schema == KART ? KART_INDEX : schema == RIDER ? RIDER_INDEX : CREATURE_INDEX).get(values);
    }

    // ---- what a player does

    static void write(SyncValues values, KartInput input) {
        THROTTLE.set(values, input.throttle);
        BRAKE.set(values, input.brake);
        STEER.set(values, input.steer);
        DRIFT.set(values, input.drift);
        LOOK_BACK.set(values, input.lookBack);
    }

    /** Does not trust the sender: everything ends up in its range. */
    static void read(SyncValues values, KartInput input) {
        input.throttle = clamp(THROTTLE.get(values), 0f, 1f);
        input.brake = clamp(BRAKE.get(values), 0f, 1f);
        input.steer = clamp(STEER.get(values), -1f, 1f);
        input.drift = DRIFT.get(values);
        input.lookBack = LOOK_BACK.get(values);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    // ---- karts

    static void begin(SyncValues values, int race, int index) {
        SyncSchema schema = values.getSchema();
        (schema == KART ? KART_RACE : schema == RIDER ? RIDER_RACE : CREATURE_RACE).set(values, race);
        (schema == KART ? KART_INDEX : schema == RIDER ? RIDER_INDEX : CREATURE_INDEX).set(values, index);
    }

    static void write(SyncValues values, KartState state) {
        POSITION.set(values, state.position);
        VELOCITY.set(values, state.velocity);
        UP.set(values, state.up);
        CARRIED.set(values, state.carried);
        YAW.set(values, state.yaw);
        DISTANCE.set(values, state.distance);
        SIDE.set(values, state.side);
        PROGRESS.set(values, state.progress);
        STEERING.set(values, state.steering);
        DRIFT_TIME.set(values, state.driftTime);
        BOOST_TIME.set(values, state.boostTime);
        SPIN_TIME.set(values, state.spinTime);
        SLOW_TIME.set(values, state.slowTime);
        CHARGE_TIME.set(values, state.chargeTime);
        SAFE_TIME.set(values, state.safeTime);
        RESCUE_TIME.set(values, state.rescueTime);
        ABILITY_TIME.set(values, state.abilityTime);
        DRAFT_TIME.set(values, state.draftTime);
        CLOSE_CALL_TIME.set(values, state.closeCallTime);
        GUM_TIME.set(values, state.gumTime);
        DRUM_PAUSE.set(values, state.drumPause);
        AIR_TIME.set(values, state.airTime);
        PACE.set(values, state.pace);
        LOWER_TIME.set(values, state.lowerTime);
        FELL_AT.set(values, Math.max(NEVER, state.fellAt));
        PIT_END.set(values, state.pitEnd);
        RESCUE_PLACE.set(values, state.rescuePlace);
        SAFE_DISTANCE.set(values, state.lastSafeDistance);
        TURN_RATE.set(values, state.turnRate);
        LANTERN.set(values, state.lantern);
        DRIFT_DIRECTION.set(values, state.driftDirection);
        DRIFT_LEVEL.set(values, state.driftLevel);
        FALLS.set(values, state.falls);
        SURFACE.set(values, state.surface.ordinal());
        HOOKED.set(values, state.hooked + 1);
        GUMMED.set(values, state.gummed + 1);
        GROUND.set(values, state.ground + 1);
        GROUNDED.set(values, state.grounded);
        RESCUED.set(values, state.rescued);
        DRIFT_HELD.set(values, state.driftHeld);
    }

    /** Leaves alone what the values of the rider say. */
    static void read(SyncValues values, KartState state) {
        POSITION.get(values, state.position);
        VELOCITY.get(values, state.velocity);
        UP.get(values, state.up);
        CARRIED.get(values, state.carried);
        state.yaw = YAW.get(values);
        state.distance = DISTANCE.get(values);
        state.side = SIDE.get(values);
        state.progress = PROGRESS.get(values);
        state.steering = STEERING.get(values);
        state.driftTime = DRIFT_TIME.get(values);
        state.boostTime = BOOST_TIME.get(values);
        state.spinTime = SPIN_TIME.get(values);
        state.slowTime = SLOW_TIME.get(values);
        state.chargeTime = CHARGE_TIME.get(values);
        state.safeTime = SAFE_TIME.get(values);
        state.rescueTime = RESCUE_TIME.get(values);
        state.abilityTime = ABILITY_TIME.get(values);
        state.draftTime = DRAFT_TIME.get(values);
        state.closeCallTime = CLOSE_CALL_TIME.get(values);
        state.gumTime = GUM_TIME.get(values);
        state.drumPause = DRUM_PAUSE.get(values);
        state.airTime = AIR_TIME.get(values);
        state.pace = PACE.get(values);
        state.lowerTime = LOWER_TIME.get(values);
        state.fellAt = FELL_AT.get(values);
        state.pitEnd = PIT_END.get(values);
        state.rescuePlace = RESCUE_PLACE.get(values);
        state.lastSafeDistance = SAFE_DISTANCE.get(values);
        state.turnRate = TURN_RATE.get(values);
        state.lantern = LANTERN.get(values);
        state.driftDirection = DRIFT_DIRECTION.get(values);
        state.driftLevel = DRIFT_LEVEL.get(values);
        state.falls = FALLS.get(values);
        state.surface = Surface.values()[SURFACE.get(values)];
        state.hooked = HOOKED.get(values) - 1;
        state.gummed = GUMMED.get(values) - 1;
        state.ground = GROUND.get(values) - 1;
        state.grounded = GROUNDED.get(values);
        state.rescued = RESCUED.get(values);
        state.driftHeld = DRIFT_HELD.get(values);
    }

    static float distanceOf(SyncValues kart) {
        return DISTANCE.get(kart);
    }

    static void writeRider(SyncValues values, Kart kart) {
        ITEM.set(values, kart.item == null ? 0 : kart.item.ordinal() + 1);
        ITEM_ROLL.set(values, kart.itemRoll);
        SHIELD.set(values, kart.shield);
        LOOKS_BACK.set(values, kart.input.lookBack);
        LAP.set(values, kart.lap);
        RANK.set(values, kart.rank);
        FINISH_PLACE.set(values, kart.finishPlace);
        FINISH_TIME.set(values, kart.finishTime);
        BEST_LAP.set(values, kart.bestLap == Float.MAX_VALUE ? 0f : kart.bestLap);
        LAST_LAP.set(values, kart.lastLap);
    }

    static void readRider(SyncValues values, Kart kart) {
        kart.item = item(ITEM.get(values));
        kart.itemRoll = ITEM_ROLL.get(values);
        kart.shield = SHIELD.get(values);
        kart.input.lookBack = LOOKS_BACK.get(values);
        kart.lap = LAP.get(values);
        kart.rank = RANK.get(values);
        kart.finishPlace = FINISH_PLACE.get(values);
        kart.finished = kart.finishPlace > 0;
        kart.finishTime = FINISH_TIME.get(values);
        float best = BEST_LAP.get(values);
        kart.bestLap = best <= 0f ? Float.MAX_VALUE : best;
        kart.lastLap = LAST_LAP.get(values);
    }

    private static ItemType item(int number) {
        return number == 0 ? null : ItemType.values()[number - 1];
    }

    // ---- everything else

    static void write(SyncValues values, WorldState state, Parcel parcel) {
        STAGE.set(values, state.stage);
        set(LAP_STARTS, values, state.lapStarts);
        TURNED.set(values, state.turned);
        set(TURNED_AT, values, state.turnedAt);
        set(BOXES, values, state.boxes);
        set(MANGOES, values, state.mangoes);
        HOLDER.set(values, parcel == null ? 0 : parcel.holder.index + 1);
        if (parcel != null) {
            SENDER.set(values, parcel.sender.index);
            FLIGHT.set(values, parcel.flight);
            FUSE.set(values, parcel.fuse);
        }
    }

    static void read(SyncValues values, WorldState state) {
        state.stage = STAGE.get(values);
        get(LAP_STARTS, values, state.lapStarts);
        state.turned = TURNED.get(values);
        get(TURNED_AT, values, state.turnedAt);
        get(BOXES, values, state.boxes);
        get(MANGOES, values, state.mangoes);
    }

    private static void set(IntegerField[] fields, SyncValues values, int[] numbers) {
        for (int i = 0; i < fields.length; i++) {
            fields[i].set(values, numbers[i]);
        }
    }

    private static void get(IntegerField[] fields, SyncValues values, int[] numbers) {
        for (int i = 0; i < fields.length; i++) {
            numbers[i] = fields[i].get(values);
        }
    }

    static void readParcel(SyncValues values, Race race) {
        int holder = HOLDER.get(values);
        race.showParcel(holder == 0 ? null : race.karts().get(holder - 1), race.karts().get(SENDER.get(values)),
                FLIGHT.get(values), FUSE.get(values));
    }

    static void write(SyncValues values, int race, Projectile projectile) {
        PROJECTILE_RACE.set(values, race);
        PROJECTILE_TYPE.set(values, projectile.type.ordinal());
        PROJECTILE_OWNER.set(values, projectile.owner == null ? 0 : projectile.owner.index + 1);
        PROJECTILE_TARGET.set(values, projectile.target == null ? 0 : projectile.target.index + 1);
        PROJECTILE_POSITION.set(values, projectile.position);
        PROJECTILE_VELOCITY.set(values, projectile.velocity);
        PROJECTILE_DISTANCE.set(values, projectile.place.distance);
        PROJECTILE_YAW.set(values, projectile.yaw);
        RESTING.set(values, projectile.resting);
    }

    static Projectile createProjectile(SyncValues values, Race race) {
        int owner = PROJECTILE_OWNER.get(values);
        return race.showProjectile(ItemType.values()[PROJECTILE_TYPE.get(values)],
                owner == 0 ? null : race.karts().get(owner - 1));
    }

    static void read(SyncValues values, Race race, Projectile projectile) {
        int target = PROJECTILE_TARGET.get(values);
        projectile.target = target == 0 ? null : race.karts().get(target - 1);
        PROJECTILE_POSITION.get(values, projectile.position);
        PROJECTILE_VELOCITY.get(values, projectile.velocity);
        projectile.yaw = PROJECTILE_YAW.get(values);
        projectile.resting = RESTING.get(values);
    }

    static float projectileDistance(SyncValues values) {
        return PROJECTILE_DISTANCE.get(values);
    }

    static void write(SyncValues values, int race, Gadget gadget) {
        GADGET_RACE.set(values, race);
        GADGET_OWNER.set(values, gadget.owner.index);
        GADGET_ROAD.set(values, gadget.road);
        GADGET_POSITION.set(values, gadget.position);
        GADGET_YAW.set(values, gadget.yaw);
    }

    static Gadget createGadget(SyncValues values, Race race) {
        Gadget gadget = race.showGadget(race.karts().get(GADGET_OWNER.get(values)));
        gadget.road = GADGET_ROAD.get(values);
        GADGET_POSITION.get(values, gadget.position);
        gadget.yaw = GADGET_YAW.get(values);
        return gadget;
    }

    static void write(SyncValues values, CreatureState state) {
        CREATURE_POSITION.set(values, state.position);
        CREATURE_VELOCITY.set(values, state.velocity);
        CREATURE_OTHER.set(values, state.other);
        CREATURE_YAW.set(values, state.yaw);
        MOOD.set(values, state.mood);
        A.set(values, state.a);
        B.set(values, state.b);
        C.set(values, state.c);
        D.set(values, state.d);
    }

    static void read(SyncValues values, CreatureState state) {
        CREATURE_POSITION.get(values, state.position);
        CREATURE_VELOCITY.get(values, state.velocity);
        CREATURE_OTHER.get(values, state.other);
        state.yaw = CREATURE_YAW.get(values);
        state.mood = MOOD.get(values);
        state.a = A.get(values);
        state.b = B.get(values);
        state.c = C.get(values);
        state.d = D.get(values);
    }

    // ---- special races

    static void write(SyncValues values, HeistState state) {
        HEIST_POSITION.set(values, state.position);
        HEIST_DISTANCE.set(values, state.place.distance);
        HEIST_SIDE.set(values, state.place.side);
        HEIST_WAY.set(values, state.way);
        HEIST_CARRIER.set(values, state.carrier + 1);
        HEIST_THROWER.set(values, state.thrower + 1);
        HEIST_CATCHER.set(values, state.catcher + 1);
        HEIST_WINNER.set(values, state.winner + 1);
        HEIST_FLYING.set(values, state.flying);
        set(HEIST_POINTS, values, state.points);
        set(HEIST_DELIVERIES, values, state.deliveries);
    }

    static void read(SyncValues values, HeistState state) {
        HEIST_POSITION.get(values, state.position);
        state.place.distance = HEIST_DISTANCE.get(values);
        state.place.side = HEIST_SIDE.get(values);
        state.way = HEIST_WAY.get(values);
        state.carrier = HEIST_CARRIER.get(values) - 1;
        state.thrower = HEIST_THROWER.get(values) - 1;
        state.catcher = HEIST_CATCHER.get(values) - 1;
        state.winner = HEIST_WINNER.get(values) - 1;
        state.flying = HEIST_FLYING.get(values);
        get(HEIST_POINTS, values, state.points);
        get(HEIST_DELIVERIES, values, state.deliveries);
    }

    static void write(SyncValues values, MeddlerState state) {
        CHOOSER.set(values, state.chooser + 1);
        for (int i = 0; i < HAND.length; i++) {
            HAND[i].set(values, state.hand[i] + 1);
        }
        DEALT_AT.set(values, state.dealtAt);
        ACTIVE.set(values, state.active + 1);
        BEFORE.set(values, state.before + 1);
        PLAYED_AT.set(values, state.playedAt);
    }

    static void read(SyncValues values, MeddlerState state) {
        state.chooser = CHOOSER.get(values) - 1;
        for (int i = 0; i < HAND.length; i++) {
            state.hand[i] = HAND[i].get(values) - 1;
        }
        state.dealtAt = DEALT_AT.get(values);
        state.active = ACTIVE.get(values) - 1;
        state.before = BEFORE.get(values) - 1;
        state.playedAt = PLAYED_AT.get(values);
    }
}
