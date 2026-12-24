package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.List;
import java.util.Random;
import monkeykart.race.Snow;

/** The ruts in the snow on the road, and the snow that falls. */
final class SnowView {

    private static final int FLAKES = 520;
    private static final float FALL_SPEED = 1.7f;
    /** Seconds between two pictures of the ruts. */
    private static final float PAUSE = 0.05f;

    private final Snow snow;
    private final Image picture;
    private final Weather flakes;
    private float wait;

    SnowView(AssetManager assets, Node world, Snow snow, TrackView track) {
        this.snow = snow;
        ByteBuffer data = BufferUtils.createByteBuffer(Snow.COLUMNS * snow.rows());
        picture = new Image(Image.Format.Luminance8, Snow.COLUMNS, snow.rows(), data, ColorSpace.Linear);
        Texture2D map = new Texture2D(picture);
        map.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        map.setMagFilter(Texture.MagFilter.Bilinear);
        map.setWrap(Texture.WrapAxis.S, Texture.WrapMode.EdgeClamp);
        map.setWrap(Texture.WrapAxis.T, Texture.WrapMode.Repeat);
        draw();
        track.showSnow(map, Snow.COLUMNS * Snow.COLUMN);

        Material material = new Material(assets, "MatDefs/Snowfall.j3md");
        Blending.cover(material);
        flakes = new Weather("Snowfall", world, flakes(), material, FALL_SPEED);
    }

    private static Mesh flakes() {
        Random random = new Random(8L);
        FloatBuffer positions = BufferUtils.createFloatBuffer(FLAKES * 12);
        FloatBuffer corners = BufferUtils.createFloatBuffer(FLAKES * 8);
        IntBuffer indices = BufferUtils.createIntBuffer(FLAKES * 6);
        for (int i = 0; i < FLAKES; i++) {
            float x = random.nextFloat() * Weather.BLOCK;
            float y = random.nextFloat() * Weather.BLOCK;
            float z = random.nextFloat() * Weather.BLOCK;
            for (int k = 0; k < 4; k++) {
                positions.put(x).put(y).put(z);
            }
            corners.put(-1f).put(-1f).put(1f).put(-1f).put(1f).put(1f).put(-1f).put(1f);
            int v = i * 4;
            indices.put(v).put(v + 1).put(v + 2).put(v).put(v + 2).put(v + 3);
        }
        positions.flip();
        corners.flip();
        indices.flip();
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, positions);
        mesh.setBuffer(Type.TexCoord, 2, corners);
        mesh.setBuffer(Type.Index, 3, indices);
        mesh.updateBound();
        return mesh;
    }

    private void draw() {
        ByteBuffer data = picture.getData(0);
        data.clear();
        for (int r = 0; r < snow.rows(); r++) {
            for (int c = 0; c < Snow.COLUMNS; c++) {
                data.put((byte) Math.round(255f * snow.at(r, c)));
            }
        }
        data.flip();
        picture.setUpdateNeeded();
    }

    /** @param cameras where the pictures are taken from */
    void update(float tpf, List<Vector3f> cameras) {
        wait -= tpf;
        if (wait <= 0f) {
            wait = PAUSE;
            draw();
        }
        flakes.update(tpf, cameras);
    }
}
