package org.jmonkeyengine.games.jaime.worlds.maestro;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;

/** One note of a phrase: what to do, on which beat, and at which place on the stage. */
final class Note {

    /** What answers a note. Each has its own color and its own symbol. */
    enum Kind {
        JUMP(new ColorRGBA(1, .76f, .18f, 1)), POUND(new ColorRGBA(1, .30f, .26f, 1)), DRUM(new ColorRGBA(.25f, .85f, .95f, 1));

        final ColorRGBA color;

        Kind(ColorRGBA color) {
            this.color = color;
        }
    }

    /** How it was answered. */
    enum Result { OPEN, RIGHT, WRONG }

    final Kind kind;
    /** Half beats after the start of the phrase. */
    final int half;
    final Vector3f place = new Vector3f();
    Result result = Result.OPEN;
    /** The step in which it wants its answer. */
    int due;

    private Note(Kind kind, int half) {
        this.kind = kind;
        this.half = half;
    }

    /** Reads a phrase such as "J0 P3 D5.5": the kind, and the beat from 0 to 7. */
    static List<Note> phrase(String text) {
        List<Note> notes = new ArrayList<>();
        for (String word : text.split(" ")) {
            Kind kind = switch (word.charAt(0)) {
                case 'J' -> Kind.JUMP;
                case 'P' -> Kind.POUND;
                default -> Kind.DRUM;
            };
            notes.add(new Note(kind, Math.round(Float.parseFloat(word.substring(1)) * 2)));
        }
        return notes;
    }
}
