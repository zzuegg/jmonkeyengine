/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.scene;

import com.jme3.anim.AnimComposer;
import com.jme3.anim.AnimLayer;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.tween.action.Action;
import com.jme3.light.Light;
import com.jme3.material.Material;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.control.Control;
import com.jme3.scene.control.LodControl;
import com.jme3.util.clone.Cloner;
import com.jme3.util.clone.IdentityCloneFunction;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Updates a model in the scene after its file was changed.
 */
final class ModelReloader {

    private final RenderManager renderManager;

    ModelReloader(RenderManager renderManager) {
        this.renderManager = renderManager;
    }

    /**
     * Updates a model. Everything that is not part of the previous version was
     * added by the application, and stays.
     */
    void reload(Spatial model, Spatial previous, Spatial reloaded) {
        if (kind(previous) != kind(reloaded) || kind(model) != kind(reloaded)) {
            throw new IllegalArgumentException("The model changed from " + previous.getClass().getSimpleName()
                    + " to " + reloaded.getClass().getSimpleName() + ", it must be loaded again");
        }
        model.depthFirstTraversal(part -> {
            if (part instanceof Geometry && ((Geometry) part).isGrouped()) {
                throw new IllegalArgumentException("The model is batched, it must be loaded again: " + model);
            }
        });
        if (hasControls(previous) || hasControls(reloaded)) {
            // The parts refer to each other, for example an animation to the
            // bones, so they can only be replaced together.
            replaceContent(model, previous, reloaded);
        } else {
            // The model and the previous version can be the same object
            merge(model, previous, reloaded.clone());
        }
    }

    private static Class<?> kind(Spatial spatial) {
        return spatial instanceof Node ? Node.class : Geometry.class;
    }

    private static boolean hasControls(Spatial spatial) {
        boolean[] result = {false};
        spatial.depthFirstTraversal(part -> result[0] |= part.getNumControls() > 0);
        return result[0];
    }

    private void merge(Spatial model, Spatial previous, Spatial reloaded) {
        mergeProperties(model, previous, reloaded);
        if (model instanceof Geometry) {
            mergeGeometry((Geometry) model, (Geometry) previous, (Geometry) reloaded);
            return;
        }

        Map<String, Spatial> oldParts = getChildren(previous);
        Map<String, Spatial> newParts = getChildren(reloaded);
        Map<String, Spatial> parts = getChildren(model);
        Node node = (Node) model;
        for (Map.Entry<String, Spatial> entry : oldParts.entrySet()) {
            Spatial part = parts.get(entry.getKey());
            Spatial newPart = newParts.remove(entry.getKey());
            if (part == null) {
                continue; // removed by the application
            }
            if (newPart == null) {
                node.detachChild(part);
            } else if (kind(part) == kind(newPart) && kind(entry.getValue()) == kind(newPart)) {
                merge(part, entry.getValue(), newPart);
            } else {
                node.detachChild(part);
                node.attachChild(newPart);
            }
        }
        for (Spatial newPart : newParts.values()) {
            node.attachChild(newPart);
        }
    }

    /**
     * @return the children by name, with a number because names aren't unique
     */
    private static Map<String, Spatial> getChildren(Spatial spatial) {
        Map<String, Spatial> result = new LinkedHashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        for (Spatial child : ((Node) spatial).getChildren()) {
            int count = counts.merge(String.valueOf(child.getName()), 1, Integer::sum);
            result.put(count + " " + child.getName(), child);
        }
        return result;
    }

    private static void mergeProperties(Spatial model, Spatial previous, Spatial reloaded) {
        if (model.getLocalTransform().equals(previous.getLocalTransform())) {
            model.setLocalTransform(reloaded.getLocalTransform());
        }
        if (model.cullHint == previous.cullHint) {
            model.setCullHint(reloaded.cullHint);
        }
        if (model.batchHint == previous.batchHint) {
            model.setBatchHint(reloaded.batchHint);
        }
        if (model.queueBucket == previous.queueBucket) {
            model.setQueueBucket(reloaded.queueBucket);
        }
        if (model.shadowMode == previous.shadowMode) {
            model.setShadowMode(reloaded.shadowMode);
        }
        mergeUserData(model, previous, reloaded);
        mergeLights(model, previous, reloaded);
    }

