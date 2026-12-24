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

import com.jme3.anim.AnimComposer;
import com.jme3.anim.MorphControl;
import com.jme3.anim.SkinningControl;
import com.jme3.animation.SkeletonControl;
import com.jme3.decal.Decal;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.scene.AssetLinkNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.Control;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.terrain.Terrain;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.terrain.vegetation.VegetationType;
import com.jme3.ui.editor.History;
import com.jme3.ui.editor.Selection;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The scene that is open: what is in it, what is selected, and what can be
 * undone.
 */
final class SceneDocument {

    /** The user data of the scene that holds its frame graph. Games find it under this name. */
    static final String LIGHTING = "FrameGraph";

    private final Node stage = new Node("Stage");
    private final Node handleNode = new Node("Light handles");
    private final History history = new History();
    private final Selection<Spatial> selection = new Selection<>();
    /** The handles of the lights that are in the scene now. */
    private final Map<Light, LightHandle> handles = new IdentityHashMap<>();
    private boolean unsaved;
    /** What is shown in the place of the scene, or null. */
    private Spatial shown;
    private final List<Light> shownLights = new ArrayList<>();
    private final List<Light> studioLights = new ArrayList<>();
    /** All handles since the scene was opened, because undoing can bring back a light, and then moves its handle. */
    private final Map<Light, LightHandle> allHandles = new IdentityHashMap<>();
    private final List<Light> lights = new ArrayList<>();
    private final List<TerrainGround> terrains = new ArrayList<>();
    private final List<Vegetation> plants = new ArrayList<>();
    /** Plants that the engine can't draw, with the types that they had when it failed. */
    private final Map<Vegetation, List<VegetationType>> broken = new WeakHashMap<>();
    private final Map<Spatial, Transform> undrawn = new IdentityHashMap<>();
    private final List<Runnable> listeners = new ArrayList<>();
    private Spatial root;
    private String name;
    private List<String> losses = List.of();
    private final Set<String> accepted = new HashSet<>();
    private FileTime fileTime;
    private long shape;

    SceneDocument() {
        open(new Node("Scene"), null, List.of(), null);
    }

    /**
     * Shows another scene.
     *
     * @param scene the scene
     * @param assetName the name of its file, or null if there is none yet
     * @param missing what could not be read of the file
     * @param time when the file was changed, or null
     */
    void open(Spatial scene, String assetName, List<String> missing, FileTime time) {
        selection.clear();
        stage.detachAllChildren();
        root = scene;
        name = assetName;
        losses = missing;
        accepted.clear();
        accepted.addAll(missing);
        allHandles.clear();
        undrawn.clear();
        shown = null;
        fileTime = time;
        unsaved = false;
        stage.attachChild(scene);
        history.clear();
        history.markSaved();
        shape = 0;
        update();
        updateGeometry();
    }

    /** Remembers where the scene has been saved. */
    void saved(String assetName, FileTime time) {
        name = assetName;
        losses = List.of();
        fileTime = time;
        unsaved = false;
        history.markSaved();
    }

    /** Remembers that the scene is not what its file holds, whatever is undone. */
    void setUnsaved() {
        unsaved = true;
    }

    /** Tells whether there is something to save. */
    boolean isModified() {
        return unsaved || history.isModified();
    }

    /** Returns the outermost node of the scene, which is the one in the file. */
    Spatial getRoot() {
        return root;
    }

    /** Returns the parent of the scene. It is not saved, so it can hold what only the editor shows. */
    Node getStage() {
        return stage;
    }

    /** Returns the parent of the handles of the lights, which is not a part of the stage. */
    Node getHandleNode() {
        return handleNode;
    }

    String getName() {
        return name;
    }

    List<String> getLosses() {
        return losses;
    }

    /** Returns what the user knows to be missing. This can be saved, but not over the file that still had it. */
    Set<String> getAccepted() {
        return accepted;
    }

    FileTime getFileTime() {
        return fileTime;
    }

    History getHistory() {
        return history;
    }

    Selection<Spatial> getSelection() {
        return selection;
    }

    /** Calls back when something was added, taken out, moved to another node or got another name. */
    void onChange(Runnable listener) {
        listeners.add(listener);
    }

    /** Returns the terrains that can be changed, so not those in linked models. */
    List<TerrainGround> getTerrains() {
        return terrains;
    }

