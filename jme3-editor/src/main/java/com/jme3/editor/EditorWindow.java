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
package com.jme3.editor;

import com.jme3.asset.AssetManager;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.editor.SceneFiles.Loaded;
import com.jme3.editor.SceneFiles.SceneFileException;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.AmbientLight;
import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import com.jme3.ui.UiRoot;
import com.jme3.ui.UiState;
import com.jme3.ui.editor.Asset;
import com.jme3.ui.editor.AssetBrowser;
import com.jme3.ui.editor.AssetLibrary;
import com.jme3.ui.editor.DockPane;
import com.jme3.ui.editor.DockPane.Side;
import com.jme3.ui.editor.SceneSelector;
import com.jme3.ui.editor.SceneView;
import com.jme3.ui.editor.TransformGizmo;
import com.jme3.ui.editor.TransformGizmo.Mode;
import com.jme3.ui.editor.ViewGizmo;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.event.UiAction;
import com.jme3.ui.game.WorldMarkers;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.FileDialog;
import com.jme3.ui.widget.Icon;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.Menu;
import com.jme3.ui.widget.MenuBar;
import com.jme3.ui.widget.MessageBox;
import com.jme3.ui.widget.MessageKind;
import com.jme3.ui.widget.Notifications;
import com.jme3.ui.widget.RadioGroup;
import com.jme3.ui.widget.StatusBar;
import com.jme3.ui.widget.TabPane.Tab;
import com.jme3.ui.widget.Toolbar;
import com.jme3.ui.widget.TreeView;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * The window of the editor: its panels, its menus, and what they do.
 */
final class EditorWindow {

    private static final Logger LOGGER = Logger.getLogger(EditorWindow.class.getName());
    private static final String[] MODELS = {"j3o", "gltf", "glb", "obj", "scene"};

    /** One for all jars, because their classes can need each other. */
    private static final class GameClasses extends URLClassLoader {
        private GameClasses(ClassLoader parent) {
            super(new URL[0], parent);
        }

        @Override
        protected void addURL(URL url) {
            super.addURL(url);
        }
    }

    private final SceneEditor app;
    private final UiRoot screen;
    private final AssetManager assetManager;
    private final SceneFiles files;
    /** The root that the tree has shown last. */
    private Spatial shownRoot;
    private final SceneDocument document = new SceneDocument();
    private final SceneCommands commands;
    private final AssetLibrary library;
    private final AssetBrowser browser;
    private final ObjectProperties properties;
    private final SceneView view;
    private final TransformGizmo gizmo;
    private final RadioGroup<Mode> modes = new RadioGroup<>(Mode.MOVE);
    private final SceneLook look;
    private final WorldMarkers markers;
    private final List<WorldMarkers.Marker> lightMarkers = new ArrayList<>();
    private final TreeView<Spatial> tree;
    private final DockPane dock = new DockPane();
    private final StatusBar status = new StatusBar();
    private final Label counts = new Label("");
    private final Label studioNote = new Label("Studio light: the scene has no lights of its own");
    private final Notifications messages = new Notifications();
    private final List<UiAction> needSelection = new ArrayList<>();
    private final GameClasses gameClasses = new GameClasses(getClass().getClassLoader());
    private Path folder;
    private String title;

    EditorWindow(SceneEditor app, UiState ui) {
        this.app = app;
        screen = ui.getScreen();
        ui.getContext().addStyleSheet("com/jme3/editor/editor.jss");
        assetManager = app.getAssetManager();
        files = new SceneFiles(assetManager);
        commands = new SceneCommands(document, assetManager);
        RenderManager renderManager = app.getRenderManager();
        library = new AssetLibrary(assetManager, renderManager, this::list);
        browser = new AssetBrowser(library).setFilter(asset -> asset.getKind() != Asset.Kind.OTHER);
        browser.onOpen(this::openAsset);
        properties = new ObjectProperties(document, library);

        view = new SceneView(renderManager, document.getStage(), 1);
        look = new SceneLook(document, view.getViewPort(), assetManager);
        gizmo = new TransformGizmo(view.getCamera());
        gizmo.setHistory(document.getHistory());
        markers = new WorldMarkers(view.getCamera());
        fillView();

        tree = new TreeView<>(document::childrenOf, item -> item.getName() == null ? "(no name)" : item.getName());
        tree.setIcons(EditorWindow::iconOf).setMover(commands.new Mover());
        tree.setParents(item -> SceneDocument.parentOf(item, document.getRoot()));
        tree.onSelect(document.getSelection()::set);
        tree.getList().setMultiple(true);

        dock.css("flex: 1; padding: 4px");
        dock.dock("Scene", view, Side.CENTER, 1);
        dock.dock("Assets", browser, Side.BOTTOM, 0.27f);
        dock.dock("Hierarchy", tree, Side.LEFT, 0.17f);
        dock.dock("Properties", properties.getPanel().scrolling(), Side.RIGHT, 0.24f);
        screen.css("background: var(--background)");
        MenuBar menus = new MenuBar();
        Toolbar tools = new Toolbar();
        addActions(ui, menus, tools);
        screen.add(menus, tools, dock, status.add(counts), messages);
        status.setText("Hold the right button and use W A S D to fly. Drag models from the assets into the scene.");

        document.onSelect(items -> selected());
        document.onChange(this::sceneChanged);
        sceneChanged();
        selected();
    }

