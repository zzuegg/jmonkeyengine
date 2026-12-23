package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.asset.AssetManager;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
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
import org.jmonkeyengine.games.jaime.entity.HookView;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Hook;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.world.DaylightState;

/**
 * Shifting Dunes, where shadows are solid. Sun and lamps can be turned, and what they throw on a lake of light or on a
 * pale wall can be walked on.
 *
 * <p>Markers of this world:
 * <ul>
 * <li>caster: its geometries throw solid shadows. "light" is the lamp it belongs to, "sun" if missing. With "period" and
 * "circle", or "period" and a way "x", "y", "z", it flies like a {@link Kite}; such a one needs "collide" = false, and a
 * "hook" is the reach of a hook at the end of its rope
 * <li>screen: where shadows become solid, "width" by "height" around the marker, facing its +Z; "rise", "sink", "light".
 * One that faces up is a lake that swallows whoever steps off the shadow
 * <li>lamp: "id", a rail "x", "y", "z", and the "radius" of its light
 * <li>dial: turns "light" by hand; the camera then shows the place "lookX", "lookY", "lookZ" away from it
 * <li>hourglass: lets "light" travel "from" one place "to" another and back, "seconds" each way
 * <li>eye: "group", "wants" shade or light. A gate or a lantern of the group opens when all eyes are content
 * <li>gate: "group", "height"
 * <li>cat: with a "group", it has to be led to a cushion that is "x", "y", "z" away from it
 * <li>scarab: walks "x", "z" and back
 * <li>night: a place without daylight, "width" by "depth" by "height" above the marker; its shadows are black
 * <li>captive: Kiki in her cage, which opens with its "group"
 * <li>sandsea: moving dunes, "width" by "depth"; glider: starts a race there against the sun, "seconds", "group"; buoy: a
 * gate of the race, "order"
 * </ul>
 */
public final class DunesRules extends WorldRules {

    static final String SUN = "sun";
    private static final ColorRGBA SAND = new ColorRGBA(1, .86f, .5f, .8f);
    private static final float SAFE_AFTER = .25f;
    /** How dark ordinary shadows are, of 1. They are paler than elsewhere, so that the solid ones stand out. */
    private static final float PALE = .62f;
    private static final float BLACK = .97f;
    private static final String DAY_MUSIC = "Sounds/DunesDay.ogg";
    private static final String DUSK_MUSIC = "Sounds/DunesDusk.ogg";
    private static final float SEA_SEEN_FROM = 70;             // from farther away, cliffs hide the moving dunes
    private static final float LEAST_TUNE = 4;                 // seconds before the music may change again
    private static final ColorRGBA NOON = new ColorRGBA(4.9f, 4.3f, 3.4f, 1);
    private static final ColorRGBA AFTERNOON = new ColorRGBA(4.8f, 3.5f, 2.1f, 1);
    private static final ColorRGBA EVENING = new ColorRGBA(4.3f, 1.9f, .80f, 1);
    private static final ColorRGBA[] ZENITH = {new ColorRGBA(.05f, .20f, .56f, 1), new ColorRGBA(.07f, .17f, .48f, 1), new ColorRGBA(.07f, .06f, .26f, 1)};
    private static final ColorRGBA[] HORIZON = {new ColorRGBA(.72f, .66f, .58f, 1), new ColorRGBA(.86f, .60f, .40f, 1), new ColorRGBA(.95f, .36f, .22f, 1)};
    private static final ColorRGBA LAMPLIGHT = new ColorRGBA(18, 10, 3.8f, 1);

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
    private final Set<ShadowScreen> blown = new HashSet<>();  // screens with a moving shadow in the last step
    private final Map<String, PointLight> lampLights = new HashMap<>();
    private final Map<String, Node> lampModels = new HashMap<>();
    private Props props;
    private DaylightState daylight;
    private SandSea sea;
    private Vector3f seaCenter;
    private final List<Level.Marker> nights = new ArrayList<>();
    private float night;                                       // 1 while he is in a place without daylight
    private float low;                                         // the sun: 0 at noon, 1 at dusk
    private boolean duskMusic;
    private float tuneTime;
    private Regatta regatta;
    private final FarThings farThings = new FarThings();
    private Vector3f racedTo;                                  // the gate that a script is on its way to
    private final Vector3f safe = new Vector3f();
    private float safeYaw;
    private float standing;
    private boolean sinking;
    private float sunk;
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

    @Override
    public void light(DaylightState daylight) {
        this.daylight = daylight;
        daylight.setClouds(new ColorRGBA(1.1f, .98f, .86f, 1), new ColorRGBA(.62f, .52f, .60f, 1), .30f);
        shine(getCourse(SUN).getLight().get());
    }

    /** The rules play their own, see {@link #playMusic}. */
    @Override
    public String music() {
        return null;
    }

