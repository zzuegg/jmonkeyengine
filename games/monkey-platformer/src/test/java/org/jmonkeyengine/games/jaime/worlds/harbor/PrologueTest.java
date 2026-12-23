package org.jmonkeyengine.games.jaime.worlds.harbor;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.junit.jupiter.api.Test;

/** The beginning of the game. */
class PrologueTest {

    @Test
    void theHushTakesTheHarborAndTheStoryEnds() {
        Progress progress = new Progress();
        Prologue prologue = new Prologue();
        HarborRules rules = new HarborRules(prologue);
        HeadlessRun run = new HeadlessRun("LanternHarbor", rules, progress);
        Camera camera = new Camera(640, 360);
        Vector3f house = new Vector3f(-44, 0, 8);
        run.play("wait 5", 6);
        assertTrue(rules.getField().isLit(house), "a normal festival at first");
        assertTrue(prologue.getText().contains("90"));
        String last = null;
        for (int i = 0; i < 100 && !prologue.isOver(); i++) {
            run.play("wait .5", 1);
            prologue.look(camera);
            assertTrue(Vector3f.isValidVector(camera.getLocation()));
            last = prologue.getText();
        }
        assertTrue(prologue.isOver());
        assertTrue(last.contains("Jaime"));
        assertNull(prologue.getResult(), "nothing to sum up yet");
        assertFalse(rules.getField().isLit(house), "the fog has come");
        assertTrue(progress.getLanternCount() == 0);
    }
}
