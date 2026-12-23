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
package com.jme3.ui;

import static org.junit.jupiter.api.Assertions.*;

import com.jme3.app.SimpleApplication;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.input.KeyInput;
import com.jme3.input.KeyModifiers;
import com.jme3.input.event.*;
import com.jme3.math.*;
import com.jme3.renderer.*;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.*;
import com.jme3.scene.shape.*;
import com.jme3.system.JmeContext;
import com.jme3.texture.*;
import com.jme3.texture.image.ColorSpace;
import com.jme3.ui.event.*;
import com.jme3.ui.style.*;
import com.jme3.ui.widget.*;
import com.jme3.util.*;

import org.junit.jupiter.api.*;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.atomic.*;

/**
 * Tests styles, picking, 3D objects and the state of an application in unusual moments.
 */
@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
public class UiBehaviorTest {
    UiInput input;
    UiRoot root;
    Node gui, world;
    ViewPort view;
    final List<String> log = new ArrayList<>();
    static final DesktopAssetManager AM = new DesktopAssetManager(true);

    @BeforeEach
    public void setUp() {
        Camera cam = new Camera(400, 300);
        cam.setFrustumPerspective(45, 4 / 3f, 1, 100);
        cam.setLocation(new Vector3f(0, 0, 10));
        cam.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        view = new ViewPort("test", cam);
        root = new UiRoot(new UiContext(AM, false), 400, 300);
        root.setQueueBucket(Bucket.Inherit);
        root.setLocalTranslation(0, 300, 0);
        root.css("align-items: start");
        gui = new Node("gui");
        gui.setQueueBucket(Bucket.Gui);
        gui.attachChild(root);
        world = new Node("world");
        input = root.getContext().getInput();
        input.addScene(world, view);
        input.addScene(gui, view);
    }

    void update() {
        for (Node s : new Node[] {world, gui}) {
            s.updateLogicalState(0.02f);
            s.updateGeometricState();
        }
        input.update(0.02f);
    }

    UiElement box(String n) {
        UiElement e = new UiElement().css("size: 100px 50px; background: #fff").id(n);
        root.add(e);
        return e;
    }

    void clickAt(float x, float y) {
        input.pointerButton(0, true, x, 300 - y);
        input.pointerButton(0, false, x, 300 - y);
    }

    Geometry cube(float x, float z) {
        Geometry g = new Geometry("cube", new Box(1, 1, 1));
        g.setLocalTranslation(x, 0, z);
        world.attachChild(g);
        return g;
    }

    // ---- layout and style
    @Test
    public void vwOnFirstLayout() {
        UiElement a = new UiElement().css("width: 50vw; height: 10px");
        root.add(a);
        update();
        update();
        assertEquals(200, a.getWidth());
    }

    @Test
    public void vwAfterResize() {
        UiElement a = new UiElement().css("width: 50vw; height: 10px");
        root.add(a);
        update();
        a.css("width: 50vw");
        update();
        root.setSize(800, 300);
        update();
        update();
        assertEquals(400, a.getWidth());
    }

    @Test
    public void remWithTwoRoots() {
        UiRoot other = new UiRoot(root.getContext(), 100, 100);
        other.css("font-size: 40px");
        gui.attachChild(other);
        root.css("font-size: 10px");
        UiElement a = new UiElement().css("width: 2rem; height: 10px");
        root.add(a);
        update();
        assertEquals(20, a.getWidth());
        a.css("height: 11px");
        update();
        assertEquals(20, a.getWidth());
    }

    @Test
    public void setAfterCssVariable() {
        root.css("--w: 30px");
        UiElement a = new UiElement().css("width: var(--w); height: 5px");
        root.add(a);
        update();
        a.set(Styles.WIDTH, Length.px(70));
        update();
        assertEquals(70, a.getWidth());
    }

    @Test
    public void longhandAfterShorthandVariable() {
        root.css("--p: 30px");
        UiElement a = new UiElement().css("padding: var(--p)").css("padding-left: 4px");
        root.add(a);
        update();
        assertEquals(4, a.getContentLeft());
    }

