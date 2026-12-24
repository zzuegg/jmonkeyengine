package monkeykart.app;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import monkeykart.race.Kart;
import monkeykart.race.Race;
import monkeykart.race.RaceEvent;
import monkeykart.track.Track;
import monkeykart.view.Driver;
import monkeykart.view.RaceView;
import org.jmonkeyengine.games.shared.world.PictureSettings;

/** What happens behind the menus: a race of the computer, or a driver to look at. */
final class Backdrop {

    private static final float SHOT_TIME = 7f;
    private static final float SHOW_EVERY = 5.5f;

    private final Application app;
    private final Track track;
    private final TrackScene scene;
    private final Random random = new Random();
    private Race race;
    private RaceView view;
    /** The driver to look at, or null during a race. */
    private Driver driver;
    /** Whether the best three of a cup are shown. */
    private boolean podium;
    /** Turns in front of the winner, otherwise null. */
    private Spatial trophy;
    private float time;
    private float sinceShow;
    private int shot;
    private Kart star;
    private final Vector3f eye = new Vector3f();
    private final Vector3f forward = new Vector3f();
    private boolean drawn;

    Backdrop(Application app, Track track, PictureSettings picture) {
        this.app = app;
        this.track = track;
        scene = new TrackScene(app, track, picture);
        scene.show(((SimpleApplication) app).getRootNode());
    }

    void setPicture(PictureSettings picture) {
        scene.setPicture(picture);
    }

    void dispose() {
        scene.hide();
    }

    private void replace(Race next, List<Driver> drivers) {
        if (trophy != null) {
            trophy.removeFromParent();
            trophy = null;
        }
        if (view != null) {
            view.node().removeFromParent();
        }
        race = next;
        view = new RaceView(app.getAssetManager(), race, drivers);
        view.showGround(scene.view());
        scene.node().attachChild(view.node());
        time = 0f;
        shot = 0;
    }

    void showRace() {
        if (race != null && driver == null) {
            return;
        }
        driver = null;
        podium = false;
        Race next = new Race(track, random.nextLong());
        List<Driver> drivers = new ArrayList<>(List.of(Driver.values()));
        java.util.Collections.shuffle(drivers, random);
        drivers.remove(0);
        for (Driver each : drivers) {
            next.addComputer(next.addKart(each.stats, each.ability), 0.4f + 0.6f * random.nextFloat());
        }
        // Spreads the field out before the first picture.
        while (next.clock() < 12f) {
            next.step();
        }
        next.clearEvents();
        replace(next, drivers);
        star = race.standings().get(3);
    }

    void showDriver(Driver chosen) {
        if (driver == chosen && !podium) {
            return;
        }
        driver = chosen;
        podium = false;
        Race next = new Race(track, 1L, false);
        star = next.addKart(chosen.stats, chosen.ability);
        while (next.clock() < 0.5f) {
            next.step();
        }
        next.clearEvents();
        replace(next, List.of(chosen));
        sinceShow = SHOW_EVERY - 1.2f;
    }

    /** Shows the best three of a cup around the trophy. @param best the winner first */
    void showPodium(List<Driver> best) {
        driver = best.get(0);
        podium = true;
        Race next = new Race(track, 1L, false);
        float middle = next.track().gridDistance(0);
        for (int i = 0; i < 3; i++) {
            Kart kart = next.addKart(best.get(i).stats, best.get(i).ability);
            next.moveTo(kart, middle - (i == 0 ? 0f : 1.6f + 0.7f * i), i == 0 ? 0f : i == 1 ? -3.1f : 3.1f);
            kart.velocity.zero();
            if (i == 0) {
                star = kart;
            }
        }
        while (next.clock() < 0.5f) {
            next.step();
        }
        next.clearEvents();
        replace(next, best.subList(0, 3));
        sinceShow = SHOW_EVERY - 2f;

        trophy = view.load("Models/Items/Trophy.glb");
        Vector3f front = star.forward(new Vector3f());
        trophy.setLocalTranslation(star.position.add(front.mult(2f)).addLocal(front.z * 1.75f, 0f, -front.x * 1.75f));
        scene.node().attachChild(trophy);
    }

