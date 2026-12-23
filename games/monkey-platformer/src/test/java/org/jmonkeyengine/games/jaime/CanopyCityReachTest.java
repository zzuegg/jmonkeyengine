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

    /** What nobody gets at big size alone. Other lanterns appear when their puzzle is solved, or are under the lid. */
    private static final Set<String> ONLY_SMALL = Set.of("shelf", "ants", "armour");
    /** Made for the hook. Someone who is very good at wall kicks may get up there without it, but nobody has to. */
    private static final String FOR_EXPERTS = "chimney";

    /** With more lights an object is drawn in a second pass, which the shadows of the sun do not support. */
    @Test
    void fewLightsReachEachObject() {
        Level level = TestIsland.level("CanopyCity");
        TestIsland.session(level);
        List<String> tooMany = MangoCoveTest.overlit(level);
        assertTrue(tooMany.isEmpty(), () -> "Too many lights: " + tooMany);
    }

    @Test
    void bigJaimeGetsAlmostEverywhere() {
        Level level = TestIsland.level("CanopyCity");
        Explorer explorer = new Explorer(level);
        List<Explorer.Goal> lanterns = explorer.getGoals().stream().filter(g -> g.lantern).toList();
        assertEquals(9, lanterns.size());
        explorer.run(40_000_000);
        Set<String> tooEasy = lanterns.stream().filter(g -> g.reached).map(g -> g.marker.text("id", "")).filter(ONLY_SMALL::contains).collect(Collectors.toSet());
        assertTrue(tooEasy.isEmpty(), () -> "Found without shrinking: " + lanterns);
        List<?> missed = explorer.getGoals().stream().filter(g -> !g.reached).filter(g -> !ONLY_SMALL.contains(g.marker.text("id", "")))
                .filter(g -> !g.marker.text("id", "").equals(FOR_EXPERTS)).toList();
        long mangoes = explorer.getGoals().stream().filter(g -> g.reached && g.marker.kind().equals("mango")).count();
        System.out.println("mangoes for big Jaime: " + mangoes + ", out of reach: " + missed);
        // the search counts a fall between the bridges as a hole, but here that is only the way into the fog
        List<?> holes = explorer.getHoles().stream().filter(h -> h.y > -12).toList();
        assertTrue(holes.isEmpty(), () -> "Fell through the ground at " + holes);
        List<?> traps = explorer.findTraps();
        assertTrue(traps.isEmpty(), () -> "No way back from " + traps);
        assertTrue(mangoes >= 100, () -> "Only " + mangoes + " mangoes");
        assertTrue(missed.stream().allMatch(g -> g.toString().startsWith("mango") || g.toString().startsWith("chime")), () -> "Out of reach: " + missed);
    }
}
