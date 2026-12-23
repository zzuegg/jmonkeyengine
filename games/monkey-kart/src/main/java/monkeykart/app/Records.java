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
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;
import monkeykart.race.Ghost;
import monkeykart.view.Driver;

/** Best times, ghosts and options, kept in a folder of the player's. */
public final class Records {

    private static final Logger logger = Logger.getLogger(Records.class.getName());

    /** Null to keep everything only until the game ends. */
    private final Path folder;
    private final Properties values = new Properties();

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
    public float bestLap(String track) {
        return number(track + ".lap", 0f, 1e5f, 0f);
    }

    /** Keeps a lap time if it is the best. @return whether it is */
    public boolean offerLap(String track, float seconds) {
        float best = bestLap(track);
        if (best > 0f && best <= seconds) {
            return false;
        }
        setNumber(track + ".lap", seconds);
        return true;
    }

    /** Writes the options and lap times. */
    public void save() {
        write("options.properties", out -> values.store(out, "Canopy Kart"));
    }

    /** @return the best time trial, or null */
    public Trial trial(String track) {
        if (folder == null || !Files.isRegularFile(folder.resolve(track + ".ghost"))) {
            return null;
        }
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                Files.newInputStream(folder.resolve(track + ".ghost"))))) {
            Trial trial = new Trial(Driver.valueOf(in.readUTF()), in.readFloat(), Ghost.read(in));
            return trial.ghost.isEmpty() ? null : trial;
        } catch (IOException | IllegalArgumentException e) {
            logger.log(Level.WARNING, "The ghost of " + track + " could not be read", e);
            return null;
        }
    }

    public void saveTrial(String track, Trial trial) {
        write(track + ".ghost", stream -> {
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
