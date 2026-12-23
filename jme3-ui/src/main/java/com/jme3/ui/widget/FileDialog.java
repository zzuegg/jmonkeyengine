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
package com.jme3.ui.widget;

import com.jme3.input.KeyInput;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.EventType;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Lets the user choose files or a folder of the computer. Style sheets call it
 * "file-dialog".
 *
 * <pre>new FileDialog(FileDialog.Mode.OPEN, folder)
 *         .filter("Models", "j3o", "gltf", "glb")
 *         .onChoose(files -&gt; open(files.get(0)))
 *         .openModal(root);</pre>
 */
public class FileDialog extends Window {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /**
     * What the user chooses.
     */
    public enum Mode {
        /** A file that is there. */
        OPEN,
        /** Any number of files that are there. */
        OPEN_SEVERAL,
        /** A file that is written then. The dialog asks before one is replaced. */
        SAVE,
        /** A folder. */
        FOLDER
    }

    /** A row of the table. */
    private static final class Entry {
        private final Path path;
        private final String name;
        private final boolean folder;
        private final long size;
        private final long changed;

        Entry(Path path) {
            this.path = path;
            Path last = path.getFileName();
            name = last == null ? path.toString() : last.toString();
            BasicFileAttributes facts = null;
            try {
                facts = Files.readAttributes(path, BasicFileAttributes.class);
            } catch (IOException ex) {
                // It is listed all the same, for example a link to nowhere.
            }
            folder = facts != null && facts.isDirectory();
            size = facts == null || folder ? -1 : facts.size();
            changed = facts == null ? 0 : facts.lastModifiedTime().toMillis();
        }

        String sizeText() {
            if (size < 0) {
                return "";
            }
            if (size < 1024) {
                return size + " B";
            }
            double value = size;
            String[] units = {"KB", "MB", "GB", "TB"};
            int unit = -1;
            while (value >= 1000 && unit < units.length - 1) {
                value /= 1024;
                unit++;
            }
            return String.format(Locale.ROOT, value < 10 ? "%.1f %s" : "%.0f %s", value, units[Math.max(0, unit)]);
        }

        String dateText() {
            return changed == 0 ? "" : DATE.format(LocalDateTime.ofInstant(
                    java.time.Instant.ofEpochMilli(changed), ZoneId.systemDefault()));
        }
    }

    /** Files with some endings. */
    private static final class Filter {
        private final String name;
        private final List<String> endings;

        Filter(String name, List<String> endings) {
            this.name = name;
            this.endings = endings;
        }

        boolean accepts(String file) {
            String lower = file.toLowerCase(Locale.ROOT);
            return endings.isEmpty() || endings.stream().anyMatch(ending -> lower.endsWith("." + ending));
        }

        @Override
        public String toString() {
            return endings.isEmpty() ? name : name + " (*." + String.join(", *.", endings) + ")";
        }
    }

    private final Mode mode;
    private final TextField place = new TextField("");
    private final TextField name = new TextField("");
    private final Label problem = new Label("");
    private final Table<Entry> table = new Table<>();
    private final UiElement places = new UiElement("places");
    private final UiElement filterPlace = new UiElement("filter");
    private final List<Filter> filters = new ArrayList<>();
    private final List<Consumer<? super List<Path>>> listeners = new ArrayList<>();
    private Filter filter = new Filter("All files", List.of());
    private Path folder;
    /** The field for the name says how many files are selected. */
    private boolean several;

