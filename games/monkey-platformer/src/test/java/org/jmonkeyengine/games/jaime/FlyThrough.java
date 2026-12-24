package org.jmonkeyengine.games.jaime;

import com.jme3.app.SimpleApplication;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.renderer.Statistics;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.system.NanoTimer;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.util.BufferUtils;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.jmonkeyengine.games.jaime.save.Options;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.ui.GameUi;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;
import org.jmonkeyengine.games.shared.world.PictureSettings;

/**
 * Flies to the sights of the worlds, saves pictures and measures noise. At every sight it takes three short films:
 * <ul>
 * <li>frozen: neither time nor camera moves, so all frames have to be equal;</li>
 * <li>still: leaves and water move, the camera does not;</li>
 * <li>moving: the camera creeps forward and turns.</li>
 * </ul>
 * Motion changes a pixel steadily, while flicker makes it jump there and back. So a pixel counts as noisy when it is
 * far from the average of its neighbours in time. The program ends with an error if any film is too noisy.
 * Arguments: width, height, output directory, quality, and the names of the sights, or all of them. The system property
 * "level" names the level, or else it is Mango Cove, and "place" can hold another sight, as x,y,z,x,y,z. Other levels
 * are shown with everything that lives in them. Levels without sights of their own are seen from the player's place at
 * the start ("spawn") and at the checkpoints ("checkpoint1" and so on). The system property "warmUp" is the number of
 * pictures before the first film, which effects that build up over several frames need.
 */
public final class FlyThrough extends SimpleApplication {

    private record Sight(String name, float[] from, float[] to) {
    }