    private void fillView() {
        modes.option(Mode.MOVE, "Move").option(Mode.ROTATE, "Rotate").option(Mode.SCALE, "Scale");
        modes.addClass("segmented").css("position: absolute; left: 10px; top: 10px");
        studioNote.addClass("studio-note");
        view.on(EventType.DRAG_OVER, e -> {
            if (canDrop(e.getDragData())) {
                e.consume();
            }
        });
        view.on(EventType.DROP, this::drop);
        view.add(new SceneSelector(view, document.getSelection()).setResolver(document::selectable), markers, gizmo,
                new ViewGizmo(view), modes, studioNote);
    }

    private static String iconOf(Spatial item) {
        if (item instanceof LightHandle) {
            return "light";
        } else if (SceneDocument.isSealed(item)) {
            return "link";
        }
        return item instanceof Node ? "folder" : "cube";
    }

    // -------------------------------------------------------------- actions

    private void addActions(UiState ui, MenuBar menus, Toolbar tools) {
        UiAction create = action(ui, "New scene", "file", "ctrl+n", () -> unlessModified(this::newScene));
        UiAction open = action(ui, "Open...", "folder", "ctrl+o", () -> unlessModified(this::chooseScene));
        UiAction save = action(ui, "Save", "save", "ctrl+s", () -> save(() -> { }));
        UiAction saveAs = action(ui, "Save as...", null, "ctrl+shift+s", () -> saveAs(() -> { }));
        UiAction undo = document.getHistory().getUndoAction();
        UiAction redo = document.getHistory().getRedoAction();
        ui.getInput().addAction(undo);
        ui.getInput().addAction(redo);
        UiAction copy = forSelection(action(ui, "Duplicate", "copy", "ctrl+d", commands::duplicate));
        UiAction delete = forSelection(action(ui, "Delete", "trash", "delete", commands::delete));
        UiAction group = action(ui, "Group", null, "ctrl+g", () -> check(commands.group()));
        UiAction parent = forSelection(action(ui, "Select parent", null, "p", this::selectParent));
        UiAction focus = action(ui, "Show selection", "search", "f", this::focus);
        UiAction move = action(ui, "Move", null, "w", () -> modes.setValue(Mode.MOVE));
        UiAction rotate = action(ui, "Rotate", null, "e", () -> modes.setValue(Mode.ROTATE));
        UiAction scale = action(ui, "Scale", null, "r", () -> modes.setValue(Mode.SCALE));

        menus.addMenu("File", new Menu().add(create).add(open).addSeparator().add(save).add(saveAs).addSeparator()
                .add("Asset folder...", () -> unlessModified(() -> chooseFolder(this::newScene)))
                .add("Add classes of the game...", this::chooseJar).addSeparator()
                .add("Quit", this::quit));
        menus.addMenu("Edit", new Menu().add(undo).add(redo).addSeparator().add(copy).add(delete).add(group)
                .add(parent).addSeparator().add(move).add(rotate).add(scale));
        menus.addMenu("Add", new Menu()
                .add("Empty node", () -> check(commands.add(new Node("Node"), place())))
                .addMenu("Shape", new Menu()
                        .add("Box", () -> addShape("Box", new Box(0.5f, 0.5f, 0.5f)))
                        .add("Sphere", () -> addShape("Sphere", new Sphere(32, 48, 0.5f)))
                        .add("Cylinder", () -> addShape("Cylinder", new Cylinder(2, 48, 0.5f, 1, true)))
                        .add("Floor", () -> addShape("Floor", new Box(5, 0.05f, 5))))
                .addMenu("Light", new Menu()
                        .add("Sun", () -> commands.addLight(sun()))
                        .add("Point", () -> commands.addLight(new PointLight(above(), ColorRGBA.White.mult(3), 10)))
                        .add("Spot", () -> commands.addLight(spot()))
                        .add("Area", () -> commands.addLight(area()))
                        .add("Ambient", () -> commands.addLight(
                                new AmbientLight(new ColorRGBA(0.3f, 0.32f, 0.36f, 1))))));

        UiAction modern = new UiAction("Modern lighting", () -> look.setModern(!look.isModern())).checkable(true);
        UiAction grid = new UiAction("Grid", () -> { }).checkable(true);
        grid.addListener(() -> look.setGridShown(grid.isChecked()));
        UiAction studio = new UiAction("Light scenes without lights", () -> { }).checkable(true);
        studio.addListener(() -> look.setStudio(studio.isChecked()));
        UiAction local = new UiAction("Handles along the object", () -> { }).checkable(false);
        local.addListener(() -> gizmo.setLocal(local.isChecked()));
        String layout = dock.save();
        menus.addMenu("View", new Menu().add(focus).addSeparator().add(modern).add(studio).add(grid).add(local)
                .addSeparator().add("Reset panels", () -> resetLayout(layout)));
        tools.add(open).add(save).addSeparator().add(undo).add(redo).addSeparator().add(copy).add(delete)
                .addSeparator().add(focus);
    }

