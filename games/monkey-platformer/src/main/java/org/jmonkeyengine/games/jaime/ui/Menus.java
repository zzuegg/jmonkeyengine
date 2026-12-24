package org.jmonkeyengine.games.jaime.ui;

import com.jme3.scene.Spatial;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.RadioGroup;
import com.jme3.ui.widget.Slider;
import com.jme3.ui.widget.Switch;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jmonkeyengine.games.jaime.GameFlow;
import org.jmonkeyengine.games.jaime.input.Action;
import org.jmonkeyengine.games.jaime.input.Controls;
import org.jmonkeyengine.games.jaime.save.Options;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.save.Storage;
import org.jmonkeyengine.games.jaime.worlds.World;
import org.jmonkeyengine.games.jaime.worlds.harbor.Story;
import org.jmonkeyengine.games.shared.controls.ControlsTable;
import org.jmonkeyengine.games.shared.picture.PictureTable;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;
import org.jmonkeyengine.games.shared.world.PictureSettings;
import org.jmonkeyengine.games.shared.world.WorldGraph;

/** All menus of the game. One page is open at a time, and gets all input. Mouse, keys and gamepads all work. */
public final class Menus {

    /** How many worlds stand side by side in the menu. */
    private static final int IN_A_ROW = 4;
    private static final float LARGE_TEXT = 1.12f;

    private final GameUi ui;
    private final GameFlow flow;
    private final Controls controls;
    private UiElement page;
    private Label story;
    private UiElement finale;
    private Label result;
    private List<Runnable> names = new ArrayList<>();          // write the names of buttons on the open page
    private List<Runnable> nextNames = new ArrayList<>();      // the same for a page that is being made
    private boolean shownPad;

    public Menus(GameUi ui, GameFlow flow, Controls controls) {
        this.ui = ui;
        this.flow = flow;
        this.controls = controls;
    }

    // --------------------------------------------------------------- pages

    public void title() {
        UiElement logo = new UiElement().addClass("logo").add(new Label("Jaime").addClass("jaime"),
                new Label("and the Lost Lanterns").addClass("rest"));
        Button play = button("Play", this::slots).asPrimary();
        open("side", null, play, logo, new UiElement().addClass("buttons").add(play,
                button("Options", () -> options(this::title)), button("Controls", () -> controls(this::title)),
                button("Quit", flow::quit)), keys(false));
    }

    private void slots() {
        UiElement cards = new UiElement().addClass("cards");
        UiElement first = null;
        for (int i = 0; i < Storage.SLOTS; i++) {
            int slot = i;
            Progress progress = flow.getStorage().loadProgress(slot);
            UiElement card = card(() -> flow.play(slot)).add(new Label("Game " + (slot + 1)).addClass("name"));
            if (progress == null) {
                card.add(new Label("New").addClass("row"), new Label("Start from the beginning").addClass("motto"));
            } else {
                World world = progress.getLastWorld() == null ? null : World.of(progress.getLastWorld());
                card.add(lanterns(Integer.toString(progress.getLanternCount())),
                        new Label((world == null ? "" : world.getTitle() + ", ") + time(progress.getSeconds())).addClass("motto"));
            }
            UiElement column = new UiElement().addClass("column").add(card);
            if (progress != null) {
                column.add(button("Erase", () -> erase(slot)).addClass("small").css("align-self: center"));
            }
            cards.add(column);
            first = first == null ? card : first;
        }
        open("shaded", this::title, first, panel("Which game?", cards, button("Back", this::title)), keys());
    }

    private void erase(int slot) {
        Button keep = button("Keep it", this::slots).asPrimary();
        open("shaded", this::slots, keep, panel("Erase game " + (slot + 1) + "?",
                new Label("All its lanterns go dark again.").css("align-self: center"),
                new UiElement().addClass("buttons").css("align-self: center").add(keep, button("Erase", () -> {
                    flow.getStorage().erase(slot);
                    slots();
                }))), keys());
    }

