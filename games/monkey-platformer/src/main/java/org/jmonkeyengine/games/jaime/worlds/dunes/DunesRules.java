package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.asset.AssetManager;
import com.jme3.light.DirectionalLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;

/**
 * Shifting Dunes, where shadows are solid. Sun and lamps can be turned, and what they throw on a lake of light or on a
 * pale wall can be walked on.
 *
 * <p>Markers of this world:
 * <ul>
 * <li>caster: its geometries throw solid shadows. "light" is the lamp it belongs to, "sun" if missing. With "period" and
 * "circle", or "period" and a way "x", "y", "z", it flies like a {@link Kite}; such a one needs "collide" = false
 * <li>screen: where shadows become solid, "width" by "height" around the marker, facing its +Z; "rise", "sink", "light".
 * One that faces up is a lake that swallows whoever steps off the shadow
 * <li>lamp: "id", and a rail "x", "y", "z"
 * <li>dial: turns "light" by hand; the camera then shows the place "lookX", "lookY", "lookZ" away from it
 * <li>hourglass: lets "light" travel "from" one place "to" another and back, "seconds" each way
 * <li>eye: "group", "wants" shade or light. A gate or a lantern of the group opens when all eyes are content
 * <li>gate: "group", "height"
 * <li>cat: with a "group", it has to be led to a cushion that is "x", "y", "z" away from it
 * <li>scarab: walks "x", "z" and back
 * </ul>
 */
public final class DunesRules extends WorldRules {

    static final String SUN = "sun";
    private static final ColorRGBA SAND = new ColorRGBA(1, .86f, .5f, .8f);
    private static final float SAFE_AFTER = .25f;

    private final boolean test;
    private final Map<String, Course> courses = new HashMap<>();
    private final Map<String, List<Caster>> casters = new HashMap<>();
    private final List<ShadowScreen> screens = new ArrayList<>();
    private final List<ShadowView> views = new ArrayList<>();
    private final List<MirrorScarab> scarabs = new ArrayList<>();
    private final Map<String, List<ShadeEye>> eyes = new HashMap<>();
    private final List<Kite> kites = new ArrayList<>();
    private final Set<Light> windy = new HashSet<>();        // lights whose casters move by themselves
    private final Set<String> open = new HashSet<>();
    private final Map<ShadowScreen, Integer> seen = new HashMap<>();
    private final Vector3f safe = new Vector3f();
    private float safeYaw;
    private float standing;
    private boolean sinking;
    private Dial held;
    private DirectionalLight sunlight;
    private final Vector3f shownBefore = new Vector3f();
    private final Vector3f shownNow = new Vector3f();

    /** @param test true for the plain level that tries out the idea */
    public DunesRules(boolean test) {
        this.test = test;
        courses.put(SUN, Course.sun());
    }

    @Override
    public Node scene(AssetManager assets) {
        return test ? DunesPlayground.build(assets) : null;
    }

    private void findLamps(Session session) {
        if (courses.size() > 1) {
            return;
        }
        for (Level.Marker m : session.getLevel().getMarkers()) {
            if (m.kind().equals("lamp")) {
                courses.put(m.text("id", "lamp"), Course.rail(m.position(), new Vector3f(m.number("x", 0), m.number("y", 0), m.number("z", 0))));
            }
        }
    }

    @Override
    public Entity create(Session session, Level.Marker m) {
        findLamps(session);
        String light = m.text("light", SUN);
        switch (m.kind()) {
            case "caster" -> {
                Caster caster = new Caster(m.node());
                getCasters(light).add(caster);
                if (Kite.isOne(m)) {
                    kites.add(new Kite(m, caster));
                    windy.add(getCourse(light).getLight());
                }
            }
            case "eye" -> {
                ShadeEye eye = new ShadeEye(this, session, m, light);
                eyes.computeIfAbsent(eye.getGroup(), k -> new ArrayList<>()).add(eye);
                session.getQuests().add(eye.getGroup(), false);
                return eye;
            }
            case "gate" -> {
                return new Gate(this, session, m);
            }
            case "dial" -> {
                return new Dial(this, session, m, courses.get(light));
            }
            case "hourglass" -> {
                return new Hourglass(session, m, courses.get(light));
            }
            case "cat" -> {
                return new ShadeCat(this, session, m);
            }
            case "scarab" -> {
                MirrorScarab scarab = new MirrorScarab(this, session, m);
                scarabs.add(scarab);
                return scarab;
            }
            default -> {
            }
        }
        return null;
    }

    @Override
    public void start(Session session) {
        findLamps(session);
        for (Level.Marker m : session.getLevel().getMarkers()) {
            if (m.kind().equals("screen")) {
                String light = m.text("light", SUN);
                ShadowScreen screen = new ShadowScreen(m.position(), m.rotation(), m.number("width", 10), m.number("height", 10),
                        m.number("rise", 0), m.number("sink", .6f), courses.get(light).getLight(), getCasters(light), session.getLevel().getWorld());
                screens.add(screen);
                ShadowView view = new ShadowView(session.getAssets(), screen);
                views.add(view);
                session.getScene().attachChild(view.getGeometry());
            }
        }
        for (var light : session.getScene().getLocalLightList()) {
            if (light instanceof DirectionalLight d) {
                sunlight = d;
            }
        }
        getCourse(SUN).move(.1f);
        shownNow.set(getCourse(SUN).getLight().get());
        safe.set(session.getPlayer().getPosition());
        refresh(session, Session.STEP);
    }

