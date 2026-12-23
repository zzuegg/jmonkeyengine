package org.jmonkeyengine.games.jaime.worlds.mangocove;

import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.world.Level;

/** Tells a new player which button does what, once each, when Jaime comes to a place where it helps. */
final class Lessons {

    private static final float AT_FIRST = 1.5f;
    /** Time to read one, and to try it. */
    private static final float PAUSE = 7;
    private static final float NEAR = 7;
    /** Who has found so many knows how to play. */
    private static final int LANTERNS = 4;

    private record Lesson(String note, String text, BooleanSupplier fits) {
    }

    private final List<Lesson> open = new ArrayList<>();
    private final Map<String, String> notes;
    private float wait = AT_FIRST;

    Lessons(Session session) {
        notes = session.getProgress().getNotes();
        if (session.getGame().getLanternCount() >= LANTERNS) {
            return;
        }
        // the first one that fits is told first
        add("gogo", "Gogo sleeps deeply. Shake the ground beside him: jump, then press {pound} in the air",
                () -> !session.getPlayer().getAbilities().contains(Ability.CHEST_DRUM) && isNear(session, "heavysleeper"));
        add("run", "{move} to run, {look} to look around", () -> true);
        add("crab", "{whip} whips with the tail. Pick up an empty shell with {use}, and throw it the same way",
                () -> isNear(session, "crab"));
        add("jump", "{jump} to jump. Run and jump three times in a row to get higher and higher",
                () -> session.getPlayer().horizontalSpeed() > 2);
        add("fly", "Jump in a glow flower, and it throws you up. Your wings open by themselves, and {ability} folds them",
                () -> isNear(session, "glowflower"));
    }

    private void add(String name, String text, BooleanSupplier fits) {
        String note = "lesson." + name;
        if (!notes.containsKey(note)) {
            open.add(new Lesson(note, text, fits));
        }
    }

    private static boolean isNear(Session session, String kind) {
        Vector3f at = session.getPlayer().getPosition();
        for (Level.Marker marker : session.getLevel().getMarkers()) {
            if (marker.kind().equals(kind) && marker.position().distance(at) < NEAR) {
                return true;
            }
        }
        return false;
    }

    void step(Session session, float dt) {
        wait -= dt;
        if (wait > 0 || session.getSilence() < PAUSE || !session.isPlaying() || session.getPartner() != null) {
            return;
        }
        for (Lesson lesson : open) {
            if (lesson.fits.getAsBoolean()) {
                session.hint(lesson.text);
                notes.put(lesson.note, "told");
                open.remove(lesson);
                return;
            }
        }
    }
}
