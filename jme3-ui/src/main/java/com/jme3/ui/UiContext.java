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

import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.texture.Texture;
import com.jme3.ui.font.UiFont;
import com.jme3.ui.font.plugins.TrueTypeLoader;
import com.jme3.ui.style.ComputedStyle;
import com.jme3.ui.style.StyleResolver;
import com.jme3.ui.style.StyleSheet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the panels of an application share: style sheets, fonts, pictures and
 * the asset manager that loads them.
 */
public class UiContext {

    /** The asset name of the style sheet that new contexts start with. */
    public static final String DEFAULT_STYLE = "Interface/Styles/default.jss";

    /** The asset name of the style sheet for {@link #setHighContrast}. */
    public static final String HIGH_CONTRAST_STYLE = "Interface/Styles/high-contrast.jss";

    private final AssetManager assetManager;
    private final List<StyleSheet> sheets = new ArrayList<>();
    private final Map<String, UiFont> fonts = new HashMap<>();
    private final Map<String, Texture> textures = new HashMap<>();
    private StyleResolver resolver;
    private boolean linearOutput;
    private int version;
    private StyleSheet contrast;
    private float textScale = 1;
    private boolean reducedMotion;
    private Narrator narrator;
    private UiInput input = new UiInput();

    /**
     * Creates a context with the default style sheet.
     *
     * @param assetManager loads fonts, styles and pictures (not null)
     */
    public UiContext(AssetManager assetManager) {
        this(assetManager, true);
    }

    /**
     * Creates a context.
     *
     * @param assetManager loads fonts, styles and pictures (not null)
     * @param defaultStyle true to start with the default style sheet, false to
     *     start without any style
     */
    public UiContext(AssetManager assetManager, boolean defaultStyle) {
        this.assetManager = assetManager;
        registerLoaders(assetManager);
        if (defaultStyle) {
            addStyleSheet(DEFAULT_STYLE);
        }
    }

    /**
     * Teaches an asset manager to load style sheets and fonts. Contexts do this
     * for their own asset manager.
     *
     * @param assetManager the asset manager
     */
    public static void registerLoaders(AssetManager assetManager) {
        assetManager.registerLoader(StyleSheet.Loader.class, "jss");
        assetManager.registerLoader(TrueTypeLoader.class, "ttf", "otf");
    }

    /**
     * Returns the events and the focus that the panels share. Widgets use it to
     * open menus and to move the focus.
     *
     * @return the input (not null)
     */
    public UiInput getInput() {
        return input;
    }

    void setInput(UiInput input) {
        this.input = input;
    }

    /**
     * Returns the asset manager.
     *
     * @return the asset manager (not null)
     */
    public AssetManager getAssetManager() {
        return assetManager;
    }

    /**
     * Loads a style sheet and puts it on top of the others.
     *
     * @param assetName the name of the asset, usually ending with ".jss"
     */
    public void addStyleSheet(String assetName) {
        addStyleSheet(assetManager.loadAsset(new AssetKey<StyleSheet>(assetName)));
    }

    /**
     * Puts a style sheet on top of the others, so that it wins where rules are
     * equally specific.
     *
     * @param sheet the style sheet
     */
    public void addStyleSheet(StyleSheet sheet) {
        sheets.add(sheet);
        stylesChanged();
    }

    /**
     * Takes a style sheet away.
     *
     * @param sheet the style sheet
     */
    public void removeStyleSheet(StyleSheet sheet) {
        sheets.remove(sheet);
        stylesChanged();
    }

    /**
     * Takes all style sheets away, also the default one.
     */
    public void clearStyleSheets() {
        sheets.clear();
        stylesChanged();
    }

    private void stylesChanged() {
        resolver = null;
        version++;
    }

    /**
     * Makes everything easier to see: black and white, strong borders and a thick ring around what
     * has the focus. The style sheet {@link #HIGH_CONTRAST_STYLE} is then on top of all others.
     *
     * @param on true for more contrast
     */
    public void setHighContrast(boolean on) {
        if (on != isHighContrast()) {
            contrast =
                    on
                            ? assetManager.loadAsset(new AssetKey<StyleSheet>(HIGH_CONTRAST_STYLE))
                            : null;
            stylesChanged();
        }
    }

    /**
     * Tells whether everything has more contrast.
     *
     * @return true if it is on
     */
    public boolean isHighContrast() {
        return contrast != null;
    }

