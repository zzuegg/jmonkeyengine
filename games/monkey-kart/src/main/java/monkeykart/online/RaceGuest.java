package monkeykart.online;

import com.jme3.asset.AssetManager;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.network.Client;
import com.jme3.network.ClientStateListener;
import com.jme3.network.sync.ClientPrediction;
import com.jme3.network.sync.PredictedSimulation;
import com.jme3.network.sync.RemoteObject;
import com.jme3.network.sync.SyncClientService;
import com.jme3.network.sync.SyncListener;
import com.jme3.network.sync.SyncSchema;
import com.jme3.network.sync.SyncValues;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import monkeykart.app.RaceSetup;
import monkeykart.race.CreatureState;
import monkeykart.race.Gadget;
import monkeykart.race.HeistState;
import monkeykart.race.Kart;
import monkeykart.race.KartInput;
import monkeykart.race.KartState;
import monkeykart.race.MeddlerState;
import monkeykart.race.Projectile;
import monkeykart.race.Race;
import monkeykart.race.RaceEvent;
import monkeykart.race.Turntable;
import monkeykart.race.WorldState;
import monkeykart.track.Track;
import monkeykart.view.Driver;

/**
 * Takes part in a race that runs on the computer of the host. The kart of the player reacts at once, because this
 * computer drives it ahead and corrects it when the host knows better. Everybody else is shown a moment late, but
 * smoothly. The race of a guest only shows: its rules never run, except for driving the own kart.
 */
public final class RaceGuest extends OnlineGame {

    private static final int LONGEST_REASON = 80;
    /** After this many seconds without news the player is told. */
    private static final double SILENCE = 0.5;
    private static final Logger LOG = Logger.getLogger(RaceGuest.class.getName());
    /** For how many seconds a mango stays away that the own kart has touched, until the host has confirmed it. */
    private static final float BELIEF = 0.6f;
    /** How fast time goes on while the others catch up with it, and the share of the way back that is left after a second. */
    private static final float SLOW = 0.6f;
    private static final float SLIDE = 0.05f;

    private final Client client;
    private final SyncClientService sync;
    private final KartInput controls = new KartInput();
    private final List<Player> players = new ArrayList<>();
    private String name;
    private Driver driver;
    private RaceSetup.Mode wish = RaceSetup.Mode.RACE;
    private int self = -1;
    private boolean greeted;
    private String failure;
    private boolean closed;

    private List<String> racers = List.of();
    private boolean ready;
    /** The tick of the network at which the countdown began, or -1. */
    private int startTick = -1;
    private RemoteObject world;
    /** What a special race needs besides, or null. */
    private RemoteObject heist;
    private RemoteObject meddler;
    /** The own kart as it really is on this computer, while the race has it a little smoother. */
    private final KartState exact = new KartState();
    private boolean predicts;
    private int items;
    private int abilities;
    /** What the race shows now, in steps. Only grows. */
    private double moment;
    /** How far the own kart is still ahead of where the host drives it since the finish. */
    private final Vector3f handover = new Vector3f();
    private float ahead;
    private final Deque<News> news = new ArrayDeque<>();
    private final KartState state = new KartState();
    private final CreatureState creatureState = new CreatureState();
    private final WorldState worldState = new WorldState();
    private final SyncValues latestKart = new SyncValues(Fields.KART);
    private final SyncValues latestRider = new SyncValues(Fields.RIDER);
    private final SyncValues latestWorld = new SyncValues(Fields.WORLD);
    private final HeistState heistState = new HeistState();
    private final HeistState latestHeistState = new HeistState();
    private final MeddlerState meddlerState = new MeddlerState();
    private final SyncValues latestHeist = new SyncValues(Fields.HEIST);
    private final SyncValues latestMeddler = new SyncValues(Fields.MEDDLER);
    private final SyncValues latestProjectile = new SyncValues(Fields.PROJECTILE);
    private final float[] angles = new float[16];

