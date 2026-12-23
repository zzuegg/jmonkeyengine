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

import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingSphere;
import com.jme3.bounding.BoundingVolume;
import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.util.SafeArrayList;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * All objects that can reflect light, also those outside of the view, and what has changed
 * among them.
 */
final class ProbeScene {

    /** How far an object can move before it is reported, as a part of its radius. */
    private static final float SMALL_STEP = 0.1f;
    /** After how many frames smaller changes are reported, such as those of a spinning object. */
    private static final int SMALL_INTERVAL = 20;
    /** How often objects with a skin are reported. Their controls do not tell when they change. */
    private static final int SKIN_INTERVAL = 30;
    /** How many instances are compared in a frame. More take turns. */
    private static final int INSTANCES_PER_FRAME = 4000;

    /** How bright a small object has to be to count as a lamp. */
    private static final float FAINTEST_GLOW = 0.5f;

    /** An opaque object. */
    static final class Item {
        final Geometry geometry;
        final Matrix4f transform = new Matrix4f();
        Mesh mesh;
        Material material;
        /** The world bounds. The extent is infinite if there are none. */
        final Vector3f center = new Vector3f();
        final Vector3f extent = new Vector3f();
        float radius;
        /** The radius of the largest instance, or of the whole object if it is not instanced. */
        float partRadius;
        private float nextPartRadius;
        /** Whether it is too small to reflect light, or left out by the filter. */
        boolean small;
        long seen = -1;
        /** Whether the controls that deform the mesh have run in this frame. */
        boolean deformed;
        /** Different for each object and each of its states. */
        long state;
        /** What was last reported, and when. */
        private final Vector3f reported = new Vector3f();
        private float reportedRadius;
        private long reportFrame;
        private boolean moving;
        /** The parts of an instanced geometry, or null for all others. */
        private Map<Geometry, Instance> instances;
        private int nextInstance;
        private long instancePass;

        Item(Geometry geometry) {
            this.geometry = geometry;
        }
    }

    /** A geometry that is drawn together with others. */
    private static final class Instance {
        final Matrix4f transform = new Matrix4f();
        final Vector3f center = new Vector3f();
        float radius;
        final Vector3f reported = new Vector3f();
        float reportedRadius;
        long reportFrame;
        boolean moving;
        long pass;
    }

    /** A place where something has moved, appeared or disappeared. */
    static final class Change {
        final Vector3f center;
        final float radius;

        Change(Vector3f center, float radius) {
            this.center = center.clone();
            this.radius = radius;
        }
    }

    /** Those that reflect light, sorted for few changes of the shader. */
    final List<Item> items = new ArrayList<>();
    /** All of them, also those that are too small to reflect light, in the order of the scene graph. */
    final List<Item> objects = new ArrayList<>();
    final List<Geometry> sky = new ArrayList<>();
    final List<Change> changes = new ArrayList<>();
    /**
     * The enabled lights of the scenes. Of those below a node, lamps always count, and other
     * lights if the node has about half of all objects. This does not depend on what the
     * camera sees.
     */
    final List<Light> lights = new ArrayList<>();
    /** The radius below which objects do not reflect light, unless they glow. */
    float smallestObject;
    /** Tells which objects may reflect light, or null for all of them. */
    Predicate<Geometry> filter;
    /** Changes whenever an object does. */
    long state;

    private final Map<Geometry, Item> known = new IdentityHashMap<>();
    private int foundCount;
    private boolean sortNeeded;
    private final Vector3f oldCenter = new Vector3f();
    private final Vector3f oldExtent = new Vector3f();
    /** Nodes with lights, and how many objects are below them. */
    private final List<Spatial> litNodes = new ArrayList<>();
    private final List<Integer> litCounts = new ArrayList<>();
    /** The instanced geometries of this frame, and which of them is compared next. */
    private final List<Item> instanced = new ArrayList<>();
    private int nextInstanced;
    private final List<Light> previousLights = new ArrayList<>();
    private long nextState = 1;
    private long frame;