    /** By day and at dusk the same tune is played by other instruments, so it changes in the middle of a bar. */
    private void playMusic(Session session, float tpf) {
        tuneTime += tpf;
        boolean dusk = duskMusic ? low > .5f : low > .6f;
        if (dusk != duskMusic && tuneTime > LEAST_TUNE) {
            duskMusic = dusk;
            tuneTime = 0;
            session.getSounds().music(dusk ? DUSK_MUSIC : DAY_MUSIC, session.getSounds().getMusicTime());
        }
    }

    private boolean isNight(Vector3f p) {
        for (Level.Marker m : nights) {
            Vector3f d = p.subtract(m.position());
            if (Math.abs(d.x) < m.number("width", 10) / 2 && Math.abs(d.z) < m.number("depth", 10) / 2 && d.y > -4 && d.y < m.number("height", 10)) {
                return true;
            }
        }
        return false;
    }

    /** Sun and sky go from a white noon to a red dusk, and the lakes of light go with them. */
    private void shine(Vector3f direction) {
        low = FastMath.clamp((.87f + direction.y) / .6f, 0, 1);
        ColorRGBA light = mix(NOON, AFTERNOON, EVENING, low);
        daylight.setSun(direction, light);
        daylight.setSkyColors(mix(ZENITH[0], ZENITH[1], ZENITH[2], low), mix(HORIZON[0], HORIZON[1], HORIZON[2], low), new ColorRGBA(.62f, .40f, .22f, 1));
        if (daylight.getShadows() != null) {
            daylight.getShadows().getRenderer().setShadowIntensity(FastMath.interpolateLinear(night, PALE, BLACK));
        }
        ColorRGBA tint = mix(new ColorRGBA(1, 1, 1, 1), new ColorRGBA(1, .90f, .80f, 1), new ColorRGBA(1, .70f, .52f, 1), low);
        if (props != null) {
            props.material("Light").setColor("Tint", tint);
            props.material("Plaster").setColor("Tint", tint);
        }
    }

    private static ColorRGBA mix(ColorRGBA a, ColorRGBA b, ColorRGBA c, float t) {
        ColorRGBA out = new ColorRGBA();
        return t < .5f ? out.interpolateLocal(a, b, t * 2) : out.interpolateLocal(b, c, t * 2 - 1);
    }

