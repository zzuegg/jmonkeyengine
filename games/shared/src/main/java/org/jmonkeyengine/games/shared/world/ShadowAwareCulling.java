package org.jmonkeyengine.games.shared.world;

import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingVolume;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Camera.FrustumIntersect;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.instancing.InstancedGeometry;
import java.util.function.BiFunction;

/**
 * Decides which instances of an instanced geometry are drawn.
 *
 * <p>The engine collects the visible instances once per view and reuses them for the shadow maps. Its own rule drops
 * everything outside the view, so the shadow of a palm behind the camera would disappear. This rule also keeps
 * instances whose shadow may reach into the view.
 */
final class ShadowAwareCulling implements BiFunction<Camera, Geometry, Boolean> {

    private final BiFunction<Camera, Geometry, Boolean> plain = new InstancedGeometry.DefaultInstanceCullingFunction();
    private final Vector3f lightDirection;
    private final float reach;
    private final BoundingBox swept = new BoundingBox();
    private final Vector3f min = new Vector3f();
    private final Vector3f max = new Vector3f();

    /**
     * Creates the rule.
     *
     * @param lightDirection the direction that the light travels
     * @param reach the longest shadow, measured along the light
     */
    ShadowAwareCulling(Vector3f lightDirection, float reach) {
        this.lightDirection = lightDirection;
        this.reach = reach;
    }

    @Override
    public Boolean apply(Camera camera, Geometry geometry) {
        if (!plain.apply(camera, geometry)) {
            return false;
        }
        ShadowMode mode = geometry.getShadowMode();
        BoundingVolume bound = geometry.getWorldBound();
        if ((mode != ShadowMode.Cast && mode != ShadowMode.CastAndReceive) || !(bound instanceof BoundingBox)) {
            return true;
        }
        BoundingBox box = (BoundingBox) bound;
        box.getMin(min);
        box.getMax(max);
        for (int axis = 0; axis < 3; axis++) {
            float shift = lightDirection.get(axis) * reach;
            min.set(axis, min.get(axis) + Math.min(shift, 0));
            max.set(axis, max.get(axis) + Math.max(shift, 0));
        }
        swept.setMinMax(min, max);
        int planes = camera.getPlaneState();
        camera.setPlaneState(0);
        boolean outside = camera.contains(swept) == FrustumIntersect.Outside;
        camera.setPlaneState(planes);
        return outside;
    }
}
