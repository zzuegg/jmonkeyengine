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
package com.jme3.anim.crowd;

import com.jme3.anim.SkinningControl;
import com.jme3.animation.SkeletonControl;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.MaterialDef;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Limits;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.GeometryGroupNode;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.util.SafeArrayList;
import com.jme3.util.clone.CloneFunction;
import com.jme3.util.clone.Cloner;
import com.jme3.util.clone.IdentityCloneFunction;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Draws many animated characters with few draw calls.
 *
 * <p>Characters are ordinary models with a {@link SkinningControl}. They keep
 * their controls, so each one is animated, moved and picked on its own as
 * usual. The crowd takes over drawing: characters with the same meshes and
 * equal materials are drawn together, and all their joint matrices are uploaded
 * in one buffer. For example:
 *
 * <pre>
 * CrowdNode crowd = new CrowdNode("crowd");
 * rootNode.attachChild(crowd);
 * Spatial soldier = assetManager.loadModel("Models/Soldier.j3o");
 * for (int i = 0; i &lt; 1000; i++) {
 *     Spatial clone = CrowdNode.cloneCharacter(soldier);
 *     clone.setLocalTranslation(...);
 *     crowd.addCharacter(clone);
 *     clone.getControl(AnimComposer.class).setCurrentAction("Walk");
 * }
 * </pre>
 *
 * <p>The materials need no changes, but their definition must support it. The
 * PBRLighting, Lighting and Unshaded materials do. Material parameters must not
 * be changed on single characters after they were added, because characters
 * share one material; replace the material of the character instead.
 *
 * <p>Characters that can't be drawn this way are still attached, and drawn one
 * by one. {@link #isInstanced(Spatial)} tells. This applies to morph targets,
 * other material definitions, mirrored scales, lights and material parameter
 * overrides on single characters, and renderers without instancing.
 *
 * <p>Models can be attached to a character and detached from it at any time, for
 * example weapons. Those without a skeleton may use any material.
 */
public class CrowdNode extends GeometryGroupNode {

    private static final Logger logger = Logger.getLogger(CrowdNode.class.getName());

    /**
     * How the shaders read the joint matrices.
     */
    public enum PaletteAccess {
        /**
         * The best way that the renderer supports.
         */
        Auto,
        /**
         * A shader storage buffer, or a texture if the renderer has no storage
         * buffers in vertex shaders.
         */
        StorageBuffer,
        /**
         * A floating-point texture, which also works on OpenGL 3.3 and
         * OpenGL ES 3.0.
         */
        Texture
    }

    private static final class Character {
        final Spatial spatial;
        final List<CrowdMember> members = new ArrayList<>();
        /**
         * All geometries in scene order, including those without a part, which
         * draw themselves.
         */
        final List<Geometry> geometries = new ArrayList<>();

        Character(Spatial spatial) {
            this.spatial = spatial;
        }
    }

    private Map<Spatial, Character> characters = new IdentityHashMap<>();
    /**
     * Characters of a clone that are added as soon as the cloning is complete.
     */
    private List<Spatial> pendingCharacters = new ArrayList<>();
    private Map<Geometry, CrowdPart> partMap = new HashMap<>();
    private SafeArrayList<CrowdMember> members = new SafeArrayList<>(CrowdMember.class);
    private SafeArrayList<CrowdGeometry> groups = new SafeArrayList<>(CrowdGeometry.class);
    /**
     * How many parts use each mesh.
     */
    private Map<Mesh, Integer> meshUsers = new IdentityHashMap<>();
    private JointPalette palette = new JointPalette();
    private PaletteAccess paletteAccess = PaletteAccess.Auto;
    private boolean posesNeedUpdate = false;
    /**
     * Until the first rendering tells what the renderer supports, use what works
     * everywhere. The crowd may cast shadows before a camera sees it.
     */
    private boolean textureUsed = true;
    /**
     * False once a renderer without instancing was found.
     */
    private boolean instancingSupported = true;

    /**
     * Serialization only. Do not use.
     */
    protected CrowdNode() {
        super();
    }

    /**
     * Creates an empty crowd.
     *
     * @param name the name of the node
     */
    public CrowdNode(String name) {
        super(name);
    }

    /**
     * Clones a model without copying its meshes and materials. This saves the
     * memory that {@link Spatial#clone()} spends on vertex data of each
     * animated clone.
     *
     * <p>Such clones can't use software skinning, which writes to the mesh,
     * unless they were added to a crowd and removed again.
     *
     * @param model the model to clone
     * @return a new instance
     */
    public static Spatial cloneCharacter(Spatial model) {
        Cloner cloner = new Cloner();
        cloner.setClonedValue(model.getParent(), null);
        cloner.setCloneFunction(Material.class, new IdentityCloneFunction<Material>());
        // Geometry copies the vertices when it sees an IdentityCloneFunction.
        cloner.setCloneFunction(Mesh.class, new CloneFunction<Mesh>() {
            @Override
            public Mesh cloneObject(Cloner cloner, Mesh original) {
                return original;
            }

            @Override
            public void cloneFields(Cloner cloner, Mesh clone, Mesh original) {
                // The mesh is shared.
            }
        });
        Spatial clone = cloner.clone(model);
        // Marks the transform, lights and overrides for refresh, now that the parent is gone.
        Node temporary = new Node();
        temporary.attachChild(clone);
        temporary.detachChild(clone);
        return clone;
    }

    /**
     * Attaches a character to this node and takes over drawing it. All
     * geometries below it are included.
     *
     * @param character the model to add
     * @return true if the crowd draws it, false if it is only attached and
     * draws itself, because it can't be instanced
     */
    public boolean addCharacter(Spatial character) {
        addPendingCharacters();
        if (characters.containsKey(character)) {
            return true;
        }
        if (character.getParent() != this) {
            attachChild(character);
        }
        if (!instancingSupported) {
            return false;
        }

        Map<Geometry, SkinningControl> geometries = new IdentityHashMap<>();
        Character entry = new Character(character);
        String problem = collect(character, null, geometries, entry.geometries);
        if (problem == null && geometries.isEmpty()) {
            problem = "it has no geometry that can be instanced";
        }
        if (problem != null) {
            logger.log(Level.WARNING, "{0} is not instanced because {1}.", new Object[]{character, problem});
            return false;
        }
        register(entry, geometries);
        return true;
    }

    private void register(Character entry, Map<Geometry, SkinningControl> geometries) {
        Map<SkinningControl, CrowdMember> memberMap = new IdentityHashMap<>();
        for (Geometry geometry : entry.geometries) {
            if (!geometries.containsKey(geometry)) {
                continue;
            }
            SkinningControl skinning = geometries.get(geometry);
            CrowdMember member = null;
            if (skinning != null) {
                member = memberMap.get(skinning);
                if (member == null) {
                    member = new CrowdMember(skinning, palette);
                    skinning.setExternalSkinning(true);
                    memberMap.put(skinning, member);
                    entry.members.add(member);
                }
            }
            CrowdPart part = new CrowdPart(geometry, member);
            if (member != null) {
                member.parts.add(part);
            }
            findGroup(geometry, member != null).add(part);
            geometry.associateWithGroupNode(this, 0);
            partMap.put(geometry, part);
            meshUsers.merge(part.mesh, 1, Integer::sum);
        }
        for (CrowdMember member : entry.members) {
            // The character may be drawn before the next update.
            member.updatePose();
            member.resetMotion();
        }
        members.addAll(entry.members);
        palette.setUpdateNeeded();
        characters.put(entry.spatial, entry);
    }

    /**
     * Stops drawing a character as part of the crowd. It stays attached, looks
     * the same, and is drawn on its own from now on, for example as a ragdoll.
     *
     * @param character a character that was added before
     * @return true if it was part of the crowd, otherwise false
     */
    public boolean removeCharacter(Spatial character) {
        addPendingCharacters();
        Character entry = characters.get(character);
        if (entry == null) {
            return false;
        }
        unregister(entry);
        for (Geometry geometry : entry.geometries) {
            stopSharingMesh(geometry);
        }
        return true;
    }

    private void unregister(Character entry) {
        characters.remove(entry.spatial);
        for (Geometry geometry : entry.geometries) {
            if (partMap.containsKey(geometry)) {
                // Calls onGeometryUnassociated().
                geometry.unassociateFromGroupNode();
            }
        }
        for (CrowdMember member : entry.members) {
            member.skinning.setExternalSkinning(false);
            member.dispose();
            members.remove(member);
        }
    }

    /**
     * Software skinning writes to the mesh. Without a copy, that would deform
     * the characters that still use it.
     */
    private void stopSharingMesh(Geometry geometry) {
        Mesh mesh = geometry.getMesh();
        if (mesh != null && mesh.isAnimated() && meshUsers.containsKey(mesh)) {
            geometry.setMesh(mesh.cloneForAnim());
        }
    }

    /**
     * Looks for changes that no callback reports: models that were attached to
     * a character or detached from it, and new settings.
     */
    private void updateCharacter(Character entry) {
        if (checkNextGeometries(entry, entry.spatial, getShadowMode(), getQueueBucket(), 0)
                != entry.geometries.size()) {
            rebuild(entry);
        }
    }

    /**
     * Compares a branch of a character with the geometries that are known.
     *
     * @param next the position of the first geometry of the branch in the list
     * @return the position after the branch, or -1 if something changed
     */
    private int checkNextGeometries(Character entry, Spatial spatial, ShadowMode parentShadows,
            Bucket parentBucket, int next) {
        if (spatial.getLocalLightList().size() > 0 || hasOverrides(spatial)) {
            return -1;
        }
        ShadowMode shadows = spatial.getLocalShadowMode();
        if (shadows == ShadowMode.Inherit) {
            shadows = parentShadows;
        }
        Bucket bucket = spatial.getLocalQueueBucket();
        if (bucket == Bucket.Inherit) {
            bucket = parentBucket;
        }
        if (spatial instanceof Node) {
            for (Spatial child : ((Node) spatial).getChildren()) {
                next = checkNextGeometries(entry, child, shadows, bucket, next);
                if (next < 0) {
                    return -1;
                }
            }
            return next;
        }
        if (!(spatial instanceof Geometry)) {
            return next;
        }
        if (next >= entry.geometries.size() || entry.geometries.get(next) != spatial) {
            return -1;
        }
        Geometry geometry = (Geometry) spatial;
        CrowdPart part = partMap.get(geometry);
        if (part != null) {
            if (isMirrored(geometry)) {
                return -1;
            }
            if (!part.group.isSameState(shadows, bucket, geometry.getLodLevel())) {
                changeGroup(part);
            }
        }
        return next + 1;
    }

    /**
     * Registers a character again after its scene graph changed.
     */
    private void rebuild(Character entry) {
        Character updated = new Character(entry.spatial);
        Map<Geometry, SkinningControl> geometries = new IdentityHashMap<>();
        String problem = collect(entry.spatial, null, geometries, updated.geometries);
        unregister(entry);
        if (problem == null && !geometries.isEmpty()) {
            register(updated, geometries);
        } else {
            logger.log(Level.WARNING, "{0} is no longer instanced because {1}.",
                    new Object[]{entry.spatial, problem == null ? "it has no geometry left" : problem});
        }
        for (Geometry geometry : entry.geometries) {
            if (!partMap.containsKey(geometry)) {
                stopSharingMesh(geometry);
            }
        }
    }

    /**
     * Tells whether the crowd draws a character.
     *
     * @param character the character to look up
     * @return true if it is drawn with instancing, false if it draws itself or
     * was never added
     */
    public boolean isInstanced(Spatial character) {
        addPendingCharacters();
        return characters.containsKey(character);
    }

    /**
     * @return the number of characters that the crowd draws
     */
    public int getNumCharacters() {
        addPendingCharacters();
        return characters.size();
    }

    /**
     * Call this after moving a character to an unrelated pose, so that motion
     * vectors don't show the jump as fast movement.
     *
     * @param character a character of this crowd
     */
    public void resetMotion(Spatial character) {
        addPendingCharacters();
        Character entry = characters.get(character);
        if (entry != null) {
            for (CrowdMember member : entry.members) {
                member.resetMotion();
            }
        }
    }

    /**
     * Selects how shaders read the joint matrices.
     *
     * @param paletteAccess the desired way (default=Auto)
     */
    public void setPaletteAccess(PaletteAccess paletteAccess) {
        if (paletteAccess == null) {
            throw new IllegalArgumentException("paletteAccess cannot be null");
        }
        this.paletteAccess = paletteAccess;
    }

    /**
     * @return how shaders read the joint matrices
     */
    public PaletteAccess getPaletteAccess() {
        return paletteAccess;
    }

    /**
     * Access the joint matrices of all characters.
     *
     * @return the pre-existing palette
     */
    public JointPalette getJointPalette() {
        return palette;
    }

    /**
     * Collects the geometries of a character.
     *
     * @param skinning the control that deforms the meshes below the spatial
     * @param geometries stores the geometries that can be instanced, with the
     * control that deforms them or null
     * @param order stores all geometries in scene order
     * @return why the character can't be instanced, or null if it can
     */
    private String collect(Spatial spatial, SkinningControl skinning,
            Map<Geometry, SkinningControl> geometries, List<Geometry> order) {
        if (spatial.getControl(SkeletonControl.class) != null) {
            return "it uses the old animation system";
        }
        if (hasOverrides(spatial)) {
            return spatial.getName() + " overrides material parameters";
        }
        if (spatial.getLocalLightList().size() > 0) {
            return spatial.getName() + " has its own lights";
        }
        SkinningControl own = spatial.getControl(SkinningControl.class);
        if (own != null) {
            skinning = own;
        }
        if (spatial instanceof GeometryGroupNode) {
            return "it contains the batch or instance node " + spatial.getName();
        }
        if (spatial instanceof Node) {
            for (Spatial child : ((Node) spatial).getChildren()) {
                String problem = collect(child, skinning, geometries, order);
                if (problem != null) {
                    return problem;
                }
            }
        } else if (spatial instanceof Geometry) {
            Geometry geometry = (Geometry) spatial;
            boolean skinned = geometry.getMesh() != null && geometry.getMesh().isAnimated();
            String problem = findProblem(geometry, skinned, skinning);
            order.add(geometry);
            if (problem == null) {
                geometries.put(geometry, skinned ? skinning : null);
            } else if (skinned) {
                return problem;
            }
            // Others can draw themselves, whatever the character does.
        }
        return null;
    }

    private static boolean hasOverrides(Spatial spatial) {
        for (MatParamOverride override : spatial.getLocalMatParamOverrides().getArray()) {
            String name = override.getName();
            if (!name.equals("NumberOfBones") && !name.equals("BoneMatrices")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Mirrored triangles need the opposite face culling, so they can't be drawn
     * together with others.
     */
    private static boolean isMirrored(Geometry geometry) {
        Vector3f scale = geometry.getWorldScale();
        return scale.x * scale.y * scale.z < 0f;
    }

    private String findProblem(Geometry geometry, boolean skinned, SkinningControl skinning) {
        String name = geometry.getName();
        Mesh mesh = geometry.getMesh();
        if (mesh == null || geometry.getMaterial() == null) {
            return name + " has no mesh or no material";
        }
        if (geometry.isGrouped() && partMap.get(geometry) == null) {
            return name + " belongs to another group node";
        }
        if (mesh.hasMorphTargets()) {
            return name + " has morph targets";
        }
        if (geometry.isIgnoreTransform()) {
            return name + " ignores its transform";
        }
        if (isMirrored(geometry)) {
            return name + " has a mirrored scale";
        }
        MaterialDef def = geometry.getMaterial().getMaterialDef();
        if (def.getMaterialParam("UseInstancing") == null) {
            return "the material " + def.getName() + " does not support instancing";
        }
        if (skinned) {
            if (skinning == null) {
                return name + " has no SkinningControl";
            }
            if (def.getMaterialParam("JointPalette") == null || def.getMaterialParam("JointPaletteMap") == null) {
                return "the material " + def.getName() + " does not support instanced skinning";
            }
            if (mesh.getBuffer(VertexBuffer.Type.HWBoneIndex) == null
                    || mesh.getBuffer(VertexBuffer.Type.HWBoneWeight) == null
                    || mesh.getBuffer(VertexBuffer.Type.BindPosePosition) == null) {
                return name + " is not prepared for hardware skinning";
            }
        }
        return null;
    }

    private CrowdGeometry findGroup(Geometry geometry, boolean skinned) {
        for (CrowdGeometry group : groups.getArray()) {
            if (group.accepts(geometry, skinned)) {
                return group;
            }
        }
        CrowdGeometry group = new CrowdGeometry(geometry, skinned);
        groups.add(group);
        attachChild(group);
        return group;
    }

    private void removePart(CrowdPart part) {
        CrowdGeometry group = part.group;
        partMap.remove(part.geometry);
        meshUsers.computeIfPresent(part.mesh, (mesh, users) -> users > 1 ? users - 1 : null);
        if (part.member != null) {
            part.member.parts.remove(part);
        }
        leaveGroup(part, group);
    }

    private void leaveGroup(CrowdPart part, CrowdGeometry group) {
        group.remove(part);
        if (group.isEmpty()) {
            groups.remove(group);
            super.detachChildAt(getChildIndex(group));
            group.dispose();
        }
    }

    private void relocate(Geometry geometry) {
        CrowdPart part = partMap.get(geometry);
        if (part == null || part.group == null) {
            return;
        }
        boolean skinned = part.member != null;
        if (geometry.getMesh() != part.mesh
                || findProblem(geometry, skinned, skinned ? part.member.skinning : null) != null) {
            Spatial character = geometry;
            while (character != null && !characters.containsKey(character)) {
                character = character.getParent();
            }
            if (character != null) {
                rebuild(characters.get(character));
            }
        } else if (!part.group.accepts(geometry, skinned)) {
            changeGroup(part);
        }
    }

    private void changeGroup(CrowdPart part) {
        leaveGroup(part, part.group);
        findGroup(part.geometry, part.member != null).add(part);
        if (part.member != null) {
            part.updateModelBound();
        }
    }

    private void addPendingCharacters() {
        if (pendingCharacters.isEmpty()) {
            return;
        }
        ungroupPendingCharacters();
        List<Spatial> pending = pendingCharacters;
        pendingCharacters = new ArrayList<>();
        for (Spatial character : pending) {
            if (character.getParent() == this) {
                addCharacter(character);
            }
        }
    }

    /**
     * Cloned geometries refer to the group node, but no group draws them yet.
     */
    private void ungroupPendingCharacters() {
        for (Spatial character : pendingCharacters) {
            character.depthFirstTraversal(spatial -> {
                if (spatial instanceof Geometry && ((Geometry) spatial).isGrouped()) {
                    ((Geometry) spatial).unassociateFromGroupNode();
                }
            });
        }
    }

    @Override
    public void updateLogicalState(float tpf) {
        addPendingCharacters();
        super.updateLogicalState(tpf);
        posesNeedUpdate = true;
        // Not in updateGeometricState(), where the scene graph must not change.
        for (Character character : characters.values().toArray(new Character[0])) {
            updateCharacter(character);
        }
        // Also makes sure that updateGeometricState() gets here.
        for (CrowdGeometry group : groups.getArray()) {
            group.refreshBound();
        }
    }

    @Override
    public void updateGeometricState() {
        // Without a logical update, they draw themselves.
        ungroupPendingCharacters();
        if (posesNeedUpdate) {
            // All controls are done now, so the armatures have their final pose.
            posesNeedUpdate = false;
            for (CrowdMember member : members.getArray()) {
                member.updatePose();
            }
            palette.setUpdateNeeded();
        }
        super.updateGeometricState();
        palette.flush();
        for (CrowdGeometry group : groups.getArray()) {
            group.setPalette(palette, textureUsed);
            group.beginFrame();
        }
    }

    @Override
    public void runControlRender(RenderManager rm, ViewPort vp) {
        super.runControlRender(rm, vp);
        Renderer renderer = rm.getRenderer();
        EnumSet<Caps> caps = renderer.getCaps();
        if (!caps.contains(Caps.MeshInstancing)) {
            stopInstancing();
            return;
        }
        textureUsed = isTextureUsed(renderer);
        for (CrowdGeometry group : groups.getArray()) {
            group.setPalette(palette, textureUsed);
            group.updateInstances(vp.getCamera());
        }
    }

    private boolean isTextureUsed(Renderer renderer) {
        if (paletteAccess == PaletteAccess.Texture) {
            return true;
        }
        EnumSet<Caps> caps = renderer.getCaps();
        if (!caps.contains(Caps.ShaderStorageBufferObject) || caps.contains(Caps.OpenGLES30)) {
            // OpenGL ES doesn't guarantee storage buffers in vertex shaders.
            return true;
        }
        Integer blocks = renderer.getLimits().get(Limits.ShaderStorageBufferObjectMaxVertexBlocks);
        return blocks != null && blocks < 1;
    }

    /**
     * Lets all characters draw themselves, starting with the current frame.
     */
    private void stopInstancing() {
        if (!instancingSupported) {
            return;
        }
        logger.log(Level.WARNING, "{0}: this renderer has no instancing, so characters are drawn one by one.", this);
        instancingSupported = false;
        for (Spatial character : new ArrayList<>(characters.keySet())) {
            removeCharacter(character);
        }
        // Rendering has started already and expects an updated scene.
        Spatial root = this;
        while (root.getParent() != null) {
            root = root.getParent();
        }
        root.updateGeometricState();
    }

    @Override
    public Spatial detachChildAt(int index) {
        Spatial child = getChild(index);
        if (child instanceof CrowdGeometry) {
            // Drawing stops when the last character is removed.
            throw new IllegalArgumentException("Remove the characters instead of " + child);
        }
        removeCharacter(child);
        // Groups may have been removed.
        return super.detachChildAt(getChildIndex(child));
    }

    @Override
    public void detachAllChildren() {
        for (Spatial child : new ArrayList<>(getChildren())) {
            if (!(child instanceof CrowdGeometry)) {
                detachChild(child);
            }
        }
    }

    /**
     * Frees the native memory of the joint matrices early. Without this call it
     * is freed by garbage collection. Removes all characters first.
     */
    public void dispose() {
        addPendingCharacters();
        for (Spatial character : new ArrayList<>(characters.keySet())) {
            removeCharacter(character);
        }
        palette.dispose();
        palette = new JointPalette();
    }

    @Override
    public void onTransformChange(Geometry geom) {
        // The transforms are read before each frame.
    }

    @Override
    public void onBoundChange(Geometry geom) {
        CrowdPart part = partMap.get(geom);
        if (part != null && part.group != null) {
            part.group.refreshBound();
        }
    }

    @Override
    public void onMaterialChange(Geometry geom) {
        relocate(geom);
    }

    @Override
    public void onMeshChange(Geometry geom) {
        relocate(geom);
    }

    @Override
    public void onGeometryUnassociated(Geometry geom) {
        CrowdPart part = partMap.get(geom);
        if (part != null) {
            removePart(part);
        }
    }

    private SafeArrayList<Spatial> getChildrenWithoutGroups() {
        SafeArrayList<Spatial> result = new SafeArrayList<>(Spatial.class);
        for (Spatial child : children.getArray()) {
            if (!(child instanceof CrowdGeometry)) {
                result.add(child);
            }
        }
        return result;
    }

    /**
     * Called internally by com.jme3.util.clone.Cloner. Do not call directly.
     */
    @Override
    public void cloneFields(Cloner cloner, Object original) {
        List<Spatial> originalCharacters = new ArrayList<>(pendingCharacters);
        for (Spatial child : children.getArray()) {
            if (characters.containsKey(child)) {
                originalCharacters.add(child);
            }
        }
        // The clone makes its own groups.
        children = getChildrenWithoutGroups();
        characters = new IdentityHashMap<>();
        partMap = new HashMap<>();
        members = new SafeArrayList<>(CrowdMember.class);
        groups = new SafeArrayList<>(CrowdGeometry.class);
        meshUsers = new IdentityHashMap<>();
        pendingCharacters = new ArrayList<>();
        palette = new JointPalette();
        posesNeedUpdate = false;

        super.cloneFields(cloner, original);

        for (Spatial character : originalCharacters) {
            // It may be incomplete, for example if the cloning started there.
            pendingCharacters.add(cloner.clone(character));
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        addPendingCharacters();
        SafeArrayList<Spatial> allChildren = children;
        children = getChildrenWithoutGroups();
        try {
            super.write(ex);
            List<Integer> indices = new ArrayList<>();
            for (int i = 0; i < children.size(); i++) {
                if (characters.containsKey(children.get(i))) {
                    indices.add(i);
                }
            }
            int[] characterIndices = new int[indices.size()];
            for (int i = 0; i < characterIndices.length; i++) {
                characterIndices[i] = indices.get(i);
            }
            OutputCapsule capsule = ex.getCapsule(this);
            capsule.write(characterIndices, "characters", null);
            capsule.write(paletteAccess, "paletteAccess", PaletteAccess.Auto);
        } finally {
            children = allChildren;
        }
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);
        paletteAccess = capsule.readEnum("paletteAccess", PaletteAccess.class, PaletteAccess.Auto);
        int[] characterIndices = capsule.readIntArray("characters", null);
        if (characterIndices != null) {
            List<Spatial> loaded = new ArrayList<>(getChildren());
            for (int index : characterIndices) {
                addCharacter(loaded.get(index));
            }
        }
    }
}