    /** @param back what to do when the player chooses no world */
    public void worlds(Progress progress, Runnable back) {
        UiElement map = new UiElement().addClass("map");
        UiElement cards = null;
        int count = 0;
        UiElement first = null;
        for (World world : flow.getWorlds()) {
            if (world.isSecret()) {
                continue;
            }
            Progress.World found = progress.getWorld(world.getLevel());
            boolean enough = progress.getLanternCount() >= world.getLanterns(flow.getWorlds());
            boolean open = enough && world.isOnMap(progress, flow.getWorlds());
            UiElement card = card(() -> flow.visit(world)).add(new Label(world.getTitle()).addClass("name"));
            if (open) {
                int all = found.getLanternsInWorld();
                card.add(lanterns(found.getLanterns().size() + (all > 0 ? "/" + all : "")), new Label(world.getMotto()).addClass("motto"));
            } else if (enough) {
                card.add(new Label("Visit Lantern Harbor first").addClass("motto"));
                card.setEnabled(false);
            } else {
                card.add(lanterns(Integer.toString(world.getLanterns(flow.getWorlds()))), new Label("to open it").addClass("motto"));
                card.setEnabled(false);
            }
            if (count++ % IN_A_ROW == 0) {
                cards = new UiElement().addClass("cards");
                map.add(cards);
            }
            cards.add(card);
            first = first == null || world.getLevel().equals(progress.getLastWorld()) ? card : first;
        }
        open("shaded", back, first, panel("Where to?", map, button("Back", back).addClass("short")), keys());
    }

    public void pause() {
        Button resume = button("Continue", flow::resume).asPrimary();
        UiElement buttons = new UiElement().addClass("buttons").add(resume, button("Back to the last torch", flow::returnToCheckpoint));
        if (flow.getWorlds().size() > 1 && flow.getProgress() != null) {
            buttons.add(button("Other worlds", () -> worlds(flow.getProgress(), this::pause)));
        }
        buttons.add(button("Options", () -> options(this::pause)), button("Controls", () -> controls(this::pause)),
                button("Save and go to the title", flow::title));
        open("shaded", flow::resume, resume, panel("Pause", buttons), keys());
    }

    /** Asks what to do after the game could not be saved. */
    public void unsaved() {
        Button again = button("Try again", flow::title).asPrimary();
        open("shaded", this::pause, again, panel("Not saved!",
                new Label("The file can't be written. Is the disk full?").css("align-self: center"),
                new UiElement().addClass("buttons").css("align-self: center").add(again, button("Keep playing", flow::resume),
                        button("Leave without saving", flow::showTitle))), keys());
    }

    /** The texts of a story, and a way out of it. */
    public void story(String button, Runnable done) {
        story = new Label("");
        result = new Label("");
        finale = new UiElement().addClass("finale").add(new Label("The End").addClass("end"), result.addClass("result"),
                new Label("Thank you for playing!").addClass("thanks"), new Label("Made with jMonkeyEngine").addClass("engine"));
        Button on = button(button, done);
        open("story", null, on, story.addClass("told"), finale, on.addClass("small", "on"));
    }

    /** Shows what a story tells right now. */
    public void tell(Story now) {
        if (story == null) {
            return;
        }
        String text = now.getText();
        story.setShown(text != null);
        finale.setShown(text == null);
        if (text != null && !text.equals(story.getText())) {
            story.setText(text);
        }
        if (text == null && result.getText().isEmpty()) {
            result.setText(now.getResult());
        }
        (text == null ? finale : story).set(Styles.OPACITY, now.getTextStrength());
    }

