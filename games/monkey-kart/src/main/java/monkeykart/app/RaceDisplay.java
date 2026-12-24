package monkeykart.app;

import com.jme3.asset.AssetManager;
import com.jme3.font.BitmapFont;
import com.jme3.font.BitmapText;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.ui.Picture;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import monkeykart.race.Heist;
import monkeykart.race.ItemType;
import monkeykart.race.Kart;
import monkeykart.race.Parcel;
import monkeykart.race.Race;
import monkeykart.race.RaceEvent;
import monkeykart.race.Trick;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;
import monkeykart.view.Driver;
import org.jmonkeyengine.games.shared.controls.PlayerControls;

/** Place, laps, time, item and map on top of the race. Laid out on a page 720 units high. */
final class RaceDisplay {

    private static final float MARGIN = 28f;
    private static final float MAP_SIZE = 190f;
    private static final float LANTERN_WIDTH = 93f;
    private static final float LANTERN_HEIGHT = 120f;
    private static final ColorRGBA OPEN_ROAD = new ColorRGBA().setAsSrgb(1f, 0.6f, 0.2f, 1f);
    private static final ColorRGBA CLOSED_ROAD = new ColorRGBA().setAsSrgb(0.45f, 0.38f, 0.34f, 0.8f);
    private static final ColorRGBA GOLD = new ColorRGBA().setAsSrgb(1f, 0.8f, 0.24f, 1f);
    private static final ColorRGBA CREAM = new ColorRGBA().setAsSrgb(1f, 0.96f, 0.86f, 1f);
    private static final String TOUCH = "TOUCH SOMEONE!";
    private static final String[] ORDINALS = {"st", "nd", "rd", "th"};

    private final AssetManager assets;
    private final Race race;
    private final Kart player;
    private final List<Driver> drivers;
    private final Node node = new Node("Race display");
    private final BitmapFont font;
    private final BitmapFont largeFont;
    private final BitmapText place;
    private final BitmapText placeEnding;
    private final BitmapText lap;
    private final BitmapText time;
    /** The side roads on the map, by their numbers. */
    private final Map<Integer, Material> sideLines = new HashMap<>();
    private final BitmapText message;
    private final float messageSize;
    /** Whether the message tells who has the golden mango, which is soon no longer true. */
    private boolean isNews;
    private final BitmapText count;
    private final Node slot = new Node("Item");
    private final Picture icon;
    private final Map<ItemType, Material> icons = new HashMap<>();
    private final Node lantern = new Node("Lantern");
    private final Picture lanternFull;
    private final BitmapText abilityName;
    private final PlayerControls<KartAction> controls;
    /** What the race waits for, or null. */
    private String waiting;
    /** The times of the laps so far, in a time trial. */
    private final BitmapText lapTimes;
    /** The seconds that are left, while the player has the parcel. */
    private final Node parcel = new Node("Parcel");
    private final BitmapText fuse;
    /** Null without a heist. */
    private final MeddlerDisplay meddler;
    /** Null on tracks without wind. */
    private final WindSign windSign;
    /** Null on tracks whose rules stay the same. */
    private final TrickSign trickSign;
    /** The rule that the news have told about. */
    private Trick lastTrick;
    /** How far the picture of the race has turned, -1 being mirrored. */
    private float turn = 1f;
    private final HeistDisplay heist;
    private final Picture carried;
    private final Node map = new Node("Map");
    private final List<Picture> dots = new ArrayList<>();
    private Picture mapMango;
    /** How much larger small texts are than usual. */
    private float textScale = 1f;
    /** The size of the page, in its own units. */
    private float width = 1280f;
    private float height = 720f;
    private final Vector3f page = new Vector3f();
    private float mapScale;
    private float mapX;
    private float mapZ;
    private float messageTime;
    private final ArrayDeque<String> nextMessages = new ArrayDeque<>();
    private float countAge = 10f;
    private float placePop;
    private int shownPlace;
    private float lanternLeft = MARGIN + 140f;
    private float iconPop;
    private float shownLantern;
    private float finishAge;
    private float clock;