    private static UiAction action(UiState ui, String text, String icon, String keys, Runnable command) {
        UiAction action = new UiAction(text, command).shortcut(keys);
        if (icon != null) {
            action.icon(icon);
        }
        ui.getInput().addAction(action);
        return action;
    }

    private UiAction forSelection(UiAction action) {
        needSelection.add(action);
        return action;
    }

    private void resetLayout(String layout) {
        List<Tab> tabs = new ArrayList<>();
        dock.groups().forEach(group -> tabs.addAll(group.getTabs()));
        dock.restore(layout, name -> tabs.stream().filter(tab -> tab.getTitle().equals(name)).map(Tab::getContent)
                .findFirst().orElse(null));
    }

    // --------------------------------------------------------------- adding

    /** Tells the user why nothing was added. */
    private void check(boolean done) {
        if (!done) {
            messages.show(MessageKind.WARNING, "Nothing can be added here",
                    "This file holds a single object. Make a new scene, and drag the file into it.");
        }
    }

    private void addShape(String name, Mesh mesh) {
        check(commands.addShape(name, mesh, place()));
    }

    /** Where new parts go: on the point that the camera turns around. */
    private Vector3f place() {
        return view.getCenter();
    }

    private Vector3f above() {
        return view.getCenter().addLocal(0, 2, 0);
    }

    private static Light sun() {
        return new DirectionalLight(new Vector3f(0.7f, -1, -0.3f).normalizeLocal(), ColorRGBA.White.mult(2));
    }

    private Light spot() {
        return new SpotLight(above(), new Vector3f(0, -1, 0), 15, ColorRGBA.White.mult(5), 20 * FastMath.DEG_TO_RAD,
                30 * FastMath.DEG_TO_RAD);
    }

    private Light area() {
        AreaLight light = new AreaLight(AreaLight.Shape.Rectangle, 1, 1);
        light.setPosition(above());
        light.setDirection(new Vector3f(0, -1, 0), Vector3f.UNIT_Z);
        light.setColor(ColorRGBA.White.mult(5));
        return light;
    }

    private static boolean canDrop(Object data) {
        return data instanceof Asset && (((Asset) data).getKind() == Asset.Kind.MODEL
                || ((Asset) data).getKind() == Asset.Kind.MATERIAL);
    }

    private void drop(PointerEvent e) {
        if (!canDrop(e.getDragData())) {
            return;
        }
        e.consume();
        Asset asset = (Asset) e.getDragData();
        if (asset.getKind() == Asset.Kind.MODEL) {
            Vector3f point = view.pickPoint(e);
            insert(asset.getName(), point == null ? place() : point);
        } else {
            Geometry hit = view.pick(e);
            if (hit != null && document.selectable(hit) == hit) {
                paint(hit, asset.getName());
            }
        }
    }