    void update(ViewPort viewPort) {
        sky.clear();
        changes.clear();
        previousLights.clear();
        previousLights.addAll(lights);
        lights.clear();
        litNodes.clear();
        litCounts.clear();
        state = 0;
        foundCount = 0;
        instanced.clear();
        frame++;
        List<Spatial> scenes = viewPort.getScenes();
        for (int i = 0; i < scenes.size(); i++) {
            Spatial scene = scenes.get(i);
            addLights(scene.getWorldLightList());
            collect(scene);
        }
        updateInstances();
        if (foundCount < objects.size()) {
            objects.subList(foundCount, objects.size()).clear();
            sortNeeded = true;
        }
        for (int i = 0; i < litNodes.size(); i++) {
            if (!scenes.contains(litNodes.get(i))) {
                addPartialLights(litNodes.get(i).getLocalLightList(), (float) litCounts.get(i) / foundCount);
            }
        }
        if (known.size() > foundCount) {
            Iterator<Item> iterator = known.values().iterator();
            while (iterator.hasNext()) {
                Item item = iterator.next();
                if (item.seen != frame) {
                    addChange(item, item.reported, item.reportedRadius);
                    iterator.remove();
                }
            }
        }
        if (sortNeeded) {
            sortNeeded = false;
            items.clear();
            for (Item item : objects) {
                if (!item.small) {
                    items.add(item);
                }
            }
            items.sort(Comparator.comparingInt(item -> item.geometry.getMaterial().getSortId()));
        }
    }

    /** Adds the lights that light only a share of all objects. */
    private void addPartialLights(LightList list, float share) {
        for (int i = 0; i < list.size(); i++) {
            Light light = list.get(i);
            boolean isLamp = ProbeLamps.isLamp(light);
            // A light stays a little longer, so that a single object does not switch it all the time.
            if (light.isEnabled() && !lights.contains(light)
                    && (isLamp || share >= (previousLights.contains(light) ? 0.4f : 0.5f))) {
                lights.add(light);
            }
        }
    }

