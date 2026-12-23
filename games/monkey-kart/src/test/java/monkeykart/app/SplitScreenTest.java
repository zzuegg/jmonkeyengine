package monkeykart.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.AbstractJoystick;
import com.jme3.input.DefaultJoystickButton;
import com.jme3.input.InputManager;
import com.jme3.input.JoystickAxis;
import com.jme3.input.JoystickButton;
import com.jme3.input.dummy.DummyKeyInput;
import com.jme3.input.dummy.DummyMouseInput;
import com.jme3.math.Vector4f;
import java.util.List;
import monkeykart.view.Driver;
import org.junit.jupiter.api.Test;

class SplitScreenTest {

    private static final class Pad extends AbstractJoystick {
        private Pad(InputManager input, int id) {
            super(input, null, id, "Pad " + id);
            addButton(new DefaultJoystickButton(input, this, 0, "A", JoystickButton.BUTTON_XBOX_A));
        }

        @Override
        public JoystickAxis getXAxis() {
            return null;
        }

        @Override
        public JoystickAxis getYAxis() {
            return null;
        }

        @Override
        public JoystickAxis getPovXAxis() {
            return null;
        }

        @Override
        public JoystickAxis getPovYAxis() {
            return null;
        }

        @Override
        public int getXAxisIndex() {
            return -1;
        }

        @Override
        public int getYAxisIndex() {
            return -1;
        }
    }

    private final InputManager input = new InputManager(new DummyMouseInput(), new DummyKeyInput(), null, null);

    @Test
    void thePartsFillTheWindow() {
        for (int players = 1; players <= SplitScreen.MOST; players++) {
            float area = 0f;
            for (int i = 0; i < players; i++) {
                Vector4f part = SplitScreen.part(i, players);
                area += part.z * part.w;
                for (int k = 0; k < i; k++) {
                    Vector4f other = SplitScreen.part(k, players);
                    assertTrue(part.x >= other.x + other.z || other.x >= part.x + part.z || part.y >= other.y + other.w
                            || other.y >= part.y + part.w, "Players " + i + " and " + k + " of " + players);
                }
            }
            assertEquals(1f, area, 1e-6f);
        }
    }

    @Test
    void nobodyGetsTheSameDriver() {
        Party party = new Party(input, KartAction.bindings());
        for (int i = 0; i < 4; i++) {
            party.onConnected(new Pad(input, i));
        }
        assertEquals(6, party.all().size());
        party.all().forEach(member -> party.join(member, Driver.JAIME));
        assertEquals(4, party.members().size(), "Four at most");
        assertEquals(4, party.drivers().stream().distinct().count());
        Party.Member first = party.members().get(0);
        for (int i = 0; i < 20; i++) {
            party.change(first, i < 12 ? 1 : -1);
            assertEquals(4, party.drivers().stream().distinct().count());
        }
        party.leave(first);
        assertEquals(3, party.members().size());
        assertNull(first.driver);
        party.dispose();
    }

    @Test
    void anotherGamepadTakesThePlaceOfOneThatIsGone() {
        Party party = new Party(input, KartAction.bindings());
        Pad pad = new Pad(input, 3);
        party.onConnected(pad);
        party.onConnected(new Pad(input, 4));
        Party.Member member = party.all().get(2);
        party.join(member, Driver.JAIME);
        assertTrue(party.missing().isEmpty());
        party.onDisconnected(pad);
        assertEquals(List.of(member), party.missing());
        party.onConnected(new Pad(input, 7));
        assertTrue(party.missing().isEmpty());
        assertEquals(4, party.all().size());
        party.onDisconnected(new Pad(input, 7));
        assertTrue(party.dropMissing());
        assertTrue(party.members().isEmpty());
        assertEquals(3, party.all().size());
        assertTrue(party.needsKeyOf(KartAction.ITEM));
        assertFalse(party.needsKeyOf(KartAction.PAUSE));
        // Whoever does not play is not missed.
        party.onDisconnected(new Pad(input, 4));
        assertEquals(2, party.all().size());
        assertTrue(party.missing().isEmpty());
        party.dispose();
    }

    @Test
    void aCupCountsForAllPlayers() {
        List<Driver> players = List.of(Driver.values()[2], Driver.values()[5]);
        Cup cup = new Cup("Cup", List.of("LagoonLoop", "DrumTemple"), players, 0.5f, 7L);
        for (int i = 0; i < 2; i++) {
            RaceSetup setup = cup.nextRace(i);
            assertEquals(2, setup.players);
            assertEquals(2, setup.views);
            assertEquals(players, setup.drivers.subList(0, 2));
            assertEquals(RaceSetup.FIELD, setup.drivers.stream().distinct().count());
            cup.finishRace(setup.drivers);
        }
        assertEquals(1, cup.placeOf(players.get(0)));
        assertEquals(2, cup.placeOf(players.get(1)));
    }
}