    /** Drives the own kart from an older state on, over and over. */
    private final PredictedSimulation simulation = new PredictedSimulation() {
        @Override
        public void readInput(SyncValues input) {
            Fields.write(input, controls);
            // Never 0, which stands for no news.
            items += controls.useItem ? 1 : 0;
            abilities += controls.useAbility ? 1 : 0;
            Fields.ITEMS.set(input, items);
            Fields.ABILITIES.set(input, abilities);
            controls.useItem = false;
            controls.useAbility = false;
        }

        @Override
        public void load(SyncValues values) {
            kart.save(race, state);
            Fields.read(values, state);
            kart.load(race, state);
        }

        @Override
        public void save(SyncValues values) {
            kart.save(race, state);
            Fields.write(values, state);
        }

        @Override
        public void step(SyncValues input, int tick, boolean replay) {
            Fields.read(input, kart.input);
            race.drive(kart, tick - startTick, replay);
        }
    };

    /**
     * Joins a lobby.
     *
     * @param client a client for {@link #GAME} and {@link #VERSION} that has not been started, made after
     * {@link #prepareNetwork()}
     */
    public RaceGuest(Client client, AssetManager assets, String name, Driver driver) {
        super(assets);
        this.client = client;
        this.name = cleanName(name);
        this.driver = driver;
        sync = new SyncClientService(Fields.createProtocol());
        client.getServices().addService(sync);
        sync.addListener(new SyncListener() {
            @Override
            public void objectAdded(RemoteObject object) {
                // It is part of the race from the next picture on.
            }

            @Override
            public void objectRemoved(RemoteObject object) {
                removeFromRace(object);
            }
        });
        client.addMessageListener((source, message) -> arrived.add(() -> receive((Message) message)), Message.class);
        client.addClientStateListener(new ClientStateListener() {
            @Override
            public void clientConnected(Client connected) {
                // The next update says hello.
            }

            @Override
            public void clientDisconnected(Client disconnected, DisconnectInfo info) {
                String reason = info == null || info.error != null || info.reason == null ? "The connection to the host is lost."
                        : cleanText(info.reason, LONGEST_REASON);
                arrived.add(() -> fail(reason));
            }
        });
        client.start();
    }

    /** Must be called before the client is made. */
    public static void prepareNetwork() {
        RaceHost.awaitClosed();
        Message.register(false);
    }

    @Override
    public List<Player> players() {
        return Collections.unmodifiableList(players);
    }

    @Override
    public int self() {
        return self;
    }

    @Override
    public void setPlayer(String nextName, Driver nextDriver) {
        name = cleanName(nextName);
        driver = nextDriver;
        greeted = false;
    }

    @Override
    public void setWish(RaceSetup.Mode next) {
        wish = next;
        greeted = false;
    }

    private void fail(String reason) {
        if (failure == null && !closed) {
            failure = reason;
        }
    }

    private void receive(Message message) {
        if (failure != null || message.kind() == null) {
            return;
        }
        try {
            switch (message.kind()) {
                case LOBBY:
                    message.read(this::readLobby);
                    break;
                case START:
                    message.read(this::readStart);
                    break;
                case NEWS:
                    if (race != null) {
                        News.read(message, number, race, news::add);
                    }
                    break;
                case END:
                    message.read(in -> {
                        if (in.readInt() == number) {
                            leaveRace();
                        }
                    });
                    break;
                default:
                    break;
            }
        } catch (IOException | RuntimeException e) {
            misunderstand(e);
        }
    }

    private void misunderstand(Exception e) {
        LOG.log(Level.WARNING, "The host sent something wrong", e);
        fail("This computer did not understand the host.");
        if (client.isStarted()) {
            client.close();
        }
    }

    private void readLobby(DataInputStream in) throws IOException {
        String chosen = in.readUTF();
        checkTrack(chosen);
        track = chosen;
        mode = readMode(in);
        together = in.readBoolean();
        difficulty = in.readFloat();
        racing = in.readBoolean();
        untilStart = in.readFloat();
        if (!(untilStart >= -1f && untilStart <= QuickRace.PATIENCE)) {
            throw new IOException("No time to start: " + untilStart);
        }
        self = in.readByte();
        players.clear();
        players.addAll(readPlayers(in));
        if (greeted && self >= 0) {
            // The host decides who gets a driver that two of them want.
            driver = players.get(self).driver;
        }
    }

