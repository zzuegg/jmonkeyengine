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
import com.jme3.light.LightFilter;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKey;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.shader.VarType;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.util.SafeArrayList;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Computes how far each pixel has moved since the previous frame, for techniques that
 * combine several frames. Such a technique creates one, and calls
 * {@link #initialize(AssetManager)}, {@link #build(FrameGraphBuilder)} and
 * {@link #cleanup()} from its own methods with these names.
 * <p>
 * Covers the movement of the camera, of opaque objects and instances, and of skinned
 * meshes and crowds.
 * Meshes that change on the CPU get the movement of the object as a whole. Vertices that a
 * shader moves, such as leaves in the wind, are covered if the material definition has a
 * technique named {@value #TECHNIQUE}; {@code Common/ShaderLib/MotionVectors.glsllib} tells
 * how to write one. Without it, these pixels get the movement of the camera, like transparent
 * objects and morph targets.
 */
public final class MotionVectors {

    /**
     * The name of the technique with which a material draws its own motion vectors. Objects
     * whose material definition has it are drawn in every frame.
     */
    public static final String TECHNIQUE = "MotionVectors";
    /** The length of the array in MotionVectors.glsllib, which describes it. */
    private static final int DATA_LENGTH = 14;

    /** The slot order decides which objects are in the depth buffer. */
    private static final FrameKey<Boolean> HAS_ALL_OBJECTS = FrameKey.of("VelocityHasAllObjects", Boolean.class);
    /** Must match ObjectMotion.vert. */
    private static final int TEXELS_PER_ROW = 1536;
    private static final int PURGE_INTERVAL = 256;
    /** Where no object has moved, see JoinedMotion.frag. */
    private static final ColorRGBA NO_MOTION = new ColorRGBA(1000f, 1000f, 0f, 0f);

    /** What is known about an object from the last frame in which it was visible. */
    private static final class ObjectState {
        final Matrix4f world = new Matrix4f();
        /** Where the previous places of its instances are. */
        int first;
        long frame = -2;
    }

    /** The bones of an object in the last frame in which it was visible. */
    private static final class BoneState {
        float[] rows = new float[0];
        long frame = -2;
        int first;
        boolean changed;
    }

    /** What is known about a view port from its last frame. */
    private static final class ViewState {
        final Map<Geometry, ObjectState> objects = new IdentityHashMap<>();
        final Map<Matrix4f[], BoneState> bones = new IdentityHashMap<>();
        final Matrix4f projection = new Matrix4f();
        final Matrix4f rotation = new Matrix4f();
        final Vector3f location = new Vector3f();
        float time;
        long frame = -2;
    }

    private final Map<ViewPort, ViewState> views = new WeakHashMap<>();
    private final List<Geometry> moving = new ArrayList<>();
    private final List<Matrix4f> movingFrom = new ArrayList<>();
    private Material cameraMotion;
    private Material objectMotion;
    private Material joinedMotion;
    private DataTexture previousMatrices;
    private int matrixCount;
    private final Vector4f[] data = new Vector4f[DATA_LENGTH];
    private final MatParamOverride dataOverride = new MatParamOverride(VarType.Vector4Array, "MotionData", data);
    private final MatParamOverride depthOverride = new MatParamOverride(VarType.Texture2D, "MotionDepth", null);
    private final MatParamOverride depthStepOverride = new MatParamOverride(VarType.Float, "MotionDepthStep", 0f);
    private final MatParamOverride matricesOverride = new MatParamOverride(VarType.Texture2D, "PreviousMatrices", null);

    private final Matrix4f projection = new Matrix4f();
    private final Matrix4f rotation = new Matrix4f();
    private final Vector3f location = new Vector3f();
    private final Matrix4f previousProjection = new Matrix4f();
    private final Matrix4f previousRotation = new Matrix4f();
    private final Vector3f previousLocation = new Vector3f();
    private float previousTime;

    public MotionVectors() {
        for (int i = 0; i < data.length; i++) {
            data[i] = new Vector4f();
        }
    }

    public static boolean isSupported(Renderer renderer) {
        return (renderer.getCaps().contains(Caps.GLSL330) || renderer.getCaps().contains(Caps.OpenGLES30))
                && renderer.getCaps().contains(Caps.HalfFloatColorBufferRG);
    }

    /**
     * Loads the materials.
     *
     * @param assetManager for loading assets (not null)
     */
    public void initialize(AssetManager assetManager) {
        cameraMotion = new Material(assetManager, "Common/MatDefs/FrameGraph/CameraMotion.j3md");
        objectMotion = new Material(assetManager, "Common/MatDefs/FrameGraph/ObjectMotion.j3md");
        joinedMotion = new Material(assetManager, "Common/MatDefs/FrameGraph/JoinedMotion.j3md");
        previousMatrices = new DataTexture(Format.RGBA32F, 4, TEXELS_PER_ROW);
    }

    /**
     * Returns the motion vectors of the objects in {@link FrameKeys#SCENE_DEPTH}. Adds the
     * passes for them and publishes the result as {@link FrameKeys#VELOCITY}, unless an
     * earlier technique has done so already.
     *
     * @param builder the builder (not null)
     * @return the motion vectors (not null)
     */
    public FrameTexture build(FrameGraphBuilder builder) {
        // Before lighting, the depth buffer holds only the objects of the G-buffer.
        boolean hasAllObjects = builder.find(FrameKeys.SCENE_COLOR) != null;
        FrameTexture published = builder.find(FrameKeys.VELOCITY);
        if (published != null && (!hasAllObjects || !Boolean.FALSE.equals(builder.find(HAS_ALL_OBJECTS)))) {
            return published;
        }
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        FrameTexture velocity = builder.createTexture("Velocity",
                TextureDesc.screen(Format.RG16F).withLinearFilter(false));
        int samples = depth.getResolvedSamples();
        FrameTexture cameraVelocity = samples == 1 ? velocity : builder.createTexture("Camera velocity",
                velocity.getDesc());
        builder.addPass("Camera motion").write(cameraVelocity)
                .fullscreen(cameraMotion)
                .texture("Depth", depth)
                .prepare(this::update);
        if (samples == 1) {
            builder.addPass("Object motion").modify(velocity).read(depth)
                    .execute(context -> drawObjects(context, depth));
        } else {
            // The depth is the one of an object even if it only touches the edge of a pixel, so
            // its motion has to be there too.
            FrameTexture objectVelocity = builder.createTexture("Object velocity",
                    velocity.getDesc().withSamples(samples));
            builder.addPass("Object motion").write(objectVelocity, NO_MOTION).read(depth)
                    .execute(context -> drawObjects(context, depth));
            builder.addPass("Join motion").write(velocity).fullscreen(joinedMotion)
                    .texture("CameraVelocity", cameraVelocity)
                    .texture("ObjectVelocity", objectVelocity)
                    .param("Samples", samples);
        }
        builder.publish(FrameKeys.VELOCITY, velocity);
        builder.publish(HAS_ALL_OBJECTS, hasAllObjects);
        return velocity;
    }

    /**
     * Compares the scene with the previous frame.
     */
    private void update(PassContext context) {
        ViewState view = views.computeIfAbsent(context.getViewPort(), key -> new ViewState());
        long frame = context.getFrame();

        // The camera of the view port has no jitter.
        Camera camera = context.getViewPort().getCamera();
        projection.set(camera.getProjectionMatrix());
        location.set(camera.getLocation());
        setRotation(camera.getViewMatrix(), rotation);
        boolean known = view.frame == frame - 1;
        if (!known) {
            // What is known about the objects is from another time.
            view.objects.clear();
            view.bones.clear();
        }
        previousProjection.set(known ? view.projection : projection);
        previousRotation.set(known ? view.rotation : rotation);
        previousLocation.set(known ? view.location : location);
        view.projection.set(projection);
        view.rotation.set(rotation);
        view.location.set(location);
        float time = context.getRenderManager().getShaderTime();
        previousTime = known ? view.time : time;
        view.time = time;
        view.frame = frame;

        // All of this is relative to the camera, to stay precise far from the origin.
        Matrix4f viewToPreviousClip = previousProjection.mult(previousRotation).multLocal(rotation.transpose());
        Vector4f offset = previousProjection.mult(previousRotation).mult(
                new Vector4f(location.x - previousLocation.x, location.y - previousLocation.y,
                        location.z - previousLocation.z, 0f));
        cameraMotion.setMatrix4("ViewToClip", projection);
        cameraMotion.setMatrix4("ViewToPreviousClip", viewToPreviousClip);
        cameraMotion.setVector4("PreviousClipOffset", offset);

        findMovingObjects(view, context.getViewPort().getQueue().getList(Bucket.Opaque), frame);
        if (frame % PURGE_INTERVAL == 0) {
            purge(view, frame);
        }
    }

    private void findMovingObjects(ViewState view, GeometryList objects, long frame) {
        moving.clear();
        movingFrom.clear();
        matrixCount = 0;
        for (int i = 0; i < objects.size(); i++) {
            Geometry geometry = objects.get(i);
            ObjectState state = view.objects.get(geometry);
            if (state == null) {
                state = new ObjectState();
                view.objects.put(geometry, state);
            }
            Matrix4f world = geometry.getWorldMatrix();
            boolean known = state.frame == frame - 1;
            state.frame = frame;
            Matrix4f[] bones = findBones(geometry);
            boolean own = hasOwnTechnique(geometry);
            boolean deforms = bones != null && updateBones(view, bones, frame) || own;
            if (geometry instanceof InstancedGeometry) {
                // Members of a crowd carry their poses with them.
                boolean posed = deforms || hasPalette(geometry);
                deforms = updateInstances(view, (InstancedGeometry) geometry, state, frame, posed);
            }
            if (deforms || known && !geometry.isIgnoreTransform() && !world.equals(state.world)) {
                moving.add(geometry);
                movingFrom.add(known ? state.world.clone() : world.clone());
            }
            state.world.set(world);
        }
        if (matrixCount > 0 && !moving.isEmpty()) {
            previousMatrices.upload(matrixCount * 12);
        }
    }

    /**
     * Puts the previous places of all instances into the texture and remembers the current
     * ones.
     *
     * @param posed true if the instances are drawn even if none of them has moved
     * @return true if the instances have to be drawn
     */
    private boolean updateInstances(ViewState view, InstancedGeometry group, ObjectState groupState, long frame,
            boolean posed) {
        int count = group.getNumVisibleInstances();
        if (count > 0 && group.getVisibleInstance(0) == group) {
            // The instances are only matrices on the GPU, such as plants. They never change.
            return posed;
        }
        int start = matrixCount * 12;
        boolean draw = posed;
        if (draw) {
            previousMatrices.reserve(start + count * 12);
        }
        for (int i = 0; i < count; i++) {
            Geometry instance = group.getVisibleInstance(i);
            ObjectState state = view.objects.get(instance);
            if (state == null) {
                state = new ObjectState();
                view.objects.put(instance, state);
            }
            Matrix4f world = instance.getWorldMatrix();
            if (state.frame != frame - 1) {
                state.world.set(world);
            }
            if (!draw && !state.world.equals(world)) {
                // The first one that has moved. All before it are where they were.
                draw = true;
                previousMatrices.reserve(start + count * 12);
                for (int j = 0; j < i; j++) {
                    writePrevious(group.getVisibleInstance(j).getWorldMatrix(), start + j * 12);
                }
            }
            if (draw) {
                writePrevious(state.world, start + i * 12);
            }
            state.world.set(world);
            state.frame = frame;
        }
        groupState.first = matrixCount;
        if (draw) {
            matrixCount += count;
        }
        return draw;
    }

    /** Writes a place relative to the previous camera. */
    private void writePrevious(Matrix4f world, int to) {
        float[] target = previousMatrices.data;
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 4; column++) {
                target[to + row * 4 + column] = world.get(row, column);
            }
        }
        target[to + 3] -= previousLocation.x;
        target[to + 7] -= previousLocation.y;
        target[to + 11] -= previousLocation.z;
    }

    private static Object findOverride(Geometry geometry, String name) {
        SafeArrayList<MatParamOverride> overrides = geometry.getWorldMatParamOverrides();
        for (int i = 0; i < overrides.size(); i++) {
            MatParamOverride override = overrides.get(i);
            if (override.isEnabled() && override.getName().equals(name)) {
                return override.getValue();
            }
        }
        return null;
    }

    private static boolean hasOwnTechnique(Geometry geometry) {
        return geometry.getMaterial().getMaterialDef().getTechniqueDefs(TECHNIQUE) != null;
    }

    private static boolean hasPalette(Geometry geometry) {
        return findOverride(geometry, "JointPalette") != null || findOverride(geometry, "JointPaletteMap") != null;
    }

    private static Matrix4f[] findBones(Geometry geometry) {
        if (findOverride(geometry, "NumberOfBones") == null) {
            return null;
        }
        return (Matrix4f[]) findOverride(geometry, "BoneMatrices");
    }

    /**
     * Puts the previous pose into the texture and remembers the current one.
     *
     * @return true if the pose has changed
     */
    private boolean updateBones(ViewState view, Matrix4f[] bones, long frame) {
        BoneState state = view.bones.get(bones);
        if (state == null) {
            state = new BoneState();
            view.bones.put(bones, state);
        }
        if (state.frame == frame) {
            // Another part of the same model.
            return state.changed;
        }
        boolean known = state.frame == frame - 1 && state.rows.length == bones.length * 12;
        state.frame = frame;
        if (state.rows.length != bones.length * 12) {
            state.rows = new float[bones.length * 12];
        }
        int start = matrixCount * 12;
        previousMatrices.reserve(start + state.rows.length);
        float[] target = previousMatrices.data;
        boolean changed = false;
        for (int i = 0; i < bones.length; i++) {
            Matrix4f m = bones[i];
            int to = i * 12;
            for (int row = 0; row < 3; row++) {
                for (int column = 0; column < 4; column++) {
                    float value = m.get(row, column);
                    float before = known ? state.rows[to] : value;
                    changed |= before != value;
                    target[start + to] = before;
                    state.rows[to] = value;
                    to++;
                }
            }
        }
        // Also needed without a change, when the object moves as a whole.
        state.first = matrixCount;
        state.changed = changed;
        matrixCount += bones.length;
        return changed;
    }

    private void drawObjects(PassContext context, FrameTexture depth) {
        if (moving.isEmpty()) {
            return;
        }
        RenderManager renderManager = context.getRenderManager();
        ViewState view = views.get(context.getViewPort());
        Matrix4f viewProjection = projection.mult(rotation);
        Matrix4f previousViewProjection = previousProjection.mult(previousRotation);
        Matrix4f relative = new Matrix4f();
        Texture depthTexture = context.getTexture(depth);
        // Far away, reversed depth is much smaller than the steps of an integer format.
        float depthStep = depthTexture.getImage().getFormat() == Format.Depth32F ? 0f : 1f / (1 << 24);
        objectMotion.setTexture("Depth", depthTexture);
        objectMotion.setFloat("DepthStep", depthStep);
        objectMotion.setTexture("PreviousMatrices", previousMatrices.texture);
        objectMotion.setVector2("InverseResolution",
                new Vector2f(1f / context.getWidth(), 1f / context.getHeight()));

        Material forcedMaterial = renderManager.getForcedMaterial();
        String forcedTechnique = renderManager.getForcedTechnique();
        RenderState forcedState = renderManager.getForcedRenderState();
        LightFilter lightFilter = renderManager.getLightFilter();
        renderManager.setForcedMaterial(objectMotion);
        renderManager.setForcedTechnique(null);
        depthOverride.setValue(depthTexture);
        depthStepOverride.setValue(depthStep);
        matricesOverride.setValue(previousMatrices.texture);
        renderManager.addForcedMatParam(dataOverride);
        renderManager.addForcedMatParam(depthOverride);
        renderManager.addForcedMatParam(depthStepOverride);
        renderManager.addForcedMatParam(matricesOverride);
        setCameras(viewProjection, previousViewProjection);
        renderManager.setForcedRenderState(null);
        renderManager.setLightFilter(null);
        try {
            for (int i = 0; i < moving.size(); i++) {
                Geometry geometry = moving.get(i);
                boolean instanced = geometry instanceof InstancedGeometry;
                if (instanced) {
                    objectMotion.setInt("FirstPreviousInstance", view.objects.get(geometry).first);
                }
                if (hasOwnTechnique(geometry)) {
                    drawWithOwnMaterial(renderManager, view, geometry, movingFrom.get(i));
                    continue;
                }
                Matrix4f world = instanced || geometry.isIgnoreTransform() ? Matrix4f.IDENTITY : geometry.getWorldMatrix();
                Matrix4f previousWorld = instanced || geometry.isIgnoreTransform() ? Matrix4f.IDENTITY : movingFrom.get(i);
                objectMotion.setMatrix4("CurrentMatrix",
                        viewProjection.mult(setRelative(world, location, relative)));
                // The previous places of instances are relative to the camera already.
                objectMotion.setMatrix4("PreviousMatrix", instanced ? previousViewProjection
                        : previousViewProjection.mult(setRelative(previousWorld, previousLocation, relative)));
                objectMotion.setBoolean("UseInstancing", instanced);
                Matrix4f[] bones = findBones(geometry);
                BoneState pose = bones == null ? null : view.bones.get(bones);
                if (pose != null) {
                    objectMotion.setInt("FirstPreviousBone", pose.first);
                }
                RenderState state = geometry.getMaterial().getAdditionalRenderState();
                objectMotion.getAdditionalRenderState().setFaceCullMode(state.getFaceCullMode());
                objectMotion.getAdditionalRenderState().setPolyOffset(state.getPolyOffsetFactor(),
                        state.getPolyOffsetUnits());
                renderManager.renderGeometry(geometry);
            }
        } finally {
            renderManager.removeForcedMatParam(dataOverride);
            renderManager.removeForcedMatParam(depthOverride);
            renderManager.removeForcedMatParam(depthStepOverride);
            renderManager.removeForcedMatParam(matricesOverride);
            depthOverride.setValue(null);
            renderManager.setForcedMaterial(forcedMaterial);
            renderManager.setForcedTechnique(forcedTechnique);
            renderManager.setForcedRenderState(forcedState);
            renderManager.setLightFilter(lightFilter);
            objectMotion.clearParam("Depth");
            moving.clear();
            movingFrom.clear();
        }
    }

    /** Fills the part of the array that is the same for all objects. */
    private void setCameras(Matrix4f viewProjection, Matrix4f previousViewProjection) {
        for (int row = 0; row < 4; row++) {
            setRow(data[row], viewProjection, row);
            setRow(data[4 + row], previousViewProjection, row);
        }
        data[11].set(location.x, location.y, location.z, previousTime);
        data[12].set(previousLocation.x, previousLocation.y, previousLocation.z, 0f);
    }

    private static void setRow(Vector4f store, Matrix4f matrix, int row) {
        store.set(matrix.get(row, 0), matrix.get(row, 1), matrix.get(row, 2), matrix.get(row, 3));
    }

    private void drawWithOwnMaterial(RenderManager renderManager, ViewState view, Geometry geometry,
            Matrix4f previousWorld) {
        Matrix4f world = geometry.isIgnoreTransform() ? Matrix4f.IDENTITY : previousWorld;
        Matrix4f relative = setRelative(world, previousLocation, new Matrix4f());
        for (int row = 0; row < 3; row++) {
            setRow(data[8 + row], relative, row);
        }
        Matrix4f[] bones = findBones(geometry);
        BoneState pose = bones == null ? null : view.bones.get(bones);
        data[13].set(geometry instanceof InstancedGeometry ? view.objects.get(geometry).first : 0f,
                pose == null ? 0f : pose.first, 0f, 0f);
        Material forced = renderManager.getForcedMaterial();
        renderManager.setForcedMaterial(null);
        renderManager.setForcedTechnique(TECHNIQUE);
        renderManager.renderGeometry(geometry);
        renderManager.setForcedTechnique(null);
        renderManager.setForcedMaterial(forced);
    }

    private static Matrix4f setRelative(Matrix4f world, Vector3f origin, Matrix4f store) {
        store.set(world);
        store.m03 -= origin.x;
        store.m13 -= origin.y;
        store.m23 -= origin.z;
        return store;
    }

    private static void setRotation(Matrix4f viewMatrix, Matrix4f store) {
        store.set(viewMatrix);
        store.m03 = 0f;
        store.m13 = 0f;
        store.m23 = 0f;
    }

    private static void purge(ViewState view, long frame) {
        for (Iterator<ObjectState> it = view.objects.values().iterator(); it.hasNext();) {
            if (it.next().frame < frame - 1) {
                it.remove();
            }
        }
        for (Iterator<BoneState> it = view.bones.values().iterator(); it.hasNext();) {
            if (it.next().frame < frame - 1) {
                it.remove();
            }
        }
    }

    /**
     * Frees the resources.
     */
    public void cleanup() {
        previousMatrices.dispose();
        views.clear();
        cameraMotion = null;
        objectMotion = null;
        joinedMotion = null;
    }
}