    /**
     * Creates a dialog.
     *
     * @param mode what the user chooses
     * @param start the folder to show first, or null for the home of the user
     */
    public FileDialog(Mode mode, Path start) {
        super(mode == Mode.SAVE ? "Save" : mode == Mode.FOLDER ? "Choose a folder" : "Open");
        addType("file-dialog");
        this.mode = mode;

        Comparator<Entry> folders = Comparator.comparing(entry -> !entry.folder);
        table.column("Name", 300, () -> new UiElement("file-name").add(new Icon("file"), new Label("")),
                (cell, entry) -> {
                    ((Icon) cell.getElements().get(0)).setSymbol(entry.folder ? "folder" : "file");
                    ((Label) cell.getElements().get(1)).setText(entry.name);
                }, folders.thenComparing(entry -> entry.name.toLowerCase(Locale.ROOT)));
        table.column("Size", 80, Entry::sizeText, Comparator.comparingLong(entry -> entry.size));
        table.column("Changed", 140, Entry::dateText, Comparator.comparingLong(entry -> entry.changed));
        table.sortBy(0, false);
        table.getList().setMultiple(mode == Mode.OPEN_SEVERAL);
        table.getList().onSelect(this::select);
        table.getList().onOpen(entry -> {
            if (entry.folder) {
                setFolder(entry.path);
            } else {
                if (table.getList().getSelection().size() < 2) {
                    // Not what was typed since it was selected.
                    name.setValue(entry.name);
                }
                choose();
            }
        });
        table.on(EventType.KEY_DOWN, e -> {
            if (e.getKeyCode() == KeyInput.KEY_BACK) {
                e.consume();
                goUp();
            }
        });

        Button up = new Button();
        up.addClass("quiet").add(new Icon("arrow-up")).onClick(e -> goUp());
        Tooltip.attach(up, "Go to the folder around this one");
        Button create = new Button();
        create.addClass("quiet").add(new Icon("plus"), new Label("New folder")).onClick(e -> askForFolder());
        create.setShown(mode == Mode.SAVE || mode == Mode.FOLDER);
        place.onSubmit(this::goTo);
        name.onSubmit(text -> choose());
        name.setShown(mode != Mode.FOLDER);
        name.setPlaceholder("File name");
        problem.addClass("problem").setShown(false);

        Button accept = new Button(mode == Mode.SAVE ? "Save" : mode == Mode.FOLDER ? "Choose" : "Open");
        accept.addClass("primary").onClick(e -> choose());
        Button cancel = new Button("Cancel");
        cancel.onClick(e -> close());
        getContent().add(new UiElement("file-tools").add(up, place, create),
                new UiElement("file-body").add(places, table), problem,
                new UiElement("file-choice").add(name, filterPlace),
                new UiElement("dialog-buttons").add(accept, cancel));
        filterPlace.setShown(false);

        Path home = Path.of(System.getProperty("user.home", "."));
        addPlace("Home", home);
        for (String known : new String[]{"Desktop", "Documents", "Downloads"}) {
            addPlace(known, home.resolve(known));
        }
        for (Path root : FileSystems.getDefault().getRootDirectories()) {
            addPlace(root.toString().equals("/") ? "Computer" : root.toString(), root);
        }
        setFolder(start == null ? home : start);
    }

    /**
     * Adds a button at the left that goes to a folder.
     *
     * @param text the text of the button
     * @param folder the folder; nothing is added if there is none
     * @return this dialog
     */
    public final FileDialog addPlace(String text, Path folder) {
        if (Files.isDirectory(folder)) {
            Button button = new Button();
            button.add(new Icon("folder"), new Label(text));
            button.addClass("quiet").onClick(e -> setFolder(folder));
            places.add(button);
        }
        return this;
    }

    /**
     * Adds a choice of files to show. The first one is used at first.
     *
     * @param name the name, such as "Pictures"
     * @param endings what the names of the files end with, such as "png", or
     *     nothing for all files
     * @return this dialog
     */
    public FileDialog filter(String name, String... endings) {
        List<String> lower = new ArrayList<>();
        Arrays.stream(endings).forEach(ending -> lower.add(ending.toLowerCase(Locale.ROOT)));
        filters.add(new Filter(name, lower));
        filter = filters.get(0);
        filterPlace.detachAllChildren();
        Dropdown<Filter> choice = new Dropdown<>(filters, filter, Filter::toString);
        choice.onChange(next -> {
            filter = next;
            refresh();
        });
        filterPlace.add(choice);
        filterPlace.setShown(mode != Mode.FOLDER);
        refresh();
        return this;
    }

    /**
     * Sets the name that is in the field at first.
     *
     * @param fileName the name of a file, without its folder
     * @return this dialog
     */
    public FileDialog setFileName(String fileName) {
        name.setValue(fileName);
        return this;
    }

    /**
     * Calls back when the user has chosen.
     *
     * @param listener gets at least one path
     * @return this dialog
     */
    public FileDialog onChoose(Consumer<? super List<Path>> listener) {
        listeners.add(listener);
        return this;
    }

    @Override
    public void openModal(UiRoot root) {
        super.openModal(root);
        root.update(0);
        root.getContext().getInput().setFocus(mode == Mode.SAVE ? name : table.getList(), false);
    }

    /**
     * Returns the folder that is shown.
     *
     * @return the folder
     */
    public Path getFolder() {
        return folder;
    }

    /**
     * Goes to a folder. If it can't be read, the dialog stays where it is and
     * says so.
     *
     * @param next the folder
     */
    public final void setFolder(Path next) {
        Path absolute = next.toAbsolutePath().normalize();
        List<Entry> found = read(absolute);
        if (found == null) {
            if (folder == null && absolute.getParent() != null) {
                setFolder(absolute.getParent());
            } else {
                folder = folder == null ? absolute : folder;
                place.setValue(folder.toString());
            }
            return;
        }
        folder = absolute;
        place.setValue(absolute.toString());
        if (several) {
            name.setValue("");
            several = false;
        }
        table.getList().setSelection(List.of());
        table.setRows(found);
        table.getList().jumpTo(0, 0);
    }