    @Test
    public void clearCssVariable() {
        root.css("--w: 30px");
        UiElement a = new UiElement().css("width: var(--w); height: 5px; align-self: start");
        root.add(a);
        update();
        a.set(Styles.WIDTH, null);
        update();
        assertEquals(0, a.getWidth());
    }

    @Test
    public void parsedCacheGrows() throws Exception {
        UiElement a = new UiElement().css("width: var(--v); height: 5px");
        root.add(a);
        update();
        for (int i = 0; i < 2000; i++) {
            a.css("--v: " + (i + 0.5f) + "px");
            update();
        }
        java.lang.reflect.Field r = UiContext.class.getDeclaredField("resolver");
        r.setAccessible(true);
        java.lang.reflect.Field p = StyleResolver.class.getDeclaredField("parsed");
        p.setAccessible(true);
        int size = ((Map<?, ?>) p.get(r.get(root.getContext()))).size();
        assertTrue(size < 1000, "entries " + size);
    }

    @Test
    public void emInShadowHasLine() {
        try {
            StyleSheet.parse("a {\n text-shadow: 0 0.1em 2px black; }");
        } catch (Exception e) {
            assertTrue(e instanceof IllegalArgumentException, e.toString());
        }
    }

    @Test
    public void repeatWithoutList() {
        try {
            StyleSheet.parse("a { grid-columns: repeat(2); }");
        } catch (Exception e) {
            assertTrue(e instanceof IllegalArgumentException, e.toString());
        }
    }

    @Test
    public void borderRadiusTransition() {
        root.getContext()
                .addStyleSheet(
                        StyleSheet.parse(
                                "panel { size: 50px; transition: border-radius 1s linear; } .r {"
                                    + " border-radius: 20px; }"));
        UiElement a = new UiElement();
        root.add(a);
        update();
        a.addClass("r");
        update();
        update();
        assertTrue(a.getCornerRadii()[0] < 15, "radius " + a.getCornerRadii()[0]);
    }

    @Test
    public void inheritKeywordFollowsParent() {
        UiElement p = box("p");
        UiElement c = new UiElement().css("background: inherit; size: 5px");
        p.add(c);
        update();
        p.css("--dummy: 1");
        update();
        p.set(Styles.BACKGROUND, Paint.color(ColorRGBA.Red));
        update();
        assertEquals(Paint.color(ColorRGBA.Red), c.getStyle(Styles.BACKGROUND));
    }

    @Test
    public void rowReverseMargin() {
        UiElement row = new UiElement().css("size: 200px 50px; flex-direction: row-reverse");
        UiElement c = new UiElement().css("size: 20px; margin-left: 10px");
        row.add(c);
        root.add(row);
        update();
        assertEquals(180, c.getX());
    }

    Texture2D tex() {
        return new Texture2D(
                new Image(
                        Image.Format.RGBA8,
                        1,
                        1,
                        BufferUtils.createByteBuffer(4),
                        ColorSpace.sRGB));
    }

    @Test
    public void replacedTextureIsShown() {
        Texture2D t1 = tex(), t2 = tex();
        root.getContext().setTexture("cam", t1);
        UiElement a = new UiElement().css("size: 50px; background-image: cam");
        root.add(a);
        update();
        assertSame(
                t1,
                root.getBatch().first().getMaterial().getTextureParam("Image").getTextureValue());
        root.getContext().setTexture("cam", t2);
        update();
        update();
        assertSame(
                t2,
                root.getBatch().first().getMaterial().getTextureParam("Image").getTextureValue());
    }

    // ---- picking
    @Test
    public void scaleZeroIsNotClickable() {
        UiElement hidden =
                new UiElement()
                        .css(
                                "position: absolute; left: 300px; top: 200px; size: 50px;"
                                    + " background: #f00; scale: 0")
                        .id("hidden");
        box("a");
        root.add(hidden);
        update();
        input.pointerMoved(50, 290);
        assertEquals("a", input.getHovered().getName());
    }

    @Test
    public void invisibleHotAreaAlone() {
        AtomicInteger n = new AtomicInteger();
        UiElement a = new UiElement().css("size: 100px 50px");
        a.onClick(e -> n.incrementAndGet());
        root.add(a);
        update();
        clickAt(50, 20);
        assertEquals(1, n.get());
    }

