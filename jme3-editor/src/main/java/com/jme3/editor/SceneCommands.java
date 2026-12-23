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
import com.jme3.bounding.BoundingBox;
import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.light.Light;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Ray;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.AssetLinkNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Cylinder;
import com.jme3.ui.editor.History;
import com.jme3.ui.editor.SceneMover;
import com.jme3.util.clone.Cloner;
import com.jme3.util.clone.IdentityCloneFunction;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Changes the scene. Everything can be undone.
 */
final class SceneCommands {

    /** Where a part of the scene was. */
    private static final class Place {
        private final Spatial spatial;
        private final Node parent;
        private final int index;
        private final Transform transform;

        private Place(Spatial spatial) {
            this.spatial = spatial;
            parent = spatial.getParent();
            index = parent.getChildIndex(spatial);
            transform = spatial.getLocalTransform().clone();
        }

        private void restore() {
            parent.attachChildAt(spatial, Math.min(index, parent.getQuantity()));
            spatial.setLocalTransform(transform);
        }
    }

    private final SceneDocument document;
    private final AssetManager assetManager;
    /** What was copied, with its places in the world. It stays when another scene is opened. */
    private final List<Spatial> copied = new ArrayList<>();
    private final List<Transform> copiedPlaces = new ArrayList<>();
    private final List<Light> copiedLights = new ArrayList<>();

    SceneCommands(SceneDocument document, AssetManager assetManager) {
        this.document = document;
        this.assetManager = assetManager;
    }

    private History history() {
        return document.getHistory();
    }

    /** Selects, after the document has found the handles of new lights. */
    private void select(List<? extends Spatial> items) {
        document.update();
        document.getSelection().set(items);
    }

    /**
     * Adds something to the scene and selects it.
     *
     * @param item the new part
     * @param world where it goes in the world, or null to keep its own place
     * @return false if the scene is a single object that can't hold others
     */
    boolean add(Spatial item, Vector3f world) {
        Node parent = document.nodeFor(document.getSelection().getLast());
        if (parent == null) {
            return false;
        }
        item.setName(uniqueName(item.getName() == null ? "Object" : item.getName()));
        if (world != null) {
            item.setLocalTranslation(parent.worldToLocal(world, null));
        }
        history().run("add " + item.getName(), () -> parent.attachChild(item), item::removeFromParent);
        select(List.of(item));
        return true;
    }

    /** Adds a simple shape that stands on a place. */
    boolean addShape(String name, Mesh mesh, Vector3f world) {
        Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", new ColorRGBA(0.6f, 0.6f, 0.6f, 1));
        material.setFloat("Metallic", 0);
        material.setFloat("Roughness", 0.6f);
        Geometry geometry = new Geometry(name, mesh);
        geometry.setMaterial(material);
        if (mesh instanceof Cylinder) {
            // The engine makes them lying.
            geometry.rotate(-FastMath.HALF_PI, 0, 0);
        }
        // For normal maps that the user can choose later.
        MikktspaceTangentGenerator.generate(geometry);
        return add(geometry, standOn(geometry, world));
    }

    /** Returns where something has to be so that its lower side is at a point. */
    static Vector3f standOn(Spatial item, Vector3f point) {
        if (!(item.getWorldBound() instanceof BoundingBox)) {
            return point;
        }
        BoundingBox box = (BoundingBox) item.getWorldBound();
        float below = item.getWorldTranslation().y - (box.getCenter().y - box.getYExtent());
        return Float.isFinite(below) ? point.add(0, below, 0) : point;
    }

    /** Adds a light to the outermost node, so that it shines on everything. */
    void addLight(Light light) {
        light.setName(uniqueName(LightHandle.describe(light)));
        Spatial owner = document.getRoot();
        history().run("add " + light.getName(), () -> owner.addLight(light), () -> owner.removeLight(light));
        // Finds the new handle.
        document.update();
        select(List.of(document.getHandle(light)));
    }

