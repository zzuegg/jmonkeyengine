package org.jmonkeyengine.games.jaime.save;

import java.util.Map;
import java.util.TreeMap;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;
import org.jmonkeyengine.games.shared.world.PictureSettings;

/** What the player likes. Belongs to the computer and not to a saved game. */
public final class Options {

    public static final float LARGEST_TEXT = 1.25f;

    public float cameraSpeed = 1;
    public boolean invertY;
    /** The camera turns behind Jaime by itself. */
    public boolean cameraFollows = true;
    public float soundVolume = .9f;
    public float musicVolume = .6f;
    public Quality quality = Quality.HIGH;
    /** Own choices for single stages of the picture, see PictureSettings. */
    public Map<String, String> picture = new TreeMap<>();
    public boolean fullscreen;
    public boolean verticalSync = true;
    /** How much larger all texts are. */
    public float textScale = 1;
    public boolean highContrast;
    /** Menus and messages appear at once, without moving. */
    public boolean reducedMotion;
    /** Enemies and falls cost nothing, and the glow for abilities lasts longer. */
    public boolean gentle;

    /** Keys and buttons that the player has changed. */
    public Map<String, String> controls = new TreeMap<>();

    /** @return everything about the picture */
    public PictureSettings getPicture() {
        return PictureSettings.read(quality, picture);
    }

    public void setPicture(PictureSettings settings) {
        quality = settings.level();
        picture = settings.write();
    }

    /** Repairs values that can't be right, for example after someone edited the file. */
    void check() {
        cameraSpeed = clamp(cameraSpeed, .25f, 3, 1);
        soundVolume = clamp(soundVolume, 0, 1, .9f);
        musicVolume = clamp(musicVolume, 0, 1, .6f);
        textScale = clamp(textScale, 1, LARGEST_TEXT, 1);
        if (controls == null) {
            controls = new TreeMap<>();
        }
        if (quality == null) {
            quality = Quality.HIGH;
        }
        if (picture == null) {
            picture = new TreeMap<>();
        }
    }

    private static float clamp(float v, float min, float max, float fallback) {
        return Float.isFinite(v) ? Math.max(min, Math.min(max, v)) : fallback;
    }
}
