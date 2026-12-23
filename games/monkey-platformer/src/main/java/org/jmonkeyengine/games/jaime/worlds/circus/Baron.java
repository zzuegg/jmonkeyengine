package org.jmonkeyengine.games.jaime.worlds.circus;

import com.jme3.light.PointLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Puppet;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.level.LevelLoader;

/**
 * Baron Mandrill, who shows his three best tricks.
 * <ol>
 * <li>Which hat? He hides under one of three hats, and they change places. The right one needs a whip, and so does he.</li>
 * <li>Flying hats: he stands too high to be reached and throws hats. One in three is big and leads to the hat over his head.</li>
 * <li>The endless fall: he jumps into his own hat. Whoever follows him falls and falls next to him, and can pound on him.</li>
 * </ol>
 */
public final class Baron extends Entity {

    /** The quest that is done when he is beaten. */
    public static final String GROUP = "baron";

    /** What he does at the moment. */
    enum Act { WAIT, BOW, HIDE, SHUFFLE, GUESS, WRONG, DIZZY, HURT, CLIMB, THROW, FLEE, FALL, REEL, OUT, BEATEN }

    private enum HatPlace { HEAD, HAND, LOST }

    static final int ROUNDS = 3;
    private static final int HATS = 3;
    /** How often he has to be hit in each round. */
    private static final int[] HITS = {3, 3, 4};
    private static final float ROW = 4.6f;                      // between the hats
    private static final float HIDE_TIME = 1.1f;
    private static final float GUESS_TIME = 9;
    private static final float DIZZY_TIME = 4;
    private static final float THROW_EVERY = 1.7f;
    private static final float HAT_SPEED = 10;
    private static final float HAT_STAYS = 9;
    private static final float REACH = 1.5f;
    /** In the shaft the wind carries him so high above its middle at most, and as far below. */
    static final float SHAFT_HALF = 7;
    private static final float WIND = 3.5f;
    /** How fast the lining of the hat goes by, and after how many metres it is the same again. */
    private static final float RUSH = 21;
    private static final float PERIOD = 8;
    private static final float THROW_IN_WIND = 3.4f;
    private static final float FLY_TIME = 2;
    private static final float BALL_AT = 2.9f;
    private static final float HINT_TIME = 25;
    private static final ColorRGBA STARS = new ColorRGBA(1, .8f, .45f, 1);
    private static final ColorRGBA DUST = new ColorRGBA(.9f, .82f, .75f, .8f);
    private static final String[] HINTS = {
        "Keep your eyes on the hat he is in, and whip it!",
        "The big hat leads to the one above his head. Jump in!",
        "Hold jump to rise in the wind, and pound him from above!"};

    /** Something that flies at Jaime: a small hat, or a ball. */
    private static final class Missile {
        final Vector3f position = new Vector3f();
        final Vector3f before = new Vector3f();
        final Vector3f velocity = new Vector3f();
        final Node node = new Node("Missile");
        float age;
        boolean big;
    }

    private final Vector3f home;
    private final float homeYaw;
    private final float radius;
    private final Vector3f podium;
    private final Vector3f shaft;
    private final float shaftRadius;
    private final Hat[] row = new Hat[HATS];
    /** The hat that he throws, the one over his podium, his own that leads to the shaft, and the one in the shaft. */
    private final Hat thrown;
    private final Hat above;
    private final Hat own;
    private final Hat top;
    private final List<Missile> missiles = new ArrayList<>();
    private final Puppet puppet;
    private final PointLight glow;
    private Spatial lining;
    private float scroll;

    private final Vector3f position;
    private final Vector3f previous;
    private final Vector3f start = new Vector3f();
    private float yaw;
    private Act act = Act.WAIT;
    private float time;
    private int round = 1;
    private int hits;
    private int throwsDone;
    private float unhurt;
    private float roam;                                        // how far he flew in the wind
    private boolean slept;
    private HatPlace hatPlace = HatPlace.HEAD;
    private boolean holdsCane;
    private float lastThrow = -9;
    /** Which hat of the row stands at which place, and which one he is in. */
    private final int[] places = {0, 1, 2};
    private int hidden = 1;
    private int swaps;
    private int swapA;
    private int swapB;
    private float swap = 1;

