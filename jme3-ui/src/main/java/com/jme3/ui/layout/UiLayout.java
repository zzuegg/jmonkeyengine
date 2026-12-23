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
package com.jme3.ui.layout;

import com.jme3.math.Vector2f;
import com.jme3.ui.UiElement;

/**
 * Finds sizes and places for the children of an element. The built-in layouts
 * are chosen with the "display" style; other ones can be set on an element with
 * {@link UiElement#setLayout(UiLayout)}.
 */
public interface UiLayout {

    /**
     * Finds the size that the content would like to have.
     *
     * @param container the element whose children are laid out
     * @param availableWidth the width that the content may take, or infinity
     * @param availableHeight the height that the content may take, or infinity
     * @param store receives the size of the content
     */
    void measure(UiElement container, float availableWidth, float availableHeight, Vector2f store);

    /**
     * Places the children with {@link UiElement#arrange(float, float, float, float)}.
     *
     * @param container the element whose children are laid out
     * @param x the left edge of the content, in the container
     * @param y the top edge of the content, in the container
     * @param width the width of the content
     * @param height the height of the content
     */
    void arrange(UiElement container, float x, float y, float width, float height);
}
