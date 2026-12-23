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

import com.jme3.asset.AssetManager;
import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

/**
 * A scene of boxes that can be shown by the engine, and be lit exactly by following random
 * paths of light. Slow, but right, so it shows how good faster methods are.
 */
final class PathTracedBoxes {

    private static final double EPSILON = 1e-4;
    private static final int MAX_BOUNCES = 12;

    static final class Block {
        final double[] min;
        final double[] max;
        final double[] color;
        final double[] emission;

        Block(double[] min, double[] max, ColorRGBA color, ColorRGBA emission) {
            this.min = min;
            this.max = max;
            this.color = toArray(color);
            this.emission = toArray(emission);
        }
    }

    /** A rectangle that shines on one side. */
    private static final class Panel {
        final AreaLight light;
        final double[] center;
        final double[] right;
        final double[] up;
        final double[] front;
        final double area;

        Panel(AreaLight light) {
            this.light = light;
            center = toArray(light.getPosition());
            right = toArray(light.getHalfWidth(new Vector3f()));
            up = toArray(light.getHalfHeight(new Vector3f()));
            front = toArray(light.getRotation().mult(Vector3f.UNIT_Z));
            area = light.getWidth() * light.getHeight();
        }
    }

    final List<Block> blocks = new ArrayList<>();
    private DirectionalLight sun;
    private final List<PointLight> lamps = new ArrayList<>();
    private final List<Panel> panels = new ArrayList<>();
    private double[] sky = new double[3];

    private static double[] toArray(ColorRGBA color) {
        return new double[]{color.r, color.g, color.b};
    }

    private static double[] toArray(Vector3f v) {
        return new double[]{v.x, v.y, v.z};
    }

    PathTracedBoxes add(double x0, double y0, double z0, double x1, double y1, double z1, ColorRGBA color) {
        return add(x0, y0, z0, x1, y1, z1, color, ColorRGBA.Black);
    }

    PathTracedBoxes add(double x0, double y0, double z0, double x1, double y1, double z1, ColorRGBA color,
            ColorRGBA emission) {
        blocks.add(new Block(new double[]{x0, y0, z0}, new double[]{x1, y1, z1}, color, emission));
        return this;
    }

    PathTracedBoxes sun(DirectionalLight light) {
        sun = light;
        return this;
    }

    PathTracedBoxes lamp(PointLight light) {
        lamps.add(light);
        return this;
    }

    /** Adds a rectangle that shines on one side. It does not cast a shadow. */
    PathTracedBoxes panel(AreaLight light) {
        panels.add(new Panel(light));
        return this;
    }

    PathTracedBoxes sky(ColorRGBA color) {
        sky = toArray(color);
        return this;
    }

    ColorRGBA getSky() {
        return new ColorRGBA((float) sky[0], (float) sky[1], (float) sky[2], 1f);
    }

    /** Creates the objects and lights for the engine. */
    Node createNode(AssetManager assets) {
        Node node = new Node("Boxes");
        for (Block block : blocks) {
            Box box = new Box(new Vector3f((float) block.min[0], (float) block.min[1], (float) block.min[2]),
                    new Vector3f((float) block.max[0], (float) block.max[1], (float) block.max[2]));
            Geometry geometry = new Geometry("Box", box);
            Material material = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
            material.setColor("BaseColor", new ColorRGBA((float) block.color[0], (float) block.color[1], (float) block.color[2], 1f));
            material.setFloat("Metallic", 0f);
            material.setFloat("Roughness", 1f);
            if (block.emission[0] + block.emission[1] + block.emission[2] > 0) {
                material.setColor("Emissive", new ColorRGBA((float) block.emission[0], (float) block.emission[1], (float) block.emission[2], 1f));
                material.setFloat("EmissiveIntensity", 1f);
            }
            geometry.setMaterial(material);
            node.attachChild(geometry);
        }
        if (sun != null) {
            node.addLight(sun);
        }
        for (PointLight lamp : lamps) {
            node.addLight(lamp);
        }
        for (Panel panel : panels) {
            node.addLight(panel.light);
        }
        return node;
    }

    /**
     * Computes the light that surfaces reflect after it has bounced at least once, or came
     * from the sky or a glowing surface.
     */
    HdrRenderer.Frame traceBouncedLight(Camera camera, int width, int height, int samples) {
        HdrRenderer.Frame frame = new HdrRenderer.Frame(width, height);
        Vector3f eye = camera.getLocation();
        double[] origin = {eye.x, eye.y, eye.z};
        double top = camera.getFrustumTop() / camera.getFrustumNear();
        double side = camera.getFrustumRight() / camera.getFrustumNear();
        IntStream.range(0, height).parallel().forEach(y -> {
            SplittableRandom random = new SplittableRandom(y);
            for (int x = 0; x < width; x++) {
                double u = ((x + 0.5) / width * 2 - 1) * side;
                double v = ((y + 0.5) / height * 2 - 1) * top;
                Vector3f forward = camera.getDirection();
                Vector3f left = camera.getLeft();
                Vector3f up = camera.getUp();
                double[] d = normalize(new double[]{forward.x - left.x * u + up.x * v,
                    forward.y - left.y * u + up.y * v, forward.z - left.z * u + up.z * v});
                double[] sum = new double[3];
                double[] normal = new double[3];
                double[] t = new double[1];
                Block hit = trace(origin, d, normal, t, Double.MAX_VALUE);
                if (hit != null) {
                    double[] place = along(origin, d, t[0]);
                    for (int i = 0; i < samples; i++) {
                        follow(place, normal, random, sum);
                    }
                    for (int c = 0; c < 3; c++) {
                        frame.rgba[(y * width + x) * 4 + c] = (float) (sum[c] / samples * hit.color[c]);
                    }
                }
            }
        });
        return frame;
    }

