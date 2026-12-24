package monkeykart.view;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import monkeykart.race.Kart;
import monkeykart.track.Surface;
import monkeykart.track.Track;

/** The camera behind a kart. */
public final class ChaseView {

    /** Metres that the kart may be above or below its usual place in the picture. */
    private static final float RISES = 1.5f;
    private static final float SINKS = 1.0f;
    private static final float DISTANCE = 4.7f;
    private static final float HEIGHT = 2.15f;
    private static final float FIELD_OF_VIEW = 62f;
    /** Width by height of the widest usual screen. */
    private static final float WIDE = 21f / 9f;
    /** How far below the road a kart is lost. */
    private static final float FALL = 1.5f;
    /** How far down the camera follows a falling kart with its look. */
    private static final float DEEPEST_LOOK = 3f;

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
    private boolean watching;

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

    /** @return the height of the road beside the kart, which is much lower on one side of a bank */
    private float edgeHeight() {
        float edge = track.barrier(kart.place.distance);
        return track.roadHeight(kart.place.distance, FastMath.clamp(kart.place.side, -edge, edge));
    }

    /** Stays above the edge, instead of following the kart into walls and water. */
    private void watchFall(float tpf, Vector3f position) {
        watching = true;
        focus.x += (position.x - focus.x) * (1f - FastMath.exp(-6f * tpf));
        focus.z += (position.z - focus.z) * (1f - FastMath.exp(-6f * tpf));
        float lowest = eye.y - HEIGHT - DEEPEST_LOOK;
        focus.y += (Math.max(position.y, lowest) - focus.y) * (1f - FastMath.exp(-6f * tpf));
        camera.lookAt(focus, Vector3f.UNIT_Y);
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
        boolean falling = !kart.rescued && kart.rescueTime > 0f
                || !kart.grounded && kart.surface == Surface.NONE && position.y < edgeHeight() - FALL;
        if (falling && started) {
            watchFall(tpf, position);
            return;
        }
        if (watching) {
            // The kart is back on the road, far away from where it fell.
            watching = false;
            started = false;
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
        // A geyser is too fast for that, and the kart must not leave the picture.
        height = FastMath.clamp(height, position.y - RISES, position.y + SINKS);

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
        setFieldOfView(FIELD_OF_VIEW + 11f * widening);
    }

    /** @param angle from the bottom to the top of a usual screen. A very wide part of one shows less of that. */
    private void setFieldOfView(float angle) {
        float aspect = camera.getWidth() * (camera.getViewPortRight() - camera.getViewPortLeft())
                / (camera.getHeight() * (camera.getViewPortTop() - camera.getViewPortBottom()));
        float half = FastMath.tan(0.5f * angle * FastMath.DEG_TO_RAD);
        boolean isPart = camera.getViewPortTop() - camera.getViewPortBottom() < 1f;
        if (isPart && aspect > WIDE) {
            half *= FastMath.sqrt(WIDE / aspect);
        }
        camera.setFrustumPerspective(2f * FastMath.atan(half) * FastMath.RAD_TO_DEG, aspect, camera.getFrustumNear(),
                camera.getFrustumFar());
    }
}
