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
package com.jme3.audio;

import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Makes a sound quieter and muffled while there are obstacles between it and
 * the listener. Add it to an {@link AudioNode}:
 * <pre>
 * fire.addControl(new AudioOcclusionControl(app.getListener(), walls));
 * </pre>
 *
 * While the sound is playing, the line to the listener is tested against the
 * obstacles 10 times per second. A scene with few and simple meshes is best
 * for this, for example the walls without the furniture. Instances of the sound
 * keep the occlusion that they have when they are started.
 */
public class AudioOcclusionControl extends AbstractControl {

    private Listener listener;
    private Spatial obstacles;
    private float absorption = 0.6f;
    private float updateInterval = 0.1f;
    private float fadeTime = 0.2f;

    private float timeToUpdate;
    private float target;
    private boolean wasPlaying;
    private Ray ray = new Ray();
    private CollisionResults results = new CollisionResults();
    private List<Geometry> found = new ArrayList<>();

    /**
     * For serialization only.
     */
    protected AudioOcclusionControl() {
    }

    /**
     * @param listener who hears the sound (alias created)
     * @param obstacles what can be in the way (alias created)
     */
    public AudioOcclusionControl(Listener listener, Spatial obstacles) {
        this.listener = listener;
        this.obstacles = obstacles;
    }

    @Override
    public void setSpatial(Spatial spatial) {
        if (spatial != null && !(spatial instanceof AudioNode)) {
            throw new IllegalArgumentException("This control can only be added to an AudioNode");
        }
        letPass();
        super.setSpatial(spatial);
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (!enabled) {
            letPass();
        }
        super.setEnabled(enabled);
    }

    private void letPass() {
        if (spatial != null) {
            ((AudioNode) spatial).setOcclusion(0f);
        }
        wasPlaying = false;
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        ray = new Ray();
        results = new CollisionResults();
        found = new ArrayList<>();
        wasPlaying = false;
    }

    /**
     * @param listener who hears the sound, or null if nobody does. It isn't
     * saved with the control. (alias created)
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * @return who hears the sound
     */
    public Listener getListener() {
        return listener;
    }

    /**
     * @param obstacles what can be in the way, or null (alias created)
     */
    public void setObstacles(Spatial obstacles) {
        this.obstacles = obstacles;
    }

    /**
     * @return what can be in the way
     */
    public Spatial getObstacles() {
        return obstacles;
    }

    /**
     * Alters how much a single obstacle blocks the sound.
     *
     * @param absorption from 0 (not at all) to 1 (completely) (default=0.6)
     */
    public void setAbsorption(float absorption) {
        if (!(absorption >= 0f && absorption <= 1f)) {
            throw new IllegalArgumentException("Absorption must be between 0 and 1");
        }
        this.absorption = absorption;
    }

    /**
     * @return how much a single obstacle blocks the sound
     */
    public float getAbsorption() {
        return absorption;
    }

    /**
     * @param seconds the time between two tests (&ge;0, default=0.1)
     */
    public void setUpdateInterval(float seconds) {
        this.updateInterval = seconds;
    }

    /**
     * @return the time between two tests in seconds
     */
    public float getUpdateInterval() {
        return updateInterval;
    }

    /**
     * Decides if a geometry blocks the sound. All obstacles do, unless they are
     * attached to the audio node. Override this for windows, or for the object
     * that makes the sound.
     *
     * @param geometry a geometry between the sound and the listener
     * @return the absorption, from 0 (not at all) to 1 (completely)
     */
    protected float getAbsorption(Geometry geometry) {
        return geometry.hasAncestor((AudioNode) spatial) ? 0f : absorption;
    }

    @Override
    protected void controlUpdate(float tpf) {
        AudioNode sound = (AudioNode) spatial;
        if (sound.getStatus() != AudioSource.Status.Playing || !sound.isPositional()) {
            wasPlaying = false;
            return;
        }

        timeToUpdate -= tpf;
        if (timeToUpdate <= 0f || !wasPlaying) {
            timeToUpdate = updateInterval;
            target = findOcclusion(sound.getWorldTranslation());
        }

        if (wasPlaying) {
            // Someone who walks past a door shouldn't hear a sudden change.
            float change = tpf / fadeTime;
            float current = sound.getOcclusion();
            sound.setOcclusion(target > current
                    ? Math.min(target, current + change) : Math.max(target, current - change));
        } else {
            sound.setOcclusion(target);
        }
        wasPlaying = true;
    }

    /**
     * Called by the audio node before it plays a sound or an instance of it,
     * which keeps the occlusion that it has then.
     */
    void prepareToPlay() {
        AudioNode sound = (AudioNode) spatial;
        if (enabled && sound.isPositional() && sound.getStatus() == AudioSource.Status.Stopped) {
            sound.setOcclusion(findOcclusion(sound.getWorldTranslation()));
        }
    }

    private float findOcclusion(Vector3f from) {
        if (listener == null || obstacles == null) {
            return 0f;
        }

        Vector3f to = listener.getLocation();
        float distance = from.distance(to);
        if (!(distance > 0f)) {
            return 0f;
        }

        ray.setOrigin(from);
        ray.getDirection().set(to).subtractLocal(from).divideLocal(distance);
        ray.setLimit(distance);
        results.clear();
        obstacles.collideWith(ray, results);

        float passing = 1f;
        for (CollisionResult result : results) {
            // An obstacle is hit where the sound enters it and where it leaves it.
            Geometry geometry = result.getGeometry();
            if (result.getDistance() <= distance && !found.contains(geometry)) {
                found.add(geometry);
                passing *= 1f - getAbsorption(geometry);
            }
        }
        found.clear();
        results.clear();
        return Math.max(0f, Math.min(1f, 1f - passing));
    }

    @Override
    protected void controlRender(RenderManager rm, ViewPort vp) {
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(obstacles, "obstacles", null);
        oc.write(absorption, "absorption", 0.6f);
        oc.write(updateInterval, "update_interval", 0.1f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        obstacles = (Spatial) ic.readSavable("obstacles", null);
        absorption = ic.readFloat("absorption", 0.6f);
        updateInterval = ic.readFloat("update_interval", 0.1f);
    }
}