    /** @param drivers the driver of each kart, by the kart's index */
    RaceDisplay(AssetManager assets, Race race, Kart player, List<Driver> drivers, RaceSetup.Mode mode,
            PlayerControls<KartAction> controls) {
        this.controls = controls;
        this.assets = assets;
        this.race = race;
        this.player = player;
        this.drivers = drivers;
        node.setQueueBucket(Bucket.Gui);
        node.setCullHint(CullHint.Never);
        font = assets.loadFont("Interface/Fonts/Lilita48.fnt");
        largeFont = assets.loadFont("Interface/Fonts/Lilita120.fnt");
        place = text(largeFont, 120f, GOLD);
        placeEnding = text(font, 48f, GOLD);
        lap = text(font, 38f, CREAM);
        time = text(font, 30f, CREAM);
        // News come often in a heist, so they must not hide the road and the pointer.
        messageSize = race.heist() == null ? 72f : 46f;
        message = text(font, messageSize, GOLD);
        count = text(largeFont, 170f, GOLD);

        slot.attachChild(picture("Interface/Race/Slot.png", 124f, 124f));
        icon = new Picture("Icon");
        icon.setWidth(84f);
        icon.setHeight(84f);
        slot.attachChild(icon);
        for (ItemType type : ItemType.values()) {
            Picture loaded = picture("Interface/Items/" + type.name() + ".png", 84f, 84f);
            icons.put(type, loaded.getMaterial());
        }
        icon.setMaterial(icons.get(ItemType.COCONUT));
        node.attachChild(slot);
        lantern.attachChild(picture("Interface/Race/LanternEmpty.png", LANTERN_WIDTH, LANTERN_HEIGHT));
        lanternFull = picture("Interface/Race/LanternFull.png", LANTERN_WIDTH, LANTERN_HEIGHT);
        lanternFull.setMesh(lanternFull.getMesh().deepClone());
        lanternFull.getMesh().getBuffer(Type.TexCoord).setUsage(Usage.Dynamic);
        lantern.attachChild(lanternFull);
        node.attachChild(lantern);
        abilityName = text(font, 26f, GOLD);
        abilityName.setText(player.ability.label);
        heist = race.heist() == null ? null : new HeistDisplay(assets, race, player, drivers, controls);
        meddler = race.meddler() == null ? null
                : new MeddlerDisplay(assets, race.meddler(), player, drivers, controls);
        if (meddler != null) {
            node.attachChild(meddler.node());
        }
        windSign = race.wind() == null ? null : new WindSign(assets, font, race, player);
        if (windSign != null) {
            node.attachChild(windSign.node());
        }
        trickSign = race.tricks().isEmpty() ? null : new TrickSign(assets, font, race, player);
        if (trickSign != null) {
            node.attachChild(trickSign.node());
        }
        carried = heist == null ? null : heist.picture(100f);
        buildMap();
        parcel.attachChild(picture("Interface/Items/" + ItemType.TICKING_PARCEL.name() + ".png", 96f, 96f));
        fuse = text(font, 58f, GOLD);
        parcel.attachChild(fuse);
        node.attachChild(parcel);
        lapTimes = text(font, 26f, GOLD);
        if (mode == RaceSetup.Mode.TIME_TRIAL) {
            slot.setCullHint(CullHint.Always);
            place.setCullHint(CullHint.Always);
            placeEnding.setCullHint(CullHint.Always);
            lanternLeft = MARGIN;
        } else {
            lapTimes.setCullHint(CullHint.Always);
        }
        if (heist != null) {
            place.setCullHint(CullHint.Always);
            placeEnding.setCullHint(CullHint.Always);
            carried.setPosition(12f, 12f);
            slot.attachChild(carried);
            node.attachChild(heist.node());
        }
    }

    Node node() {
        return node;
    }

