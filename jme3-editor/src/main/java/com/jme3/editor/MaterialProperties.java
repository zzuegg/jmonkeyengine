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
package com.jme3.editor;

import com.jme3.asset.AssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.shader.VarType;
import com.jme3.texture.Texture;
import com.jme3.ui.editor.Asset;
import com.jme3.ui.editor.History;
import com.jme3.ui.editor.PropertyPanel;
import com.jme3.ui.widget.Dropdown;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Shows the parameters that a material uses, and lets the user add others.
 * Modern materials have about a hundred, so those that nobody has changed are
 * not listed.
 */
final class MaterialProperties {

    private static final Logger LOGGER = Logger.getLogger(MaterialProperties.class.getName());

    /** What nearly everybody changes, so it is always listed. */
    private static final Set<String> USUAL = Set.of("BaseColor", "Metallic", "Roughness", "Color", "Diffuse", "Ambient",
            "Specular", "Shininess");

    private final PropertyPanel panel;
    private final AssetManager assetManager;
    private final History history;
    private final Map<Material, Set<String>> opened;

    /**
     * Creates the rows.
     *
     * @param panel where the rows go
     * @param assetManager loads textures
     * @param history remembers the changes
     * @param opened what is shown although a material does not use it
     */
    MaterialProperties(PropertyPanel panel, AssetManager assetManager, History history,
            Map<Material, Set<String>> opened) {
        this.panel = panel;
        this.assetManager = assetManager;
        this.history = history;
        this.opened = opened;
    }

    void show(Material material, boolean canAdd) {
        List<MatParam> definitions = new ArrayList<>(material.getMaterialDef().getMaterialParams());
        definitions.sort(Comparator.comparing(MatParam::getName));
        Set<String> extra = opened.getOrDefault(material, Set.of());
        List<MatParam> others = new ArrayList<>();
        for (MatParam definition : definitions) {
            String name = definition.getName();
            boolean texture = definition.getVarType() == VarType.Texture2D;
            // Undoing can take away a parameter that was added.
            boolean asked = extra.contains(name) && (texture || material.getParam(name) != null);
            if (!asked && !isInteresting(material, definition)) {
                if (material.getParam(name) != null || texture || firstValue(definition) != null) {
                    others.add(definition);
                }
            } else if (texture) {
                texture(material, name);
            } else {
                value(material, definition);
            }
        }
        if (canAdd && !others.isEmpty()) {
            chooser(material, others);
        }
    }

    /** Tells whether a parameter is used, and is not only there with its first value. */
    private static boolean isInteresting(Material material, MatParam definition) {
        Object value = material.getParamValue(definition.getName());
        return value != null && (USUAL.contains(definition.getName()) || !value.equals(definition.getValue()));
    }

    private void value(Material material, MatParam definition) {
        String name = definition.getName();
        Object value = material.getParamValue(name);
        if (value instanceof Float) {
            panel.number(words(name), this.<Float>param(material, name)::get,
                    v -> material.setFloat(name, (float) v)).setStep(0.01);
        } else if (value instanceof Boolean) {
            panel.flag(words(name), param(material, name), v -> material.setBoolean(name, v));
        } else if (value instanceof Integer) {
            panel.number(words(name), this.<Integer>param(material, name)::get,
                    v -> material.setInt(name, (int) v)).setDecimals(0).setStep(0.2);
        } else if (value instanceof ColorRGBA) {
            panel.color(words(name), param(material, name), v -> material.setColor(name, v));
        } else if (value instanceof Vector3f) {
            panel.vector(words(name), 0.01, param(material, name), v -> material.setVector3(name, v));
        }
    }

    /** Reads a parameter. The last value stays while undoing has taken the parameter away. */
    private <T> Supplier<T> param(Material material, String name) {
        AtomicReference<T> last = new AtomicReference<>(material.getParamValue(name));
        return () -> {
            T now = material.getParamValue(name);
            if (now != null) {
                last.set(now);
            }
            return last.get();
        };
    }