    private void options(Runnable back) {
        Options o = flow.getOptions();
        Runnable done = keeping(back);
        Slider sound = slider(o.soundVolume, 0, 1, .05f, v -> o.soundVolume = v);
        UiElement pictures = new UiElement().addClass("both");
        if (WorldGraph.isSupported(flow.getApplication().getRenderer())) {
            pictures.add(button("Details", () -> picture(() -> options(back))).addClass("small"));
        }
        // Another level starts without the changes to the one before.
        pictures.add(choice(o.quality, v -> o.setPicture(new PictureSettings(v))));
        UiElement list = new UiElement().addClass("options").add(
                option("Sounds", sound),
                option("Music", slider(o.musicVolume, 0, 1, .05f, v -> o.musicVolume = v)),
                option("Camera speed", slider(o.cameraSpeed, .3f, 2.5f, .1f, v -> o.cameraSpeed = v)),
                option("Camera up and down reversed", toggle(o.invertY, v -> o.invertY = v)),
                option("Picture", pictures),
                option("Whole screen", toggle(o.fullscreen, v -> o.fullscreen = v)),
                option("Wait for the screen (no tearing)", toggle(o.verticalSync, v -> o.verticalSync = v)));
        UiElement pair = new UiElement().addClass("pair").add(
                button("Easier to see and play", () -> help(() -> options(back))), button("Done", done));
        open("shaded", done, sound, panel("Options", list, pair), keys());
    }

    /** Every step on the way to the picture. */
    private void picture(Runnable back) {
        Options o = flow.getOptions();
        Runnable done = keeping(back);
        PictureTable table = new PictureTable(flow.getApplication().getRenderer(), o.getPicture(), settings -> {
            o.setPicture(settings);
            flow.applyOptions();
        });
        open("shaded", done, table.first(), panel("Picture in detail", table, new UiElement().addClass("pair").add(
                button("Done", done).asPrimary(), button("Reset all", table::reset))).addClass("tall"), keys());
    }

    /** Options for players who see, react or feel motion differently. */
    private void help(Runnable back) {
        Options o = flow.getOptions();
        Runnable done = keeping(back);
        RadioGroup<Float> texts = new RadioGroup<>(o.textScale);
        texts.option(1f, "Normal").option(LARGE_TEXT, "Large").option(Options.LARGEST_TEXT, "Largest");
        texts.onChange(v -> {
            o.textScale = v;
            flow.applyOptions();
        });
        UiElement list = new UiElement().addClass("options").add(
                option("Texts", texts.addClass("segmented")),
                option("Strong contrast", toggle(o.highContrast, v -> o.highContrast = v)),
                option("Less motion in menus", toggle(o.reducedMotion, v -> o.reducedMotion = v)),
                option("Camera follows Jaime", toggle(o.cameraFollows, v -> o.cameraFollows = v)),
                option("Gentle mode: hits cost nothing", toggle(o.gentle, v -> o.gentle = v)));
        Button close = button("Done", done).asPrimary();
        open("shaded", done, close, panel("Easier to see and play", list, close), keys());
    }

    private Runnable keeping(Runnable back) {
        return () -> {
            flow.keepOptions();
            back.run();
        };
    }

    private void controls(Runnable back) {
        ControlsTable<Action> table = new ControlsTable<>(flow.getApplication().getInputManager(), controls.getPlayer(),
                "Choose a key or button to change it. Escape and Start always pause.", () -> {
                    flow.keepControls();
                    flow.click();
                    writeNames();
                });
        Button done = button("Back", back).asPrimary();
        Button reset = button("Reset all", table::reset);
        UiElement tips = new UiElement().add(
                tip(() -> "Look around with the " + controls.nameOfLook() + (controls.isGamepad() ? "." : ", and turn its wheel to come closer.")),
                tip(() -> "Long jump: run, " + name(Action.CROUCH) + ", " + name(Action.JUMP) + ". High jump: stand, "
                        + name(Action.CROUCH) + ", " + name(Action.JUMP) + "."));
        open("shaded", back, done, panel("Controls", table, tips, new UiElement().addClass("pair").add(done, reset)).addClass("tall"), keys());
    }

    private String name(Action action) {
        return controls.nameOf(action);
    }

