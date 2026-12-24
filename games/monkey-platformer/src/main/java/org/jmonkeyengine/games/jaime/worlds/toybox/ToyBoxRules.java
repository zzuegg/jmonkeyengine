package org.jmonkeyengine.games.jaime.worlds.toybox;

import com.jme3.asset.AssetManager;
import com.jme3.asset.ModelKey;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.worlds.World;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;

/**
 * A toy shelf on which Jaime is as small as a toy. This bonus level is not part of the story; the way in is the
 * toy chest in Lantern Harbor, and the way out is at the last torch. It was built only with the scene editor of the engine (jme3-editor), so its file is a scene that the editor can open and save.
 */
public final class ToyBoxRules extends WorldRules {

    private static final String FILE = "Levels/ToyBox/ToyBox.j3o";
    /** The name in the scene of the torch at the end of the way. */
    private static final String LAST_TORCH = "Last torch";
    private static final float NEAR = .1f;
    private static final float BESIDE = 2.6f;

    private Vector3f end;
    private boolean told;
    private boolean lent;
    private long mangoes;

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
        mangoes = session.getLevel().getMarkers().stream().filter(m -> m.kind().equals("mango")).count();
        // whoever has not met the owner of the hook yet can borrow one for this visit
        lent = !session.getPlayer().getAbilities().contains(Ability.TAIL_HOOK);
        if (lent) {
            Ability worn = session.getPlayer().getAbility();
            session.getPlayer().learn(Ability.TAIL_HOOK);
            session.getPlayer().wear(worn);
        }
    }

    @Override
    public void step(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        if (lent && session.isPlaying() && player.isGrounded()
                && session.getLevel().getHooks().stream().anyMatch(h -> h.position.distance(player.getPosition()) < h.reach * 1.5f)) {
            player.wear(Ability.TAIL_HOOK);                    // not if he is small and has no room to grow
            if (player.getAbility() == Ability.TAIL_HOOK) {
                lent = false;
                session.hint("The toy pirate lends you his hook for tonight. Press {ability} in the air near a ring to swing.");
            }
        }
        if (end == null || session.getCheckpoint() == null || session.getCheckpoint().getPosition().distance(end) > NEAR) {
            return;
        }
        if (!told) {
            told = true;
            session.hint("The last torch burns, and the whole toy shelf is yours. Did you find all " + mangoes
                    + " mangoes? Good night, little toys!");
        }
        if (session.isPlaying() && player.isGrounded() && player.getPosition().distance(end) < BESIDE) {
            session.offer("Climb out of the toy box", () -> session.travel(World.LANTERN_HARBOR));
        }
    }
}
