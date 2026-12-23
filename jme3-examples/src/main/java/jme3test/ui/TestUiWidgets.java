/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package jme3test.ui;

import com.jme3.app.SimpleApplication;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.ui.Narrator;
import com.jme3.ui.Speech;
import com.jme3.ui.SystemSpeech;
import com.jme3.ui.UiContext;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.UiState;
import com.jme3.ui.chart.Chart;
import com.jme3.ui.chart.PerformancePanel;
import com.jme3.ui.chart.PieChart;
import com.jme3.ui.chart.Series;
import com.jme3.ui.event.UiAction;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.CheckBox;
import com.jme3.ui.widget.ColorPicker;
import com.jme3.ui.widget.DateTimeField;
import com.jme3.ui.widget.Dropdown;
import com.jme3.ui.widget.Icon;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.ListView;
import com.jme3.ui.widget.Menu;
import com.jme3.ui.widget.MenuBar;
import com.jme3.ui.widget.NumberField;
import com.jme3.ui.widget.ProgressBar;
import com.jme3.ui.widget.RadioGroup;
import com.jme3.ui.widget.Slider;
import com.jme3.ui.widget.Switch;
import com.jme3.ui.widget.TabPane;
import com.jme3.ui.widget.Table;
import com.jme3.ui.widget.TextArea;
import com.jme3.ui.widget.TextField;
import com.jme3.ui.widget.Tooltip;
import com.jme3.ui.widget.Window;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Shows all widgets and charts with the default style.
 */
public class TestUiWidgets extends SimpleApplication {

    private static final int NUM_ITEMS = 1_000_000;

    private Series live;
    private float height;

    /**
     * Starts the example.
     *
     * @param args not used
     */
    public static void main(String[] args) {
        new TestUiWidgets().start();
    }

    @Override
    public void simpleInitApp() {
        flyCam.setEnabled(false);
        setDisplayStatView(false);
        setDisplayFps(false);
        stateManager.attach(new UiState() {
            @Override
            protected void onEnable() {
                super.onEnable();
                if (live == null) {
                    fill(getScreen());
                }
            }
        });
    }

    private void fill(UiRoot screen) {
        screen.css("background: var(--background)");
        TabPane tabs = new TabPane()
                .tab("Controls", controls(screen))
                .tab("Lists", lists())
                .tab("Charts", charts())
                .tab("Accessibility", accessibility(screen.getContext()));
        tabs.css("flex: 1");
        screen.add(menus(screen), tabs);
    }

    private UiElement card(String title, UiElement... content) {
        return new UiElement().addClass("card").css("gap: 12px; flex: 1")
                .add(new Label(title).addClass("title")).add(content);
    }

    private MenuBar menus(UiRoot screen) {
        Menu file = new Menu()
                .add(new UiAction("New", () -> { }).shortcut("ctrl+n"))
                .add(new UiAction("Open\u2026", () -> { }).shortcut("ctrl+o"))
                .addMenu("Export", new Menu().add("glTF", () -> { }).add("j3o", () -> { }))
                .addSeparator()
                .add("Quit", this::stop);
        Menu view = new Menu()
                .add("Larger", () -> zoom(1.1f))
                .add("Smaller", () -> zoom(1 / 1.1f));
        Menu help = new Menu().add("About", () -> {
            Window about = new Window("About");
            Button close = new Button("Close");
            close.onClick(e -> about.close());
            about.getContent().add(new Label("All of this is drawn with a few draw calls."), close);
            about.openModal(screen);
        });
        return new MenuBar().addMenu("File", file).addMenu("View", view).addMenu("Help", help);
    }

    private void zoom(float factor) {
        UiState ui = stateManager.getState(UiState.class);
        ui.setScale(FastMath.clamp(ui.getScale() * factor, 0.5f, 3));
    }

    // ------------------------------------------------------------ controls

    private UiElement controls(UiRoot screen) {
        CheckBox off = new CheckBox("Not available", true);
        off.setEnabled(false);
        ProgressBar loading = new ProgressBar(0);
        loading.setBusy(true);
        UiElement choices = card("Choices",
                new CheckBox("Vertical sync", true), new CheckBox("Motion blur", false), off,
                new Switch("Subtitles", true),
                new RadioGroup<>(1).option(0, "Low").option(1, "Medium").option(2, "High"),
                new RadioGroup<>("move").option("move", "Move").option("rotate", "Rotate").option("scale", "Scale")
                        .addClass("segmented"),
                new Dropdown<>(List.of("Nearest", "Bilinear", "Trilinear"), "Trilinear", s -> s),
                new Slider(0, 1, 0.6f), new ProgressBar(0.4f), loading);

        Button hint = new Button("Point here");
        Tooltip.attach(hint, "Explains what a button does, in a few words.");
        UiElement buttons = new UiElement().addClass("row").css("flex-wrap: wrap").add(
                new Button("Default"), new Button("Primary").addClass("primary"),
                new Button("Danger").addClass("danger"), new Button("Quiet").addClass("quiet"), hint);
        UiElement icons = new UiElement().addClass("row").css("flex-wrap: wrap; font-size: 22px");
        for (String name : "play pause stop undo redo save folder cube light camera eye lock search trash".split(" ")) {
            icons.add(new Icon(name));
        }
        UiElement text = card("Text", buttons, icons,
                new TextField("").setPlaceholder("Search\u2026"),
                new TextField("secret").setPassword(true),
                new UiElement().css("display: grid; grid-columns: 1fr 1fr 1fr; gap: 6px").add(
                        new NumberField(1.25).setPrefix("X").addClass("x"),
                        new NumberField(-20).setPrefix("Y").addClass("y"),
                        new NumberField(0.5).setPrefix("Z").addClass("z")),
                new TextArea("Several lines of text, with selection, undo and scrolling.\n\n"
                        + "Long lines wrap at the edge of the area.").css("flex: 1; min-height: 80px"));

        ColorPicker picker = new ColorPicker(new ColorRGBA(0.3f, 0.7f, 0.4f, 1));
        return new UiElement().css("flex-direction: row; gap: 16px; padding: 16px; align-items: start")
                .add(choices, text, new UiElement().css("gap: 16px")
                        .add(card("Color", picker).css("flex: none"),
                                card("Date and time", new DateTimeField(LocalDateTime.now())).css("flex: none")));
    }