    /** Adds the light of a random path that leaves a surface. */
    private void follow(double[] place, double[] normal, SplittableRandom random, double[] sum) {
        double[] p = place;
        double[] n = normal.clone();
        double[] share = {1, 1, 1};
        double[] t = new double[1];
        for (int bounce = 0; bounce < MAX_BOUNCES; bounce++) {
            double[] d = scatter(n, random);
            double[] start = along(p, n, EPSILON);
            Block hit = trace(start, d, n, t, Double.MAX_VALUE);
            if (hit == null) {
                for (int c = 0; c < 3; c++) {
                    sum[c] += share[c] * sky[c];
                }
                return;
            }
            p = along(start, d, t[0]);
            double[] direct = getDirectLight(p, n, random);
            for (int c = 0; c < 3; c++) {
                sum[c] += share[c] * (hit.emission[c] + hit.color[c] * direct[c] / Math.PI);
                share[c] *= hit.color[c];
            }
        }
    }

    private double[] getDirectLight(double[] p, double[] n, SplittableRandom random) {
        double[] light = new double[3];
        double[] start = along(p, n, EPSILON);
        if (sun != null) {
            Vector3f direction = sun.getDirection();
            double[] d = normalize(new double[]{-direction.x, -direction.y, -direction.z});
            double facing = dot(d, n);
            if (facing > 0 && trace(start, d, null, null, Double.MAX_VALUE) == null) {
                addLight(light, sun.getColor(), facing);
            }
        }
        for (PointLight lamp : lamps) {
            Vector3f position = lamp.getPosition();
            double[] d = {position.x - p[0], position.y - p[1], position.z - p[2]};
            double distance = Math.sqrt(dot(d, d));
            d = normalize(d);
            double facing = dot(d, n);
            if (facing > 0 && trace(start, d, null, null, distance) == null) {
                double part = distance * lamp.getInvRadius();
                addLight(light, lamp.getColor(), facing / (distance * distance) * Math.max(0, 1 - Math.pow(part, 4)));
            }
        }
        for (Panel panel : panels) {
            double u = random.nextDouble() * 2 - 1;
            double v = random.nextDouble() * 2 - 1;
            double[] d = new double[3];
            for (int i = 0; i < 3; i++) {
                d[i] = panel.center[i] + panel.right[i] * u + panel.up[i] * v - p[i];
            }
            double distance = Math.sqrt(dot(d, d));
            d = normalize(d);
            double facing = dot(d, n);
            double side = -dot(d, panel.front);
            if (facing > 0 && side > 0 && trace(start, d, null, null, distance) == null) {
                addLight(light, panel.light.getColor(), facing * side * panel.area / (distance * distance));
            }
        }
        return light;
    }

    private static void addLight(double[] light, ColorRGBA color, double factor) {
        light[0] += color.r * factor;
        light[1] += color.g * factor;
        light[2] += color.b * factor;
    }

    /** Finds the nearest block that a ray enters, and the normal there. */
    private Block trace(double[] o, double[] d, double[] normal, double[] distance, double limit) {
        double nearest = limit;
        Block found = null;
        int foundAxis = 0;
        for (int b = 0; b < blocks.size(); b++) {
            Block block = blocks.get(b);
            double enter = 0;
            double leave = nearest;
            int axis = -1;
            for (int i = 0; i < 3 && enter <= leave; i++) {
                double inverse = 1 / d[i];
                double t0 = ((inverse > 0 ? block.min[i] : block.max[i]) - o[i]) * inverse;
                double t1 = ((inverse > 0 ? block.max[i] : block.min[i]) - o[i]) * inverse;
                if (t0 > enter) {
                    enter = t0;
                    axis = i;
                }
                leave = Math.min(leave, t1);
            }
            if (axis >= 0 && enter <= leave && enter < nearest) {
                nearest = enter;
                found = block;
                foundAxis = axis;
                if (normal == null) {
                    return found;
                }
            }
        }
        if (found != null) {
            normal[0] = 0;
            normal[1] = 0;
            normal[2] = 0;
            normal[foundAxis] = d[foundAxis] > 0 ? -1 : 1;
            distance[0] = nearest;
        }
        return found;
    }

    /** Returns a random direction, more likely the closer to the normal. */
    private static double[] scatter(double[] n, SplittableRandom random) {
        double z = random.nextDouble() * 2 - 1;
        double angle = random.nextDouble() * 2 * Math.PI;
        double r = Math.sqrt(1 - z * z);
        return normalize(new double[]{n[0] + r * Math.cos(angle), n[1] + r * Math.sin(angle), n[2] + z * 0.99999});
    }

    private static double[] along(double[] p, double[] d, double t) {
        return new double[]{p[0] + d[0] * t, p[1] + d[1] * t, p[2] + d[2] * t};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] normalize(double[] v) {
        double length = Math.sqrt(dot(v, v));
        return new double[]{v[0] / length, v[1] / length, v[2] / length};
    }
}