    /** Returns the plants that can be changed, so not those in linked models. */
    List<Vegetation> getPlants() {
        return plants;
    }

    /**
     * Lets plants grow around the camera, also those in linked models.
     *
     * @param camera what shows the scene
     * @param moving whether everything moves already
     * @return what went wrong now, or null
     */
    RuntimeException updatePlants(Camera camera, float seconds, boolean moving) {
        RuntimeException[] failure = new RuntimeException[1];
        stage.depthFirstTraversal(part -> {
            if (part instanceof Vegetation) {
                Vegetation next = (Vegetation) part;
                if (next.getTypes().equals(broken.get(next))) {
                    return;
                }
                next.setCamera(camera);
                // The controls of a scene don't run while it is edited.
                if (!moving && part.getNumControls() == 0) {
                    try {
                        part.updateLogicalState(seconds);
                    } catch (RuntimeException ex) {
                        // Only the plants are missing. The user can still work with the rest.
                        broken.put(next, next.getTypes());
                        next.refresh();
                        next.setCamera(null);
                        failure[0] = ex;
                    }
                }
            }
        });
        return failure[0];
    }

    LightHandle getHandle(Light light) {
        return handles.get(light);
    }

    List<LightHandle> getHandles() {
        List<LightHandle> result = new ArrayList<>();
        handleNode.getChildren().forEach(handle -> result.add((LightHandle) handle));
        return result;
    }

    /** Returns all lights, also those inside of linked models. */
    List<Light> getLights() {
        return shown == null ? lights : shownLights;
    }

    /**
     * Finds what has changed, also by undoing, and brings lights and their
     * handles together. Call it once a frame.
     */
    void update() {
        long now = shapeOf(root, 17);
        if (now != shape) {
            shape = now;
            poseSkins(root);
            findHandles();
            terrains.clear();
            plants.clear();
            root.depthFirstTraversal(part -> {
                if (part instanceof TerrainQuad && !isInsideSealed(part)) {
                    TerrainGround ground = TerrainGround.of((TerrainQuad) part);
                    if (ground != null) {
                        terrains.add(ground);
                    }
                } else if (part instanceof Vegetation && !isInsideSealed(part)) {
                    plants.add((Vegetation) part);
                }
            });
            // What was undone or deleted can't stay selected.
            List<Spatial> left = new ArrayList<>(selection.getItems());
            left.removeIf(item -> !contains(item));
            if (left.size() != selection.getItems().size()) {
                selection.set(left);
            }
            listeners.forEach(Runnable::run);
        }
        if (shown != null) {
            findShownLights();
        }
        syncLights();
    }

    /**
     * Shows something else in the place of the scene, which stays as it is.
     *
     * @param other what to show, or null to show the scene again
     */
    void setShown(Spatial other) {
        // Controls of a game can also have put something beside the scene, or on what is above it.
        stage.detachAllChildren();
        for (Light light : lightsOf(stage)) {
            if (!studioLights.contains(light)) {
                stage.removeLight(light);
            }
        }
        while (stage.getNumControls() > 0) {
            stage.removeControl(stage.getControl(0));
        }
        shown = other;
        shownLights.clear();
        if (other == null) {
            stage.attachChild(root);
            List<Spatial> left = new ArrayList<>(selection.getItems());
            left.removeIf(item -> !contains(item));
            if (left.size() != selection.getItems().size()) {
                selection.set(left);
            }
        } else {
            poseSkins(other);
            stage.attachChild(other);
            findShownLights();
        }
    }

    private void findShownLights() {
        shownLights.clear();
        stage.depthFirstTraversal(part -> shownLights.addAll(lightsOf(part)));
        shownLights.removeAll(studioLights);
    }

    private static List<Light> lightsOf(Spatial item) {
        List<Light> result = new ArrayList<>();
        item.getLocalLightList().forEach(result::add);
        return result;
    }

    private LightHandle createHandle(Light light, Spatial owner, Vector3f place) {
        LightHandle result = new LightHandle(light, owner, place);
        result.setTurnedElsewhere(() -> SceneSky.isMoon(root, light));
        return result;
    }

