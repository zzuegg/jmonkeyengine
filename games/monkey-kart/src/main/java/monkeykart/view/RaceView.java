package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.effect.ParticleEmitter;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import monkeykart.race.ItemBox;
import monkeykart.race.ItemType;
import monkeykart.race.Kart;
import monkeykart.race.Projectile;
import monkeykart.race.Race;
import monkeykart.race.RaceEvent;

/** Shows the moving things of a race. It only reads the race. */
public final class RaceView {

    private final Race race;
    private final Node node = new Node("Race");
    private final Models models;
    private final Effects effects;
    private final List<KartView> karts = new ArrayList<>();
    private final Map<ItemType, Spatial> projectileModels = new HashMap<>();
    private final Map<Projectile, Spatial> projectiles = new HashMap<>();
    private final Map<ItemBox, Spatial> boxes = new HashMap<>();
    private final Map<ParticleEmitter, Float> bursts = new HashMap<>();
    private float time;

    public RaceView(AssetManager assets, Race race, List<Driver> drivers) {
        this.race = race;
        this.models = new Models(assets);
        this.effects = new Effects(assets);
        for (Kart kart : race.karts()) {
            karts.add(new KartView(assets, models, effects, kart, drivers.get(kart.index), node));
        }
        Spatial box = models.load("Models/Items/ItemBox.glb");
        box.setShadowMode(ShadowMode.CastAndReceive);
        for (ItemBox itemBox : race.boxes()) {
            Spatial copy = box.clone(false);
            boxes.put(itemBox, copy);
            node.attachChild(copy);
        }
        projectileModels.put(ItemType.BANANA_PEEL, models.load("Models/Items/BananaPeel.glb"));
        projectileModels.put(ItemType.COCONUT, models.load("Models/Items/Coconut.glb"));
        projectileModels.put(ItemType.PARROT, models.load("Models/Items/Parrot.glb"));
    }

    public Node node() {
        return node;
    }

    public Driver driver(Kart kart) {
        return karts.get(kart.index).driver();
    }

    /** @return where the kart is drawn */
    public Vector3f position(Kart kart) {
        return karts.get(kart.index).node().getLocalTranslation();
    }

    public void handle(RaceEvent event) {
        if (event.kart != null) {
            karts.get(event.kart.index).handle(event);
        }
        switch (event.type) {
            case BOX_TAKEN:
                burst(event.position, 0.9f, new ColorRGBA(0.2f, 0.9f, 1f, 1f));
                break;
            case BOUNCE:
                burst(event.position, 0.2f, new ColorRGBA(0.9f, 0.7f, 0.35f, 1f));
                break;
            case SHIELD_BROKEN:
                burst(event.position, 0.8f, new ColorRGBA(0.4f, 1f, 0.2f, 1f));
                break;
            case WALL_HIT:
            case KART_HIT:
                burst(event.position, 0.4f, new ColorRGBA(1f, 0.8f, 0.4f, 1f));
                break;
            default:
                break;
        }
    }

    private void burst(Vector3f position, float lift, ColorRGBA color) {
        ParticleEmitter emitter = effects.burst(color);
        emitter.setLocalTranslation(position.x, position.y + lift, position.z);
        node.attachChild(emitter);
        emitter.emitAllParticles();
        bursts.put(emitter, 0.8f);
    }

    /** @param progress how far the time is into the next step of the race, from 0 to 1 */
    public void update(float tpf, float progress) {
        time += tpf;
        float ahead = progress * Race.STEP;
        for (KartView kart : karts) {
            kart.update(tpf, ahead);
        }
        for (Map.Entry<ItemBox, Spatial> entry : boxes.entrySet()) {
            ItemBox box = entry.getKey();
            Spatial model = entry.getValue();
            // Grows back during the last moments of its absence.
            float size = FastMath.clamp(1f - box.away * 2.5f, 0f, 1f);
            model.setCullHint(size > 0f ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
            model.setLocalScale(Math.max(0.01f, size) * 0.92f);
            float phase = time * 1.6f + box.position.x + box.position.z;
            model.setLocalTranslation(box.position.x, box.position.y + 1.05f + 0.10f * FastMath.sin(phase * 1.3f),
                    box.position.z);
            model.setLocalRotation(new Quaternion().fromAngles(0.28f, phase, 0.18f));
        }
        updateProjectiles(tpf, ahead);
        for (Iterator<Map.Entry<ParticleEmitter, Float>> i = bursts.entrySet().iterator(); i.hasNext();) {
            Map.Entry<ParticleEmitter, Float> entry = i.next();
            entry.setValue(entry.getValue() - tpf);
            if (entry.getValue() <= 0f) {
                entry.getKey().removeFromParent();
                i.remove();
            }
        }
    }

    private void updateProjectiles(float tpf, float ahead) {
        for (Projectile p : race.projectiles()) {
            Spatial model = projectiles.get(p);
            if (model == null) {
                model = projectileModels.get(p.type).clone(false);
                model.setShadowMode(ShadowMode.CastAndReceive);
                projectiles.put(p, model);
                node.attachChild(model);
            }
            model.setLocalTranslation(p.position.add(p.velocity.mult(ahead)));
            float heading = FastMath.atan2(p.velocity.x, p.velocity.z);
            switch (p.type) {
                case COCONUT:
                    model.setLocalRotation(new Quaternion().fromAngles(0f, heading, 0f)
                            .mult(new Quaternion().fromAngles(p.age * 60f % FastMath.TWO_PI, 0f, 0f)));
                    break;
                case PARROT:
                    model.setLocalRotation(new Quaternion().fromAngles(0f, heading, 0f));
                    float flap = FastMath.sin(p.age * 34f) * 0.75f;
                    ((Node) model).getChild("WingL").setLocalRotation(new Quaternion().fromAngles(0f, 0f, flap));
                    ((Node) model).getChild("WingR").setLocalRotation(new Quaternion().fromAngles(0f, 0f, -flap));
                    break;
                default:
                    model.rotate(0f, p.resting ? 0f : tpf * 9f, 0f);
                    break;
            }
        }
        for (Iterator<Map.Entry<Projectile, Spatial>> i = projectiles.entrySet().iterator(); i.hasNext();) {
            Map.Entry<Projectile, Spatial> entry = i.next();
            if (entry.getKey().gone) {
                entry.getValue().removeFromParent();
                i.remove();
            }
        }
    }
}
