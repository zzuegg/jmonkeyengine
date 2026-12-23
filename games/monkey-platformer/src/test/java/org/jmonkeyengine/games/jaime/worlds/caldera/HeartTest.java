package org.jmonkeyengine.games.jaime.worlds.caldera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HeartTest {

    private final Heart heart = new Heart();

    private void steps(int count) {
        for (int i = 0; i < count; i++) {
            heart.step();
        }
    }

    @Test
    void countsLikeAMusician() {
        steps(1);
        assertTrue(heart.isBeat());
        assertEquals(1, heart.getCount(), 1e-6f);
        steps(Heart.CALM * 3 + Heart.CALM / 2);
        assertEquals(4.5f, heart.getCount(), 1e-6f);
        steps(Heart.CALM / 2);
        assertEquals(1, heart.getCount(), 1e-6f);
        assertEquals(4, heart.getBeat());
    }

    @Test
    void changesTheTempoOnlyBetweenBeats() {
        steps(10);
        heart.toggle();
        steps(Heart.CALM - 10);
        assertFalse(heart.isRacing());
        assertEquals(1, heart.getPhase(), 1e-6f);
        steps(1);
        assertTrue(heart.isRacing());
        assertTrue(heart.isBeat());
        assertEquals(1, heart.getBeat());
        steps(Heart.RACING);
        assertEquals(2, heart.getBeat());
    }

    @Test
    void patternsRepeatAndScale() {
        Pattern p = new Pattern("0201");
        assertEquals(1, p.at(1));
        assertEquals(.5f, p.at(7));
        assertEquals(.5f, p.at(-1));
        assertTrue(p.changesAfter(0));
        assertFalse(new Pattern("0011").changesAfter(2));
    }
}