    private static final Sight[] COVE = {
        new Sight("island", new float[] {-4, 60, 75}, new float[] {0, 0, 0}),
        new Sight("beach", new float[] {-4, 3, 50}, new float[] {-2, 2, 30}),
        new Sight("waterfall", new float[] {-20, 4, 5}, new float[] {-20, 5, -14}),
        new Sight("cave", new float[] {-18, 3, -20}, new float[] {-18, 3, -30}),
        new Sight("plateau", new float[] {-17, 16, -20}, new float[] {-17, 12.5f, -30}),
        new Sight("village", new float[] {20, 10, 40}, new float[] {36, 7, 14}),
        new Sight("wreck", new float[] {-34, 4, 40}, new float[] {-39, 2, 26}),
        new Sight("summit", new float[] {8, 34, 12}, new float[] {8, 30, -4}),
    };
    private static final Sight[] CARNIVAL = {
        new Sight("watch", new float[] {-38, 48, 92}, new float[] {0, 0, 4}),
        new Sight("pier", new float[] {2.5f, 2.6f, 77}, new float[] {0, 5, 20}),
        new Sight("plaza", new float[] {5, 3, 40}, new float[] {-1, 7, 0}),
        new Sight("theatre", new float[] {-9, 4, 13}, new float[] {-20, 2.5f, 27}),
        new Sight("wire", new float[] {-18, 5, -2}, new float[] {-34, 6, 4}),
        new Sight("shoulders", new float[] {-10, 4, -18}, new float[] {-19, 4, -30}),
        new Sight("carillon", new float[] {2, 5, -17}, new float[] {6, 2.5f, -34}),
        new Sight("mirrors", new float[] {20, 2.4f, -11}, new float[] {27, 1.8f, -16}),
        new Sight("wheel", new float[] {20, 4, 6}, new float[] {38, 8, 8}),
        new Sight("tickets", new float[] {9, 4, 12}, new float[] {21, 2, 28}),
        new Sight("tower", new float[] {10, 17, 14}, new float[] {0, 15, 0}),
        new Sight("dial", new float[] {-1, 52, 14}, new float[] {0, 0, 0}),
    };
    private static final Sight[] HARBOR = {
        new Sight("square", new float[] {0, 3.2f, 13}, new float[] {0, 2, -4}),
        new Sight("town", new float[] {-6, 9, 20}, new float[] {4, 2, -30}),
        new Sight("band", new float[] {24, 2.6f, -31}, new float[] {30, 1.2f, -37.5f}),
        new Sight("quarter", new float[] {-20, 2.4f, 2}, new float[] {-38, 3, -6}),
        new Sight("lighthouse", new float[] {-24, 5, -40}, new float[] {0, 5, -62}),
        new Sight("fog", new float[] {-46, 2.4f, -9}, new float[] {-50, 1, -24}),
        new Sight("berth", new float[] {37, 3, 18}, new float[] {42, 1, 34}),
    };
    private static final Sight[] FROSTCAP = {
        new Sight("springs", new float[] {-60, 62, 125}, new float[] {0, 8, 5}),
        new Sight("landing", new float[] {3, 4.4f, 92}, new float[] {-4, 5, 60}),
        new Sight("meadow", new float[] {4, 9.5f, 70}, new float[] {-2, 5, 40}),
        new Sight("steam", new float[] {-31, 11.5f, 52}, new float[] {-50, 8, 36}),
        new Sight("gate", new float[] {20, 8, 48}, new float[] {33, 7, 46}),
        new Sight("grotto", new float[] {37, 8, 43}, new float[] {56, 8, 47}),
        new Sight("lake", new float[] {-9, 11, 7}, new float[] {3, 6.5f, -25}),
        new Sight("court", new float[] {30, 14, 21}, new float[] {40, 11, 12}),
        new Sight("camp", new float[] {38, 19, 6}, new float[] {52, 15, -6}),
        new Sight("friend", new float[] {-34, 18, 2}, new float[] {-48, 16, -16}),
        new Sight("horn", new float[] {-4, 37, -57}, new float[] {5, 34.5f, -66}),
        new Sight("trays", new float[] {-2, 37, -60}, new float[] {-20, 31, -78}),
        new Sight("track", new float[] {-68, 20, -2}, new float[] {-72, 12, 28}),
    };
    private static final Sight[] CITY = {
        new Sight("city", new float[] {-34, 26, -62}, new float[] {0, 6, 0}),
        new Sight("arrival", new float[] {0, 3, -38}, new float[] {0, 3.5f, 0}),
        new Sight("plaza", new float[] {8, 4, -14}, new float[] {-3, 2, 0}),
        new Sight("nest", new float[] {-1.6f, 1.2f, -11.5f}, new float[] {0, .5f, -7}),
        new Sight("library", new float[] {28, 5.4f, -23}, new float[] {28, 4.2f, -14}),
        new Sight("arena", new float[] {-24, 5.5f, -7}, new float[] {-27, 2, -17}),
        new Sight("owl", new float[] {-24, 5, 24}, new float[] {-30, 4.5f, 9}),
        new Sight("garden", new float[] {24, 10, 7}, new float[] {31, 6.3f, 14}),
        new Sight("dew", new float[] {4, 8, 24}, new float[] {4, 4.4f, 34}),
        new Sight("market", new float[] {-6, 15, 11}, new float[] {0, 13, 3}),
        new Sight("crown", new float[] {-9, 28, -10}, new float[] {2, 24, 2}),
        new Sight("moss", new float[] {-3.6f, .35f, -31.6f}, new float[] {-3, .25f, -28}),
    };
    private static final Sight[] MONASTERY = {
        new Sight("islands", new float[] {30, 46, 112}, new float[] {0, 4, 0}),
        new Sight("arrival", new float[] {1.5f, 3, 102}, new float[] {0, 7, 40}),
        new Sight("courtyard", new float[] {-7, 11, 19}, new float[] {2, 12, -14}),
        new Sight("goat", new float[] {-4, 9.6f, 6}, new float[] {0, 9, 0}),
        new Sight("hall", new float[] {4, 11, -14}, new float[] {-2, 10, -20}),
        new Sight("pagoda", new float[] {12, 12, 2}, new float[] {27, 22, -21}),
        new Sight("bamboo", new float[] {-4, 11, -58}, new float[] {-11, 11, -74}),
        new Sight("ferry", new float[] {63, 6, 60}, new float[] {56, 2, 30}),
        new Sight("sleeper", new float[] {52, 8, -4}, new float[] {58, -10, -30}),
        new Sight("storm", new float[] {-36, 12, 6}, new float[] {-62, 10, 2}),
        new Sight("cloud", new float[] {-36, 5, 62}, new float[] {-70, 8, 62}),
        new Sight("bridge", new float[] {3, 4, 52}, new float[] {40, 2, 58}),
        new Sight("sea", new float[] {-30, 6, 80}, new float[] {-90, -14, 130}),
    };
    private static final Sight[] STAGE = {
        new Sight("landing", new float[] {0, 5, 47}, new float[] {0, 4, 0}),
        new Sight("stage", new float[] {0, 7.5f, 12}, new float[] {0, 5, -10}),
        new Sight("audience", new float[] {4, 5, 0}, new float[] {-20, 4, -8}),
        new Sight("organ", new float[] {-5, 5, 0}, new float[] {12, 7, -17}),
    };
    private static final Sight[] BEACH = {
        new Sight("pier", new float[] {-1.5f, 4.5f, 54}, new float[] {-1, 2, 20}),
        new Sight("arena", new float[] {2, 6, 14}, new float[] {0, 2, -10}),
        new Sight("castle", new float[] {-6, 5, -14}, new float[] {0, 5, -29}),
    };
    private static final Sight[] CIRCUS = {
        new Sight("ship", new float[] {70, 16, 24}, new float[] {0, 18, -70}),
        new Sight("arrival", new float[] {-2, 3.4f, 9}, new float[] {1, 1.5f, -14}),
        new Sight("tower", new float[] {-3, 5, -24}, new float[] {-22, 5, -33}),
        new Sight("middle", new float[] {-7, 5, -64}, new float[] {1, 2.5f, -86}),
        new Sight("cannon", new float[] {-16, 5, -106}, new float[] {-26, 2.5f, -114}),
        new Sight("ring", new float[] {0, 7, -129}, new float[] {0, 3, -152}),
        new Sight("podium", new float[] {4, 3, -152}, new float[] {-1, 5.5f, -164}),
        new Sight("seats", new float[] {-3, 3, -147}, new float[] {17, 2, -149}),
    };
    private static final int WARM_UP = Integer.getInteger("warmUp", 6);
    private static final int FROZEN = 2;
    private static final int STILL = 5;
    private static final int MOVING = 6;
    /** Pictures after the wind has stopped, in which temporal anti-aliasing comes to rest. */
    private static final int SETTLE = 12;
    private static final int FILM = WARM_UP + SETTLE + FROZEN + STILL + MOVING;
    private static final float STEP = 1 / 60f;
    /** A pixel is noisy from this distance to the average of its neighbours in time, of 255. */
    private static final int NOISY = 24;
    /** Temporal anti-aliasing may still change, but nobody may see it. */
    private static final int FROZEN_NOISY = 3;
    private static final float FROZEN_LIMIT = 1f;
    /** The largest share of noisy pixels, in percent. */
    // the big wheel fills the picture and turns, so the edges of its spokes move as they do for a moving camera
    private static final float STILL_LIMIT = 1.0f;
    private static final float MOVING_LIMIT = 3.0f;

