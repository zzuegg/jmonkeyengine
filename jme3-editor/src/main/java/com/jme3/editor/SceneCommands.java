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
import com.jme3.asset.ModelKey;
import com.jme3.bounding.BoundingBox;
import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.decal.Decal;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.light.OrientedBoxProbeArea;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Ray;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.AssetLinkNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Cylinder;
import com.jme3.texture.Texture;
import com.jme3.ui.editor.History;
import com.jme3.ui.editor.SceneMover;
import com.jme3.scene.control.Control;
import com.jme3.terrain.Terrain;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.util.clone.Cloner;
import com.jme3.util.clone.IdentityCloneFunction;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.util.ArrayList;
import java.util.Arrays;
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
    /** What had the lights. In another scene, they light all of it. */
    private final List<Spatial> copiedOwners = new ArrayList<>();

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
        // Materials that multiply with the color of the vertices would draw it black. Others don't look at it.
        float[] white = new float[mesh.getVertexCount() * 4];
        Arrays.fill(white, 1);
        mesh.setBuffer(VertexBuffer.Type.Color, 4, white);
        // For normal maps that the user can choose later.
        MikktspaceTangentGenerator.generate(geometry);
        return add(geometry, standOn(geometry, world));
    }

    /** Adds a terrain around the middle of the scene. */
    boolean addTerrain(int cells, float cell, TerrainShaper.Ground ground) {
        Material material = TerrainLayers.create(assetManager, cells, cells * cell);
        return add(TerrainShaper.create("Terrain", cells, cell, ground, material, System.nanoTime()), new Vector3f());
    }

    /**
     * Adds a decal.
     *
     * @param material a material for decals
     * @param point where it is in the world
     * @param normal where the surface looks in the world
     */
    boolean addDecal(String name, Material material, Vector3f point, Vector3f normal) {
        float width = 1;
        float height = 1;
        Texture picture = material.getParamValue("ColorMap");
        if (picture != null && picture.getImage() != null && picture.getImage().getWidth() > 0) {
            float ratio = picture.getImage().getHeight() / (float) picture.getImage().getWidth();
            width = Math.min(1, 1 / ratio);
            height = Math.min(1, ratio);
        }
        Decal decal = new Decal(name, material, width, height, 0.3f);
        decal.placeOn(point, normal, 0);
        Node parent = document.nodeFor(document.getSelection().getLast());
        if (parent == null) {
            return false;
        }
        decal.setLocalTransform(localOf(decal.getLocalTransform().clone(), parent));
        return add(decal, null);
    }

    /** Finds the closest surface that a ray hits, without anything in some parts. Its normal looks to the start. */
    CollisionResult surfaceOn(Ray ray, List<Spatial> without) {
        CollisionResults hits = new CollisionResults();
        document.getRoot().collideWith(ray, hits);
        for (CollisionResult hit : hits) {
            Geometry geometry = hit.getGeometry();
            if (geometry.getQueueBucket() != Bucket.Sky && geometry.getCullHint() != CullHint.Always
                    && !isIn(geometry, without)) {
                if (hit.getContactNormal().dot(ray.getDirection()) > 0) {
                    hit.getContactNormal().negateLocal();
                }
                return hit;
            }
        }
        return null;
    }

    /** Moves decals onto what they look at, and turns them flat to it. */
    private void putOnSurface(List<Spatial> decals, List<Spatial> moved, List<Transform> before,
            List<Transform> after) {
        for (Spatial item : decals) {
            Decal decal = (Decal) item;
            Vector3f forward = decal.getWorldRotation().mult(Vector3f.UNIT_Z).normalizeLocal();
            // From its front side, because it can be a little below the surface.
            float scale = decal.getWorldScale().z;
            if (scale < 0) {
                // Mirrored, it looks the other way.
                forward.negateLocal();
            }
            float depth = decal.getSize().z * Math.abs(scale) / 2;
            Vector3f start = decal.getWorldTranslation().add(forward.mult(depth));
            CollisionResult hit = surfaceOn(new Ray(start, forward.negate()), decals);
            if (hit == null) {
                continue;
            }
            Transform world = decal.getWorldTransform().clone();
            world.setTranslation(hit.getContactPoint());
            world.setRotation(between(forward, hit.getContactNormal()).mult(decal.getWorldRotation()));
            moved.add(decal);
            before.add(decal.getLocalTransform().clone());
            after.add(localOf(world, decal.getParent()));
        }
    }

    private static void transform(List<Spatial> items, List<Transform> places) {
        for (int i = 0; i < items.size(); i++) {
            items.get(i).setLocalTransform(places.get(i));
        }
    }

    /** Returns the shortest turn from one direction to another. */
    private static Quaternion between(Vector3f from, Vector3f to) {
        Vector3f axis = from.cross(to);
        float angle = FastMath.atan2(axis.length(), from.dot(to));
        if (axis.lengthSquared() < 1e-10f) {
            // Any axis across will do to turn around.
            axis = Math.abs(from.y) > 0.9f ? Vector3f.UNIT_X.cross(from) : Vector3f.UNIT_Y.cross(from);
        }
        return new Quaternion().fromAngleAxis(angle, axis);
    }

    /** Returns where something has to be so that its lower side is at a point. */
    static Vector3f standOn(Spatial item, Vector3f point) {
        BoundingBox box = boxOf(item);
        if (box == null) {
            return point;
        }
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
        // The copies share the materials, as the same model does when it is used twice.
        copies.addAll(copyOf(items));
        for (int i = 0; i < items.size(); i++) {
            copies.get(i).setName(uniqueName(items.get(i).getName(), names));
            parents.add(items.get(i).getParent());
        }
        List<Spatial> owners = new ArrayList<>();
        List<Light> lightCopies = new ArrayList<>();
        for (Light light : lights) {
            Light copy = copyOf(light);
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
        return copyOf(List.of(item)).get(0);
    }

    /** Copies items together, so that the decals among them stay in the same order. */
    private static List<Spatial> copyOf(List<Spatial> items) {
        Cloner cloner = new Cloner();
        cloner.setCloneFunction(Material.class, new IdentityCloneFunction<Material>());
        cloner.setCloneFunction(Mesh.class, new IdentityCloneFunction<Mesh>());
        // Only the items, and not what they hang on.
        items.forEach(item -> cloner.setClonedValue(item.getParent(), null));
        List<Spatial> copies = new ArrayList<>();
        // Plants find the copy of their terrain only if it is there already.
        items.stream().filter(SceneCommands::hasTerrain).forEach(cloner::clone);
        items.forEach(item -> copies.add(cloner.clone(item)));
        copies.forEach(SceneCommands::ownProbes);
        TerrainLayers.Separator separator = new TerrainLayers.Separator();
        for (int i = 0; i < copies.size(); i++) {
            separator.separate(items.get(i), copies.get(i));
        }
        return copies;
    }

    private static boolean hasTerrain(Spatial item) {
        boolean[] found = new boolean[1];
        item.depthFirstTraversal(part -> found[0] |= part instanceof Terrain);
        return found[0];
    }

    /** Copies of light probes share their place and area with the original, so moving one would move both. */
    private static void ownProbes(Spatial copy) {
        copy.depthFirstTraversal(item -> {
            List<Light> lights = new ArrayList<>();
            item.getLocalLightList().forEach(lights::add);
            if (lights.stream().anyMatch(light -> light instanceof LightProbe)) {
                lights.forEach(item::removeLight);
                lights.forEach(light -> item.addLight(copyOf(light)));
            }
        });
    }

    static Light copyOf(Light light) {
        if (!(light instanceof LightProbe)) {
            return light.clone();
        }
        LightProbe probe = (LightProbe) light;
        LightProbe copy = new LightProbe();
        copy.setName(probe.getName());
        copy.setColor(probe.getColor());
        copy.setEnabled(probe.isEnabled());
        copy.setPrefilteredMap(probe.getPrefilteredEnvMap());
        copy.setNbMipMaps(probe.getNbMipMaps());
        if (probe.getShCoeffs() != null) {
            copy.setShCoeffs(Arrays.stream(probe.getShCoeffs()).map(Vector3f::clone).toArray(Vector3f[]::new));
        }
        copy.setReady(probe.isReady());
        copy.setAreaType(probe.getAreaType());
        if (probe.getArea() instanceof OrientedBoxProbeArea) {
            OrientedBoxProbeArea from = (OrientedBoxProbeArea) probe.getArea();
            OrientedBoxProbeArea to = (OrientedBoxProbeArea) copy.getArea();
            to.setExtent(from.getExtent().clone());
            to.setRotation(from.getRotation().clone());
        } else {
            copy.getArea().setRadius(probe.getArea().getRadius());
        }
        copy.setPosition(probe.getPosition().clone());
        return copy;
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
        copiedOwners.clear();
        copied.addAll(copyOf(items));
        for (Spatial item : items) {
            copiedPlaces.add(item.getWorldTransform().clone());
        }
        for (Light light : lights) {
            copiedLights.add(copyOf(light));
            copiedOwners.add(document.getHandle(light).getOwner());
        }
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
        List<Spatial> items = copyOf(copied);
        List<Spatial> lost = new ArrayList<>();
        items.forEach(item -> item.depthFirstTraversal(part -> {
            if (part instanceof Vegetation && ((Vegetation) part).getTerrain() instanceof Spatial) {
                Spatial terrain = (Spatial) ((Vegetation) part).getTerrain();
                if (!document.contains(terrain) && !isIn(terrain, items)) {
                    lost.add(part);
                }
            }
        }));
        for (int i = 0; i < items.size(); i++) {
            Spatial item = items.get(i);
            item.setName(uniqueName(item.getName(), names));
            item.setLocalTransform(localOf(copiedPlaces.get(i), parent));
        }
        // Their terrain is in another scene.
        lost.forEach(Spatial::removeFromParent);
        items.removeAll(lost);
        List<Light> lights = new ArrayList<>();
        List<Spatial> owners = new ArrayList<>();
        for (int i = 0; i < copiedLights.size(); i++) {
            Light light = copiedLights.get(i);
            Light copy = copyOf(light);
            owners.add(document.contains(copiedOwners.get(i)) ? copiedOwners.get(i) : document.getRoot());
            copy.setName(uniqueName(light.getName() == null ? LightHandle.describe(light) : light.getName(), names));
            lights.add(copy);
        }
        history().run("paste", () -> {
            items.forEach(parent::attachChild);
            for (int i = 0; i < lights.size(); i++) {
                owners.get(i).addLight(lights.get(i));
            }
        }, () -> {
            items.forEach(Spatial::removeFromParent);
            for (int i = 0; i < lights.size(); i++) {
                owners.get(i).removeLight(lights.get(i));
            }
        });
        document.update();
        List<Spatial> added = new ArrayList<>(items);
        lights.forEach(light -> added.add(document.getHandle(light)));
        select(added);
        return true;
    }

    /** Moves what is selected down onto what is below, or onto the ground at height 0, and decals onto what they look at. */
    void putDown() {
        List<Spatial> items = parts();
        List<Spatial> decals = new ArrayList<>(items);
        decals.removeIf(item -> !(item instanceof Decal));
        items.removeAll(decals);
        // The lowest one first, so that a stack stays a stack.
        items.sort(Comparator.comparingDouble(SceneCommands::bottomOf));
        List<Spatial> moved = new ArrayList<>();
        List<Transform> before = new ArrayList<>();
        List<Transform> after = new ArrayList<>();
        List<Spatial> waiting = new ArrayList<>(items);
        for (Spatial item : items) {
            Vector3f from = item.getWorldTranslation().clone();
            BoundingBox box = boxOf(item);
            if (box != null) {
                // From the top, because it can be sunk into the ground.
                from.set(box.getCenter()).addLocal(0, box.getYExtent(), 0);
            }
            Vector3f place = item.getWorldTranslation().clone();
            place.y += groundBelow(from, waiting) - bottomOf(item);
            moved.add(item);
            before.add(item.getLocalTransform().clone());
            item.setLocalTranslation(item.getParent().worldToLocal(place, null));
            after.add(item.getLocalTransform().clone());
            document.updateGeometry();
            waiting.remove(item);
        }
        // Afterwards, because they can be on something that has moved.
        putOnSurface(decals, moved, before, after);
        if (!moved.isEmpty()) {
            history().run("put down", () -> transform(moved, after), () -> transform(moved, before));
        }
    }

    /** Returns the box around the objects in it, or null. The space of decals does not count, because it goes into others. */
    private static BoundingBox boxOf(Spatial item) {
        BoundingBox box = new BoundingBox();
        boolean[] found = new boolean[1];
        item.depthFirstTraversal(part -> {
            if (part instanceof Geometry && part.getWorldBound() instanceof BoundingBox) {
                if (found[0]) {
                    box.mergeLocal(part.getWorldBound());
                } else {
                    part.getWorldBound().clone(box);
                    found[0] = true;
                }
            }
        });
        return found[0] ? box : null;
    }

    private static double bottomOf(Spatial item) {
        BoundingBox box = boxOf(item);
        return box == null ? item.getWorldTranslation().y : box.getCenter().y - box.getYExtent();
    }

    private static boolean isIn(Spatial item, List<Spatial> parts) {
        for (Spatial at = item; at != null; at = at.getParent()) {
            if (parts.contains(at)) {
                return true;
            }
        }
        return false;
    }

    private float groundBelow(Vector3f from, List<Spatial> without) {
        CollisionResults hits = new CollisionResults();
        document.getRoot().collideWith(new Ray(from, new Vector3f(0, -1, 0)), hits);
        for (CollisionResult hit : hits) {
            Geometry geometry = hit.getGeometry();
            if (geometry.getQueueBucket() != Bucket.Sky && geometry.getCullHint() != CullHint.Always
                    && hit.getContactNormal().y > 0 && !isIn(geometry, without)) {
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
            copy.setBatchHint(link.getLocalBatchHint());
            link.getLocalMatParamOverrides().forEach(override -> copy.addMatParamOverride((MatParamOverride) override.clone()));
            copy.setLocalTransform(link.getLocalTransform().clone());
            copy.setCullHint(link.getLocalCullHint());
            copy.setShadowMode(link.getLocalShadowMode());
            copy.setQueueBucket(link.getLocalQueueBucket());
            for (String key : link.getUserDataKeys()) {
                copy.setUserData(key, link.getUserData(key));
            }
            for (Light light : link.getLocalLightList()) {
                copy.addLight(copyOf(light));
            }
            contentOf((AssetLinkNode) link).forEach(copy::attachChild);
            // Controls can only be copied with what they belong to.
            Spatial other = copyOf(link);
            while (other.getNumControls() > 0) {
                Control control = other.getControl(0);
                other.removeControl(control);
                copy.addControl(control);
            }
            copies.add(copy);
        }
        history().run("make own copy", () -> swap(places, copies, false), () -> swap(places, copies, true));
        select(copies);
    }

    /** Copies what a link shows, with the extras of glTF files, which links leave out as games do. */
    private List<Spatial> contentOf(AssetLinkNode link) {
        List<Spatial> result = new ArrayList<>();
        for (ModelKey key : link.getAssetLoaderKeys()) {
            ModelKey full = SceneFiles.keyOf(key.getName());
            if (full.getClass() == ModelKey.class || assetManager.locateAsset(full) == null) {
                result.clear();
                break;
            }
            result.add(copyOf(assetManager.loadModel(full)));
        }
        if (result.isEmpty()) {
            link.getChildren().forEach(child -> result.add(copyOf(child)));
        }
        return result;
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
        List<Spatial> items = new ArrayList<>(parts());
        for (Vegetation plants : document.getPlants()) {
            // Without the terrain they have no place, and would write all of it into the file.
            if (plants.getTerrain() instanceof Spatial && isIn((Spatial) plants.getTerrain(), items)
                    && !isIn(plants, items)) {
                items.add(plants);
            }
        }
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
        List<Spatial> parts = parts();
        List<Light> result = new ArrayList<>();
        for (Spatial item : document.getSelection().getItems()) {
            // The light of something that is also selected goes with it.
            if (item instanceof LightHandle && !isIn(((LightHandle) item).getOwner(), parts)) {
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
