package org.jmonkeyengine.games.jaime.entity;

import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.World;

/**
 * A lantern as large as a house, with a basket. It hangs limp and dark until Jaime has found enough lanterns for the world
 * that it flies to. Then it fills with light, and carries him there.
 */
public final class TravelLantern extends Entity {

    private static final float NEAR = 2.6f;
    private static final float INSIDE = .8f;
    private static final float RISE_TIME = 3.2f;
    private static final float FILL_TIME = 2.5f;

    private final World world;
    private final Vector3f place;
    private final Vector3f previous;
    private final Quaternion rotation;
    private final CollisionMesh collision;
    private final Spatial envelope;
    private final Spatial basket;
    private final Spatial ropes;
    private final Material paper;
    private final PointLight light;
    private final boolean exists;
    private boolean open;
    private float filled;
    private float rising = -1;

    public TravelLantern(Session session, Level.Marker marker) {
        String level = marker.text("world", World.MANGO_COVE.getLevel());
        world = World.of(level);
        if (world == null) {
            throw new IllegalArgumentException("No world has the level " + level);
        }
        exists = world.isAvailable(session.getAssets());
        place = marker.position().clone();
        previous = place.clone();
        rotation = new Quaternion().fromAngleAxis(marker.yaw(), Vector3f.UNIT_Y);
        Node model = (Node) session.getAssets().loadModel("Models/TravelLantern/TravelLantern.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        envelope = model.getChild("Envelope");
        basket = model.getChild("Basket");
        ropes = model.getChild("Ropes");
        paper = lit(envelope);
        node.attachChild(model);
        node.updateGeometricState();
        collision = CollisionMesh.of((Node) model.getChild("Basket"), Matrix4f.IDENTITY);
        collision.moveTo(place, rotation, 0);
        collision.setHidingView(false);                        // else the camera would join him in the basket
        session.getLevel().getWorld().add(collision);
        node.setLocalTranslation(place);
        node.setLocalRotation(rotation);
        light = new PointLight(place.add(0, 2.6f, 0), new ColorRGBA(5, 3, 1.4f, 1), 9);
        if (exists && session.isOpen(world)) {
            open(session);
            filled = session.wasVisited(world) ? 1 : 0;
        }
    }

    private void open(Session session) {
        open = true;
        session.getScene().addLight(light);
    }

    /** Gives the paper a material of its own, so that it can be lit. */
    private static Material lit(Spatial envelope) {
        Material[] found = new Material[1];
        envelope.breadthFirstTraversal(new SceneGraphVisitorAdapter() {
            @Override
            public void visit(Geometry geometry) {
                if (geometry.getMaterial().getParam("Emissive") != null && found[0] == null) {
                    found[0] = geometry.getMaterial().clone();
                    geometry.setMaterial(found[0]);
                }
            }
        });
        return found[0];
    }

    @Override
    public void step(Session session, float dt) {
        Vector3f p = session.getPlayer().getPosition();
        float dx = p.x - place.x;
        float dz = p.z - place.z;
        float distance = FastMath.sqrt(dx * dx + dz * dz);
        previous.set(place);
        if (!open && exists && session.isOpen(world)) {
            open(session);
        }
        if (open && filled < 1 && distance < 16) {
            if (filled == 0) {
                session.getSounds().play(Sounds.Id.CHECKPOINT, place);
            }
            filled = Math.min(1, filled + dt / FILL_TIME);
        }
        if (rising >= 0) {
            rising += dt;
            place.y += Math.min(rising * 1.6f, 4) * dt;
            collision.moveTo(place, rotation, dt);
            if (rising > RISE_TIME) {
                session.travel(world);
            }
            return;
        }
        if (distance < NEAR && Math.abs(p.y - place.y) < 1 && session.isPlaying() && session.getPlayer().isGrounded()) {
            // from beside the basket, putting down what he carries comes first
            if (filled == 1 && (distance < INSIDE || !session.getRules().isCarrying())) {
                session.offer("Fly to " + world.getTitle(), () -> {
                    if (distance > INSIDE) {
                        session.getPlayer().place(place.add(0, .15f, 0), session.getPlayer().getFacing());
                    }
                    rising = 0;
                    session.setIdle(true);                     // the floor carries him
                    session.getSounds().play(Sounds.Id.BIG_JUMP, place);
                    session.getEffects().sparks(place.add(0, 2.4f, 0), 40, 4, new ColorRGBA(1, .8f, .3f, 1));
                });
            }
        }
        if (!open && distance < 4 && session.isPlaying()) {
            session.offer(session.isOpen(world) ? world.getTitle() + " is still in the dark"
                    : world.getTitle() + " needs " + session.getNeeded(world) + " lanterns", null);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float t = session.getTime();
        float full = filled * filled * (3 - 2 * filled);
        node.setLocalTranslation(new Vector3f().interpolateLocal(previous, place, alpha));
        // an empty envelope lies folded over the basket; a full one pulls at its ropes
        envelope.setLocalScale(.62f + .38f * full, .16f + .84f * full, .62f + .38f * full);
        envelope.setLocalTranslation(.05f * full * FastMath.sin(t * .9f), 1.02f + 1.68f * full, .05f * full * FastMath.sin(t * .7f + 1));
        envelope.setLocalRotation(new Quaternion().fromAngles(.10f * (1 - full) + .025f * full * FastMath.sin(t * .8f), 0,
                .14f * (1 - full) + .025f * full * FastMath.sin(t * 1.1f)));
        ropes.setCullHint(full > .9f ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        basket.setLocalRotation(new Quaternion().fromAngles(rising > 0 ? .04f * FastMath.sin(t * 2) : 0, 0, 0));
        float flicker = 1 + .06f * FastMath.sin(t * 7) * FastMath.sin(t * 11);
        paper.setColor("Emissive", new ColorRGBA(1, .32f, .05f, 1).multLocal(.02f + .98f * full * flicker));
        light.setColor(new ColorRGBA(5, 3, 1.4f, 1).multLocal(full * flicker));
        light.setPosition(node.getLocalTranslation().add(0, 2.6f, 0));
    }
}
