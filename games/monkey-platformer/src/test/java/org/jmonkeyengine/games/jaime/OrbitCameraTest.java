package org.jmonkeyengine.games.jaime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import java.util.List;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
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

    /** Four high walls around him, at a distance in which nothing can be seen. */
    private void buildShaft(int walls) {
        Node shaft = new Node();
        for (int i = 0; i < walls; i++) {
            Geometry wall = new Geometry("Wall", new Box(3, 9, .1f));
            float turn = i * FastMath.HALF_PI;
            wall.setLocalRotation(new Quaternion().fromAngleAxis(turn, Vector3f.UNIT_Y));
            wall.setLocalTranslation(-FastMath.sin(turn) * .8f, 0, -FastMath.cos(turn) * .8f);
            shaft.attachChild(wall);
        }
        shaft.updateGeometricState();
        world.add(CollisionMesh.of(shaft, Matrix4f.IDENTITY));
    }

    @Test
    void doesNotSpinInAShaft() {
        buildShaft(4);
        largestStep(2, false);
        assertEquals(0, camera.getYaw(), .01f);
    }

    @Test
    void goesAroundHimWhenAWallIsBehindHim() {
        buildShaft(1);
        largestStep(2, false);
        assertTrue(Math.abs(camera.getYaw()) > .4f && Math.abs(camera.getYaw()) < 2.5f, "looks to " + camera.getYaw());
        assertTrue(cam.getLocation().z > -.7f, "in the wall at " + cam.getLocation());
        float before = camera.getYaw();
        largestStep(1, false);
        assertEquals(before, camera.getYaw(), .01f, "it keeps turning");
    }

    @Test
    void getsPastAWallThoughTheSightIsRightAboveHim() {
        buildShaft(1);
        for (int i = 0; i < 180; i++) {
            camera.keepInView(new Vector3f(0, 2.3f, .4f));
            camera.update(cam, world, body, Vector3f.ZERO, TPF);
        }
        assertTrue(cam.getLocation().distance(new Vector3f(0, .95f, 0)) > 1.5f, "squeezed at " + cam.getLocation());
        assertTrue(cam.getLocation().z > -.7f, "in the wall at " + cam.getLocation());
    }

    @Test
    void showsATalkFromTheSideUnlessThereIsNoRoom() {
        Vector3f friend = new Vector3f(0, 0, 2);
        for (int i = 0; i < 90; i++) {
            camera.talkTo(friend);
            camera.update(cam, world, body, Vector3f.ZERO, TPF);
        }
        assertTrue(Math.abs(cam.getLocation().x) > 1.5f, "at " + cam.getLocation());
        camera.placeBehind(0);
        camera.update(cam, world, body, Vector3f.ZERO, TPF);
        assertEquals(0, cam.getLocation().x, .1f, "a new place needs a cut");
        buildShaft(4);
        for (int i = 0; i < 90; i++) {
            camera.talkTo(friend);
            camera.update(cam, world, body, Vector3f.ZERO, TPF);
        }
        assertTrue(Math.abs(cam.getLocation().x) < .7f && Math.abs(cam.getLocation().z) < .7f, "outside at " + cam.getLocation());
    }
}
