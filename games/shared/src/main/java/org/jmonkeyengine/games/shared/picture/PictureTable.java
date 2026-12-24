package org.jmonkeyengine.games.shared.picture;

import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.widget.Label;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.games.shared.world.PictureSettings;
import org.jmonkeyengine.games.shared.world.PictureStage;

/**
 * Lets the player choose the version and the quality of each step on the way to the finished picture. Only shows what
 * works on this computer.
 *
 * <p>Style sheets call it ".picture", with lines ".stage" that have a ".what" and two steppers ".version" and ".quality".
 * Lines are ".own" where the player has chosen something else than the level. The line ".note" below tells what a stage is.
 */
public final class PictureTable extends UiElement {

    private static final String ADVICE = "Choose a line to change it. Another level on the page before resets all.";

    private final Consumer<PictureSettings> changed;
    private final List<Line> lines = new ArrayList<>();
    private final Label note = new Label(ADVICE);
    private PictureSettings settings;

    /** Everything about one stage. */
    private final class Line extends UiElement {
        private final PictureStage stage;
        private final Stepper<String> version;
        private final Stepper<Quality> quality;

        private Line(PictureStage stage, List<String> versions) {
            this.stage = stage;
            PictureSettings.Choice choice = settings.get(stage);
            version = new Stepper<>(versions, choice.version(), text -> text);
            quality = new Stepper<>(List.of(Quality.values()), choice.quality(), PictureTable::nameOf);
            version.onChange(value -> choose(stage, new PictureSettings.Choice(value, settings.get(stage).quality())));
            quality.onChange(value -> choose(stage, new PictureSettings.Choice(settings.get(stage).version(), value)));
            version.on(EventType.FOCUS, event -> note.setText(stage.description()));
            quality.on(EventType.FOCUS, event -> note.setText(stage.description()));
            addClass("stage");
            add(new Label(stage.label()).addClass("what"), version.addClass("version"), quality.addClass("quality"));
            quality.getInteraction().setSpokenName(stage.label() + ", quality");
        }

        private void show() {
            PictureSettings.Choice choice = settings.get(stage);
            version.setValue(choice.version());
            quality.setValue(choice.quality());
            // Keeps its place, so that the columns stay where they are.
            boolean hasQuality = stage.hasQuality(choice.version());
            quality.setEnabled(hasQuality);
            quality.setState("none", !hasQuality);
            setState("own", settings.isOwn(stage));
        }
    }

    /**
     * Creates the table.
     *
     * @param renderer tells what works on this computer, or null to show everything
     * @param settings what is chosen now
     * @param changed gets the settings after each change, to use and save them
     */
    public PictureTable(Renderer renderer, PictureSettings settings, Consumer<PictureSettings> changed) {
        this.settings = settings;
        this.changed = changed;
        addClass("picture");
        for (PictureStage stage : PictureStage.values()) {
            Line line = new Line(stage, stage.versions(renderer));
            lines.add(line);
            add(line);
        }
        add(note.addClass("note"));
        showAll();
    }

    /** @return the first thing to change, to begin there */
    public UiElement first() {
        return lines.get(0).version;
    }

    /** Calls something each time that something else gets the focus, for a sound. */
    public void onMove(Runnable action) {
        for (Line line : lines) {
            line.version.on(EventType.FOCUS, event -> action.run());
            line.quality.on(EventType.FOCUS, event -> action.run());
        }
    }

    /** Gives every stage what the level has. */
    public void reset() {
        settings = new PictureSettings(settings.level());
        showAll();
        note.setText("Everything is as the level has it.");
        changed.accept(settings);
    }

    private void choose(PictureStage stage, PictureSettings.Choice choice) {
        settings = settings.with(stage, choice);
        showAll();
        changed.accept(settings);
    }

    private void showAll() {
        lines.forEach(Line::show);
    }

    private static String nameOf(Quality quality) {
        return switch (quality) {
            case LOW -> "Low";
            case MEDIUM -> "Medium";
            case HIGH -> "High";
            case ULTRA -> "Ultra";
        };
    }
}