    /**
     * Makes all texts larger, and with them what is measured in "sp" by style sheets, such as the
     * height of fields. Pictures and gaps keep their size. To make everything larger, use {@link
     * UiState#setScale(float)}.
     *
     * @param scale the factor, usually from 1 to 2
     */
    public void setTextScale(float scale) {
        if (!(scale > 0) || scale == Float.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("The scale " + scale + " is not above 0");
        }
        if (scale != textScale) {
            textScale = scale;
            stylesChanged();
        }
    }

    /**
     * Returns how much larger the texts are.
     *
     * @return the factor
     */
    public float getTextScale() {
        return textScale;
    }

    /**
     * Shows changes at once instead of moving and fading, for people who get sick from motion.
     *
     * @param on true for less motion
     */
    public void setReducedMotion(boolean on) {
        reducedMotion = on;
    }

    /**
     * Tells whether changes are shown at once.
     *
     * @return true for less motion
     */
    public boolean isReducedMotion() {
        return reducedMotion;
    }

    /**
     * Sets who speaks what the user does.
     *
     * @param narrator the narrator, or null for none
     */
    public void setNarrator(Narrator narrator) {
        if (this.narrator != null && this.narrator != narrator) {
            this.narrator.leave();
        }
        this.narrator = narrator;
    }

    /**
     * Returns who speaks what the user does.
     *
     * @return the narrator, or null for none
     */
    public Narrator getNarrator() {
        return narrator;
    }

    /** Changes whenever all panels have to be done again. */
    int getVersion() {
        return version;
    }

    private StyleResolver resolver() {
        if (resolver == null) {
            List<StyleSheet> all = new ArrayList<>(sheets);
            if (contrast != null) {
                all.add(contrast);
            }
            resolver = new StyleResolver(all, textScale);
        }
        return resolver;
    }

    ComputedStyle resolve(UiElement element, ComputedStyle parent, UiRoot root) {
        return resolver().resolve(element, element.getTypes(), element.getInline(), parent,
                parent == null ? null : root.getStyle(), root.getWidth(), root.getHeight());
    }

    boolean isViewportStyled() {
        return resolver().usesViewport();
    }

    /** Tells whether a style passes on more to the elements inside than the one before. */
    boolean passesOnMore(ComputedStyle now, ComputedStyle before) {
        return resolver().passesOnMore(now, before);
    }

    boolean isStateStyled(String state) {
        return resolver().usesState(state, false);
    }

    /** Tells whether styles depend on the place of an element among the others. */
    boolean isPositionStyled(boolean forChildren) {
        return resolver().usesState("first-child", forChildren) || resolver().usesState("last-child", forChildren)
                || resolver().usesState("nth-child", forChildren);
    }

    boolean isStateStyledForChildren(String state) {
        return resolver().usesState(state, true);
    }

    /**
     * Loads a font, or returns it if it is loaded already.
     *
     * @param assetName the name of the asset
     * @return the font
     */
    public UiFont getFont(String assetName) {
        UiFont font = fonts.get(assetName);
        if (font == null) {
            font = assetManager.loadAsset(new AssetKey<UiFont>(assetName));
            fonts.put(assetName, font);
        }
        return font;
    }

    /**
     * Shows the glyphs that fonts have finished in the background. {@link
     * UiState} calls this once per frame.
     */
    public void update() {
        for (UiFont font : fonts.values()) {
            font.update();
        }
    }

    /**
     * Uses a font under a name, for fonts that do not come from an asset.
     *
     * @param name the name that styles use
     * @param font the font
     */
    public void setFont(String name, UiFont font) {
        fonts.put(name, font);
        version++;
    }

    /**
     * Loads a picture, or returns it if it is loaded already.
     *
     * @param assetName the name of the asset
     * @return the picture
     */
    public Texture getTexture(String assetName) {
        Texture texture = textures.get(assetName);
        if (texture == null) {
            TextureKey key = new TextureKey(assetName, true);
            key.setGenerateMips(true);
            texture = assetManager.loadTexture(key);
            texture.setMinFilter(Texture.MinFilter.Trilinear);
            textures.put(assetName, texture);
        }
        return texture;
    }

    /**
     * Uses a texture under a name, for example the output of a camera.
     *
     * @param name the name that styles use
     * @param texture the texture
     */
    public void setTexture(String name, Texture texture) {
        textures.put(name, texture);
        version++;
    }

    /**
     * Sets what the frame buffer expects. With gamma correction it takes linear
     * colors, and the shader converts the sRGB colors of styles.
     *
     * @param linear true if gamma correction is on
     */
    public void setLinearOutput(boolean linear) {
        if (linear != linearOutput) {
            linearOutput = linear;
            version++;
        }
    }

    /**
     * Tells what the frame buffer expects.
     *
     * @return true if gamma correction is on
     */
    public boolean isLinearOutput() {
        return linearOutput;
    }
}
