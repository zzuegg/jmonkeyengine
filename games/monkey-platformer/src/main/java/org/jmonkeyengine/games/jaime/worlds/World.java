package org.jmonkeyengine.games.jaime.worlds;

import com.jme3.asset.AssetManager;
import com.jme3.asset.ModelKey;
import java.util.Arrays;
import java.util.List;

/** The worlds of the game, in the order in which they open. */
public enum World {
    LANTERN_HARBOR("LanternHarbor", "Lantern Harbor", "Every light brings a piece of home back", 0),
    MANGO_COVE("MangoCove", "Mango Cove", "Shells and sky", 0),
    CANOPY_CITY("CanopyCity", "Canopy City", "One city, two sizes", 4),
    BIG_PINCH("BigPinch", "Big Pinch's Beach", "He has the biggest shell of all", 12),
    SUNKEN_TEMPLE("SunkenTemple", "Sunken Temple", "Water hangs on the walls", 14),
    EMBER_CALDERA("EmberCaldera", "Ember Caldera", "The mountain has a heartbeat", 22),
    FROSTCAP_SPRINGS("FrostcapSprings", "Frostcap Springs", "It starts with one snowball", 32),
    CLOCKWORK_CARNIVAL("ClockworkCarnival", "Clockwork Carnival", "You are your own best partner", 42),
    SHIFTING_DUNES("ShiftingDunes", "Shifting Dunes", "Walk where the shadows fall", 52),
    CLOUD_MONASTERY("CloudMonastery", "Cloud Monastery", "Paint the wind and ride it", 60);

    private final String level;
    private final String title;
    private final String motto;
    private final int lanterns;

    World(String level, String title, String motto, int lanterns) {
        this.level = level;
        this.title = title;
        this.motto = motto;
        this.lanterns = lanterns;
    }

    /** The name of the level and of its files. */
    public String getLevel() {
        return level;
    }

    public String getTitle() {
        return title;
    }

    public String getMotto() {
        return motto;
    }

    /** How many lanterns have to be found before it opens. */
    public int getLanterns() {
        return lanterns;
    }

    /** The worlds that this version of the game contains. */
    public static List<World> available(AssetManager assets) {
        return Arrays.stream(values()).filter(w -> w.isAvailable(assets)).toList();
    }

    /** True if this version of the game contains it. */
    public boolean isAvailable(AssetManager assets) {
        return assets.locateAsset(new ModelKey("Levels/" + level + "/" + level + ".gltf")) != null;
    }

    /** The world with a level name, or null for a test level. */
    public static World of(String level) {
        return Arrays.stream(values()).filter(w -> w.level.equals(level)).findFirst().orElse(null);
    }
}
