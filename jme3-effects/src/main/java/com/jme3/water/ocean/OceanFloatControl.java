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
package com.jme3.water.ocean;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.control.AbstractControl;
import com.jme3.util.clone.Cloner;
import java.io.IOException;

/**
 * Lets a spatial ride on the waves without physics, for example a buoy or a
 * moored boat. It sets the height and tilt of the spatial from the water under
 * its bow, stern and sides, so a long ship ignores short waves. The application
 * stays in control of the position in X and Z, and of the heading through
 * {@link #setHeading(float)}.
 * <p>
 * The parent of the spatial must not be rotated or scaled. For physics objects,
 * use the queries of {@link OceanWaves} directly instead.
 */
public class OceanFloatControl extends AbstractControl {

    private OceanWaves waves;
    private float length;
    private float width;
    private float heading = 0f;
    private float heightOffset = 0f;
    private float responseTime = 0.3f;
    private boolean settled = false;

    /**
     * For serialization only. Do not use.
     */
    protected OceanFloatControl() {
    }

    /**
     * Instantiates a control for a spatial that points along its Z axis.
     *
     * @param waves the waves to ride on (not null, alias created)
     * @param length the length of the hull along Z (in world units, &gt;0)
     * @param width the width of the hull along X (in world units, &gt;0)
     */
    public OceanFloatControl(OceanWaves waves, float length, float width) {
        if (waves == null) {
            throw new IllegalArgumentException("waves cannot be null.");
        }
        if (!(length > 0f && width > 0f)) {
            throw new IllegalArgumentException("The size must be positive: " + length + " x " + width);
        }
        this.waves = waves;
        this.length = length;
        this.width = width;
    }

    /**
     * @return the angle around the Y axis (in radians)
     */
    public float getHeading() {
        return heading;
    }

    /**
     * Sets the direction that the spatial points to.
     *
     * @param heading the angle around the Y axis (in radians, default=0)
     */
    public void setHeading(float heading) {
        this.heading = heading;
    }

    /**
     * @return the height of the spatial's origin above the water
     */
    public float getHeightOffset() {
        return heightOffset;
    }

    /**
     * Sets the height of the spatial's origin above the water.
     *
     * @param offset the height (in world units, may be negative, default=0)
     */
    public void setHeightOffset(float offset) {
        heightOffset = offset;
    }

    /**
     * @return the time it takes to follow the water (in seconds)
     */
    public float getResponseTime() {
        return responseTime;
    }

    /**
     * Sets how sluggish the spatial is. Heavy objects take longer.
     *
     * @param seconds the time to close about two thirds of the gap to the
     * water (in seconds, &ge;0, default=0.3)
     */
    public void setResponseTime(float seconds) {
        if (!(seconds >= 0f)) {
            throw new IllegalArgumentException("The time cannot be negative: " + seconds);
        }
        responseTime = seconds;
    }

    @Override
    protected void controlUpdate(float tpf) {
        Vector3f position = spatial.getWorldTranslation().clone();
        float sin = FastMath.sin(heading);
        float cos = FastMath.cos(heading);
        float forward = 0.5f * length;
        float side = 0.5f * width;
        float bow = waves.getHeight(position.x + sin * forward, position.z + cos * forward);
        float stern = waves.getHeight(position.x - sin * forward, position.z - cos * forward);
        float left = waves.getHeight(position.x + cos * side, position.z - sin * side);
        float right = waves.getHeight(position.x - cos * side, position.z + sin * side);

        Vector3f along = new Vector3f(sin * length, bow - stern, cos * length).normalizeLocal();
        Vector3f across = new Vector3f(cos * width, left - right, -sin * width);
        Vector3f up = along.cross(across).normalizeLocal();
        across = up.cross(along);
        Matrix3f axes = new Matrix3f();
        axes.fromAxes(across, up, along);
        Quaternion rotation = new Quaternion().fromRotationMatrix(axes);
        float height = 0.25f * (bow + stern + left + right) + heightOffset;

        if (settled && responseTime > 0f) {
            float share = 1f - FastMath.exp(-tpf / responseTime);
            height = FastMath.interpolateLinear(share, position.y, height);
            Quaternion smooth = spatial.getLocalRotation().clone();
            smooth.nlerp(rotation, share);
            rotation = smooth;
        }
        settled = true;
        Vector3f local = spatial.getLocalTranslation();
        spatial.setLocalTranslation(local.x, local.y + height - position.y, local.z);
        spatial.setLocalRotation(rotation);
    }

    @Override
    protected void controlRender(RenderManager rm, ViewPort vp) {
        // do nothing
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        // All clones ride on the same ocean, so waves is not cloned.
        settled = false;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(waves, "waves", null);
        oc.write(length, "length", 1f);
        oc.write(width, "width", 1f);
        oc.write(heading, "heading", 0f);
        oc.write(heightOffset, "heightOffset", 0f);
        oc.write(responseTime, "responseTime", 0.3f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        waves = (OceanWaves) ic.readSavable("waves", null);
        length = ic.readFloat("length", 1f);
        width = ic.readFloat("width", 1f);
        heading = ic.readFloat("heading", 0f);
        heightOffset = ic.readFloat("heightOffset", 0f);
        responseTime = ic.readFloat("responseTime", 0.3f);
    }
}
