package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A very young cloud that wants to play hide and seek. It hides among other clouds, but can't stop giggling; a touch or a
 * breeze finds it. In the last round it hides where nobody looks: right behind Jaime, on his own wind. Marker
 * "cloudchild": "group"; the markers "hideout" say with "round", from 1, where it can hide.
 */
final class CloudChild extends Entity {

    private enum Mood { MOVE, HIDE, FOLLOW, CAUGHT }

    /** A cloud that it may be hiding in. */
    private static final class Hideout {
        final Vector3f at;
        final int round;
        final Spatial model;
        float away;
        float shown;

        Hideout(Vector3f at, int round, Spatial model) {
            this.at = at;
            this.round = round;
            this.model = model;
        }
    }

    private static final float TOUCH = 2.1f;
    private static final float BEHIND = 14;                     // meters on the ribbon
    private static final float SPEED = 13;
    private static final float SEEN = 24;
    private static final float GIGGLE = 2.4f;
    private static final ColorRGBA CLOUD = new ColorRGBA(1, 1, 1, .8f);

    private final MonasteryRules rules;
    private final String group;
    private final List<Hideout> hideouts = new ArrayList<>();
    private final Vector3f position;
    private final Vector3f before = new Vector3f();
    private final Vector3f goal = new Vector3f();
    private final Vector3f middle = new Vector3f();
    private final Node model;
    private final Wind.Flow flow = new Wind.Flow();
    private final int rounds;
    private Mood mood = Mood.HIDE;
    private float moodTime;
    private int round = 1;
    private Hideout hideout;
    private float giggle = 1;
    private float laugh;
    private float time;
    private float yaw;

    CloudChild(Session session, MonasteryRules rules, Level.Marker marker) {
        this.rules = rules;
        group = marker.text("group", "cloud");
        session.getQuests().add(group, false);
        int most = 0;
        for (Level.Marker m : session.getLevel().getMarkers()) {
            if (m.kind().equals("hideout")) {
                int in = (int) m.number("round", 1);
                Spatial cloud = Looks.model(session, "Cloudlet");
                cloud.setLocalTranslation(m.position());
                session.getScene().attachChild(cloud);
                hideouts.add(new Hideout(m.position(), in, cloud));
                most = Math.max(most, in);
            }
        }
        rounds = most;
        position = marker.position().clone();
        before.set(position);
        model = Looks.model(session, "CloudChild");
        node.attachChild(model);
        node.setLocalTranslation(position);
        hide(session);
        position.set(hideout.at);
        before.set(position);
    }

    private void set(Mood next) {
        mood = next;
        moodTime = 0;
    }

    private void hide(Session session) {
        List<Hideout> free = hideouts.stream().filter(h -> h.round == round).toList();
        hideout = free.get(Math.min(free.size() - 1, (int) (session.random() * free.size())));
        set(Mood.MOVE);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        moodTime += dt;
        before.set(position);
        PlayerBody player = session.getPlayer();
        middle.set(player.getPosition()).addLocal(0, .5f, 0);
        switch (mood) {
            case MOVE -> {
                if (fly(hideout.at, dt)) {
                    set(Mood.HIDE);
                }
            }
            case HIDE -> {
                giggle(session, dt);
                if (isDisturbed(position, session)) {
                    found(session);
                }
            }
            case FOLLOW -> follow(session, player, dt);
            case CAUGHT -> {
                if (moodTime > 3) {
                    session.getEffects().dust(position, 16, 2, CLOUD);
                    remove();
                    return;
                }
                position.y += 1.5f * dt;
            }
        }
        for (Hideout h : hideouts) {
            h.away -= dt;
            if (h.away <= 0 && (h != hideout || mood == Mood.FOLLOW) && isDisturbed(h.at, session)) {
                h.away = 7;
                session.getEffects().dust(h.at, 14, 2.4f, CLOUD);
                session.getSounds().play(Sounds.Id.SPIN, h.at, .7f, .1f);
            }
        }
    }

    private boolean isDisturbed(Vector3f at, Session session) {
        return session.isPlaying() && middle.distance(at) < TOUCH || rules.getWind().find(at, TOUCH, 0, flow);
    }

    private void giggle(Session session, float dt) {
        giggle -= dt;
        if (giggle < 0) {
            giggle = GIGGLE;
            laugh = 1;
            if (middle.distance(position) < 50) {
                session.getSounds().pitch(Sounds.Id.JUMP, position, 1.85f);
            }
        }
    }

