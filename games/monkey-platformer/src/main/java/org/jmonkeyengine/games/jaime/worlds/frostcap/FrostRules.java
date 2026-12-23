package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.asset.AssetManager;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.world.DaylightState;

/**
 * Frostcap Springs: a snowball grows as it rolls over fresh snow, and melts where it is warm. Its size opens and closes
 * ways: it plugs steam holes, breaks ice, carries Jaime over boiling water and swallows smaller ones.
 */
public final class FrostRules extends WorldRules {

    /** The way that sunlight travels. */
    static final Vector3f SUN = new Vector3f(-.62f, -.46f, -.38f).normalizeLocal();

    private static final Vector3f PEAK = new Vector3f(0, 38, -62);
    private static final int MOST_BALLS = 6;                    // that he made himself
    private static final float BIGGER = 1.12f;                  // how much bigger a ball must be to swallow another one
    private static final int LESSONS = 3;                       // how often the screen says how to make a snowball

    private final boolean test;
    private final List<Snowball> balls = new ArrayList<>();
    private final List<Snowball> own = new ArrayList<>();       // that he made, the oldest first
    private final List<Zone> bare = new ArrayList<>();
    private final List<Zone> warm = new ArrayList<>();
    private final List<Vent> vents = new ArrayList<>();
    private final List<Kettle> kettles = new ArrayList<>();
    private final List<Ice> ices = new ArrayList<>();
    private final List<SnowMonkey> monkeys = new ArrayList<>();
    private final List<Porcupine> porcupines = new ArrayList<>();
    private final List<FrostImp> imps = new ArrayList<>();
    private final Set<CollisionMesh> built = new HashSet<>();   // solid things without snow on them
    private final Vector3f safePlace = new Vector3f();
    private final Vector3f lastPlace = new Vector3f();
    private final FrostWords words = new FrostWords(this);
    private SnowCover cover;
    private TestTracks tracks;
    private PlayerBody player;
    private Snowball held;
    private int stoodFor;
    private int scooped;
    private float far;
    private TrayRace race;
    private Zone shelter;
    private final Vector3f lastTread = new Vector3f();
    private boolean left;

    /** @param test true for the grey test level */
    public FrostRules(boolean test) {
        this.test = test;
    }

    @Override
    public Node scene(AssetManager assets) {
        return test ? new TestLevel(assets).build() : null;
    }

    @Override
    public String music() {
        return test ? super.music() : "Sounds/FrostcapSprings.ogg";
    }

    /** A bright winter morning: the sun is low, and the shadows on the snow are blue. */
    @Override
    public void light(DaylightState daylight) {
        daylight.setSun(SUN, new ColorRGBA(4.1f, 3.5f, 2.75f, 1));
        daylight.setSkyColors(new ColorRGBA(.13f, .30f, .66f, 1), new ColorRGBA(.80f, .78f, .84f, 1), new ColorRGBA(.12f, .26f, .38f, 1));
        daylight.setClouds(new ColorRGBA(1.25f, 1.14f, 1.08f, 1), new ColorRGBA(.44f, .52f, .70f, 1), .42f);
        daylight.setSeaColors(new ColorRGBA(.10f, .38f, .46f, 1), new ColorRGBA(.012f, .06f, .12f, 1), new ColorRGBA(.9f, .85f, .8f, 1));
        daylight.setShadeColor(new ColorRGBA(.80f, .92f, 1.18f, 1));
        daylight.setExposure(-.3f);
    }

    @Override
    public Entity create(Session session, Level.Marker m) {
        if (cover == null) {
            cover = new SnowCover(session.getScene());
        }
        player = session.getPlayer();
        switch (m.kind()) {
            case "bare" -> bare.add(Zone.of(m));
            case "warm" -> warm.add(Zone.of(m));
            case "vent" -> {
                Vent vent = new Vent(session, this, m);
                vents.add(vent);
                return vent;
            }
            case "kettle" -> {
                Kettle kettle = new Kettle(session, m);
                kettles.add(kettle);
                return kettle;
            }
            case "ice" -> {
                Ice ice = new Ice(session, this, m);
                ices.add(ice);
                return ice;
            }
            case "snowball" -> {
                return addBall(session, m.position().add(0, m.number("radius", .8f), 0), m.number("radius", .8f));
            }
            case "imp" -> {
                FrostImp imp = new FrostImp(session, this, m);
                imps.add(imp);
                return imp;
            }
            case "porcupine" -> {
                Porcupine porcupine = new Porcupine(session, this, m);
                porcupines.add(porcupine);
                return porcupine;
            }
            case "horn" -> {
                return new Horn(session, m);
            }
            case "tray" -> {
                race = new TrayRace(session, this, m);
                return race;
            }
            case "roof" -> shelter = Zone.of(m);
            default -> {
            }
        }
        return null;
    }

