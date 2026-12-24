package monkeykart.app;

import com.jme3.asset.AssetManager;
import com.jme3.font.BitmapFont;
import com.jme3.font.BitmapText;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.ui.Picture;
import com.jme3.util.BufferUtils;
import java.util.ArrayList;
import java.util.List;
import monkeykart.race.Kart;
import monkeykart.race.Race;
import monkeykart.race.Wind;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;

/**
 * An arrow that shows where the wind blows to, seen from the kart, and what that means for the road ahead. While the
 * bells ring it already points to the next direction, and four lights count the beats.
 */
final class WindSign {

    private static final ColorRGBA FAST = new ColorRGBA().setAsSrgb(0.55f, 0.95f, 0.45f, 1f);
    private static final ColorRGBA SLOW = new ColorRGBA().setAsSrgb(1f, 0.52f, 0.25f, 1f);
    private static final ColorRGBA CREAM = new ColorRGBA().setAsSrgb(1f, 0.96f, 0.86f, 1f);
    private static final ColorRGBA DARK = new ColorRGBA().setAsSrgb(0.15f, 0.08f, 0.04f, 0.9f);
    /** Metres before a fork from which on the sign tells about its side road. */
    private static final float FORK_NEAR = 170f;
    /** From here on wind counts as coming from ahead or behind instead of from the side. */
    private static final float STRAIGHT = 0.45f;

    private final Race race;
    private final Kart player;
    private final Node node = new Node("Wind sign");
    private final Node arrow = new Node("Arrow");
    private final Material arrowColor;
    private final BitmapText label;
    private final List<Picture> beats = new ArrayList<>();
    private final Vector3f wind = new Vector3f();
    private float angle;

    WindSign(AssetManager assets, BitmapFont font, Race race, Kart player) {
        this.race = race;
        this.player = player;
        arrow.attachChild(arrow(assets, DARK, 5f));
        Geometry inner = arrow(assets, CREAM, 0f);
        arrowColor = inner.getMaterial();
        arrow.attachChild(inner);
        node.attachChild(arrow);
        label = new BitmapText(font);
        label.setSize(28f);
        node.attachChild(label);
        int count = race.track().definition().wind.warning;
        for (int i = 0; i < count; i++) {
            Picture light = new Picture("Beat");
            light.setImage(assets, "Interface/Race/Dot.png", true);
            light.setWidth(16f);
            light.setHeight(16f);
            light.setPosition((i - count / 2f) * 20f + 2f, -52f);
            beats.add(light);
            node.attachChild(light);
        }
    }

    /** @param edge how much larger it is on all sides */
    private static Geometry arrow(AssetManager assets, ColorRGBA color, float edge) {
        float shaft = 8f + edge;
        float head = 21f + 1.6f * edge;
        float neck = 2f - edge;
        float top = 32f + 1.6f * edge;
        float foot = -28f - edge;
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, BufferUtils.createFloatBuffer(-shaft, foot, 0f, shaft, foot, 0f, shaft, neck + edge, 0f,
                -shaft, neck + edge, 0f, -head, neck, 0f, head, neck, 0f, 0f, top, 0f));
        mesh.setBuffer(Type.Index, 3, BufferUtils.createShortBuffer((short) 0, (short) 1, (short) 2, (short) 0, (short) 2, (short) 3,
                (short) 4, (short) 5, (short) 6));
        mesh.updateBound();
        Geometry geometry = new Geometry("Arrow", mesh);
        Material material = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", color.clone());
        material.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        material.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(0f, 0f, edge > 0f ? 0f : 1f);
        return geometry;
    }

    Node node() {
        return node;
    }

    /** @return how far the sign reaches to each side of its middle */
    float halfWidth() {
        return Math.max(50f, label.getLineWidth() / 2f);
    }

    /** @param textScale how much larger small texts are than usual */
    void update(float tpf, float textScale) {
        Wind source = race.wind();
        float beat = race.beat();
        boolean isRinging = source.isRinging(beat);
        if (isRinging) {
            source.next(beat, wind);
        } else {
            source.settled(beat, wind);
        }
        float ahead = wind.x * FastMath.sin(player.yaw) + wind.z * FastMath.cos(player.yaw);
        float right = -wind.x * FastMath.cos(player.yaw) + wind.z * FastMath.sin(player.yaw);
        float wanted = FastMath.atan2(-right, ahead);
        angle += FastMath.normalize(wanted - angle, -FastMath.PI, FastMath.PI) * Math.min(1f, tpf * 9f);
        arrow.setLocalRotation(new Quaternion().fromAngles(0f, 0f, angle));
        float pulse = isRinging ? 1f + 0.16f * FastMath.abs(FastMath.cos(beat * FastMath.PI)) : 1f;
        arrow.setLocalScale(pulse * (source.strength() > 1f ? 1.15f : 1f));

        float left = source.untilTurn(beat);
        for (int i = 0; i < beats.size(); i++) {
            beats.get(i).setCullHint(isRinging && i < left ? Node.CullHint.Never : Node.CullHint.Always);
        }
        say(source, ahead, isRinging ? "SOON: " : "");
        label.setSize(28f * textScale);
        label.setLocalTranslation(-label.getLineWidth() / 2f, isRinging ? -54f : -38f, 1f);
    }

    /**
     * Tells whether the wind helps on this road, or on the one that begins at the next fork.
     *
     * @param ahead how much of the wind goes along with the kart, from -1 to 1
     * @param when what comes before the words about this road
     */
    private void say(Wind source, float ahead, String when) {
        Track track = race.track();
        float distance = player.place.distance;
        ColorRGBA color = CREAM;
        String words = "";
        if (source.openness(distance) > 0.2f) {
            boolean isWith = ahead > STRAIGHT;
            boolean isAgainst = ahead < -STRAIGHT;
            words = when + (isWith ? "TAILWIND" : isAgainst ? "HEADWIND" : "SIDE WIND");
            color = isWith ? FAST : isAgainst ? SLOW : CREAM;
        } else if (track.roadAt(distance) == 0) {
            float speed = Math.max(18f, player.speed());
            for (int road = 1; road <= track.sideRoadCount(); road++) {
                TrackDefinition.SideRoad side = track.definition().sideRoads.get(road - 1);
                float way = track.ahead(distance, track.at(0, side.from));
                if (side.windy && way >= 0f && way < FORK_NEAR) {
                    boolean isFast = source.gain(road, way / speed, speed) > 0f;
                    words = isFast ? "RIDGE ROAD: TAILWIND" : "RIDGE ROAD: HEADWIND";
                    color = isFast ? FAST : SLOW;
                }
            }
        }
        label.setText(words);
        label.setColor(color);
        arrowColor.setColor("Color", color);
    }
}