    private void found(Session session) {
        laugh = 1.5f;
        session.getEffects().dust(position, 20, 2.6f, CLOUD);
        session.getEffects().sparks(position, 16, 4, new ColorRGBA(1, .7f, .8f, 1));
        session.getSounds().pitch(Sounds.Id.CHECKPOINT, position, 1.5f);
        round++;
        if (round <= rounds) {
            hide(session);
        } else {
            hideout = null;
            session.hint("Where is it now? It must be close.");
            set(Mood.FOLLOW);
        }
    }

    /**
     * Stays on the ribbon behind him while he flies, and above him when he does not. When he turns towards it, it holds
     * its breath and does not move.
     */
    private void follow(Session session, PlayerBody player, float dt) {
        giggle(session, dt);
        Stroke painting = rules.getWind().getPainting();
        float speed = SPEED * dt;
        if (painting != null && painting.getLast() > 2) {
            float back = 0;
            int i = painting.getLast();
            while (i > painting.getFirst() && back < BEHIND) {
                back += painting.getPoints().get(i).at.distance(painting.getPoints().get(i - 1).at);
                i--;
            }
            goal.set(painting.getPoints().get(i).at);
        } else {
            // behind his back, wherever he looks
            float turn = player.getFacing();
            goal.set(middle).addLocal(-FastMath.sin(turn) * 5, 2.8f, -FastMath.cos(turn) * 5);
        }
        goal.subtractLocal(position);
        float far = goal.length();
        if (far > .05f && !isSeen(player)) {
            position.addLocal(goal.multLocal(Math.min(1, speed / far)));
        }
        if (moodTime > 1.5f && middle.distance(position) < TOUCH && session.isPlaying()
                && (player.getMove() == Move.WINGS || player.getMove() == Move.WIND)) {
            laugh = 2;
            session.getQuests().advance(group, 0);
            session.getEffects().sparks(position, 40, 5, new ColorRGBA(1, .8f, .5f, 1));
            session.getSounds().pitch(Sounds.Id.LANTERN, position, 1.3f);
            set(Mood.CAUGHT);
        }
    }

    private boolean isSeen(PlayerBody player) {
        float x = position.x - middle.x;
        float z = position.z - middle.z;
        float away = FastMath.sqrt(x * x + z * z);
        return away < SEEN && x * FastMath.sin(player.getFacing()) + z * FastMath.cos(player.getFacing()) > .1f * away;
    }

    private boolean fly(Vector3f to, float dt) {
        goal.set(to).subtractLocal(position);
        float far = goal.length();
        if (far < SPEED * dt) {
            position.set(to);
            return true;
        }
        position.addLocal(goal.multLocal(SPEED * dt / far));
        return false;
    }

    int getRound() {
        return round;
    }

    /** True while it is behind him instead of in a cloud. */
    boolean isFollowing() {
        return mood == Mood.FOLLOW;
    }

    @Override
    public Vector3f getMiddle() {
        return position;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        laugh = Math.max(0, laugh - tpf * 1.4f);
        Vector3f at = new Vector3f().interpolateLocal(before, position, alpha);
        float shake = laugh * .10f * FastMath.sin(time * 32);
        node.setLocalTranslation(at.x + shake, at.y + .1f * FastMath.sin(time * 1.7f), at.z);
        Vector3f to = session.getPlayer().getPosition();
        float wanted = FastMath.atan2(to.x - at.x, to.z - at.z);
        yaw += FastMath.normalize(wanted - yaw, -FastMath.PI, FastMath.PI) * (1 - (float) Math.exp(-5 * tpf));
        node.setLocalRotation(new Quaternion().fromAngleAxis(yaw, Vector3f.UNIT_Y));
        node.setLocalScale(mood == Mood.CAUGHT && moodTime > 2 ? Math.max(.01f, 3 - moodTime) : 1);
        for (Hideout h : hideouts) {
            float wantedSize = h.away > 0 || h.round < round && h.round < rounds + 1 ? 0 : 1;
            h.shown += (wantedSize - h.shown) * (1 - (float) Math.exp(-(wantedSize > 0 ? 2 : 9) * tpf));
            h.model.setCullHint(h.shown < .02f ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
            // the cloud it hides in trembles when it giggles
            float tremble = h == hideout && mood == Mood.HIDE ? 1 + .10f * laugh * FastMath.sin(time * 28) : 1;
            h.model.setLocalScale(Math.max(.01f, h.shown * tremble));
        }
    }
}