    /** The name becomes the name of a file. */
    private static void checkTrack(String name) throws IOException {
        if (!name.matches("[A-Za-z0-9]+")) {
            throw new IOException("No track: " + name);
        }
    }

    // ---- races

    private void readStart(DataInputStream in) throws IOException {
        leaveRace();
        number = in.readInt();
        String trackName = in.readUTF();
        checkTrack(trackName);
        int fingerprint = in.readInt();
        RaceSetup.Mode about = readMode(in);
        boolean areTogether = in.readBoolean();
        float level = in.readFloat();
        long seed = in.readLong();
        int player = in.readByte();
        List<Player> racing = readPlayers(in);
        Track loaded = (Track) assets.loadAsset("Tracks/" + trackName + ".track");
        if (loaded.fingerprint() != fingerprint) {
            fail("The host has another version of this track.");
            client.close();
            return;
        }
        setup = RaceSetup.online(about, trackName, drivers(racing), areTogether, level, seed);
        List<String> names = new ArrayList<>();
        for (Player each : racing) {
            names.add(each.name);
        }
        racers = names;
        race = setup.createRace(loaded);
        kart = setup.kartOf(race, player);
        ready = false;
        items = 0;
        abilities = 0;
        controls.clear();
    }

    private void leaveRace() {
        sync.stopPrediction();
        for (RemoteObject object : sync.getObjects()) {
            object.setGameObject(null);
        }
        predicts = false;
        world = null;
        heist = null;
        meddler = null;
        startTick = -1;
        moment = 0;
        ahead = 0f;
        news.clear();
        handover.zero();
        race = null;
        kart = null;
        setup = null;
    }

    @Override
    List<String> racers() {
        return racers;
    }

    @Override
    public void ready() {
        if (!ready && race != null && client.isConnected()) {
            ready = true;
            int loaded = number;
            client.send(new Message(Message.Kind.READY, out -> out.writeInt(loaded)));
        }
    }

    @Override
    public boolean isWaiting() {
        return race != null && startTick < 0;
    }

    @Override
    public boolean isHostSilent() {
        return race != null && startTick >= 0 && sync.getSilence() > SILENCE;
    }

    @Override
    public KartInput controls() {
        return controls;
    }

    @Override
    public void update(float seconds) {
        runArrived();
        if (closed || failure != null) {
            return;
        }
        countDown(seconds);
        if (!greeted && client.isConnected()) {
            greeted = true;
            client.send(new Message(Message.Kind.HELLO, out -> {
                out.writeUTF(name);
                out.writeUTF(driver.name());
                out.writeUTF(wish.name());
            }));
        }
        try {
            if (predicts) {
                kart.load(race, exact);
            }
            sync.update();
            if (predicts) {
                kart.save(race, exact);
            }
            if (race != null) {
                show(seconds);
            }
        } catch (RuntimeException e) {
            misunderstand(e);
        }
    }

    private void show(float seconds) {
        if (world == null || world.isRemoved()) {
            world = find(Fields.WORLD);
            if (world == null) {
                return;
            }
            startTick = Fields.WORLD_START.get(world.getValues());
        }
        world.getLatestValues(latestWorld);
        Fields.read(latestWorld, worldState);
        race.load(worldState, seconds);
        Fields.readParcel(world.getValues(), race);
        if (race.meddler() != null) {
            meddler = meddler == null ? find(Fields.MEDDLER) : meddler;
            if (meddler != null) {
                Fields.read(meddler.getLatestValues(latestMeddler), meddlerState);
                race.meddler().load(meddlerState);
            }
        }

        // Where the turning ground was when the others were where they are shown.
        double view = sync.getViewTick() - startTick;
        measureAngles(view, angles);
        ClientPrediction prediction = predicts ? sync.getPrediction() : null;
        boolean isAhead = prediction != null && prediction.getTick() > 0;
        // Goes on without a jump back when the host takes over after the finish.
        double wanted = isAhead ? prediction.getViewTick() - startTick : view;
        moment = isAhead || wanted > moment ? Math.max(moment, wanted) : moment
                + Math.min(seconds, 0.1f) * SLOW / Race.STEP;
        int step = (int) Math.floor(moment);
        ahead = (float) (moment - step) * Race.STEP;
        race.setMoment(step);
        for (int i = 0; i < race.turntables().size(); i++) {
            Turntable turntable = race.turntables().get(i);
            angles[i] = turntable.angle + turntable.rate * ahead - angles[i];
        }

        for (RemoteObject object : sync.getObjects()) {
            if (Fields.raceOf(object.getValues()) == number) {
                show(object, seconds);
            }
        }
        if (isAhead) {
            showOwn(prediction);
        }
        if (race.heist() != null) {
            showHeist();
        }
        race.followMoment(seconds);
        tellNews(view);
    }

