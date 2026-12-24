package monkeykart.online;

import com.jme3.asset.AssetManager;
import com.jme3.math.Vector3f;
import com.jme3.network.ConnectionListener;
import com.jme3.network.HostedConnection;
import com.jme3.network.Server;
import com.jme3.network.kernel.KernelException;
import com.jme3.network.sync.HostedObject;
import com.jme3.network.sync.SyncHostedService;
import com.jme3.network.sync.SyncValues;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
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
import monkeykart.race.WorldState;
import monkeykart.track.Track;
import monkeykart.view.Driver;

/** The computer that runs the race for everybody. */
public final class RaceHost extends OnlineGame {

    private static final Logger LOG = Logger.getLogger(RaceHost.class.getName());
    /** Whoever needs longer to load joins while the race is under way. */
    private static final float LONGEST_WAIT = 25f;
    /** After a long frame the race continues instead of catching up. */
    private static final float MOST_CATCH_UP = 0.25f;
    /** Whoever connects has to say hello within this time. */
    private static final float LONGEST_SILENCE = 10f;
    /** Guests have little to say. Whoever sends more than this is broken or means harm. */
    private static final int LARGEST_MESSAGE = 1000;
    private static final int MOST_WAITING = 50;
    /** Nobody drives so far in a step. */
    private static final float JUMP = 3f;

    private static final class Member extends Player {
        /** Null for the player who hosts. */
        final HostedConnection connection;
        boolean ready;
        /** The kart in the current race, or null. */
        Kart kart;
        int items;
        int abilities;

        Member(HostedConnection connection, String name, Driver driver, RaceSetup.Mode wish) {
            super(name, driver, wish);
            this.connection = connection;
        }
    }

    private final Server server;
    private final SyncHostedService sync;
    private final List<Member> members = new ArrayList<>();
    private final Member own;
    /** Connections that have not said hello yet, and for how many seconds. */
    private final Map<HostedConnection, Float> silent = new HashMap<>();
    /** How many messages of each connection wait for the thread of the game. */
    private final Map<HostedConnection, AtomicInteger> waiting = new ConcurrentHashMap<>();
    /** Whose messages do not count any more. */
    private final Set<HostedConnection> dismissed = Collections.newSetFromMap(new WeakHashMap<>());
    private boolean lobbyChanged;
    private List<String> racers = List.of();
    private float waited;
    private boolean started;
    private float leftover;
    /** Counts the steps of all races and lobbies. */
    private int tick;
    private int startTick;
    private boolean closed;

    private final List<HostedObject> karts = new ArrayList<>();
    private final List<HostedObject> riders = new ArrayList<>();
    private final List<HostedObject> creatures = new ArrayList<>();
    private final List<Vector3f> lastPositions = new ArrayList<>();
    private final Map<Projectile, HostedObject> projectiles = new IdentityHashMap<>();
    private final Map<Gadget, HostedObject> gadgets = new IdentityHashMap<>();
    private HostedObject world;
    /** What a special race needs besides, or null. */
    private HostedObject heist;
    private HostedObject meddler;
    private final Vector3f lastMango = new Vector3f();
    private static volatile Thread closing;
    /** For tests. */
    Runnable afterStep = () -> { };
    private final Map<Integer, List<RaceEvent>> news = new HashMap<>();
    private final SyncValues input = new SyncValues(Fields.INPUT);
    private final KartState kartState = new KartState();
    private final CreatureState creatureState = new CreatureState();
    private final WorldState worldState = new WorldState();
    private final HeistState heistState = new HeistState();
    private final MeddlerState meddlerState = new MeddlerState();

