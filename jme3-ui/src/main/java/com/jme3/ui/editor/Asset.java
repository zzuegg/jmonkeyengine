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

import java.util.Locale;
import java.util.Map;

/**
 * A file or a folder that the asset manager can find.
 */
public final class Asset {

    /**
     * What an asset is used for.
     */
    public enum Kind {
        /** Contains other assets. */
        FOLDER("folder"),
        /** A picture that can be a texture. */
        IMAGE("image"),
        /** A material. */
        MATERIAL("material"),
        /** A model or another part of a scene. */
        MODEL("cube"),
        /** A sound or music. */
        SOUND("sound"),
        /** A font. */
        FONT("letter"),
        /** Something else. */
        OTHER("file");

        private final String icon;

        Kind(String icon) {
            this.icon = icon;
        }

        /**
         * Returns the symbol for assets of this kind.
         *
         * @return the name of an {@link com.jme3.ui.widget.Icon}
         */
        public String getIcon() {
            return icon;
        }
    }

    private static final Map<String, Kind> KINDS = Map.ofEntries(Map.entry("png", Kind.IMAGE),
            Map.entry("jpg", Kind.IMAGE), Map.entry("jpeg", Kind.IMAGE), Map.entry("bmp", Kind.IMAGE),
            Map.entry("gif", Kind.IMAGE), Map.entry("tga", Kind.IMAGE), Map.entry("dds", Kind.IMAGE),
            Map.entry("hdr", Kind.IMAGE), Map.entry("ktx", Kind.IMAGE), Map.entry("ktx2", Kind.IMAGE),
            Map.entry("pfm", Kind.IMAGE), Map.entry("webp", Kind.IMAGE), Map.entry("j3m", Kind.MATERIAL),
            Map.entry("j3o", Kind.MODEL), Map.entry("gltf", Kind.MODEL), Map.entry("glb", Kind.MODEL),
            Map.entry("obj", Kind.MODEL), Map.entry("fbx", Kind.MODEL), Map.entry("wav", Kind.SOUND),
            Map.entry("ogg", Kind.SOUND), Map.entry("ttf", Kind.FONT), Map.entry("otf", Kind.FONT),
            Map.entry("fnt", Kind.FONT));

    private final String name;
    private final Kind kind;

    /**
     * Creates an asset.
     *
     * @param name the name for the asset manager, such as
     *     "Textures/Wood.png"; the names of folders end with a slash
     */
    public Asset(String name) {
        this.name = name;
        if (name.isEmpty() || name.endsWith("/")) {
            kind = Kind.FOLDER;
        } else {
            String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            kind = KINDS.getOrDefault(extension, Kind.OTHER);
        }
    }

    /**
     * Returns the name for the asset manager.
     *
     * @return the full name; an empty string for the outermost folder
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the name without the folders.
     *
     * @return the name of the file
     */
    public String getFileName() {
        String path = kind == Kind.FOLDER && !name.isEmpty() ? name.substring(0, name.length() - 1) : name;
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /**
     * Returns what it is used for.
     *
     * @return the kind (not null)
     */
    public Kind getKind() {
        return kind;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Asset && ((Asset) other).name.equals(name);
    }

    @Override
    public int hashCode() {
        return name.hashCode();
    }

    @Override
    public String toString() {
        return name;
    }
}
