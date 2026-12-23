package monkeykart.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import monkeykart.view.Driver;
import org.junit.jupiter.api.Test;

class CupTest {

    private static final List<String> TRACKS = List.of("One", "Two", "Three", "Four");

    private static Cup cup() {
        return new Cup("Test Cup", TRACKS, List.of(Driver.KIKI), 0.6f, 3L);
    }

    /** @return the drivers of a cup with the player at a place, 1 being the first */
    private static List<Driver> playerAt(Cup cup, int place) {
        List<Driver> order = cup.standings();
        order.remove(cup.players().get(0));
        order.add(place - 1, cup.players().get(0));
        return order;
    }

    @Test
    void everyRaceHasTheNextTrackAndTheSameRivals() {
        Cup cup = cup();
        HashSet<Driver> field = new HashSet<>(cup.standings());
        assertEquals(RaceSetup.FIELD, field.size());
        for (String track : TRACKS) {
            assertFalse(cup.isOver());
            RaceSetup race = cup.nextRace(1L);
            assertEquals(track, race.track);
            assertEquals(RaceSetup.Mode.CUP, race.mode);
            assertEquals(Driver.KIKI, race.drivers.get(0));
            assertEquals(1, race.players);
            assertEquals(field, new HashSet<>(race.drivers));
            cup.finishRace(playerAt(cup, 3));
        }
        assertTrue(cup.isOver());
        assertThrows(IllegalStateException.class, () -> cup.nextRace(1L));
        assertThrows(IllegalStateException.class, () -> cup.finishRace(cup.standings()));
    }

    @Test
    void placesGivePoints() {
        Cup cup = cup();
        List<Driver> order = playerAt(cup, 1);
        cup.finishRace(order);
        assertEquals(order, cup.standings());
        assertEquals(10, cup.points(Driver.KIKI));
        assertEquals(1, cup.points(order.get(7)));
        cup.finishRace(playerAt(cup, 8));
        assertEquals(11, cup.points(Driver.KIKI));
        assertEquals(1, cup.lastPoints(Driver.KIKI));
        assertEquals(0, Cup.pointsFor(9));
    }

    @Test
    void rivalsStayAsGoodAsTheyAre() {
        Cup cup = cup();
        RaceSetup first = cup.nextRace(1L);
        List<Driver> order = cup.standings();
        Collections.reverse(order);
        cup.finishRace(order);
        RaceSetup second = cup.nextRace(2L);
        HashSet<Float> skills = new HashSet<>();
        for (Driver rival : first.drivers.subList(1, RaceSetup.FIELD)) {
            assertEquals(first.skill(rival), second.skill(rival));
            skills.add(first.skill(rival));
        }
        assertEquals(RaceSetup.FIELD - 1, skills.size());
    }

    @Test
    void theLastRaceDecidesBetweenEqualPoints() {
        Cup cup = cup();
        List<Driver> order = new ArrayList<>(cup.standings());
        cup.finishRace(order);
        Collections.swap(order, 0, 1);
        cup.finishRace(order);
        assertEquals(cup.points(order.get(0)), cup.points(order.get(1)));
        assertEquals(order.get(0), cup.standings().get(0));
    }

    @Test
    void refusesOtherDrivers() {
        Cup cup = cup();
        List<Driver> order = cup.standings();
        order.set(0, order.get(1));
        assertThrows(IllegalArgumentException.class, () -> cup.finishRace(order));
    }
}