    /** The golden mango is where the others are shown, unless it has to do with the own kart, which is ahead of them. */
    private void showHeist() {
        heist = heist == null ? find(Fields.HEIST) : heist;
        if (heist == null) {
            return;
        }
        Fields.read(heist.getValues(), heistState);
        Fields.read(heist.getLatestValues(latestHeist), latestHeistState);
        boolean isAboutOwn = latestHeistState.isAbout(kart) || heistState.isAbout(kart);
        // Between two states the distance can jump, from the end of a lap to the beginning of the next.
        heistState.place.distance = latestHeistState.place.distance;
        heistState.place.side = latestHeistState.place.side;
        race.heist().load(isAboutOwn || latestHeistState.winner >= 0 ? latestHeistState : heistState);
    }

    private void measureAngles(double tick, float[] store) {
        int step = (int) Math.floor(tick);
        race.setMoment(step);
        for (int i = 0; i < race.turntables().size(); i++) {
            Turntable turntable = race.turntables().get(i);
            store[i] = turntable.angle + turntable.rate * (float) (tick - step) * Race.STEP;
        }
    }

    private RemoteObject find(SyncSchema schema) {
        for (RemoteObject object : sync.getObjects()) {
            if (object.getSchema() == schema && Fields.raceOf(object.getValues()) == number) {
                return object;
            }
        }
        return null;
    }

    private void show(RemoteObject object, float seconds) {
        SyncValues values = object.getValues();
        SyncSchema schema = object.getSchema();
        if (schema == Fields.KART) {
            Kart shown = race.karts().get(Fields.indexOf(values));
            if (shown == kart) {
                follow(object);
            }
            if (shown != kart || !predicts) {
                showOther(object, shown);
            }
            if (shown == kart && !predicts) {
                // Not back at once to where the host has it.
                handover.multLocal(FastMath.pow(SLIDE, seconds));
                shown.position.addLocal(handover);
            }
        } else if (schema == Fields.RIDER) {
            Kart shown = race.karts().get(Fields.indexOf(values));
            boolean isOwn = shown == kart;
            boolean looksBack = shown.input.lookBack;
            // Places and times must not slide from one to the next.
            Fields.readRider(object.getLatestValues(latestRider), shown);
            if (isOwn && predicts) {
                shown.input.lookBack = looksBack;
                kart.save(race, state);
                exact.item = state.item;
                exact.itemRoll = state.itemRoll;
                exact.shield = state.shield;
                exact.lap = state.lap;
                exact.finished = state.finished;
            }
        } else if (schema == Fields.CREATURE) {
            Fields.read(values, creatureState);
            race.creatures().get(Fields.indexOf(values)).load(creatureState);
        } else if (schema == Fields.PROJECTILE) {
            Projectile projectile = (Projectile) object.getGameObject();
            if (projectile == null) {
                projectile = Fields.createProjectile(values, race);
                object.setGameObject(projectile);
            }
            Fields.read(values, race, projectile);
            projectile.age += seconds;
            float near = Fields.projectileDistance(object.getLatestValues(latestProjectile));
            race.track().locate(projectile.position, race.track().wrap(near), projectile.place);
        } else if (schema == Fields.GADGET) {
            Gadget gadget = (Gadget) object.getGameObject();
            if (gadget == null) {
                gadget = Fields.createGadget(values, race);
                object.setGameObject(gadget);
            }
            gadget.age += seconds;
        }
    }

