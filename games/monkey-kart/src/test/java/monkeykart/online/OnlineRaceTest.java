package monkeykart.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import com.jme3.network.Client;
import com.jme3.network.transport.NetworkConditions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;
import monkeykart.app.RaceSetup;
import monkeykart.race.Heist;
import monkeykart.race.Kart;
import monkeykart.race.Meddler;
import monkeykart.race.Race;
import monkeykart.race.RaceEvent;
import monkeykart.track.Track;
import monkeykart.view.Driver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Whole races over a real network, with trouble on the way and on the computers. */
class OnlineRaceTest {

    /** Compares what a guest shows with what really happened at the host at that moment. */
    private static final class Watcher {
        final OnlineTable.Seat seat;
        final List<Vector3f[]> truth;
        final List<Float> own = new ArrayList<>();
        final List<Float> others = new ArrayList<>();
        /** How far others jump between two pictures, besides moving on with their speed. */
        final List<Float> jumps = new ArrayList<>();
        int corrections;
        private final Vector3f[] last = new Vector3f[8];
        private double lastTime;
        private final List<Runnable> open = new ArrayList<>();

        Watcher(OnlineTable.Seat seat, List<Vector3f[]> truth) {
            this.seat = seat;
            this.truth = truth;
            seat.afterFrame = this::look;
        }

        private void look() {
            RaceGuest guest = (RaceGuest) seat.game;
            Race race = guest.race();
            if (race == null || guest.isWaiting() || guest.prediction() == null || race.tick() < 600) {
                return;
            }
            double ownTime = race.tick() + guest.timeAhead() / Race.STEP;
            double otherTime = guest.viewStep();
            corrections = guest.prediction().getCorrections();
            double time0 = lastTime;
            lastTime = OnlineTable.now();
            for (Kart kart : race.karts()) {
                boolean isOwn = kart == guest.kart();
                if (!isOwn && kart.turnRate != 0f) {
                    // It is where the ground has carried it meanwhile.
                    last[kart.index] = null;
                    continue;
                }
                double time = isOwn ? ownTime : otherTime;
                Vector3f shown = kart.position.clone();
                if (last[kart.index] != null && !isOwn && lastTime - time0 < 0.05 && kart.rescueTime <= 0f) {
                    Vector3f moved = shown.subtract(last[kart.index]);
                    moved.scaleAdd((float) (time0 - lastTime), kart.worldVelocity(new Vector3f()), moved);
                    jumps.add(moved.length());
                }
                last[kart.index] = shown;
                open.add(() -> (isOwn ? own : others).add(shown.distance(at(time, kart.index))));
            }
        }

        private Vector3f at(double time, int kart) {
            int step = Math.max(1, Math.min(truth.size() - 2, (int) time));
            float part = (float) (time - step);
            return truth.get(step)[kart].clone().interpolateLocal(truth.get(step + 1)[kart], part);
        }

        String report(String name) {
            open.forEach(Runnable::run);
            open.clear();
            return String.format("%-24s own kart off by %.2f m (95%%), %.2f m (99%%); others %.2f, %.2f, uneven by %.2f, %.2f; %d corrections",
                    name, share(own, 0.95), share(own, 0.99), share(others, 0.95), share(others, 0.99),
                    share(jumps, 0.95), share(jumps, 0.99), corrections);
        }

        static float share(List<Float> values, double share) {
            float[] sorted = new float[values.size()];
            for (int i = 0; i < sorted.length; i++) {
                sorted[i] = values.get(i);
            }
            Arrays.sort(sorted);
            return sorted[(int) (share * (sorted.length - 1))];
        }
    }

    /** @return the places of all karts in each step, which fills up while the host plays */
    private static List<Vector3f[]> record(OnlineTable table) {
        List<Vector3f[]> truth = new ArrayList<>();
        table.host.afterStep = () -> {
            Race race = table.host.race();
            while (truth.size() < race.tick()) {
                truth.add(null);
            }
            Vector3f[] places = new Vector3f[race.karts().size()];
            for (Kart kart : race.karts()) {
                places[kart.index] = kart.position.clone();
            }
            truth.add(places);
        };
        return truth;
    }

    /** 60 pictures a second, but now and then one takes far longer. */
    private static DoubleSupplier stutter(long seed, double longest) {
        Random random = new Random(seed);
        return () -> random.nextInt(40) == 0 ? longest * random.nextDouble() : 1.0 / 60;
    }

