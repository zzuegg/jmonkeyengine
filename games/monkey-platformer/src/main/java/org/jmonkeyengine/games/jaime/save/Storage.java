package org.jmonkeyengine.games.jaime.save;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps saved games and options as files in a folder. A file is written next to the old one and then takes its
 * place, so a crash never leaves half a file. A game that can't be saved goes on without saving.
 */
public final class Storage {

    /** How many games can be kept. */
    public static final int SLOTS = 3;

    private static final Logger LOG = Logger.getLogger(Storage.class.getName());

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Path folder;

    /** @param folder made when something is saved; null to save nothing */
    public Storage(Path folder) {
        this.folder = folder;
    }

    /** The saved game of a slot, or null for an empty one. */
    public Progress loadProgress(int slot) {
        Progress progress = load(file(slot), Progress.class);
        if (progress != null) {
            progress.check();
        }
        return progress;
    }

    /** @return false if it could not be saved */
    public boolean save(int slot, Progress progress) {
        return save(file(slot), progress);
    }

    /** Empties a slot. The old game stays in the folder under another name until the slot is emptied again. */
    public void erase(int slot) {
        setAside(file(slot), ".erased");
    }

    public Options loadOptions() {
        Options options = load("options.json", Options.class);
        if (options == null) {
            options = new Options();
        }
        options.check();
        return options;
    }

    public boolean save(Options options) {
        return save("options.json", options);
    }

    private static String file(int slot) {
        return "game" + (slot + 1) + ".json";
    }

    private <T> T load(String name, Class<T> type) {
        if (folder == null) {
            return null;
        }
        try {
            T loaded = gson.fromJson(Files.readString(folder.resolve(name), StandardCharsets.UTF_8), type);
            if (loaded == null) {
                throw new JsonParseException("The file is empty");
            }
            return loaded;
        } catch (NoSuchFileException e) {
            return null;
        } catch (IOException | JsonParseException e) {
            LOG.log(Level.WARNING, "Can't read " + folder.resolve(name) + ", it is kept as " + name + ".broken", e);
            setAside(name, ".broken");
            return null;
        }
    }

    private void setAside(String name, String ending) {
        if (folder == null) {
            return;
        }
        try {
            if (Files.exists(folder.resolve(name))) {
                Files.move(folder.resolve(name), folder.resolve(name + ending), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Can't rename " + folder.resolve(name), e);
        }
    }

    private boolean save(String name, Object value) {
        if (folder == null) {
            return true;
        }
        Path file = folder.resolve(name);
        Path next = folder.resolve(name + ".new");
        try {
            Files.createDirectories(folder);
            Files.writeString(next, gson.toJson(value), StandardCharsets.UTF_8);
            try {
                Files.move(next, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Can't save " + file, e);
            return false;
        }
    }
}
