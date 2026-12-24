package monkeykart.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.renderer.framegraph.Quality;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import monkeykart.race.Ability;
import monkeykart.race.Ghost;
import monkeykart.race.Kart;
import monkeykart.race.KartStats;
import monkeykart.track.Track;
import monkeykart.track.TrackLoader;
import monkeykart.view.Driver;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.jmonkeyengine.games.shared.world.PictureSettings;
import org.jmonkeyengine.games.shared.world.PictureStage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecordsTest {

    private static final Track TRACK = track();

    private static Track track() {
        DesktopAssetManager assets = new DesktopAssetManager();
        assets.registerLocator("/", ClasspathLocator.class);
        assets.registerLoader(TrackLoader.class, "track");
        return (Track) assets.loadAsset("Tracks/LagoonLoop.track");
    }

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
    void ownChoicesForThePictureSurviveARestart() {
        PictureSettings own = new PictureSettings(DaylightState.Quality.MEDIUM).with(PictureStage.MOTION,
                new PictureSettings.Choice("Fast", Quality.HIGH));
        Records records = new Records(folder.resolve("picture"));
        records.setPicture(own.with(PictureStage.FILM, new PictureSettings.Choice("Film", Quality.LOW)));
        records.setPicture(own);
        records.save();
        assertEquals(own, new Records(folder.resolve("picture")).picture());
        records.setPicture(new PictureSettings(DaylightState.Quality.HIGH));
        assertFalse(records.picture().hasOwn());
    }

    @Test
    void recordsSurviveARestart() {
        Records records = new Records(folder.resolve("new"));
        assertNull(records.trial("Loop", TRACK));
        assertTrue(records.offerLap("Loop", TRACK, 40f));
        assertFalse(records.offerLap("Loop", TRACK, 41f));
        assertTrue(records.offerLap("Loop", TRACK, 39.5f));
        records.setDriver(Driver.PIP);
        records.save();
        records.saveTrial("Loop", TRACK, new Records.Trial(Driver.KIKI, 123.25f, drive(3f)));

        Records again = new Records(folder.resolve("new"));
        assertEquals(39.5f, again.bestLap("Loop", TRACK));
        assertEquals(Driver.PIP, again.driver());
        Records.Trial trial = again.trial("Loop", TRACK);
        assertNotNull(trial);
        assertEquals(Driver.KIKI, trial.driver);
        assertEquals(123.25f, trial.time);
        assertEquals(3f, trial.ghost.duration(), 0.07f);
    }

    @Test
    void damagedFilesAreIgnored() throws IOException {
        String key = "Loop-" + Integer.toHexString(TRACK.fingerprint());
        Files.writeString(folder.resolve(key + ".ghost"), "not a ghost");
        Files.writeString(folder.resolve("options.properties"),
                "driver=NOBODY\nmusic=loud\n" + key + ".lap=-3\n");
        Records records = new Records(folder);
        assertNull(records.trial("Loop", TRACK));
        assertEquals(Driver.JAIME, records.driver());
        assertEquals(0.7f, records.number("music", 0f, 1f, 0.7f));
        assertEquals(0f, records.bestLap("Loop", TRACK));
    }

    @Test
    void timeThatIsNoNumberIsIgnored() throws IOException {
        String key = "Loop-" + Integer.toHexString(TRACK.fingerprint());
        try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(folder.resolve(key + ".ghost")))) {
            out.writeUTF(Driver.KIKI.name());
            out.writeFloat(Float.NaN);
            drive(1f).write(out);
        }
        assertNull(new Records(folder).trial("Loop", TRACK));
    }

    @Test
    void recordsStayForTheSessionWithoutAFolder() throws IOException {
        Path file = Files.writeString(folder.resolve("file"), "");
        for (Path place : new Path[] {null, file.resolve("impossible")}) {
            Records records = new Records(place);
            records.saveTrial("Loop", TRACK, new Records.Trial(Driver.KIKI, 100f, drive(1f)));
            records.offerLap("Loop", TRACK, 33f);
            records.save();
            assertEquals(100f, records.trial("Loop", TRACK).time);
            assertEquals(33f, records.bestLap("Loop", TRACK));
        }
    }

    @Test
    void keepsTheBestPlaceOfEachCupAndLevel() {
        Path file = folder.resolve("cups");
        Records records = new Records(file);
        assertEquals(0, records.cupPlace("Mango Cup", 1));
        assertTrue(records.offerCupPlace("Mango Cup", 1, 4));
        assertFalse(records.offerCupPlace("Mango Cup", 1, 5));
        assertFalse(records.offerCupPlace("Mango Cup", 1, 4));
        assertTrue(records.offerCupPlace("Mango Cup", 1, 2));
        records.setOn("large", true);
        records.save();
        Records again = new Records(file);
        assertEquals(2, again.cupPlace("Mango Cup", 1));
        assertEquals(0, again.cupPlace("Mango Cup", 2));
        assertTrue(again.isOn("large"));
        assertFalse(again.isOn("contrast"));
    }
}
