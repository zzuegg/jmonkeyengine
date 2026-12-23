package monkeykart.view;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import monkeykart.race.Kart;
import monkeykart.track.Track;

/** The camera behind a kart. */
public final class ChaseView {

    private static final float DISTANCE = 4.7f;
    private static final float HEIGHT = 2.15f;
    private static final float FIELD_OF_VIEW = 62f;

    private final Camera camera;
    private final Kart kart;
    private final Track track;
    private final Vector3f focus = new Vector3f();
    private final Vector3f eye = new Vector3f();
    private float yaw;
    private float height;
    private float widening;
    private final Vector3f velocity = new Vector3f();
    private float shake;
    private float shakeTime;
    private boolean started;

    public ChaseView(Camera camera, Kart kart, Track track) {
        this.camera = camera;
        this.kart = kart;
        this.track = track;
    }

    /** Shakes the camera. @param strength 1 for a hard hit */
    public void shake(float strength) {
        shake = Math.max(shake, strength);
    }

    /** Jumps to the place behind the kart at the next update. */
    public void reset() {
        started = false;
    }

    /** @param position where the kart is drawn */
    public void update(float tpf, Vector3f position) {
        float heading = kart.yaw;
        kart.worldVelocity(velocity);
        float flat = FastMath.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
        if (flat > 6f && kart.speed() > 0f) {
            // Looks partly where the kart goes, which opens the view into a drift.
            float motion = FastMath.atan2(velocity.x, velocity.z);
            heading += 0.45f * FastMath.normalize(motion - heading, -FastMath.PI, FastMath.PI);
        }
        if (!started) {
            started = true;
            yaw = heading;
            height = position.y;
        }
        yaw += FastMath.normalize(heading - yaw, -FastMath.PI, FastMath.PI) * (1f - FastMath.exp(-9f * tpf));
        yaw = FastMath.normalize(yaw, -FastMath.PI, FastMath.PI);
        // Hops move the kart on the screen, hills move the camera.
        height += (position.y - height) * (1f - FastMath.exp((kart.grounded ? -14f : -4f) * tpf));

        float target = kart.boostTime > 0f || kart.chargeTime > 0f ? 1f : 0f;
        widening += (target - widening) * (1f - FastMath.exp(-(target > 0f ? 7f : 2.5f) * tpf));
        float view = kart.input.lookBack ? yaw + FastMath.PI : yaw;
        float back = DISTANCE - 0.35f * widening;
        float sin = FastMath.sin(view);
        float cos = FastMath.cos(view);
        eye.set(position.x - sin * back, height + HEIGHT, position.z - cos * back);

        float distance = track.locate(eye, kart.place.distance, new monkeykart.track.TrackPosition()).distance;
        eye.y = Math.max(eye.y, track.roadHeight(distance, 0f) + 0.9f);
        focus.set(position.x + sin * 3.2f, height + 0.95f, position.z + cos * 3.2f);

        shakeTime += tpf;
        shake *= FastMath.exp(-5f * tpf);
        focus.x += FastMath.sin(shakeTime * 61f) * shake * 0.16f;
        focus.y += FastMath.sin(shakeTime * 73f) * shake * 0.16f;

        camera.setLocation(eye);
        camera.lookAt(focus, Vector3f.UNIT_Y);
        camera.setFov(FIELD_OF_VIEW + 11f * widening);
    }
}
