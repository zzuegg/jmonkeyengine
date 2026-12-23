package org.jmonkeyengine.games.shared.world;

import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingVolume;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.instancing.InstancedGeometry;
import java.util.function.BiFunction;

/**
 * Decides which instances of an instanced geometry are drawn.
 *
 * <p>The engine asks once for the view, once for each shadow map and once for each mirror image. This rule drops what
 * lies outside of them, chooses between the full and the light version of a model by distance, and leaves small things
 * out of mirror images. Shadows come from the same version of a model that the player sees.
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
    private final float detailDistance;

    /**
     * Creates the rule.
     *
     * @param viewer the camera of the player; others count as shadow maps if they have a parallel projection, and as
     *     mirrors if not
     * @param detailDistance how far away the full models are used
     */
    InstanceCulling(Camera viewer, float detailDistance) {
        this.viewer = viewer;
        this.detailDistance = detailDistance;
    }

    @Override
    public Boolean apply(Camera camera, Geometry geometry) {
        Integer value = geometry.getUserData(DETAIL);
        int detail = value == null ? 0 : value;
        boolean mirror = camera != viewer && !camera.isParallelProjection();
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
        if (bound instanceof BoundingBox) {
            BoundingBox box = (BoundingBox) bound;
            float size = Math.max(box.getXExtent(), Math.max(box.getYExtent(), box.getZExtent()));
            if (mirror && size < SMALLEST_MIRRORED || isTooSmall(box)) {
                return true;
            }
        }
        return plain.apply(camera, geometry);
    }

    private boolean isTooSmall(BoundingBox box) {
        float squared = box.getXExtent() * box.getXExtent() + box.getYExtent() * box.getYExtent()
                + box.getZExtent() * box.getZExtent();
        return squared < SMALLEST_SEEN * SMALLEST_SEEN * viewer.getLocation().distanceSquared(box.getCenter());
    }
}
