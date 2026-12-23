package org.jmonkeyengine.games.jaime.worlds.maestro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.junit.jupiter.api.Test;

class MaestroTest {

    private static final float STEP = 1 / 60f;

    private final HeadlessRun run = new HeadlessRun("maestro-test");
    private final Maestro maestro = ((MaestroRules) run.getSession().getRules()).getMaestro();
    private final PlayerBody jaime = run.getSession().getPlayer();

    /** Plays a word in every step until he does something. */
    private void until(Maestro.Act act, String word, float seconds) {
        for (int i = 0; i < seconds / STEP && maestro.getAct() != act; i++) {
            run.play(word, STEP);
        }
        assertEquals(act, maestro.getAct());
    }

    @Test
    void theDuelCanBeWonWithTheButtons() {
        run.play("go 0 6", 10);
        for (int round = 1; round <= Maestro.ROUNDS; round++) {
            assertTrue(run.play("duel " + round, 90), "round " + round + ", " + maestro.getAct() + ", lamps " + maestro.getLamps());
            assertTrue(jaime.getHealth() > 2, "health " + jaime.getHealth());
        }
        assertTrue(run.play("wait 2; go 0 5; wait 1", 20));
        assertTrue(run.getSession().getQuests().isComplete(Maestro.GROUP));
        assertEquals(1, run.getSession().getLanterns().size());
    }

    /** From the landing to the lantern, with the mask that Gogo gives him here. */
    @Test
    void newPlayersCanWinOnTheRealStage() {
        HeadlessRun bowl = new HeadlessRun("MoonStage", new Progress());
        assertTrue(bowl.play("go 0 18; go -2.4 15; use; wait .3; use; wait .3; use; wait .3; use; wait .3; go 0 12; go 0 6", 40), "the way to the stage");
        assertTrue(bowl.getSession().getPlayer().getAbilities().contains(Ability.CHEST_DRUM));
        for (int round = 1; round <= Maestro.ROUNDS; round++) {
            assertTrue(bowl.play("duel " + round, 90), "round " + round + ", Jaime at " + bowl.getSession().getPlayer().getPosition());
        }
        assertTrue(bowl.play("wait 2; go -11.5 5; go 0 13; go 0 5; wait 1", 30));
        assertEquals(1, bowl.getSession().getLanterns().size());
    }

    @Test
    void whoDoesNotAnswerIsShoutedDown() {
        until(Maestro.Act.HOWL, "go 0 0", 30);
        assertEquals(3, jaime.getHealth());
        assertEquals(0, maestro.getLamps());
    }

    @Test
    void aDrumIsLouderThanHisHowl() {
        until(Maestro.Act.INHALE, "go 0 0", 30);
        until(Maestro.Act.HOWL, "duel 1", 3);
        assertEquals(4, jaime.getHealth());
    }

    /** Hopping about without listening must not win. */
    @Test
    void jumpingAllTheTimeIsNoAnswer() {
        run.play("go 0 0", 10);
        for (int i = 0; i < 60 * 40; i++) {
            run.play(i % 2 == 0 ? "wear CHEST_DRUM" : "jump 0 0", STEP);
            jaime.heal(1);
        }
        assertTrue(maestro.getLamps() < 4, "lamps " + maestro.getLamps());
        assertEquals(1, maestro.getRound());
    }

    @Test
    void afterSleepingTheRoundStartsAgain() {
        run.play("go 0 6", 10);
        assertTrue(run.play("duel 1", 90));
        while (jaime.getHealth() > 0) {
            jaime.hurt(new Vector3f());
            run.play("wait .1", 2);
        }
        until(Maestro.Act.WAIT, "wait .1", 12);
        assertEquals(2, maestro.getRound());
        assertEquals(0, maestro.getLamps());
        assertEquals(maestro.getHome(), maestro.getPosition());
        run.play("go 0 6", 10);
        assertTrue(run.play("duel 2", 90));
    }

    @Test
    void heWaitsAgainWhenJaimeLeaves() {
        run.play("go 0 0; wait 2", 10);
        assertNotEquals(Maestro.Act.WAIT, maestro.getAct());
        run.getSession().returnToCheckpoint();
        run.play("wait .2", 1);
        assertEquals(Maestro.Act.WAIT, maestro.getAct());
    }

    /** Some start the pound on the beat, and others want to hit the floor on it. */
    @Test
    void poundsCountWhenTheyLandOnTheBeat() {
        run.play("go 0 6", 10);
        assertTrue(run.play("duel 1", 90));
        until(Maestro.Act.CALL, "duel 2", 20);
        Note pound = maestro.getNotes().get(1);
        assertEquals(Note.Kind.POUND, pound.kind);
        for (int i = 0; i < 60 * 12 && pound.result == Note.Result.OPEN; i++) {
            int left = pound.due - maestro.getMetronome().getStep();
            run.play(left == 45 ? "pound" : "go " + pound.place.x + " " + pound.place.z, left == 45 ? .75f : STEP);
        }
        assertEquals(Note.Result.RIGHT, pound.result);
    }

    /** No phrase asks for more than Jaime can do: he needs time to land, and to drum. */
    @Test
    void everyPhraseCanBeDanced() {
        int[] needed = {4, 4, 4};                              // half beats after a jump, a pound and a drum
        for (String[] round : Maestro.PHRASES) {
            for (String text : round) {
                Note last = null;
                for (Note note : Note.phrase(text)) {
                    assertTrue(note.half < Maestro.PHRASE * 2, text);
                    assertTrue(last == null || note.half - last.half >= needed[last.kind.ordinal()], text);
                    last = note;
                }
            }
        }
    }
}
