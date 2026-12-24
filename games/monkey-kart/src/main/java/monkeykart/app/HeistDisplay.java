package monkeykart.app;

import com.jme3.asset.AssetManager;
import com.jme3.font.BitmapFont;
import com.jme3.font.BitmapText;
import com.jme3.material.Material;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.ui.Picture;
import com.jme3.util.BufferUtils;
import java.util.List;
import java.util.function.Function;
import monkeykart.race.Heist;
import monkeykart.race.Kart;
import monkeykart.race.Race;
import monkeykart.view.Driver;
import org.jmonkeyengine.games.shared.controls.PlayerControls;

/** What only Mango Heist shows: points, the way to the mango, and who belongs to which team. */
final class HeistDisplay {

    /** The player's own team, and the others. Their marks differ in shape as well. */
    static final ColorRGBA OURS = new ColorRGBA().setAsSrgb(0.30f, 0.93f, 0.86f, 1f);
    static final ColorRGBA THEIRS = new ColorRGBA().setAsSrgb(1f, 0.45f, 0.38f, 1f);

    private static final String PICTURE = "Interface/Items/GOLDEN_MANGO.png";
    private static final float ICON = 84f;
    private static final float POINTER = 46f;
    /** How close the pointer comes to the edges. */
    private static final float EDGE = 78f;
    /** How far below the upper edge it may be at most. */
    private static final float TOP = 235f;
    /** Along the road. Farther away it shows the way there, closer the mango itself. */
    private static final float NEAR = 90f;
    private static final float LOOK_AHEAD = 25f;
    /** Farther away a mark begins to fade, and is gone at twice this distance. */
    private static final float FAR = 45f;
    private static final ColorRGBA GOLD = new ColorRGBA().setAsSrgb(1f, 0.8f, 0.24f, 1f);
    private static final ColorRGBA CREAM = new ColorRGBA().setAsSrgb(1f, 0.96f, 0.86f, 1f);
    private static final ColorRGBA DARK = new ColorRGBA().setAsSrgb(0.15f, 0.08f, 0.04f, 1f);

    private final AssetManager assets;
    private final Race race;
    private final PlayerControls<KartAction> controls;
    private final Heist heist;
    private final Kart player;
    private final int team;
    private final List<Driver> drivers;
    private final Node node = new Node("Mango Heist");
    private final BitmapText[] points = new BitmapText[2];
    private final BitmapText[] sides = new BitmapText[2];
    private final Picture icon;
    private final BitmapText way;
    private final BitmapText goal;
    private final BitmapText hint;
    private final Node pointer = new Node("Pointer");
    private final Mark arrow;
    private final BitmapText distance;
    private final Mark[] marks;
    private final String rules;
    private final Vector3f point = new Vector3f();
    private boolean isMirrored;
    private float textScale = 1f;
    /** The size of the page. */
    private float width = 1280f;
    private float height = 720f;
    private float pop;
    private int popping;

    /** A flat shape with a dark edge. */
    private static final class Mark {
        private final Node node = new Node("Mark");
        private final Material face;
        private final Material edge;

        private Mark(AssetManager assets, float[] corners, ColorRGBA color) {
            edge = add(assets, corners, 1.45f, DARK, 0f);
            face = add(assets, corners, 1f, color, 0.5f);
        }

        private Material add(AssetManager assets, float[] corners, float scale, ColorRGBA color, float layer) {
            Mesh mesh = new Mesh();
            float[] positions = new float[corners.length / 2 * 3];
            for (int i = 0; i < corners.length / 2; i++) {
                positions[i * 3] = corners[i * 2] * scale;
                positions[i * 3 + 1] = corners[i * 2 + 1] * scale;
                positions[i * 3 + 2] = layer;
            }
            mesh.setMode(Mesh.Mode.TriangleFan);
            mesh.setBuffer(Type.Position, 3, BufferUtils.createFloatBuffer(positions));
            mesh.updateBound();
            Material material = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
            material.setColor("Color", color.clone());
            material.getAdditionalRenderState().setBlendMode(com.jme3.material.RenderState.BlendMode.Alpha);
            material.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
            Geometry geometry = new Geometry("Mark", mesh);
            geometry.setMaterial(material);
            node.attachChild(geometry);
            return material;
        }

