package monkeykart.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.network.transport.NetworkConditions;
import java.util.ArrayList;
import java.util.List;
import monkeykart.app.RaceSetup;
import monkeykart.view.Driver;
import org.junit.jupiter.api.Test;

/** A lobby in which nobody has to press anything. Its clock is moved on by hand. */
class QuickRaceTest {

    private static final List<String> TRACKS = List.of("LagoonLoop", "DrumTemple");

    /** Lets the lobby believe that so much time has passed. */
    private static void pass(OnlineTable table, QuickRace quick, float seconds) {
        for (float t = 0f; t < seconds && table.host.race() == null; t += 0.1f) {
            table.host.countDown(0.1f);
            quick.update(0.1f);
        }
    }

    @Test
    void whoeverStaysAloneGivesUpAfterAMinute() throws Exception {
        try (OnlineTable table = new OnlineTable("LagoonLoop")) {
            QuickRace quick = new QuickRace(table.host, 3f, TRACKS, 1L);
            pass(table, quick, 56.5f);
            assertFalse(quick.isGivenUp());
            pass(table, quick, 1f);
            assertTrue(quick.isGivenUp());
            assertNull(table.host.race());
        }
    }

    @Test
    void playersRaceAgainAndAgainByThemselves() throws Exception {
        try (OnlineTable table = new OnlineTable("LagoonLoop")) {
            QuickRace quick = new QuickRace(table.host, 0f, TRACKS, 1L);
            pass(table, quick, 58f);
            OnlineTable.Seat guest = table.join("Guest", Driver.PIP, NetworkConditions.BROADBAND);
            assertTrue(table.play(5, () -> table.host.players().size() == 2 && guest.game.players().size() == 2));
            quick.update(0f);
            assertTrue(table.host.untilStart() > 14f, "too little time to see who is there");
            assertTrue(table.play(5, () -> guest.game.untilStart() > 10f));
            pass(table, quick, 11f);
            OnlineTable.Seat late = table.join("Late", Driver.BANDIT, NetworkConditions.PERFECT);
            assertTrue(table.play(5, () -> table.host.players().size() == 3));
            quick.update(0f);
            assertTrue(table.host.untilStart() >= 5f);
            pass(table, quick, 7f);

            String first = table.host.track();
            assertTrue(table.play(15, () -> table.seats.stream().noneMatch(s -> s.game.race() == null
                    || s.game.isWaiting())));
            // One of them drives on for ever, but the others do not have to wait.
            table.host.kart().finished = true;
            late.game.close();
            quick.update(44f);
            assertEquals(first, table.host.track());
            assertFalse(table.host.race() == null);
            quick.update(2f);
            assertNull(table.host.race());
            assertNotEquals(first, table.host.track());
            assertTrue(table.play(5, () -> guest.game.race() == null && guest.game.track().equals(table.host.track())
                    && guest.game.untilStart() > 10f && table.host.players().size() == 2));

            guest.game.close();
            assertTrue(table.play(5, () -> table.host.players().size() == 1));
            pass(table, quick, 45f);
            assertFalse(quick.isGivenUp());
            pass(table, quick, 20f);
            assertTrue(quick.isGivenUp());
        }
    }

    /** Nobody has to look for others who want the same: they take turns. */
    @Test
    void everybodysWishHasItsTurn() throws Exception {
        try (OnlineTable table = new OnlineTable("LagoonLoop")) {
            table.host.setWish(RaceSetup.Mode.MEDDLER);
            QuickRace quick = new QuickRace(table.host, 0f, TRACKS, 1L);
            assertEquals(RaceSetup.Mode.MEDDLER, table.host.mode());
            OnlineTable.Seat guest = table.join("Guest", Driver.PIP, NetworkConditions.WIFI);
            guest.game.setWish(RaceSetup.Mode.HEIST);
            List<RaceSetup.Mode> raced = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                assertTrue(table.play(5, () -> table.host.players().size() == 2
                        && guest.game.players().size() == 2
                        && table.host.players().get(1).wish() == guest.game.players().get(1).wish()
                        && guest.game.race() == null));
                pass(table, quick, 20f);
                assertTrue(table.play(15, () -> table.seats.stream().noneMatch(s -> s.game.race() == null
                        || s.game.isWaiting())));
                for (OnlineTable.Seat seat : table.seats) {
                    assertEquals(table.host.mode(), seat.game.setup().mode);
                    assertEquals(table.host.mode() == RaceSetup.Mode.HEIST, seat.game.race().heist() != null);
                    assertEquals(table.host.mode() == RaceSetup.Mode.MEDDLER, seat.game.race().meddler() != null);
                }
                raced.add(table.host.mode());
                if (i == 2) {
                    guest.game.setWish(RaceSetup.Mode.RACE);
                    assertTrue(table.play(5, () -> table.host.players().get(1).wish() == RaceSetup.Mode.RACE));
                }
                table.host.kart().finished = true;
                quick.update(46f);
            }
            assertEquals(List.of(RaceSetup.Mode.MEDDLER, RaceSetup.Mode.HEIST, RaceSetup.Mode.MEDDLER, RaceSetup.Mode.RACE), raced);
        }
    }

    @Test
    void aFullLobbyDoesNotWait() throws Exception {
        try (OnlineTable table = new OnlineTable("LagoonLoop")) {
            QuickRace quick = new QuickRace(table.host, 0f, TRACKS, 1L);
            for (int i = 0; i < 7; i++) {
                table.join("Guest " + i, Driver.PIP, NetworkConditions.PERFECT);
            }
            assertTrue(table.play(10, () -> table.host.players().size() == 8));
            quick.update(0f);
            assertTrue(table.host.untilStart() <= 4f);
        }
    }
}
