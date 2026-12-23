package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.List;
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
        flakes = new Weather("Snowfall", world, Weather.flakes(FLAKES, 8L), material, FALL_SPEED);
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
