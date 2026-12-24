package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.shape.Torus;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import monkeykart.race.Meddler;
import monkeykart.race.Meddler.Card;

/** What the cards of a race do to the world: rain, and a rubber ring around each kart. */
final class MeddlerView {

    private static final int DROPS = 420;
    private static final float FALL_SPEED = 23f;
    private static final ColorRGBA WATER = new ColorRGBA(0.75f, 0.88f, 1f, 1f);

    private final Meddler meddler;
    private final Weather rain;
    private final Material water;
    private final List<Geometry> rings = new ArrayList<>();
    private float wet;
    private float ringSize;

    MeddlerView(AssetManager assets, Node world, Meddler meddler, List<KartView> karts) {
        this.meddler = meddler;
        water = new Material(assets, "MatDefs/Rain.j3md");
        Blending.cover(water);
        rain = new Weather("Rain", world, drops(), water, FALL_SPEED);

        Mesh ring = new Torus(28, 10, 0.13f, 1f);
        for (KartView kart : karts) {
            Material rubber = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
            boolean isRed = kart.kart().index % 2 == 0;
            rubber.setColor("BaseColor", isRed ? new ColorRGBA(0.75f, 0.05f, 0.03f, 1f) : new ColorRGBA(0.03f, 0.4f, 0.75f, 1f));
            rubber.setFloat("Metallic", 0f);
            rubber.setFloat("Roughness", 0.38f);
            Geometry geometry = new Geometry("Bumper", ring);
            geometry.setMaterial(rubber);
            geometry.rotate(FastMath.HALF_PI, 0f, 0f);
            geometry.setLocalTranslation(0f, 0.34f, 0f);
            geometry.setShadowMode(ShadowMode.CastAndReceive);
            rings.add(geometry);
            kart.node().attachChild(geometry);
        }
    }

    /** @return thin upright strips, which fade out towards the top */
    private static Mesh drops() {
        Random random = new Random(5L);
        FloatBuffer positions = BufferUtils.createFloatBuffer(DROPS * 9);
        FloatBuffer colors = BufferUtils.createFloatBuffer(DROPS * 12);
        for (int i = 0; i < DROPS; i++) {
            float x = random.nextFloat() * Weather.BLOCK;
            float y = random.nextFloat() * Weather.BLOCK;
            float z = random.nextFloat() * Weather.BLOCK;
            float angle = random.nextFloat() * FastMath.PI;
            float dx = 0.015f * FastMath.cos(angle);
            float dz = 0.015f * FastMath.sin(angle);
            float length = 0.7f + 0.6f * random.nextFloat();
            positions.put(x - dx).put(y).put(z - dz).put(x + dx).put(y).put(z + dz).put(x + 0.05f).put(y + length).put(z);
            for (int k = 0; k < 3; k++) {
                colors.put(1f).put(1f).put(1f).put(k < 2 ? 0.8f : 0.1f);
            }
        }
        positions.flip();
        colors.flip();
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, positions);
        mesh.setBuffer(Type.Color, 4, colors);
        mesh.updateBound();
        return mesh;
    }

    /** @return from 0 to 1, how much it rains */
    float wetness() {
        return wet < 0.02f ? 0f : wet > 0.98f ? 1f : wet;
    }

    /** @param cameras where the pictures are taken from */
    void update(float tpf, List<Vector3f> cameras) {
        float change = Math.min(1f, tpf * 1.6f);
        wet += ((meddler.active() == Card.RAIN ? 1f : 0f) - wet) * change;
        rain.setVisible(wet > 0.02f);
        if (wet > 0.02f) {
            water.setColor("Color", new ColorRGBA(WATER.r, WATER.g, WATER.b, wet));
            rain.update(tpf, cameras);
        }
        ringSize += ((meddler.active() == Card.BUMPERS ? 1f : 0f) - ringSize) * Math.min(1f, tpf * 7f);
        for (Geometry ring : rings) {
            ring.setCullHint(ringSize > 0.03f ? CullHint.Inherit : CullHint.Always);
            ring.setLocalScale(1.02f * ringSize, 1.38f * ringSize, 1f);
        }
    }
}
