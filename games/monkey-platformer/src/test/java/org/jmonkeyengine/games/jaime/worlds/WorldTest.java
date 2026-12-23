package org.jmonkeyengine.games.jaime.worlds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WorldTest {

    @Test
    void theFullGameAsksForWhatWasPlanned() {
        List<World> all = Arrays.asList(World.values());
        assertEquals(0, World.MANGO_COVE.getLanterns(all));
        assertEquals(4, World.CANOPY_CITY.getLanterns(all));
        assertEquals(45, World.CLOUD_MONASTERY.getLanterns(all));
    }

    /** Whatever worlds are missing, those that are open hold enough lanterns for the next one. */
    @Test
    void nobodyGetsStuckWhenWorldsAreMissing() {
        Map<World, Integer> holds = Map.of(World.LANTERN_HARBOR, 10, World.BIG_PINCH, 1, World.MOON_STAGE, 1, World.TOY_BOX, 0);
        for (int mask = 0; mask < 1 << World.values().length; mask++) {
            EnumSet<World> there = EnumSet.of(World.MANGO_COVE);
            for (World w : World.values()) {
                if ((mask >> w.ordinal() & 1) == 1) {
                    there.add(w);
                }
            }
            int found = 0;
            for (World w : there) {
                assertTrue(w.getLanterns(there) <= found, w + " of " + there);
                found += holds.getOrDefault(w, 9);
            }
        }
    }
}