    Baron(Session session, Level.Marker marker) {
        home = marker.position().clone();
        homeYaw = yaw = marker.yaw();
        radius = marker.number("radius", 13);
        Vector3f stand = home.add(0, 5, 0);
        Vector3f fall = home.add(0, -40, 0);
        float wide = 7;
        for (Level.Marker m : session.getLevel().getMarkers()) {
            if (m.kind().equals("podium")) {
                stand = m.position().clone();
            } else if (m.kind().equals("shaft")) {
                fall = m.position().clone();
                wide = m.number("radius", wide);
            }
        }
        podium = stand;
        shaft = fall;
        shaftRadius = wide;
        glow = new PointLight(shaft.add(0, 6, 0), new ColorRGBA(26, 18, 14, 1), 24);
        position = home.clone();
        previous = home.clone();
        for (int i = 0; i < HATS; i++) {
            row[i] = new Hat(session, "row" + i, "", place(i), homeYaw, 0);
            row[i].setOpen(false);
        }
        thrown = new Hat(session, "thrown", "above", home, homeYaw, 2);
        above = new Hat(session, "above", "", podium.add(0, 7.5f, 0), homeYaw, 2);
        own = new Hat(session, "own", "top", home, homeYaw, 1);
        top = new Hat(session, "top", "", shaft.add(0, SHAFT_HALF + 2, 0), homeYaw, 1);
        above.put(podium.add(0, 7.5f, 0), homeYaw, 180);
        top.put(shaft.add(0, SHAFT_HALF + 2, 0), homeYaw, 180);
        for (Hat hat : List.of(thrown, above, own, top)) {
            hat.setThere(false);
        }
        session.getQuests().add(GROUP, false);
        puppet = new Puppet(session.getAssets(), session.getCamera(), "BaronMandrill");
        node.attachChild(puppet.getModel());
        node.setLocalTranslation(home);
        lineUp();
    }

    List<Hat> getHats() {
        return List.of(row[0], row[1], row[2], thrown, above, own, top);
    }

    private Vector3f place(int i) {
        float x = (i - 1) * ROW;
        return home.add(FastMath.cos(homeYaw) * x, Hat.DEEP / 2, -FastMath.sin(homeYaw) * x);
    }

    private void set(Act next) {
        act = next;
        time = 0;
    }

    // --- one step --------------------------------------------------------------------------------------

    @Override
    public void step(Session session, float dt) {
        previous.set(position);
        time += dt;
        PlayerBody player = session.getPlayer();
        if (player.getMove() == Move.SLEEP) {
            slept = true;
        } else if (slept && session.isPlaying() || isFighting() && !isNear(player)) {
            startAgain(session);
        }
        if (isFighting()) {
            unhurt += dt;
            if (unhurt > HINT_TIME) {
                unhurt = 0;
                session.hint(HINTS[round - 1]);
            }
            if (act != Act.SHUFFLE && act != Act.GUESS && act != Act.FALL) {
                session.keepInView(position);
            }
        }
        switch (act) {
            case WAIT -> {
                if (session.isPlaying() && flat(home, player.getPosition()) < radius - 1.5f) {
                    set(Act.BOW);
                }
            }
            case BOW -> {
                look(player.getPosition(), 4, dt);
                if (time > 1.6f) {
                    begin(session);
                }
            }
            case HIDE -> hide(session);
            case SHUFFLE -> shuffle(session, dt);
            case GUESS -> guess(session, player);
            case WRONG -> {
                if (time > 1.8f) {
                    lineUp();
                    set(Act.HIDE);
                }
            }
            case DIZZY -> {
                if (whips(player, position, REACH)) {
                    hurt(session);
                } else if (time > DIZZY_TIME) {
                    laugh(session);
                    lineUp();
                    set(Act.HIDE);
                }
            }
            case HURT -> {
                if (time > 1.3f) {
                    begin(session);
                }
            }
            case CLIMB -> {
                float t = Math.min(1, time / .9f);
                position.interpolateLocal(start, podium, t);
                position.y += 4 * 2.5f * t * (1 - t);
                if (t == 1) {
                    session.getEffects().dust(podium, 16, 2, DUST);
                    above.setThere(true);
                    throwsDone = 0;
                    set(Act.THROW);
                }
            }
            case THROW -> throwHats(session, player, dt);
            case FLEE -> flee(session);
            case FALL -> fall(session, player, dt);
            case REEL -> {
                yaw += 9 * dt;
                if (time > 1.4f) {
                    set(Act.FALL);
                }
            }
            case OUT -> comeOut(session, player);
            case BEATEN -> { }
        }
        fly(session, player, dt);
    }

