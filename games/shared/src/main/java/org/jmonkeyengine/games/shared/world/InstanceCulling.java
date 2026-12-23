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
 * instances whose shadow may reach into the view. On top of that it chooses between the full and the light version of
 * a model by distance, and leaves small things out of mirror images.
 */
public final class InstanceCulling implements BiFunction<Camera, Geometry, Boolean> {

    /** User data that says which version of a model a geometry is: one of the other constants. */
    public static final String DETAIL = "detail";
    /** The full version, for a short distance. */
    public static final int NEAR = 1;
    /** The light version, for a long distance and for mirror images. */
    public static final int FAR = 2;
    /** Something that manages its distance itself and is left out of mirror images. */
    public static final int GROUND_COVER = 3;

    private static final float SMALLEST_MIRRORED = 1.2f;
    /** Half the size by the distance: things smaller than about four pixels are left out. */
    private static final float SMALLEST_SEEN = .003f;

    private final BiFunction<Camera, Geometry, Boolean> plain = new InstancedGeometry.DefaultInstanceCullingFunction();
    private final Camera viewer;
    private final Vector3f lightDirection;
    private final float reach;
    private final float detailDistance;
    private final BoundingBox swept = new BoundingBox();
    private final Vector3f min = new Vector3f();
    private final Vector3f max = new Vector3f();

    /**
     * Creates the rule.
     *
     * @param viewer the camera of the player; all other cameras count as mirrors
     * @param lightDirection the direction that the light travels
     * @param reach the longest shadow, measured along the light
     * @param detailDistance how far away the full models are used
     */
    InstanceCulling(Camera viewer, Vector3f lightDirection, float reach, float detailDistance) {
        this.viewer = viewer;
        this.lightDirection = lightDirection;
        this.reach = reach;
        this.detailDistance = detailDistance;
    }

    @Override
    public Boolean apply(Camera camera, Geometry geometry) {
        Integer value = geometry.getUserData(DETAIL);
        int detail = value == null ? 0 : value;
        boolean mirror = camera != viewer;
        if (detail == GROUND_COVER) {
            return mirror;
        }
        if (detail != 0) {
            boolean far = mirror || viewer.getLocation().distanceSquared(geometry.getWorldTranslation())
                    > detailDistance * detailDistance;
            if (far != (detail == FAR)) {
                return true;
            }
        }
        BoundingVolume bound = geometry.getWorldBound();
        if (bound instanceof BoundingBox && isTooSmall((BoundingBox) bound)) {
            return true;
        }
        if (!(bound instanceof BoundingBox)) {
            return plain.apply(camera, geometry);
        }
        BoundingBox box = (BoundingBox) bound;
        if (mirror) {
            float size = Math.max(box.getXExtent(), Math.max(box.getYExtent(), box.getZExtent()));
            return size < SMALLEST_MIRRORED || plain.apply(camera, geometry);
        }
        ShadowMode mode = geometry.getShadowMode();
        if (!plain.apply(camera, geometry)) {
            return false;
        }
        return mode != ShadowMode.Cast && mode != ShadowMode.CastAndReceive || !shadowMayBeSeen(camera, box);
    }

    private boolean isTooSmall(BoundingBox box) {
        float squared = box.getXExtent() * box.getXExtent() + box.getYExtent() * box.getYExtent() + box.getZExtent() * box.getZExtent();
        return squared < SMALLEST_SEEN * SMALLEST_SEEN * viewer.getLocation().distanceSquared(box.getCenter());
    }

    private boolean shadowMayBeSeen(Camera camera, BoundingBox box) {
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
        boolean seen = camera.contains(swept) != FrustumIntersect.Outside;
        camera.setPlaneState(planes);
        return seen;
    }
}