    /**
     * Opens a lobby.
     *
     * @param server a server for {@link #GAME} and {@link #VERSION} that has not been started, made after
     * {@link #prepareNetwork()}
     * @param track the name of the first track
     */
    public RaceHost(Server server, AssetManager assets, String name, Driver driver, String track) {
        super(assets);
        this.server = server;
        this.track = track;
        own = new Member(null, cleanName(name), driver, mode);
        members.add(own);
        sync = new SyncHostedService(Fields.createProtocol());
        server.getServices().addService(sync);
        // Strangers and those who only wait for the next race get nothing of this one.
        sync.setFilter((object, connection) -> {
            Member member = memberOf(connection);
            return member == null || member.kart == null ? 0f : 1f;
        });
        server.addMessageListener((source, message) -> enqueue(source, (Message) message), Message.class);
        server.addConnectionListener(new ConnectionListener() {
            @Override
            public void connectionAdded(Server from, HostedConnection connection) {
                arrived.add(() -> connectionArrived(connection));
            }

            @Override
            public void connectionRemoved(Server from, HostedConnection connection) {
                arrived.add(() -> {
                    silent.remove(connection);
                    waiting.remove(connection);
                    remove(connection);
                });
            }
        });
        server.start();
    }

    /** Must be called before the server is made. */
    public static void prepareNetwork() {
        awaitClosed();
        Message.register(true);
    }

    /** @return whether an earlier race is still being closed, so that {@link #prepareNetwork()} would have to wait */
    public static boolean isClosing() {
        Thread thread = closing;
        return thread != null && thread.isAlive();
    }

