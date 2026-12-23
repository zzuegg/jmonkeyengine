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

import com.jme3.ui.Painter;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiRoot;
import com.jme3.ui.widget.Icon;

/**
 * The small picture of an asset, or a symbol while there is none. Style sheets
 * call it "asset-preview".
 */
public class AssetPreview extends UiElement implements UiRoot.Updating {

    private final AssetLibrary library;
    private final Icon icon = new Icon("file");
    private Asset asset;
    private int version;

    /**
     * Creates a preview without an asset.
     *
     * @param library has the pictures
     */
    public AssetPreview(AssetLibrary library) {
        super("asset-preview");
        this.library = library;
        add(icon);
        icon.setShown(false);
    }

    /**
     * Shows another asset.
     *
     * @param asset the asset, or null for none
     */
    public void setAsset(Asset asset) {
        this.asset = asset;
        version = 0;
        if (asset != null) {
            icon.setSymbol(asset.getKind().getIcon());
        }
        icon.setShown(asset != null);
        requestPaint();
        update(0);
    }

    @Override
    protected void onAttached() {
        super.onAttached();
        getRoot().addUpdating(this);
        update(0);
    }

    @Override
    public void update(float tpf) {
        if (asset == null || getRoot() == null) {
            return;
        }
        int now = library.request(asset, getRoot().getContext().isLinearOutput());
        if (now != version) {
            version = now;
            icon.setShown(now == 0);
            requestPaint();
        }
    }

    @Override
    protected void paintContent(Painter painter) {
        if (asset != null && version != 0) {
            float size = Math.min(getContentWidth(), getContentHeight());
            library.paint(painter, asset, getContentLeft() + (getContentWidth() - size) / 2,
                    getContentTop() + (getContentHeight() - size) / 2, size, getCornerRadii());
        }
    }
}
