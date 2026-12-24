package org.jmonkeyengine.games.shared.world;

import com.jme3.post.technique.TechniqueCatalog;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderSlots;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * A step on the way to the finished picture that players can choose a version of. The versions are those of the
 * {@link TechniqueCatalog} that work in both games. Some of the engine do not:
 *
 * <ul>
 *   <li>Reflections and soft skin need deferred lighting, which leaves and fur of the games do not have.</li>
 *   <li>Ray traced occlusion also darkens sunlight here.</li>
 *   <li>An exposure that is set by hand is the same as none.</li>
 *   <li>Upscaling alone leaves edges rough, and local tone mapping turns the bright skies gray.</li>
 * </ul>
 */
public enum PictureStage {

    /** How many pixels are drawn before the picture is scaled up. */
    SIZE("Resolution", "Fewer pixels are much faster. Anti-aliasing scales the picture up again.", null),
    OCCLUSION("Ambient occlusion", "Shade in corners, and where things touch each other.", RenderSlots.AMBIENT_OCCLUSION, "Ray traced"),
    BOUNCED_LIGHT("Bounced light", "Light that comes back from walls and the ground. Light probes also know what is out of sight.",
            RenderSlots.GLOBAL_ILLUMINATION),
    HAZE("Haze", "Thin haze in the distance, with beams of sunlight.", RenderSlots.VOLUMETRICS),
    EDGES("Anti-aliasing", "Smooth edges. Temporal is the calmest. The others are faster and leave nothing behind what moves.",
            RenderSlots.ANTI_ALIASING, "Upscaling only"),
    FOCUS("Depth of field", "Only what the camera looks at is sharp.", RenderSlots.DEPTH_OF_FIELD),
    MOTION("Motion blur", "Streaks behind everything that is fast.", RenderSlots.MOTION_BLUR),
    EXPOSURE("Exposure", "Dark places get a little brighter, and bright ones darker.", RenderSlots.EXPOSURE, "Camera"),
    GLOW("Glow", "A shine around everything bright.", RenderSlots.BLOOM),
    FLARES("Lens flares", "Colored disks when the camera looks at something very bright.", RenderSlots.LENS_FLARES),
    COLORS("Colors", "How the brightness of the world becomes colors on the screen.", RenderSlots.TONE_MAPPING, "AgX, local"),
    SHARPENING("Sharpening", "Makes a soft picture crisper.", RenderSlots.SHARPENING),
    FILM("Film look", "Dark corners of the picture, colored edges and grain.", RenderSlots.LENS_EFFECTS);

    /** The version that leaves a stage out. */
    public static final String OFF = "Off";
    /** The versions of {@link #SIZE}. */
    public static final String HALF = "Half";
    public static final String TWO_THIRDS = "Two thirds";
    public static final String FULL = "Full";

    private static final TechniqueCatalog CATALOG = new TechniqueCatalog();

    private final String label;
    private final String description;
    private final RenderSlot slot;
    private final Set<String> unsuitable;

    PictureStage(String label, String description, RenderSlot slot, String... unsuitable) {
        this.label = label;
        this.description = description;
        this.slot = slot;
        this.unsuitable = Set.of(unsuitable);
    }

    /** @return the name for players */
    public String label() {
        return label;
    }

    /** @return a sentence for players about what it does */
    public String description() {
        return description;
    }

    /** @return where its technique goes, or null for {@link #SIZE} */
    public RenderSlot slot() {
        return slot;
    }

    /** @return the names of all versions, from the fewest pixels or {@link #OFF} on */
    public List<String> versions() {
        if (slot == null) {
            return new ArrayList<>(List.of(HALF, TWO_THIRDS, FULL));
        }
        List<String> names = new ArrayList<>();
        // Without a curve, everything bright would be plain white.
        if (this != COLORS) {
            names.add(OFF);
        }
        for (TechniqueCatalog.Choice choice : CATALOG.getChoices(slot)) {
            if (!unsuitable.contains(choice.getName())) {
                names.add(choice.getName());
            }
        }
        return names;
    }

    /**
     * Returns the versions that a computer can draw.
     *
     * @param renderer tells what works, or null for all versions
     */
    public List<String> versions(Renderer renderer) {
        List<String> names = versions();
        names.removeIf(name -> renderer != null && find(name) != null && !find(name).isSupported(renderer));
        return names;
    }

    /** @return whether the version looks different with another quality */
    public boolean hasQuality(String version) {
        return switch (this) {
            case SIZE, EXPOSURE, COLORS -> false;
            default -> !version.equals(OFF);
        };
    }

    /** @return how to make the technique, or null if there is none */
    TechniqueCatalog.Choice find(String version) {
        return slot == null ? null : CATALOG.find(slot, version);
    }

    /** @return the stage with a name, or null */
    static PictureStage of(String name) {
        return Arrays.stream(values()).filter(stage -> stage.name().equals(name)).findAny().orElse(null);
    }
}