    private Label tip(Supplier<String> text) {
        Label label = new Label(text.get());
        nextNames.add(() -> label.setText(text.get()));
        label.addClass("tip");
        return label;
    }

    // --------------------------------------------------------------- parts

    private static final class Button extends com.jme3.ui.widget.Button {
        Button(String text) {
            super(text);
        }

        Button asPrimary() {
            addClass("primary");
            return this;
        }
    }

    private Button button(String text, Runnable action) {
        Button b = new Button(text);
        b.onClick(e -> {
            flow.click();
            action.run();
        });
        return b;
    }

    private UiElement card(Runnable action) {
        UiElement card = new UiElement().addClass("card");
        card.getInteraction().setFocusable(true);
        return card.onClick(e -> {
            if (card.isEnabled()) {
                flow.click();
                action.run();
            }
        });
    }

    private static UiElement lanterns(String count) {
        return new UiElement().addClass("row").add(new UiElement().addClass("lantern"), new Label(count));
    }

    private static UiElement panel(String heading, UiElement... parts) {
        return new UiElement().addClass("panel").add(new Label(heading).addClass("heading")).add(parts);
    }

    private static UiElement option(String text, UiElement value) {
        return new UiElement().addClass("option").add(new Label(text), value);
    }

    private Slider slider(float value, float min, float max, float step, Consumer<Float> to) {
        Slider slider = new Slider(min, max, step, value);
        slider.onChange(v -> {
            to.accept(v);
            flow.applyOptions();
        });
        return slider;
    }

    private Switch toggle(boolean value, Consumer<Boolean> to) {
        Switch toggle = new Switch("", value);
        toggle.onChange(v -> {
            to.accept(v);
            flow.applyOptions();
        });
        return toggle;
    }

    private static UiElement choice(Quality value, Consumer<Quality> to) {
        RadioGroup<Quality> group = new RadioGroup<>(value);
        group.option(Quality.LOW, "Fast").option(Quality.MEDIUM, "Good").option(Quality.HIGH, "Best")
                .option(Quality.ULTRA, "Ultra");
        group.onChange(to);
        return group.addClass("segmented");
    }

    /** Tells which buttons work here. */
    private UiElement keys() {
        return keys(true);
    }

    private UiElement keys(boolean back) {
        UiElement keys = new UiElement().addClass("keys").add(key("Enter  Choose", "A  Choose"));
        return back ? keys.add(key("Esc  Back", "B  Back")) : keys;
    }

    /** A text about a button, which changes when the player takes the other device. */
    private Label key(String keyboard, String pad) {
        Label label = new Label(controls.isGamepad() ? pad : keyboard);
        nextNames.add(() -> label.setText(controls.isGamepad() ? pad : keyboard));
        return label;
    }

    /** Has to be called for every picture. */
    public void update() {
        if (controls.isGamepad() != shownPad) {
            shownPad = controls.isGamepad();
            writeNames();
        }
    }

    private void writeNames() {
        names.forEach(Runnable::run);
    }

    private static String time(double seconds) {
        int minutes = (int) (seconds / 60);
        return minutes < 60 ? minutes + " min" : minutes / 60 + " h " + minutes % 60 + " min";
    }

    // --------------------------------------------------------- opening them

    private void open(String kind, Runnable back, UiElement first, UiElement... parts) {
        close();
        names = nextNames;
        nextNames = new ArrayList<>();
        page = new UiElement().addClass("page", kind).add(parts);
        ui.getScreen().add(page);
        UiInput input = ui.getInput();
        input.addModal(page, back == null ? () -> { } : () -> {
            flow.click();
            back.run();
        });
        input.setFocus((Spatial) first, true);
    }

    /** Closes the open page, if there is one. */
    public void close() {
        if (page != null) {
            ui.getInput().removeModal(page);
            page.removeFromParent();
            page = null;
            story = null;
        }
    }

    public boolean isOpen() {
        return page != null;
    }
}
