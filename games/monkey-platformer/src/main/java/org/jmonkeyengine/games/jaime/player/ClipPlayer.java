package org.jmonkeyengine.games.jaime.player;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.TransformTrack;
import com.jme3.anim.util.HasLocalTransform;
import com.jme3.math.FastMath;
import com.jme3.math.Transform;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import java.util.HashMap;
import java.util.Map;

/**
 * Plays the clips of a model with crossfades that do not depend on the frame rate: every change fades from
 * the pose at that moment to the new clip. Two clips can be mixed in step, for walking and running.
 */
public final class ClipPlayer extends AbstractControl {

    private record Clip(String name, HasLocalTransform[] targets, TransformTrack[] tracks, float length) {
    }

    private final Map<String, Clip> clips = new HashMap<>();
    private final HasLocalTransform[] joints;
    private final Transform[] from;
    private final Transform a = new Transform();
    private final Transform b = new Transform();
    private final Transform c = new Transform();

    private Clip current;
    private Clip second;
    private float mix;
    private float time;                 // seconds, or cycles when two clips are mixed
    private float speed = 1;
    private boolean loop;
    private float fade;
    private float fadeTime;

    /** @param model a loaded model with an AnimComposer, which this class takes over */
    public ClipPlayer(Spatial model) {
        AnimComposer composer = find(model);
        composer.setEnabled(false);
        Map<HasLocalTransform, Integer> all = new HashMap<>();
        for (AnimClip clip : composer.getAnimClips()) {
            int n = 0;
            for (AnimTrack<?> t : clip.getTracks()) {
                n += t instanceof TransformTrack ? 1 : 0;
            }
            HasLocalTransform[] targets = new HasLocalTransform[n];
            TransformTrack[] tracks = new TransformTrack[n];
            n = 0;
            for (AnimTrack<?> t : clip.getTracks()) {
                if (t instanceof TransformTrack track) {
                    targets[n] = track.getTarget();
                    tracks[n++] = track;
                    all.putIfAbsent(track.getTarget(), all.size());
                }
            }
            clips.put(clip.getName(), new Clip(clip.getName(), targets, tracks, (float) clip.getLength()));
        }
        joints = new HasLocalTransform[all.size()];
        from = new Transform[joints.length];
        all.forEach((joint, i) -> {
            joints[i] = joint;
            from[i] = new Transform();
        });
    }

    private static AnimComposer find(Spatial model) {
        AnimComposer[] found = new AnimComposer[1];
        model.depthFirstTraversal(s -> {
            if (s.getControl(AnimComposer.class) != null) {
                found[0] = s.getControl(AnimComposer.class);
            }
        });
        if (found[0] == null) {
            throw new IllegalArgumentException("No animations in " + model);
        }
        return found[0];
    }

    /** Starts a clip unless it is already running. */
    public void play(String name, boolean looping, float fadeSeconds) {
        if (current != null && second == null && current.name.equals(name)) {
            return;
        }
        restart(name, looping, fadeSeconds);
    }

    public void restart(String name, boolean looping, float fadeSeconds) {
        begin(fadeSeconds);
        current = clip(name);
        second = null;
        loop = looping;
        time = 0;
        speed = 1;
    }

    /** Mixes two cycles in step. The mix goes from the first (0) to the second (1), the rate is in cycles per second. */
    public void cycle(String first, String other, float amount, float rate, float fadeSeconds) {
        if (second == null || !current.name.equals(first)) {
            begin(fadeSeconds);
            current = clip(first);
            second = clip(other);
            time = 0;
        }
        mix = amount;
        speed = rate;
        loop = true;
    }

    private Clip clip(String name) {
        Clip clip = clips.get(name);
        if (clip == null) {
            throw new IllegalArgumentException("No clip " + name + " in " + clips.keySet());
        }
        return clip;
    }

    private void begin(float fadeSeconds) {
        for (int i = 0; i < joints.length; i++) {
            from[i].set(joints[i].getLocalTransform());
        }
        fade = current == null ? 0 : fadeSeconds;
        fadeTime = 0;
    }

    public void setSpeed(float speed) {
        this.speed = speed;
    }

    public boolean isFinished() {
        return current == null || !loop && time >= current.length;
    }

    /** Position in a mixed cycle, from 0 to 1. */
    public float getPhase() {
        return second == null ? time / current.length : time;
    }

    @Override
    protected void controlUpdate(float tpf) {
        if (current == null) {
            return;
        }
        time += tpf * speed;
        float period = second == null ? current.length : 1;
        time = loop ? time % period : Math.min(time, period);
        fadeTime += tpf;
        for (int i = 0; i < current.tracks.length; i++) {
            HasLocalTransform joint = current.targets[i];
            // tracks leave parts they do not animate alone, so start from the current values
            a.set(joint.getLocalTransform());
            current.tracks[i].getDataAtTime(second == null ? time : time * current.length, a);
            if (second != null && mix > 0) {
                b.set(a);
                second.tracks[i].getDataAtTime(time * second.length, b);
                c.interpolateTransforms(a, b, mix);
                joint.setLocalTransform(c);
                continue;
            }
            joint.setLocalTransform(a);
        }
        if (fadeTime < fade) {
            float t = fadeTime / fade;
            t = t * t * (3 - 2 * t);
            for (int i = 0; i < joints.length; i++) {
                a.set(joints[i].getLocalTransform());
                b.interpolateTransforms(from[i], a, FastMath.clamp(t, 0, 1));
                joints[i].setLocalTransform(b);
            }
        }
    }

    @Override
    protected void controlRender(RenderManager rm, ViewPort vp) {
        // nothing to do
    }
}