    /** Starts the trick of this round. */
    private void begin(Session session) {
        missiles.forEach(m -> m.node.removeFromParent());
        missiles.clear();
        start.set(position);
        switch (round) {
            case 1 -> {
                lineUp();
                set(Act.HIDE);
            }
            case 2 -> {
                for (Hat hat : row) {
                    hat.setThere(false);
                }
                set(position.distance(podium) < 1 ? Act.THROW : Act.CLIMB);
            }
            default -> {
                above.setThere(false);
                thrown.setThere(false);
                if (isInShaft(session.getPlayer())) {
                    set(Act.FALL);
                } else {
                    set(Act.FLEE);
                }
            }
        }
        session.getSounds().play(Sounds.Id.CHIME, position);
    }

    private boolean isNear(PlayerBody player) {
        return flat(home, player.getPosition()) < radius + 9 && player.getPosition().y > home.y - 6 || isInShaft(player);
    }

    private boolean isInShaft(PlayerBody player) {
        return round >= ROUNDS && act != Act.BEATEN && player.getPosition().distance(shaft) < SHAFT_HALF + 8;
    }

    private void hurt(Session session) {
        hits++;
        unhurt = 0;
        session.getSounds().pitch(Sounds.Id.BONK, position, .8f);
        session.getSounds().play(Sounds.Id.POUND_HIT, position);
        session.getEffects().sparks(position.add(0, 1.2f, 0), 40, 6, STARS);
        session.dropMangoes(position.add(0, 1.5f, 0), 3);
        if (hits < HITS[round - 1]) {
            set(round == 3 ? Act.REEL : Act.HURT);
            return;
        }
        hits = 0;
        round++;
        session.getPlayer().heal(1);
        if (round > ROUNDS) {
            own.setThere(false);
            set(Act.OUT);
        } else {
            set(Act.HURT);
        }
    }

    private void laugh(Session session) {
        session.getSounds().pitch(Sounds.Id.HOOT, position, .6f);
    }

    /** Jaime woke up at the torch, or fell out of the ring. The rounds that he has won stay won. */
    private void startAgain(Session session) {
        slept = false;
        if (act == Act.BEATEN || act == Act.WAIT || act == Act.OUT) {
            return;
        }
        hits = 0;
        unhurt = 0;
        missiles.forEach(m -> m.node.removeFromParent());
        missiles.clear();
        thrown.setThere(false);
        above.setThere(false);
        own.setThere(false);
        top.setThere(false);
        position.set(home);
        previous.set(home);
        yaw = homeYaw;
        lineUp();
        set(Act.WAIT);
    }

    // --- which hat? ------------------------------------------------------------------------------------

    private void lineUp() {
        for (int i = 0; i < HATS; i++) {
            places[i] = i;
            row[i].setThere(round == 1);
            row[i].put(place(i), homeYaw, 180);
        }
        hidden = 1;
        swap = 1;
    }

    /** He stands in the middle, and the hat comes down over him. */
    private void hide(Session session) {
        float t = Math.min(1, time / HIDE_TIME);
        position.set(home);
        yaw = homeYaw;
        row[1].put(place(1).addLocal(0, 3.4f * (1 - t * t), 0), homeYaw, 180);
        if (t == 1) {
            session.getSounds().pitch(Sounds.Id.LAND, home, .7f);
            session.getEffects().dust(home, 14, 2, DUST);
            swaps = 4 + 2 * hits;
            swap = 1;
            set(Act.SHUFFLE);
        }
    }

