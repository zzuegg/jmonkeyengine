package org.jmonkeyengine.games.jaime.save;

import org.jmonkeyengine.games.shared.world.DaylightState.Quality;

/** What the player likes. Belongs to the computer and not to a saved game. */
public final class Options {

    public float cameraSpeed = 1;
    public boolean invertY;
    /** The camera turns behind Jaime by itself. */
    public boolean cameraFollows = true;
    public float soundVolume = .9f;
    public float musicVolume = .6f;
    public Quality quality = Quality.HIGH;
    public boolean fullscreen;
    public boolean verticalSync = true;
    /** Enemies and falls cost nothing, and the glow for abilities lasts longer. */
    public boolean gentle;

    /** Repairs values that can't be right, for example after someone edited the file. */
    void check() {
        cameraSpeed = clamp(cameraSpeed, .25f, 3, 1);
        soundVolume = clamp(soundVolume, 0, 1, .9f);
        musicVolume = clamp(musicVolume, 0, 1, .6f);
        if (quality == null) {
            quality = Quality.HIGH;
        }
    }

    private static float clamp(float v, float min, float max, float fallback) {
        return Float.isFinite(v) ? Math.max(min, Math.min(max, v)) : fallback;
    }
}
