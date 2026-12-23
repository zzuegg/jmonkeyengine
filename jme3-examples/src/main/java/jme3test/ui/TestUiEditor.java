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
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetLoadException;
import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingVolume;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.scene.shape.Torus;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.UiState;
import com.jme3.ui.chart.PerformancePanel;
import com.jme3.ui.editor.Asset;
import com.jme3.ui.editor.AssetBrowser;
import com.jme3.ui.editor.AssetLibrary;
import com.jme3.ui.editor.Curve;
import com.jme3.ui.editor.CurveEditor;
import com.jme3.ui.editor.DockPane;
import com.jme3.ui.editor.DockPane.Side;
import com.jme3.ui.editor.History;
import com.jme3.ui.editor.NodeGraph;
import com.jme3.ui.editor.NodeGraph.GraphNode;
import com.jme3.ui.editor.NodeGraph.Port;
import com.jme3.ui.editor.PropertyPanel;
import com.jme3.ui.editor.SceneMover;
import com.jme3.ui.editor.SceneSelector;
import com.jme3.ui.editor.SceneView;
import com.jme3.ui.editor.Selection;
import com.jme3.ui.editor.Timeline;
import com.jme3.ui.editor.TransformGizmo;
import com.jme3.ui.editor.TransformGizmo.Mode;
import com.jme3.ui.editor.ViewGizmo;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.UiAction;
import com.jme3.ui.widget.CodeEditor;
import com.jme3.ui.widget.FileDialog;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.Menu;
import com.jme3.ui.widget.MenuBar;
import com.jme3.ui.widget.MessageBox;
import com.jme3.ui.widget.MessageKind;
import com.jme3.ui.widget.Notifications;
import com.jme3.ui.widget.RadioGroup;
import com.jme3.ui.widget.StatusBar;
import com.jme3.ui.widget.Syntax;
import com.jme3.ui.widget.TabPane.Tab;
import com.jme3.ui.widget.Toolbar;
import com.jme3.ui.widget.TreeView;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A small scene editor: panels that can be docked anywhere, a 3D view with
 * gizmos, a tree, properties, a graph of nodes, and undo for all of it.
 */
public class TestUiEditor extends SimpleApplication {

    private static final int SAMPLES = 4;

    private final Node level = new Node("Level");
    private final History history = new History();
    private final Selection<Spatial> selection = new Selection<>();
    private TransformGizmo gizmo;
    private PropertyPanel properties;
    private TreeView<Spatial> tree;
    private DockPane dock;
    private final StatusBar status = new StatusBar();
    private final Notifications messages = new Notifications();

    /**
     * Starts the example.
     *
     * @param args not used
     */
    public static void main(String[] args) {
        new TestUiEditor().start();
    }

    @Override
    public void simpleInitApp() {
        flyCam.setEnabled(false);
        setDisplayStatView(false);
        setDisplayFps(false);
        // The scene is only drawn into its panel.
        viewPort.setEnabled(false);
        rootNode.attachChild(level);
        makeLevel();
        stateManager.attach(new UiState() {
            @Override
            protected void onEnable() {
                super.onEnable();
                if (dock == null) {
                    fill(this);
                }
            }
        });
    }

    // --------------------------------------------------------------- scene