    @Override
    public boolean isRiding(Session session) {
        return regatta != null && regatta.isRidden();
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
        if (props == null) {
            props = new Props(session.getAssets());
        }
        findLamps(session);
        String light = m.text("light", SUN);
        switch (m.kind()) {
            case "caster" -> {
                Caster caster = new Caster(m.node());
                getCasters(light).add(caster);
                if (Kite.isOne(m)) {
                    Kite kite = new Kite(m, caster);
                    kites.add(kite);
                    if (m.number("hook", 0) > 0) {
                        Hook hook = kite.addHook(m.number("hook", 0));
                        session.getLevel().getHooks().add(hook);
                        session.add(new HookView(session, hook));
                    }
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
                return new Hourglass(this, m, courses.get(light));
            }
            case "cat" -> {
                return new ShadeCat(this, session, m);
            }
            case "scarab" -> {
                MirrorScarab scarab = new MirrorScarab(this, session, m);
                scarabs.add(scarab);
                return scarab;
            }
            case "captive" -> {
                return new Captive(this, session, m);
            }
            case "glider" -> {
                for (Level.Marker s : session.getLevel().getMarkers()) {
                    if (s.kind().equals("sandsea")) {
                        seaCenter = s.position();
                        sea = new SandSea(s);
                    }
                }
                session.getScene().attachChild(sea.build(props.material("Ground")));
                regatta = new Regatta(this, session, m, sea);
                return regatta;
            }
            default -> {
            }
        }
        return null;
    }

    @Override
    public void start(Session session) {
        if (props == null) {
            props = new Props(session.getAssets());
        }
        findLamps(session);
        for (Level.Marker m : session.getLevel().getMarkers()) {
            if (m.kind().equals("screen")) {
                String light = m.text("light", SUN);
                ShadowScreen screen = new ShadowScreen(m.position(), m.rotation(), m.number("width", 10), m.number("height", 10),
                        m.number("rise", 0), m.number("sink", .6f), courses.get(light).getLight(), getCasters(light), session.getLevel().getWorld());
                screens.add(screen);
                ShadowView view = new ShadowView(props, screen);
                views.add(view);
                session.getScene().attachChild(view.getNode());
            } else if (m.kind().equals("lamp")) {
                addLamp(session, m);
            } else if (m.kind().equals("night")) {
                nights.add(m);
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
        session.getSounds().music(DUSK_MUSIC, 0);              // loads it now and not in the middle of a game
        session.getSounds().music(DAY_MUSIC, 0);
    }

    private void addLamp(Session session, Level.Marker m) {
        String id = m.text("id", "lamp");
        PointLight light = new PointLight(m.position(), LAMPLIGHT, m.number("radius", 26));
        Node model = props.load("Lamp");
        model.setShadowMode(RenderQueue.ShadowMode.Off);
        session.getScene().addLight(light);
        session.getScene().attachChild(model);
        lampLights.put(id, light);
        lampModels.put(id, model);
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
        if (sea != null) {
            sea.step(dt);
            regatta.sail(session, dt);
        }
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
            boolean changed = !Integer.valueOf(version).equals(seen.put(screen, version));
            if (windy.contains(screen.getLight())) {
                boolean reached = false;
                for (Kite k : kites) {
                    reached |= getCasters(SUN).contains(k.getCaster()) == (screen.getLight() == getCourse(SUN).getLight())
                            && screen.mayBeReached(k.getCaster());
                }
                changed |= reached || blown.contains(screen);  // once more after it left, to take the shadow away
                if (reached) {
                    blown.add(screen);
                } else {
                    blown.remove(screen);
                }
            }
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
        if (regatta != null && regatta.isRidden()) {
            return;
        }
        float deep = lake == null ? 0 : -lake.height(p);
        if (lake == null && sea != null && sea.depth(p.x, p.z) > 0 && p.y < sea.height(p.x, p.z) + .1f) {
            deep = Math.max(.13f, sea.height(p.x, p.z) - p.y);
        }
        if (lake == null && deep == 0) {
            sinking = false;
            standing = player.isGrounded() && session.isPlaying() && held == null ? standing + dt : 0;
            if (standing > SAFE_AFTER && !onShadow(player, p)) {
                safe.set(p);
                safeYaw = player.getFacing();
            }
            return;
        }
        if (deep < .12f) {
            return;
        }
        if (!sinking) {
            sunk = 0;
            sinking = true;
            session.getSounds().play(Sounds.Id.SPLASH, p, .5f, .05f);
            session.getEffects().dust(p.add(0, .2f, 0), 14, 1.8f, SAND);
        }
        Vector3f v = player.getVelocity();
        v.set(v.x * .86f, -2.6f, v.z * .86f);
        sunk += dt;
        if (deep > 1.3f || sunk > .7f) {
            sinking = false;
            player.place(safe, safeYaw);
            session.getEffects().dust(safe.add(0, .3f, 0), 16, 1.8f, SAND);
        }
    }

    /** Solid shadows come and go, so they are no place to wake up on. */
    private boolean onShadow(PlayerBody player, Vector3f p) {
        for (ShadowScreen s : screens) {
            if (s.isSolid(player.getGround())) {
                return true;
            }
        }
        return regatta != null && sea.depth(p.x, p.z) > -1;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        views.forEach(ShadowView::update);
        night = FastMath.clamp(night + (isNight(session.getPlayer().getPosition()) ? tpf : -tpf) * 1.2f, 0, 1);
        playMusic(session, tpf);
        kites.forEach(k -> k.show(alpha));
        Vector3f direction = new Vector3f().interpolateLocal(shownBefore, shownNow, alpha).normalizeLocal();
        if (daylight != null) {
            shine(direction);
        } else if (sunlight != null) {
            sunlight.setDirection(direction);
        }
        lampLights.forEach((id, light) -> {
            Vector3f at = getCourse(id).getLight().get();
            light.setPosition(at);
            lampModels.get(id).setLocalTranslation(at);
        });
        Vector3f eye = session.getCamera().getLocation();
        farThings.update(session, eye);
        if (sea != null && sea.depth(eye.x, eye.z) > -SEA_SEEN_FROM) {
            sea.show((1 - alpha) * Session.STEP);
        }
    }

    /**
     * Script words: "turn 0.6" holds the nearest dial and turns it there; "await 0.6" waits for the light to get there;
     * "place x y z" puts him somewhere; "race" sails the glider through the next gate.
     */
    @Override
    public boolean follow(Session session, String[] words, InputFrame in) {
        float to = words.length > 1 ? Float.parseFloat(words[1]) : 0;
        switch (words[0]) {
            case "race" -> {                                   // sails on to the next gate
                Vector3f gate = regatta.getNextGate();
                if (regatta.isDone(session) || racedTo != null && racedTo != gate) {
                    racedTo = null;
                    return true;
                }
                racedTo = gate;
                if (regatta.isRidden()) {
                    Vector3f way = gate.subtract(regatta.getPosition());
                    in.moveX = FastMath.clamp(-3 * FastMath.normalize(FastMath.atan2(way.x, way.z) - regatta.getYaw(), -FastMath.PI, FastMath.PI), -1, 1);
                }
                return false;
            }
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

    Props getProps() {
        return props;
    }

    Vector3f getSeaCenter() {
        return seaCenter;
    }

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

    /** How many eyes of a group are content now. */
    int countContent(String group) {
        return (int) eyes.getOrDefault(group, List.of()).stream().filter(ShadeEye::isContent).count();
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
