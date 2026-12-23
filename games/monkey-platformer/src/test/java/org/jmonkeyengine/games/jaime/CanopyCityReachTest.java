package org.jmonkeyengine.games.jaime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jmonkeyengine.games.jaime.world.Level;
import org.junit.jupiter.api.Test;

/** Searches Canopy City at big size and without any mask, to find what is out of reach and what is too easy. */
class CanopyCityReachTest {

    /** What nobody gets at big size alone. The other lanterns only appear when their puzzle is solved. */
    private static final Set<String> ONLY_SMALL = Set.of("shelf", "ants", "armour", "lid", "chimney");

    @Test
    void bigJaimeGetsAlmostEverywhere() {
        Level level = TestIsland.level("CanopyCity");
        Explorer explorer = new Explorer(level);
        List<Explorer.Goal> lanterns = explorer.getGoals().stream().filter(g -> g.lantern).toList();
        assertEquals(9, lanterns.size());
        explorer.run(20_000_000);
        Set<String> tooEasy = lanterns.stream().filter(g -> g.reached).map(g -> g.marker.text("id", "")).filter(ONLY_SMALL::contains).collect(Collectors.toSet());
        assertTrue(tooEasy.isEmpty(), () -> "Found without shrinking: " + tooEasy);
        List<?> missed = explorer.getGoals().stream().filter(g -> !g.reached).filter(g -> !ONLY_SMALL.contains(g.marker.text("id", ""))).toList();
        long mangoes = explorer.getGoals().stream().filter(g -> g.reached && g.marker.kind().equals("mango")).count();
        System.out.println("mangoes for big Jaime: " + mangoes + ", out of reach: " + missed);
        assertTrue(explorer.getHoles().isEmpty(), () -> "Fell through the ground at " + explorer.getHoles());
        List<?> traps = explorer.findTraps();
        assertTrue(traps.isEmpty(), () -> "No way back from " + traps);
        assertTrue(mangoes >= 100, () -> "Only " + mangoes + " mangoes");
        assertTrue(missed.stream().allMatch(g -> g.toString().startsWith("mango") || g.toString().startsWith("chime")), () -> "Out of reach: " + missed);
    }
}