    /**
     * Puts a node around the selected parts, or adds an empty one.
     *
     * @return false if the scene is a single object that can't hold others
     */
    boolean group() {
        List<Spatial> items = parts();
        if (items.isEmpty()) {
            return add(new Node("Node"), null);
        }
        Node parent = items.get(items.size() - 1).getParent();
        List<Place> places = placesOf(items);
        Node group = new Node(uniqueName("Group"));
        history().run("group", () -> {
            List<Transform> worlds = new ArrayList<>();
            items.forEach(s -> worlds.add(s.getWorldTransform().clone()));
            parent.attachChild(group);
            for (int i = 0; i < items.size(); i++) {
                Spatial item = items.get(i);
                group.attachChild(item);
                if (places.get(i).parent != parent) {
                    // The others keep exactly the numbers that they had.
                    item.setLocalTransform(localOf(worlds.get(i), group));
                }
            }
        }, () -> {
            items.forEach(Spatial::removeFromParent);
            group.removeFromParent();
            restore(places);
        });
        select(List.of(group));
        return true;
    }

    private static Transform localOf(Transform world, Node parent) {
        return new Transform(parent.worldToLocal(world.getTranslation(), null),
                parent.getWorldRotation().inverse().mult(world.getRotation()),
                world.getScale().divide(parent.getWorldScale()));
    }

    /** Copies what is selected, beside the originals. */
    void duplicate() {
        List<Spatial> items = parts();
        List<Light> lights = lights();
        if (items.isEmpty() && lights.isEmpty()) {
            return;
        }
        List<Node> parents = new ArrayList<>();
        List<Spatial> copies = new ArrayList<>();
        Set<String> names = names();
        for (Spatial item : items) {
            // The copies share the materials, as the same model does when it is used twice.
            Spatial copy = copyOf(item);
            copy.setName(uniqueName(item.getName(), names));
            copies.add(copy);
            parents.add(item.getParent());
        }
        List<Spatial> owners = new ArrayList<>();
        List<Light> lightCopies = new ArrayList<>();
        for (Light light : lights) {
            Light copy = light.clone();
            copy.setName(uniqueName(document.getHandle(light).getName(), names));
            lightCopies.add(copy);
            owners.add(document.getHandle(light).getOwner());
        }
        history().run("duplicate", () -> {
            for (int i = 0; i < copies.size(); i++) {
                parents.get(i).attachChild(copies.get(i));
            }
            for (int i = 0; i < lightCopies.size(); i++) {
                owners.get(i).addLight(lightCopies.get(i));
            }
        }, () -> {
            copies.forEach(Spatial::removeFromParent);
            for (int i = 0; i < lightCopies.size(); i++) {
                owners.get(i).removeLight(lightCopies.get(i));
            }
        });
        document.update();
        List<Spatial> added = new ArrayList<>(copies);
        lightCopies.forEach(light -> added.add(document.getHandle(light)));
        select(added);
    }

    /** Copies an item, but not its meshes and materials. The clone methods of some nodes do not work. */
    private static Spatial copyOf(Spatial item) {
        Cloner cloner = new Cloner();
        cloner.setCloneFunction(Material.class, new IdentityCloneFunction<Material>());
        cloner.setCloneFunction(Mesh.class, new IdentityCloneFunction<Mesh>());
        // Only the item, and not what it hangs on.
        cloner.setClonedValue(item.getParent(), null);
        return cloner.clone(item);
    }

    /** Remembers what is selected, for {@link #paste}. */
    void copy() {
        List<Spatial> items = parts();
        List<Light> lights = lights();
        if (items.isEmpty() && lights.isEmpty()) {
            return;
        }
        copied.clear();
        copiedPlaces.clear();
        copiedLights.clear();
        for (Spatial item : items) {
            copied.add(copyOf(item));
            copiedPlaces.add(item.getWorldTransform().clone());
        }
        lights.forEach(light -> copiedLights.add(light.clone()));
    }

