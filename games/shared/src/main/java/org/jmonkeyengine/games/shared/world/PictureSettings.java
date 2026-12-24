package org.jmonkeyengine.games.shared.world;

import com.jme3.renderer.framegraph.Quality;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * How the player wants the picture: a level for everything, and choices of their own for single stages. A choice that is
 * the same as that of the level is not kept, so that it follows when a new version of the game changes the level.
 */
public final class PictureSettings {

    /**
     * What a stage does.
     *
     * @param version one of {@link PictureStage#versions()}
     * @param quality how much time it may take
     */
    public record Choice(String version, Quality quality) {

        public Choice {
            Objects.requireNonNull(version);
            Objects.requireNonNull(quality);
        }

        public boolean isOff() {
            return version.equals(PictureStage.OFF);
        }
    }

    private static final String SEPARATOR = ", quality ";

    private final DaylightState.Quality level;
    private final Map<PictureStage, Choice> own = new EnumMap<>(PictureStage.class);

    public PictureSettings(DaylightState.Quality level) {
        this.level = Objects.requireNonNull(level);
    }

    /** @return the level for everything that the player has not chosen */
    public DaylightState.Quality level() {
        return level;
    }

    /** @return what a stage does */
    public Choice get(PictureStage stage) {
        Choice choice = own.get(stage);
        return choice == null ? ofLevel(level, stage) : choice;
    }

    /** @return whether the player has chosen something else than the level has */
    public boolean isOwn(PictureStage stage) {
        return own.containsKey(stage);
    }

    /** @return whether the player has chosen anything else than the level has */
    public boolean hasOwn() {
        return !own.isEmpty();
    }

    /** @return the same, with another choice for one stage */
    public PictureSettings with(PictureStage stage, Choice choice) {
        PictureSettings result = withLevel(level);
        Choice usual = ofLevel(level, stage);
        boolean isUsual = choice.version().equals(usual.version())
                && (choice.quality() == usual.quality() || !stage.hasQuality(choice.version()));
        if (isUsual) {
            result.own.remove(stage);
        } else {
            result.own.put(stage, choice);
        }
        return result;
    }

    /** @return the same own choices on top of another level */
    public PictureSettings withLevel(DaylightState.Quality other) {
        PictureSettings result = new PictureSettings(other);
        result.own.putAll(own);
        return result;
    }

    /** @return the own choices, to be saved */
    public Map<String, String> write() {
        Map<String, String> result = new TreeMap<>();
        own.forEach((stage, choice) -> result.put(stage.name(), choice.version() + SEPARATOR + choice.quality()));
        return result;
    }

    /**
     * Reads what was saved. Choices that this version of the game does not know are left out.
     *
     * @param level the level
     * @param saved the own choices, from {@link #write()}
     */
    public static PictureSettings read(DaylightState.Quality level, Map<String, String> saved) {
        PictureSettings result = new PictureSettings(level);
        for (Map.Entry<String, String> entry : saved.entrySet()) {
            PictureStage stage = PictureStage.of(entry.getKey());
            Choice choice = readChoice(entry.getValue());
            if (stage != null && choice != null && stage.versions().contains(choice.version())) {
                result = result.with(stage, choice);
            }
        }
        return result;
    }

    private static Choice readChoice(String text) {
        int end = text == null ? -1 : text.lastIndexOf(SEPARATOR);
        if (end < 0) {
            return null;
        }
        try {
            return new Choice(text.substring(0, end), Quality.valueOf(text.substring(end + SEPARATOR.length())));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** What the levels do. HIGH is the look that the art was made for. */
    private static Choice ofLevel(DaylightState.Quality level, PictureStage stage) {
        boolean isHigh = level.compareTo(DaylightState.Quality.HIGH) >= 0;
        if (level == DaylightState.Quality.LOW) {
            // The fastest that still looks like the other levels. Half of the pixels are too few for fast movement.
            return switch (stage) {
                case OCCLUSION -> new Choice("Fast", Quality.LOW);
                case EDGES -> new Choice("Temporal", Quality.LOW);
                case EXPOSURE -> medium("Average");
                case GLOW -> new Choice("Soft", Quality.LOW);
                default -> ofLevel(DaylightState.Quality.MEDIUM, stage);
            };
        }
        return switch (stage) {
            case SIZE -> medium(isHigh ? PictureStage.FULL : PictureStage.TWO_THIRDS);
            case OCCLUSION -> new Choice("Ground truth", isHigh ? Quality.HIGH : Quality.LOW);
            case BOUNCED_LIGHT -> medium(level == DaylightState.Quality.ULTRA ? "Light probes" : PictureStage.OFF);
            case EDGES -> medium("Temporal");
            case EXPOSURE -> medium("Automatic");
            case GLOW -> medium("Soft");
            case COLORS -> medium("Neutral");
            case HAZE, FOCUS, MOTION, FLARES, SHARPENING, FILM -> medium(PictureStage.OFF);
        };
    }

    private static Choice medium(String version) {
        return new Choice(version, Quality.MEDIUM);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PictureSettings settings && level == settings.level && own.equals(settings.own);
    }

    @Override
    public int hashCode() {
        return Objects.hash(level, own);
    }

    @Override
    public String toString() {
        return level + (own.isEmpty() ? "" : " " + write());
    }
}
