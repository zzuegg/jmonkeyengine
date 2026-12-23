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
import com.jme3.anim.tween.action.Action;
import com.jme3.anim.tween.action.BlendableAction;
import com.jme3.anim.util.AnimMigrationUtils;
import com.jme3.animation.AnimControl;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.Control;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

/**
 * Lets the scene move: either all of it, as in a game, or one model with one of
 * its clips. It always moves a copy, which was written and read like a file, so
 * that nothing it does can get into the scene.
 */
final class ScenePlayer {

    /** The longest step, for example after the computer was busy. */
    private static final float LONGEST_STEP = 0.1f;

    private final SceneDocument document;
    private final SceneFiles files;

    private Spatial copy;
    private boolean paused;
    /** The model whose clip is played, or null if the whole scene moves. */
    private Spatial model;
    private AnimComposer composer;
    private String clip;
    private float speed = 1;
    private boolean repeating = true;

    ScenePlayer(SceneDocument document, SceneFiles files) {
        this.document = document;
        this.files = files;
    }

    /** Runs all controls of the scene. */
    void playScene() throws IOException {
        stop();
        show(files.duplicate(document.getRoot()));
    }

    /**
     * Plays a clip.
     *
     * @param animated what has the clip, a part of the scene
     * @param name the name of the clip
     */
    void playClip(Spatial animated, String name) throws IOException {
        List<Integer> path = pathOf(animated);
        stop();
        Spatial scene = files.duplicate(document.getRoot());
        Spatial found = scene;
        for (int index : path) {
            found = ((Node) found).getChild(index);
        }
        if (found.getControl(AnimComposer.class) == null) {
            // Old models have another kind of animation, which plays the same after this.
            AnimMigrationUtils.migrate(found);
        }
        show(scene);
        model = found;
        composer = found.getControl(AnimComposer.class);
        clip = name;
        start();
    }

    private void start() {
        Action action = composer.action(clip);
        if (action instanceof BlendableAction) {
            // It must look the same at every time, and not mix with the pose before.
            ((BlendableAction) action).setTransitionLength(0);
        }
        composer.setCurrentAction(clip, AnimComposer.DEFAULT_LAYER, repeating);
        move(0);
    }

    private void show(Spatial scene) {
        copy = scene;
        paused = false;
        document.setShown(scene);
    }

    /** Shows the scene itself again. */
    void stop() {
        if (copy != null) {
            copy = null;
            model = null;
            composer = null;
            clip = null;
            document.setShown(null);
        }
    }

    boolean isRunning() {
        return copy != null;
    }

    boolean isPlayingClip() {
        return composer != null;
    }

    /** Returns the name of the clip, or null. */
    String getClip() {
        return clip;
    }

    boolean isPaused() {
        return paused;
    }

    void setPaused(boolean paused) {
        if (!paused && isPlayingClip() && !repeating && getTime() > getLength() - 1e-3) {
            // It was at its end.
            start();
        }
        this.paused = paused;
    }

    void setSpeed(float speed) {
        this.speed = speed;
    }

    float getSpeed() {
        return speed;
    }

    boolean isRepeating() {
        return repeating;
    }

    void setRepeating(boolean repeating) {
        this.repeating = repeating;
        if (isPlayingClip()) {
            composer.getLayer(AnimComposer.DEFAULT_LAYER).setLooping(repeating);
        }
    }

    /** Returns how long the clip is, in seconds, or 0 if there is none. */
    double getLength() {
        return isPlayingClip() ? composer.action(clip).getLength() : 0;
    }

    double getTime() {
        double length = getLength();
        if (length <= 0) {
            return 0;
        }
        return composer.getCurrentAction() == null ? length : Math.min(length, composer.getTime());
    }

    /** Shows the clip at a time, and stays there. */
    void setTime(double time) {
        if (isPlayingClip()) {
            if (composer.getCurrentAction() == null) {
                start();
            }
            paused = true;
            // The end of a clip that repeats is its start.
            composer.setTime(Math.min(time, getLength() - 1e-4));
            move(0);
        }
    }

    /**
     * Moves on. Controls of a game can throw anything.
     *
     * @param renderManager will draw the copy
     * @param viewPort will show it
     */
    void update(float tpf, RenderManager renderManager, ViewPort viewPort) {
        if (copy == null || paused) {
            return;
        }
        float step = Math.min(tpf, LONGEST_STEP) * speed;
        if (isPlayingClip()) {
            move(step);
            if (composer.getCurrentAction() == null) {
                paused = true;
            }
        } else {
            // Only the outermost node updates everything below it.
            document.getStage().updateLogicalState(Math.min(tpf, LONGEST_STEP));
            document.getStage().updateGeometricState();
            // Some only fail when they are drawn, and then it is too late to go on.
            document.getStage().depthFirstTraversal(part -> part.runControlRender(renderManager, viewPort));
        }
    }

    /** Only what belongs to animations, so that the rest of the scene stands still. */
    private void move(float step) {
        composer.update(step);
        model.depthFirstTraversal(part -> {
            for (int i = 0; i < part.getNumControls(); i++) {
                Control control = part.getControl(i);
                if (control instanceof SkinningControl || control instanceof MorphControl) {
                    control.update(step);
                }
            }
        });
    }

    private List<Integer> pathOf(Spatial part) {
        List<Integer> path = new ArrayList<>();
        for (Spatial at = part; at != document.getRoot(); at = at.getParent()) {
            path.add(0, at.getParent().getChildIndex(at));
        }
        return path;
    }

    // --------------------------------------------------------------- finding

    /** Returns what can be animated in an item or around it, or null. */
    static Spatial findAnimated(Spatial item) {
        if (item == null) {
            return null;
        }
        List<Spatial> found = new ArrayList<>();
        item.breadthFirstTraversal(part -> {
            if (!clipsOf(part).isEmpty()) {
                found.add(part);
            }
        });
        for (Spatial at = item; at != null && found.isEmpty(); at = at.getParent()) {
            if (!clipsOf(at).isEmpty()) {
                found.add(at);
            }
        }
        return found.isEmpty() ? null : found.get(0);
    }

    /** Returns the names of the clips that belong to exactly this part. */
    static List<String> clipsOf(Spatial part) {
        AnimComposer composer = part.getControl(AnimComposer.class);
        if (composer != null) {
            return new ArrayList<>(new TreeSet<>(composer.getAnimClipsNames()));
        }
        AnimControl old = part.getControl(AnimControl.class);
        // Others move whole objects. The engine can't turn them into clips of today.
        return old == null || old.getSkeleton() == null ? Collections.emptyList() : new ArrayList<>(new TreeSet<>(old.getAnimationNames()));
    }
}