    private void refresh() {
        List<Entry> found = read(folder);
        table.setRows(found == null ? List.of() : found);
    }

    private List<Entry> read(Path from) {
        List<Entry> found = new ArrayList<>();
        try (Stream<Path> files = Files.list(from)) {
            files.forEach(path -> {
                Entry entry = new Entry(path);
                if (!entry.name.startsWith(".") && (entry.folder || mode != Mode.FOLDER && filter.accepts(entry.name))) {
                    found.add(entry);
                }
            });
        } catch (IOException | java.io.UncheckedIOException | SecurityException ex) {
            complain("The folder can't be opened: " + from);
            return null;
        }
        complain(null);
        return found;
    }

    private void complain(String text) {
        problem.setText(text == null ? "" : text);
        problem.setShown(text != null);
    }

    private void goUp() {
        Path from = folder;
        if (from.getParent() != null) {
            setFolder(from.getParent());
            for (Entry entry : table.getList().getItems()) {
                if (entry.path.equals(from)) {
                    table.getList().setSelection(List.of(entry));
                    table.getList().reveal(entry);
                }
            }
        }
    }

    private void goTo(String text) {
        try {
            Path path = folder.resolve(text.trim());
            if (Files.isDirectory(path)) {
                setFolder(path);
            } else if (path.getParent() != null && Files.isDirectory(path.getParent())) {
                setFolder(path.getParent());
                name.setValue(path.getFileName().toString());
            } else {
                complain("There is no folder " + path);
            }
        } catch (InvalidPathException ex) {
            complain("This is not a path: " + text);
        }
    }

    private void select(List<Entry> entries) {
        List<String> names = new ArrayList<>();
        entries.stream().filter(entry -> !entry.folder).forEach(entry -> names.add(entry.name));
        several = names.size() > 1;
        if (names.size() == 1) {
            name.setValue(names.get(0));
        } else if (names.size() > 1) {
            name.setValue(names.size() + " files");
        }
    }

    private void choose() {
        List<Entry> selection = table.getList().getSelection();
        if (mode == Mode.FOLDER) {
            finish(List.of(selection.isEmpty() ? folder : selection.get(0).path));
            return;
        }
        String text = name.getValue().trim();
        List<Path> files = new ArrayList<>();
        selection.stream().filter(entry -> !entry.folder).forEach(entry -> files.add(entry.path));
        if (files.size() > 1 && text.equals(files.size() + " files")) {
            finish(files);
            return;
        }
        if (text.isEmpty()) {
            if (selection.size() == 1 && selection.get(0).folder) {
                setFolder(selection.get(0).path);
            }
            return;
        }
        Path path;
        try {
            path = folder.resolve(text);
        } catch (InvalidPathException ex) {
            complain("This can't be the name of a file: " + text);
            return;
        }
        if (Files.isDirectory(path)) {
            name.setValue("");
            setFolder(path);
        } else if (mode != Mode.SAVE) {
            if (Files.exists(path)) {
                finish(List.of(path));
            } else {
                complain("There is no file " + path.getFileName());
            }
        } else {
            save(filter.accepts(text) ? path : path.resolveSibling(path.getFileName() + "." + filter.endings.get(0)));
        }
    }

    private void save(Path path) {
        if (path.getParent() == null || !Files.isDirectory(path.getParent())) {
            complain("There is no folder " + path.getParent());
        } else if (Files.exists(path)) {
            new MessageBox(MessageKind.WARNING, "Replace the file?", "There is already a file \""
                    + path.getFileName() + "\". Its content will be lost.")
                    .option("Replace", () -> finish(List.of(path))).dangerous().cancel("Cancel").openModal(getRoot());
        } else {
            finish(List.of(path));
        }
    }

    private void askForFolder() {
        TextField field = new TextField("New folder");
        MessageBox box = new MessageBox(null, "New folder", "Its name:");
        box.getContent().add(field);
        Runnable create = () -> {
            try {
                Path made = Files.createDirectory(folder.resolve(field.getValue().trim()));
                setFolder(made);
            } catch (IOException | InvalidPathException ex) {
                complain("The folder can't be made: " + field.getValue());
            }
        };
        field.onSubmit(text -> {
            box.close();
            create.run();
        });
        box.option("Create", create).cancel("Cancel").openModal(getRoot());
        field.requestFocus();
    }

    private void finish(List<Path> files) {
        close();
        for (Consumer<? super List<Path>> listener : new ArrayList<>(listeners)) {
            listener.accept(files);
        }
    }
}
