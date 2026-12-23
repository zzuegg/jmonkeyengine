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
package com.jme3.renderer.framegraph.technique;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.PixelReader;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.shader.VarType;
import com.jme3.texture.Image.Format;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds out which places the screen shows, without waiting for the GPU. A small picture of
 * positions arrives some frames later. Its pixels show other places in each frame, so that
 * nothing is missed for long.
 */
final class VisiblePoints {

    static final int COLUMNS = 96;
    static final int ROWS = 54;
    /** Readers that are not used for this many calls give their buffers back. */
    private static final int KEPT_CALLS = 600;

    /** Reads the points of one view port. */
    final class Reader {
        private PixelReader pixels;
        /** Where the camera was for each read. */
        private final ArrayDeque<Vector3f> locations = new ArrayDeque<>();
        private Vector3f location;
        private long call;

        private boolean create() {
            if (pixels == null) {
                pixels = renderer.createPixelReader();
                if (pixels == null) {
                    return false;
                }
                readers.add(this);
            }
            return true;
        }

        /** Gives the buffers back. The next {@link #observe} creates new ones. */
        void close() {
            if (pixels != null) {
                readers.remove(this);
                dispose();
            }
        }

        private void dispose() {
            pixels.dispose();
            pixels = null;
            locations.clear();
        }

        /** Tests whether points can arrive. */
        boolean isReading() {
            return pixels != null;
        }

        /**
         * Tells that the view is drawn. Also gives back the buffers of views that are gone.
         */
        void use() {
            call = ++calls;
            readers.removeIf(reader -> {
                if (calls - reader.call < KEPT_CALLS) {
                    return false;
                }
                reader.dispose();
                return true;
            });
        }

        /**
         * Adds passes that read the points of {@link FrameKeys#SCENE_DEPTH}. Does nothing if
         * the renderer can't do that.
         */
        void observe(FrameGraphBuilder builder) {
            if (!create()) {
                return;
            }
            FrameTexture visible = builder.createTexture("Visible points",
                    TextureDesc.fixed(Format.RGBA32F, COLUMNS, ROWS));
            builder.addPass("Visible points").write(visible).fullscreen(material)
                    .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH))
                    .prepare(context -> {
                        material.setParam("ViewToWorld", VarType.Matrix3,
                                context.getCamera().getViewMatrix().toRotationMatrix().transposeLocal());
                        int index = (int) (context.getFrame() % 64);
                        material.setVector2("Offset", new Vector2f((index * 0.7548777f) % 1f,
                                (index * 0.5698403f) % 1f));
                    });
            builder.addPass("Read visible points").modify(visible).keep().execute(context -> {
                if (create() && pixels.start(context.getFrameBuffer(), Format.RGBA32F)) {
                    locations.addLast(context.getCamera().getLocation().clone());
                }
            });
        }

        /**
         * Looks for a new picture. {@link #getPoint} reads from it until the next call for any
         * reader.
         */
        boolean poll() {
            if (pixels == null) {
                return false;
            }
            while (locations.size() > pixels.getPendingReads()) {
                locations.removeFirst();
            }
            if (!pixels.poll(points)) {
                return false;
            }
            location = locations.removeFirst();
            return true;
        }

        /**
         * Returns a position in the world.
         *
         * @param store receives the position
         * @return false if there is nothing
         */
        boolean getPoint(int column, int row, Vector3f store) {
            int index = (row * COLUMNS + column) * 16;
            if (!(points.getFloat(index + 12) > 0.5f)) {
                return false;
            }
            store.set(points.getFloat(index), points.getFloat(index + 4), points.getFloat(index + 8))
                    .addLocal(location);
            return true;
        }
    }

    private final Renderer renderer;
    private final Material material;
    private final ByteBuffer points = BufferUtils.createByteBuffer(COLUMNS * ROWS * 16);
    /** Those with buffers, also if their view port is gone. */
    private final List<Reader> readers = new ArrayList<>();
    /** Counts the frames of all views. */
    private long calls;

    VisiblePoints(AssetManager assetManager, Renderer renderer) {
        this.renderer = renderer;
        material = new Material(assetManager, "Common/MatDefs/FrameGraph/VisiblePoints.j3md");
    }

    void dispose() {
        readers.forEach(Reader::dispose);
        readers.clear();
    }
}