    @Override
    public void start(Session session) {
        if (cover == null) {
            cover = new SnowCover(session.getScene());
        }
        player = session.getPlayer();
        safePlace.set(player.getPosition());
        if (test) {
            tracks = new TestTracks(session.getAssets());
            session.getScene().attachChild(tracks.getGeometry());
        } else {
            session.getSounds().loop("wind", PEAK, .5f, 14);
            kettles.forEach(k -> session.getSounds().loop("river", k.getPlace(), .35f, 9));
            session.getScene().attachChild(new Snowfall(session.getAssets(), shelter).getGeometry());
            session.getScene().depthFirstTraversal(s -> {
                if (s instanceof Geometry g && "Snowfield".equals(g.getMaterial().getMaterialDef().getName())) {
                    g.getMaterial().setTexture("Tracks", cover.getPicture());
                    g.getMaterial().setVector4("TracksArea", cover.getArea());
                }
            });
        }
    }

    // --- what he does with his hands ---------------------------------------------------------------------

    @Override
    public void step(Session session, float dt) {
        cover.step(dt);
        imps.removeIf(FrostImp::isRemoved);
        rememberSafePlace();
        InputFrame in = session.getInput();
        vents.forEach(v -> v.measure(vents));
        meet(session);
        for (Snowball b : balls) {
            if (b.isPushed() && in.jump) {
                in.jump = false;
                b.startClimb(session);
                break;
            }
        }
        if (race != null) {
            race.steer(session, dt);
            if (race.isRunning()) {
                return;
            }
        }
        tread();
        if (held != null) {
            useHeld(session, in);
        } else if (session.isPlaying() && player.isGrounded() && player.getMove() == Move.GROUND && player.getSize() == 1 && (race == null || !race.isOffered())) {
            offerSnow(session);
        }
    }

    /** His feet leave traces in the snow, left and right. */
    private void tread() {
        Vector3f p = player.getPosition();
        if (player.isGrounded() && player.getMove() == Move.GROUND && lastTread.distanceSquared(p) > .55f * .55f) {
            float a = player.getFacing();
            float side = (left ? .16f : -.16f) * player.getSize();
            cover.tread(p.x + FastMath.cos(a) * side, p.z - FastMath.sin(a) * side);
            left = !left;
            lastTread.set(p);
        }
    }

    private void useHeld(Session session, InputFrame in) {
        Move move = player.getMove();
        if (held.isRemoved()) {
            held = null;
            return;
        }
        if (!session.isPlaying() || move == Move.HURT || in.ability || in.crouch && !player.isGrounded()) {
            held.letGo(session, 0);
            held = null;
            return;
        }
        if (in.attack) {
            in.attack = false;
            held.throwAway(session);
            held = null;
            return;
        }
        Snowball body = findBody();
        if (body != null) {
            session.offer("Put it on top", null);
        }
        if (in.interact) {
            in.interact = false;
            if (body != null) {
                Snowball head = held;
                held = null;
                SnowMonkey monkey = new SnowMonkey(session, this, body, head);
                monkeys.add(monkey);
                session.add(monkey);
            } else {
                held.letGo(session, 0);
                held = null;
            }
            return;
        }
        in.crouch = in.crouchHeld = false;
    }

    /** The big ball next to him that could be the body of a snow monkey. */
    private Snowball findBody() {
        for (Snowball b : balls) {
            if (b != held && b.getState() == Snowball.State.FREE && b.getRadius() >= SnowMonkey.BODY && b.isGrounded() && b.getVelocity().length() < 1.5f
                    && gap(b) < 1 && Math.abs(b.getPosition().y - b.getRadius() - player.getPosition().y) < .6f) {
                return b;
            }
        }
        return null;
    }

    private float gap(Snowball b) {
        float dx = b.getPosition().x - player.getPosition().x;
        float dz = b.getPosition().z - player.getPosition().z;
        return FastMath.sqrt(dx * dx + dz * dz) - b.getRadius();
    }