    /** Begins to drive the own kart ahead when the host gives it to this player, and stops when it takes it back. */
    private void follow(RemoteObject object) {
        if (object.isOwned() && !predicts) {
            showOther(object, kart);
            kart.save(race, exact);
            sync.predict(object, simulation).setSmoothing(0.08, 3);
            predicts = true;
            handover.zero();
        } else if (!object.isOwned() && predicts) {
            sync.stopPrediction();
            predicts = false;
            kart.save(race, state);
            handover.set(state.position);
            Fields.read(object.getValues(), state);
            handover.subtractLocal(state.position);
        }
    }

    private void showOther(RemoteObject object, Kart shown) {
        SyncValues values = object.getValues();
        shown.save(race, state);
        Fields.read(values, state);
        if (state.ground >= 0) {
            // The ground is shown later than the kart, so take the kart along with it.
            turn(race.turntables().get(state.ground), angles[state.ground]);
        }
        // Between two states the distance can jump, from the end of a lap to the beginning of the next.
        state.distance = Fields.distanceOf(object.getLatestValues(latestKart));
        shown.load(race, state);
        race.track().locate(shown.position, race.track().wrap(state.distance), shown.place);
    }

    private void turn(Turntable turntable, float angle) {
        float sin = FastMath.sin(angle);
        float cos = FastMath.cos(angle);
        turn(state.position.subtractLocal(turntable.position), sin, cos).addLocal(turntable.position);
        turn(state.velocity, sin, cos);
        turn(state.carried, sin, cos);
        state.yaw += angle;
    }

    private static Vector3f turn(Vector3f vector, float sin, float cos) {
        return vector.set(vector.x * cos + vector.z * sin, vector.y, vector.z * cos - vector.x * sin);
    }

    /** Shows the own kart between two steps, and lets it slide to where it belongs after a correction. */
    private void showOwn(ClientPrediction prediction) {
        kart.save(race, state);
        float distance = state.distance;
        float side = state.side;
        Fields.read(prediction.getValues(), state);
        state.distance = distance;
        state.side = side;
        kart.load(race, state);
        race.believeTouches(kart, BELIEF);
    }

    private void removeFromRace(RemoteObject object) {
        Object shown = object.getGameObject();
        if (race == null || shown == null) {
            return;
        }
        if (shown instanceof Projectile) {
            race.removeProjectile((Projectile) shown);
        } else if (shown instanceof Gadget) {
            race.removeGadget((Gadget) shown);
        }
    }

    /** Tells what has happened by the moment that is shown. */
    private void tellNews(double view) {
        for (Iterator<News> i = news.iterator(); i.hasNext();) {
            News next = i.next();
            RaceEvent event = next.event;
            boolean isOwn = event.kart == kart;
            // The end of a heist comes for everybody at once, after the point that decides it.
            boolean isEnd = race.heist() != null && event.type == RaceEvent.Type.FINISH;
            if (next.tick > view && (!isOwn || isEnd) && !isAheadOfOthers(event.type)
                    || isEnd && race.heist().winner() < 0) {
                continue;
            }
            i.remove();
            // This computer has told about its own driving and about the countdown already.
            boolean isKnown = isOwn && event.isOfDriving && predicts || event.type == RaceEvent.Type.COUNTDOWN
                    || event.type == RaceEvent.Type.GO;
            if (!isKnown) {
                race.tell(event);
            }
        }
    }

    /** @return whether something happens to what is shown at the time of the own kart */
    private static boolean isAheadOfOthers(RaceEvent.Type type) {
        switch (type) {
            case STAGE:
            case TURNED_AROUND:
            case TOTEM_LANDED:
            case BOMB_LANDED:
            case BELLS:
            case GONG:
            case CARDS_DEALT:
            case CARD_PLAYED:
                return true;
            default:
                return false;
        }
    }

    @Override
    public float ahead() {
        // The network has already moved everything to the moment of the picture.
        return 0f;
    }

    @Override
    public float timeAhead() {
        return ahead;
    }

    /** @return how the own kart is driven ahead, for tests, or null */
    ClientPrediction prediction() {
        return sync.getPrediction();
    }

    /** @return the step at which the others are shown, for tests */
    double viewStep() {
        return sync.getViewTick() - startTick;
    }

    @Override
    public String failure() {
        return failure;
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            if (client.isStarted()) {
                client.close();
            }
        }
    }
}
