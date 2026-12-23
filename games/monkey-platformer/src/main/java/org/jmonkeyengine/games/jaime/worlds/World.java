package org.jmonkeyengine.games.jaime.worlds;

import com.jme3.asset.AssetManager;
import com.jme3.asset.ModelKey;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/** The worlds of the game, in the order in which they open. */
public enum World {
    LANTERN_HARBOR("LanternHarbor", "Lantern Harbor", "Every light brings a piece of home back", 0, 10),
    MANGO_COVE("MangoCove", "Mango Cove", "Shells and sky", 0, 9),
    CANOPY_CITY("CanopyCity", "Canopy City", "One city, two sizes", 4, 9),
    BIG_PINCH("BigPinch", "Big Pinch's Beach", "He has the biggest shell of all", 12, 1),
    SUNKEN_TEMPLE("SunkenTemple", "Sunken Temple", "Water hangs on the walls", 14, 9),
    EMBER_CALDERA("EmberCaldera", "Ember Caldera", "The mountain has a heartbeat", 22, 9),
    MOON_STAGE("MoonStage", "The Moonlit Bowl", "Dance back what he plays", 30, 1),
    FROSTCAP_SPRINGS("FrostcapSprings", "Frostcap Springs", "It starts with one snowball", 32, 9),
    CLOCKWORK_CARNIVAL("ClockworkCarnival", "Clockwork Carnival", "You are your own best partner", 42, 9),
    SHIFTING_DUNES("ShiftingDunes", "Shifting Dunes", "Walk where the shadows fall", 52, 9),
    CLOUD_MONASTERY("CloudMonastery", "Cloud Monastery", "Paint the wind and ride it", 60, 9),
    AIRSHIP_CIRCUS("AirshipCircus", "Airship Circus", "Every hat leads to another hat", 68, 6);

    private final String level;
    private final String title;
    private final String motto;
    private final int lanterns;
    private final int holds;

    World(String level, String title, String motto, int lanterns, int holds) {
        this.level = level;
        this.title = title;
        this.motto = motto;
        this.lanterns = lanterns;
        this.holds = holds;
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

    /** How many lanterns can be found in it. */
    public int getHeldLanterns() {
        return holds;
    }

    /**
     * How many lanterns have to be found before it opens. While worlds before it are missing, it asks for fewer, by the
     * share of lanterns that can't be found.
     *
     * @param existing the worlds that this version of the game contains
     */
    public int getLanterns(Collection<World> existing) {
        int all = 0;
        int there = 0;
        for (World w : values()) {
            if (w.ordinal() < ordinal()) {
                all += w.holds;
                there += existing.contains(w) ? w.holds : 0;
            }
        }
        return all == 0 ? lanterns : lanterns * there / all;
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