    void update(float tpf) {
        if (race == null) {
            return;
        }
        if (drawn) {
            scene.light();
        }
        view.surround(tpf, scene.eyes());
        time += tpf;
        if (trophy != null) {
            trophy.rotate(0f, tpf * 0.7f, 0f);
        }
        if (driver != null) {
            perform(tpf);
        }
        float progress = race.update(tpf);
        for (RaceEvent event : race.events()) {
            view.handle(event);
        }
        race.clearEvents();
        scene.update(tpf, race.stage(), race.openRoads());
        scene.view().updateBridges(tpf, race.openRoads(), race.usedRoads());
        view.update(tpf, progress * Race.STEP, progress * Race.STEP);
        if (driver == null) {
            film(tpf);
        } else {
            turnAround();
        }
    }

    void drawn() {
        drawn = true;
    }

    /** Lets the driver show the ability from time to time. */
    private void perform(float tpf) {
        sinceShow += tpf;
        if (sinceShow < SHOW_EVERY) {
            return;
        }
        sinceShow = 0f;
        if (star.ability.height() > 0f) {
            star.lantern = 1f;
            race.useAbility(star);
        } else {
            // The others need a rival, or would drive off.
            view.handle(new RaceEvent(RaceEvent.Type.ABILITY_USED, star, null, star.position, 0f, false));
        }
    }

    private void turnAround() {
        Camera camera = app.getCamera();
        float angle = star.yaw + (podium ? 0.15f : 0.55f) + (podium ? 0.3f : 0.5f) * FastMath.sin(time * 0.35f);
        Vector3f middle = star.position.add(0f, 0.75f, 0f);
        float distance = podium ? 12f : 6.6f;
        eye.set(FastMath.sin(angle) * distance, podium ? 2.2f : 0.75f, FastMath.cos(angle) * distance).addLocal(middle);
        // Puts the kart beside the menu, which covers the left part of the screen.
        Vector3f right = new Vector3f(middle).subtractLocal(eye).normalizeLocal().crossLocal(Vector3f.UNIT_Y);
        float shift = 0.62f * camera.getWidth() / camera.getHeight();
        middle.subtractLocal(right.multLocal(shift * (podium ? 2.9f : 2.1f)));
        camera.setFov(42f);
        camera.setLocation(eye);
        camera.lookAt(middle, Vector3f.UNIT_Y);
    }

    /** Cuts between cameras like on television. */
    private void film(float tpf) {
        Camera camera = app.getCamera();
        int wanted = (int) (time / SHOT_TIME);
        Vector3f position = view.position(star);
        boolean cut = wanted != shot || time <= tpf;
        if (cut) {
            shot = wanted;
            star = race.standings().get(random.nextInt(5));
            position = view.position(star);
            if (shot % 3 == 0) {
                // Beside the road, where the kart will pass.
                float ahead = track.wrap(track.mainDistance(star.place.distance) + 62f);
                float side = track.curvature(ahead) > 0f ? -1f : 1f;
                track.point(ahead, side * (track.barrier(ahead) - 1f), eye);
                eye.y += 2.2f;
            }
        }
        star.forward(forward);
        Vector3f focus = position.add(0f, 0.8f, 0f);
        switch (shot % 3) {
            case 0:
                camera.setFov(38f);
                break;
            case 1:
                eye.set(position).addLocal(forward.x * 5.5f - forward.z * 1.8f, 1.5f, forward.z * 5.5f + forward.x * 1.8f);
                camera.setFov(50f);
                break;
            default:
                eye.set(position).addLocal(-forward.x * 10f + forward.z * 6f, 6f, -forward.z * 10f - forward.x * 6f);
                camera.setFov(55f);
                break;
        }
        camera.setLocation(eye);
        camera.lookAt(focus, Vector3f.UNIT_Y);
    }
}
