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

import com.jme3.light.LightList;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.material.Technique;
import com.jme3.material.TechniqueDef;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.IlluminationGrid;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.scene.Geometry;

/**
 * Coarse shadow maps of the sun for the surfaces that light probes see. Those of the view are
 * no help, because they leave out what is behind the camera.
 */
final class ProbeSunShadows {

    static final int MAP_SIZE = 512;
    /** An empty edge, so that a map is still good after the camera has moved a little. */
    private static final double MARGIN = 1.3;
    private static final String TECHNIQUE = "PreShadow";

    /** The shadow map of a level. */
    /**
     * How many frames pass before the first map is drawn again because an object moves. The
     * other ones wait twice as long each.
     */
    private static final int OBJECT_INTERVAL = 4;

    private static final class Map {
        final Vector3f right = new Vector3f();
        final Vector3f up = new Vector3f();
        final Vector3f forward = new Vector3f();
        double x;
        double y;
        double z;
        double halfSize;
        double near;
        double far;
        /** Of the whole scene, and of the objects that are in this map. */
        long sceneState;
        long state;
        /** When it was rendered. */
        long frame;
        boolean rendered;
    }

    private final Map[] maps;
    private final Vector4f[] axes = new Vector4f[IlluminationGrid.MAX_LEVELS * 3];
    private final Vector3f direction = new Vector3f();
    private final Vector3f center = new Vector3f();
    private final RenderState state = new RenderState();
    private final LightList noLights = new LightList(new Geometry("Probe sun shadows"));
    private final Camera camera = new Camera(MAP_SIZE, MAP_SIZE);
    private final ProbeMeshes meshes = new ProbeMeshes();
    private long frame;

    ProbeSunShadows(int levels, double reach) {
        maps = new Map[levels];
        for (int i = 0; i < levels; i++) {
            maps[i] = new Map();
            maps[i].halfSize = reach * (1 << i) * MARGIN;
        }
        for (int i = 0; i < axes.length; i++) {
            axes[i] = new Vector4f(0f, 0f, 0f, 0f);
        }
        state.setFaceCullMode(RenderState.FaceCullMode.Off);
        state.setColorWrite(false);
        state.setDepthTest(true);
        state.setDepthWrite(true);
    }

    static int getRows(int levels) {
        return (levels + 1) / 2;
    }

    void reset() {
        for (Map map : maps) {
            map.rendered = false;
        }
    }

    /**
     * Renders the maps that are missing, and one that is outdated.
     */
    void render(PassContext context, ProbeScene scene, Vector3f sunDirection, Vector3f view,
            Material otherMaterial) {
        direction.set(sunDirection).normalizeLocal();
        frame++;
        int next = -1;
        double longest = 0;
        for (int i = 0; i < maps.length; i++) {
            Map map = maps[i];
            if (!map.rendered) {
                renderMap(context, i, scene, view, otherMaterial);
                continue;
            }
            // Larger maps can wait longer, but none forever, even if the sun moves all the time.
            double waited = (double) (frame - map.frame) / (1 << i);
            if (waited > longest && (isMisplaced(map, view) || waited >= OBJECT_INTERVAL && hasChanged(map, scene))) {
                next = i;
                longest = waited;
            }
        }
        if (next >= 0) {
            renderMap(context, next, scene, view, otherMaterial);
        }
    }

    private boolean isMisplaced(Map map, Vector3f view) {
        double slack = map.halfSize * (1 - 1 / MARGIN);
        return !map.forward.equals(direction) || Math.abs(view.x - map.x) > slack
                || Math.abs(view.y - map.y) > slack || Math.abs(view.z - map.z) > slack;
    }

    private static boolean hasChanged(Map map, ProbeScene scene) {
        if (map.sceneState == scene.state) {
            return false;
        }
        if (map.state != getState(map, scene)) {
            return true;
        }
        // Something changed elsewhere.
        map.sceneState = scene.state;
        return false;
    }

    private static long getState(Map map, ProbeScene scene) {
        long state = 0;
        for (int i = 0; i < scene.items.size(); i++) {
            ProbeScene.Item item = scene.items.get(i);
            if (isVisible(map, item)) {
                state += ProbeScene.scramble(item.state);
            }
        }
        return state;
    }

    /** Something smaller than a texel changes nothing. */
    private static boolean isVisible(Map map, ProbeScene.Item item) {
        return touches(map, item) && item.radius * MAP_SIZE > map.halfSize * 2;
    }