    private void shuffle(Session session, float dt) {
        if (swap >= 1) {
            if (time < .5f) {
                return;
            }
            if (swaps-- == 0) {
                set(Act.GUESS);
                return;
            }
            swapA = FastMath.nextRandomInt(0, HATS - 1);
            swapB = (swapA + FastMath.nextRandomInt(1, HATS - 1)) % HATS;
            swap = 0;
            session.getSounds().play(Sounds.Id.SKID, home, .5f, .2f);
        }
        swap = Math.min(1, swap + dt / (.75f - .15f * hits));
        float s = swap * swap * (3 - 2 * swap);
        circle(swapA, swapB, s);
        circle(swapB, swapA, s);
        if (swap == 1) {
            int p = places[swapA];
            places[swapA] = places[swapB];
            places[swapB] = p;
        }
    }

    /** One goes around the front of the other. */
    private void circle(int hat, int other, float s) {
        Vector3f a = place(places[hat]);
        Vector3f b = place(places[other]);
        Vector3f middle = a.add(b).multLocal(.5f);
        Vector3f out = a.subtract(middle);
        Quaternion q = new Quaternion().fromAngleAxis(s * FastMath.PI, Vector3f.UNIT_Y);
        row[hat].put(q.mult(out).addLocal(middle), homeYaw, 180);
    }

    private void guess(Session session, PlayerBody player) {
        for (int i = 0; i < HATS; i++) {
            Vector3f at = row[i].getMiddle();
            if (!whips(player, at, Hat.WIDE + 1.1f)) {
                continue;
            }
            row[i].setThere(false);
            session.getEffects().sparks(at, 24, 5, STARS);
            session.getSounds().pitch(Sounds.Id.RUSH, at, 1.2f);
            position.set(row[hidden].getMiddle()).setY(home.y);
            previous.set(position);
            if (i == hidden) {
                set(Act.DIZZY);
            } else {
                row[hidden].setThere(false);
                Vector3f away = player.getPosition().subtract(at).setY(0).addLocal(.01f, 0, 0).normalizeLocal();
                player.throwAt(away.multLocal(9).setY(8));
                laugh(session);
                set(Act.WRONG);
            }
            return;
        }
        if (time > GUESS_TIME) {
            swaps = 3;
            set(Act.SHUFFLE);
        }
    }

    private static boolean whips(PlayerBody player, Vector3f at, float reach) {
        return player.isAttacking() && flat(player.getPosition(), at) < reach && Math.abs(player.getPosition().y - at.y) < 2.2f;
    }

    // --- flying hats -----------------------------------------------------------------------------------

    private void throwHats(Session session, PlayerBody player, float dt) {
        position.set(podium);
        look(player.getPosition(), 5, dt);
        float sway = hits == 0 ? 0 : (.6f + .7f * hits) * FastMath.sin(time * 1.4f);
        above.put(podium.add(FastMath.cos(homeYaw) * sway, 7.5f, -FastMath.sin(homeYaw) * sway), homeYaw, 180);
        Vector3f p = player.getPosition();
        if (flat(p, position) < REACH && p.y > podium.y && p.y < podium.y + 1.9f && player.getVelocity().y < -2) {
            Vector3f back = home.subtract(podium).setY(0).normalizeLocal().multLocal(8).setY(10);
            player.throwAt(back);
            thrown.setThere(false);
            hurt(session);
            return;
        }
        if (thrown.isThere() && time > HAT_STAYS) {
            session.getEffects().dust(thrown.getMiddle(), 20, 3, DUST);
            thrown.setThere(false);
        }
        if ((int) (time / THROW_EVERY) != (int) ((time - dt) / THROW_EVERY) && !isAbove(p)) {
            throwsDone++;
            lastThrow = time;
            Missile m = missile(throwsDone % 3 == 0 && !thrown.isThere());
            m.position.set(podium).addLocal(0, 1.4f, 0);
            Vector3f to = p.clone();
            if (m.big) {                                        // lands in front of him, but inside the ring
                to.interpolateLocal(home, .4f).setY(home.y);
            } else {
                to.y += .5f;
            }
            float flight = Math.max(.7f, m.position.distance(to) / HAT_SPEED);
            m.velocity.set(to).subtractLocal(m.position).divideLocal(flight);
            m.before.set(m.position);
            session.getSounds().play(Sounds.Id.SPIN, position, .6f, .1f);
        }
    }