    @Override
    public void step(Session session, float dt) {
        if (held != null) {
            held.steer(session, dt);
        }
        shownBefore.set(shownNow);
        for (Course c : courses.values()) {
            c.step(dt);
        }
        for (Kite k : kites) {
            k.step(dt);
        }
        shownNow.set(getCourse(SUN).getLight().get());
        refresh(session, dt);
        watchEyes(session);
        rescue(session, dt);
    }

    /** Works out the shadows of every screen whose light, casters or bright spots changed. */
    private void refresh(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        boolean spotsMoved = false;
        for (MirrorScarab s : scarabs) {
            spotsMoved |= s.takeMoved();
        }
        for (ShadowScreen screen : screens) {
            int version = screen.getLight().getVersion();
            boolean changed = !Integer.valueOf(version).equals(seen.put(screen, version)) || windy.contains(screen.getLight());
            if (spotsMoved && screen.getLight() == getCourse(SUN).getLight()) {
                screen.getSpots().clear();
                for (MirrorScarab s : scarabs) {
                    s.addSpot(screen);
                }
                changed = true;
            }
            if (!changed) {
                screen.rest();
                continue;
            }
            screen.update(player.getPosition(), dt);
        }
    }

    private void watchEyes(Session session) {
        eyes.forEach((group, all) -> {
            if (!open.contains(group) && all.stream().allMatch(ShadeEye::isContent)) {
                all.forEach(e -> session.getQuests().advance(group, 0));
                open(session, group, all.get(0).getNode().getWorldTranslation());
            }
        });
    }

    /** A riddle is solved, for good. */
    void open(Session session, String group, Vector3f at) {
        if (open.add(group)) {
            session.getSounds().play(Sounds.Id.CHECKPOINT, at);
        }
    }

    /** Whoever steps off a shadow sinks into the light, and finds himself where he last stood safely. */
    private void rescue(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        ShadowScreen lake = null;
        for (ShadowScreen s : screens) {
            if (s.getNormal().y > .9f && s.isInFrame(p) && s.height(p) < .3f) {
                lake = s;
            }
        }
        if (lake == null) {
            sinking = false;
            standing = player.isGrounded() && session.isPlaying() && held == null ? standing + dt : 0;
            if (standing > SAFE_AFTER && !onShadow(p)) {
                safe.set(p);
                safeYaw = player.getFacing();
            }
            return;
        }
        float deep = -lake.height(p);
        if (deep < .12f || player.isGrounded()) {
            return;
        }
        if (!sinking) {
            sinking = true;
            session.getSounds().play(Sounds.Id.SPLASH, p, .5f, .05f);
            session.getEffects().dust(p.add(0, .2f, 0), 14, 1.8f, SAND);
        }
        Vector3f v = player.getVelocity();
        v.set(v.x * .86f, -2.6f, v.z * .86f);
        if (deep > 1.3f) {
            sinking = false;
            player.place(safe, safeYaw);
            session.getEffects().dust(safe.add(0, .3f, 0), 16, 1.8f, SAND);
        }
    }

    /** Solid shadows come and go, so they are no place to wake up on. */
    private boolean onShadow(Vector3f p) {
        for (ShadowScreen s : screens) {
            float h = s.height(p);
            if (s.isInFrame(p) && h > -1 && h < s.getRise() + .5f) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        views.forEach(ShadowView::update);
        kites.forEach(k -> k.show(alpha));
        if (sunlight != null) {
            sunlight.setDirection(new Vector3f().interpolateLocal(shownBefore, shownNow, alpha).normalizeLocal());
        }
    }

    /**
     * Script words: "turn 0.6" holds the nearest dial and turns it there; "await 0.6" waits for the light to get there;
     * "place x y z" puts him somewhere.
     */
    @Override
    public boolean follow(Session session, String[] words, InputFrame in) {
        float to = Float.parseFloat(words[1]);
        switch (words[0]) {
            case "place" -> {
                session.getPlayer().place(new Vector3f(to, Float.parseFloat(words[2]), Float.parseFloat(words[3])), 0);
                return true;
            }
            case "turn" -> {
                if (held == null) {
                    in.interact = true;
                    return false;
                }
                float off = to - held.getCourse().getPlace();
                if (Math.abs(off) < .004f) {
                    in.interact = true;
                    return true;
                }
                in.moveX = FastMath.clamp(off * 12, -1, 1);
                return false;
            }
            case "await" -> {
                float now = getCourse(SUN).getPlace();
                return getCourse(SUN).isRunning() && Math.abs(now - to) < .012f;
            }
            default -> {
                return super.follow(session, words, in);
            }
        }
    }

    // --- for the things of this world ------------------------------------------------------------------

    Course getCourse(String light) {
        return courses.get(light);
    }

    List<Caster> getCasters(String light) {
        return casters.computeIfAbsent(light, k -> new ArrayList<>());
    }

    List<ShadowScreen> getScreens() {
        return screens;
    }

    List<MirrorScarab> getScarabs() {
        return scarabs;
    }

    boolean isOpen(String group) {
        return open.contains(group);
    }

    /** The dial that Jaime holds, or null. */
    Dial getHeld() {
        return held;
    }

    void hold(Dial dial) {
        held = dial;
    }

    /** True if sunlight reaches a place. */
    boolean isSunny(Vector3f place) {
        return !Shade.covers(getCasters(SUN), getCourse(SUN).getLight(), place);
    }
}