    private static void mergeUserData(Spatial model, Spatial previous, Spatial reloaded) {
        Set<String> names = new HashSet<>(previous.getUserDataKeys());
        names.addAll(reloaded.getUserDataKeys());
        for (String name : names) {
            Object value = reloaded.getUserData(name);
            Object oldValue = previous.getUserData(name);
            if (Objects.equals(model.getUserData(name), oldValue) && !Objects.equals(oldValue, value)) {
                model.setUserData(name, value);
            }
        }
    }

    /**
     * Replaces the lights of the file, unless the application has changed them.
     */
    private static void mergeLights(Spatial model, Spatial previous, Spatial reloaded) {
        List<Light> oldLights = new ArrayList<>();
        for (Light previousLight : previous.getLocalLightList()) {
            Light match = null;
            for (Light light : model.getLocalLightList()) {
                if (light.getClass() == previousLight.getClass() && !oldLights.contains(light)
                        && light.getColor().equals(previousLight.getColor())
                        && Objects.equals(light.getName(), previousLight.getName())) {
                    match = light;
                    break;
                }
            }
            if (match == null) {
                return;
            }
            oldLights.add(match);
        }
        for (Light light : oldLights) {
            model.removeLight(light);
        }
        for (Light light : reloaded.getLocalLightList()) {
            model.addLight(light.clone());
        }
    }

    private void mergeGeometry(Geometry model, Geometry previous, Geometry reloaded) {
        Material oldMaterial = previous.getMaterial();
        Material material = model.getMaterial();
        if (material != null && oldMaterial != null && reloaded.getMaterial() != null) {
            if (Objects.equals(material.getKey(), oldMaterial.getKey())
                    && material.getMaterialDef() == oldMaterial.getMaterialDef()) {
                if (Objects.equals(material.getKey(), reloaded.getMaterial().getKey())) {
                    material.reloadFrom(oldMaterial, reloaded.getMaterial(), renderManager);
                } else {
                    model.setMaterial(reloaded.getMaterial());
                }
            }
        } else if (material == null && reloaded.getMaterial() != null) {
            model.setMaterial(reloaded.getMaterial());
        }
        if (model.getMesh() == previous.getMesh() && reloaded.getMesh() != null) {
            setMesh(model, reloaded.getMesh());
        }
    }

    private static void setMesh(Geometry geometry, Mesh mesh) {
        geometry.setMesh(mesh);
        geometry.updateModelBound();
        if (geometry.lodLevel >= mesh.getNumLodLevels()) {
            geometry.lodLevel = 0;
        }
        LodControl lodControl = geometry.getControl(LodControl.class);
        if (lodControl != null) {
            // Reads the levels of the mesh again
            lodControl.setSpatial(geometry);
        }
    }

    /**
     * Copies the changes of the application from the parts of the old version to
     * the parts that replace them. Transforms are left out, because it is not
     * known whether they come from an animation.
     */
    private void keepChanges(Map<String, Spatial> parts, Map<String, Spatial> oldParts, Node to, Spatial model) {
        Map<String, Spatial> newParts = getChildren(to);
        for (Map.Entry<String, Spatial> entry : parts.entrySet()) {
            Spatial part = entry.getValue();
            Spatial oldPart = oldParts.get(entry.getKey());
            Spatial newPart = newParts.get(entry.getKey());
            if (oldPart == null) {
                keepAddedPart(part, to, model);
            } else if (newPart != null && kind(part) == kind(oldPart) && kind(part) == kind(newPart)) {
                for (Control control : getAddedControls(part, oldPart)) {
                    part.removeControl(control);
                    newPart.addControl(control);
                }
                if (part instanceof Node) {
                    keepChanges(getChildren(part), getChildren(oldPart), (Node) newPart, model);
                } else {
                    // Applies the new version to the material that is in use
                    Geometry geometry = (Geometry) part;
                    mergeGeometry(geometry, (Geometry) oldPart, (Geometry) newPart);
                    newPart.setMaterial(geometry.getMaterial());
                }
            }
        }
    }

    private static void keepAddedPart(Spatial part, Node to, Spatial model) {
        Object bone = part.getUserData("AttachedBone");
        if (!(bone instanceof Joint)) {
            to.attachChild(part);
            return;
        }
        // The attachment node of a bone, see SkinningControl
        String jointName = ((Joint) bone).getName();
        SkinningControl skinning = findSkinning(model, jointName);
        if (skinning != null) {
            Node attachments = skinning.getAttachmentsNode(jointName);
            for (Spatial child : new ArrayList<>(((Node) part).getChildren())) {
                attachments.attachChild(child);
            }
        }
    }

