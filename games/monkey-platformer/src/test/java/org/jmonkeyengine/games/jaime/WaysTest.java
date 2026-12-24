package org.jmonkeyengine.games.jaime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import java.util.List;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.worlds.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Nobody gets lost: ways between the worlds, and back from the open sea. */
class WaysTest {

    @ParameterizedTest
    @EnumSource(value = World.class, names = {"LANTERN_HARBOR", "TOY_BOX"}, mode = EnumSource.Mode.EXCLUDE)
    void aGreatLanternFliesHomeFromEveryWorld(World world) {
        HeadlessRun run = new HeadlessRun(world.getLevel());
        var home = run.getSession().getLevel().getMarkers().stream().filter(m -> m.kind().equals("travel")).toList();
        assertEquals(List.of("LanternHarbor"), home.stream().map(m -> m.text("world", "")).toList());
        var at = home.get(0).position();
        // from the ground beside the basket, whichever way it faces
        assertTrue(run.play(String.format("at %.2f %.2f %.2f; wait 1", at.x, at.y + 1.6f, at.z + 1.9f), 3));
        assertTrue(run.play("wait 3; use; wait 4", 9));
        assertEquals(World.LANTERN_HARBOR, run.getSession().getTravel(), () -> "he is at " + run.getSession().getPlayer().getPosition());
    }

    @Test
    void aGlowFlowerWaitsForAJump() {
        HeadlessRun run = new HeadlessRun("MangoCove");
        PlayerBody player = run.getSession().getPlayer();
        assertTrue(run.play("go -10.5 43; wait .5", 5));
        assertTrue(player.isGrounded());
        run.play("jump -10.5 42.5", 1);
        assertFalse(player.isGrounded());
        assertTrue(player.getPosition().y > 5, () -> "only at " + player.getPosition());
    }

    @Test
    void theWindBlowsHimBackFromTheOpenSea() {
        HeadlessRun run = new HeadlessRun("MangoCove");
        PlayerBody player = run.getSession().getPlayer();
        run.play("at 40 1 110; wait 1; go 40 700", 60);
        assertTrue(player.getPosition().z < 125, () -> "he got to " + player.getPosition());
        assertTrue(run.getMessages().stream().anyMatch(m -> m.contains("wind blows you back")), () -> run.getMessages().toString());
    }

    @Test
    void whatKikiLendsStaysWithHim() {
        Progress progress = new Progress();
        HeadlessRun run = new HeadlessRun("ShiftingDunes", progress);
        Vector3f hook = run.getSession().getLevel().getHooks().get(0).position;
        run.play("at " + hook.x + " " + (hook.y - 2) + " " + hook.z + "; wait .2", 5);
        assertTrue(run.getMessages().stream().anyMatch(m -> m.contains("in a cage")), () -> run.getMessages().toString());
        assertTrue(run.play("at -46 .6 14; go -53.5 8; go -54.5 0; go -57 -11.5; go -68.8 -12.9; turn .95; wait 1; go -66.4 -7; go -66 -4; wait 4", 60));
        assertTrue(progress.getAbilities().contains(Ability.TAIL_HOOK));
        Session next = new HeadlessRun("ClockworkCarnival", progress).getSession();
        assertTrue(next.getPlayer().getAbilities().contains(Ability.TAIL_HOOK));
    }

    @Test
    void theHarborIsTheFirstTrip() {
        List<World> all = List.of(World.values());
        Progress progress = new Progress();
        assertTrue(World.LANTERN_HARBOR.isOnMap(progress, all));
        assertFalse(World.CANOPY_CITY.isOnMap(progress, all));
        assertTrue(World.CANOPY_CITY.isOnMap(progress, List.of(World.MANGO_COVE, World.CANOPY_CITY)));
        progress.getWorld(World.LANTERN_HARBOR.getLevel()).setLanternsInWorld(10);
        assertTrue(World.CANOPY_CITY.isOnMap(progress, all));
    }
}