    private static final NetworkConditions[] NETWORKS = {NetworkConditions.PERFECT, NetworkConditions.BROADBAND,
        NetworkConditions.WIFI, NetworkConditions.MOBILE, NetworkConditions.TERRIBLE, NetworkConditions.WIFI,
        NetworkConditions.BROADBAND};
    private static final String[] NAMES = {"Perfect", "Broadband", "Wifi", "Mobile", "Terrible", "Wifi 2",
        "Broadband 2"};

    /** Lets guests with all kinds of networks join, and starts a race of one lap. */
    private static void begin(OnlineTable table, int guests) throws Exception {
        for (int i = 0; i < guests; i++) {
            table.join(NAMES[i], Driver.values()[i + 1], NETWORKS[i]);
        }
        assertTrue(table.play(15, () -> table.seats.stream().allMatch(s -> s.game.players().size() == guests + 1)));
        ((Track) table.assets.loadAsset("Tracks/" + table.host.track() + ".track")).definition().laps = 1;
        table.host.startRace(3);
        assertTrue(table.play(15, () -> table.seats.stream().noneMatch(s -> s.game.race() == null
                || s.game.isWaiting())));
    }

    /** Eight players on eight computers, who all drop pictures, on every track. */
    @Test
    void everybodySeesTheSameRace() throws Exception {
        race("LagoonLoop");
    }

