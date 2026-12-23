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
package com.jme3.anim.property;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.LightControl;
import com.jme3.util.clone.Cloner;
import java.io.IOException;

/**
 * Shows or hides a spatial, including everything below it. The value is 0 for
 * hidden, and anything else for visible. Values are never mixed: when 2 values
 * are blended, the one with the larger weight wins.
 */
public class VisibilityProperty implements AnimatedProperty {

    private Spatial spatial;

    /**
     * Serialization-only. Do not use.
     */
    protected VisibilityProperty() {
    }

    /**
     * Creates a property.
     *
     * @param spatial the spatial to show or hide (not null)
     */
    public VisibilityProperty(Spatial spatial) {
        this.spatial = spatial;
    }

    /**
     * Shows or hides a spatial. Lights with a {@link LightControl} at the
     * spatial or below it are switched on or off, because they don't depend on
     * the {@link com.jme3.scene.Spatial.CullHint}.
     *
     * @param spatial the spatial to change (not null)
     * @param visible true to show the spatial if its parents are also visible,
     * false to hide it
     */
    public static void setVisible(Spatial spatial, boolean visible) {
        if (isVisible(spatial) == visible) {
            return;
        }
        spatial.setCullHint(visible ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        spatial.depthFirstTraversal(part -> {
            for (int i = 0; i < part.getNumControls(); ++i) {
                if (part.getControl(i) instanceof LightControl) {
                    updateLight((LightControl) part.getControl(i));
                }
            }
        });
    }

    /**
     * Switches the light of a control on if its spatial is visible, and off
     * otherwise.
     *
     * @param control a control that has been added to a spatial (not null)
     */
    public static void updateLight(LightControl control) {
        if (control.getLight() != null) {
            control.getLight().setEnabled(control.getSpatial().getCullHint() != Spatial.CullHint.Always);
        }
    }

    private static boolean isVisible(Spatial spatial) {
        return spatial.getLocalCullHint() != Spatial.CullHint.Always;
    }

    /**
     * Returns the spatial that is shown or hidden.
     *
     * @return the pre-existing spatial
     */
    public Spatial getSpatial() {
        return spatial;
    }

    @Override
    public int getComponentCount() {
        return 1;
    }

    @Override
    public void getValue(float[] store) {
        store[0] = isVisible(spatial) ? 1f : 0f;
    }

    @Override
    public void setValue(float[] value) {
        setVisible(spatial, value[0] != 0f);
    }

    @Override
    public void blendValues(float[] store, float[] other, float weight) {
        if (weight >= 0.5f) {
            store[0] = other[0];
        }
    }

    @Override
    public VisibilityProperty jmeClone() {
        try {
            return (VisibilityProperty) super.clone();
        } catch (CloneNotSupportedException exception) {
            throw new AssertionError(exception);
        }
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        spatial = cloner.clone(spatial);
    }

    @Override
    public void write(JmeExporter exporter) throws IOException {
        OutputCapsule capsule = exporter.getCapsule(this);
        capsule.write(spatial, "spatial", null);
    }

    @Override
    public void read(JmeImporter importer) throws IOException {
        InputCapsule capsule = importer.getCapsule(this);
        spatial = (Spatial) capsule.readSavable("spatial", null);
    }
}