    private void addLights(LightList list) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).isEnabled() && !lights.contains(list.get(i))) {
                lights.add(list.get(i));
            }
        }
    }

    /**
     * Forgets the objects of the last frame.
     */
    void clear() {
        items.clear();
        objects.clear();
        foundCount = 0;
        sky.clear();
        lights.clear();
        litNodes.clear();
        known.clear();
        instanced.clear();
    }

    private void collect(Spatial spatial) {
        if (spatial.getCullHint() == Spatial.CullHint.Always) {
            return;
        }
        int before = foundCount;
        if (spatial instanceof Node) {
            SafeArrayList<Spatial> children = (SafeArrayList<Spatial>) ((Node) spatial).getChildren();
            for (Spatial child : children.getArray()) {
                collect(child);
            }
        } else if (spatial instanceof Geometry) {
            Geometry geometry = (Geometry) spatial;
            if (geometry.isGrouped() || geometry.getMaterial() == null || geometry.getMesh() == null) {
                return;
            }
            Bucket bucket = geometry.getQueueBucket();
            if (bucket == Bucket.Sky) {
                sky.add(geometry);
            } else if (bucket == Bucket.Opaque || bucket == Bucket.Inherit) {
                add(geometry);
            }
        }
        if (spatial.getLocalLightList().size() > 0) {
            litNodes.add(spatial);
            litCounts.add(foundCount - before);
        }
    }

    private void add(Geometry geometry) {
        Item item = known.get(geometry);
        boolean isNew = item == null;
        if (isNew) {
            item = new Item(geometry);
            known.put(geometry, item);
        }
        boolean isOther = isNew || item.mesh != geometry.getMesh() || item.material != geometry.getMaterial();
        // The bounds of instances and animated meshes can change alone.
        boolean isChanged = isOther || !item.transform.equals(geometry.getWorldMatrix());
        isChanged |= measure(item, geometry.getWorldBound());
        boolean hasSkin = !isChanged && (geometry.getMesh().isAnimated() || geometry.getMesh().hasMorphTargets())
                && (frame + item.state) % SKIN_INTERVAL == 0;
        if (isChanged || hasSkin) {
            sortNeeded |= isOther;
            item.mesh = geometry.getMesh();
            item.material = geometry.getMaterial();
            item.transform.set(geometry.getWorldMatrix());
            item.state = nextState++;
        }
        boolean isInstanced = geometry instanceof InstancedGeometry
                && ((InstancedGeometry) geometry).getNumInstances() > 0;
        if (!isInstanced) {
            item.partRadius = item.radius;
        }
        if (isInstanced && isNew) {
            updateInstances(item, Integer.MAX_VALUE, true);
        } else if (isInstanced) {
            instanced.add(item);
        }
        if (item.instances != null && item.instances.isEmpty()) {
            // Such as those of a crowd, which are not known one by one.
            item.partRadius = item.radius;
        }
        boolean isSmall = item.partRadius < smallestObject && !isGlowing(item.material)
                || filter != null && !filter.test(geometry);
        boolean isSwitched = !isNew && isSmall != item.small;
        sortNeeded |= isSwitched;
        // One that has just become small has to be reported once more.
        item.small = isSmall && !isSwitched;
        if (isSwitched) {
            // The shadows of the sun have to be drawn again too.
            item.state = nextState++;
        }
        if (isOther || isSwitched) {
            report(item, isNew);
        } else if (isInstanced && !hasSkin) {
            // Its instances report where exactly something has changed.
            item.reported.set(item.center);
            item.reportedRadius = item.radius;
        } else if (isChanged) {
            // Small steps are collected, so that slow objects do not keep all probes busy.
            item.moving = true;
            float step = item.radius * SMALL_STEP;
            if (item.center.distance(item.reported) > step || Math.abs(item.radius - item.reportedRadius) > step
                    || frame - item.reportFrame >= SMALL_INTERVAL) {
                report(item, false);
                item.moving = true;
            }
        } else if (item.moving) {
            report(item, false);
        } else if (hasSkin) {
            // The pose changes less than a movement does.
            addChange(item, item.center, item.radius * 0.5f);
        }
        item.small = isSmall;
        item.seen = frame;
        item.deformed = false;
        state += scramble(item.state);
        if (foundCount == objects.size()) {
            objects.add(item);
            sortNeeded = true;
        } else if (objects.get(foundCount) != item) {
            objects.set(foundCount, item);
            sortNeeded = true;
        }
        foundCount++;
    }

    /**
     * Compares some instances with their last state. The next frame goes on where this one stops,
     * so that all of them get their turn.
     */
    private void updateInstances() {
        int budget = INSTANCES_PER_FRAME;
        for (int i = 0; i < instanced.size() && budget > 0; i++) {
            nextInstanced %= instanced.size();
            Item item = instanced.get(nextInstanced);
            budget = updateInstances(item, budget, false);
            if (item.nextInstance == 0) {
                nextInstanced++;
            }
        }
    }

    /**
     * Compares the instances of a geometry with their last state, and reports each that has
     * changed.
     *
     * @param budget how many to compare at most
     * @param isNew true if the whole geometry is reported anyway
     * @return how much of the budget is left
     */
    private int updateInstances(Item item, int budget, boolean isNew) {
        if (item.instances == null) {
            item.instances = new IdentityHashMap<>();
        }
        Geometry[] parts = ((InstancedGeometry) item.geometry).getGeometries();
        boolean isChanged = false;
        while (budget > 0 && item.nextInstance < parts.length) {
            Geometry part = parts[item.nextInstance++];
            if (part != null) {
                budget--;
                isChanged |= updateInstance(item, part, isNew);
            }
        }
        if (item.nextInstance >= parts.length) {
            // All of them were visited since the last time, so the others are gone.
            Iterator<Instance> iterator = item.instances.values().iterator();
            while (iterator.hasNext()) {
                Instance instance = iterator.next();
                if (instance.pass != item.instancePass) {
                    addChange(item, instance.reported, instance.reportedRadius);
                    iterator.remove();
                    isChanged = true;
                }
            }
            item.nextInstance = 0;
            item.instancePass++;
            item.partRadius = item.instances.isEmpty() ? item.radius : item.nextPartRadius;
            item.nextPartRadius = 0f;
        }
        if (isChanged && !isNew) {
            state -= scramble(item.state);
            item.state = nextState++;
            state += scramble(item.state);
        }
        return budget;
    }

    private boolean updateInstance(Item item, Geometry part, boolean isNew) {
        Instance instance = item.instances.get(part);
        boolean isAdded = instance == null;
        if (isAdded) {
            instance = new Instance();
            item.instances.put(part, instance);
        }
        instance.pass = item.instancePass;
        boolean isChanged = isAdded || !instance.transform.equals(part.getWorldMatrix());
        if (isChanged) {
            instance.transform.set(part.getWorldMatrix());
            BoundingVolume bound = part.getWorldBound();
            instance.center.set(bound == null ? item.center : bound.getCenter());
            instance.radius = getRadius(bound);
        }
        item.nextPartRadius = Math.max(item.nextPartRadius, instance.radius);
        // At once if it grows, but smaller only after all of them were visited.
        item.partRadius = Math.max(item.partRadius, instance.radius);
        if (isNew) {
            instance.reported.set(instance.center);
            instance.reportedRadius = instance.radius;
            instance.reportFrame = frame;
            return true;
        }
        float step = instance.radius * SMALL_STEP;
        boolean isLarge = isAdded || instance.center.distance(instance.reported) > step
                || Math.abs(instance.radius - instance.reportedRadius) > step;
        boolean hasStopped = !isChanged && instance.moving;
        if (hasStopped || isChanged && (isLarge || frame - instance.reportFrame >= SMALL_INTERVAL)) {
            if (!isAdded) {
                addChange(item, instance.reported, instance.reportedRadius);
            }
            addChange(item, instance.center, instance.radius);
            instance.reported.set(instance.center);
            instance.reportedRadius = instance.radius;
            instance.reportFrame = frame;
        }
        instance.moving = isChanged;
        return isChanged;
    }

    static float getRadius(BoundingVolume bound) {
        if (bound instanceof BoundingBox) {
            BoundingBox box = (BoundingBox) bound;
            return FastMath.sqrt(box.getXExtent() * box.getXExtent() + box.getYExtent() * box.getYExtent()
                    + box.getZExtent() * box.getZExtent());
        }
        return bound instanceof BoundingSphere ? ((BoundingSphere) bound).getRadius() : Float.POSITIVE_INFINITY;
    }

    /**
     * Whether an object gives enough light of its own to light up others. Simple materials with a
     * color are unlit.
     */
    private static boolean isGlowing(Material material) {
        if (material.getMaterialDef().getMaterialParam("Color") != null) {
            return true;
        }
        ColorRGBA color = getValue(material, "Emissive", null);
        if (color == null) {
            if (material.getParam("EmissiveMap") == null) {
                return false;
            }
            color = ColorRGBA.White;
        }
        // Like the material PBRLighting. Others may not have the last two.
        float strength = FastMath.pow(color.a, getValue(material, "EmissivePower", 1f))
                * getValue(material, "EmissiveIntensity", 1f);
        return Math.max(color.r, Math.max(color.g, color.b)) * strength >= FAINTEST_GLOW;
    }

    @SuppressWarnings("unchecked")
    private static <T> T getValue(Material material, String name, T other) {
        MatParam param = material.getParam(name);
        return param == null || param.getValue() == null ? other : (T) param.getValue();
    }

    private void addChange(Item item, Vector3f center, float radius) {
        if (!item.small) {
            changes.add(new Change(center, radius));
        }
    }

    private void report(Item item, boolean isNew) {
        if (!isNew && (item.reportedRadius > item.radius || !item.center.equals(item.reported))) {
            addChange(item, item.reported, item.reportedRadius);
        }
        addChange(item, item.center, item.radius);
        item.reported.set(item.center);
        item.reportedRadius = item.radius;
        item.reportFrame = frame;
        item.moving = false;
    }

    /** Reads the bounds of an object, and returns whether they have changed. */
    private boolean measure(Item item, BoundingVolume bound) {
        oldCenter.set(item.center);
        oldExtent.set(item.extent);
        item.center.set(0f, 0f, 0f);
        item.extent.set(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY);
        item.radius = getRadius(bound);
        if (bound instanceof BoundingBox) {
            item.center.set(bound.getCenter());
            ((BoundingBox) bound).getExtent(item.extent);
        } else if (bound instanceof BoundingSphere) {
            float radius = ((BoundingSphere) bound).getRadius();
            item.center.set(bound.getCenter());
            item.extent.set(radius, radius, radius);
        }
        return !oldCenter.equals(item.center) || !oldExtent.equals(item.extent);
    }

    /** Spreads the bits, so that sums of different sets differ. */
    static long scramble(long value) {
        value = (value ^ value >>> 30) * 0xbf58476d1ce4e5b9L;
        value = (value ^ value >>> 27) * 0x94d049bb133111ebL;
        return value ^ value >>> 31;
    }
}