    /** Time only moves when it is told to. */
    private static final class Clock extends NanoTimer {
        private float step;
        private float time;

        @Override
        public void update() {
            time += step;
        }

        @Override
        public float getTimePerFrame() {
            return step;
        }

        @Override
        public float getTimeInSeconds() {
            return time;
        }

        @Override
        public long getTime() {
            return (long) (time * getResolution());
        }
    }

    private static final String LEVEL = System.getProperty("level", "MangoCove");

    /** A sight of its own: where the camera is and what it looks at, as six numbers. */
    private static final String PLACE = System.getProperty("place");
    /** How many pictures bounced light gets at most until it is complete. */
    private static final int LONGEST_WAIT = 60;
    private static final List<String> WITHOUT = Arrays.asList(System.getProperty("without", "").split(","));

    private final File out;
    private final List<String> names;
    private List<Sight> sights;
    private final Quality quality;
    private final Clock clock = new Clock();
    private GameState game;
    private int frame;
    private int waited;
    private long lastFrame;
    private final List<Long> times = new ArrayList<>();
    private FrameBuffer target;
    private ByteBuffer pixels;
    private byte[] before;
    private byte[] middle;
    private byte[] now;
    private float worst;
    private byte[] noise;
    private boolean failed;

    private FlyThrough(File out, Quality quality, List<String> names) {
        super();
        this.out = out;
        this.quality = quality;
        this.names = names;
    }