    void paint(Geometry target, String name) {
        try {
            Material before = target.getMaterial();
            Material after = assetManager.loadMaterial(name);
            document.getHistory().run("material", () -> target.setMaterial(after), () -> target.setMaterial(before));
            document.getSelection().set(target);
        } catch (RuntimeException ex) {
            fail("The material can't be used", ex);
        }
    }

    /** Adds a copy of a model to the scene. */
    void insert(String name, Vector3f point) {
        try {
            Spatial model = files.openPart(name);
            check(commands.add(model, SceneCommands.standOn(model, point)));
        } catch (SceneFileException ex) {
            fail("The model can't be added", ex);
        }
    }

    // ------------------------------------------------------------ selecting

    private void selected() {
        List<Spatial> items = document.getSelection().getItems();
        needSelection.forEach(action -> action.setEnabled(!items.isEmpty()));
        gizmo.setTargets(items);
        if (!items.isEmpty()) {
            tree.reveal(document.getSelection().getLast());
        }
        tree.setSelection(items);
    }

    private void selectParent() {
        Spatial parent = SceneDocument.parentOf(document.getSelection().getLast(), document.getRoot());
        if (parent != null) {
            document.getSelection().set(parent);
        }
    }

    private void focus() {
        Spatial target = document.getSelection().getLast();
        view.focusOn(target == null || !isVisible(target) ? document.getRoot() : target);
    }

    private static boolean isVisible(Spatial item) {
        return item instanceof LightHandle || item.getWorldBound() != null;
    }

    private void sceneChanged() {
        tree.setRoots(List.of(document.getRoot()));
        if (shownRoot != document.getRoot()) {
            if (shownRoot != null) {
                // Or else the tree would keep all scenes that were ever opened.
                shownRoot.depthFirstTraversal(item -> tree.setExpanded(item, false));
            }
            shownRoot = document.getRoot();
            tree.setExpanded(shownRoot, true);
        }
        tree.setSelection(document.getSelection().getItems());
        int[] numbers = document.count();
        counts.setText(String.format("%,d %s, %,d triangles", numbers[0], numbers[0] == 1 ? "object" : "objects",
                numbers[1]));
        lightMarkers.forEach(WorldMarkers.Marker::remove);
        lightMarkers.clear();
        for (LightHandle handle : document.getHandles()) {
            Button button = new Button("");
            button.add(new Icon("light")).addClass("light-marker");
            button.onClick(e -> document.getSelection().click(List.of(handle), e.getModifiers()));
            lightMarkers.add(markers.follow(handle, 0, button));
        }
    }

    // ---------------------------------------------------------------- files

    /** Lists a folder with assets, for the library. */
    private List<String> list(String name) {
        List<String> result = new ArrayList<>();
        if (folder == null) {
            return result;
        }
        try (Stream<Path> found = Files.list(folder.resolve(name))) {
            found.filter(file -> !file.getFileName().toString().startsWith(".") && !leadsBack(file))
                    .forEach(file -> result.add(file.getFileName() + (Files.isDirectory(file) ? "/" : "")));
        } catch (IOException ex) {
            LOGGER.log(Level.WARNING, "Cannot list the folder " + name, ex);
        }
        return result;
    }

    /** Finds links to a folder that they are in, which would never end. */
    private static boolean leadsBack(Path link) {
        try {
            return Files.isSymbolicLink(link) && Files.isDirectory(link)
                    && link.toAbsolutePath().getParent().toRealPath().startsWith(link.toRealPath());
        } catch (IOException ex) {
            // Such a link leads nowhere.
            return true;
        }
    }

    /** Shows the first scene. */
    void start(Path first, String scene, List<Path> jars) {
        jars.forEach(this::addJar);
        newScene();
        assetManager.addClassLoader(gameClasses);
        if (first == null) {
            chooseFolder(() -> { });
        } else {
            setFolder(first);
            if (scene != null) {
                open(scene);
            }
        }
    }

    void setFolder(Path next) {
        if (folder != null) {
            assetManager.unregisterLocator(folder.toString(), FileLocator.class);
        }
        folder = next;
        assetManager.registerLocator(folder.toString(), FileLocator.class);
        assetManager.clearCache();
        library.refresh();
        browser.setFolder(new Asset(""));
        SceneEditor.rememberFolder(folder);
    }