    private void texture(Material material, String name) {
        // Textures inside of models can't be loaded again, so all that were used are kept.
        Map<String, Texture> known = new HashMap<>();
        // The coordinates of a model fit to textures that were loaded the same way.
        boolean[] flipped = {true};
        for (MatParam param : material.getParams()) {
            if (param.getValue() instanceof Texture && ((Texture) param.getValue()).getKey() instanceof TextureKey) {
                flipped[0] = ((TextureKey) ((Texture) param.getValue()).getKey()).isFlipY();
            }
        }
        panel.asset(words(name), Asset.Kind.IMAGE, () -> {
            Texture texture = material.getParamValue(name);
            if (texture == null) {
                return "";
            }
            String key = texture.getKey() == null ? words(name) + " (no file)" : texture.getKey().getName();
            known.put(key, texture);
            return key;
        }, asset -> {
            // The row stays, so that another texture can be chosen.
            opened.computeIfAbsent(material, m -> new HashSet<>()).add(name);
            if (asset.isEmpty()) {
                material.clearParam(name);
                return;
            }
            Texture texture = known.get(asset);
            if (texture == null) {
                try {
                    TextureKey key = new TextureKey(asset, flipped[0]);
                    // Like material files, or else it flickers in the distance.
                    key.setGenerateMips(true);
                    texture = assetManager.loadTexture(key);
                } catch (RuntimeException ex) {
                    // A damaged file must not stop the editor. The field shows the old one again.
                    LOGGER.log(Level.WARNING, "Cannot use the texture " + asset, ex);
                    return;
                }
                texture.setWrap(Texture.WrapMode.Repeat);
            }
            material.setTexture(name, texture);
        });
    }

    private void chooser(Material material, List<MatParam> others) {
        String title = "Choose...";
        List<String> names = new ArrayList<>();
        names.add(title);
        others.forEach(param -> names.add(param.getName()));
        Dropdown<String> choice = new Dropdown<>(names, title, name -> name.equals(title) ? title : words(name));
        choice.setSearchable(true);
        choice.onChange(name -> {
            MatParam param = material.getMaterialDef().getMaterialParam(name);
            if (param == null) {
                return;
            }
            opened.computeIfAbsent(material, m -> new HashSet<>()).add(name);
            if (param.getVarType() == VarType.Texture2D || material.getParam(name) != null) {
                // The new row is enough.
                return;
            }
            Object value = firstValue(param);
            history.run("add " + words(name).toLowerCase(Locale.ROOT),
                    () -> material.setParam(name, param.getVarType(), value), () -> material.clearParam(name));
        });
        panel.row("Add parameter", choice);
    }

    /** Returns a value for a parameter that is added, or null if the editor can't edit it. */
    private static Object firstValue(MatParam param) {
        if (param.getValue() != null) {
            return param.getValue();
        }
        switch (param.getVarType()) {
            case Float:
                return 0f;
            case Int:
                return 0;
            case Boolean:
                return true;
            case Vector3:
                return new Vector3f();
            case Vector4:
                // The definitions don't tell colors from other vectors.
                return param.getName().matches(".*Color|Diffuse|Ambient|Specular|Emissive")
                        ? ColorRGBA.White.clone() : null;
            default:
                return null;
        }
    }

    /** Turns "BaseColorMap" into "Base color map". */
    static String words(String name) {
        String spaced = name.replaceAll("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])", " ");
        StringBuilder result = new StringBuilder();
        for (String word : spaced.split(" ")) {
            boolean initials = word.length() > 1 && word.equals(word.toUpperCase(Locale.ROOT));
            result.append(result.length() == 0 ? "" : " ")
                    .append(initials || result.length() == 0 ? word : word.toLowerCase(Locale.ROOT));
        }
        return result.toString();
    }
}