    public static void main(String[] args) {
        File out = new File(args.length > 2 ? args[2] : "build/fly-through");
        out.mkdirs();
        List<String> names = Arrays.asList(args).subList(Math.min(args.length, 4), args.length);
        FlyThrough app = new FlyThrough(out, Quality.valueOf(args.length > 3 ? args[3] : "HIGH"), names);
        AppSettings settings = new AppSettings(true);
        settings.setResolution(args.length > 1 ? Integer.parseInt(args[0]) : 640, args.length > 1 ? Integer.parseInt(args[1]) : 360);
        settings.setAudioRenderer(null);
        settings.setGammaCorrection(true);
        settings.setFrameRate(-1);
        app.setSettings(settings);
        app.setShowSettings(false);
        app.setTimer(app.clock);
        app.start(JmeContext.Type.OffscreenSurface, true);
    }

    /** The harbor is shown with lanterns in most places and the lighthouse on, because light is what moves there. */
    private static Progress progress() {
        Progress progress = Progress.withAllAbilities();
        Map<String, String> notes = progress.getWorld("LanternHarbor").getNotes();
        String[] stands = {"west", "north west", "north east", "berth"};
        for (int i = 0; i < stands.length; i++) {
            notes.put("lantern" + i, stands[i]);
            progress.getWorld("MangoCove").getLanterns().add("lantern" + i);
        }
        notes.put("lighthouse", "on");
        return progress;
    }

    @Override
    public void simpleInitApp() {
        setDisplayFps(false);
        setDisplayStatView(false);
        flyCam.setEnabled(false);
        sights = switch (LEVEL) {
            case "MangoCove" -> choose(Arrays.asList(COVE));
            case "ClockworkCarnival" -> choose(Arrays.asList(CARNIVAL));
            case "FrostcapSprings" -> choose(Arrays.asList(FROSTCAP));
            case "CanopyCity" -> choose(Arrays.asList(CITY));
            case "CloudMonastery" -> choose(Arrays.asList(MONASTERY));
            case "MoonStage" -> choose(Arrays.asList(STAGE));
            case "BigPinch" -> choose(Arrays.asList(BEACH));
            case "LanternHarbor" -> choose(Arrays.asList(HARBOR));
            case "AirshipCircus" -> choose(Arrays.asList(CIRCUS));
            default -> null;
        };
        if (PLACE != null) {
            float[] n = new float[6];
            for (int i = 0; i < 6; i++) {
                n[i] = Float.parseFloat(PLACE.split(",")[i]);
            }
            sights = List.of(new Sight("place", new float[] {n[0], n[1], n[2]}, new float[] {n[3], n[4], n[5]}));
        }
        if (LEVEL.equals("MangoCove")) {
            rootNode.attachChild(IslandScenery.load(assetManager, LEVEL, quality, cam));
            stateManager.attach(IslandScenery.daylight(0, picture()));
        } else {
            game = GameState.script(LEVEL, in -> in.clear(), progress());
            Options options = new Options();
            options.setPicture(picture());
            game.setOptions(options);
            stateManager.attach(new GameUi());
            stateManager.attach(game);
            guiNode.setCullHint(CullHint.Always);
        }
        cam.setFrustumPerspective(58, (float) cam.getWidth() / cam.getHeight(), .1f, 1200);
        int size = cam.getWidth() * cam.getHeight() * 4;
        pixels = BufferUtils.createByteBuffer(size);
        before = new byte[size];
        middle = new byte[size];
        now = new byte[size];
        target = new FrameBuffer(cam.getWidth(), cam.getHeight(), 1);
        target.setSrgb(true);
        target.addColorTarget(FrameBufferTarget.newTarget(Image.Format.RGBA8));
        target.setDepthTarget(FrameBufferTarget.newTarget(Image.Format.Depth24));
        viewPort.setOutputFrameBuffer(target);
    }