    private boolean isAbove(Vector3f p) {
        return p.y > podium.y - 1 && flat(p, podium) < 4;
    }

    private Missile missile(boolean big) {
        Missile m = new Missile();
        m.big = big;
        missiles.add(m);
        fresh.add(m);
        return m;
    }

    /** How far from the wall of the shaft he is stopped. */
    private static final float LINING = .9f;

    private final List<Missile> fresh = new ArrayList<>();

    private void fly(Session session, PlayerBody player, float dt) {
        missiles.removeIf(m -> {
            m.age += dt;
            m.before.set(m.position);
            m.position.addLocal(m.velocity.mult(dt));
            Vector3f chest = player.getPosition().add(0, .6f, 0);
            boolean gone = m.age > 4;
            if (m.big && m.position.y < home.y + .3f) {
                thrown.put(m.position.clone().setY(home.y), homeYaw, 0);
                thrown.setThere(true);
                time = 0;
                session.getSounds().pitch(Sounds.Id.LAND, m.position, .7f);
                session.getEffects().dust(m.position, 18, 3, DUST);
                gone = true;
            } else if (!m.big && session.isPlaying() && m.position.distance(chest) < .95f) {
                player.hurt(m.position);
                gone = true;
            } else if (act == Act.THROW && m.position.y < home.y + .1f) {
                session.getEffects().dust(m.position, 6, 2, DUST);
                gone = true;
            }
            if (gone) {
                m.node.removeFromParent();
            }
            return gone;
        });
    }

    // --- the endless fall ------------------------------------------------------------------------------

    /** Jumps into his own hat, which stays behind. */
    private void flee(Session session) {
        float t = Math.min(1, time / 1);
        if (!own.isThere()) {
            position.interpolateLocal(start, home, t);
            position.y += 4 * 3 * t * (1 - t);
            if (t == 1) {
                own.put(home, homeYaw, 0);
                own.setThere(true);
                top.setThere(true);
                session.getEffects().sparks(home.add(0, 1, 0), 30, 5, STARS);
                session.getSounds().pitch(Sounds.Id.RUSH, home, .8f);
                position.set(shaft).addLocal(0, -SHAFT_HALF * .4f, 0);
                previous.set(position);
            }
        } else if (isInShaft(session.getPlayer())) {
            top.setThere(false);
            set(Act.FALL);
        }
    }

    /** The wind of the endless fall, which holds everybody: called before Jaime moves. */
    void blow(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        if (!isFighting() || !isInShaft(player)) {
            return;
        }
        Vector3f p = player.getPosition();
        Vector3f v = player.getVelocity();
        if (p.y < shaft.y - SHAFT_HALF - .5f) {                 // down there the wind is too strong for anybody
            player.launch(new Vector3f(v.x, 17, v.z));
            session.getSounds().play(Sounds.Id.GUST, p, .8f, .1f);
        } else if (player.getMove() != Move.POUND_FALL && player.getMove() != Move.POUND_START) {
            float to = session.getInput().jumpHeld ? 2 * WIND : -WIND;
            to = Math.min(to, 2 * (shaft.y + SHAFT_HALF - p.y));
            v.y += (to - v.y) * Math.min(1, 3 * dt) + 32 * dt;
        }
        // the lining is soft: it takes the speed of whoever flies into it, and pushes back
        Vector3f out = p.subtract(shaft).setY(0);
        float over = out.length() - (shaftRadius - LINING);
        if (over > 0) {
            out.normalizeLocal();
            v.addLocal(out.multLocal(-Math.max(0, v.dot(out)) - over * 5));
        }
    }

