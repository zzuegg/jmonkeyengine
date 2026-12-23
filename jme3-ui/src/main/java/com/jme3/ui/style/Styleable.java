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
package com.jme3.ui.style;

/**
 * Something that selectors of a style sheet can match.
 */
public interface Styleable {

    /**
     * Checks the type name, such as "button". Elements also have the types of
     * the widgets they extend.
     *
     * @param type the type name
     * @return true if this element is of that type
     */
    boolean isStyleType(String type);

    /**
     * Returns the name that "#name" matches.
     *
     * @return the name, or null
     */
    String getStyleId();

    /**
     * Checks for a style class, which ".name" matches.
     *
     * @param styleClass the class
     * @return true if the element has it
     */
    boolean hasStyleClass(String styleClass);

    /**
     * Checks for a state, which ":name" matches.
     *
     * @param state the state, such as "hover"
     * @return true if the element is in that state
     */
    boolean hasState(String state);

    /**
     * Returns the element around this one.
     *
     * @return the parent, or null for the root
     */
    Styleable getStyleParent();

    /**
     * Returns the position among the siblings.
     *
     * @return the index, from 0
     */
    int getStyleIndex();

    /**
     * Returns the number of elements in the parent.
     *
     * @return the number of siblings, with this element
     */
    int getStyleSiblingCount();
}
