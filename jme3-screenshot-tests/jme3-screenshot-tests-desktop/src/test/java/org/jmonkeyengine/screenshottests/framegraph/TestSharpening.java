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
package org.jmonkeyengine.screenshottests.framegraph;

import com.jme3.app.SimpleApplication;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.post.technique.Sharpening;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Quad;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.texture.image.ImageRaster;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Blurs a picture by a known amount, and checks that sharpening brings it closer to the original.
 */
@Tag("integration")
class TestSharpening {

    private static final int WIDTH = 256;
    private static final int HEIGHT = 192;

    private float[] original;
    private float[] blurred;

    /** The picture in steps that are equal for the eye, three values for each pixel. */
    private static float[] load(SimpleApplication app) {
        Image image = app.getAssetManager().loadTexture("Textures/Terrain/BrickWall/BrickWall.jpg").getImage();
        ImageRaster raster = ImageRaster.create(image);
        float[] result = new float[WIDTH * HEIGHT * 3];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                ColorRGBA color = raster.getPixel(x, y);
                int i = (y * WIDTH + x) * 3;
                // The color of the raster is linear.
                result[i] = display(color.r);
                result[i + 1] = display(color.g);
                result[i + 2] = display(color.b);
                if (x < 48 && y < 48) {
                    // An even area with noise that is too faint to see
                    float value = 0.5f + ((x * 7 + y * 3) % 5 - 2) * 0.5f / 255f;
                    result[i] = value;
                    result[i + 1] = value;
                    result[i + 2] = value;
                }
            }
        }
        return result;
    }

    private static float display(float linear) {
        return (float) Math.pow(Math.max(linear, 0f), 1 / 2.2);
    }

    private static float[] blur(float[] picture, double radius) {
        float[] result = new float[picture.length];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                double[] sum = new double[3];
                double weights = 0;
                for (int j = -3; j <= 3; j++) {
                    for (int k = -3; k <= 3; k++) {
                        int px = Math.min(WIDTH - 1, Math.max(0, x + k));
                        int py = Math.min(HEIGHT - 1, Math.max(0, y + j));
                        double weight = Math.exp(-(j * j + k * k) / (2 * radius * radius));
                        weights += weight;
                        for (int c = 0; c < 3; c++) {
                            sum[c] += weight * picture[(py * WIDTH + px) * 3 + c];
                        }
                    }
                }
                for (int c = 0; c < 3; c++) {
                    result[(y * WIDTH + x) * 3 + c] = (float) (sum[c] / weights);
                }
            }
        }
        return result;
    }

    private static boolean isEven(int x, int y) {
        return x < 44 && y < 44;
    }

    private void setUp(SimpleApplication app, FrameGraph[] graph) {
        original = load(app);
        blurred = blur(original, 0.7);
        for (int y = 0; y < 48; y++) {
            for (int x = 0; x < 48; x++) {
                for (int c = 0; c < 3; c++) {
                    int i = (y * WIDTH + x) * 3 + c;
                    blurred[i] = original[i];
                }
            }
        }
        ByteBuffer bytes = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 16);
        for (int i = 0; i < WIDTH * HEIGHT; i++) {
            for (int c = 0; c < 3; c++) {
                bytes.putFloat((float) Math.pow(blurred[i * 3 + c], 2.2));
            }
            bytes.putFloat(1f);
        }
        bytes.flip();
        Texture2D texture = new Texture2D(new Image(Image.Format.RGBA32F, WIDTH, HEIGHT, bytes, ColorSpace.Linear));
        texture.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        texture.setMagFilter(Texture.MagFilter.Nearest);
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        material.setTexture("ColorMap", texture);
        Geometry quad = new Geometry("Picture", new Quad(WIDTH, HEIGHT));
        quad.setMaterial(material);
        quad.setQueueBucket(RenderQueue.Bucket.Opaque);
        app.getCamera().setParallelProjection(true);
        app.getCamera().setFrustum(1f, 100f, -WIDTH / 2f, WIDTH / 2f, HEIGHT / 2f, -HEIGHT / 2f);
        quad.setLocalTranslation(-WIDTH / 2f, -HEIGHT / 2f, 0f);
        app.getRootNode().attachChild(quad);
        graph[0] = new FrameGraph(app.getAssetManager());
        app.getViewPort().setPipeline(graph[0]);
    }

    private double getError(float[] picture) {
        double sum = 0;
        int count = 0;
        for (int y = 4; y < HEIGHT - 4; y++) {
            for (int x = 52; x < WIDTH - 4; x++) {
                for (int c = 0; c < 3; c++) {
                    int i = (y * WIDTH + x) * 3 + c;
                    double difference = picture[i] - original[i];
                    sum += difference * difference;
                    count++;
                }
            }
        }
        return Math.sqrt(sum / count);
    }

    private static float[] toPicture(HdrRenderer.Frame frame) {
        float[] result = new float[WIDTH * HEIGHT * 3];
        for (int i = 0; i < result.length; i++) {
            result[i] = display(frame.rgba[i / 3 * 4 + i % 3]);
        }
        return result;
    }

    /** Checks that there are no lines beside edges, and that nothing appears in even areas. */
    private void checkSideEffects(float[] picture, String name) {
        for (int y = 1; y < HEIGHT - 1; y++) {
            for (int x = 1; x < WIDTH - 1; x++) {
                for (int c = 0; c < 3; c++) {
                    float smallest = 1f;
                    float largest = 0f;
                    for (int j = -1; j <= 1; j++) {
                        for (int k = -1; k <= 1; k++) {
                            float value = blurred[((y + j) * WIDTH + x + k) * 3 + c];
                            smallest = Math.min(smallest, value);
                            largest = Math.max(largest, value);
                        }
                    }
                    int i = (y * WIDTH + x) * 3 + c;
                    assertTrue(picture[i] >= smallest - 2e-3f && picture[i] <= largest + 2e-3f,
                            name + " leaves the range of the pixels around " + x + ", " + y);
                    if (isEven(x, y)) {
                        assertEquals(blurred[i], picture[i], 2e-3f, name + " adds noise at " + x + ", " + y);
                    }
                }
            }
        }
    }

    @Test
    void restoresBlurredPicture() throws Exception {
        FrameGraph[] graph = new FrameGraph[1];
        Sharpening sharpening = new Sharpening();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> { });
        steps.add(app -> {
            sharpening.setStrength(0f);
            graph[0].setTechnique(RenderSlots.SHARPENING, sharpening);
        });
        for (Quality quality : Quality.values()) {
            steps.add(app -> {
                sharpening.setQuality(quality);
                sharpening.setStrength(1f);
            });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> setUp(app, graph), steps);
        double before = getError(toPicture(frames.get(0)));
        assertEquals(getError(blurred), before, 1e-3, "The picture is not drawn as it is.");
        assertEquals(before, getError(toPicture(frames.get(1))), 1e-6, "A strength of 0 changes the picture.");
        double last = before * 0.8;
        System.out.println("Sharpening, before: " + before);
        for (Quality quality : Quality.values()) {
            HdrRenderer.Frame frame = frames.get(2 + quality.ordinal());
            frame.save("sharpening-" + quality, 1f);
            float[] picture = toPicture(frame);
            double error = getError(picture);
            System.out.println("Sharpening, " + quality + ": " + error);
            checkSideEffects(picture, quality.toString());
            assertTrue(error < last, quality + " has an error of " + error + ", more than " + last);
            last = error * 1.01;
        }
    }
}