    private void chooseFolder(Runnable next) {
        new FileDialog(FileDialog.Mode.FOLDER, folder).onChoose(chosen -> {
            setFolder(chosen.get(0));
            next.run();
        }).openModal(screen);
    }

    private void chooseJar() {
        new FileDialog(FileDialog.Mode.OPEN_SEVERAL, folder).filter("Java archives", "jar")
                .onChoose(chosen -> chosen.forEach(this::addJar)).openModal(screen);
    }

    /** Makes the classes of a game known, because scenes can hold its controls. */
    private void addJar(Path jar) {
        try {
            if (!Files.isRegularFile(jar)) {
                throw new IOException("There is no file " + jar);
            }
            gameClasses.addURL(jar.toUri().toURL());
            messages.show(MessageKind.SUCCESS, "Classes added", jar.getFileName().toString());
        } catch (IOException ex) {
            fail("The archive can't be used", ex);
        }
    }

    /** Asks before changes get lost. */
    private void unlessModified(Runnable command) {
        if (!document.getHistory().isModified()) {
            command.run();
            return;
        }
        new MessageBox(MessageKind.QUESTION, "Save the changes?", "The scene has changes that are not saved.")
                .option("Save", () -> save(command)).option("Don't save", command).cancel("Cancel")
                .openModal(screen);
    }

    void newScene() {
        Node scene = new Node("Scene");
        scene.setShadowMode(ShadowMode.CastAndReceive);
        document.open(scene, null, List.of(), null);
        view.getCamera().setLocation(new Vector3f(6, 5, 9));
        view.lookAt(Vector3f.ZERO);
    }

    private void chooseScene() {
        if (folder == null) {
            chooseFolder(this::chooseScene);
            return;
        }
        new FileDialog(FileDialog.Mode.OPEN, folderOf(document.getName())).filter("Scenes and models", MODELS)
                .onChoose(chosen -> {
                    String name = nameOf(chosen.get(0));
                    if (name != null) {
                        open(name);
                    }
                }).openModal(screen);
    }

    private void openAsset(Asset asset) {
        if (asset.getKind() == Asset.Kind.MODEL) {
            unlessModified(() -> open(asset.getName()));
        }
    }

    private Path folderOf(String name) {
        return name == null ? folder : folder.resolve(name).getParent();
    }

    /** Returns the name for the asset manager, or tells the user that there is none. */
    private String nameOf(Path file) {
        Path full = file.toAbsolutePath().normalize();
        if (!full.startsWith(folder)) {
            messages.show(MessageKind.WARNING, "Outside of the asset folder",
                    "Games can only load what is in " + folder + ".");
            return null;
        }
        return folder.relativize(full).toString().replace('\\', '/');
    }

    void open(String name) {
        try {
            FileTime time = timeOf(name);
            Loaded loaded = files.open(name);
            document.open(loaded.scene, name, loaded.losses, time);
            view.focusOn(document.getRoot());
            if (!loaded.losses.isEmpty()) {
                new MessageBox(MessageKind.WARNING, "Some of the scene can't be read", describe(loaded.losses)
                        + "\n\nTo keep it, the editor will not replace this file. You can save under another name.")
                        .option("OK", () -> { }).openModal(screen);
            }
        } catch (SceneFileException ex) {
            fail("The scene can't be opened", ex);
        }
    }

    private static String describe(List<String> losses) {
        int most = Math.min(4, losses.size());
        return String.join("\n", losses.subList(0, most))
                + (losses.size() > most ? "\nand " + (losses.size() - most) + " more" : "");
    }

    private FileTime timeOf(String name) {
        try {
            Path file = folder == null ? null : folder.resolve(name);
            return file == null || !Files.exists(file) ? null : Files.getLastModifiedTime(file);
        } catch (IOException ex) {
            return null;
        }
    }

    /**
     * Saves the scene in its file.
     *
     * @param next what to do after it was saved
     */
    void save(Runnable next) {
        String name = document.getName();
        if (name == null || !SceneFiles.isScene(name) || !document.getLosses().isEmpty()) {
            saveAs(next);
        } else if (!Objects.equals(timeOf(name), document.getFileTime())) {
            new MessageBox(MessageKind.WARNING, "Replace the file?",
                    "Another program has changed " + name + " since it was opened.")
                    .option("Replace", () -> write(name, next)).dangerous().cancel("Cancel").openModal(screen);
        } else {
            write(name, next);
        }
    }

