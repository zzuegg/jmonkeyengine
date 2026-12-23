package org.jmonkeyengine.games.jaime;

import com.jme3.asset.AssetManager;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.system.JmeSystem;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;

/** Plays a level by a script, without graphics and sound and as fast as the computer can. */
public final class HeadlessRun {

    private static final AssetManager ASSETS = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());

    private final Session session;
    private final List<String> messages = new ArrayList<>();
    private int steps;

    /** With all abilities. */
    public HeadlessRun(String levelName) {
        this(levelName, Progress.withAllAbilities());
    }

    public HeadlessRun(String levelName, Progress progress) {
        this(levelName, WorldRules.of(levelName), progress);
    }

    public HeadlessRun(String levelName, WorldRules rules, Progress progress) {
        Camera camera = new Camera(640, 360);
        Node scene = rules.scene(ASSETS);
        if (scene == null) {
            scene = IslandScenery.load(ASSETS, levelName, Quality.LOW, camera);
        }
        Session.Messages reader = new Session.Messages() {
            @Override
            public void lantern(String title) {
                // nobody reads it
            }

            @Override
            public void hint(String text) {
                messages.add(text);
            }

            @Override
            public void ability(Ability ability) {
                messages.add(ability.name());
            }
        };
        session = new Session(ASSETS, new Level(scene), rules, camera, new Sounds(ASSETS, true), reader, progress, levelName);
    }

    /** Plays until the plan is done, or for so many seconds. Returns true if every step of the plan worked. */
    public boolean play(String plan, float seconds) {
        Script script = new Script(plan);
        for (int i = 0; i < seconds / Session.STEP && !script.isDone(); i++) {
            session.getScene().updateGeometricState();         // as an application does once per picture
            session.update(Session.STEP, in -> script.play(session, in), 0);
            steps++;
        }
        return script.isDone() && !script.hasFailed();
    }

    public Session getSession() {
        return session;
    }

    /** All hints and new abilities so far, the last one is what the player sees. */
    public List<String> getMessages() {
        return messages;
    }

    public float getSeconds() {
        return steps * Session.STEP;
    }
}
