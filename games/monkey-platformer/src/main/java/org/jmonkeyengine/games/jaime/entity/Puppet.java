package org.jmonkeyengine.games.jaime.entity;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.graph.AnimationEventListener;
import com.jme3.anim.graph.AnimationGraphControl;
import com.jme3.anim.graph.ClipNode;
import com.jme3.anim.graph.StateMachineNode;
import com.jme3.asset.AssetManager;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jmonkeyengine.games.shared.monkey.Cast;
import org.jmonkeyengine.games.shared.monkey.Fur;
import org.jmonkeyengine.games.shared.monkey.Prop;

/** One of the monkeys or creatures, with its fur and its clips. */
public final class Puppet {

    private static final Set<String> LOOPING = Set.of("Idle", "Walk", "Run", "Climb", "ClimbIdle", "Swim", "Fall", "Crouch", "Wave", "Swing",
            "Dizzy", "Sleep", "Cheer", "Push", "Tumble", "Flee", "Drift", "Spread",
            "Guard", "Stuck", "Spin", "Tall");

    private final Spatial model;
    private final Cast.Member member;
    private final StateMachineNode states = new StateMachineNode();
    private final Set<String> clips = new HashSet<>();
    private String playing = "";
    private boolean finished;
    private final AssetManager assets;
    private final Map<String, Spatial> props = new HashMap<>();

    /** @param name the name of a character in the cast or of a creature, such as Bandit or EmberImp */
    public Puppet(AssetManager assets, Camera camera, String name) {
        this.assets = assets;
        Cast.Member monkey = Cast.load(assets).get(name);
        member = monkey != null ? monkey : Cast.loadCreatures(assets).get(name);
        if (member == null) {
            throw new IllegalArgumentException("Nobody is named " + name);
        }
        model = member.loadModel(assets);
        model.setShadowMode(ShadowMode.CastAndReceive);
        AnimComposer[] composer = new AnimComposer[1];
        model.depthFirstTraversal(s -> {
            if (s.getControl(AnimComposer.class) != null) {
                composer[0] = s.getControl(AnimComposer.class);
            }
        });
        composer[0].setEnabled(false);
        for (AnimClip clip : composer[0].getAnimClips()) {
            if (!clip.getName().startsWith("Kart")) {
                clips.add(clip.getName());
                states.addState(clip.getName(), clip.getName(), LOOPING.contains(clip.getName()) || clip.getName().endsWith("Loop"));
            }
        }
        AnimationGraphControl animation = new AnimationGraphControl(states);
        animation.addListener(new AnimationEventListener() {
            @Override
            public void onAnimationEvent(AnimationGraphControl control, AnimClip clip, String event, float weight) {
                // only the end of a clip matters here
            }

            @Override
            public void onClipFinished(AnimationGraphControl control, AnimClip clip) {
                finished |= clip.getName().equals(playing);
            }
        });
        model.addControl(animation);
        model.addControl(new Fur(assets, camera, .6f));
        play("Idle", 0);
    }

    /** Starts a clip unless it is the one that is playing. */
    public void play(String clip, float fade) {
        if (!playing.equals(clip)) {
            states.enter(clip, playing.isEmpty() ? 0 : fade);
            playing = clip;
            finished = false;
        }
    }

    /** Starts a clip from its beginning, even if it is playing. */
    public void replay(String clip, float fade) {
        states.enter(clip, fade);
        playing = clip;
        finished = false;
    }

    /** Plays the first of these clips that the model has. */
    public void playFirst(float fade, String... wanted) {
        for (String clip : wanted) {
            if (clips.contains(clip)) {
                play(clip, fade);
                return;
            }
        }
    }

    /** Plays the current clip faster or slower. Running looks right at a speed in m/s divided by 6.3. */
    public void setSpeed(float speed) {
        ((ClipNode) states.getState(playing)).setSpeed(speed * member.getClipSpeed());
    }

    public boolean isPlaying(String clip) {
        return playing.equals(clip);
    }

    /** True when a clip that does not repeat has come to its end. */
    public boolean isFinished() {
        return finished;
    }

    /**
     * Gives him one of the things of the cast, such as a hat.
     *
     * @param place where it belongs, or null to take it away
     * @return the thing, or null
     */
    public Spatial wear(String prop, String place) {
        Prop thing = Prop.load(assets).get(prop);
        Spatial old = props.remove(prop);
        if (old != null) {
            thing.detach(old, model);
        }
        if (place != null) {
            Spatial now = thing.attach(assets, model, member.getName(), place);
            now.setShadowMode(ShadowMode.CastAndReceive);
            props.put(prop, now);
            return now;
        }
        return null;
    }

    public Spatial getModel() {
        return model;
    }

    public Cast.Member getMember() {
        return member;
    }
}