        private void setAlpha(float alpha) {
            ((ColorRGBA) face.getParamValue("Color")).a = alpha;
            ((ColorRGBA) edge.getParamValue("Color")).a = alpha;
        }
    }

    HeistDisplay(AssetManager assets, Race race, Kart player, List<Driver> drivers,
            PlayerControls<KartAction> controls) {
        this.controls = controls;
        this.assets = assets;
        this.race = race;
        this.heist = race.heist();
        this.player = player;
        this.team = Heist.teamOf(player);
        this.drivers = drivers;
        BitmapFont font = assets.loadFont("Interface/Fonts/Lilita48.fnt");
        BitmapFont largeFont = assets.loadFont("Interface/Fonts/Lilita120.fnt");
        for (int i = 0; i < 2; i++) {
            points[i] = text(largeFont, 86f, i == 0 ? OURS : THEIRS, node);
            sides[i] = text(font, 24f, i == 0 ? OURS : THEIRS, node);
            sides[i].setText(i == 0 ? "YOUR TEAM" : "RIVALS");
        }
        icon = picture(ICON);
        node.attachChild(icon);
        way = text(font, 26f, CREAM, node);
        goal = text(font, 34f, CREAM, node);
        hint = text(font, 26f, GOLD, node);
        pointer.attachChild(picture(POINTER));
        distance = text(font, 24f, GOLD, pointer);
        arrow = new Mark(assets, new float[]{0f, -9f, 10f, 7f, -10f, 7f}, GOLD);
        pointer.attachChild(arrow.node);
        node.attachChild(pointer);
        rules = rules();
        marks = new Mark[race.karts().size()];
        for (Kart kart : race.karts()) {
            if (kart == player) {
                continue;
            }
            float[] shape = isOurs(kart) ? new float[]{0f, -9f, 11f, 8f, -11f, 8f}
                    : new float[]{0f, -10f, 10f, 0f, 0f, 10f, -10f, 0f};
            Mark mark = new Mark(assets, shape, isOurs(kart) ? OURS : THEIRS);
            marks[kart.index] = mark;
            node.attachChild(mark.node);
        }
    }

    Node node() {
        return node;
    }

    boolean isOurs(Kart kart) {
        return Heist.teamOf(kart) == team;
    }

    static BitmapText text(BitmapFont font, float size, ColorRGBA color, Node parent) {
        BitmapText text = new BitmapText(font);
        text.setSize(size);
        text.setColor(color);
        parent.attachChild(text);
        return text;
    }

    Picture picture(float size) {
        Picture picture = new Picture(PICTURE);
        picture.setImage(assets, PICTURE, true);
        picture.setWidth(size);
        picture.setHeight(size);
        return picture;
    }

    /** A team has got a point. */
    void scored(Kart kart) {
        popping = isOurs(kart) ? 0 : 1;
        pop = 1f;
    }

    void setTextScale(float scale) {
        if (scale == textScale) {
            return;
        }
        textScale = scale;
        for (BitmapText side : sides) {
            side.setSize(24f * scale);
        }
        way.setSize(26f * scale);
        goal.setSize(34f * scale);
        hint.setSize(26f * scale);
        distance.setSize(24f * scale);
    }

    /** @return what the clock shows */
    String clock() {
        float now = player.finished ? player.finishTime : race.clock();
        // The time stands still at 0 for whoever has won when it was up.
        return now < Heist.LIMIT || heist.winner() >= 0 ? RaceDisplay.formatTime(Heist.LIMIT - Math.max(0f, now))
                : "NEXT POINT WINS  " + RaceDisplay.formatTime(Math.max(0f, Heist.LAST_LIMIT - now));
    }

