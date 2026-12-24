package monkeykart.app;

import com.jme3.asset.AssetManager;
import com.jme3.font.BitmapFont;
import com.jme3.font.BitmapText;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import monkeykart.race.Kart;

/** The names of the other players above their karts. */
final class NameTags {

    private static final float SIZE = 24f;
    private static final float HEIGHT = 2.1f;
    /** Farther away a name begins to fade, and is gone at twice this distance. */
    private static final float FAR = 45f;
    private static final ColorRGBA CREAM = new ColorRGBA().setAsSrgb(1f, 0.96f, 0.86f, 1f);

    private final BitmapFont font;
    private final Node node = new Node("Names");
    private final Map<Kart, BitmapText> names = new LinkedHashMap<>();
    private final Vector3f point = new Vector3f();

    NameTags(AssetManager assets) {
        this.font = assets.loadFont("Interface/Fonts/Lilita48.fnt");
    }

    Node node() {
        return node;
    }

    void add(Kart kart, String name) {
        BitmapText text = new BitmapText(font);
        text.setSize(SIZE);
        text.setColor(CREAM);
        text.setText(name);
        names.put(kart, text);
        node.attachChild(text);
    }

    /**
     * @param positions where each kart is drawn
     * @param scale the size of a unit of the display in pixels
     * @param turn negative when the picture is mirrored
     */
    void update(Camera camera, Function<Kart, Vector3f> positions, float scale, float textScale, float turn) {
        for (Map.Entry<Kart, BitmapText> entry : names.entrySet()) {
            BitmapText text = entry.getValue();
            point.set(positions.apply(entry.getKey())).addLocal(0f, HEIGHT, 0f);
            float ahead = point.subtract(camera.getLocation()).dot(camera.getDirection());
            // While the picture turns over, nothing stays above its kart.
            boolean seen = Math.abs(turn) == 1f && ahead > 1f && ahead < 2f * FAR && entry.getKey().rescueTime <= 0f;
            text.setCullHint(seen ? CullHint.Never : CullHint.Always);
            if (seen) {
                camera.getScreenCoordinates(point, point);
                if (turn < 0f) {
                    point.x = camera.getWidth() - point.x;
                }
                float size = textScale * FastMath.clamp(18f / ahead, 0.7f, 1.2f);
                text.setLocalScale(size);
                text.setLocalTranslation(point.x / scale - text.getLineWidth() * size / 2f, point.y / scale, 0f);
                text.setAlpha(FastMath.clamp(2f - ahead / FAR, 0f, 1f) * 0.9f);
            }
        }
    }
}
