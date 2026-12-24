package org.jmonkeyengine.games.jaime.worlds;

import com.jme3.asset.AssetManager;
import com.jme3.asset.ModelKey;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import org.jmonkeyengine.games.jaime.save.Progress;

/** The worlds of the game, in the order in which they open. */
public enum World {
    LANTERN_HARBOR("LanternHarbor", "Lantern Harbor", "Every light brings a piece of home back", 0, 10),
    MANGO_COVE("MangoCove", "Mango Cove", "Shells and sky", 0, 9),
    CANOPY_CITY("CanopyCity", "Canopy City", "One city, two sizes", 4, 9),
    /** A bonus that belongs to no story. No map shows it, the way in is the toy chest of the harbor. */
    TOY_BOX("ToyBox", "Toy Box", "Tonight you are one of the toys", 8, 0),
    BIG_PINCH("BigPinch", "Big Pinch's Beach", "He has the biggest shell of all", 11, 1),
    SUNKEN_TEMPLE("SunkenTemple", "Sunken Temple", "Water hangs on the walls", 13, 9),
    EMBER_CALDERA("EmberCaldera", "Ember Caldera", "The mountain has a heartbeat", 19, 9),
    MOON_STAGE("MoonStage", "The Moonlit Bowl", "Dance back what he plays", 25, 1),
    FROSTCAP_SPRINGS("FrostcapSprings", "Frostcap Springs", "It starts with one snowball", 27, 9),
    CLOCKWORK_CARNIVAL("ClockworkCarnival", "Clockwork Carnival", "You are your own best partner", 33, 9),
    SHIFTING_DUNES("ShiftingDunes", "Shifting Dunes", "Walk where the shadows fall", 39, 9),
    CLOUD_MONASTERY("CloudMonastery", "Cloud Monastery", "Paint the wind and ride it", 45, 9),
    AIRSHIP_CIRCUS("AirshipCircus", "Airship Circus", "Every hat leads to another hat", 52, 6);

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

    /**
     * True if the player can choose it from the menu. Whoever has never been in the harbor, where all ways meet, has to go
     * there first to reach a new world.
     *
     * @param existing the worlds that this version of the game contains
     */
    public boolean isOnMap(Progress progress, Collection<World> existing) {
        return this == MANGO_COVE || this == LANTERN_HARBOR || !existing.contains(LANTERN_HARBOR)
                || LANTERN_HARBOR.wasVisited(progress) || wasVisited(progress);
    }

    /** True for a world that has to be found: no menu and no map shows it. */
    public boolean isSecret() {
        return this == TOY_BOX;
    }

    /** True if the player has been there. */
    public boolean wasVisited(Progress progress) {
        return progress.getWorld(level).getLanternsInWorld() > 0;
    }

    /** The worlds that this version of the game contains. */
    public static List<World> available(AssetManager assets) {
        return Arrays.stream(values()).filter(w -> w.isAvailable(assets)).toList();
    }

    /** True if this version of the game contains it. */
    public boolean isAvailable(AssetManager assets) {
        String end = this == TOY_BOX ? ".j3o" : ".gltf";       // the only one that was made with the scene editor
        return assets.locateAsset(new ModelKey("Levels/" + level + "/" + level + end)) != null;
    }

    /** The world with a level name, or null for a test level. */
    public static World of(String level) {
        return Arrays.stream(values()).filter(w -> w.level.equals(level)).findFirst().orElse(null);
    }
}