    @Test
    public void invisibleHotAreaBesideDrawnOnes() {
        int[] got = new int[2];
        for (int k = 0; k < 2; k++) {
            setUp();
            AtomicInteger n = new AtomicInteger();
            box("drawn");
            UiElement a = new UiElement().css("size: 100px 50px");
            a.onClick(e -> n.incrementAndGet());
            root.add(a);
            for (int i = 0; i < k * 4; i++) root.add(new UiElement());
            update();
            clickAt(50, 80);
            got[k] = n.get();
        }
        assertArrayEquals(new int[] {1, 1}, got);
    }

    // ---- 3D
    @Test
    public void skyIsNoWall() {
        Geometry c = cube(0, -30);
        c.setLocalScale(5);
        Interaction.of(c).onClick(e -> log.add("cube"));
        world.attachChild(
                SkyFactory.createSky(
                        AM,
                        new Texture2D(
                                new Image(
                                        Image.Format.RGBA8,
                                        4,
                                        4,
                                        BufferUtils.createByteBuffer(64),
                                        ColorSpace.sRGB)),
                        SkyFactory.EnvMapType.SphereMap));
        update();
        clickAt(200, 150);
        assertEquals(List.of("cube"), log);
    }

    @Test
    public void disabledSpatial() {
        Geometry c = cube(0, 0);
        Interaction i = Interaction.of(c).onClick(e -> log.add("cube"));
        i.setState("disabled", true);
        update();
        clickAt(200, 150);
        assertEquals(List.of(), log);
    }

    @Test
    public void clonedSpatialHasOwnInteraction() {
        Geometry c = cube(-2, 0);
        AtomicReference<Spatial> got = new AtomicReference<>();
        Interaction.of(c);
        Geometry d = (Geometry) c.clone();
        d.setLocalTranslation(2, 0, 0);
        world.attachChild(d);
        assertSame(d, Interaction.of(d).getSpatial());
    }

    @Test
    public void saveSpatialWithInteraction() throws Exception {
        Node n = new Node("door");
        Interaction.of(n).onClick(e -> {});
        Node back = BinaryExporter.saveAndLoad(AM, n);
        assertNotNull(back);
    }

    @Test
    public void panelsRefuseToBeCloned() {
        UiElement a = box("a");
        a.add(new UiElement().id("child"));
        update();
        // A clone would share listeners and styles with the original.
        assertThrows(UnsupportedOperationException.class, a::clone);
    }

    @Test
    public void dragBeyondViewPort() {
        view.getCamera().setViewPort(0, 0.5f, 0, 1);
        view.getCamera().update();
        UiRoot sign = new UiRoot(root.getContext(), 400, 300);
        sign.setPixelsPerUnit(0);
        sign.setLocalScale(0.02f);
        sign.setLocalTranslation(-4, 3, 0);
        UiElement s = new UiElement().css("size: 400px 300px; background: #fff");
        List<Float> xs = new ArrayList<>();
        s.on(EventType.DRAG, e -> xs.add(e.getPoint(s).x));
        sign.add(s);
        world.attachChild(sign);
        update();
        input.pointerButton(0, true, 100, 150);
        for (int x = 120; x <= 260; x += 20) input.pointerMoved(x, 150);
        for (int i = 1; i < xs.size(); i++) assertTrue(xs.get(i) > xs.get(i - 1), xs.toString());
    }

    @Test
    public void rayDrag() {
        UiRoot sign = new UiRoot(root.getContext(), 400, 300);
        sign.setPixelsPerUnit(0);
        sign.setLocalScale(0.02f);
        sign.setLocalTranslation(-4, 3, 0);
        UiElement s = new UiElement().css("size: 400px 300px; background: #fff");
        s.on(EventType.DRAG, e -> log.add("drag"));
        sign.add(s);
        world.attachChild(sign);
        update();
        input.setPointerRay(new Ray(new Vector3f(0, 0, 10), new Vector3f(0, 0, -1)));
        input.update(0.02f);
        input.pointerButton(0, true, 0, 0);
        for (int i = 1; i < 10; i++) {
            input.setPointerRay(new Ray(new Vector3f(i * 0.2f, 0, 10), new Vector3f(0, 0, -1)));
            input.pointerMoved(0, 0);
        }
        assertFalse(log.isEmpty());
    }