    /** Returns the light that casts the shadows of the sun, or null. */
    DirectionalLight getSun() {
        for (Light light : getLights()) {
            if (light instanceof DirectionalLight && light.isEnabled()) {
                return (DirectionalLight) light;
            }
        }
        return null;
    }

    /** Tells whether a light is in the scene, or was in it since it was opened. */
    boolean knows(Light light) {
        return allHandles.containsKey(light) || getLights().contains(light);
    }

    /** Returns what is shown, which is the scene or a copy of it that moves. */
    Spatial getShown() {
        return shown == null ? root : shown;
    }

    /** Returns the frame graph of what is shown, or null if it has none. */
    FrameGraph getShownLighting() {
        return lightingOf(getShown());
    }

    /** Returns the frame graph that is saved with a scene, or null if it has none. */
    static FrameGraph lightingOf(Spatial scene) {
        Object value = scene.getUserData(LIGHTING);
        return value instanceof FrameGraph ? (FrameGraph) value : null;
    }

    /** Saves a frame graph with the scene, or none if it is null. */
    void setLighting(FrameGraph graph) {
        root.setUserData(LIGHTING, graph);
    }

    /** Lights the scene with something that is not a part of it, or switches that off. */
    void setStudioLights(List<Light> next) {
        studioLights.forEach(stage::removeLight);
        studioLights.clear();
        studioLights.addAll(next);
        studioLights.forEach(stage::addLight);
    }

    /** Animated models that were just read are drawn at the wrong place until their joints were updated once. */
    private static void poseSkins(Spatial scene) {
        scene.depthFirstTraversal(part -> {
            for (int i = 0; i < part.getNumControls(); i++) {
                Control control = part.getControl(i);
                if (control instanceof SkinningControl || control instanceof SkeletonControl) {
                    // What hangs on a joint is moved by this, but opening a scene must not change it.
                    Map<Spatial, Transform> before = new IdentityHashMap<>();
                    part.depthFirstTraversal(item -> before.put(item, item.getLocalTransform().clone()));
                    control.update(0);
                    before.forEach((item, transform) -> {
                        if (!item.getLocalTransform().equals(transform)) {
                            item.setLocalTransform(transform);
                        }
                    });
                }
            }
        });
    }

    /** Makes everything ready to be drawn. Nothing may change the scene after this in the same frame. */
    void updateGeometry() {
        stage.updateGeometricState();
        handleNode.updateGeometricState();
        undrawn.clear();
        if (shown != null) {
            return;
        }
        terrains.forEach(ground -> TerrainShaper.updateNormals(ground.getTerrain()));
        root.depthFirstTraversal(s -> {
            for (int i = 0; i < s.getNumControls(); i++) {
                Control control = s.getControl(i);
                if (!(control instanceof SkinningControl || control instanceof SkeletonControl
                        || control instanceof MorphControl || control instanceof AnimComposer)) {
                    s.depthFirstTraversal(part -> undrawn.put(part, part.getLocalTransform().clone()));
                    return;
                }
            }
        });
    }

    /**
     * Call it after drawing. Some controls turn things to the camera when they
     * are drawn, and the one of the editor has no place in a file.
     */
    void afterDrawing() {
        undrawn.forEach((s, transform) -> {
            if (!s.getLocalTransform().equals(transform)) {
                s.setLocalTransform(transform);
            }
        });
        undrawn.clear();
    }

    /** Gives all lights the places of their handles. */
    void syncLights() {
        for (Spatial handle : handleNode.getChildren()) {
            ((LightHandle) handle).sync();
        }
    }

    private static long shapeOf(Spatial s, long before) {
        long hash = before * 31 + System.identityHashCode(s);
        hash = hash * 31 + (s.getName() == null ? 0 : s.getName().hashCode());
        for (Light light : s.getLocalLightList()) {
            hash = hash * 31 + System.identityHashCode(light);
            hash = hash * 31 + (light.getName() == null ? 0 : light.getName().hashCode());
        }
        // Plants come and go with the camera.
        if (s instanceof Node && !(s instanceof Vegetation)) {
            for (Spatial child : ((Node) s).getChildren()) {
                hash = shapeOf(child, hash);
            }
            // Otherwise moving the last child out of its parent would look the same.
            hash = hash * 31 + 7;
        }
        return hash;
    }