    private void offerSnow(Session session) {
        for (SnowMonkey m : monkeys) {
            if (m.isInReach(player)) {
                session.offer("Throw me!", () -> m.lift(session));
                return;
            }
        }
        for (Snowball b : balls) {
            if (b.getState() == Snowball.State.FREE && b.getRadius() <= Snowball.CARRY && gap(b) < .8f
                    && Math.abs(b.getPosition().y - player.getPosition().y) < 1) {
                session.offer("Lift the snowball", () -> take(session, b));
                return;
            }
        }
        Vector3f p = player.getPosition();
        if (isSnow(p, player.getGroundNormal(), player.getGround()) && hasSnow(p)
                && balls.stream().noneMatch(b -> b.isRidden() || b.getRadius() < SnowMonkey.BODY && gap(b) < .6f)) {
            Runnable scoop = () -> {
                scooped++;
                cover.take(p.x, p.z, .6f);
                track(p.x, p.y, p.z, .5f);
                Snowball b = addBall(session, p.add(0, 1.4f, 0), Snowball.NEW);
                own.add(b);
                session.add(b);
                if (own.size() > MOST_BALLS) {
                    own.stream().filter(o -> o.getState() == Snowball.State.FREE && !o.isRidden()).findFirst().ifPresent(o -> o.burst(session));
                }
                take(session, b);
                session.getEffects().dust(p, 8, 1.4f, Snowball.POWDER);
            };
            // the words are only there until he knows it, or while he stands still
            session.offer(scooped < LESSONS ? "Make a snowball" : null, scoop);
        }
    }

    /** True if there is snow in reach of his hands. */
    private boolean hasSnow(Vector3f p) {
        for (int i = 0; i < 8; i++) {
            float a = i * FastMath.TWO_PI / 8;
            if (cover.getDepth(p.x + FastMath.sin(a) * .9f, p.z + FastMath.cos(a) * .9f) > .3f) {
                return true;
            }
        }
        return false;
    }

    private void take(Session session, Snowball b) {
        b.pickUp(session);
        held = b;
    }

    @Override
    public boolean isCarrying() {
        return held != null;
    }

    /** Further back behind something big. */
    @Override
    public float getCameraDistance() {
        return far;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float wanted = 0;
        for (Snowball b : balls) {
            if (b.isPushed() || b.isRidden()) {
                wanted = Math.max(0, b.getRadius() - .4f) * (b.isPushed() ? 2.6f : 1.9f);
            }
        }
        far += (wanted - far) * (1 - (float) Math.exp(-2 * tpf));
        if (tracks != null) {
            tracks.update();
        }
        cover.show(player.getPosition().x, player.getPosition().z);
    }

    // --- snow and warmth ----------------------------------------------------------------------------------

    SnowCover getCover() {
        return cover;
    }

    void track(float x, float y, float z, float radius) {
        if (tracks != null) {
            tracks.add(x, y, z, radius);
        }
    }

    /** True if there can be snow on the ground at a place. */
    boolean isSnow(Vector3f p, Vector3f normal, CollisionMesh mesh) {
        if (normal.y < .75f || mesh == null || built.contains(mesh) || balls.stream().anyMatch(b -> b.isGround(mesh))) {
            return false;
        }
        for (Zone z : bare) {
            if (z.contains(p)) {
                return false;
            }
        }
        for (Zone z : warm) {
            if (z.contains(p)) {
                return false;
            }
        }
        return true;
    }

    /** How fast snow melts at a place, in metres of radius per second. */
    float getHeat(Vector3f p) {
        float heat = 0;
        for (Zone z : warm) {
            if (z.contains(p)) {
                heat = Math.max(heat, z.heat());
            }
        }
        for (Porcupine q : porcupines) {
            heat = Math.max(heat, q.getHeat(p));
        }
        return heat;
    }

    /** Something solid that never has snow on it. */
    void addBuilt(CollisionMesh mesh) {
        built.add(mesh);
    }

    boolean isAfloat(Snowball ball) {
        Kettle k = kettle(ball.getPosition());
        return k != null && ball.getPosition().y - ball.getRadius() * .9f < k.getSurface();
    }

    float getSeething(Vector3f p) {
        Kettle k = kettle(p);
        return k == null ? 0 : k.getHeat();
    }

    /** How far below the surface a place is. */
    float getWaterDepth(Vector3f p) {
        Kettle k = kettle(p);
        return k == null ? 0 : k.getSurface() - p.y;
    }

    private Kettle kettle(Vector3f p) {
        for (Kettle k : kettles) {
            if (k.covers(p)) {
                return k;
            }
        }
        return null;
    }

    // --- balls ----------------------------------------------------------------------------------------------

    /** Makes a ball that still has to be added to the session. */
    Snowball addBall(Session session, Vector3f middle, float radius) {
        Snowball b = new Snowball(session, this, middle, radius);
        balls.add(b);
        return b;
    }

    void forget(Snowball ball) {
        balls.remove(ball);
        own.remove(ball);
        if (held == ball) {
            held = null;
        }
    }