    /** Own choices come from -Dpicture="HAZE=Height fog, quality HIGH;FOCUS=...". */
    private PictureSettings picture() {
        Map<String, String> own = new HashMap<>();
        for (String choice : System.getProperty("picture", "").split(";")) {
            if (choice.contains("=")) {
                own.put(choice.substring(0, choice.indexOf('=')), choice.substring(choice.indexOf('=') + 1));
            }
        }
        return PictureSettings.read(quality, own);
    }

    private List<Sight> choose(List<Sight> all) {
        return all.stream().filter(s -> names.isEmpty() || names.contains(s.name)).toList();
    }

    private static Sight behind(String name, Vector3f place, float yaw) {
        float x = FastMath.sin(yaw);
        float z = FastMath.cos(yaw);
        return new Sight(name, new float[] {place.x - x * 7, place.y + 3.5f, place.z - z * 7},
                new float[] {place.x + x * 4, place.y + 1.2f, place.z + z * 4});
    }

    private static List<Sight> findSights(Level level) {
        List<Sight> found = new ArrayList<>();
        found.add(behind("spawn", level.getSpawn(), level.getSpawnYaw()));
        for (Level.Marker m : level.getMarkers()) {
            if (m.kind().equals("checkpoint")) {
                found.add(behind("checkpoint" + found.size(), m.position(), m.yaw()));
            }
        }
        return found;
    }

    /** Takes parts out of the frame graph, to see what they cost. */
    private void removeTechniques() {
        DaylightState daylight = stateManager.getState(DaylightState.class);
        if (daylight != null && daylight.getFrameGraph() != null) {
            for (RenderSlot slot : daylight.getFrameGraph().getSlots()) {
                if (WITHOUT.contains(slot.getName())) {
                    daylight.getFrameGraph().setTechnique(slot, null);
                }
            }
        }
    }

    /** Bounced light looks at the surroundings bit by bit. The films start when it knows them. */
    private boolean isLightIncomplete() {
        DaylightState daylight = stateManager.getState(DaylightState.class);
        ProbeGlobalIllumination light = daylight == null || daylight.getFrameGraph() == null ? null
                : daylight.getFrameGraph().getTechnique(ProbeGlobalIllumination.class);
        if (light == null) {
            return false;
        }
        boolean incomplete = light.getWaitingProbes(viewPort) > 0 && ++waited < LONGEST_WAIT;
        if (waited == 1 && frame < FILM) {
            light.setProbesPerFrame(192);
        }
        light.setDrawCallsPerFrame(incomplete ? 50_000 : 1000);
        if (!incomplete) {
            System.out.printf("%d pictures until the bounced light was complete, %d probes missing%n", waited,
                    light.getWaitingProbes(viewPort));
            waited = 0;
        }
        return incomplete;
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (frame == 1 && !WITHOUT.contains("")) {
            removeTechniques();
        }
        if (sights == null) {
            sights = choose(findSights(game.getSession().getLevel()));
        }
        place();                                               // the game has its own idea of where the camera is
    }

    private void place() {
        Sight sight = sights.get(frame / FILM);
        int part = frame % FILM;
        int moved = Math.max(0, part - (WARM_UP + SETTLE + FROZEN + STILL));
        clock.step = part >= WARM_UP && part < WARM_UP + SETTLE + FROZEN ? 0 : STEP;
        Vector3f from = new Vector3f(sight.from[0], sight.from[1], sight.from[2]);
        Vector3f to = new Vector3f(sight.to[0], sight.to[1], sight.to[2]);
        Vector3f ahead = to.subtract(from).normalizeLocal();
        Vector3f side = ahead.cross(Vector3f.UNIT_Y).normalizeLocal();
        // for the eyes of tiny Jaime a meter is five times as long
        float speed = sight.name.equals("moss") ? .06f : .3f;
        // Creeps at 0.3 m/s and turns by 1.5 degrees per second. That is less than a pixel per frame, so what jumps
        // is an edge or a highlight that flickers, and not a leaf that passes by.
        cam.setLocation(from.add(ahead.mult(moved * STEP * speed)));
        cam.lookAt(cam.getLocation().add(ahead).addLocal(side.mult(FastMath.tan(moved * STEP * 1.5f * FastMath.DEG_TO_RAD))), Vector3f.UNIT_Y);
    }