    private void findHandles() {
        handles.clear();
        lights.clear();
        handleNode.detachAllChildren();
        root.depthFirstTraversal(s -> {
            s.getLocalLightList().forEach(lights::add);
            if (isInsideSealed(s)) {
                return;
            }
            for (Light light : s.getLocalLightList()) {
                // Lights without a place are shown in a row beside each other.
                LightHandle handle = allHandles.computeIfAbsent(light,
                        l -> createHandle(l, s, new Vector3f(handles.size() * 0.8f, 4, 0)));
                handle.setOwner(s);
                handles.put(light, handle);
                handleNode.attachChild(handle);
            }
        });
    }

    boolean contains(Spatial item) {
        if (item instanceof LightHandle) {
            return handles.get(((LightHandle) item).getLight()) == item;
        }
        return item == root || root instanceof Node && item.hasAncestor((Node) root);
    }

    /** Returns what the tree shows in an item: its children, and then its lights. */
    List<Spatial> childrenOf(Spatial item) {
        if (item instanceof LightHandle) {
            return List.of();
        }
        List<Spatial> result = new ArrayList<>();
        if (item instanceof Node && !isSealed(item)) {
            result.addAll(((Node) item).getChildren());
        }
        for (Light light : item.getLocalLightList()) {
            if (handles.containsKey(light)) {
                result.add(handles.get(light));
            }
        }
        return result;
    }

    static Spatial parentOf(Spatial item, Spatial root) {
        return item == root ? null : item instanceof LightHandle ? ((LightHandle) item).getOwner() : item.getParent();
    }

    /**
     * Tells whether the parts of something can't be changed one by one. Those of
     * a linked model come from another file, so changes would not be saved, and
     * those of a terrain belong together. Plants are
     * made again whenever the camera moves. An instanced node draws its children
     * itself.
     */
    static boolean isSealed(Spatial s) {
        return s instanceof AssetLinkNode || s instanceof Terrain || s instanceof InstancedNode || s instanceof Vegetation;
    }

    private static boolean isInsideSealed(Spatial s) {
        return outermostSealed(s) != null && outermostSealed(s) != s;
    }

    private static Spatial outermostSealed(Spatial s) {
        Spatial found = null;
        for (Spatial at = s; at != null; at = at.getParent()) {
            found = isSealed(at) ? at : found;
        }
        return found;
    }

    /** Returns what can't be seen or clicked: nodes with nothing in them, which games use to mark places, and decals. */
    List<Spatial> getEmptyNodes() {
        List<Spatial> result = new ArrayList<>();
        root.depthFirstTraversal(s -> {
            if (s != root && s instanceof Node && (((Node) s).getQuantity() == 0 || s instanceof Decal) && outermostSealed(s) == null) {
                result.add(s);
            }
        });
        return result;
    }

    /** Returns what a click on a part of the scene selects. */
    Spatial selectable(Spatial hit) {
        Spatial sealed = outermostSealed(hit);
        return sealed == null ? hit : sealed;
    }

    /** Returns the node for new parts, so that they are beside an item, or null if there is none. */
    Node nodeFor(Spatial item) {
        for (Spatial at = item == null || item instanceof LightHandle ? null : item.getParent();
                at != null && at != stage; at = at.getParent()) {
            if (at instanceof Node && outermostSealed(at) == null) {
                return (Node) at;
            }
        }
        return root instanceof Node && !isSealed(root) ? (Node) root : null;
    }

    /** Returns how many objects and triangles the scene has. */
    int[] count() {
        int[] result = new int[2];
        root.depthFirstTraversal(s -> {
            if (s instanceof Vegetation) {
                result[0]++;
            } else if (outermostSealed(s) instanceof Vegetation) {
                // How many there are depends on the camera.
                return;
            } else if (s instanceof Geometry && ((Geometry) s).getMesh() != null) {
                // To the user, a terrain is one object.
                result[0] += s.getParent() instanceof Terrain ? 0 : 1;
                result[1] += ((Geometry) s).getMesh().getTriangleCount();
            } else if (s instanceof Terrain && !(s.getParent() instanceof Terrain)) {
                result[0]++;
            }
        });
        return result;
    }

    /** For {@link Selection#onChange}. */
    void onSelect(Consumer<List<Spatial>> listener) {
        selection.onChange(listener);
    }
}
