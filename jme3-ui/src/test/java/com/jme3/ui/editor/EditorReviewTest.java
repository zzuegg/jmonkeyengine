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
package com.jme3.ui.editor;

import static org.junit.jupiter.api.Assertions.*;

import com.jme3.asset.*;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.bounding.BoundingSphere;
import com.jme3.input.KeyInput;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.*;
import com.jme3.renderer.*;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.*;
import com.jme3.scene.shape.*;
import com.jme3.system.NullRenderer;
import com.jme3.texture.*;
import com.jme3.ui.*;
import com.jme3.ui.event.*;
import com.jme3.ui.widget.*;
import com.jme3.ui.widget.TabPane.Tab;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;

/** Checks what a review of the editor widgets has found. */
@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class EditorReviewTest {
    private final AssetManager am = new DesktopAssetManager(true);
    private final History history = new History();
    private TestPanel panel;
    @TempDir Path folder;

    @BeforeEach
    public void setUp() {
        panel = new TestPanel(am, 800, 600);
    }

    static Object get(Object o, String name) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ex) {
                /* above */
            }
        }
        throw new NoSuchFieldException(name);
    }

    void png(String name) throws IOException {
        Path p = folder.resolve(name);
        Files.createDirectories(p.getParent());
        javax.imageio.ImageIO.write(
                new java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_ARGB),
                "png",
                p.toFile());
    }

    void press(float x, float y) {
        panel.getInput().pointerMoved(x, 600 - y);
        panel.getInput().pointerButton(0, true, x, 600 - y);
    }

    void moveTo(float x, float y) {
        panel.getInput().pointerMoved(x, 600 - y);
        panel.update();
    }

    void release(float x, float y) {
        panel.getInput().pointerButton(0, false, x, 600 - y);
        panel.update();
    }

    void escape() {
        panel.getInput().key(KeyInput.KEY_ESCAPE, true, false);
        panel.update();
    }

    // ------------------------------------------------------------ dock
    DockPane dock(UiElement a, UiElement b) {
        DockPane d = new DockPane();
        d.css("size: 800px 600px");
        d.dock("A", a, DockPane.Side.CENTER, 1);
        d.dock("B", b, DockPane.Side.RIGHT, 0.5f);
        panel.getRoot().add(d);
        panel.update(3);
        return d;
    }

    @Test
    public void floatingWindowSurvivesHidingTheScreen() {
        DockPane d = dock(new UiElement("a"), new UiElement("b"));
        Tab b = d.groups().get(1).getTabs().get(0);
        d.undock(b, 100, 100, 300, 200);
        panel.update(2);
        String before = d.save();
        d.removeFromParent();
        panel.update(2);
        panel.getRoot().add(d);
        panel.update(2);
        int ghosts = 0;
        for (int i = 0; panel.find("dock-window", i) != null; i++) ghosts++;
        assertEquals(before, d.save());
    }

    @Test
    public void damagedLayoutChangesNothing() {
        UiElement a = new UiElement("a"), b = new UiElement("b");
        DockPane d = dock(a, b);
        String good = d.save();
        assertThrows(
                IllegalArgumentException.class,
                () -> d.restore(good + " x", t -> t.equals("A") ? a : b));
        panel.update(2);
        assertNotNull(a.getRoot(), "panel A is gone from the screen");
    }

    @Test
    public void savedBeforeFirstLayout() {
        DockPane d = new DockPane();
        d.css("size: 800px 600px");
        panel.getRoot().add(d);
        String layout = "tabs 0 (\"A\") window 100 100 300 200 tabs 0 (\"B\")";
        d.restore(layout, t -> new UiElement(t.toLowerCase()));
        assertEquals(layout, d.save());
    }

    @Test
    public void closingABackgroundTabKeepsTheSelection() {
        TabPane pane = new TabPane();
        pane.css("size: 600px 300px");
        Tab a = new Tab("A", new UiElement("a")),
                b = new Tab("B", new UiElement("b")),
                c = new Tab("C", new UiElement("c")).closable();
        pane.addTab(a, 0);
        pane.addTab(b, 1);
        pane.addTab(c, 2);
        panel.getRoot().add(pane);
        panel.update(3);
        panel.click(panel.find("tab-close", 0));
        assertSame(a, pane.getSelected());
    }

    // ------------------------------------------------------------ time
    Timeline timeline(Timeline t) {
        t.css("size: 700px 300px");
        panel.getRoot().add(t);
        panel.update(3);
        return t;
    }

    float x(float time, float duration, UiElement area) {
        return panel.left(area) + (time + duration * 0.02f) / (duration * 1.04f) * area.getWidth();
    }

    @Test
    public void clockAtTheEndOfAMinute() throws Exception {
        Timeline t = new Timeline().setDuration(100);
        t.setTime(59.99f);
        assertEquals("1:00:00", ((Label) get(t, "clock")).getText());
    }

    @Test
    public void clockAtTvRate() throws Exception {
        Timeline t = new Timeline().setDuration(100).setFrameRate(23.976f);
        t.setTime(60);
        String s = ((Label) get(t, "clock")).getText();
        assertTrue(s.startsWith("0:59") || s.startsWith("1:00"), s);
    }

    @Test
    public void keyOverClipCanBeGrabbed() {
        Curve c = new Curve(5, 1);
        Timeline t = timeline(new Timeline().setDuration(10));
        t.add(new Timeline.Track("t", ColorRGBA.Red, c).add(new Timeline.Clip("clip", 1, 8)));
        panel.update();
        UiElement area = panel.find("track-area", 0);
        panel.clickAt(x(5, 10, area) + 3, panel.top(area) + 26 + 14, 0);
        assertSame(c.getKeys().get(0), t.getSelection().get(0));
    }

    @Test
    public void movedGroupKeepsItsSpacing() {
        Curve c = new Curve(1, 1, 3, 2);
        Timeline t = timeline(new Timeline().setDuration(10).setHistory(history));
        t.add(new Timeline.Track("t", ColorRGBA.Red, c));
        panel.update();
        UiElement area = panel.find("track-area", 0);
        float y = panel.top(area) + 26 + 14;
        panel.clickAt(x(1, 10, area), y, 0);
        panel.clickAt(x(3, 10, area), y, KeyEvent.SHIFT);
        assertEquals(2, t.getSelection().size());
        panel.dragFrom(x(3, 10, area), y, x(1, 10, area) - x(3, 10, area) - 5, 0);
        assertEquals(2, c.getKeys().get(1).time - c.getKeys().get(0).time, 0.01f);
    }

    @Test
    public void clickNarrowsTheSelection() {
        Curve c = new Curve(1, 1, 3, 2);
        Timeline t = timeline(new Timeline().setDuration(10));
        t.add(new Timeline.Track("t", ColorRGBA.Red, c));
        panel.update();
        UiElement area = panel.find("track-area", 0);
        float y = panel.top(area) + 26 + 14;
        panel.clickAt(x(1, 10, area), y, 0);
        panel.clickAt(x(3, 10, area), y, KeyEvent.SHIFT);
        panel.clickAt(x(3, 10, area), y, 0);
        assertEquals(1, t.getSelection().size());
    }

    @Test
    public void clearedTimelineShowsNewTracks() throws Exception {
        Timeline t = timeline(new Timeline());
        for (int i = 0; i < 40; i++) t.add(new Timeline.Track("t" + i, ColorRGBA.Red, null));
        panel.update(2);
        UiElement area = panel.find("track-area", 0);
        panel.getInput().pointerMoved(panel.left(area) + 50, 600 - panel.top(area) - 100);
        panel.getInput().scrolled(0, -20);
        panel.update(2);
        assertTrue((float) get(t, "down") > 0);
        t.clear();
        t.add(new Timeline.Track("only", ColorRGBA.Red, new Curve(1, 1)));
        panel.update(3);
        assertEquals(0f, (float) get(t, "down"));
    }

    @Test
    public void shorterDurationMovesTheTime() {
        Timeline t = new Timeline().setDuration(10);
        t.setTime(8);
        t.setDuration(5);
        assertTrue(t.getTime() <= 5, "time " + t.getTime());
    }

    @Test
    public void undoInOneEditorIsShownInTheOther() throws Exception {
        Curve c = new Curve(0, 0, 1, 1, 2, 0);
        CurveEditor e = new CurveEditor().add(c, ColorRGBA.Red).setHistory(history);
        e.css("size: 700px 200px");
        panel.getRoot().add(e);
        panel.update(2);
        e.show(0, 2, -1, 2);
        Timeline t = timeline(new Timeline().setDuration(10).setHistory(history));
        t.add(new Timeline.Track("t", ColorRGBA.Red, c));
        panel.update();
        panel.clickAt(panel.left(e) + 350, panel.top(e) + 200 / 3f, 0);
        assertEquals(1, e.getSelection().size());
        t.setTime(5);
        t.addKeys();
        history.undo();
        panel.update();
        assertEquals(1, e.getSelection().size(), "selection lost, delete does nothing");
    }

    @Test
    public void hugeConstantCurve() {
        CurveEditor e = new CurveEditor().add(new Curve(0, 3e10f, 1, 3e10f), ColorRGBA.Red);
        e.css("size: 700px 200px");
        panel.getRoot().add(e);
        panel.update(3);
    }

    @Test
    public void ctrlFIsNotSwallowed() {
        AtomicInteger n = new AtomicInteger();
        panel.getInput().addAction(new UiAction("Find", n::incrementAndGet).shortcut("ctrl+f"));
        CurveEditor e = new CurveEditor();
        e.css("size: 700px 200px");
        panel.getRoot().add(e);
        panel.update(2);
        panel.getInput().setFocus(e, false);
        panel.key(KeyInput.KEY_F, KeyEvent.CTRL);
        assertEquals(1, n.get());
    }

    @Test
    public void spaceOnAFocusedTimelineButton() {
        Timeline t = timeline(new Timeline());
        UiElement repeat = (UiElement) panel.find("button", 3);
        panel.click(repeat);
        assertTrue(t.isRepeating());
        panel.key(KeyInput.KEY_SPACE);
        assertFalse(t.isPlaying(), "space on the repeat button starts playing");
    }

    // ------------------------------------------------------------ gradient
    @Test
    public void escapeRestoresTheGradient() {
        Gradient g = new Gradient(ColorRGBA.Black, ColorRGBA.Red, ColorRGBA.White);
        GradientEditor e = new GradientEditor(g);
        panel.getRoot().add(e);
        panel.update(3);
        UiElement bar = panel.find("gradient-bar", 0);
        float x = panel.left(bar) + bar.getWidth() / 2, y = panel.top(bar) + 30;
        press(x, y);
        moveTo(x, y + 30);
        moveTo(x, y + 150);
        escape();
        release(x, y + 150);
        assertEquals(g, e.getValue());
    }

    @Test
    public void undoWhileTheGradientPopupIsOpen() throws Exception {
        Gradient[] v = {new Gradient(ColorRGBA.Black, ColorRGBA.White)};
        Gradient first = v[0];
        PropertyPanel p =
                new PropertyPanel().setHistory(history).gradient("Sky", () -> v[0], n -> v[0] = n);
        p.css("width: 300px");
        panel.getRoot().add(p);
        panel.update(3);
        GradientField f = (GradientField) panel.find("color-button", 0);
        panel.click(f);
        panel.update(3);
        UiElement bar = panel.find("gradient-bar", 0);
        float y = panel.top(bar) + 30, w = bar.getWidth();
        panel.clickAt(panel.left(bar) + w * 0.3f, y, 0);
        panel.clickAt(panel.left(bar) + w * 0.7f, y, 0);
        assertEquals(4, v[0].getStops().size());
        history.undo();
        panel.update(3);
        assertAll(
                () -> assertEquals(3, v[0].getStops().size(), "one undo took back both edits"),
                () ->
                        assertEquals(
                                v[0],
                                ((GradientEditor) get(f, "editor")).getValue(),
                                "the popup shows the old gradient"));
    }

    // ------------------------------------------------------------ properties
    NumberField mixed(float[] v) {
        PropertyPanel p = new PropertyPanel().setHistory(history);
        p.css("width: 300px");
        PropertyPanel q = p;
        q.each(List.of(0, 1, 2), i -> q.number("Size", () -> v[i], d -> v[i] = (float) d));
        panel.getRoot().add(p);
        panel.update(3);
        return (NumberField) panel.find("number-field", 0);
    }

    @Test
    public void escapeRestoresMixedValues() {
        float[] v = {1, 2, 3};
        NumberField f = mixed(v);
        assertTrue(f.isMixed());
        float x = panel.left(f) + 30, y = panel.top(f) + 8;
        press(x, y);
        moveTo(x + 20, y);
        moveTo(x + 40, y);
        escape();
        release(x + 40, y);
        assertArrayEquals(new float[] {1, 2, 3}, v);
    }

    @Test
    public void twoLightsOfTwoNodes() {
        Node[] n = {new Node("a"), new Node("b")};
        for (Node s : n) {
            s.addLight(new DirectionalLight());
            s.addLight(new DirectionalLight());
        }
        for (Node s : n) s.updateGeometricState();
        PropertyPanel p = new PropertyPanel();
        p.css("width: 300px");
        p.each(
                List.of(n),
                s -> {
                    for (com.jme3.light.Light l : s.getLocalLightList()) {
                        p.section("Directional light");
                        p.flag("Enabled", l::isEnabled, l::setEnabled);
                    }
                });
        panel.getRoot().add(p);
        panel.update(3);
        panel.click(panel.find("checkbox", 0));
        String s = "";
        for (Node m : n)
            for (com.jme3.light.Light l : m.getLocalLightList()) s += l.isEnabled() + " ";
        assertEquals("false true false true ", s);
    }

    @Test
    public void unreadableImageDoesNotStopTheApplication() throws Exception {
        am.registerLocator(folder.toString(), FileLocator.class);
        Files.write(folder.resolve("broken.png"), new byte[] {1, 2, 3});
        Files.write(folder.resolve("x.webp"), new byte[] {1});
        Material m = new Material(am, "Common/MatDefs/Misc/Unshaded.j3md");
        PropertyPanel p =
                new PropertyPanel().setAssets(new AssetLibrary(am, null, folder)).material(m);
        p.css("width: 300px");
        panel.getRoot().add(p);
        panel.update(3);
        AssetField f = (AssetField) panel.find("asset-field", 0);
        panel.click(f);
        panel.update(3);
        for (int i = 0; panel.find("asset-tile", i) != null; i++) {
            int k = i;
            assertDoesNotThrow(() -> panel.click(panel.find("asset-tile", k)));
        }
    }

    UiElement tile(String name) throws Exception {
        for (int i = 0; ; i++) {
            UiElement t = panel.find("asset-tile", i);
            if (t == null || get(t, "asset").toString().equals(name)) return t;
        }
    }

    @Test
    public void twoDropsAreTwoSteps() throws Exception {
        String[] v = {""};
        AssetLibrary lib =
                new AssetLibrary(
                        am, null, n -> n.isEmpty() ? List.of("a.png", "b.png") : List.of());
        PropertyPanel p = new PropertyPanel().setHistory(history).setAssets(lib);
        p.asset("Image", Asset.Kind.IMAGE, () -> v[0], s -> v[0] = s);
        p.css("width: 300px");
        AssetBrowser b = new AssetBrowser(lib);
        b.css("size: 800px 400px");
        panel.getRoot().add(p, b);
        panel.update(3);
        AssetField f = (AssetField) panel.find("asset-field", 0);
        for (String name : new String[] {"a.png", "b.png"}) {
            UiElement t = tile(name);
            float x = panel.left(t) + 20, y = panel.top(t) + 20;
            panel.dragFrom(x, y, panel.left(f) + 40 - x, panel.top(f) + 8 - y);
            panel.update(2);
        }
        assertEquals("b.png", v[0]);
        history.undo();
        assertEquals("a.png", v[0]);
    }

    @Test
    public void sameAssetCanBeChosenAgain() throws Exception {
        AssetLibrary lib =
                new AssetLibrary(
                        am, null, n -> n.isEmpty() ? List.of("a.png", "b.png") : List.of());
        AssetField f = new AssetField(lib, Asset.Kind.IMAGE, "");
        f.css("width: 300px");
        panel.getRoot().add(f);
        panel.update(3);
        panel.click(f);
        panel.update(3);
        panel.click(tile("a.png"));
        assertEquals("a.png", f.getValue());
        panel.click(f.getElements().get(2));
        assertEquals("", f.getValue());
        panel.update(3);
        if (panel.find("asset-tile", 0) == null) {
            panel.click(f);
            panel.update(3);
        }
        panel.click(tile("a.png"));
        assertEquals("a.png", f.getValue());
    }

    // ------------------------------------------------------------ files
    FileDialog dialog(FileDialog.Mode m, List<Path> got) {
        FileDialog d = new FileDialog(m, folder).onChoose(got::addAll);
        d.openModal(panel.getRoot());
        panel.update(3);
        return d;
    }

    @Test
    public void enterDoesNotOverwrite() throws Exception {
        Files.writeString(folder.resolve("a.txt"), "x");
        List<Path> got = new ArrayList<>();
        dialog(FileDialog.Mode.SAVE, got).setFileName("a.txt");
        panel.update();
        panel.key(KeyInput.KEY_RETURN);
        panel.update(2);
        panel.key(KeyInput.KEY_RETURN);
        assertEquals(List.of(), got);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void staleCountOfFiles() throws Exception {
        for (String s : new String[] {"a.txt", "b.txt"}) Files.writeString(folder.resolve(s), "x");
        Files.createDirectory(folder.resolve("sub"));
        List<Path> got = new ArrayList<>();
        FileDialog d = dialog(FileDialog.Mode.OPEN_SEVERAL, got);
        ListView<Object> list = ((Table<Object>) get(d, "table")).getList();
        panel.getInput().setFocus(list, false);
        panel.key(KeyInput.KEY_A, KeyEvent.CTRL);
        d.setFolder(folder.resolve("sub"));
        panel.update();
        assertEquals("", ((TextField) get(d, "name")).getValue());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void doubleClickOpensThatFile() throws Exception {
        for (String s : new String[] {"a.txt", "b.txt"}) Files.writeString(folder.resolve(s), "x");
        List<Path> got = new ArrayList<>();
        FileDialog d = dialog(FileDialog.Mode.OPEN, got);
        UiElement row = panel.find("file-name", 0);
        panel.click(row);
        String clicked = ((TextField) get(d, "name")).getValue();
        d.setFileName(clicked.equals("a.txt") ? "b.txt" : "a.txt");
        panel.update(30);
        float x = panel.left(row) + 20, y = panel.top(row) + 5;
        press(x, y);
        release(x, y);
        press(x, y);
        release(x, y);
        assertEquals(clicked, got.get(0).getFileName().toString());
    }

    // ------------------------------------------------------------ assets
    @Test
    public void openingAFolderListsOnlyWhatItNeeds() {
        Set<String> listed = new TreeSet<>();
        AssetLibrary lib =
                new AssetLibrary(
                        am,
                        null,
                        n -> {
                            listed.add(n);
                            List<String> r = new ArrayList<>();
                            if (n.chars().filter(c -> c == '/').count() < 3)
                                for (char c = 'a'; c <= 'j'; c++) r.add(c + "/");
                            return r;
                        });
        AssetBrowser b = new AssetBrowser(lib);
        b.css("size: 800px 400px");
        panel.getRoot().add(b);
        panel.update(3);
        listed.clear();
        b.setFolder(new Asset("j/"));
        assertTrue(listed.size() < 30, "read " + listed.size());
    }

    @Test
    public void folderLinkToItself() throws Exception {
        png("a.png");
        Files.createSymbolicLink(folder.resolve("loop"), folder);
        int n =
                new AssetLibrary(am, null, folder)
                        .find(new Asset(""), a -> a.getFileName().equals("a.png"), 2000)
                        .size();
        assertEquals(1, n);
    }

    AssetLibrary drawn(RenderManager rm, String... files) throws Exception {
        am.registerLocator(folder.toString(), FileLocator.class);
        for (String f : files) png(f);
        return new AssetLibrary(am, rm, folder);
    }

    void frames(RenderManager rm, int n) throws Exception {
        for (int i = 0; i < n; i++) {
            // The render manager leaves everything out for a NullRenderer, so the step of the cache
            // is called here.
            for (ViewPort v : rm.getPreViews()) v.getProcessors().get(0).preFrame(0.02f);
            Thread.sleep(2);
        }
    }

    @Test
    public void normalMapAfterItsThumbnail() throws Exception {
        RenderManager rm = new RenderManager(new NullRenderer());
        AssetLibrary lib = drawn(rm, "n.png");
        Asset a = new Asset("n.png");
        lib.request(a, true);
        Object e = ((Map<?, ?>) get(get(lib, "thumbnails"), "entries")).get(a);
        for (int i = 0; i < 500 && lib.request(a, true) == 0; i++) frames(rm, 1);
        assertTrue(lib.request(a, true) > 0, "thumbnail drawn");
        // The card has converted its colors, so a material must get another image.
        assertNull(am.getFromCache(new TextureKey("n.png", true)));
    }

    @Test
    public void moreTilesThanTheAtlasHolds() throws Exception {
        String[] names = new String[300];
        for (int i = 0; i < 300; i++) names[i] = "t" + i + ".png";
        RenderManager rm = new RenderManager(new NullRenderer());
        AssetLibrary lib = drawn(rm, names);
        int version = 0;
        int[] last = new int[2];
        for (int i = 0; i < 1500; i++) {
            for (String s : names) version = Math.max(version, lib.request(new Asset(s), false));
            frames(rm, 1);
            if (i == 1000) last[0] = version;
        }
        last[1] = version;
        assertEquals(last[0], last[1], "never comes to rest");
    }

    private static final class BadMaterial extends Material {
        BadMaterial(AssetManager am) {
            super(am, "Common/MatDefs/Misc/Unshaded.j3md");
        }

        @Override
        public void render(Geometry g, com.jme3.light.LightList l, RenderManager rm) {
            throw new RendererException("shader error");
        }
    }

    @Test
    public void oneBadModelDoesNotSpoilTheOthers() throws Exception {
        RenderManager rm = new RenderManager(new NullRenderer());
        AssetLibrary lib = drawn(rm, "x.png");
        Object cache = get(lib, "thumbnails");
        lib.request(new Asset("x.png"), false);
        Class<?> loadedType = Class.forName(ThumbnailCache.class.getName() + "$Loaded"),
                entryType = Class.forName(ThumbnailCache.class.getName() + "$Entry");
        Constructor<?> ec = entryType.getDeclaredConstructor(Asset.class),
                lc = loadedType.getDeclaredConstructor(entryType, Object.class);
        ec.setAccessible(true);
        lc.setAccessible(true);
        Method draw = ThumbnailCache.class.getDeclaredMethod("draw", loadedType);
        draw.setAccessible(true);
        Geometry bad = new Geometry("bad", new Box(1, 1, 1));
        bad.setMaterial(new BadMaterial(am));
        Geometry good = new Geometry("good", new Box(1, 1, 1));
        good.setMaterial(new Material(am, "Common/MatDefs/Misc/Unshaded.j3md"));
        assertThrows(
                InvocationTargetException.class,
                () ->
                        draw.invoke(
                                cache, lc.newInstance(ec.newInstance(new Asset("bad.j3o")), bad)));
        assertDoesNotThrow(
                () ->
                        draw.invoke(
                                cache,
                                lc.newInstance(ec.newInstance(new Asset("good.j3o")), good)));
    }

    // ------------------------------------------------------------ scene
    Camera cam() {
        Camera c = new Camera(400, 400);
        c.setFrustumPerspective(45, 1, 0.1f, 1000);
        c.setLocation(new Vector3f(0, 0, 10));
        c.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        return c;
    }

    @Test
    public void boxSelectionLeavesTheSkyOut() {
        Node scene = new Node("scene");
        Geometry sky = new Geometry("sky", new Sphere(8, 8, 10));
        sky.setQueueBucket(Bucket.Sky);
        sky.setModelBound(new BoundingSphere(Float.POSITIVE_INFINITY, Vector3f.ZERO));
        Geometry cube = new Geometry("cube", new Box(1, 1, 1));
        scene.attachChild(sky);
        scene.attachChild(cube);
        scene.updateGeometricState();
        SceneView view = new SceneView(new RenderManager(new NullRenderer()), scene, 1);
        view.css("size: 400px 400px");
        Selection<Spatial> sel = new Selection<>();
        view.add(new SceneSelector(view, sel));
        panel.getRoot().add(view);
        panel.update(3);
        view.getCamera().setLocation(new Vector3f(0, 0, 10));
        view.lookAt(Vector3f.ZERO);
        panel.update(2);
        panel.dragFrom(panel.left(view) + 20, panel.top(view) + 20, 360, 360);
        assertEquals(List.of(cube), sel.getItems());
    }

    @Test
    public void turningAGroupFollowsThePointer() {
        Node[] n = {new Node("a"), new Node("b"), new Node("c")};
        Vector3f[] at = {new Vector3f(-2, -1, 0), new Vector3f(2, -1, 0), new Vector3f(-2, 1, 0)};
        for (int i = 0; i < 3; i++) n[i].setLocalTranslation(at[i]);
        TransformGizmo g = new TransformGizmo(cam());
        g.setMode(TransformGizmo.Mode.ROTATE);
        g.setTargets(List.of(n));
        UiElement area = new UiElement().css("size: 400px 400px");
        area.add(g);
        panel.getRoot().add(area);
        panel.update(3);
        float cx = panel.left(area) + 200, cy = panel.top(area) + 200;
        press(cx + 90 * 0.7071f, cy - 90 * 0.7071f);
        for (int a = 45; a <= 120; a += 3)
            moveTo(
                    cx + 90 * FastMath.cos(a * FastMath.DEG_TO_RAD),
                    cy - 90 * FastMath.sin(a * FastMath.DEG_TO_RAD));
        assertTrue(g.isActive());
        float deg = n[0].getLocalRotation().toAngles(null)[2] * FastMath.RAD_TO_DEG;
        release(cx, cy - 90);
        assertEquals(75, deg, 0.5f);
    }

    // ------------------------------------------------------------ bars
    @Test
    public void hiddenToolStaysHidden() {
        Toolbar bar = new Toolbar();
        UiElement e = new Label("only for models");
        bar.add(new Label("x"), e);
        e.setShown(false);
        bar.css("width: 500px");
        panel.getRoot().add(bar);
        panel.update(3);
        assertFalse(e.isShown());
    }

    @Test
    public void escapeInAColorPopupRestoresAll() {
        ColorRGBA[] v = {ColorRGBA.Red.clone(), ColorRGBA.Blue.clone()};
        PropertyPanel p = new PropertyPanel().setHistory(history);
        p.css("width: 300px");
        p.each(List.of(0, 1), i -> p.color("Color", () -> v[i], c -> v[i] = c));
        panel.getRoot().add(p);
        panel.update(3);
        panel.click(panel.find("color-button", 0));
        panel.update(3);
        UiElement field = panel.find("color-field", 0);
        float x = panel.left(field) + 20;
        float y = panel.top(field) + 20;
        press(x, y);
        moveTo(x + 20, y);
        assertEquals(v[0], v[1]);
        escape();
        release(x + 20, y);
        assertEquals(1, v[0].r, 1e-3f);
        assertEquals(0, v[0].b, 1e-3f);
        assertEquals(0, v[1].r, 1e-3f);
        assertEquals(1, v[1].b, 1e-3f);
        assertFalse(history.getUndoAction().isEnabled());
    }

    @Test
    public void loadedKeysStayTheSame() {
        Curve c = new Curve(0, 0, 1, 1, 2, 0);
        Curve.Key middle = c.getKeys().get(1);
        List<Float> saved = c.save();
        c.add(0.5f, 3);
        c.load(saved);
        assertSame(middle, c.getKeys().get(1));
        c.move(middle, 1.5f, 1);
        c.load(saved);
        assertSame(middle, c.getKeys().get(1));
        assertEquals(1, middle.getTime());
    }
}
