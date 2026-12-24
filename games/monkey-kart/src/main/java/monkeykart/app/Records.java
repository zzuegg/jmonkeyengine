package monkeykart.app;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;
import monkeykart.race.Ghost;
import monkeykart.track.Track;
import monkeykart.view.Driver;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;
import org.jmonkeyengine.games.shared.world.PictureSettings;

/** Best times, ghosts and options, kept in a folder of the player's. */
public final class Records {

    private static final Logger logger = Logger.getLogger(Records.class.getName());

    /** What the names of own choices for the picture begin with. */
    private static final String STAGE = "picture.";

    /** Null to keep everything only until the game ends. */
    private final Path folder;
    private final Properties values = new Properties();
    /** Those of this session, which also stay when they can not be written. */
    private final Map<String, Trial> trials = new HashMap<>();

    /** The best time trial of a track. */
    public static final class Trial {
        public final Driver driver;
        public final float time;
        public final Ghost ghost;

        Trial(Driver driver, float time, Ghost ghost) {
            this.driver = driver;
            this.time = time;
            this.ghost = ghost;
        }
    }

    public Records(Path folder) {
        this.folder = folder;
        if (folder == null || !Files.isRegularFile(folder.resolve("options.properties"))) {
            return;
        }
        try (InputStream in = Files.newInputStream(folder.resolve("options.properties"))) {
            values.load(in);
        } catch (IOException | IllegalArgumentException e) {
            logger.log(Level.WARNING, "The options could not be read and start fresh", e);
        }
    }

    /** @return a number between two others, or what to use if there is none yet */
    public float number(String name, float least, float most, float otherwise) {
        try {
            float value = Float.parseFloat(values.getProperty(name, ""));
            return value >= least && value <= most ? value : otherwise;
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    public void setNumber(String name, float value) {
        values.setProperty(name, Float.toString(value));
    }

    public String text(String name, String otherwise) {
        return values.getProperty(name, otherwise);
    }

    /** @param text what to keep, or null to forget it */
    public void setText(String name, String text) {
        if (text == null) {
            values.remove(name);
        } else {
            values.setProperty(name, text);
        }
    }

    public float musicVolume() {
        return number("music", 0f, 1f, 0.7f);
    }

    public float effectVolume() {
        return number("effects", 0f, 1f, 1f);
    }

    /** @return how much work goes into the picture */
    public Quality quality() {
        try {
            return Quality.valueOf(values.getProperty("picture", Quality.HIGH.name()));
        } catch (IllegalArgumentException e) {
            return Quality.HIGH;
        }
    }

    /** @return what the player has chosen for the picture */
    public PictureSettings picture() {
        Map<String, String> own = new HashMap<>();
        for (String name : values.stringPropertyNames()) {
            if (name.startsWith(STAGE)) {
                own.put(name.substring(STAGE.length()), values.getProperty(name));
            }
        }
        return PictureSettings.read(quality(), own);
    }

    public void setPicture(PictureSettings picture) {
        values.setProperty("picture", picture.level().name());
        values.stringPropertyNames().stream().filter(name -> name.startsWith(STAGE)).forEach(values::remove);
        picture.write().forEach((stage, choice) -> values.setProperty(STAGE + stage, choice));
    }

    public boolean isOn(String name) {
        return number(name, 0f, 1f, 0f) > 0f;
    }

    public void setOn(String name, boolean on) {
        setNumber(name, on ? 1f : 0f);
    }

    /** @return the best place in a cup, or 0 if it was never finished */
    public int cupPlace(String cup, int level) {
        return (int) number("cup." + cup.replace(' ', '-') + "." + level, 1f, 8f, 0f);
    }

    /** Keeps the place at the end of a cup if it is the best. @return whether it is */
    public boolean offerCupPlace(String cup, int level, int place) {
        int best = cupPlace(cup, level);
        if (best > 0 && best <= place) {
            return false;
        }
        setNumber("cup." + cup.replace(' ', '-') + "." + level, place);
        return true;
    }

    /** Times on a track that has changed since are not compared. */
    private static String key(String name, Track track) {
        return name + "-" + Integer.toHexString(track.fingerprint());
    }

    /** @return the driver that was chosen last */
    public Driver driver() {
        try {
            return Driver.valueOf(values.getProperty("driver", Driver.JAIME.name()));
        } catch (IllegalArgumentException e) {
            return Driver.JAIME;
        }
    }

    public void setDriver(Driver driver) {
        values.setProperty("driver", driver.name());
    }

    /** @return the best lap in seconds, or 0 if there is none */
    public float bestLap(String name, Track track) {
        return number(key(name, track) + ".lap", 0f, 1e5f, 0f);
    }

    /** Keeps a lap time if it is the best. @return whether it is */
    public boolean offerLap(String name, Track track, float seconds) {
        float best = bestLap(name, track);
        if (best > 0f && best <= seconds) {
            return false;
        }
        setNumber(key(name, track) + ".lap", seconds);
        return true;
    }

    /** Writes the options and lap times. */
    public void save() {
        write("options.properties", out -> values.store(out, "Canopy Kart"));
    }

    /** @return the best time trial, or null */
    public Trial trial(String name, Track track) {
        String key = key(name, track);
        Trial known = trials.get(key);
        if (known != null) {
            return known;
        }
        if (folder == null || !Files.isRegularFile(folder.resolve(key + ".ghost"))) {
            return null;
        }
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                Files.newInputStream(folder.resolve(key + ".ghost"))))) {
            Trial trial = new Trial(Driver.valueOf(in.readUTF()), in.readFloat(), Ghost.read(in));
            // Also false for a time that is no number.
            return trial.time > 0f && !trial.ghost.isEmpty() ? trial : null;
        } catch (IOException | IllegalArgumentException e) {
            logger.log(Level.WARNING, "The ghost of " + name + " could not be read", e);
            return null;
        }
    }

    public void saveTrial(String name, Track track, Trial trial) {
        String key = key(name, track);
        trials.put(key, trial);
        write(key + ".ghost", stream -> {
            DataOutputStream out = new DataOutputStream(stream);
            out.writeUTF(trial.driver.name());
            out.writeFloat(trial.time);
            trial.ghost.write(out);
            out.flush();
        });
    }

    private interface Writer {
        void write(OutputStream out) throws IOException;
    }

    /** Replaces a file in one go, so that a crash leaves the old one. */
    private void write(String name, Writer writer) {
        if (folder == null) {
            return;
        }
        try {
            Files.createDirectories(folder);
            Path draft = folder.resolve(name + ".new");
            try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(draft))) {
                writer.write(out);
            }
            Files.move(draft, folder.resolve(name), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            logger.log(Level.WARNING, name + " could not be saved", e);
        }
    }
}