    /** Waits until the last race that this computer has hosted is closed for everybody. */
    public static void awaitClosed() {
        Thread thread = closing;
        if (thread != null) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            closing = null;
        }
    }

    @Override
    public List<Player> players() {
        return Collections.unmodifiableList(members);
    }

    @Override
    public int self() {
        return 0;
    }

    @Override
    public void setPlayer(String name, Driver driver) {
        own.name = cleanName(name);
        // The host may have any driver, and whoever had it before gets another one.
        own.driver = driver;
        for (Member member : members) {
            if (member != own && member.driver == driver) {
                member.driver = free(driver);
            }
        }
        lobbyChanged = true;
    }

    @Override
    public void setWish(RaceSetup.Mode wish) {
        own.wish = wish;
        lobbyChanged = true;
    }

    /**
     * Chooses what the next race is about.
     *
     * @param areTogether whether all players are in one team of a heist, if they fit
     */
    public void chooseMode(RaceSetup.Mode nextMode, boolean areTogether) {
        mode = nextMode;
        together = areTogether;
        lobbyChanged = true;
    }

    /** Chooses where to race next. */
    public void choose(String nextTrack, float nextDifficulty) {
        track = nextTrack;
        difficulty = nextDifficulty;
        lobbyChanged = true;
    }

    /** Tells everybody when the race starts. Whoever calls this also has to start it. */
    void setUntilStart(float seconds) {
        untilStart = seconds;
        lobbyChanged = true;
    }

    /** @return whether one of the players has finished the race */
    boolean isAnybodyHome() {
        return members.stream().anyMatch(member -> member.kart != null && member.kart.finished);
    }

    /** @return whether all players in the race have finished it */
    boolean isEverybodyHome() {
        return members.stream().allMatch(member -> member.kart == null || member.kart.finished);
    }

    /** @return a driver that nobody has, the wanted one if possible */
    private Driver free(Driver wanted) {
        List<Driver> taken = drivers(members);
        if (!taken.contains(wanted)) {
            return wanted;
        }
        for (Driver driver : Driver.values()) {
            if (!taken.contains(driver)) {
                return driver;
            }
        }
        throw new IllegalStateException("More players than drivers");
    }

    // ---- the lobby

    private Member memberOf(HostedConnection connection) {
        for (Member member : members) {
            if (member.connection == connection) {
                return member;
            }
        }
        return null;
    }

    void connectionArrived(HostedConnection connection) {
        // Its greeting can be faster than this news.
        if (memberOf(connection) == null && !dismissed.contains(connection)) {
            silent.put(connection, 0f);
        }
    }

    /** @return the connection of the player who came last, for tests */
    HostedConnection lastConnection() {
        return members.get(members.size() - 1).connection;
    }

    /** Runs on a thread of the network. */
    private void enqueue(HostedConnection source, Message message) {
        AtomicInteger count = waiting.computeIfAbsent(source, s -> new AtomicInteger());
        if (message.size() > LARGEST_MESSAGE || count.get() >= MOST_WAITING) {
            if (count.getAndSet(Integer.MAX_VALUE / 2) < Integer.MAX_VALUE / 2) {
                arrived.add(() -> dismiss(source, "The other computer sent too much."));
            }
            return;
        }
        count.incrementAndGet();
        arrived.add(() -> {
            count.decrementAndGet();
            receive(source, message);
        });
    }

    /** Ends a connection, which may have ended by itself already. */
    private void dismiss(HostedConnection connection, String reason) {
        silent.remove(connection);
        dismissed.add(connection);
        remove(connection);
        try {
            connection.close(reason);
        } catch (KernelException e) {
            LOG.log(Level.FINE, "Already closed", e);
        }
    }

    private void dismissSilent(float seconds) {
        silent.replaceAll((connection, time) -> time + Math.min(seconds, MOST_CATCH_UP));
        for (HostedConnection connection : new ArrayList<>(silent.keySet())) {
            if (silent.get(connection) > LONGEST_SILENCE) {
                dismiss(connection, "This computer said nothing.");
            }
        }
    }

    private void receive(HostedConnection source, Message message) {
        if (dismissed.contains(source)) {
            return;
        }
        try {
            Member member = memberOf(source);
            if (message.kind() == Message.Kind.HELLO) {
                message.read(in -> greet(source, member, in.readUTF(), in.readUTF(), readMode(in)));
            } else if (message.kind() == Message.Kind.READY && member != null) {
                message.read(in -> member.ready |= in.readInt() == number);
            }
        } catch (IOException | IllegalArgumentException e) {
            LOG.log(Level.INFO, "A guest sent something wrong", e);
            dismiss(source, "The other computer did not understand this one.");
        }
    }

    private void greet(HostedConnection source, Member known, String name, String driverName,
            RaceSetup.Mode wish) {
        Driver driver = Driver.valueOf(driverName);
        Member member = known;
        if (member == null) {
            if (members.size() == MOST_PLAYERS) {
                dismiss(source, "This race is full.");
                return;
            }
            if (server.getConnection(source.getId()) == null) {
                // Already gone.
                return;
            }
            member = new Member(source, cleanName(name), free(driver), wish);
            members.add(member);
            silent.remove(source);
        } else if (race == null) {
            member.name = cleanName(name);
            if (!drivers(members).contains(driver)) {
                member.driver = driver;
            }
        }
        member.wish = wish;
        lobbyChanged = true;
    }

    private void remove(HostedConnection connection) {
        Member member = memberOf(connection);
        if (member == null) {
            return;
        }
        members.remove(member);
        lobbyChanged = true;
        if (member.kart != null && race != null) {
            if (started) {
                karts.get(member.kart.index).setOwner(null);
                riders.get(member.kart.index).setOwner(null);
            }
            race.letComputerDrive(member.kart, setup.difficulty);
        }
    }

    private void sendLobby() {
        lobbyChanged = false;
        for (Member receiver : members) {
            send(receiver, new Message(Message.Kind.LOBBY, out -> {
                out.writeUTF(track);
                out.writeUTF(mode.name());
                out.writeBoolean(together);
                out.writeFloat(difficulty);
                out.writeBoolean(race != null);
                out.writeFloat(untilStart);
                out.writeByte(members.indexOf(receiver));
                writePlayers(out, members);
            }));
        }
    }

    private static void send(Member receiver, Message message) {
        if (receiver.connection != null) {
            try {
                receiver.connection.send(message);
            } catch (KernelException e) {
                // The news that it has gone is on the way.
                LOG.log(Level.FINE, "Can't send", e);
            }
        }
    }

    // ---- races

    /** Leaves the lobby with everybody who is there. */
    public void startRace(long seed) {
        if (race != null) {
            throw new IllegalStateException("There already is a race");
        }
        number++;
        racing = true;
        setup = RaceSetup.online(mode, track, drivers(members), together, difficulty, seed);
        Track loaded = (Track) assets.loadAsset("Tracks/" + track + ".track");
        race = setup.createRace(loaded);
        setup.addComputers(race);
        started = false;
        waited = 0f;
        List<String> names = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            Member member = members.get(i);
            member.kart = setup.kartOf(race, i);
            member.ready = false;
            member.items = 0;
            member.abilities = 0;
            names.add(member.name);
        }
        racers = names;
        kart = own.kart;
        for (int i = 0; i < members.size(); i++) {
            int player = i;
            send(members.get(i), new Message(Message.Kind.START, out -> {
                out.writeInt(number);
                out.writeUTF(track);
                out.writeInt(loaded.fingerprint());
                out.writeUTF(mode.name());
                out.writeBoolean(together);
                out.writeFloat(difficulty);
                out.writeLong(seed);
                out.writeByte(player);
                writePlayers(out, members);
            }));
        }
        lobbyChanged = true;
    }

    @Override
    List<String> racers() {
        return racers;
    }

    @Override
    public void ready() {
        own.ready = true;
    }

    @Override
    public boolean isWaiting() {
        return race != null && !started;
    }

    private boolean isEverybodyReady() {
        for (Member member : members) {
            // Whoever came later is not part of the race.
            if (member.kart != null && !member.ready) {
                return false;
            }
        }
        return true;
    }

    private void begin() {
        started = true;
        startTick = tick;
        world = sync.create(Fields.WORLD);
        Fields.WORLD_RACE.set(world.getValues(), number);
        Fields.WORLD_START.set(world.getValues(), startTick);
        for (Kart each : race.karts()) {
            HostedObject object = sync.create(Fields.KART);
            Fields.begin(object.getValues(), number, each.index);
            karts.add(object);
            HostedObject rider = sync.create(Fields.RIDER);
            Fields.begin(rider.getValues(), number, each.index);
            riders.add(rider);
            lastPositions.add(each.position.clone());
        }
        for (Member member : members) {
            if (member.kart != null && member.connection != null) {
                karts.get(member.kart.index).setOwner(member.connection);
                riders.get(member.kart.index).setOwner(member.connection);
            }
        }
        for (int i = 0; i < race.creatures().size(); i++) {
            HostedObject object = sync.create(Fields.CREATURE);
            Fields.begin(object.getValues(), number, i);
            creatures.add(object);
        }
        if (race.heist() != null) {
            heist = sync.create(Fields.HEIST);
            Fields.HEIST_RACE.set(heist.getValues(), number);
            lastMango.set(race.heist().position);
        }
        if (race.meddler() != null) {
            meddler = sync.create(Fields.MEDDLER);
            Fields.MEDDLER_RACE.set(meddler.getValues(), number);
        }
        writeRace();
    }

    /** Takes everybody back to the lobby. */
    public void endRace() {
        if (race == null) {
            return;
        }
        sendNews();
        for (HostedObject object : new ArrayList<>(sync.getObjects())) {
            object.remove();
        }
        karts.clear();
        riders.clear();
        creatures.clear();
        lastPositions.clear();
        projectiles.clear();
        gadgets.clear();
        world = null;
        heist = null;
        meddler = null;
        race = null;
        racing = false;
        kart = null;
        setup = null;
        for (Member member : members) {
            member.kart = null;
            send(member, new Message(Message.Kind.END, out -> out.writeInt(number)));
        }
        lobbyChanged = true;
    }

    @Override
    public KartInput controls() {
        return kart.input;
    }

    @Override
    public void update(float seconds) {
        runArrived();
        if (closed) {
            return;
        }
        dismissSilent(seconds);
        countDown(seconds);
        if (race != null && !started) {
            waited += seconds;
            if (own.ready && (isEverybodyReady() || waited > LONGEST_WAIT)) {
                begin();
            }
        }
        leftover += Math.min(seconds, MOST_CATCH_UP);
        while (leftover >= Race.STEP) {
            leftover -= Race.STEP;
            tick++;
            if (started && race != null) {
                step();
            }
            sync.update(tick);
        }
        sendNews();
        if (lobbyChanged) {
            sendLobby();
        }
    }

    private void step() {
        for (Member member : members) {
            if (member.kart != null && member.connection != null && !member.kart.finished) {
                readInput(member);
            }
        }
        int known = race.events().size();
        race.step();
        List<RaceEvent> events = race.events();
        if (events.size() > known) {
            news.put(tick, new ArrayList<>(events.subList(known, events.size())));
        }
        for (Member member : members) {
            if (member.kart != null && member.kart.finished && member.connection != null) {
                // The computer drives it home.
                karts.get(member.kart.index).setOwner(null);
            }
        }
        writeRace();
        afterStep.run();
    }

    private void readInput(Member member) {
        sync.getInput(member.connection, tick, input);
        KartInput controls = member.kart.input;
        Fields.read(input, controls);
        int items = Fields.ITEMS.get(input);
        int abilities = Fields.ABILITIES.get(input);
        // It is 0 when nothing arrives for a while, which is no press.
        controls.useItem = items != member.items && items != 0;
        controls.useAbility = abilities != member.abilities && abilities != 0;
        member.items = items == 0 ? member.items : items;
        member.abilities = abilities == 0 ? member.abilities : abilities;
    }

    private void writeRace() {
        for (Kart each : race.karts()) {
            HostedObject object = karts.get(each.index);
            HostedObject rider = riders.get(each.index);
            each.save(race, kartState);
            Fields.write(object.getValues(), kartState);
            Fields.writeRider(rider.getValues(), each);
            Vector3f last = lastPositions.get(each.index);
            if (last.distanceSquared(each.position) > JUMP * JUMP) {
                object.teleported();
            }
            last.set(each.position);
        }
        race.save(worldState);
        Fields.write(world.getValues(), worldState, race.parcel());
        if (heist != null) {
            race.heist().save(heistState);
            Fields.write(heist.getValues(), heistState);
            if (lastMango.distanceSquared(heistState.position) > JUMP * JUMP) {
                heist.teleported();
            }
            lastMango.set(heistState.position);
        }
        if (meddler != null) {
            race.meddler().save(meddlerState);
            Fields.write(meddler.getValues(), meddlerState);
        }
        for (int i = 0; i < creatures.size(); i++) {
            race.creatures().get(i).save(creatureState);
            Fields.write(creatures.get(i).getValues(), creatureState);
        }
        for (Projectile projectile : race.projectiles()) {
            HostedObject object = projectiles.computeIfAbsent(projectile, p -> sync.create(Fields.PROJECTILE));
            Fields.write(object.getValues(), number, projectile);
        }
        removeGone(projectiles, race.projectiles());
        for (Gadget gadget : race.gadgets()) {
            HostedObject object = gadgets.computeIfAbsent(gadget, g -> sync.create(Fields.GADGET));
            Fields.write(object.getValues(), number, gadget);
        }
        removeGone(gadgets, race.gadgets());
    }

    private static <T> void removeGone(Map<T, HostedObject> objects, List<T> there) {
        if (objects.size() == there.size()) {
            return;
        }
        for (Iterator<Map.Entry<T, HostedObject>> i = objects.entrySet().iterator(); i.hasNext();) {
            Map.Entry<T, HostedObject> entry = i.next();
            if (!there.contains(entry.getKey())) {
                entry.getValue().remove();
                i.remove();
            }
        }
    }

    private void sendNews() {
        if (news.isEmpty()) {
            return;
        }
        Message message = News.write(number, startTick, news);
        for (Member member : members) {
            if (member.kart != null) {
                send(member, message);
            }
        }
        news.clear();
    }

    @Override
    public float ahead() {
        return isWaiting() ? 0f : leftover;
    }

    @Override
    public float timeAhead() {
        return ahead();
    }

    @Override
    public String failure() {
        return !closed && !server.isRunning() ? "The network has stopped working." : null;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        for (Member member : new ArrayList<>(members)) {
            if (member.connection != null) {
                dismiss(member.connection, "The host has closed the race.");
            }
        }
        if (server.isRunning()) {
            // Takes seconds if a guest does not answer, because the last messages are sent again and again.
            Thread thread = new Thread(server::close, "Close race");
            closing = thread;
            thread.start();
        }
    }
}