    /** @param width the width of the page */
    void update(float tpf, float width, float height) {
        this.width = width;
        this.height = height;
        pop = Math.max(0f, pop - tpf * 1.6f);
        float middle = width / 2f;
        for (int i = 0; i < 2; i++) {
            points[i].setText(Integer.toString(heist.points(i == 0 ? team : 1 - team)));
            float grow = i == popping ? 1f + 0.5f * pop : 1f;
            points[i].setLocalScale(grow);
            float x = middle + (i == 0 ? -84f : 84f);
            points[i].setLocalTranslation(x - points[i].getLineWidth() * grow / 2f, height - 10f, 0f);
            float half = sides[i].getLineWidth() / 2f;
            sides[i].setLocalTranslation(middle + (i == 0 ? -122f - 2f * half : 122f), height - 42f, 0f);
        }
        icon.setPosition(middle - ICON / 2f, height - ICON - 14f);

        Kart carrier = heist.carrier();
        String words = "";
        if (carrier != null) {
            words = nameOf(carrier) + ": " + Math.max(0, (int) heist.distanceLeft()) + " m to the line";
        } else if (heist.winner() < 0) {
            words = heist.isFlying() ? "In the air!" : "Who gets it?";
        }
        way.setText(words);
        way.setColor(carrier == null ? CREAM : isOurs(carrier) ? OURS : THEIRS);
        way.setLocalTranslation(middle - way.getLineWidth() / 2f, height - ICON - 18f, 0f);

        goal.setText(rules);
        goal.setCullHint(race.clock() < 1.5f ? CullHint.Never : CullHint.Always);
        goal.setLocalTranslation(middle - goal.getLineWidth() / 2f, 0.35f * height, 0f);

        hint.setCullHint(carrier == player ? CullHint.Never : CullHint.Always);
        if (carrier == player) {
            Kart partner = heist.partnerOf(player);
            hint.setText(controls.nameOf(KartAction.ITEM, "Item button") + ": throw " + (partner != null
                    ? "to " + nameOf(partner) : player.input.lookBack ? "back" : "ahead"));
            hint.setLocalTranslation(28f, height - 226f, 0f);
        }
    }

    /** @return what to do and with whom, the partners at this computer first */
    private String rules() {
        StringBuilder partners = new StringBuilder();
        for (int i = race.karts().size() - 1; i >= 0; i--) {
            Kart kart = race.karts().get(i);
            if (kart != player && isOurs(kart)) {
                partners.append(partners.length() == 0 ? "" : ", ").append(nameOf(kart));
            }
        }
        return "Your partners: " + partners + "\nBring the golden mango over the line.\nTouch rivals to steal it. "
                + Heist.GOAL + " points win.";
    }

    private String nameOf(Kart kart) {
        return kart == player ? "You" : drivers.get(kart.index).label.split(" ")[0];
    }

    /**
     * Points at things in the race.
     *
     * @param positions where each kart is drawn
     * @param mango where the mango is drawn
     * @param page where the page begins on the screen, and the size of a unit in pixels as z
     */
    void point(Camera camera, Function<Kart, Vector3f> positions, Vector3f mango, Vector3f page) {
        for (Kart kart : race.karts()) {
            Mark mark = marks[kart.index];
            if (mark == null) {
                continue;
            }
            // Above the mango, if this kart has it.
            point.set(positions.apply(kart)).addLocal(0f, kart == heist.carrier() ? 3.4f : 2.2f, 0f);
            float ahead = ahead(camera, point);
            boolean seen = ahead > 1f && ahead < 2f * FAR && kart.rescueTime <= 0f && !race.isOver();
            if (seen) {
                camera.getScreenCoordinates(point, point);
                point.x = mirrored(point.x, page);
                // The page of another player may be beside this one.
                seen = point.x > page.x && point.x < page.x + width * page.z && point.y > page.y
                        && point.y < page.y + height * page.z;
            }
            mark.node.setCullHint(seen ? CullHint.Never : CullHint.Always);
            if (seen) {
                mark.node.setLocalTranslation((point.x - page.x) / page.z, (point.y - page.y) / page.z, -1f);
                mark.node.setLocalScale(textScale * FastMath.clamp(18f / ahead, 0.7f, 1.2f));
                mark.setAlpha(FastMath.clamp(2f - ahead / FAR, 0f, 1f) * 0.95f);
            }
        }
        boolean isNeeded = heist.carrier() != player && heist.winner() < 0;
        pointer.setCullHint(isNeeded ? CullHint.Never : CullHint.Always);
        if (isNeeded) {
            pointAt(camera, mango, page);
        }
    }

