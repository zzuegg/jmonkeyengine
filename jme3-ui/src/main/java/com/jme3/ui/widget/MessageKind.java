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

/**
 * What a message is about. It chooses the icon and the color.
 */
public enum MessageKind {
    /** Something to know. */
    INFO("info"),
    /** Something has worked. */
    SUCCESS("success"),
    /** Something that can become a problem. */
    WARNING("warning"),
    /** Something has failed. */
    ERROR("error"),
    /** A question. */
    QUESTION("help");

    private final String icon;

    MessageKind(String icon) {
        this.icon = icon;
    }

    /**
     * Returns the name of the icon.
     *
     * @return a name for {@link Icon}
     */
    public String getIcon() {
        return icon;
    }

    /**
     * Makes an element that shows the icon. Style sheets call it
     * "message-icon", with a class such as "warning".
     *
     * @return a new element
     */
    UiIconBox createIcon() {
        return new UiIconBox(this);
    }

    /** An icon with the class of its kind. */
    static final class UiIconBox extends Icon {
        UiIconBox(MessageKind kind) {
            super(kind.icon);
            addType("message-icon");
            addClass(kind.icon);
        }
    }
}
