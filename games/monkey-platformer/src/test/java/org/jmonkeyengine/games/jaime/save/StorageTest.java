package org.jmonkeyengine.games.jaime.save;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;
import org.jmonkeyengine.games.shared.world.PictureSettings;
import org.jmonkeyengine.games.shared.world.PictureStage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StorageTest {

    @TempDir
    private Path folder;

    @Test
    void aSavedGameComesBack() {
        Storage storage = new Storage(folder.resolve("new/folder"));
        assertNull(storage.loadProgress(1));
        Progress progress = new Progress();
        progress.getWorld("MangoCove").getLanterns().add("summit");
        progress.getWorld("MangoCove").setLanternsInWorld(9);
        progress.getWorld("MangoCove").setMangoes(40);
        progress.getWorld("MangoCove").setMangoes(12);
        progress.setLastWorld("MangoCove");
        progress.addSeconds(75);
        assertTrue(storage.save(1, progress));

        Progress loaded = storage.loadProgress(1);
        assertEquals(Set.of("summit"), loaded.getWorld("MangoCove").getLanterns());
        assertEquals(9, loaded.getWorld("MangoCove").getLanternsInWorld());
        assertEquals(40, loaded.getWorld("MangoCove").getMostMangoes());
        assertEquals("MangoCove", loaded.getLastWorld());
        assertEquals(75, loaded.getSeconds());
        assertEquals(1, loaded.getLanternCount());
        assertNull(storage.loadProgress(0));
    }

    @Test
    void aBrokenFileIsKeptAndTheSlotIsFree() throws IOException {
        Storage storage = new Storage(folder);
        for (String broken : new String[] {"{ \"worlds\": { \"Mang", "", "[1]"}) {
            Files.writeString(folder.resolve("game1.json"), broken);
            assertNull(storage.loadProgress(0));
            assertEquals(broken, Files.readString(folder.resolve("game1.json.broken")));
            assertFalse(Files.exists(folder.resolve("game1.json")));
        }
        assertTrue(storage.save(0, new Progress()));
        assertEquals(0, storage.loadProgress(0).getLanternCount());
    }

    @Test
    void filesWithNullsOrFromOtherVersionsWork() throws IOException {
        Storage storage = new Storage(folder);
        Files.writeString(folder.resolve("game1.json"), "{\"worlds\": null, \"future\": 3}");
        assertEquals(0, storage.loadProgress(0).getLanternCount());
        assertEquals(0, storage.loadProgress(0).getWorld("MangoCove").getLanterns().size());
        Files.writeString(folder.resolve("game1.json"), "{\"worlds\": {\"MangoCove\": {\"lanterns\": null}, \"Moon\": null}}");
        assertEquals(0, storage.loadProgress(0).getLanternCount());
    }

    @Test
    void optionsAreRepaired() throws IOException {
        Storage storage = new Storage(folder);
        Files.writeString(folder.resolve("options.json"), "{\"cameraSpeed\": 900, \"quality\": \"NONSENSE\", \"musicVolume\": -1, \"textScale\": 9}");
        Options options = storage.loadOptions();
        assertEquals(3, options.cameraSpeed);
        assertEquals(0, options.musicVolume);
        assertEquals(Quality.HIGH, options.quality);
        assertTrue(options.verticalSync);
        assertEquals(Options.LARGEST_TEXT, options.textScale);
        options.gentle = true;
        options.highContrast = true;
        options.textScale = 1.12f;
        storage.save(options);
        assertTrue(storage.loadOptions().highContrast);
        assertEquals(1.12f, storage.loadOptions().textScale, 0, "the menu would not know it again");
        assertTrue(storage.loadOptions().gentle);
    }

    @Test
    void ownChoicesForThePictureComeBack() throws IOException {
        Storage storage = new Storage(folder);
        Options options = new Options();
        PictureSettings own = options.getPicture().with(PictureStage.EDGES, 
                new PictureSettings.Choice("SMAA", com.jme3.renderer.framegraph.Quality.LOW));
        options.setPicture(own);
        storage.save(options);
        assertEquals(own, storage.loadOptions().getPicture());
        Files.writeString(folder.resolve("options.json"), "{\"picture\": null}");
        assertFalse(storage.loadOptions().getPicture().hasOwn());
    }

    @Test
    void erasingKeepsACopy() {
        Storage storage = new Storage(folder);
        storage.save(2, new Progress());
        storage.erase(2);
        assertNull(storage.loadProgress(2));
        assertTrue(Files.exists(folder.resolve("game3.json.erased")));
        storage.erase(2);
        assertTrue(Files.exists(folder.resolve("game3.json.erased")));
    }

    @Test
    void withoutAFolderNothingIsKept() {
        Storage storage = new Storage(null);
        assertTrue(storage.save(0, new Progress()));
        assertNull(storage.loadProgress(0));
    }
}
