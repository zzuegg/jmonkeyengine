package org.jmonkeyengine.games.jaime.worlds.toybox;

import com.jme3.asset.AssetManager;
import com.jme3.asset.ModelKey;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;

/**
 * A toy shelf on which Jaime is as small as a toy. This bonus level is not part of the story. It was built only with
 * the scene editor of the engine (jme3-editor), so its file is a scene that the editor can open and save.
 */
public final class ToyBoxRules extends WorldRules {

    private static final String FILE = "Levels/ToyBox/ToyBox.j3o";
    /** The name in the scene of the torch at the end of the way. */
    private static final String LAST_TORCH = "Last torch";
    private static final float NEAR = .1f;

    private Vector3f end;
    private boolean told;

    @Override
    public Node scene(AssetManager assets) {
        return assets == null ? null : (Node) assets.loadModel(new ModelKey(FILE));
    }

    @Override
    public boolean wantsDaylight() {
        return true;
    }

    @Override
    public void start(Session session) {
        Spatial torch = session.getScene().getChild(LAST_TORCH);
        end = torch == null ? null : torch.getWorldTranslation().clone();
    }

    @Override
    public void step(Session session, float dt) {
        if (!told && end != null && session.getCheckpoint() != null
                && session.getCheckpoint().getPosition().distance(end) < NEAR) {
            told = true;
            session.hint("The last torch burns, and the whole toy shelf is yours. Good night, little toys!");
        }
    }
}
