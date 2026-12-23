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
package com.jme3.renderer.framegraph;

import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.material.MaterialDef;
import com.jme3.material.RenderState;
import com.jme3.material.TechniqueDef;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * Decides which opaque objects go into the G-buffer, and which lights light them.
 * <p>
 * An object goes into the G-buffer if its material definition has a technique named
 * {@value #TECHNIQUE}, it is drawn without blending, and none of its material
 * parameters needs something that the G-buffer cannot hold. The technique lists such
 * parameters among its defines, with names that start with {@value #FORWARD_ONLY}.
 * <p>
 * In a scene graph, a light only lights the objects below the node it is attached
 * to, while a G-buffer has no nodes. Objects are therefore grouped by the lights they
 * get. The largest group goes into the G-buffer, and all others are drawn with their
 * own materials and lights.
 */
public class GBufferObjects implements Predicate<Geometry> {

    /**
     * The name of the technique that fills the G-buffer.
     */
    public static final String TECHNIQUE = "GBuffer";
    /**
     * The beginning of the names of defines for parameters that keep an object out
     * of the G-buffer.
     */
    public static final String FORWARD_ONLY = "FORWARD_ONLY";

    private static final String[] NO_PARAMS = new String[0];

    private static final class Group {
        Geometry first;
        int size;
    }

    private final Map<MaterialDef, String[]> forwardParams = new WeakHashMap<>();
    private final Map<Spatial, Group> groups = new IdentityHashMap<>();
    private final Set<Geometry> others = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<Light> lights = new ArrayList<>();
    private int size;

    /**
     * Sorts the visible objects of a view port. Call it once per frame before the
     * G-buffer is filled.
     *
     * @param viewPort the view port (not null)
     */
    public void update(ViewPort viewPort) {
        groups.clear();
        others.clear();
        lights.clear();
        size = 0;
        GeometryList opaque = viewPort.getQueue().getList(Bucket.Opaque);
        Spatial largest = null;
        Group largestGroup = null;
        for (int i = 0; i < opaque.size(); i++) {
            Geometry geometry = opaque.get(i);
            if (!accepts(geometry)) {
                others.add(geometry);
                continue;
            }
            Spatial owner = findLightOwner(geometry);
            Group group = groups.get(owner);
            if (group == null) {
                group = new Group();
                group.first = geometry;
                groups.put(owner, group);
            }
            group.size++;
            if (largestGroup == null || group.size > largestGroup.size) {
                largest = owner;
                largestGroup = group;
            }
        }
        if (largestGroup == null) {
            return;
        }
        size = largestGroup.size;
        LightList list = largestGroup.first.getWorldLightList();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).isEnabled()) {
                lights.add(list.get(i));
            }
        }
        if (groups.size() > 1) {
            for (int i = 0; i < opaque.size(); i++) {
                Geometry geometry = opaque.get(i);
                if (findLightOwner(geometry) != largest) {
                    others.add(geometry);
                }
            }
        }
        // Do not keep parts of the scene alive.
        groups.clear();
    }

    /**
     * Tests whether the material of an object can go into the G-buffer. Subclasses
     * can add conditions.
     *
     * @param geometry an opaque object (not null)
     * @return false to draw the object with its own technique
     */
    protected boolean accepts(Geometry geometry) {
        Material material = geometry.getMaterial();
        String[] params = forwardParams.computeIfAbsent(material.getMaterialDef(),
                GBufferObjects::findForwardParams);
        if (params == null) {
            return false;
        }
        RenderState state = material.getAdditionalRenderState();
        if (state.getBlendMode() != RenderState.BlendMode.Off || !state.isDepthTest()
                || !state.isDepthWrite() || !state.isColorWrite()) {
            return false;
        }
        for (String name : params) {
            MatParam param = material.getParam(name);
            if (param != null && param.getValue() != null && !Boolean.FALSE.equals(param.getValue())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns null if the material definition cannot fill a G-buffer.
     */
    private static String[] findForwardParams(MaterialDef def) {
        List<TechniqueDef> techniques = def.getTechniqueDefs(TECHNIQUE);
        if (techniques == null || techniques.isEmpty()) {
            return null;
        }
        List<String> names = new ArrayList<>();
        for (MatParam param : def.getMaterialParams()) {
            String define = techniques.get(0).getShaderParamDefine(param.getName());
            if (define != null && define.startsWith(FORWARD_ONLY)) {
                names.add(param.getName());
            }
        }
        return names.toArray(NO_PARAMS);
    }

    /**
     * Finds the closest object with lights of its own. Everything with the same one
     * has the same lights.
     */
    private static Spatial findLightOwner(Spatial spatial) {
        while (spatial != null && spatial.getLocalLightList().size() == 0) {
            spatial = spatial.getParent();
        }
        return spatial;
    }

    /**
     * Tests whether an object is in the G-buffer of this frame.
     *
     * @param geometry a visible opaque object (not null)
     * @return true if it is
     */
    @Override
    public boolean test(Geometry geometry) {
        return !others.contains(geometry);
    }

    /**
     * Returns the enabled lights that light the G-buffer in this frame.
     *
     * @return the pre-existing list, unmodifiable
     */
    public List<Light> getLights() {
        return Collections.unmodifiableList(lights);
    }

    /**
     * Returns the number of objects in the G-buffer.
     *
     * @return the number of objects in this frame
     */
    public int size() {
        return size;
    }
}
