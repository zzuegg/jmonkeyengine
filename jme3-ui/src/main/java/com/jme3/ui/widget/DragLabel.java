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

import com.jme3.math.Vector2f;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiInput;
import com.jme3.ui.UiRoot;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.style.Styles;

/**
 * Follows the pointer during drag and drop and shows what is dragged. Style
 * sheets call it "drag-label". It has the state "accepted" while the pointer is
 * over something that takes the data.
 */
public final class DragLabel extends UiElement implements UiRoot.Updating {

    private static final float BESIDE = 14;

    private final Object data;

    private DragLabel(Object data) {
        super("drag-label");
        this.data = data;
        css("position: absolute; pointer-events: none; z-index: 1100");
    }

    /**
     * Turns a drag into drag and drop, and shows what it carries. Call this
     * when the drag starts.
     *
     * @param event the event of the start
     * @param root the panel in which the user drags
     * @param data what is dragged, for {@link PointerEvent#getDragData()}
     * @param content what to show, for example a label
     */
    public static void start(PointerEvent event, UiRoot root, Object data, UiElement... content) {
        event.consume();
        event.setDragData(data);
        DragLabel label = new DragLabel(data);
        label.add(content);
        root.add(label);
        root.addUpdating(label);
        label.update(0);
    }

    @Override
    public void update(float tpf) {
        UiInput input = getRoot().getContext().getInput();
        if (input.getDragData() != data) {
            getRoot().removeUpdating(this);
            removeFromParent();
            return;
        }
        setState("accepted", input.isDropAccepted());
        Vector2f p = input.getPointer(getRoot());
        if (p != null) {
            set(Styles.TRANSLATE_X, p.x + BESIDE);
            set(Styles.TRANSLATE_Y, p.y + BESIDE);
        }
    }
}
