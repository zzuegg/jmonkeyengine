package monkeykart.app;

import com.jme3.math.Vector4f;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;

/** How several players share one window. */
final class SplitScreen {

    /** The most players at one computer. */
    static final int MOST = 4;

    private SplitScreen() {
    }

    /**
     * Returns the part of the window that belongs to a player. Two get wide halves, four get quarters, and with three the
     * last one has the lower half.
     *
     * @param player from 0
     * @return left, bottom, width and height, from 0 to 1
     */
    static Vector4f part(int player, int players) {
        if (players == 1) {
            return new Vector4f(0f, 0f, 1f, 1f);
        }
        if (players == 2) {
            return new Vector4f(0f, player == 0 ? 0.5f : 0f, 1f, 0.5f);
        }
        if (players == 3 && player == 2) {
            return new Vector4f(0f, 0f, 1f, 0.5f);
        }
        return new Vector4f(player % 2 * 0.5f, player < 2 ? 0.5f : 0f, 0.5f, 0.5f);
    }

    /** @return how large signs and words are, compared to those of a player alone */
    static float signSize(int players) {
        return players == 1 ? 1f : players == 2 ? 0.72f : 0.62f;
    }

    /** @return the quality for each of several pictures, which together take as long as they have to */
    static Quality affordable(Quality wanted, int players) {
        Quality most = players == 1 ? Quality.ULTRA : players == 2 ? Quality.HIGH : Quality.MEDIUM;
        return wanted.compareTo(most) > 0 ? most : wanted;
    }
}