    @Override
    public void simpleRender(RenderManager rm) {
        Sight sight = sights.get(frame / FILM);
        int part = frame % FILM - WARM_UP - SETTLE;
        if (part >= 0) {
            read();
            times.add((System.nanoTime() - lastFrame) / 1_000_000);
            if (part < FROZEN) {
                if (part > 0) {
                    measure(middle, now, now, FROZEN_NOISY);
                    report(sight, "frozen", FROZEN_LIMIT, part == FROZEN - 1);
                }
            } else if (part < FROZEN + STILL) {
                if (part >= FROZEN + 2) {
                    measure(before, middle, now, NOISY);
                    report(sight, "still", sight.name.equals("wheel") ? MOVING_LIMIT : STILL_LIMIT, part == FROZEN + STILL - 1);
                }
            } else if (part >= FROZEN + STILL + 2) {
                measure(before, middle, now, NOISY);
                report(sight, "moving", MOVING_LIMIT, part == FROZEN + STILL + MOVING - 1);
            }
            if (part == 0) {
                save(now, sight.name);
                Statistics s = renderer.getStatistics();
                int[] data = new int[s.getLabels().length];
                s.getData(data);
                String[] labels = s.getLabels();
                System.out.printf("%-10s %,d objects, %,d triangles%n", sight.name,
                        data[Arrays.asList(labels).indexOf("Objects")],
                        data[Arrays.asList(labels).indexOf("Triangles")]);
            }
        }
        if (part == FROZEN + STILL + MOVING - 1) {
            times.sort(null);
            System.out.printf("%-10s %,d ms for a picture%n", sight.name, times.get(times.size() / 2));
            times.clear();
        }
        if (frame % FILM == WARM_UP - 1 && isLightIncomplete()) {
            frame--;
        }
        renderer.getStatistics().clearFrame();
        renderer.getStatistics().setEnabled(true);             // the statistics view turns it off
        if (++frame >= sights.size() * FILM) {
            stop();
            if (failed) {
                System.out.println("Too much noise, see the pictures in " + out);
                Runtime.getRuntime().halt(1);
            }
            return;
        }
        lastFrame = System.nanoTime();
        place();
    }

    private void read() {
        byte[] oldest = before;
        before = middle;
        middle = now;
        now = oldest;
        pixels.clear();
        renderer.readFrameBufferWithFormat(target, pixels, Image.Format.RGBA8);
        pixels.rewind();
        pixels.get(now);
    }

    /** Finds the percentage of pixels that differ from the average of the frames before and after. */
    private void measure(byte[] a, byte[] b, byte[] c, int limit) {
        int count = 0;
        byte[] map = new byte[b.length];
        for (int i = 0; i < b.length; i += 4) {
            int most = 0;
            for (int k = i; k < i + 3; k++) {
                most = Math.max(most, Math.abs((b[k] & 255) - ((a[k] & 255) + (c[k] & 255)) / 2));
            }
            count += most > limit ? 1 : 0;
            map[i] = map[i + 1] = map[i + 2] = (byte) Math.min(255, most * 4);
        }
        float share = 100f * count / (b.length / 4);
        if (share >= worst) {
            worst = share;
            noise = map;
        }
    }

    private void report(Sight sight, String film, float limit, boolean last) {
        if (!last) {
            return;
        }
        boolean bad = worst > limit;
        failed |= bad;
        System.out.printf("%-10s %-7s %.2f %% noisy at most%s%n", sight.name, film, worst, bad ? "  TOO MUCH" : "");
        if (worst > 0) {
            save(noise, sight.name + "-" + film + "-noise");
        }
        worst = 0;
        noise = null;
    }

    private void save(byte[] data, String name) {
        int w = cam.getWidth();
        int h = cam.getHeight();
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = ((h - 1 - y) * w + x) * 4;
                image.setRGB(x, y, (data[i] & 255) << 16 | (data[i + 1] & 255) << 8 | data[i + 2] & 255);
            }
        }
        try {
            ImageIO.write(image, "png", new File(out, name + ".png"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