    private BitmapText text(BitmapFont face, float size, ColorRGBA color) {
        BitmapText text = new BitmapText(face);
        text.setSize(size);
        text.setColor(color);
        node.attachChild(text);
        return text;
    }

    private Picture picture(String file, float w, float h) {
        Picture picture = new Picture(file);
        picture.setImage(assets, file, true);
        picture.setWidth(w);
        picture.setHeight(h);
        return picture;
    }

    private void buildMap() {
        Track track = race.track();
        Vector3f point = new Vector3f();
        float minX = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;
        int steps = 200;
        for (int i = 0; i < steps; i++) {
            track.point(i * track.length() / steps, 0f, point);
            minX = Math.min(minX, point.x);
            maxX = Math.max(maxX, point.x);
            minZ = Math.min(minZ, point.z);
            maxZ = Math.max(maxZ, point.z);
        }
        mapScale = MAP_SIZE / Math.max(maxX - minX, maxZ - minZ);
        mapX = (minX + maxX) / 2f;
        mapZ = (minZ + maxZ) / 2f;
        ColorRGBA outline = new ColorRGBA().setAsSrgb(0.15f, 0.08f, 0.04f, 0.9f);
        for (int road = track.sideRoadCount(); road > 0; road--) {
            mapLine(track, road, 60, 3.4f, outline, 0f);
            sideLines.put(road, mapLine(track, road, 60, 1.6f, OPEN_ROAD, 0.5f));
        }
        mapLine(track, 0, steps, 5.5f, outline, 0f);
        mapLine(track, 0, steps, 3f, CREAM, 1f);
        for (Kart kart : race.karts()) {
            float size = kart == player ? 24f : 17f;
            Picture dot = picture("Interface/Race/Dot.png", size, size);
            dot.getMaterial().setColor("Color", heist == null ? drivers.get(kart.index).paint()
                    : heist.isOurs(kart) ? HeistDisplay.OURS : HeistDisplay.THEIRS);
            dots.add(dot);
            map.attachChild(dot);
        }
        if (heist != null) {
            mapMango = heist.picture(34f);
            map.attachChild(mapMango);
        }
        node.attachChild(map);
    }

