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

import java.util.ArrayList;
import java.util.List;

/**
 * The size of a grid column or row: a length, "auto" for the size of the
 * content, or a share of the free space such as "1fr".
 */
public final class TrackSize {

    private final Length length;
    private final float share;

    private TrackSize(Length length, float share) {
        this.length = length;
        this.share = share;
    }

    /**
     * Creates a track of a given size.
     *
     * @param length the size, or auto for the size of the content
     * @return the track size
     */
    public static TrackSize of(Length length) {
        return new TrackSize(length, 0);
    }

    /**
     * Creates a track that takes a share of the free space.
     *
     * @param share the share (greater than 0)
     * @return the track size
     */
    public static TrackSize fraction(float share) {
        return new TrackSize(Length.AUTO, share);
    }

    static List<TrackSize> parseList(String text) {
        List<TrackSize> tracks = new ArrayList<>();
        for (String part : Values.split(text, ' ')) {
            if (part.startsWith("repeat(")) {
                List<String> args = Values.split(part.substring(7, part.length() - 1), ',');
                if (args.size() != 2) {
                    throw new IllegalArgumentException("Expected repeat(count, sizes) instead of \"" + part + "\"");
                }
                List<TrackSize> inner = parseList(args.get(1));
                for (int i = 0; i < Integer.parseInt(args.get(0)); i++) {
                    tracks.addAll(inner);
                }
            } else if (part.endsWith("fr")) {
                tracks.add(fraction(Values.number(part.substring(0, part.length() - 2))));
            } else {
                tracks.add(of(Length.parse(part)));
            }
        }
        return tracks;
    }

    /**
     * Returns the fixed size.
     *
     * @return the length, which is auto for shares
     */
    public Length getLength() {
        return length;
    }

    /**
     * Returns the share of the free space.
     *
     * @return the share, or 0 if this is not a share
     */
    public float getShare() {
        return share;
    }

    TrackSize absolute(float em, float rem, float sp, float width, float height) {
        return share > 0 ? this : of(length.absolute(em, rem, sp, width, height));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof TrackSize && ((TrackSize) other).share == share
                && ((TrackSize) other).length.equals(length);
    }

    @Override
    public int hashCode() {
        return length.hashCode() * 31 + Float.hashCode(share);
    }
}