    void forget(SnowMonkey monkey) {
        monkeys.remove(monkey);
    }

    boolean isStandingOn(Snowball ball) {
        return player.isGrounded() && ball.isGround(player.getGround());
    }

    /** Two balls that touch: a bigger one swallows a smaller one. */
    private void meet(Session session) {
        for (int i = 0; i < balls.size(); i++) {
            for (int j = 0; j < i; j++) {
                Snowball a = balls.get(i);
                Snowball b = balls.get(j);
                if (a.getState() != Snowball.State.FREE || b.getState() != Snowball.State.FREE) {
                    continue;
                }
                float reach = a.getRadius() + b.getRadius() + .06f;
                if (a.getPosition().distanceSquared(b.getPosition()) > reach * reach) {
                    continue;
                }
                Snowball big = a.getRadius() > b.getRadius() ? a : b;
                Snowball small = big == a ? b : a;
                if (big.getRadius() > small.getRadius() * BIGGER && !small.isRidden()) {
                    big.swallow(session, small);
                    return;                                     // the list has changed; the rest waits for the next step
                }
                // equals pass on their speed
                Vector3f way = big.getPosition().subtract(small.getPosition()).normalizeLocal();
                float closing = small.getVelocity().subtract(big.getVelocity()).dot(way);
                if (closing > .3f) {
                    big.getVelocity().addLocal(way.mult(closing * .8f));
                    small.getVelocity().subtractLocal(way.mult(closing * .8f));
                }
            }
        }
    }

    /**
     * A ball touches something solid.
     *
     * @param speed how fast it runs into it
     * @return true if that is gone now, so that the ball goes on
     */
    boolean bump(Session session, Snowball ball, CollisionMesh mesh, Vector3f normal, float speed) {
        for (Ice ice : ices) {
            if (ice.is(mesh)) {
                return ice.bump(session, ball, normal, speed);
            }
        }
        return false;
    }

    /** Everything near a ball after it moved. */
    void touch(Session session, Snowball ball, float dt) {
        for (Vent v : vents) {
            v.touch(session, ball, dt);
        }
        for (Porcupine p : porcupines) {
            p.touch(session, ball);
        }
        for (FrostImp imp : imps) {
            imp.touch(session, ball);
        }
        if (ball.getPosition().y < session.getLevel().getKillHeight() && !ball.isRemoved()) {
            ball.discard(session);
        }
    }

    List<Snowball> getBalls() {
        return balls;
    }

    Snowball getHeld() {
        return held;
    }

    TrayRace getRace() {
        return race;
    }

    List<Vent> getVents() {
        return vents;
    }

    List<Ice> getIces() {
        return ices;
    }

    List<FrostImp> getImps() {
        return imps;
    }

    List<Porcupine> getPorcupines() {
        return porcupines;
    }

    List<SnowMonkey> getMonkeys() {
        return monkeys;
    }

    // --- boiling water ----------------------------------------------------------------------------------------

    private void rememberSafePlace() {
        Vector3f p = player.getPosition();
        boolean still = player.isGrounded() && balls.stream().noneMatch(b -> b.isGround(player.getGround()) || b.isRidden());
        if (still && kettle(p) == null) {
            // where he was a moment ago, because the last step is often at the very edge
            if (stoodFor % 15 == 0) {
                safePlace.set(stoodFor == 0 ? p : lastPlace);
                lastPlace.set(p);
            }
            stoodFor++;
        } else {
            stoodFor = 0;
        }
    }

    /** He fell into boiling water: that hurts, and he jumps out to the last place where he stood safely. */
    void scald(Session session, float surface) {
        Vector3f p = player.getPosition();
        player.hurt(p);
        if (!session.isPlaying()) {
            return;
        }
        p.y = surface;
        float dx = safePlace.x - p.x;
        float dz = safePlace.z - p.z;
        float distance = FastMath.sqrt(dx * dx + dz * dz);
        float seconds = FastMath.clamp(distance / 14, .9f, 1.8f);
        player.throwAt(new Vector3f(dx / seconds, 16 * seconds + Math.max(0, safePlace.y - surface) / seconds, dz / seconds));
        session.getSounds().play(Sounds.Id.SIZZLE, p, .8f, .08f);
        session.getEffects().dust(p, 18, 2.6f, new ColorRGBA(1, 1, 1, .7f));
    }

    @Override
    public boolean follow(Session session, String[] w, InputFrame in) {
        return words.follow(session, w, in);
    }

    @Override
    public float patience(String word) {
        return FrostWords.patience(word);
    }
}
