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
import monkeykart.race.Creature;
import monkeykart.race.Gadget;
import monkeykart.race.Gong;
import monkeykart.race.ItemBox;
import monkeykart.race.ItemType;
import monkeykart.race.Kart;
import monkeykart.race.Mango;
import monkeykart.race.Parcel;
import monkeykart.race.Projectile;
import monkeykart.race.Race;
import monkeykart.race.RaceEvent;
import monkeykart.race.Turntable;
import monkeykart.track.Tile;
import monkeykart.track.TrackDefinition;
import org.jmonkeyengine.games.shared.monkey.Cast;

/** Shows the moving things of a race. It only reads the race. */
public final class RaceView {

    private final Race race;
    private final AssetManager assets;
    private final Node node = new Node("Race");
    private final Models models;
    private final Effects effects;
    private final List<KartView> karts = new ArrayList<>();
    private final Map<ItemType, Spatial> projectileModels = new HashMap<>();
    private final Map<Projectile, Spatial> projectiles = new HashMap<>();
    private final Map<ItemBox, Spatial> boxes = new HashMap<>();
    private final Map<ParticleEmitter, Float> bursts = new HashMap<>();
    private final Map<Mango, Spatial> mangoes = new HashMap<>();
    private final Map<Gadget, Spatial> gadgets = new HashMap<>();
    private final List<CreatureView> creatures = new ArrayList<>();
    private final List<TileView> tiles = new ArrayList<>();
    /** What bridges do with the things on them, by the number of the side road. */
    private final Map<Integer, Sinking> bridges = new HashMap<>();
    private final Map<Mango, Sinking> mangoBridges = new HashMap<>();
    private final List<TurntableView> turntables = new ArrayList<>();
    private final List<GongView> gongs = new ArrayList<>();
    private final Spatial gadgetModel;
    private final ParcelView parcel;
    /** Null without a heist. */
    private final HeistView heist;
    /** Null without cards. */
    private final MeddlerView meddler;
    /** Null on tracks without snow. */
    private SnowView snow;
    /** Null on tracks without lava. */
    private EmberView embers;
    /** Null on tracks without wind. */
    private WindView wind;
    /** Null outside of the circus. */
    private CircusView circus;
    private final List<GumView> gums = new ArrayList<>();
    /** One kart of the pair that each strand is between, or null. */
    private final List<Kart> gumOwners = new ArrayList<>();
    private float time;

    public RaceView(AssetManager assets, Race race, List<Driver> drivers) {
        this.assets = assets;
        this.race = race;
        this.models = new Models(assets);
        this.effects = new Effects(assets);
        Map<String, Cast.Member> cast = Cast.load(assets);
        for (Kart kart : race.karts()) {
            Driver driver = drivers.get(kart.index);
            karts.add(new KartView(assets, models, effects, kart, driver, cast.get(driver.character), node));
        }
        for (TrackDefinition.Switch pair : race.track().definition().switches) {
            bridges.put(pair.first, new Sinking());
            bridges.put(pair.second, new Sinking());
        }
        updateBridges(0f);
        Spatial box = models.load("Models/Items/ItemBox.glb");
        box.setShadowMode(ShadowMode.CastAndReceive);
        for (ItemBox itemBox : race.boxes()) {
            Spatial copy = box.clone(false);
            boxes.put(itemBox, copy);
            node.attachChild(copy);
        }
        Spatial fruit = models.load("Models/Items/Mango.glb");
        fruit.setShadowMode(ShadowMode.Cast);
        for (Mango mango : race.mangoes()) {
            Spatial copy = fruit.clone(false);
            mangoes.put(mango, copy);
            mangoBridges.put(mango, bridges.get(mango.road));
            node.attachChild(copy);
        }
        for (Creature creature : race.creatures()) {
            CreatureView view = CreatureView.create(assets, creature, race.track());
            creatures.add(view);
            node.attachChild(view.node);
        }
        for (Tile tile : race.track().tiles()) {
            TileView view = new TileView(assets, models, race.track(), tile);
            tiles.add(view);
            node.attachChild(view.node());
        }
        for (Turntable turntable : race.turntables()) {
            TurntableView view = new TurntableView(assets, models, race.track().definition().theme, turntable);
            turntables.add(view);
            node.attachChild(view.node());
        }
        for (Gong gong : race.gongs()) {
            GongView view = new GongView(assets, models, race.track(), gong,
                    bridges.get(race.track().roadAt(gong.distance())));
            gongs.add(view);
            node.attachChild(view.node());
        }
        gadgetModel = models.load("Models/Items/QuickFix.glb");
        gadgetModel.setShadowMode(ShadowMode.CastAndReceive);
        parcel = new ParcelView(models, node);
        heist = race.heist() == null ? null : new HeistView(models, node, race.heist());
        karts.forEach(kart -> kart.setSnow(race.snow()));
        meddler = race.meddler() == null ? null : new MeddlerView(assets, node, race.meddler(), karts);
        for (int i = 0; i < race.karts().size() / 2; i++) {
            GumView gum = new GumView(models);
            gums.add(gum);
            gumOwners.add(null);
            node.attachChild(gum.node());
        }
        projectileModels.put(ItemType.ECHO_MASK, echo());
        projectileModels.put(ItemType.BANANA_PEEL, models.load("Models/Items/BananaPeel.glb"));
        projectileModels.put(ItemType.COCONUT, models.load("Models/Items/Coconut.glb"));
        projectileModels.put(ItemType.PARROT, models.load("Models/Items/Parrot.glb"));
    }