    private Geometry geometry(String name, Mesh mesh, float x, float y, float z, ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", color);
        material.setColor("Ambient", color);
        material.setColor("Specular", ColorRGBA.White.mult(0.4f));
        material.setFloat("Shininess", 40);
        Geometry geometry = new Geometry(name, mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        return geometry;
    }

    private void makeLevel() {
        Node props = new Node("Props");
        props.attachChild(geometry("Crate", new Box(0.7f, 0.7f, 0.7f), 0, 0.7f, 0, new ColorRGBA(0.5f, 0.25f, 0.08f, 1)));
        props.attachChild(geometry("Ball", new Sphere(32, 48, 0.8f), -2.6f, 0.8f, -1, new ColorRGBA(0.06f, 0.3f, 0.6f, 1)));
        props.attachChild(geometry("Ring", new Torus(24, 48, 0.25f, 0.8f), 2.6f, 1, -1.5f,
                new ColorRGBA(0.1f, 0.45f, 0.2f, 1)));
        level.attachChild(props);
        level.attachChild(geometry("Ground", new Box(6, 0.1f, 6), 0, -0.1f, 0, new ColorRGBA(0.12f, 0.14f, 0.17f, 1)));
        level.addLight(new DirectionalLight(new Vector3f(-0.5f, -1, -0.4f).normalizeLocal(), ColorRGBA.White.mult(1.2f)));
        level.addLight(new AmbientLight(new ColorRGBA(0.25f, 0.27f, 0.32f, 1)));
    }

    // -------------------------------------------------------------- editor

    private void fill(UiState ui) {
        UiRoot screen = ui.getScreen();
        screen.css("background: var(--background)");
        SceneView view = makeView(ui);
        tree = new TreeView<Spatial>(s -> s instanceof Node ? ((Node) s).getChildren() : List.of(), Spatial::getName);
        tree.setIcons(s -> s instanceof Node ? "folder" : "cube").setRoots(List.of(level));
        tree.setMover(new SceneMover(history)).onSelect(selection::set);
        tree.getList().setMultiple(true);
        AssetLibrary library = new AssetLibrary(assetManager, renderManager, assetFolder());
        properties = new PropertyPanel().setHistory(history).setAssets(library);

        dock = new DockPane();
        dock.css("flex: 1; padding: 4px");
        dock.dock("Scene", view, Side.CENTER, 1);
        Tab graph = dock.dock("Material graph", makeGraph(), Side.BOTTOM, 0.34f);
        dock.dock(new Tab("Performance", new PerformancePanel(this).css("padding: 12px")), graph.getPane(),
                Side.RIGHT, 0.42f);
        dock.dock(new Tab("Assets", new AssetBrowser(library)), graph.getPane(), Side.CENTER, 1);
        dock.dock(new Tab("Shader", makeShader("Common/MatDefs/Misc/Unshaded.frag")), graph.getPane(), Side.CENTER, 1);
        addAnimation(graph);
        dock.dock("Hierarchy", tree, Side.LEFT, 0.17f);
        dock.dock("Properties", properties.scrolling(), Side.RIGHT, 0.26f);

        // Applications would keep this text in a file.
        String layout = dock.save();
        UiAction undo = history.getUndoAction();
        UiAction redo = history.getRedoAction();
        ui.getInput().addAction(undo);
        ui.getInput().addAction(redo);
        UiAction save = new UiAction("Save a copy", () -> save(screen)).shortcut("ctrl+s").icon("save");
        ui.getInput().addAction(save);
        MenuBar menus = new MenuBar()
                .addMenu("File", new Menu().add(save).addSeparator().add("Quit", () -> quit(screen)))
                .addMenu("Edit", new Menu().add(undo).add(redo))
                .addMenu("View", new Menu().add("Reset layout", () -> resetLayout(layout)));
        Toolbar tools = new Toolbar().add(save).addSeparator().add(undo).add(redo);
        Label count = new Label("");
        selection.onChange(items -> count.setText(items.isEmpty() ? "" : items.size() + " selected"));
        screen.add(menus, tools, dock, status.add(count), messages);
        status.setText("Drag the title of a panel to move it. Click objects to select them.");
        selection.onChange(this::showSelection);
        selection.set(level.getChild("Crate"));
    }

    /** Shows the source of a shader, with the place of the caret in the status bar. */
    private CodeEditor makeShader(String name) {
        try (InputStream in = assetManager.locateAsset(new AssetKey<>(name)).openStream()) {
            CodeEditor editor = new CodeEditor(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            editor.onCaret(() -> status.setText("Line " + editor.getCaretLine() + ", column "
                    + editor.getCaretColumn()));
            return editor.setSyntax(Syntax.shader());
        } catch (IOException ex) {
            throw new AssetLoadException("Cannot read " + name, ex);
        }
    }

    /** Adds a timeline that moves things of the level, and the curves of the same movement. */
    private void addAnimation(Tab beside) {
        Spatial ball = level.getChild("Ball");
        Spatial ring = level.getChild("Ring");
        Curve height = new Curve(0, 0.8f, 0.8f, 2.6f, 1.6f, 0.8f, 2.4f, 2, 3.2f, 0.8f, 6, 0.8f);
        Curve turn = new Curve(0, 0, 3, 180, 6, 360);
        ColorRGBA blue = new ColorRGBA(0.35f, 0.6f, 1, 1);
        ColorRGBA green = new ColorRGBA(0.4f, 0.8f, 0.45f, 1);
        Timeline timeline = new Timeline().setDuration(6).setHistory(history);
        timeline.add(new Timeline.Track("Ball height", blue, height));
        timeline.add(new Timeline.Track("Ring turn", green, turn));
        timeline.add(new Timeline.Track("Sound", new ColorRGBA(0.95f, 0.7f, 0.3f, 1), null)
                .add(new Timeline.Clip("bounce.ogg", 1.4f, 0.6f)).add(new Timeline.Clip("bounce.ogg", 3, 0.6f)));
        CurveEditor heights = new CurveEditor().add(height, blue).setHistory(history).setSnap(1 / 30f, 0.1f);
        CurveEditor turns = new CurveEditor().add(turn, green).setHistory(history).setSnap(1 / 30f, 5);
        Runnable show = () -> {
            float time = timeline.getTime();
            Vector3f place = ball.getLocalTranslation().clone();
            ball.setLocalTranslation(place.setY(height.evaluate(time)));
            ring.setLocalRotation(new Quaternion().fromAngleAxis(turn.evaluate(time) * FastMath.DEG_TO_RAD,
                    Vector3f.UNIT_Y));
            heights.setTime(time);
            turns.setTime(time);
        };
        timeline.onTime(time -> show.run()).onChange(show);
        heights.onChange(show);
        turns.onChange(show);
        dock.dock(new Tab("Timeline", timeline), beside.getPane(), Side.CENTER, 1);
        dock.dock(new Tab("Curves", new UiElement("curves").css("flex-direction: row; gap: 4px")
                .add(heights.css("flex: 1"), turns.css("flex: 1"))), beside.getPane(), Side.CENTER, 1);
    }

    private void save(UiRoot screen) {
        new FileDialog(FileDialog.Mode.SAVE, null).filter("Models", "j3o").setFileName("Level.j3o").onChoose(files -> {
            try {
                BinaryExporter.getInstance().save(level, files.get(0).toFile());
                history.markSaved();
                messages.show(MessageKind.SUCCESS, "Level saved", files.get(0).toString());
            } catch (IOException ex) {
                messages.show(MessageKind.ERROR, "The level can't be saved", ex.toString());
            }
        }).openModal(screen);
    }

    private void quit(UiRoot screen) {
        if (!history.isModified()) {
            stop();
        } else {
            new MessageBox(MessageKind.QUESTION, "Quit without saving?", "The level has changes that are not saved.")
                    .option("Quit", this::stop).dangerous().cancel("Cancel").openModal(screen);
        }
    }

    private void resetLayout(String layout) {
        List<Tab> tabs = new ArrayList<>();
        dock.groups().forEach(group -> tabs.addAll(group.getTabs()));
        dock.restore(layout, title -> tabs.stream().filter(tab -> tab.getTitle().equals(title))
                .map(Tab::getContent).findFirst().orElse(null));
    }

    private SceneView makeView(UiState ui) {
        SceneView view = new SceneView(renderManager, level, SAMPLES);
        // Hold the right button and use W A S D to fly.
        view.setInput(ui.getInput());
        gizmo = new TransformGizmo(view.getCamera());
        gizmo.setHistory(history);
        RadioGroup<Mode> modes = new RadioGroup<>(Mode.MOVE);
        modes.option(Mode.MOVE, "Move").option(Mode.ROTATE, "Rotate").option(Mode.SCALE, "Scale");
        modes.addClass("segmented").css("position: absolute; left: 10px; top: 10px");
        modes.onChange(gizmo::setMode);
        view.on(EventType.DRAG_OVER, e -> {
            if (isModel(e.getDragData())) {
                e.consume();
            }
        });
        view.on(EventType.DROP, e -> {
            if (isModel(e.getDragData())) {
                e.consume();
                addModel((Asset) e.getDragData(), view.pickPoint(e));
            }
        });
        view.add(new SceneSelector(view, selection), gizmo, new ViewGizmo(view), modes);
        return view;
    }

    private static boolean isModel(Object data) {
        return data instanceof Asset && ((Asset) data).getKind() == Asset.Kind.MODEL;
    }

    private void addModel(Asset asset, Vector3f place) {
        Spatial model = assetManager.loadModel(asset.getName());
        BoundingVolume bound = model.getWorldBound();
        if (bound instanceof BoundingBox) {
            // The models of the examples have very different sizes.
            model.setLocalScale(1.5f / ((BoundingBox) bound).getExtent(null).length());
        }
        model.setLocalTranslation(place == null ? Vector3f.ZERO : place);
        history.run("add model", () -> level.attachChild(model), model::removeFromParent);
        selection.set(model);
        tree.refresh();
    }

    /** Finds the folder or the archive with the assets of the examples. */
    private static Path assetFolder() {
        try {
            String known = "Textures/Terrain/splat/grass.jpg";
            URI uri = TestUiEditor.class.getResource("/" + known).toURI();
            if ("jar".equals(uri.getScheme())) {
                return FileSystems.newFileSystem(uri, Map.of()).getPath("/");
            }
            return Path.of(uri).resolve("../../../..").normalize();
        } catch (IOException | URISyntaxException ex) {
            throw new IllegalStateException("Cannot find the assets of the examples", ex);
        }
    }

    private void showSelection(List<Spatial> items) {
        gizmo.setTargets(items);
        properties.clear();
        properties.spatials(items);
        if (!items.isEmpty()) {
            tree.reveal(selection.getLast());
        }
        tree.setSelection(items);
    }

    private NodeGraph makeGraph() {
        ColorRGBA yellow = new ColorRGBA(0.95f, 0.8f, 0.35f, 1);
        ColorRGBA gray = new ColorRGBA(0.6f, 0.65f, 0.7f, 1);
        GraphNode texture = new GraphNode("Texture", 20, 20);
        Port textureColor = texture.output("Color", "color", yellow);
        texture.output("Alpha", "number", gray);
        GraphNode noise = new GraphNode("Noise", 20, 130);
        Port noiseValue = noise.output("Value", "number", gray);
        GraphNode blend = new GraphNode("Blend", 200, 60);
        Port blendColor = blend.input("Color", "color", yellow);
        Port blendFactor = blend.input("Factor", "number", gray);
        Port blendResult = blend.output("Result", "color", yellow);
        GraphNode surface = new GraphNode("Surface", 380, 40);
        Port base = surface.input("Base color", "color", yellow);
        Port roughness = surface.input("Roughness", "number", gray);
        NodeGraph graph = new NodeGraph().add(texture).add(noise).add(blend).add(surface)
                .add(new NodeGraph.Frame("Rust", 184, 18, 170, 150)).setHistory(history).setOverview(true);
        graph.connect(textureColor, blendColor);
        graph.connect(noiseValue, blendFactor);
        graph.connect(blendResult, base);
        graph.connect(noiseValue, roughness);
        return graph;
    }
}