    private void saveAs(Runnable next) {
        if (folder == null) {
            chooseFolder(() -> saveAs(next));
            return;
        }
        String name = document.getName();
        String file = name == null ? "Scene.j3o"
                : name.substring(name.lastIndexOf('/') + 1).replaceFirst("\\.[^.]*$", "") + SceneFiles.ENDING;
        new FileDialog(FileDialog.Mode.SAVE, folderOf(name)).filter("Scenes", "j3o").setFileName(file)
                .onChoose(chosen -> {
                    String wanted = nameOf(chosen.get(0));
                    if (wanted == null) {
                        return;
                    }
                    String target = SceneFiles.isScene(wanted) ? wanted : wanted + SceneFiles.ENDING;
                    if (!document.getLosses().isEmpty() && isSameFile(target, name)) {
                        messages.show(MessageKind.WARNING, "Not saved",
                                "Parts of this file could not be read and would be lost. Choose another name.");
                        return;
                    }
                    write(target, next);
                }).openModal(screen);
    }

    /** Upper and lower case can be the same file. */
    private boolean isSameFile(String one, String other) {
        try {
            return one.equals(other) || other != null && Files.exists(folder.resolve(one))
                    && Files.exists(folder.resolve(other))
                    && Files.isSameFile(folder.resolve(one), folder.resolve(other));
        } catch (IOException ex) {
            return true;
        }
    }

    void write(String name, Runnable next) {
        try {
            document.syncLights();
            files.save(document.getRoot(), folder.resolve(name), document.getAccepted());
            document.saved(name, timeOf(name));
            library.refresh();
            browser.refresh();
            messages.show(MessageKind.SUCCESS, "Saved", name);
            next.run();
        } catch (SceneFileException ex) {
            if (ex.missingFiles.isEmpty()) {
                fail("The scene was not saved", ex);
                return;
            }
            new MessageBox(MessageKind.WARNING, "Save although files are missing?", describe(ex.missingFiles)
                    + "\n\nThe scene keeps their names, and is complete again when they are back.")
                    .option("Save", () -> {
                        document.getAccepted().addAll(ex.missingFiles);
                        write(name, next);
                    }).cancel("Cancel").openModal(screen);
        }
    }

    private void fail(String what, Exception ex) {
        LOGGER.log(Level.WARNING, what, ex);
        new MessageBox(MessageKind.ERROR, what, String.valueOf(ex.getMessage())).option("OK", () -> { })
                .openModal(screen);
    }

    /** Saves the changes under a name of its own when the editor has to stop. This must not need anything else. */
    void rescue() {
        if (folder == null || !document.getHistory().isModified()) {
            return;
        }
        try {
            int number = 1;
            while (Files.exists(folder.resolve("Rescued " + number + SceneFiles.ENDING))) {
                number++;
            }
            Path file = folder.resolve("Rescued " + number + SceneFiles.ENDING);
            document.syncLights();
            BinaryExporter.getInstance().save(document.getRoot(), file.toFile());
            LOGGER.log(Level.SEVERE, "The editor has to stop. The changes are in {0}", file);
        } catch (IOException | RuntimeException ex) {
            LOGGER.log(Level.SEVERE, "The changes could not be rescued", ex);
        }
    }

    void quit() {
        unlessModified(app::stop);
    }

    // --------------------------------------------------------------- frames

    void update() {
        document.update();
        look.update();
        // A light has no size to scale.
        boolean onlyLights = document.getSelection().getItems().stream().allMatch(item -> item instanceof LightHandle);
        Mode mode = modes.getValue() == Mode.SCALE && onlyLights ? Mode.MOVE : modes.getValue();
        if (gizmo.getMode() != mode && !gizmo.isActive()) {
            gizmo.setMode(mode);
        }
        properties.update();
        document.updateGeometry();
        if (studioNote.isShown() != look.isStudioShown()) {
            studioNote.setShown(look.isStudioShown());
        }
        String name = document.getName() == null ? "New scene" : document.getName();
        String now = name + (document.getHistory().isModified() ? " *" : "") + " - Scene editor";
        if (!now.equals(title)) {
            title = now;
            app.getContext().setTitle(now);
        }
    }

    SceneDocument getDocument() {
        return document;
    }

    SceneView getView() {
        return view;
    }

    UiRoot getScreen() {
        return screen;
    }
}
