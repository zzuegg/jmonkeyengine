package org.jmonkeyengine.games.jaime.worlds.toybox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.worlds.World;
import org.junit.jupiter.api.Test;

/** Plays the level that was built with the scene editor from its start to the last torch. */
class ToyBoxTest {

    private static final String BLOCKS = "wait .3; go 0 3.5; jump 0 6; go -1.4 8.6; jump -3.3 11; go -2.4 12.3; jump -.5 14.6; go .6 15.5";
    /** The train comes back to the yellow block every ten seconds. */
    private static final String TRAIN = "wait 4.6; jump 4 16.6; wait 4.6; jump 4.5 33.5";
    private static final String ROPE = "go 3 34; vine 0 34 8.8; jump -5 34";
    private static final String HOOKS = "go -6.5 32.5; swing -6.5 18.5; swing -6.5 10; go -6.5 10; wait 1";

    private final HeadlessRun run = new HeadlessRun("toy-box");
    private final PlayerBody player = run.getSession().getPlayer();

    @Test
    void theLastTorchCanBeReached() {
        for (String plan : new String[] {BLOCKS, TRAIN, ROPE, HOOKS}) {
            assertTrue(run.play(plan, 40), () -> "stuck at " + player.getPosition());
        }
        assertTrue(player.getPosition().y > 10.9f && player.getPosition().z < 12.5f, () -> "at " + player.getPosition());
        assertEquals(PlayerBody.MAX_HEALTH, player.getHealth());
        assertEquals(1, run.getMessages().size(), "the last torch says one closing sentence");
    }

    @Test
    void theChestInTheHarborLeadsThereAndBack() {
        Progress progress = new Progress();
        for (int i = 0; i < 7; i++) {
            progress.getWorld("MangoCove").getLanterns().add("test " + i);
        }
        assertFalse(leapIntoTheChest(progress), "it opens with eight lanterns");
        progress.getWorld("MangoCove").getLanterns().add("test 7");
        assertTrue(leapIntoTheChest(progress));

        HeadlessRun toys = new HeadlessRun(World.TOY_BOX.getLevel(), progress);
        for (String plan : new String[] {BLOCKS, TRAIN, ROPE, HOOKS}) {
            assertTrue(toys.play(plan, 40), () -> "stuck at " + toys.getSession().getPlayer().getPosition());
        }
        assertTrue(toys.getMessages().get(0).contains("lends you his hook"), () -> toys.getMessages().toString());
        assertFalse(progress.getAbilities().contains(Ability.TAIL_HOOK), "it is only lent");
        toys.play("use; wait .1", 1);
        assertEquals(World.LANTERN_HARBOR, toys.getSession().getTravel());
        assertEquals(8, progress.getLanternCount());
    }

    private static boolean leapIntoTheChest(Progress progress) {
        HeadlessRun harbor = new HeadlessRun(World.LANTERN_HARBOR.getLevel(), progress);
        harbor.play("at 7.3 .1 -2.6; wait .3; use; wait 2", 4);
        return harbor.getSession().getTravel() == World.TOY_BOX;
    }

    @Test
    void heWakesUpOnTheBlocks() {
        run.play("at 3 4.7 34; wait .3", 5);
        assertWakesUpAt(4.6f);
        run.play("at -6.5 11.1 9; wait .3", 5);
        assertWakesUpAt(11);
    }

    private void assertWakesUpAt(float height) {
        assertNotNull(run.getSession().getCheckpoint(), "the torch burns");
        run.getSession().returnToCheckpoint();
        run.play("wait 1", 2);
        assertEquals(height, player.getPosition().y, .05f);
        assertEquals(Move.GROUND, player.getMove());
    }

    @Test
    void theSidesOfTheBlocksDoNotStopAJump() {
        for (String place : new String[] {"at -6.5 .1 36.78", "at -3.72 .1 34", "at 0 .1 4.7"}) {
            run.play(place + "; wait .3", 2);
            float highest = 0;
            for (int i = 0; i < 40; i++) {
                run.play(i == 0 ? "hop 40 40" : "wait 0", Session.STEP);
                highest = Math.max(highest, player.getPosition().y);
            }
            float reached = highest;
            assertTrue(reached > .5f, () -> place + " only " + reached);
        }
    }

    @Test
    void everythingInTheLevelIsKnownToTheGame() {
        // a kind with a typing mistake would only be left out without a word
        Set<String> known = Set.of("spawn", "killzone", "platform", "vine", "hook", "checkpoint", "mango", "crab", "shell", "glowflower");
        run.getSession().getLevel().getMarkers().forEach(m -> assertTrue(known.contains(m.kind()), m.kind()));
        assertEquals(28, run.getSession().getLevel().getMarkers().stream().filter(m -> m.kind().equals("mango")).count());
    }
}
