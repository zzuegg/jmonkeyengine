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

import com.jme3.light.DefaultLightFilter;
import com.jme3.light.Light;
import com.jme3.light.LightFilter;
import com.jme3.light.LightList;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.TechniqueDef;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.PassExecutor;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.shader.VarType;
import com.jme3.util.SafeArrayList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lets objects that are drawn with their own materials find their point and spot lights
 * for each pixel, instead of getting a list of lights for each object. That is faster
 * with many lights, and large objects can be lit by any number of them.
 * <p>
 * A lighting technique calls {@link #update} in {@code postQueue()} and publishes this
 * object as {@link com.jme3.renderer.framegraph.FrameKeys#CLUSTERED_LIGHTS}. Passes draw
 * through {@link #render}. The picture is the same as without it.
 * <p>
 * A material takes part if its technique has a define for the parameter
 * {@value #LIGHTS_PARAM}. {@code Common/ShaderLib/ClusteredLights.glsllib} and
 * {@code Common/ShaderLib/Lights.slang} tell how to write one. These objects get their
 * lights as usual:
 * <ul>
 * <li>Objects with other materials, and objects of Lighting.j3md with vertex lighting, a
 * color ramp or an environment map.</li>
 * <li>Objects in other parts of the scene than most objects, if the two parts share no
 * lights. Lights that belong to only some objects are also passed on as usual.</li>
 * <li>All objects, if the render manager has a {@link LightFilter} other than
 * {@link DefaultLightFilter}, a forced material or a forced technique.</li>
 * </ul>
 */
public final class ClusteredLights {

    /**
     * The material parameter that turns the clustered lights on.
     */
    public static final String LIGHTS_PARAM = "ClusterLights";

    /**
     * With these parameters of Lighting.j3md, vertices are lit, or a light also changes
     * points that it does not reach.
     */
    private static final String[] EXCLUDED_PARAMS = {"VertexLighting", "ColorRamp", "EnvMap"};
    private static final Bucket[] BUCKETS = {Bucket.Opaque, Bucket.Transparent, Bucket.Translucent};
    /** The light filter passes on this many light probes, the closest ones first. */
    private static final int MAX_PROBES = 3;

    /** All objects with the same lights. */
    private static final class Owner {
        /** The highest node with lights above these objects. */
        final Spatial top;
        final LightList lights;
        int size;
        /** The lights that are not in clusters, or null if none are for these objects. */
        LightList others;
        boolean sort;

        Owner(Spatial top, LightList lights) {
            this.top = top;
            this.lights = lights;
        }
    }

    /** Leaves out the lights of the clusters, and turns the clusters on or off. */
    private final class Filter implements LightFilter {
        private LightFilter original;

        @Override
        public void setCamera(Camera camera) {
            if (original != null) {
                original.setCamera(camera);
            }
        }

        @Override
        public void filterLights(Geometry geometry, LightList filteredLightList) {
            Owner owner = owners.get(findLightOwner(geometry));
            LightList lights = owner == null || !isSupported(geometry) ? null : owner.others;
            boolean clustered = lights != null;
            for (int i = 0; i < overrides.length; i++) {
                overrides[i].setEnabled(clustered);
            }
            if (!clustered) {
                lights = geometry.getWorldLightList();
            } else {
                uploadClusters();
                if (owner.sort) {
                    // The filter relies on it to find the closest probes.
                    lights.setOwner(geometry);
                    lights.sort(true);
                }
            }
            if (original != null) {
                ((DefaultLightFilter) original).filterLights(geometry, lights, filteredLightList);
            } else {
                for (int i = 0; i < lights.size(); i++) {
                    filteredLightList.add(lights.get(i));
                }
            }
        }
    }

    private final LightClusters clusters = new LightClusters();
    private final Filter filter = new Filter();
    private final MatParamOverride[] overrides = {
            new MatParamOverride(VarType.Texture2D, LIGHTS_PARAM, clusters.lightTexture.texture),
            new MatParamOverride(VarType.Texture2D, "ClusterIndices", clusters.indexTexture.texture),
            new MatParamOverride(VarType.Matrix4, "ClusterMatrix", clusters.viewToCluster),
            new MatParamOverride(VarType.Vector4, "ClusterInfo", clusters.info)};
    private final Map<Spatial, Owner> owners = new IdentityHashMap<>();
    private final List<Light> lights = new ArrayList<>();
    private RenderManager renderManager;
    /** The camera of the running pass. */
    private Camera camera;
    private boolean uploaded;

    /**
     * Tests whether the hardware can use clustered lights.
     *
     * @param renderer the renderer (not null)
     * @return true if it is supported
     */
    public static boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return (caps.contains(Caps.GLSL150) || caps.contains(Caps.OpenGLES30)) && caps.contains(Caps.FloatTexture);
    }

    /**
     * Chooses the lights for the clusters, which are those that all visible objects of
     * the scene have in common. Call it once per frame, before {@link #render}.
     *
     * @param viewPort the view port, after its objects were added to the queue (not null)
     * @param renderManager the render manager (not null)
     */
    public void update(ViewPort viewPort, RenderManager renderManager) {
        this.renderManager = renderManager;
        owners.clear();
        lights.clear();
        uploaded = false;
        for (Bucket bucket : BUCKETS) {
            GeometryList objects = viewPort.getQueue().getList(bucket);
            for (int i = 0; i < objects.size(); i++) {
                Geometry geometry = objects.get(i);
                Spatial spatial = findLightOwner(geometry);
                if (spatial != null && isSupported(geometry)) {
                    owners.computeIfAbsent(spatial, s -> new Owner(findTop(s), geometry.getWorldLightList())).size++;
                }
            }
        }

        Spatial top = findLargestPart();
        Set<Light> common = null;
        for (Owner owner : owners.values()) {
            if (owner.top == top) {
                Set<Light> found = Collections.newSetFromMap(new IdentityHashMap<>());
                for (int i = 0; i < owner.lights.size(); i++) {
                    Light light = owner.lights.get(i);
                    if (light.isEnabled() && (light instanceof PointLight || light instanceof SpotLight)
                            && (common == null || common.contains(light))) {
                        found.add(light);
                    }
                }
                common = found;
            }
        }
        if (common == null || common.isEmpty()) {
            return;
        }
        for (Owner owner : owners.values()) {
            if (owner.top != top) {
                continue;
            }
            owner.others = new LightList(null);
            int probes = 0;
            for (int i = 0; i < owner.lights.size(); i++) {
                Light light = owner.lights.get(i);
                if (!common.contains(light)) {
                    owner.others.add(light);
                    probes += light.getType() == Light.Type.Probe ? 1 : 0;
                } else if (lights.size() < common.size()) {
                    // In the order of the first list.
                    lights.add(light);
                }
            }
            owner.sort = probes > MAX_PROBES;
        }
    }

    /** Returns the highest node with lights of the part of the scene with most objects. */
    private Spatial findLargestPart() {
        Map<Spatial, Integer> sizes = new IdentityHashMap<>();
        Spatial largest = null;
        int largestSize = 0;
        for (Owner owner : owners.values()) {
            int size = sizes.merge(owner.top, owner.size, Integer::sum);
            if (size > largestSize) {
                largestSize = size;
                largest = owner.top;
            }
        }
        return largest;
    }

    /**
     * Returns the lights in the clusters of this frame.
     *
     * @return the pre-existing list, unmodifiable
     */
    public List<Light> getLights() {
        return Collections.unmodifiableList(lights);
    }

    /**
     * Runs a pass that draws objects of the scene with their own materials. They find the
     * lights of {@link #update} themselves.
     *
     * @param context the context of the pass (not null)
     * @param executor draws the objects (not null)
     */
    public void render(PassContext context, PassExecutor executor) {
        RenderManager manager = context.getRenderManager();
        LightFilter original = manager.getLightFilter();
        if (lights.isEmpty() || original != null && !(original instanceof DefaultLightFilter)
                || manager.getForcedMaterial() != null || manager.getForcedTechnique() != null) {
            executor.execute(context);
            return;
        }
        camera = context.getCamera();
        filter.original = original;
        for (MatParamOverride override : overrides) {
            override.setEnabled(false);
            manager.addForcedMatParam(override);
        }
        manager.setLightFilter(filter);
        try {
            executor.execute(context);
        } finally {
            manager.setLightFilter(original);
            for (MatParamOverride override : overrides) {
                manager.removeForcedMatParam(override);
            }
            filter.original = null;
            camera = null;
        }
    }

    /** Only when an object needs them. */
    private void uploadClusters() {
        if (!uploaded) {
            clusters.update(camera, lights, null);
            uploaded = true;
        }
    }

    /**
     * Puts lights into clusters and sets them on the material of a fullscreen pass, which
     * reads them with {@code Common/ShaderLib/ClusteredLights.glsllib}. An alternative to
     * {@link #update} and {@link #render}. Use separate instances for both.
     *
     * @param material the material, with the four parameters that the shader library
     *     lists (not null)
     * @param camera the camera (not null)
     * @param lights the lights. Directional lights are part of all clusters. Ambient lights
     *     and light probes are ignored. (not null)
     */
    public void apply(Material material, Camera camera, List<Light> lights) {
        clusters.update(camera, lights, null);
        material.setTexture(LIGHTS_PARAM, clusters.lightTexture.texture);
        material.setTexture("ClusterIndices", clusters.indexTexture.texture);
        material.setMatrix4("ClusterMatrix", clusters.viewToCluster);
        material.setVector4("ClusterInfo", clusters.info);
    }

    /**
     * Frees the textures and forgets the scene.
     */
    public void cleanup() {
        clusters.dispose();
        owners.clear();
        lights.clear();
        renderManager = null;
        uploaded = false;
    }

    private boolean isSupported(Geometry geometry) {
        Material material = geometry.getMaterial();
        if (material.getMaterialDef().getMaterialParam(LIGHTS_PARAM) == null) {
            return false;
        }
        if (material.getActiveTechnique() == null) {
            // Rendering would do it later. Which one it is depends on the light mode.
            material.selectTechnique(TechniqueDef.DEFAULT_TECHNIQUE_NAME, renderManager);
        }
        if (material.getActiveTechnique().getDef().getShaderParamDefine(LIGHTS_PARAM) == null) {
            return false;
        }
        for (String name : EXCLUDED_PARAMS) {
            Object value = getValue(geometry, name);
            if (value != null && !Boolean.FALSE.equals(value)) {
                return false;
            }
        }
        return true;
    }

    private static Object getValue(Geometry geometry, String name) {
        MatParam param = geometry.getMaterial().getParam(name);
        SafeArrayList<MatParamOverride> overrides = geometry.getWorldMatParamOverrides();
        for (int i = 0; i < overrides.size(); i++) {
            MatParamOverride override = overrides.get(i);
            if (override.isEnabled() && override.getName().equals(name)) {
                param = override;
            }
        }
        return param == null ? null : param.getValue();
    }

    /**
     * Finds the closest object with lights of its own. Everything with the same one has
     * the same lights.
     */
    private static Spatial findLightOwner(Spatial spatial) {
        while (spatial != null && spatial.getLocalLightList().size() == 0) {
            spatial = spatial.getParent();
        }
        return spatial;
    }

    private static Spatial findTop(Spatial spatial) {
        Spatial top = spatial;
        for (Spatial s = spatial; s != null; s = s.getParent()) {
            if (s.getLocalLightList().size() > 0) {
                top = s;
            }
        }
        return top;
    }
}
