package org.jmonkeyengine.games.jaime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import java.util.List;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;
import org.junit.jupiter.api.Test;

/** Tests how the camera turns towards something that matters. */
class OrbitCameraTest {

    private static final float TPF = 1 / 60f;

    private final CollisionWorld world = new CollisionWorld();
    private final PlayerBody body = new PlayerBody(world, List.of(), (event, strength) -> { });
    private final Camera cam = new Camera(640, 360);
    private final OrbitCamera camera = new OrbitCamera();
    private final Vector3f east = new Vector3f(12, 0, 0);

    private float largestStep(float seconds, boolean show) {
        float largest = 0;
        for (int i = 0; i < seconds * 60; i++) {
            float before = camera.getYaw();
            if (show) {
                camera.keepInView(east);
            }
            camera.update(cam, world, body, Vector3f.ZERO, TPF);
            largest = Math.max(largest, Math.abs(camera.getYaw() - before));
        }
        return largest;
    }

    @Test
    void easesThereAndBack() {
        cam.setFrustumPerspective(58, 640f / 360, .1f, 1200);
        assertTrue(largestStep(2, true) < .05f, "it jumps");
        assertEquals(FastMath.HALF_PI, camera.getYaw(), .01f);
        Vector3f seen = cam.getScreenCoordinates(east);
        assertTrue(seen.x > 0 && seen.x < 640 && seen.y > 0 && seen.y < 360 && seen.z < 1, "seen at " + seen);
        assertTrue(largestStep(2, false) < .05f, "it jumps back");
        assertEquals(0, camera.getYaw(), .01f);
    }

    @Test
    void givesWayToThePlayer() {
        largestStep(2, true);
        float before = camera.getYaw();
        camera.turn(.01f, 0);
        assertEquals(before + .01f, camera.getYaw(), 1e-4f);
        largestStep(.5f, true);
        assertEquals(before + .01f, camera.getYaw(), 1e-4f);
    }
}