    private static SkinningControl findSkinning(Spatial model, String jointName) {
        SkinningControl[] result = {null};
        model.breadthFirstTraversal(part -> {
            SkinningControl control = part.getControl(SkinningControl.class);
            if (result[0] == null && control != null && control.getArmature().getJoint(jointName) != null) {
                result[0] = control;
            }
        });
        return result[0];
    }

    private static List<Control> getAddedControls(Spatial part, Spatial previous) {
        List<Control> result = new ArrayList<>();
        for (int i = 0; i < part.getNumControls(); i++) {
            result.add(part.getControl(i));
        }
        result.removeAll(getOriginalControls(part, previous));
        return result;
    }

    /**
     * Finds the controls of a part that come from the file.
     */
    private static List<Control> getOriginalControls(Spatial part, Spatial previous) {
        List<Control> result = new ArrayList<>();
        for (int i = 0; i < previous.getNumControls(); i++) {
            Class<?> type = previous.getControl(i).getClass();
            for (int j = 0; j < part.getNumControls(); j++) {
                Control control = part.getControl(j);
                if (control.getClass() == type && !result.contains(control)) {
                    result.add(control);
                    break;
                }
            }
        }
        return result;
    }

    private void replaceContent(Spatial model, Spatial previous, Spatial reloaded) {
        List<Control> oldControls = getOriginalControls(model, previous);

        // Copies the parts of the new version. Every reference to its root
        // becomes a reference to the model that is in the scene.
        Cloner cloner = new Cloner();
        cloner.setCloneFunction(Mesh.class, new IdentityCloneFunction<Mesh>());
        cloner.setClonedValue(reloaded, model);
        List<Spatial> newParts = new ArrayList<>();
        if (reloaded instanceof Node) {
            for (Spatial child : ((Node) reloaded).getChildren()) {
                Spatial part = cloner.clone(child);
                part.parent = null;
                newParts.add(part);
            }
        }
        List<Control> newControls = new ArrayList<>();
        for (int i = 0; i < reloaded.getNumControls(); i++) {
            newControls.add(cloner.clone(reloaded.getControl(i)));
        }

        AnimComposer oldComposer = findComposer(model);
        mergeProperties(model, previous, reloaded);
        if (model instanceof Geometry) {
            // Meshes with bones are never shared, so they always differ
            Geometry geometry = (Geometry) model;
            Geometry copy = (Geometry) reloaded.clone();
            mergeGeometry(geometry, (Geometry) previous, copy);
            setMesh(geometry, copy.getMesh());
        }
        for (Control control : oldControls) {
            model.removeControl(control);
        }
        Map<String, Spatial> currentParts = new HashMap<>();
        Map<String, Spatial> oldParts = new HashMap<>();
        if (model instanceof Node) {
            Node node = (Node) model;
            currentParts = getChildren(node);
            oldParts = getChildren(previous);
            node.detachAllChildren();
            for (Spatial part : newParts) {
                node.attachChild(part);
                part.setTransformRefresh();
                part.setLightListRefresh();
                part.setMatParamOverrideRefresh();
            }
        }
        for (Control control : newControls) {
            model.addControl(control);
        }
        if (model instanceof Node) {
            keepChanges(currentParts, oldParts, (Node) model, model);
        }
        continueAnimations(oldComposer, findComposer(model));
    }

    private static AnimComposer findComposer(Spatial model) {
        AnimComposer[] result = {null};
        model.breadthFirstTraversal(part -> {
            if (result[0] == null) {
                result[0] = part.getControl(AnimComposer.class);
            }
        });
        return result[0];
    }

    private static void continueAnimations(AnimComposer from, AnimComposer to) {
        if (from == null || to == null || from == to) {
            return;
        }
        to.setGlobalSpeed(from.getGlobalSpeed());
        for (String layerName : from.getLayerNames()) {
            AnimLayer layer = from.getLayer(layerName);
            if (!to.getLayerNames().contains(layerName)) {
                to.makeLayer(layerName, layer.getMask());
            }
            Action action = layer.getCurrentAction();
            String actionName = layer.getCurrentActionName();
            if (action != null && actionName != null && to.hasAnimClip(actionName)) {
                Action newAction = to.setCurrentAction(actionName, layerName, layer.isLooping());
                newAction.setSpeed(action.getSpeed());
                to.setTime(layerName, layer.getTime());
            }
        }
    }
}