    /**
     * Adds what was copied, at the same place in the world.
     *
     * @return false if the scene is a single object that can't hold others
     */
    boolean paste() {
        if (copied.isEmpty() && copiedLights.isEmpty()) {
            return true;
        }
        Node parent = document.nodeFor(document.getSelection().getLast());
        if (parent == null && !copied.isEmpty()) {
            return false;
        }
        Set<String> names = names();
        List<Spatial> items = new ArrayList<>();
        for (int i = 0; i < copied.size(); i++) {
            Spatial item = copyOf(copied.get(i));
            item.setName(uniqueName(item.getName(), names));
            item.setLocalTransform(localOf(copiedPlaces.get(i), parent));
            items.add(item);
        }
        List<Light> lights = new ArrayList<>();
        for (Light light : copiedLights) {
            Light copy = light.clone();
            copy.setName(uniqueName(light.getName() == null ? LightHandle.describe(light) : light.getName(), names));
            lights.add(copy);
        }
        Spatial owner = document.getRoot();
        history().run("paste", () -> {
            items.forEach(parent::attachChild);
            lights.forEach(owner::addLight);
        }, () -> {
            items.forEach(Spatial::removeFromParent);
            lights.forEach(owner::removeLight);
        });
        document.update();
        List<Spatial> added = new ArrayList<>(items);
        lights.forEach(light -> added.add(document.getHandle(light)));
        select(added);
        return true;
    }

    /** Moves what is selected down onto what is below, or onto the ground at height 0. */
    void putDown() {
        List<Spatial> items = new ArrayList<>();
        List<Vector3f> before = new ArrayList<>();
        List<Vector3f> after = new ArrayList<>();
        List<Spatial> parts = parts();
        for (Spatial item : parts) {
            Vector3f place = item.getWorldTranslation();
            float bottom = place.y;
            Vector3f from = place.clone();
            if (item.getWorldBound() instanceof BoundingBox) {
                BoundingBox box = (BoundingBox) item.getWorldBound();
                bottom = box.getCenter().y - box.getYExtent();
                from.set(box.getCenter());
            }
            float ground = groundBelow(from, parts);
            items.add(item);
            before.add(item.getLocalTranslation().clone());
            after.add(item.getParent().worldToLocal(place.add(0, ground - bottom, 0), null));
        }
        if (!items.isEmpty()) {
            history().run("put down", () -> place(items, after), () -> place(items, before));
        }
    }

    private static void place(List<Spatial> items, List<Vector3f> places) {
        for (int i = 0; i < items.size(); i++) {
            items.get(i).setLocalTranslation(places.get(i));
        }
    }

    private float groundBelow(Vector3f from, List<Spatial> without) {
        CollisionResults hits = new CollisionResults();
        document.getRoot().collideWith(new Ray(from, new Vector3f(0, -1, 0)), hits);
        for (CollisionResult hit : hits) {
            Spatial at = hit.getGeometry();
            while (at != null && !without.contains(at)) {
                at = at.getParent();
            }
            if (at == null) {
                return hit.getContactPoint().y;
            }
        }
        return 0;
    }

    /** Puts own copies in the place of selected links, so that their parts can be changed. */
    void unlink() {
        List<Spatial> links = parts();
        links.removeIf(item -> !(item instanceof AssetLinkNode));
        if (links.isEmpty()) {
            return;
        }
        List<Place> places = placesOf(links);
        List<Spatial> copies = new ArrayList<>();
        for (Spatial link : links) {
            Node copy = new Node(link.getName());
            copy.setLocalTransform(link.getLocalTransform().clone());
            copy.setCullHint(link.getLocalCullHint());
            copy.setShadowMode(link.getLocalShadowMode());
            copy.setQueueBucket(link.getLocalQueueBucket());
            for (String key : link.getUserDataKeys()) {
                copy.setUserData(key, link.getUserData(key));
            }
            for (Light light : link.getLocalLightList()) {
                copy.addLight(light.clone());
            }
            ((Node) link).getChildren().forEach(child -> copy.attachChild(copyOf(child)));
            copies.add(copy);
        }
        history().run("make own copy", () -> swap(places, copies, false), () -> swap(places, copies, true));
        select(copies);
    }

