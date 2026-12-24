package monkeykart.view;

import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import monkeykart.race.Parcel;

/** The ticking parcel: below a parrot at first, then on the spoiler of whoever has it. */
final class ParcelView {

    private static final float WAVE_TIME = 0.5f;

    private final Node node = new Node("Parcel");
    private final Spatial box;
    private final Node bird;
    private final Spring jump = new Spring(220f, 11f);
    private final Vector3f place = new Vector3f();
    private final Vector3f last = new Vector3f();
    private final Quaternion turn = new Quaternion();
    /** Shows how far the burst reaches. */
    private final Spatial wave;
    private final Material waveMaterial;
    private float waveAge = WAVE_TIME;
    private float ticks;

    ParcelView(Models models, Node world) {
        box = models.load("Models/Items/Parcel.glb");
        bird = (Node) models.load("Models/Items/Parrot.glb");
        bird.setLocalScale(1.7f);
        // The clock looks at whoever drives behind.
        box.setLocalRotation(new Quaternion().fromAngles(0f, FastMath.PI, 0f));
        node.attachChild(box);
        node.attachChild(bird);
        node.setShadowMode(ShadowMode.CastAndReceive);
        node.setCullHint(CullHint.Always);
        wave = models.load("Models/Items/Ring.glb");
        waveMaterial = Models.own(wave, "Wave");
        // It runs over cameras close to the burst.
        waveMaterial.setFloat("Near", 11f);
        wave.setQueueBucket(Bucket.Transparent);
        wave.setShadowMode(ShadowMode.Off);
        wave.setCullHint(CullHint.Always);
        world.attachChild(node);
        world.attachChild(wave);
    }

    /** It has gone to another kart, or has just arrived. */
    void taken() {
        jump.push(5f);
    }

    void burst(Vector3f position) {
        waveAge = 0f;
        wave.setLocalTranslation(position.x, position.y + 0.2f, position.z);
    }

    private void updateWave(float tpf) {
        if (waveAge >= WAVE_TIME) {
            return;
        }
        waveAge = Math.min(WAVE_TIME, waveAge + tpf);
        float t = waveAge / WAVE_TIME;
        float size = Parcel.REACH * (1f - (1f - t) * (1f - t));
        wave.setCullHint(t < 1f ? CullHint.Inherit : CullHint.Always);
        wave.setLocalScale(size, 2f + 4f * t, size);
        waveMaterial.setFloat("Strength", 1.4f * (1f - t));
    }

    /**
     * @param parcel the parcel, or null
     * @param holder the picture of the kart that has it
     * @param sender the picture of the kart that it comes from
     */
    void update(float tpf, Parcel parcel, Spatial holder, Spatial sender) {
        updateWave(tpf);
        node.setCullHint(parcel == null ? CullHint.Always : CullHint.Inherit);
        if (parcel == null) {
            ticks = 0f;
            return;
        }
        Vector3f on = place(holder);
        if (!parcel.isDelivered()) {
            float t = 1f - parcel.flight / Parcel.FLIGHT;
            place.interpolateLocal(place(sender), on, t * t * (3f - 2f * t));
            place.y += FastMath.sin(FastMath.PI * t) * 6f;
            if (t < 0.02f) {
                last.set(place);
            }
            float heading = FastMath.atan2(place.x - last.x, place.z - last.z);
            if (place.distanceSquared(last) > 1e-4f) {
                turn.fromAngles(0f, heading, 0f);
            }
            last.set(place);
            bird.setCullHint(CullHint.Inherit);
            bird.setLocalTranslation(0f, 0.95f, 0f);
            float flap = FastMath.sin(t * 60f) * 0.8f;
            bird.getChild("WingL").setLocalRotation(new Quaternion().fromAngles(0f, 0f, flap));
            bird.getChild("WingR").setLocalRotation(new Quaternion().fromAngles(0f, 0f, -flap));
            box.setLocalScale(1f);
        } else {
            bird.setCullHint(CullHint.Always);
            jump.update(tpf, 0f);
            place.set(on);
            place.y += Math.max(-0.15f, jump.value());
            turn.set(holder.getLocalRotation());
            // Swells with each tick, faster and faster.
            ticks += tpf * parcel.tickRate();
            float beat = 1f - (ticks - FastMath.floor(ticks));
            float hurry = 1f - parcel.fuse / Parcel.FUSE;
            box.setLocalScale(1f + (0.06f + 0.22f * hurry) * beat * beat);
        }
        node.setLocalTranslation(place);
        node.setLocalRotation(turn);
    }

    private static Vector3f place(Spatial kart) {
        return kart.getLocalRotation().mult(new Vector3f(0f, 1.16f, -1.0f)).addLocal(kart.getLocalTranslation());
    }
}