    /** Tells whether the picture of the race is mirrored, which the display is not. */
    void setMirrored(boolean isMirrored) {
        this.isMirrored = isMirrored;
    }

    /** @return where something is seen that the camera has at x, in pixels */
    private float mirrored(float x, Vector3f page) {
        return isMirrored ? 2f * page.x + width * page.z - x : x;
    }

    private static float ahead(Camera camera, Vector3f place) {
        return (place.x - camera.getLocation().x) * camera.getDirection().x
                + (place.y - camera.getLocation().y) * camera.getDirection().y
                + (place.z - camera.getLocation().z) * camera.getDirection().z;
    }

    private void pointAt(Camera camera, Vector3f mango, Vector3f page) {
        float gap = heist.gapFrom(player);
        // Nobody should turn around for something that is far behind, because forward leads there as well.
        float metres = gap < -NEAR ? gap + race.track().length() : Math.abs(gap);
        if (Math.abs(gap) > NEAR) {
            pointAlongTheRoad(camera);
        } else {
            pointStraight(camera, mango, page);
        }
        distance.setText(Math.round(metres) + " m");
        // Beside the picture, where there is room.
        boolean onRight = pointer.getLocalTranslation().x > width - 180f;
        distance.setLocalTranslation(onRight ? -30f - distance.getLineWidth() : 30f, distance.getLineHeight() / 2f, 0f);
    }

    /** Shows below the points where the road goes that leads to the mango. */
    private void pointAlongTheRoad(Camera camera) {
        race.track().point(race.track().wrap(player.place.distance + LOOK_AHEAD), player.place.side, point);
        point.subtractLocal(player.position);
        float forward = point.x * camera.getDirection().x + point.z * camera.getDirection().z;
        float left = (isMirrored ? -1f : 1f) * (point.x * camera.getLeft().x + point.z * camera.getLeft().z);
        place(width / 2f, height - TOP, FastMath.PI + FastMath.atan2(left, forward));
    }

    private void pointStraight(Camera camera, Vector3f mango, Vector3f page) {
        float ahead = ahead(camera, mango);
        point.set(mango).addLocal(0f, 1.6f, 0f);
        float x;
        float y;
        if (ahead > 0.5f) {
            camera.getScreenCoordinates(point, point);
            x = (mirrored(point.x, page) - page.x) / page.z;
            y = (point.y - page.y) / page.z + 44f;
        } else {
            // Behind the camera, so it is shown at the bottom, on the side where it is.
            point.subtractLocal(camera.getLocation());
            float right = (isMirrored ? 1f : -1f) * point.dot(camera.getLeft());
            x = width / 2f + width / 2f * FastMath.clamp(right / Math.max(1f, -ahead), -1f, 1f);
            y = -EDGE;
        }
        // Below the points and above the lower edge.
        float shownY = FastMath.clamp(y, EDGE, height - TOP);
        // At the lower right is the map.
        float shownX = FastMath.clamp(x, EDGE, width - (shownY < 270f ? 270f : EDGE));
        // The pointer keeps this distance from what it points at.
        float target = y - 44f;
        boolean isAbove = shownX == x && target < shownY && target > 0f;
        place(shownX, shownY, isAbove ? 0f : FastMath.atan2(target - shownY, x - shownX) + FastMath.HALF_PI);
    }

    /** @param angle where the arrow points, 0 being down and a quarter turn being right */
    private void place(float x, float y, float angle) {
        pointer.setLocalTranslation(x, y, 0f);
        pointer.getChild(PICTURE).setLocalTranslation(-POINTER / 2f, -POINTER / 2f, 0f);
        arrow.node.setLocalRotation(new Quaternion().fromAngleAxis(angle, Vector3f.UNIT_Z));
        arrow.node.setLocalTranslation(FastMath.sin(angle) * 36f, -FastMath.cos(angle) * 36f, 0f);
    }
}