    private void fall(Session session, PlayerBody player, float dt) {
        Vector3f p = player.getPosition();
        // he flies for a while, then stops to throw a ball: that is the moment to pound
        float phase = time % THROW_IN_WIND;
        if (phase < FLY_TIME) {
            roam += dt * (.7f + .18f * hits);
        }
        float a = roam;
        Vector3f to = shaft.add(FastMath.sin(a) * shaftRadius * .5f, SHAFT_HALF * (-.5f + .25f * FastMath.sin(roam * 1.6f)), FastMath.cos(a * 1.3f) * shaftRadius * .5f);
        Vector3f way = to.subtract(position);
        float most = (4 + hits) * dt;
        position.addLocal(way.length() > most ? way.normalizeLocal().multLocal(most) : way);
        look(p, 5, dt);
        if (player.getMove() == Move.POUND_FALL && flat(p, position) < REACH && p.y > position.y - .5f && p.y - position.y < 2.4f) {
            player.throwAt(new Vector3f(0, 13, 0));
            hurt(session);
            return;
        }
        if (phase >= BALL_AT && phase - dt < BALL_AT) {
            Missile m = missile(false);
            m.position.set(position).addLocal(0, 2, 0);
            m.before.set(m.position);
            Vector3f aim = p.add(0, .5f, 0).subtractLocal(m.position);
            aim.y = Math.max(aim.y, 1);
            m.velocity.set(aim.normalizeLocal().multLocal(5.5f));
            session.getSounds().play(Sounds.Id.SPIT, position, .6f, .1f);
        }
    }

    /** Both fall out of the hat, back into the ring. */
    private void comeOut(Session session, PlayerBody player) {
        if (time < 1.4f) {
            yaw += .3f;
            return;
        }
        Vector3f out = new Vector3f(FastMath.sin(homeYaw), 0, FastMath.cos(homeYaw));
        session.passThrough(home.add(out.mult(4)).addLocal(0, 3, 0), new Vector3f(0, 6, 0), true);
        position.set(home);
        previous.set(home);
        yaw = homeYaw;
        missiles.forEach(m -> m.node.removeFromParent());
        missiles.clear();
        session.getEffects().sparks(home.add(0, 1, 0), 60, 7, STARS);
        session.getSounds().play(Sounds.Id.CHECKPOINT, home);
        session.dropMangoes(home.add(0, 1.5f, 0), 20);
        session.getQuests().advance(GROUP, 1);
        set(Act.BEATEN);
    }

    // --- shown -----------------------------------------------------------------------------------------

