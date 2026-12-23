package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.light.PointLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Puppet;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.jmonkeyengine.games.shared.world.FogBankFilter;

/** The beginning of the game: the evening on which the lanterns were lost. */
public final class Prologue extends Story {

    private static final Vector3f SQUARE = new Vector3f(0, 0, 6.2f);
    private static final Vector3f JAIME = new Vector3f(3.4f, 0, 3.6f);
    private static final int LANTERNS = 90;
    /** The festival has been going on for a while. */
    private static final float ALREADY = 17;
    private static final float BARON_COMES = 16.5f;
    private static final float SCATTER = 26.5f;
    private static final float FOG = 27.5f;
    private static final float FOG_TAKES = 8;
    private static final float REACH = 125;

    private LightField.Light glow;
    private SkyLanterns sky;
    private Puppet baron;
    private boolean lost;

    public Prologue() {
        super(new Shot(8.5f, new Vector3f(0, 4, 31), new Vector3f(0, 8, 27), new Vector3f(0, 16, -14), new Vector3f(0, 9, -20),
                        "Every year the Lantern Isles light 90 sky lanterns."),
                new Shot(8, new Vector3f(24.6f, 2.6f, -32.8f), new Vector3f(26.2f, 2.1f, -32), new Vector3f(29.8f, 1.3f, -37.4f), new Vector3f(29.6f, 1.3f, -37.4f),
                        "They keep the Hush away, the fog that sends everyone to sleep."),
                new Shot(9.5f, new Vector3f(-1.9f, 1.2f, 10.4f), new Vector3f(-1.0f, 1.4f, 9.6f), new Vector3f(0, 1.35f, 6), new Vector3f(.1f, 1.5f, 6),
                        "But Baron Mandrill wanted the lanterns for a show that never ends."),
                new Shot(10, new Vector3f(-4, 12, 30), new Vector3f(-9, 19, 38), new Vector3f(0, 10, -14), new Vector3f(0, 6, -20),
                        "He took them, and he lost them. Now they lie all over the islands."),
                new Shot(8.5f, new Vector3f(-2.2f, .9f, 9.9f), new Vector3f(-1.2f, 1.0f, 8.7f), SQUARE.add(.3f, .9f, 0), SQUARE.add(.15f, .75f, 0),
                        "Only Jaime is still awake. Somebody has to bring the lanterns home."));
    }

    @Override
    void start(Session session, LightField field, List<Musician> band) {
        glow = field.add(SQUARE, REACH);
        glow.reach = REACH;
        session.getPlayer().place(JAIME, .5f);
        baron = new Puppet(session.getAssets(), session.getCamera(), "BaronMandrill");
        baron.getModel().setLocalTranslation(SQUARE.add(0, -50, 0));
        baron.getModel().setLocalRotation(new Quaternion().fromAngleAxis(-.25f, Vector3f.UNIT_Y));
        session.getScene().attachChild(baron.getModel());
        session.getScene().addLight(new PointLight(SQUARE.add(-1.5f, 2.6f, 5), new ColorRGBA(22, 13, 6.5f, 1), 12));
        session.getScene().addLight(new PointLight(new Vector3f(25.6f, 3.8f, -31.4f), new ColorRGBA(20, 12, 6, 1), 13));
        sky = new SkyLanterns(session.getAssets(), LANTERNS);
        session.getScene().attachChild(sky.getGeometry());
        sky.step(ALREADY, 0);
    }

    @Override
    void step(Session session, float dt) {
        float before = time;
        time += dt;
        if (before < BARON_COMES && time >= BARON_COMES) {
            baron.getModel().setLocalTranslation(SQUARE);
            baron.playFirst(.2f, "Laugh");
        } else if (before < BARON_COMES + 4.5f && time >= BARON_COMES + 4.5f) {
            baron.playFirst(.25f, "TipHat");
        } else if (baron.isFinished()) {
            baron.play("Idle", .3f);
        }
        if (time > SCATTER) {
            if (!lost) {
                lost = true;
                baron.getModel().removeFromParent();
                session.getPlayer().place(SQUARE, -.35f);
                session.getSounds().play(Sounds.Id.GUST, SQUARE, 1, 0);
            }
            glow.reach = glow.wanted = REACH * (1 - FastMath.saturate((time - FOG) / FOG_TAKES));
        }
        sky.step(ALREADY + time, Math.max(0, time - SCATTER));
    }

    @Override
    void show(DaylightState daylight, FogBankFilter fog) {
        // it stays evening
    }
}
