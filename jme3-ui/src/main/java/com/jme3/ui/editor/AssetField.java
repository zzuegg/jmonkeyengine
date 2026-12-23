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

import com.jme3.ui.Narrator;
import com.jme3.ui.event.EventType;
import com.jme3.ui.event.PointerEvent;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Icon;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.Popup;
import com.jme3.ui.widget.ValueElement;
import java.util.List;

/**
 * Holds the name of an asset. The user drops an asset on it, or clicks it to
 * choose one. The value is an empty string while there is none. Style sheets
 * call it "asset-field".
 */
public class AssetField extends ValueElement<String> {

    private final AssetLibrary library;
    private final Asset.Kind kind;
    private final AssetPreview preview;
    private final Label label = new Label("");
    private final Button clear = new Button("");
    private final Popup popup = new Popup();
    private AssetBrowser browser;

    /**
     * Creates a field.
     *
     * @param library the assets to choose from
     * @param kind which assets are possible, or null for all
     * @param name the name of the first asset, or an empty string
     */
    public AssetField(AssetLibrary library, Asset.Kind kind, String name) {
        super("asset-field", name);
        this.library = library;
        this.kind = kind;
        preview = new AssetPreview(library);
        clear.add(new Icon("close"));
        clear.addClass("quiet");
        clear.onClick(e -> {
            e.consume();
            choose("");
        });
        popup.addClass("asset-popup");
        add(preview, label.css("flex: 1"), clear);
        getInteraction().setFocusable(true);
        onClick(e -> {
            e.consume();
            if (popup.isOpen()) {
                popup.close();
            } else {
                open();
            }
        });
        on(EventType.DRAG_OVER, e -> {
            if (isPossible(e)) {
                e.consume();
            }
        });
        on(EventType.DROP, e -> {
            if (isPossible(e)) {
                e.consume();
                choose(((Asset) e.getDragData()).getName());
            }
        });
        setValue(name);
    }

    private boolean isPossible(PointerEvent e) {
        return e.getDragData() instanceof Asset && isPossible((Asset) e.getDragData());
    }

    private boolean isPossible(Asset asset) {
        return asset.getKind() != Asset.Kind.FOLDER && (kind == null || asset.getKind() == kind);
    }

    private void choose(String name) {
        edit(name);
        finishEdit();
    }

    private void open() {
        if (browser == null) {
            browser = new AssetBrowser(library);
            browser.setFilter(this::isPossible);
            browser.onSelect(items -> {
                if (items.size() == 1 && isPossible(items.get(0))) {
                    choose(items.get(0).getName());
                }
            });
            browser.onOpen(asset -> popup.close());
            popup.add(browser);
        }
        popup.open(this, Popup.Side.BELOW);
        if (!getValue().isEmpty() && !isMixed()) {
            browser.reveal(new Asset(getValue()));
        } else {
            browser.setSelection(List.of());
        }
    }

    @Override
    protected String accept(String next) {
        return next == null ? "" : next;
    }

    @Override
    protected String getSpokenValue(Narrator narrator) {
        return label.getText();
    }

    @Override
    protected void onValueChanged() {
        boolean empty = getValue().isEmpty();
        Asset asset = empty || isMixed() ? null : new Asset(getValue());
        preview.setAsset(asset);
        preview.setShown(asset != null);
        clear.setShown(!empty || isMixed());
        setState("empty", empty && !isMixed());
        if (browser != null && asset == null) {
            // Or the user could not choose the same one again.
            browser.setSelection(List.of());
        }
        label.setText(isMixed() ? "\u2014" : empty ? "None" : asset.getFileName());
    }

    @Override
    protected void onDetached() {
        popup.close();
        super.onDetached();
    }
}