    @Override
    public void show(Session session, float alpha, float tpf) {
        fresh.retainAll(missiles);                             // some hit before anybody saw them
        for (Missile m : fresh) {
            boolean ball = act == Act.FALL || act == Act.REEL;
            Spatial model = ball ? new LevelLoader(session.getAssets()).loadModel("Models/Circus/Ball.gltf") : Hat.model(session.getAssets(), m.big ? 2 : 4);
            model.setLocalScale(ball ? .9f : m.big ? .55f : .26f);
            model.setShadowMode(ShadowMode.Cast);
            m.node.attachChild(model);
            session.getScene().attachChild(m.node);
        }
        fresh.clear();
        for (Missile m : missiles) {
            m.node.getLocalTranslation().interpolateLocal(m.before, m.position, alpha);
            m.node.setLocalTranslation(m.node.getLocalTranslation());
            m.node.setLocalRotation(new Quaternion().fromAngles(FastMath.PI + .3f, m.age * 14, 0));
        }
        showShaft(session, tpf);
        node.setLocalTranslation(new Vector3f().interpolateLocal(previous, position, alpha));
        node.setLocalRotation(new Quaternion().fromAngleAxis(yaw, Vector3f.UNIT_Y));
        boolean inside = act == Act.SHUFFLE || act == Act.GUESS;
        puppet.getModel().setCullHint(inside ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
        animate();
    }

    /** The lining of the hat rushes up past everybody, and looks the same after every period. */
    private void showShaft(Session session, float tpf) {
        boolean inside = isInShaft(session.getPlayer());
        if (inside && lining == null) {
            lining = new LevelLoader(session.getAssets()).loadModel("Models/Circus/Shaft.gltf");
            lining.setShadowMode(ShadowMode.Off);
            lining.addLight(new PointLight(shaft.add(0, 5, 0), new ColorRGBA(30, 19, 13, 1), 22));
            session.getScene().attachChild(lining);
            session.getView().getNode().addLight(glow);
            node.addLight(glow);
        }
        if (lining != null) {
            lining.setCullHint(inside ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
            glow.setEnabled(inside);
            scroll = (scroll + RUSH * tpf) % PERIOD;
            lining.setLocalTranslation(shaft.x, shaft.y + scroll, shaft.z);
        }
    }

    private void animate() {
        boolean shocked = act == Act.DIZZY || act == Act.REEL || act == Act.OUT || act == Act.HURT;
        boolean falls = act == Act.FALL || act == Act.FLEE && own.isThere();
        boolean bare = shocked || falls || act == Act.BEATEN || act == Act.FLEE;
        wear(bare ? HatPlace.LOST : act == Act.BOW && time > .14f && time < 1.1f ? HatPlace.HAND : HatPlace.HEAD, act == Act.WAIT || act == Act.HIDE || act == Act.WRONG);
        switch (act) {
            case BOW -> puppet.play("TipHat", .15f);
            case WRONG -> puppet.play("Laugh", .15f);
            case DIZZY, REEL, OUT -> puppet.play("Dizzy", .15f);
            case HURT -> puppet.play("Hurt", .1f);
            case CLIMB -> puppet.play("Backflip", .1f);
            case THROW -> {
                if (time - lastThrow < .1f) {
                    puppet.replay("Throw", .1f);
                    lastThrow = -9;
                } else if (!puppet.isPlaying("Throw") || puppet.isFinished()) {
                    puppet.play("Idle", .2f);
                }
            }
            case FLEE -> puppet.play(own.isThere() ? "Fall" : "Dive", .1f);
            case FALL -> puppet.play("Fall", .2f);
            case BEATEN -> {
                if (!puppet.isPlaying("Sulk") && (!puppet.isPlaying("Beaten") || puppet.isFinished())) {
                    puppet.play(puppet.isPlaying("Beaten") ? "Sulk" : "Beaten", .25f);
                }
            }
            default -> puppet.play("Cane_Idle", .2f);
        }
    }

    /** Takes his hat and his cane, or loses them. */
    private void wear(HatPlace hat, boolean wantsCane) {
        if (hat != hatPlace) {
            hatPlace = hat;
            Spatial held = puppet.wear("TopHat", hat == HatPlace.HEAD ? null : "held");      // it hides the one he always has
            if (held != null && hat == HatPlace.LOST) {
                held.setCullHint(Spatial.CullHint.Always);
            }
        }
        if (wantsCane != holdsCane) {
            holdsCane = wantsCane;
            puppet.wear("Cane", wantsCane ? "held" : null);
        }
    }

    private void look(Vector3f p, float rate, float dt) {
        float diff = FastMath.normalize(FastMath.atan2(p.x - position.x, p.z - position.z) - yaw, -FastMath.PI, FastMath.PI);
        yaw += FastMath.clamp(diff, -rate * dt, rate * dt);
    }

    private static float flat(Vector3f a, Vector3f b) {
        return FastMath.sqrt(FastMath.sqr(a.x - b.x) + FastMath.sqr(a.z - b.z));
    }

    @Override
    public Vector3f getMiddle() {
        return position;
    }

    boolean isFighting() {
        return act != Act.WAIT && act != Act.BEATEN;
    }

    Act getAct() {
        return act;
    }

    int getRound() {
        return round;
    }

    int getHits() {
        return hits;
    }

    Vector3f getHome() {
        return home;
    }

    float getRadius() {
        return radius;
    }

    /** Where the hat stands that he hides in. */
    Vector3f getHiding() {
        return row[hidden].getMiddle();
    }

    /** The hat that leads to where he is, or null. */
    Hat getWay() {
        return thrown.isThere() ? thrown : own.isThere() ? own : null;
    }

    /** Where things are that Jaime should not touch. */
    List<Vector3f> getDangers() {
        return missiles.stream().filter(m -> !m.big).map(m -> m.position).toList();
    }
}
