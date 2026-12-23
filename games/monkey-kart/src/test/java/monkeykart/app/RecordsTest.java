package monkeykart.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import monkeykart.race.Ability;
import monkeykart.race.Ghost;
import monkeykart.race.Kart;
import monkeykart.race.KartStats;
import monkeykart.view.Driver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecordsTest {

    @TempDir
    Path folder;

    private static Ghost drive(float seconds) {
        Kart kart = new Kart(0, KartStats.BALANCED, Ability.CHEST_DRUM);
        Ghost ghost = new Ghost();
        for (int i = 0; i <= seconds * 120f; i++) {
            float time = i / 120f;
            kart.position.set(time * 20f, 1f, -time);
            // Turns through the point where headings jump from pi to -pi.
            kart.yaw = (float) Math.IEEEremainder(3f + time * 0.5f, 2 * Math.PI);
            ghost.record(time, kart);
        }
        return ghost;
    }

    @Test
    void ghostDrivesLikeTheRecordedKart() {
        Ghost ghost = drive(10f);
        Ghost.Pose pose = new Ghost.Pose();
        for (float time : new float[] {0f, 9.99f, 4.321f, 0.03f, 0.2833f, 7f}) {
            ghost.poseAt(time, pose);
            assertEquals(time * 20f, pose.position.x, 0.02f);
            assertEquals(-time, pose.position.z, 0.01f);
            assertEquals(0.0, Math.IEEEremainder(pose.yaw - 3f - time * 0.5f, 2 * Math.PI), 0.01);
        }
        ghost.poseAt(-5f, pose);
        assertEquals(0f, pose.position.x, 1e-4f);
        ghost.poseAt(50f, pose);
        assertEquals(ghost.duration() * 20f, pose.position.x, 0.02f);
    }

    @Test
    void recordsSurviveARestart() {
        Records records = new Records(folder.resolve("new"));
        assertNull(records.trial("Loop"));
        assertTrue(records.offerLap("Loop", 40f));
        assertFalse(records.offerLap("Loop", 41f));
        assertTrue(records.offerLap("Loop", 39.5f));
        records.setDriver(Driver.PIP);
        records.save();
        records.saveTrial("Loop", new Records.Trial(Driver.KIKI, 123.25f, drive(3f)));

        Records again = new Records(folder.resolve("new"));
        assertEquals(39.5f, again.bestLap("Loop"));
        assertEquals(Driver.PIP, again.driver());
        Records.Trial trial = again.trial("Loop");
        assertNotNull(trial);
        assertEquals(Driver.KIKI, trial.driver);
        assertEquals(123.25f, trial.time);
        assertEquals(3f, trial.ghost.duration(), 0.07f);
    }

    @Test
    void damagedFilesAreIgnored() throws IOException {
        Files.writeString(folder.resolve("Loop.ghost"), "not a ghost");
        Files.writeString(folder.resolve("options.properties"), "driver=NOBODY\nmusic=loud\nLoop.lap=-3\n");
        Records records = new Records(folder);
        assertNull(records.trial("Loop"));
        assertEquals(Driver.JAIME, records.driver());
        assertEquals(0.7f, records.number("music", 0f, 1f, 0.7f));
        assertEquals(0f, records.bestLap("Loop"));
    }
}