    /** Takes about a minute for each track, so it only runs when asked for. */
    @ParameterizedTest
    @EnabledIfSystemProperty(named = "online.tracks", matches = "all")
    @ValueSource(strings = {"DrumTemple", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera", "CloudMonastery", "BigTop"})
    void everybodySeesTheSameRaceOnOtherTracks(String track) throws Exception {
        race(track);
    }

    private static void race(String track) throws Exception {
        try (OnlineTable table = new OnlineTable(track)) {
            List<Vector3f[]> truth = record(table);
            begin(table, NETWORKS.length);
            List<Watcher> watchers = new ArrayList<>();
            for (OnlineTable.Seat seat : table.seats) {
                seat.frames = stutter(table.seats.indexOf(seat), seat.game == table.host ? 0.15 : 0.3);
                if (seat.game != table.host) {
                    watchers.add(new Watcher(seat, truth));
                }
            }
            Race race = table.host.race();
            table.play(150, () -> race.karts().stream().allMatch(k -> k.finished));
            table.play(1);
            assertTrue(race.karts().stream().allMatch(k -> k.finished));
            for (int i = 0; i < watchers.size(); i++) {
                assertNull(table.seats.get(i + 1).game.failure());
                System.out.println(watchers.get(i).report(track + " " + NAMES[i]));
                Race shown = table.seats.get(i + 1).game.race();
                for (Kart kart : race.karts()) {
                    assertEquals(kart.finishPlace, shown.karts().get(kart.index).finishPlace);
                    assertEquals(kart.index, shown.standings().get(kart.rank - 1).index);
                    assertEquals(kart.finishTime, shown.karts().get(kart.index).finishTime, 0.01f);
                }
                assertDrivesWell(watchers.get(i), i, race.snow() != null);
                assertTrue(Watcher.share(watchers.get(i).others, 0.95) < 1f);
            }
        }
    }

    /**
     * Checks that a guest has its own kart where the host has it. Only the host knows when somebody is hit, spins out or
     * is robbed. On slow networks a guest hears of it late, is off by metres for a moment, and this can be the case in
     * more than 5 of 100 pictures. So those networks are measured without the worst 10.
     */
    private static void assertDrivesWell(Watcher watcher, int network, boolean onSnow) {
        boolean isSlow = NETWORKS[network] == NetworkConditions.MOBILE || NETWORKS[network] == NetworkConditions.TERRIBLE;
        // Guests see others late, so on snow they do not know yet how much those have just pressed down.
        float limit = onSnow || NETWORKS[network] == NetworkConditions.TERRIBLE ? 1f : 0.6f;
        float off = Watcher.share(watcher.own, isSlow ? 0.9 : 0.95);
        assertTrue(off < limit, NAMES[network] + ": off by " + off + " m");
    }

    /** @return how often something happened to whom, without what each computer tells by itself */
    private static Map<String, Integer> count(Race race, Predicate<RaceEvent.Type> wanted) {
        Map<String, Integer> counts = new TreeMap<>();
        for (RaceEvent event : race.events()) {
            if (wanted.test(event.type)) {
                counts.merge(event.type + " " + (event.kart == null ? "" : event.kart.index) + " " + event.value, 1, Integer::sum);
            }
        }
        return counts;
    }

    /** What the host knows about the golden mango in a step. */
    private static final class Mango {
        final Vector3f position;
        final int carrier;

        Mango(Heist heist) {
            position = heist.position.clone();
            carrier = heist.carrier() == null ? -1 : heist.carrier().index;
        }
    }

    /** Looks at the golden mango on the screen of a guest, whenever it has nothing to do with the own kart. */
    private static final class MangoWatcher {
        final List<Float> distances = new ArrayList<>();
        int looks;
        int wrong;

        void look(RaceGuest guest, List<Mango> truth) {
            Race race = guest.race();
            if (race == null || guest.isWaiting() || race.heist().winner() >= 0) {
                return;
            }
            int step = (int) guest.viewStep();
            Heist heist = race.heist();
            if (step < 600 || step >= truth.size() || truth.get(step).carrier == guest.kart().index
                    || heist.carrier() == guest.kart()) {
                return;
            }
            looks++;
            Mango real = truth.get(step);
            int shown = heist.carrier() == null ? -1 : heist.carrier().index;
            wrong += shown == real.carrier ? 0 : 1;
            distances.add(heist.position.distance(real.position));
        }
    }

    /** Guests with all kinds of networks fight for the mango, and see who has it. */
    @Test
    void everybodySeesTheSameHeist() throws Exception {
        try (OnlineTable table = new OnlineTable("LagoonLoop")) {
            table.host.chooseMode(RaceSetup.Mode.HEIST, false);
            List<Vector3f[]> truth = record(table);
            Runnable recorder = table.host.afterStep;
            List<Mango> mangoes = new ArrayList<>();
            table.host.afterStep = () -> {
                recorder.run();
                while (mangoes.size() <= table.host.race().tick()) {
                    mangoes.add(new Mango(table.host.race().heist()));
                }
            };
            begin(table, 5);
            List<Watcher> watchers = new ArrayList<>();
            List<MangoWatcher> looks = new ArrayList<>();
            for (OnlineTable.Seat seat : table.seats) {
                seat.frames = stutter(table.seats.indexOf(seat), seat.game == table.host ? 0.15 : 0.3);
                if (seat.game != table.host) {
                    MangoWatcher look = new MangoWatcher();
                    watchers.add(new Watcher(seat, truth));
                    looks.add(look);
                    Runnable first = seat.afterFrame;
                    seat.afterFrame = () -> {
                        first.run();
                        look.look((RaceGuest) seat.game, mangoes);
                    };
                }
            }
            Race race = table.host.race();
            assertTrue(table.play(Heist.LAST_LIMIT + 10f, () -> race.heist().winner() >= 0));
            table.play(2);
            Map<String, Integer> events = count(race, type -> type.name().startsWith("HEIST") || type == RaceEvent.Type.FINISH);
            System.out.println("Heist of " + race.clock() + " s: " + events);
            for (int i = 0; i < looks.size(); i++) {
                OnlineGame guest = table.seats.get(i + 1).game;
                assertNull(guest.failure());
                Race shown = guest.race();
                MangoWatcher look = looks.get(i);
                System.out.println(watchers.get(i).report("Heist " + NAMES[i]) + String.format(
                        "; mango off by %.2f m (95%%), %.2f m (99%%), wrong carrier %d of %d", Watcher.share(look.distances, 0.95),
                        Watcher.share(look.distances, 0.99), look.wrong, look.looks));
                assertEquals(race.heist().winner(), shown.heist().winner());
                for (Kart kart : race.karts()) {
                    assertEquals(race.heist().deliveries(kart), shown.heist().deliveries(shown.karts().get(kart.index)));
                    assertEquals(Heist.teamOf(kart), Heist.teamOf(shown.karts().get(kart.index)));
                    assertEquals(kart.finishPlace, shown.karts().get(kart.index).finishPlace);
                }
                assertEquals(race.heist().points(0), shown.heist().points(0));
                assertEquals(race.heist().points(1), shown.heist().points(1));
                assertEquals(events, count(shown, type -> type.name().startsWith("HEIST") || type == RaceEvent.Type.FINISH));
                RaceEvent last = shown.events().stream().filter(e -> e.type.name().startsWith("HEIST") || e.type == RaceEvent.Type.FINISH)
                        .reduce((a, b) -> b).orElseThrow();
                assertEquals(RaceEvent.Type.FINISH, last.type, "The end hides the point before it");
                assertDrivesWell(watchers.get(i), i, false);
                assertTrue(look.looks > 500 && look.wrong < 0.03f * look.looks, look.wrong + " of " + look.looks);
                assertTrue(Watcher.share(look.distances, 0.95) < 1.5f);
            }
        }
    }

    /** Whoever is last plays the card that is lit on the own screen, however long the way to the host is. */
    @Test
    void aGuestPlaysTheCardThatIsLit() throws Exception {
        try (OnlineTable table = new OnlineTable("LagoonLoop")) {
            table.host.chooseMode(RaceSetup.Mode.MEDDLER, false);
            List<Vector3f[]> truth = record(table);
            begin(table, 5);
            OnlineTable.Seat last = table.seats.get(4);
            last.isIdle = true;
            List<Meddler.Card> wanted = new ArrayList<>();
            last.afterFrame = () -> {
                Meddler meddler = last.game.race().meddler();
                // The light has just moved on to this one.
                if (meddler.chooser() == last.game.kart() && meddler.pointer() == 2 - wanted.size()) {
                    wanted.add(meddler.hand().get(meddler.pointer()));
                    last.game.controls().useItem = true;
                }
            };
            List<Watcher> watchers = new ArrayList<>();
            for (OnlineTable.Seat seat : table.seats.subList(1, 4)) {
                seat.frames = stutter(table.seats.indexOf(seat), 0.3);
                watchers.add(new Watcher(seat, truth));
            }
            table.seats.get(0).frames = stutter(0L, 0.15);
            Race race = table.host.race();
            assertTrue(table.play(120, () -> table.host.kart().finished));
            table.play(1);
            List<Meddler.Card> played = new ArrayList<>();
            race.events().stream().filter(event -> event.type == RaceEvent.Type.CARD_PLAYED)
                    .filter(event -> event.kart.index == last.game.kart().index)
                    .forEach(event -> played.add(Meddler.Card.values()[(int) event.value]));
            System.out.println("Cards " + count(race, type -> type == RaceEvent.Type.CARD_PLAYED) + ", wanted " + wanted);
            // Halfway around it is the turn of the last player, and at the beginning of whoever starts badly.
            assertFalse(wanted.isEmpty());
            assertEquals(wanted, played);
            Map<String, Integer> events = count(race, type -> type.name().startsWith("CARD"));
            for (OnlineTable.Seat seat : table.seats) {
                assertNull(seat.game.failure());
                assertEquals(race.meddler().active(), seat.game.race().meddler().active());
                assertNull(seat.game.race().meddler().chooser());
                assertEquals(events, count(seat.game.race(), type -> type.name().startsWith("CARD")));
            }
            for (int i = 0; i < watchers.size(); i++) {
                System.out.println(watchers.get(i).report("Meddler " + NAMES[i]));
                assertDrivesWell(watchers.get(i), i, false);
            }
        }
    }

    @Test
    void theComputerDrivesForWhoeverLeaves() throws Exception {
        try (OnlineTable table = new OnlineTable("LagoonLoop")) {
            begin(table, 2);
            Race race = table.host.race();
            OnlineTable.Seat leaver = table.seats.get(1);
            Kart kart = race.karts().get(leaver.game.kart().index);
            table.play(6);
            table.seats.remove(leaver);
            leaver.game.close();
            assertTrue(table.play(5, () -> table.host.players().size() == 2));
            float before = kart.progress;
            table.play(3);
            assertTrue(kart.progress > before + 25f, "from " + before + " to " + kart.progress);
            assertEquals("Broadband", table.host.nameOf(race.karts().get(table.seats.get(1).game.kart().index)));

            table.host.close();
            table.seats.remove(0);
            OnlineGame rest = table.seats.get(0).game;
            assertTrue(table.play(5, () -> rest.failure() != null));
            assertEquals("The host has closed the race.", rest.failure());
        }
    }

    @Test
    void whoeverLeavesWhileTheRaceLoadsIsReplaced() throws Exception {
        try (OnlineTable table = new OnlineTable("LagoonLoop")) {
            OnlineTable.Seat leaver = table.join("Leaver", Driver.PIP, NetworkConditions.PERFECT);
            assertTrue(table.play(5, () -> table.host.players().size() == 2));
            table.host.startRace(3);
            table.seats.remove(leaver);
            leaver.game.close();
            assertTrue(table.play(5, () -> !table.host.isWaiting()));
            table.play(6);
            assertTrue(table.host.race().karts().get(6).speed() > 5f);
        }
    }

    /** The network may tell of a greeting before it tells of the connection. */
    @Test
    void aFastGreetingIsNotForgotten() throws Exception {
        try (OnlineTable table = new OnlineTable("LagoonLoop")) {
            OnlineTable.Seat guest = table.join("Fast", Driver.PIP, NetworkConditions.PERFECT);
            assertTrue(table.play(5, () -> table.host.players().size() == 2));
            table.host.connectionArrived(table.host.lastConnection());
            table.play(11);
            assertNull(guest.game.failure());
            assertEquals(2, table.host.players().size());
        }
    }

    /** Whatever a guest sends, the host goes on. */
    @Test
    void aBrokenGuestDoesNotStopTheHost() throws Exception {
        try (OnlineTable table = new OnlineTable("LagoonLoop")) {
            table.join("Good", Driver.PIP, NetworkConditions.PERFECT);
            assertTrue(table.play(5, () -> table.host.players().size() == 2));
            Message wrong = new Message(Message.Kind.HELLO, out -> out.writeUTF("No driver"));
            Message greeting = new Message(Message.Kind.HELLO, out -> {
                out.writeUTF("Bad");
                out.writeUTF("KIKI");
            });
            Client twice = table.connect();
            twice.send(wrong);
            twice.send(greeting);
            twice.send(wrong);
            Client talker = table.connect();
            for (int i = 0; i < 200; i++) {
                talker.send(greeting);
            }
            Client large = table.connect();
            large.send(new Message(Message.Kind.HELLO, out -> out.write(new byte[20_000])));
            Client silent = table.connect();
            table.host.startRace(3);
            assertTrue(table.play(20, () -> !twice.isConnected() && !talker.isConnected() && !large.isConnected()
                    && !silent.isConnected()));
            assertEquals(2, table.host.players().size());
            assertNull(table.seats.get(1).game.failure());
            assertTrue(table.seats.get(1).game.race().isRunning());
        }
    }

    @Test
    void aGroupRacesAgainAndAgain() throws Exception {
        try (OnlineTable table = new OnlineTable("LagoonLoop")) {
            begin(table, 2);
            table.play(2);
            OnlineTable.Seat late = table.join("Late\n", Driver.JAIME, NetworkConditions.PERFECT);
            assertTrue(table.play(5, () -> late.game.players().size() == 4));
            assertTrue(late.game.isRaceOfOthers());
            assertEquals("Late", late.game.players().get(3).name());
            assertNotEquals(Driver.JAIME, late.game.players().get(3).driver());

            table.host.endRace();
            table.host.choose("DrumTemple", 0.9f);
            assertTrue(table.play(5, () -> table.seats.stream().allMatch(s -> s.game.race() == null
                    && !s.game.isRaceOfOthers() && s.game.track().equals("DrumTemple"))));
            late.game.setPlayer("Late", Driver.BANDIT);
            assertTrue(table.play(5, () -> table.host.players().get(3).driver() == Driver.BANDIT));
            table.host.startRace(4);
            assertTrue(table.play(15, () -> table.seats.stream().noneMatch(s -> s.game.race() == null
                    || s.game.isWaiting())));
            table.play(8);
            for (OnlineTable.Seat seat : table.seats) {
                assertNull(seat.game.failure());
                assertTrue(seat.game.race().isRunning());
                assertTrue(seat.game.kart().speed() > 5f);
            }
        }
    }

    @Test
    void aFullRaceTurnsOthersAway() throws Exception {
        try (OnlineTable table = new OnlineTable("LagoonLoop")) {
            for (int i = 0; i < 7; i++) {
                table.join("Guest " + i, Driver.PIP, NetworkConditions.PERFECT);
            }
            assertTrue(table.play(10, () -> table.host.players().size() == 8));
            assertEquals(8, table.host.players().stream().map(p -> p.driver()).distinct().count());
            OnlineTable.Seat ninth = table.join("Ninth", Driver.PIP, NetworkConditions.PERFECT);
            assertTrue(table.play(5, () -> ninth.game.failure() != null));
            assertEquals("This race is full.", ninth.game.failure());
        }
    }
}
