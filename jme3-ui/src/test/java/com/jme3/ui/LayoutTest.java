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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.math.Quaternion;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests layouts and picking, without a renderer.
 */
public class LayoutTest {

    private UiContext context;
    private UiRoot root;

    /**
     * Creates an empty panel without any style.
     */
    @BeforeEach
    public void setUp() {
        DesktopAssetManager assets = new DesktopAssetManager(true);
        context = new UiContext(assets, false);
        root = new UiRoot(context, 400, 300);
    }

    private static UiElement box(String css) {
        return new UiElement().css(css);
    }

    private void update() {
        root.updateLogicalState(0);
        root.updateGeometricState();
    }

    private static void check(UiElement e, float x, float y, float width, float height) {
        String actual = e.getX() + ", " + e.getY() + ", " + e.getWidth() + ", " + e.getHeight();
        assertEquals(x + ", " + y + ", " + width + ", " + height, actual);
    }

    @Test
    public void testColumnStretchesAndGrows() {
        root.css("padding: 10px; gap: 5px");
        UiElement a = box("height: 40px");
        UiElement b = box("flex: 1");
        UiElement c = box("flex: 2; margin: 0 10px");
        root.add(a, b, c);
        update();
        check(a, 10, 10, 380, 40);
        check(b, 10, 55, 380, 77);
        check(c, 20, 137, 360, 153);
    }

    @Test
    public void testRowAlignsAndJustifies() {
        root.css("flex-direction: row; align-items: center; justify-content: space-between");
        UiElement a = box("size: 50px 20px");
        UiElement b = box("size: 50px 40px; align-self: end");
        UiElement c = box("size: 50px 60px; top: 3px");
        root.add(a, b, c);
        update();
        check(a, 0, 140, 50, 20);
        check(b, 175, 260, 50, 40);
        check(c, 350, 123, 50, 60);
    }

    @Test
    public void testShrinkRespectsMinimum() {
        root.css("flex-direction: row; align-items: start");
        UiElement a = box("size: 300px 10px; min-width: 250px");
        UiElement b = box("size: 300px 10px");
        root.add(a, b);
        update();
        check(a, 0, 0, 250, 10);
        check(b, 250, 0, 150, 10);
    }

    @Test
    public void testWrapAndAutoMargin() {
        UiElement row = box("flex-direction: row; flex-wrap: wrap; gap: 10px; align-items: start");
        UiElement a = box("size: 200px 20px");
        UiElement b = box("size: 200px 30px");
        UiElement c = box("size: 100px 20px");
        UiElement d = box("size: 100px 20px; margin-left: auto");
        root.add(row.add(a, b, c, d));
        update();
        check(row, 0, 0, 400, 90);
        check(a, 0, 0, 200, 20);
        check(b, 0, 30, 200, 30);
        check(c, 210, 30, 100, 20);
        check(d, 300, 70, 100, 20);
    }

    @Test
    public void testGrowingContentDoesNotWidenItsContainer() {
        UiElement outer = box("align-self: start");
        UiElement row = box("flex-direction: row");
        UiElement text = box("flex: 1").add(box("size: 80px 20px"));
        root.add(outer.add(row.add(text, box("size: 10px 20px")), box("size: 120px 10px")));
        update();
        check(outer, 0, 0, 120, 30);
        check(text, 0, 0, 110, 20);
    }

    @Test
    public void testNestedContentDecidesSize() {
        UiElement outer = box("align-self: start; padding: 4px; border-width: 1px; flex-direction: row");
        UiElement inner = box("size: 30px 40px; margin: 2px");
        root.add(outer.add(inner));
        update();
        check(outer, 0, 0, 44, 54);
        check(inner, 7, 7, 30, 40);
    }

    @Test
    public void testAbsoluteAndHidden() {
        UiElement a = box("position: absolute; right: 10px; bottom: 5px; size: 25% 20px");
        UiElement b = box("position: absolute; inset: 10px 20px");
        UiElement c = box("display: none; size: 50px");
        UiElement d = box("size: 50px");
        root.add(a, b, c, d);
        update();
        check(a, 290, 275, 100, 20);
        check(b, 20, 10, 360, 280);
        check(d, 0, 0, 50, 50);
    }

    @Test
    public void testGrid() {
        root.css("display: grid; grid-columns: 100px 1fr 2fr; gap: 10px");
        UiElement a = box("height: 20px");
        UiElement b = box("height: 30px");
        UiElement c = box("");
        UiElement d = box("height: 10px; column-span: 2");
        UiElement e = box("height: 10px; column-span: 2");
        root.add(a, b, c, d, e);
        update();
        check(a, 0, 0, 100, 20);
        check(b, 110, 0, 93, 30);
        check(c, 213, 0, 187, 30);
        check(d, 0, 40, 203, 10);
        check(e, 0, 60, 203, 10);
    }

    @Test
    public void testChangesAreFollowed() {
        UiElement a = box("height: 20px");
        UiElement b = box("height: 20px");
        root.add(a, b);
        update();
        a.css("height: 50px");
        update();
        check(b, 0, 50, 400, 20);
        a.setShown(false);
        update();
        check(b, 0, 0, 400, 20);
        a.removeFromParent();
        a.setShown(true);
        root.add(a);
        update();
        check(a, 0, 20, 400, 50);
    }

    @Test
    public void testPicking() {
        UiElement panel = box("background: #fff; margin: 50px; flex: 1; overflow: hidden");
        UiElement inside = box("background: #000; size: 40px; border-radius: 20px; margin: 10px");
        UiElement outside = box("background: #000; position: absolute; left: -30px; top: 0; size: 60px 20px");
        root.add(panel.add(inside, outside));
        update();
        assertNull(pick(5, 5));
        assertSame(panel, pick(200, 200));
        assertSame(inside, pick(80, 80));
        assertSame(panel, pick(98, 98), "the corner is round");
        assertNull(pick(45, 55), "the overflow is cut off");
        assertSame(outside, pick(55, 55));
        panel.setScroll(0, 20);
        update();
        assertSame(inside, pick(80, 60));
    }

    @Test
    public void testPickingIn3D() {
        UiElement panel = box("background: #fff; size: 100px; margin: 50px");
        root.add(panel);
        root.setLocalRotation(new Quaternion().fromAngleAxis(0.5f, Vector3f.UNIT_Y));
        root.setLocalScale(0.1f);
        root.setLocalTranslation(3, 4, 5);
        update();
        Vector3f point = panel.localToWorld(new Vector3f(20, -30, 0), null);
        Vector3f eye = new Vector3f(1, 2, 60);
        UiRoot.Hit hit = root.pick(new Ray(eye, point.subtract(eye).normalizeLocal()));
        assertNotNull(hit);
        assertSame(panel, hit.getElement());
        Vector2f local = hit.getLocalPoint();
        assertEquals(20, local.x, 0.01f);
        assertEquals(30, local.y, 0.01f);
        assertEquals(eye.distance(point), hit.getDistance(), 0.01f);
    }

    @Test
    public void testPickingTiltedElement() {
        UiElement card = box("background: #fff; size: 100px; rotate-y: 60deg");
        root.add(card);
        update();
        // Seen from the front, the card is half as wide, around its center.
        assertNull(pick(20, 50));
        assertSame(card, pick(30, 50));
        assertSame(card, pick(70, 50));
        assertNull(pick(80, 50));
    }

    private UiElement pick(float x, float y) {
        UiRoot.Hit hit = root.pick(new Ray(new Vector3f(x, -y, 1000), new Vector3f(0, 0, -1)));
        return hit == null ? null : hit.getElement();
    }
}