    private static void swap(List<Place> places, List<Spatial> copies, boolean back) {
        for (int i = 0; i < places.size(); i++) {
            Spatial old = back ? copies.get(i) : places.get(i).spatial;
            Spatial next = back ? places.get(i).spatial : copies.get(i);
            Node parent = old.getParent();
            int index = parent.getChildIndex(old);
            old.removeFromParent();
            parent.attachChildAt(next, index);
        }
    }

    /** Takes what is selected out of the scene. The outermost node always stays. */
    void delete() {
        List<Spatial> items = parts();
        List<Light> lights = lights();
        if (items.isEmpty() && lights.isEmpty()) {
            return;
        }
        List<Place> places = placesOf(items);
        List<Spatial> owners = new ArrayList<>();
        List<List<Light>> orders = new ArrayList<>();
        for (Light light : lights) {
            Spatial owner = document.getHandle(light).getOwner();
            List<Light> order = new ArrayList<>();
            owner.getLocalLightList().forEach(order::add);
            owners.add(owner);
            orders.add(order);
        }
        history().run("delete", () -> {
            items.forEach(Spatial::removeFromParent);
            for (int i = 0; i < lights.size(); i++) {
                owners.get(i).removeLight(lights.get(i));
            }
        }, () -> {
            restore(places);
            for (int i = 0; i < lights.size(); i++) {
                // The first sun casts the shadows, so the order has to come back too.
                Spatial owner = owners.get(i);
                orders.get(i).forEach(owner::removeLight);
                orders.get(i).forEach(owner::addLight);
            }
        });
        select(List.of());
    }

    private static List<Place> placesOf(List<Spatial> items) {
        List<Place> places = new ArrayList<>();
        items.forEach(item -> places.add(new Place(item)));
        return places;
    }

    /** From the first to the last, so that each one finds those before it in their old places. */
    private static void restore(List<Place> places) {
        places.stream().sorted(Comparator.comparingInt(place -> place.index)).forEach(Place::restore);
    }

    /** Returns the selected parts without the outermost node, and without those in other selected ones. */
    private List<Spatial> parts() {
        List<Spatial> all = document.getSelection().getItems();
        List<Spatial> result = new ArrayList<>();
        for (Spatial item : all) {
            boolean inside = item instanceof LightHandle || item == document.getRoot();
            for (Spatial other : all) {
                inside |= other instanceof Node && other != item && item.hasAncestor((Node) other);
            }
            if (!inside) {
                result.add(item);
            }
        }
        return result;
    }

    private List<Light> lights() {
        List<Light> result = new ArrayList<>();
        for (Spatial item : document.getSelection().getItems()) {
            if (item instanceof LightHandle) {
                result.add(((LightHandle) item).getLight());
            }
        }
        return result;
    }

    private Set<String> names() {
        Set<String> names = new HashSet<>();
        document.getRoot().depthFirstTraversal(s -> names.add(s.getName()));
        document.getHandles().forEach(handle -> names.add(handle.getName()));
        return names;
    }

    private String uniqueName(String name) {
        return uniqueName(name, names());
    }

    /** Adds a number to a name that is taken, or counts on if it has one. */
    private static String uniqueName(String wanted, Set<String> taken) {
        String name = wanted == null ? "Object" : wanted;
        if (taken.contains(name)) {
            String base = name.replaceFirst(" \\d{1,6}$", "");
            int number = 2;
            while (taken.contains(base + ' ' + number)) {
                number++;
            }
            name = base + ' ' + number;
        }
        taken.add(name);
        return name;
    }

    /** Moves parts in the tree, but not the lights, and not what belongs together. */
    final class Mover extends SceneMover {
        Mover() {
            super(document.getHistory());
        }

        @Override
        public boolean canMove(Spatial item, Spatial parent) {
            return super.canMove(item, parent) && item != document.getRoot() && !(item instanceof LightHandle)
                    && !(parent instanceof LightHandle) && !SceneDocument.isSealed(parent);
        }

        @Override
        public void move(List<Spatial> items, Spatial parent, int index) {
            // The tree shows the lights of a node after its children.
            super.move(items, parent, Math.min(index, ((Node) parent).getQuantity()));
        }
    }
}