    // ---- input
    @Test
    public void shortcutsStayOutOfModal() {
        UiElement dialog = box("dialog");
        input.addAction(new UiAction("Delete", () -> log.add("deleted")).shortcut("delete"));
        update();
        input.addModal(dialog, null);
        input.key(KeyInput.KEY_DELETE, true, false);
        assertEquals(List.of(), log);
    }

    @Test
    public void letterShortcutWhileTyping() {
        TextField f = new TextField("");
        root.add(f);
        input.addAction(new UiAction("Move", () -> log.add("move")).shortcut("w"));
        update();
        input.setFocus(f, false);
        input.key(KeyInput.KEY_W, true, false);
        assertEquals(List.of(), log);
    }

    @Test
    public void rightThenLeftIsNoDoubleClick() {
        UiElement a = box("a");
        List<Integer> n = new ArrayList<>();
        a.onClick(e -> n.add(e.getClickCount()));
        update();
        input.pointerButton(1, true, 50, 280);
        input.pointerButton(1, false, 50, 280);
        clickAt(50, 20);
        assertEquals(List.of(1), n);
    }

    @Test
    public void dismissConsumesPair() {
        UiElement a = box("menu");
        input.addOverlay(
                a,
                null,
                () -> {
                    input.removeOverlay(a);
                    a.removeFromParent();
                });
        update();
        assertTrue(input.pointerButton(0, true, 300, 20));
        assertTrue(input.pointerButton(0, false, 300, 20));
    }

    @Test
    public void removedDragSource() {
        UiElement a = box("a"), b = box("b");
        a.on(EventType.DRAG_START, e -> e.setDragData("x"));
        a.on(EventType.POINTER_CANCEL, e -> log.add("end"));
        b.on(EventType.DROP, e -> {});
        update();
        input.pointerButton(0, true, 50, 280);
        input.pointerMoved(50, 260);
        input.pointerMoved(50, 220);
        assertTrue(b.hasState("drop"));
        a.removeFromParent();
        update();
        update();
        assertAll(
                () -> assertFalse(b.hasState("drop"), "drop state stuck"),
                () -> assertEquals(List.of("end"), log));
    }

    @Test
    public void actionDoesNotKeepWidgets() throws Exception {
        UiAction act = new UiAction("Save", () -> {});
        WeakReference<UiElement> ref = new WeakReference<>(leak(act));
        update();
        for (int i = 0; i < 20 && ref.get() != null; i++) {
            System.gc();
            Thread.sleep(20);
        }
        assertNull(ref.get());
    }

    UiElement leak(UiAction act) {
        UiElement e = box("tmp");
        e.getInteraction().setAction(act);
        update();
        e.removeFromParent();
        return e;
    }

    @Test
    public void clearedActionEnablesAgain() {
        UiAction act = new UiAction("Save", () -> {});
        act.setEnabled(false);
        UiElement e = box("a");
        e.getInteraction().setAction(act);
        e.getInteraction().setAction(null);
        assertTrue(e.isEnabled());
    }

    // ---- UiState
    static class App extends SimpleApplication {
        App() {
            super();
        }

        @Override
        public void simpleInitApp() {}
    }

    void inApp(java.util.function.BiConsumer<App, UiState> body) throws Exception {
        App app = new App();
        app.start(JmeContext.Type.Headless, true);
        try {
            UiState ui = new UiState();
            app.enqueue(() -> app.getStateManager().attach(ui)).get();
            Thread.sleep(300);
            Throwable t =
                    app.enqueue(
                                    () -> {
                                        try {
                                            body.accept(app, ui);
                                            return (Throwable) null;
                                        } catch (Throwable x) {
                                            return x;
                                        }
                                    })
                            .get();
            if (t != null) throw new AssertionError(t.toString(), t);
        } finally {
            app.stop(true);
        }
    }