    public Node node() {
        return node;
    }

    /** @return a kart of dark wood with a mask where the driver should be */
    private Spatial echo() {
        Node echo = new Node("Echo");
        Node kart = (Node) models.load("Models/Karts/Kart.glb");
        kart.setMaterial(models.material("EchoWood"));
        Spatial mask = models.load("Models/Items/EchoMask.glb");
        // It looks to where the echo drives, which is the front of the kart.
        mask.setLocalTranslation(0f, 0.42f, 0.02f);
        mask.setLocalScale(1.25f);
        echo.attachChild(kart);
        echo.attachChild(mask);
        return echo;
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
        if (circus != null) {
            circus.handle(event);
        }
        switch (event.type) {
            case BOX_TAKEN:
                burst(event.position, 0.9f, new ColorRGBA(0.2f, 0.9f, 1f, 1f));
                break;
            case BOUNCE:
                if (event.item == ItemType.ECHO_MASK) {
                    burst(event.position, 0.5f, new ColorRGBA(0.45f, 0.2f, 0.9f, 1f));
                    burst(event.position, 1f, new ColorRGBA(0.2f, 1f, 0.8f, 1f));
                    break;
                }
                burst(event.position, 0.2f, new ColorRGBA(0.9f, 0.7f, 0.35f, 1f));
                break;
            case SHIELD_BROKEN:
                burst(event.position, 0.8f, new ColorRGBA(0.4f, 1f, 0.2f, 1f));
                break;
            case MANGO_TAKEN:
                burst(event.position, 0f, new ColorRGBA(1f, 0.6f, 0.12f, 1f));
                break;
            case ABILITY_USED:
                burst(event.position, 0.8f, AbilityView.color(event.kart.ability));
                break;
            case ROBBED:
                burst(event.position, 0.8f, new ColorRGBA(0.55f, 0.12f, 0.9f, 1f));
                break;
            case CREATURE_KNOCKED:
                if (race.snow() != null) {
                    for (int i = 0; i < 3; i++) {
                        burst(event.position, event.value * (0.3f + 0.6f * i), new ColorRGBA(0.85f, 0.92f, 1f, 1f));
                    }
                    break;
                }
                burst(event.position, 0.6f, new ColorRGBA(1f, 0.85f, 0.35f, 1f));
                break;
            case BITTEN:
                burst(event.position, 0.6f, new ColorRGBA(0.5f, 1f, 0.2f, 1f));
                break;
            case GOURD_BURST:
                burst(event.position, 0.4f, new ColorRGBA(1f, 0.5f, 0.08f, 1f));
                burst(event.position, 1f, new ColorRGBA(1f, 0.75f, 0.2f, 1f));
                break;
            case TOTEM_LANDED:
                burst(event.position, 0.1f, new ColorRGBA(0.75f, 0.6f, 0.42f, 1f));
                break;
            case DRUM_HIT:
                burst(event.position, 0.2f, event.value > 0f ? new ColorRGBA(1f, 0.55f, 0.1f, 1f)
                        : new ColorRGBA(0.7f, 0.6f, 0.45f, 1f));
                break;
            case BURNT:
                burst(event.position, 0.1f, new ColorRGBA(1f, 0.32f, 0.03f, 1f));
                break;
            case LANTERN_TAKEN:
                burst(event.position, 0.3f, new ColorRGBA(1f, 0.75f, 0.35f, 1f));
                burst(event.position, -0.3f, new ColorRGBA(1f, 0.55f, 0.15f, 1f));
                break;
            case GEYSER:
                burst(event.position, 0.3f, new ColorRGBA(1f, 0.75f, 0.45f, 1f));
                break;
            case TRAMPOLINE:
                burst(event.position, 0.3f, new ColorRGBA(1f, 0.85f, 0.4f, 1f));
                tiles.forEach(tile -> tile.push(event.position));
                break;
            case HOOP:
                burst(event.position, 0.6f, new ColorRGBA(1f, 0.55f, 0.1f, 1f));
                burst(event.position, 1.2f, new ColorRGBA(1f, 0.8f, 0.3f, 1f));
                break;
            case BOMB_LANDED:
                burst(event.position, 0.2f, new ColorRGBA(1f, 0.30f, 0.03f, 1f));
                burst(event.position, 0.8f, new ColorRGBA(1f, 0.55f, 0.10f, 1f));
                burst(event.position, 0.1f, new ColorRGBA(0.45f, 0.38f, 0.36f, 1f));
                break;
            case GONG:
                burst(event.position, 1.7f, new ColorRGBA(1f, 0.72f, 0.2f, 1f));
                break;
            case PARCEL_TAKEN:
                parcel.taken();
                burst(event.position, 1.8f, new ColorRGBA(1f, 0.85f, 0.35f, 1f));
                break;
            case PARCEL_BURST:
                parcel.burst(event.position);
                burst(event.position, 1.6f, new ColorRGBA(1f, 0.45f, 0.1f, 1f));
                burst(event.position, 1.1f, new ColorRGBA(1f, 0.85f, 0.3f, 1f));
                burst(event.position, 0.5f, new ColorRGBA(0.75f, 0.55f, 0.35f, 1f));
                break;
            case HEIST_TAKEN:
            case HEIST_STOLEN:
                heist.taken();
                burst(event.position, 0f, new ColorRGBA(1f, 0.75f, 0.2f, 1f));
                break;
            case HEIST_DROPPED:
                burst(event.position, 0.3f, new ColorRGBA(1f, 0.75f, 0.2f, 1f));
                break;
            case HEIST_DELIVERED:
                burst(event.position, 1.2f, new ColorRGBA(1f, 0.75f, 0.2f, 1f));
                burst(event.position, 2f, new ColorRGBA(1f, 0.5f, 0.12f, 1f));
                burst(event.position, 2.6f, new ColorRGBA(1f, 0.9f, 0.5f, 1f));
                break;
            case CARD_PLAYED:
                burst(event.position, 1.4f, new ColorRGBA(1f, 0.85f, 0.35f, 1f));
                break;
            case GUMMED:
            case GUM_TORN:
                burst(event.position, 0.6f, new ColorRGBA(1f, 0.3f, 0.55f, 1f));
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

    /**
     * @param ahead the seconds since the last step of the race, by which everything moves on
     * @param timeAhead the same for what follows the time or the music
     */
    public void update(float tpf, float ahead, float timeAhead) {
        time += tpf;
        for (KartView kart : karts) {
            Kart hooked = kart.kart().hooked;
            kart.update(tpf, ahead, hooked == null ? null : position(hooked));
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
        updateBridges(tpf);
        updateMangoes();
        if (embers != null) {
            embers.update();
        }
        if (heist != null) {
            Kart carrier = race.heist().carrier();
            heist.update(tpf, carrier == null ? null : position(carrier));
        }
        for (CreatureView creature : creatures) {
            creature.update(race, tpf, time, ahead, timeAhead);
        }
        for (TileView tile : tiles) {
            tile.update(race.beat() + timeAhead * race.beatRate());
        }
        if (circus != null) {
            circus.update(tpf);
        }
        for (TurntableView turntable : turntables) {
            turntable.update(timeAhead);
        }
        for (GongView gong : gongs) {
            gong.update(tpf);
        }
        updateGadgets(tpf);
        Parcel ticking = race.parcel();
        parcel.update(tpf, ticking, ticking == null ? null : karts.get(ticking.holder.index).node(),
                ticking == null ? null : karts.get(ticking.sender.index).node());
        updateGum(tpf);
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

    private void updateBridges(float tpf) {
        int used = race.usedRoads();
        for (Map.Entry<Integer, Sinking> bridge : bridges.entrySet()) {
            bridge.getValue().update(tpf, (used >> bridge.getKey() - 1 & 1) != 0);
        }
    }

    /** Places a thing where it belongs, or below that while its bridge is down. */
    private void sink(Spatial model, int road, Vector3f position) {
        Sinking bridge = bridges.get(road);
        model.setLocalTranslation(position.x, position.y - (bridge == null ? 0f : bridge.depth()), position.z);
        if (bridge != null) {
            bridge.hide(model);
        }
    }

    /** Shows what changes on the ground of some tracks: ruts in the snow, which also falls, and lava. */
    public void showGround(TrackView track) {
        if (race.snow() != null) {
            snow = new SnowView(assets, node, race.snow(), track);
        }
        if (race.track().definition().lava) {
            embers = new EmberView(assets, node, race, track);
        }
        if (race.wind() != null) {
            wind = new WindView(assets, models, node, race, track);
        }
        if (!race.tricks().isEmpty()) {
            circus = new CircusView(assets, models, node, race, track);
        }
    }

    /** Moves what surrounds the cameras, once it is known where they are. */
    public void surround(float tpf, List<Vector3f> cameras) {
        if (snow != null) {
            snow.update(tpf, cameras);
        }
        if (embers != null) {
            embers.surround(tpf, cameras);
        }
        if (wind != null) {
            wind.surround(tpf, cameras);
        }
        if (meddler != null) {
            meddler.update(tpf, cameras);
        }
    }

    /** @return from 0 to 1, how much it rains */
    public float wetness() {
        return meddler == null ? 0f : meddler.wetness();
    }

    /** @return where the golden mango of a heist is drawn */
    public Vector3f goldenMango() {
        return heist.position();
    }

    private void updateMangoes() {
        for (Map.Entry<Mango, Spatial> entry : mangoes.entrySet()) {
            Mango mango = entry.getKey();
            Spatial model = entry.getValue();
            Sinking bridge = mangoBridges.get(mango);
            float size = bridge != null && bridge.isGone() ? 0f : FastMath.clamp(1f - mango.away * 3f, 0f, 1f);
            model.setCullHint(size > 0f ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
            float phase = time * 2.4f + mango.position.x * 0.4f + mango.position.z * 0.4f;
            model.setLocalScale(Math.max(0.01f, size) * 1.15f);
            model.setLocalTranslation(mango.position.x, mango.position.y + 0.08f * FastMath.sin(phase)
                    - (bridge == null ? 0f : bridge.depth()), mango.position.z);
            model.setLocalRotation(new Quaternion().fromAngles(0f, phase, 0f));
        }
    }

    /** @return a model with the materials of the game and the haze of the track */
    public Spatial load(String name) {
        Spatial model = models.load(name);
        TrackView.fogAll(model, race.track().definition().theme);
        model.setShadowMode(ShadowMode.CastAndReceive);
        return model;
    }

    private void updateGadgets(float tpf) {
        for (Gadget gadget : race.gadgets()) {
            if (!gadgets.containsKey(gadget)) {
                Spatial model = gadgetModel.clone(false);
                model.setLocalTranslation(gadget.position);
                gadgets.put(gadget, model);
                node.attachChild(model);
            }
        }
        for (Iterator<Map.Entry<Gadget, Spatial>> i = gadgets.entrySet().iterator(); i.hasNext();) {
            Map.Entry<Gadget, Spatial> entry = i.next();
            Gadget gadget = entry.getKey();
            if (gadget.gone) {
                burst(gadget.position, 0.4f, new ColorRGBA(0.8f, 0.6f, 0.3f, 1f));
                entry.getValue().removeFromParent();
                i.remove();
                continue;
            }
            sink(entry.getValue(), gadget.road, gadget.position);
            // Springs open with some overshoot, and trembles before it breaks.
            float t = Math.min(1f, gadget.age * 3f);
            float size = 1f + FastMath.pow(1f - t, 2f) * FastMath.sin(t * 9f) * 1.2f - FastMath.pow(1f - t, 4f);
            float worn = Math.max(0f, gadget.age - Gadget.LIFE + 2f);
            entry.getValue().setLocalScale(1f, Math.max(0.05f, size), 1f);
            entry.getValue().setLocalRotation(new Quaternion().fromAngles(0f,
                    gadget.yaw + 0.03f * worn * FastMath.sin(time * 50f), 0f));
        }
    }

    private void updateGum(float tpf) {
        // A strand stays with the same pair, or it would start anew when another one ends.
        for (int i = 0; i < gums.size(); i++) {
            Kart kart = gumOwners.get(i);
            if (kart != null && kart.gummed == null) {
                gumOwners.set(i, null);
                gums.get(i).hide();
            }
        }
        for (Kart kart : race.karts()) {
            if (kart.gummed != null && !gumOwners.contains(kart) && !gumOwners.contains(kart.gummed)) {
                gumOwners.set(gumOwners.indexOf(null), kart);
            }
        }
        for (int i = 0; i < gums.size(); i++) {
            Kart kart = gumOwners.get(i);
            if (kart != null) {
                gums.get(i).update(tpf, karts.get(kart.index).node(), karts.get(kart.gummed.index).node());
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
            sink(model, race.track().roadAt(p.place.distance), p.position.add(p.velocity.mult(ahead)));
            float heading = FastMath.atan2(p.velocity.x, p.velocity.z);
            switch (p.type) {
                case COCONUT:
                    model.setLocalRotation(new Quaternion().fromAngles(0f, heading, 0f)
                            .mult(new Quaternion().fromAngles(p.age * 60f % FastMath.TWO_PI, 0f, 0f)));
                    break;
                case ECHO_MASK:
                    model.setLocalRotation(new Quaternion().fromAngles(0f, p.yaw, 0.05f * FastMath.sin(p.age * 21f)));
                    model.setLocalScale(Math.max(0.05f, Math.min(1f, p.age * 5f)));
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