    // ------------------------------------------------------- accessibility

    private UiElement accessibility(UiContext context) {
        Slider size = new Slider(1, 2, 0.1f, 1);
        size.onChange(context::setTextScale);
        Switch contrast = new Switch("High contrast", false);
        contrast.onChange(context::setHighContrast);
        Switch motion = new Switch("Less motion", false);
        motion.onChange(context::setReducedMotion);
        Label spoken = new Label("Nothing yet");
        SystemSpeech voice = new SystemSpeech();
        Narrator narrator =
                new Narrator(
                        new Speech() {
                            @Override
                            public void speak(String text, boolean interrupt) {
                                spoken.setText(text);
                                voice.speak(text, interrupt);
                            }

                            @Override
                            public void stop() {
                                voice.stop();
                            }
                        });
        Switch speaking = new Switch("Narrator", false);
        speaking.onChange(on -> context.setNarrator(on ? narrator : null));
        return new UiElement()
                .css("flex-direction: row; gap: 16px; padding: 16px; align-items: start")
                .add(
                        card(
                                "Settings",
                                new Label("Size of texts"),
                                size,
                                contrast,
                                motion,
                                speaking),
                        card("Spoken last", spoken));
    }

    // --------------------------------------------------------------- lists

    private UiElement lists() {
        List<Integer> numbers = IntStream.range(0, NUM_ITEMS).boxed().collect(Collectors.toList());
        ListView<Integer> list = ListView.ofText((Integer i) -> "Item " + i);
        list.setMultiple(true).setItems(numbers).css("flex: 1");

        Table<Integer> table = new Table<>();
        table.column("Name", 140, i -> "Entity " + i, Comparator.naturalOrder())
                .column("Size", 90, i -> i * 7919 % 1000 + " kB", Comparator.comparing((Integer i) -> i * 7919 % 1000))
                .column("Visible", 80, () -> new CheckBox("", false),
                        (box, i) -> ((CheckBox) box).setValue(i % 3 == 0), null);
        table.groupBy((Integer i) -> i * 7919 % 1000 < 500 ? "Small" : "Large");
        table.setRows(numbers.subList(0, 1000)).css("flex: 1");
        return new UiElement().css("flex-direction: row; gap: 16px; padding: 16px")
                .add(card("A million items", list), card("Table", table));
    }

    // -------------------------------------------------------------- charts

    private UiElement charts() {
        float[] players = new float[60];
        float[] matches = new float[60];
        float[] ping = new float[60];
        for (int i = 0; i < 60; i++) {
            players[i] = 40 + 20 * FastMath.sin(i * 0.2f) + i * 0.4f;
            matches[i] = 30 + 12 * FastMath.cos(i * 0.31f);
            ping[i] = 60 + 25 * FastMath.sin(i * 0.15f + 2);
        }
        Chart lines = new Chart()
                .add(new Series("Players", Series.Kind.LINE).setValues(players))
                .add(new Series("Matches", Series.Kind.LINE).setValues(matches))
                .addRight(new Series("Ping", Series.Kind.LINE).setValues(ping));
        lines.getRightAxis().setUnit(" ms");
        lines.setZoomable(true);

        Chart bars = new Chart()
                .add(new Series("Direct", Series.Kind.BAR).setValues(12, 18, 9, 24, 15))
                .add(new Series("Shadow", Series.Kind.BAR).setValues(8, 11, 14, 9, 12))
                .add(new Series("Effects", Series.Kind.BAR).setValues(4, 6, 3, 7, 5));
        bars.setStacked(true).setCategories(List.of("Forest", "Town", "Cave", "Beach", "Tower"));
        bars.getYAxis().setUnit(" ms");

        live = new Series("Height", Series.Kind.AREA, 2000);
        Chart moving = new Chart().add(live);
        moving.getXAxis().setUnit(" s");

        PieChart pie = new PieChart().add("Terrain", 420).add("Characters", 260).add("Effects", 90)
                .add("Interface", 45);
        UiElement grid = new UiElement()
                .css("display: grid; grid-columns: 1fr 1fr 1fr; grid-rows: 1fr 1fr; gap: 16px; padding: 16px");
        UiElement[] all = {lines, bars, moving, pie, new PerformancePanel(this)};
        String[] titles = {"Players online", "Cost of each level", "Live", "Texture memory", "Performance"};
        for (int i = 0; i < all.length; i++) {
            grid.add(card(titles[i], all[i].css("flex: 1")));
        }
        return grid;
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (live != null) {
            height = height * 0.995f + (FastMath.nextRandomFloat() - 0.5f) * 3;
            live.add(timer.getTimeInSeconds(), height);
        }
    }
}