    private void renderMap(PassContext context, int level, ProbeScene scene, Vector3f view, Material otherMaterial) {
        Map map = maps[level];
        map.forward.set(direction);
        Vector3f axis = Math.abs(direction.y) > 0.9f ? Vector3f.UNIT_X : Vector3f.UNIT_Y;
        direction.cross(axis, map.right).normalizeLocal();
        map.right.cross(direction, map.up);
        map.x = view.x;
        map.y = view.y;
        map.z = view.z;
        map.sceneState = scene.state;
        map.state = getState(map, scene);
        map.frame = frame;
        map.rendered = true;

        // From the object closest to the sun to the far corner of the level.
        double reach = map.halfSize * 1.75;
        double near = -reach;
        for (int i = 0; i < scene.items.size(); i++) {
            ProbeScene.Item item = scene.items.get(i);
            if (touches(map, item)) {
                near = Math.min(near, project(map, map.forward, item.center) - extent(map.forward, item.extent));
            }
        }
        map.near = near - reach * 0.01;
        map.far = reach;

        center.set(view).addLocal((float) (direction.x * map.near), (float) (direction.y * map.near),
                (float) (direction.z * map.near));
        camera.setParallelProjection(true);
        float half = (float) map.halfSize;
        camera.setFrustum(0f, (float) (map.far - map.near), -half, half, half, -half);
        camera.setLocation(center);
        camera.setAxes(map.right.negate(), map.up, map.forward);
        int rows = getRows(maps.length);
        camera.setViewPort(level % 2 * 0.5f, level % 2 * 0.5f + 0.5f, (float) (level / 2) / rows,
                (float) (level / 2 + 1) / rows);

        RenderManager rm = context.getRenderManager();
        rm.setCamera(camera, false, context.getWidth(), context.getHeight());
        Renderer renderer = rm.getRenderer();
        renderer.setClipRect(level % 2 * MAP_SIZE, level / 2 * MAP_SIZE, MAP_SIZE, MAP_SIZE);
        renderer.clearBuffers(false, true, false);
        renderer.clearClipRect();
        RenderState forcedState = rm.getForcedRenderState();
        rm.setForcedRenderState(state);
        try {
            for (int i = 0; i < scene.items.size(); i++) {
                ProbeScene.Item item = scene.items.get(i);
                if (isVisible(map, item)) {
                    meshes.prepare(item, context);
                    draw(rm, item.geometry, otherMaterial);
                }
            }
        } finally {
            rm.setForcedRenderState(forcedState);
            meshes.restore(context);
        }
    }

    private static double project(Map map, Vector3f axis, Vector3f point) {
        return axis.x * (point.x - map.x) + axis.y * (point.y - map.y) + axis.z * (point.z - map.z);
    }

    private static double extent(Vector3f axis, Vector3f extent) {
        return Math.abs(axis.x) * extent.x + Math.abs(axis.y) * extent.y + Math.abs(axis.z) * extent.z;
    }

    private static boolean touches(Map map, ProbeScene.Item item) {
        return !Float.isInfinite(item.radius)
                && Math.abs(project(map, map.right, item.center)) - extent(map.right, item.extent) < map.halfSize
                && Math.abs(project(map, map.up, item.center)) - extent(map.up, item.extent) < map.halfSize;
    }

    private void draw(RenderManager rm, Geometry geometry, Material otherMaterial) {
        rm.setWorldMatrix(geometry.isIgnoreTransform() ? Matrix4f.IDENTITY : geometry.getWorldMatrix());
        Material material = geometry.getMaterial();
        noLights.clear();
        if (material.getMaterialDef().getTechniqueDefs(TECHNIQUE) == null) {
            otherMaterial.render(geometry, noLights, rm);
            return;
        }
        Technique active = material.getActiveTechnique();
        String previous = active == null ? TechniqueDef.DEFAULT_TECHNIQUE_NAME : active.getDef().getName();
        material.selectTechnique(TECHNIQUE, rm);
        material.render(geometry, noLights, rm);
        material.selectTechnique(previous, rm);
    }

    /**
     * Returns the rows of the matrices from positions relative to the camera to the maps. X
     * and y are -1 to 1, z is 0 to 1.
     */
    Vector4f[] getAxes(Vector3f view) {
        for (int i = 0; i < maps.length; i++) {
            Map map = maps[i];
            if (!map.rendered) {
                // There was no sun yet, so the shader does not use it.
                continue;
            }
            double depth = map.far - map.near;
            set(axes[i * 3], map.right, 1 / map.halfSize, project(map, map.right, view) / map.halfSize);
            set(axes[i * 3 + 1], map.up, 1 / map.halfSize, project(map, map.up, view) / map.halfSize);
            set(axes[i * 3 + 2], map.forward, 1 / depth, (project(map, map.forward, view) - map.near) / depth);
        }
        return axes;
    }

    private static void set(Vector4f row, Vector3f axis, double scale, double offset) {
        row.set((float) (axis.x * scale), (float) (axis.y * scale), (float) (axis.z * scale), (float) offset);
    }
}
