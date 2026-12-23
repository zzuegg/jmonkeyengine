package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.bounding.BoundingBox;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import org.jmonkeyengine.games.jaime.Session;

/** What a body of water looks like. The level draws it with {@link HangingWaterFilter}, a test level as something blue. */
final class WaterShape {

    private static final ColorRGBA BLUE = new ColorRGBA(.08f, .42f, .75f, .42f);
    /** The light in the water where nothing else is said. */
    static final Vector3f DAYLIGHT = new Vector3f(.05f, .42f, .44f);

    private enum Kind { BOX, BALL, COLUMN, RIVER }

    private final Kind kind;
    private final Vector3f middle = new Vector3f();
    private final Vector3f size = new Vector3f();              // half of it
    private final Vector3f out = new Vector3f(0, 1, 0);
    private final Vector3f tint = DAYLIGHT.clone();
    private final BoundingBox bound = new BoundingBox();
    private float roughness = .12f;
    private float sky = 1;
    private boolean there = true;
    private Geometry plain;

    private WaterShape(Session session, Kind kind, Mesh mesh) {
        this.kind = kind;
        TempleRules rules = (TempleRules) session.getRules();
        rules.getShapes().add(this);
        if (rules.isTest() && mesh != null) {
            Material m = new Material(session.getAssets(), "Common/MatDefs/Misc/Unshaded.j3md");
            m.setColor("Color", BLUE);
            m.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
            m.getAdditionalRenderState().setDepthWrite(false);
            m.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
            plain = new Geometry("Water", mesh);
            plain.setMaterial(m);
            plain.setQueueBucket(Bucket.Transparent);
            session.getScene().attachChild(plain);
        }
    }

    static WaterShape box(Session session) {
        return new WaterShape(session, Kind.BOX, new Box(1, 1, 1));
    }

    static WaterShape ball(Session session, float radius) {
        WaterShape s = new WaterShape(session, Kind.BALL, new Sphere(16, 24, 1));
        s.size.set(radius, radius, radius);
        return s;
    }

    static WaterShape column(Session session, float radius) {
        WaterShape s = new WaterShape(session, Kind.COLUMN, new Cylinder(2, 24, 1, 2, true));
        s.size.set(radius, 0, radius);
        if (s.plain != null) {
            s.plain.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_X));
        }
        return s;
    }

    /** @param out x start, y sweep, z turns */
    static WaterShape river(Session session, Vector3f middle, float ring, float tube, float depth, Vector3f out) {
        WaterShape s = new WaterShape(session, Kind.RIVER, null);
        s.middle.set(middle);
        s.size.set(ring, tube, depth);
        s.out.set(out);
        s.sky = 0;
        return s;
    }

    /**
     * How the water is lit.
     *
     * @param tint the light in it
     * @param sky 1 if it lies under the open sky, 0 in a hall
     */
    WaterShape light(Vector3f tint, float sky) {
        this.tint.set(tint);
        this.sky = sky;
        return this;
    }

    void show(boolean there) {
        this.there = there;
        if (plain != null) {
            plain.setCullHint(there ? CullHint.Inherit : CullHint.Always);
        }
    }

    void remove(Session session) {
        ((TempleRules) session.getRules()).getShapes().remove(this);
        if (plain != null) {
            plain.removeFromParent();
        }
    }

    /** Moves a box. */
    void place(Vector3f low, Vector3f high, Vector3f out) {
        middle.set(low).addLocal(high).multLocal(.5f);
        size.set(high).subtractLocal(low).multLocal(.5f);
        this.out.set(out);
        moved(1);
    }

    /** Moves a ball. */
    void place(Vector3f at, float wobble) {
        middle.set(at);
        roughness = .15f + wobble * .5f;
        moved(1);
    }

    /** Sets how high a column stands. */
    void place(Vector3f foot, float height, float roughness) {
        size.y = height / 2;
        middle.set(foot).addLocal(0, height / 2, 0);
        this.roughness = roughness;
        moved(1);
    }

    /** @param roughness from about .1 for calm water to 1 for wild one */
    void setRoughness(float roughness) {
        this.roughness = roughness;
    }

    private void moved(float scale) {
        if (plain != null) {
            plain.setLocalTranslation(middle);
            plain.setLocalScale(kind == Kind.COLUMN ? new Vector3f(size.x, size.z, size.y) : size);
        }
    }

    boolean isVisible(Camera camera) {
        if (!there) {
            return false;
        }
        bound.setCenter(middle);
        if (kind == Kind.RIVER) {
            bound.setXExtent(size.x + size.y);
            bound.setYExtent(size.y);
            bound.setZExtent(size.x + size.y);
            return camera.getLocation().y < middle.y + size.y + 2; // nobody sees into the tunnel from above
        }
        bound.setXExtent(size.x);
        bound.setYExtent(size.y);
        bound.setZExtent(size.z);
        int planes = camera.getPlaneState();
        camera.setPlaneState(0);
        boolean visible = camera.contains(bound) != Camera.FrustumIntersect.Outside;
        camera.setPlaneState(planes);
        return visible;
    }

    float distance(Vector3f eye) {
        return kind == Kind.RIVER ? 0 : bound.distanceToEdge(eye);
    }

    /** Fills in what the shader needs. */
    void write(Vector4f[][] to, int i) {
        to[0][i].set(middle.x, middle.y, middle.z, kind.ordinal());
        to[1][i].set(size.x, size.y, size.z, roughness);
        to[2][i].set(out.x, out.y, out.z, sky);
        to[3][i].set(tint.x, tint.y, tint.z, 0);
    }
}