    /** The map looks from above with +Z up, so +X is on the left. */
    private Material mapLine(Track track, int road, int steps, float halfWidth, ColorRGBA color, float layer) {
        FloatBuffer positions = BufferUtils.createFloatBuffer((steps + 1) * 6);
        ShortBuffer indices = BufferUtils.createShortBuffer(steps * 6);
        Vector3f point = new Vector3f();
        Vector3f direction = new Vector3f();
        for (int i = 0; i <= steps; i++) {
            float d = track.at(road, i / (float) steps);
            track.point(d, 0f, point);
            track.direction(d, direction);
            float x = -(point.x - mapX) * mapScale;
            float y = (point.z - mapZ) * mapScale;
            for (int side = -1; side <= 1; side += 2) {
                positions.put(x + side * direction.z * halfWidth).put(y + side * direction.x * halfWidth).put(layer);
            }
            if (i < steps) {
                int a = i * 2;
                indices.put((short) a).put((short) (a + 1)).put((short) (a + 3));
                indices.put((short) a).put((short) (a + 3)).put((short) (a + 2));
            }
        }
        positions.flip();
        indices.flip();
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, positions);
        mesh.setBuffer(Type.Index, 3, indices);
        mesh.updateBound();
        Geometry line = new Geometry("Map line", mesh);
        Material material = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", color);
        material.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        material.getAdditionalRenderState().setFaceCullMode(com.jme3.material.RenderState.FaceCullMode.Off);
        line.setMaterial(material);
        map.attachChild(line);
        return material;
    }

    void handle(RaceEvent event) {
        switch (event.type) {
            case COUNTDOWN:
                count.setText(String.valueOf((int) event.value));
                countAge = 0f;
                break;
            case GO:
                count.setText("GO!");
                countAge = 0f;
                break;
            case LAP:
                if (event.kart == player) {
                    addLapTime();
                }
                if (event.kart == player && event.value == race.track().definition().laps) {
                    show("FINAL LAP!");
                }
                break;
            case STAGE:
                for (TrackDefinition.SideRoad road : race.track().definition().sideRoads) {
                    if (road.fromLap == event.value) {
                        show(road.message);
                    }
                }
                if (race.wind() != null && event.value == race.track().definition().laps) {
                    show("THE WIND GROWS TO A STORM!");
                }
                break;
            case TURNED_AROUND:
                show("ALL TURNS AROUND!");
                break;
            case GONG:
                if (event.kart == player) {
                    show("BRIDGES SWITCHED!");
                }
                break;
            case FINISH:
                if (event.kart == player && heist != null) {
                    nextMessages.clear();
                    boolean won = race.heist().winner() == Heist.teamOf(player);
                    announce(won ? "YOUR TEAM WINS!" : "THE RIVALS WIN!", won ? HeistDisplay.OURS : HeistDisplay.THEIRS);
                } else if (event.kart == player) {
                    addLapTime();
                    nextMessages.clear();
                    messageTime = 0f;
                    show("FINISH!");
                }
                break;
            case HEIST_TAKEN:
                announce(event.kart == player ? "YOU HAVE THE MANGO!" : heist.isOurs(event.kart)
                        ? "YOUR TEAM HAS IT!" : "THE RIVALS HAVE IT!", colorOf(event.kart));
                break;
            case HEIST_STOLEN:
                announce(event.kart == player ? "STOLEN! IT IS YOURS!" : heist.isOurs(event.kart)
                        ? "YOUR TEAM STOLE IT!" : "THE RIVALS STOLE IT!", colorOf(event.kart));
                break;
            case HEIST_DROPPED:
                announce(event.kart == player ? "DROPPED!" : "IT IS ON THE ROAD!", GOLD);
                break;
            case HEIST_THROWN:
                if (isNews) {
                    messageTime = 0f;
                }
                break;
            case HEIST_APPEARED:
                if (messageTime <= 0f && race.clock() > 0f && race.heist().winner() < 0) {
                    announce("A MANGO APPEARED!", GOLD);
                }
                break;
            case HEIST_DELIVERED:
                heist.scored(event.kart);
                announce(heist.isOurs(event.kart) ? "A POINT FOR YOUR TEAM!" : "A POINT FOR THE RIVALS!",
                        colorOf(event.kart));
                break;
            case CARDS_DEALT:
                meddler.dealt();
                break;
            case CARD_PLAYED:
                meddler.played();
                break;
            case PARCEL_SENT:
                if (event.kart == player) {
                    show("PARCEL FOR YOU!");
                }
                break;
            case PARCEL_TAKEN:
                if (event.kart == player) {
                    show(TOUCH);
                }
                break;
            case PARCEL_BURST:
                nextMessages.remove(TOUCH);
                break;
            case PARCEL_GIVEN:
                if (event.kart == player) {
                    messageTime = 0f;
                    nextMessages.remove(TOUCH);
                    show("PASSED ON!");
                }
                break;
            case GUMMED:
                if (event.kart == player || event.kart.gummed == player) {
                    show("STUCK TOGETHER!");
                }
                break;
            case ITEM_READY:
                if (event.kart == player) {
                    iconPop = 1f;
                }
                break;
            default:
                break;
        }
    }

    private void addLapTime() {
        lapTimes.setText(lapTimes.getText() + formatTime(player.lastLap) + "\n");
    }

    /** Shows words, or queues them while others are shown. */
    private void show(String words) {
        if (messageTime > 0f) {
            nextMessages.add(words);
            return;
        }
        message.setText(words);
        message.setColor(GOLD);
        messageTime = 2.4f;
        isNews = false;
    }

    /** Shows news of a heist at once, because older ones are no longer true. Other messages wait. */
    private void announce(String words, ColorRGBA color) {
        messageTime = 0f;
        show(words);
        isNews = true;
        message.setColor(color);
    }

    private ColorRGBA colorOf(Kart kart) {
        return heist.isOurs(kart) ? HeistDisplay.OURS : HeistDisplay.THEIRS;
    }

    /** @param reason why the race can't go on, or null */
    void setWaiting(String reason) {
        if (reason != null) {
            waiting = reason;
            message.setText(reason);
            messageTime = 0.5f;
        } else if (waiting != null) {
            waiting = null;
            messageTime = 0f;
        }
    }

    /** Turns what shows directions like the picture of the race. @param turn from 1 as usual to -1 mirrored */
    void setTurn(float turn) {
        this.turn = turn;
        if (heist != null) {
            heist.setMirrored(turn < 0f);
        }
    }

    /** @return the size of a unit of this display in pixels */
    float scale() {
        return node.getLocalScale().x;
    }

    static String formatTime(float seconds) {
        int hundredths = Math.max(0, (int) (seconds * 100f));
        return String.format("%d:%02d.%02d", hundredths / 6000, hundredths / 100 % 60, hundredths % 100);
    }

    /** Makes the small texts larger. */
    void setTextScale(float scale) {
        if (scale == textScale) {
            return;
        }
        textScale = scale;
        lap.setSize(38f * scale);
        time.setSize(30f * scale);
        lapTimes.setSize(26f * scale);
        abilityName.setSize(26f * scale);
        message.setSize(messageSize * scale);
    }

    /**
     * Shows it all in a part of the window.
     *
     * @param left where the part begins, in pixels
     * @param across the size of the part in pixels
     * @param scale the size of a unit of this display in pixels, where a unit is 1/720 of the height of a whole window
     */
    void update(float tpf, float left, float bottom, float across, float up, float scale) {
        clock += tpf;
        node.setLocalScale(scale, scale, 1f);
        // Behind the menus, which lie at zero.
        node.setLocalTranslation(left, bottom, -20f);
        page.set(left, bottom, scale);
        width = across / scale;
        height = up / scale;

        if (player.rank != shownPlace) {
            shownPlace = player.rank;
            placePop = 1f;
            place.setText(String.valueOf(shownPlace));
            placeEnding.setText(ORDINALS[Math.min(shownPlace, 4) - 1]);
        }
        placePop = Math.max(0f, placePop - tpf * 4f);
        float grow = 1f + 0.35f * placePop;
        place.setLocalScale(grow);
        place.setLocalTranslation(MARGIN, 128f * grow, 0f);
        placeEnding.setLocalTranslation(MARGIN - 8f + place.getLineWidth() * grow, 74f, 0f);

        int laps = race.track().definition().laps;
        lap.setText(heist != null ? "FIRST TO " + Heist.GOAL : "LAP " + Math.max(1, Math.min(player.lap, laps)) + "/" + laps);
        lap.setLocalTranslation(width - MARGIN - lap.getLineWidth(), height - 20f, 0f);
        time.setText(heist != null ? heist.clock() : formatTime(player.finished ? player.finishTime : race.clock()));
        time.setLocalTranslation(width - MARGIN - time.getLineWidth(), height - 20f - 46f * textScale, 0f);

        lapTimes.setLocalTranslation(width - MARGIN - lapTimes.getLineWidth(), height - 20f - 84f * textScale, 0f);
        updateItem(tpf);
        updateLantern(tpf);
        updateMap();
        updateParcel();
        if (heist != null) {
            heist.setTextScale(textScale);
            heist.update(tpf, width, height);
        }
        if (meddler != null) {
            meddler.setTextScale(textScale);
            meddler.update(tpf, width, height);
        }

        if (windSign != null) {
            windSign.update(tpf, textScale);
            // The middle belongs to the cards or the news of other modes.
            boolean isMiddle = meddler == null && heist == null && height >= 600f;
            windSign.node().setLocalTranslation(isMiddle ? width / 2f : width - MARGIN - windSign.halfWidth(),
                    height - (isMiddle ? 54f : 138f + 84f * (textScale - 1f)), 0f);
        }

        if (trickSign != null) {
            boolean isMiddleFree = meddler == null && heist == null;
            trickSign.update(tpf, width, height, textScale, isMiddleFree);
            Trick trick = race.trick(player);
            if (trick != lastTrick && race.isRunning() && !player.finished) {
                if (!isMiddleFree) {
                    show(trick.label.toUpperCase(Locale.ROOT) + "!");
                }
                lastTrick = trick;
            }
        }

        messageTime -= tpf;
        if (messageTime <= 0f && !nextMessages.isEmpty()) {
            show(nextMessages.poll());
        }
        message.setCullHint(messageTime > 0f ? CullHint.Never : CullHint.Always);
        // Below the cards of a race with cards.
        center(message, height - (trickSign != null && trickSign.isLarge() ? 306f + 40f * (textScale - 1f) : meddler != null ? 300f + 160f * (textScale - 1f) : heist == null ? 200f : 148f), 1f);
        message.setAlpha(FastMath.clamp(messageTime * 3f, 0f, 1f));

        countAge += tpf;
        count.setCullHint(countAge < 0.95f ? CullHint.Never : CullHint.Always);
        center(count, height - 250f, 1f + 0.8f * FastMath.pow(Math.max(0f, 1f - countAge * 5f), 2f));
        if (heist != null && height < 600f) {
            // Above the rules, which take the middle of a low part of the screen.
            count.setLocalScale(0.55f * count.getLocalScale().x);
            count.setLocalTranslation((width - count.getLineWidth() * count.getLocalScale().x) / 2f,
                    0.36f * height + 0.55f * count.getLineHeight(), 2f);
        }
        count.setAlpha(FastMath.clamp((0.95f - countAge) * 5f, 0f, 1f));

        if (player.finished) {
            finishAge += tpf;
        }
    }

    /** @param wanted the scale, which is less if the text would not fit */
    private void center(BitmapText text, float y, float wanted) {
        float scale = Math.min(wanted, (width - 2f * MARGIN) / Math.max(1f, text.getLineWidth()));
        text.setLocalScale(scale);
        text.setLocalTranslation((width - text.getLineWidth() * scale) / 2f,
                y + (scale - 1f) * text.getLineHeight() / 2f, 2f);
    }

    private void updateItem(float tpf) {
        slot.setLocalTranslation(MARGIN, height - 124f - 20f, 0f);
        ItemType shown = player.item;
        if (shown != null && player.itemRoll > 0f) {
            ItemType[] all = ItemType.values();
            shown = all[(int) (clock * 14f) % all.length];
        }
        if (heist != null) {
            carried.setCullHint(race.heist().carrier() == player ? CullHint.Never : CullHint.Always);
        }
        icon.setCullHint(shown == null ? CullHint.Always : CullHint.Never);
        if (shown != null) {
            icon.setMaterial(icons.get(shown));
        }
        iconPop = Math.max(0f, iconPop - tpf * 4f);
        float size = 84f * (1f + 0.3f * iconPop);
        icon.setWidth(size);
        icon.setHeight(size);
        icon.setPosition(62f - size / 2f, 62f - size / 2f);
        icon.setLocalTranslation(62f - size / 2f, 62f - size / 2f, 1f);
    }

    private void updateLantern(float tpf) {
        boolean active = player.abilityTime > 0f;
        float wanted = active ? player.abilityTime / player.ability.seconds : player.lantern;
        shownLantern += (wanted - shownLantern) * Math.min(1f, tpf * (active ? 30f : 8f));
        // The glass between the metal parts takes up this part of the picture.
        float level = 0.14f + 0.66f * FastMath.clamp(shownLantern, 0f, 1f);
        if (shownLantern > 0.985f) {
            level = 1f;
        } else if (shownLantern < 0.015f) {
            level = 0f;
        }
        FloatBuffer texture = (FloatBuffer) lanternFull.getMesh().getBuffer(Type.TexCoord).getData();
        texture.clear();
        texture.put(0f).put(0f).put(1f).put(0f).put(1f).put(level).put(0f).put(level);
        texture.flip();
        lanternFull.getMesh().getBuffer(Type.TexCoord).updateData(texture);
        lanternFull.setHeight(Math.max(0.01f, LANTERN_HEIGHT * level));
        boolean ready = player.lantern >= 1f;
        float grow = ready ? 1.06f + 0.05f * FastMath.sin(clock * 7f) : 1f;
        lantern.setLocalScale(grow);
        lantern.setLocalTranslation(lanternLeft - LANTERN_WIDTH * (grow - 1f) / 2f,
                height - 142f - LANTERN_HEIGHT * (grow - 1f) / 2f, 0f);
        String button = ready ? controls.nameOf(KartAction.ABILITY, "") : "";
        abilityName.setText(button.isEmpty() ? player.ability.label : button + ": " + player.ability.label);
        // The cards need its place.
        boolean isChoosing = meddler != null && meddler.isChoosing();
        abilityName.setCullHint((ready || active) && !isChoosing ? CullHint.Never : CullHint.Always);
        // In a heist the names of the teams are above it.
        abilityName.setLocalTranslation(lanternLeft + 2f + LANTERN_WIDTH, height - (heist == null ? 66f : 82f), 0f);
    }

    private void updateParcel() {
        Parcel ticking = race.parcel();
        boolean mine = ticking != null && ticking.isDelivered() && ticking.holder == player;
        parcel.setCullHint(mine ? CullHint.Never : CullHint.Always);
        if (mine) {
            fuse.setText(Integer.toString((int) FastMath.ceil(ticking.fuse)));
            fuse.setLocalTranslation(108f, 82f, 1f);
            float grow = ticking.fuse < 6f ? 1.05f + 0.07f * FastMath.sin(clock * 14f) : 1f;
            parcel.setLocalScale(grow);
            boolean isBesideCards = meddler != null || windSign != null || trickSign != null;
            // In a heist the middle belongs to the news and the pointer.
            parcel.setLocalTranslation(heist == null && !isBesideCards ? width / 2f - 80f * grow : MARGIN,
                    height - (heist == null ? isBesideCards ? 290f : 116f : 390f), 0f);
        }
    }

    private void updateMap() {
        map.setLocalTranslation(width - MARGIN - MAP_SIZE / 2f - 8f, 40f + MAP_SIZE / 2f, 0f);
        map.setLocalScale(Math.abs(turn) < 0.05f ? 0.05f : turn, 1f, 1f);
        for (Map.Entry<Integer, Material> line : sideLines.entrySet()) {
            boolean open = (race.openRoads() >> line.getKey() - 1 & 1) != 0;
            line.getValue().setColor("Color", open ? OPEN_ROAD : CLOSED_ROAD);
        }
        for (Kart kart : race.karts()) {
            Picture dot = dots.get(kart.index);
            float size = kart == player ? 24f : 17f;
            dot.setLocalTranslation(-(kart.position.x - mapX) * mapScale - size / 2f,
                    (kart.position.z - mapZ) * mapScale - size / 2f, kart == player ? 4f : 3f);
        }
        if (heist != null) {
            Vector3f mango = race.heist().position;
            mapMango.setCullHint(race.heist().winner() < 0 ? CullHint.Never : CullHint.Always);
            mapMango.setLocalTranslation(-(mango.x - mapX) * mapScale - 17f, (mango.z - mapZ) * mapScale - 17f, 5f);
        }
    }

    /** Shows where the mango and the others are, after the camera has moved. */
    void point(Camera camera, Function<Kart, Vector3f> positions, Vector3f mango) {
        heist.point(camera, positions, mango, page);
    }

    /** @return whether it is time for the results */
    boolean isDone() {
        return finishAge > 2.6f;
    }
}