    static com.jme3.input.RawInputListener listener(UiState ui) {
        try {
            java.lang.reflect.Field f = UiState.class.getDeclaredField("listener");
            f.setAccessible(true);
            return (com.jme3.input.RawInputListener) f.get(ui);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    public void stateAttachedAgain() throws Exception {
        inApp(
                (app, ui) -> {
                    UiRoot first = ui.getScreen();
                    app.getStateManager().detach(ui);
                    app.getStateManager().update(0.01f);
                    app.getStateManager().attach(ui);
                    app.getStateManager().update(0.01f);
                    assertNotSame(first, ui.getScreen());
                    assertAll(
                            () -> assertNull(first.getParent(), "old screen still attached"),
                            () -> assertEquals(2, layers(ui)));
                });
    }

    static int layers(UiState ui) {
        try {
            java.lang.reflect.Field f = UiInput.class.getDeclaredField("layers");
            f.setAccessible(true);
            return ((List<?>) f.get(ui.getInput())).size();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    public void modifierHeldWhileDisabled() throws Exception {
        inApp(
                (app, ui) -> {
                    listener(ui)
                            .onKeyEvent(
                                    new KeyInputEvent(KeyInput.KEY_LCONTROL, '\0', true, false));
                    ui.setEnabled(false);
                    ui.setEnabled(true);
                    assertEquals(0, ui.getInput().getModifiers());
                });
    }

    @Test
    public void modifiersComeFromTheEvents() throws Exception {
        inApp(
                (app, ui) -> {
                    KeyInputEvent evt = new KeyInputEvent(KeyInput.KEY_RSHIFT, '\0', false, false);
                    evt.setModifiers(KeyModifiers.SHIFT);
                    listener(ui).onKeyEvent(evt);
                    assertEquals(KeyEvent.SHIFT, ui.getInput().getModifiers());
                });
    }

    @Test
    public void typedAndComposedText() throws Exception {
        inApp(
                (app, ui) -> {
                    TextField field = new TextField("ab");
                    ui.getScreen().add(field);
                    app.getGuiNode().updateLogicalState(0);
                    app.getGuiNode().updateGeometricState();
                    assertFalse(app.getInputManager().isTextInputActive());
                    ui.getInput().setFocus(field, false);
                    ui.update(0.01f);
                    assertTrue(app.getInputManager().isTextInputActive());

                    listener(ui).onKeyEvent(new KeyInputEvent(KeyInput.KEY_END, '\0', true, false));
                    KeyInputEvent c = new KeyInputEvent(KeyInput.KEY_C, 'c', true, false);
                    listener(ui).onKeyEvent(c);
                    assertTrue(c.isConsumed(), "the game must not get typed keys");
                    assertEquals("ab", field.getValue());
                    listener(ui).onTextInput(new TextInputEvent("c"));
                    assertEquals("abc", field.getValue());

                    listener(ui).onTextEditing(new TextEditingEvent("ni", 2, 0));
                    listener(ui).onKeyEvent(new KeyInputEvent(KeyInput.KEY_BACK, '\0', true, false));
                    assertEquals("abc", field.getValue(), "backspace belongs to the input method");
                    float[] area = ui.getInput().getTextArea();
                    assertTrue(area[2] > 0 && area[3] > 0);
                    listener(ui).onTextEditing(new TextEditingEvent("", 0, 0));
                    listener(ui).onTextInput(new TextInputEvent("\u4f60"));
                    assertEquals("abc\u4f60", field.getValue());

                    ui.getInput().setFocus(null, false);
                    ui.update(0.01f);
                    assertFalse(app.getInputManager().isTextInputActive());
                });
    }

    @Test
    public void gamepadMovesFocusOnlyInMenus() throws Exception {
        inApp(
                (app, ui) -> {
                    Button first = new Button("a");
                    Button second = new Button("b");
                    second.onClick(e -> log.add("b"));
                    UiElement menu = new UiElement().add(first, second);
                    ui.getScreen().add(menu);
                    app.getGuiNode().updateLogicalState(0);
                    app.getGuiNode().updateGeometricState();
                    assertFalse(step(ui, NavigationEvent.Action.DOWN).isConsumed());

                    ui.getInput().addModal(menu, () -> log.add("closed"));
                    assertTrue(step(ui, NavigationEvent.Action.DOWN).isConsumed());
                    step(ui, NavigationEvent.Action.NEXT);
                    ui.getInput().setFocus(first, true);
                    step(ui, NavigationEvent.Action.DOWN);
                    assertSame(second, ui.getInput().getFocus());
                    step(ui, NavigationEvent.Action.ACCEPT);
                    step(ui, NavigationEvent.Action.CANCEL);
                    assertEquals(List.of("b", "closed"), log);
                });
    }

    static NavigationEvent step(UiState ui, NavigationEvent.Action action) {
        NavigationEvent evt = new NavigationEvent(action, true, new KeyInputEvent(0, '\0', true, false));
        listener(ui).onNavigation(evt);
        listener(ui).onNavigation(new NavigationEvent(action, false));
        return evt;
    }

    @Test
    public void cursorHiddenWhilePressed() throws Exception {
        inApp(
                (app, ui) -> {
                    app.getInputManager().setCursorVisible(true);
                    UiElement a = new UiElement().css("size: 100px; background: #fff");
                    ui.getScreen().add(a);
                    app.getGuiNode().updateLogicalState(0);
                    app.getGuiNode().updateGeometricState();
                    float h = app.getCamera().getHeight();
                    MouseButtonEvent d = new MouseButtonEvent(0, true, 50, (int) h - 50),
                            u = new MouseButtonEvent(0, false, 50, (int) h - 50);
                    listener(ui).onMouseButtonEvent(d);
                    assertSame(a, ui.getInput().getCaptured());
                    app.getInputManager().setCursorVisible(false);
                    listener(ui).onMouseButtonEvent(u);
                    app.getInputManager().setCursorVisible(true);
                    assertNull(ui.getInput().getCaptured());
                });
    }

    @Test
    public void noHoverWhileCursorHidden() throws Exception {
        inApp(
                (app, ui) -> {
                    app.getInputManager().setCursorVisible(false);
                    Geometry g = new Geometry("c", new Box(100, 100, 1));
                    app.getRootNode().attachChild(g);
                    Interaction.of(g).onState("hover", on -> log.add("hover " + on));
                    app.getRootNode().updateGeometricState();
                    ui.getInput().pointerMoved(10, 10);
                    log.clear();
                    app.getInputManager().setCursorVisible(false);
                    g.setLocalTranslation(0, 0, 500);
                    app.getRootNode().updateGeometricState();
                    ui.update(0.01f);
                    g.setLocalTranslation(0, 0, 0);
                    app.getRootNode().updateGeometricState();
                    ui.update(0.01f);
                    assertEquals(List.of(), log);
                });
    }

    @Test
    public void loadedSpatialCanListenAgain() throws Exception {
        Geometry c = cube(0, 0);
        c.setMaterial(new com.jme3.material.Material(AM, "Common/MatDefs/Misc/Unshaded.j3md"));
        Interaction.of(c);
        Geometry b = BinaryExporter.saveAndLoad(AM, c);
        c.removeFromParent();
        world.attachChild(b);
        Interaction.of(b).onClick(e -> log.add("loaded"));
        update();
        clickAt(200, 150);
        assertEquals(List.of("loaded"), log);
    }

    @Test
    public void partsStayInOrder() {
        // Each picture needs a part of its own.
        UiElement back = new UiElement().css("size: 50px; background-image: \"Common/Textures/MissingTexture.png\"");
        root.add(back);
        update();
        root.attachChildAt(new UiElement().css("size: 50px; background-image: "
                + "\"Common/Textures/MissingMaterial.png\""), 0);
        root.attachChildAt(new UiElement().css("size: 50px; background: #f00"), 0);
        for (int i = 0; i < 9; i++) {
            root.add(new UiElement().css("size: 50px; border-radius: 9px; overflow: hidden")
                    .add(new UiElement().css("size: 60px; background: #0f0")));
        }
        update();
        update();
        List<String> names = new ArrayList<>();
        for (Spatial child : root.getChildren()) {
            if (child.getName() != null && child.getName().contains(" batch ")) {
                names.add(child.getName().replaceAll(".* ", ""));
            }
        }
        List<String> sorted = new ArrayList<>(names);
        sorted.sort(null);
        assertTrue(names.size() > 1, "" + names);
        assertEquals(sorted, names);
    }
}
