package org.jmonkeyengine.games.jaime;

import com.jme3.app.SimpleApplication;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Statistics;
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
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;

/**
 * Flies to the sights of a world, saves pictures and measures noise. At every sight it takes three short films:
 * <ul>
 * <li>frozen: neither time nor camera moves, so all frames have to be equal;</li>
 * <li>still: leaves and water move, the camera does not;</li>
 * <li>moving: the camera creeps forward and turns.</li>
 * </ul>
 * Motion changes a pixel steadily, while flicker makes it jump there and back. So a pixel counts as noisy when it is
 * far from the average of its neighbours in time. The program ends with an error if any film is too noisy.
 * Arguments: width, height, output directory, quality, and the name of a level or the names of sights in one level.
 * Without names it shows Mango Cove.
 */
public final class FlyThrough extends SimpleApplication {

    private record Sight(String level, String name, float[] from, float[] to) {
        Sight(String name, float[] from, float[] to) {
            this("MangoCove", name, from, to);
        }
    }

    private static final Sight[] SIGHTS = {
        new Sight("island", new float[] {-4, 60, 75}, new float[] {0, 0, 0}),
        new Sight("beach", new float[] {-4, 3, 50}, new float[] {-2, 2, 30}),
        new Sight("waterfall", new float[] {-20, 4, 5}, new float[] {-20, 5, -14}),
        new Sight("cave", new float[] {-18, 3, -20}, new float[] {-18, 3, -30}),
        new Sight("plateau", new float[] {-17, 16, -20}, new float[] {-17, 12.5f, -30}),
        new Sight("village", new float[] {20, 10, 40}, new float[] {36, 7, 14}),
        new Sight("wreck", new float[] {-34, 4, 40}, new float[] {-39, 2, 26}),
        new Sight("summit", new float[] {8, 34, 12}, new float[] {8, 30, -4}),
        new Sight("CanopyCity", "city", new float[] {-34, 26, -62}, new float[] {0, 6, 0}),
        new Sight("CanopyCity", "arrival", new float[] {0, 3, -38}, new float[] {0, 3.5f, 0}),
        new Sight("CanopyCity", "plaza", new float[] {8, 4, -14}, new float[] {-3, 2, 0}),
        new Sight("CanopyCity", "nest", new float[] {-1.6f, 1.2f, -11.5f}, new float[] {0, .5f, -7}),
        new Sight("CanopyCity", "library", new float[] {28, 5.4f, -23}, new float[] {28, 4.2f, -14}),
        new Sight("CanopyCity", "arena", new float[] {-24, 5.5f, -7}, new float[] {-27, 2, -17}),
        new Sight("CanopyCity", "owl", new float[] {-24, 5, 24}, new float[] {-30, 4.5f, 9}),
        new Sight("CanopyCity", "garden", new float[] {24, 10, 7}, new float[] {31, 6.3f, 14}),
        new Sight("CanopyCity", "dew", new float[] {4, 8, 24}, new float[] {4, 4.4f, 34}),
        new Sight("CanopyCity", "market", new float[] {-6, 15, 11}, new float[] {0, 13, 3}),
        new Sight("CanopyCity", "crown", new float[] {-9, 28, -10}, new float[] {2, 24, 2}),
        new Sight("CanopyCity", "moss", new float[] {-3.6f, .35f, -31.6f}, new float[] {-3, .25f, -28}),
    };
    private static final int WARM_UP = 4;
    private static final int FROZEN = 2;
    private static final int STILL = 5;
    private static final int MOVING = 6;
    private static final int FILM = WARM_UP + FROZEN + STILL + MOVING;
    private static final float STEP = 1 / 60f;
    /** A pixel is noisy from this distance to the average of its neighbours in time, of 255. */
    private static final int NOISY = 24;
    /** The largest share of noisy pixels, in percent. */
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

    private final File out;
    private final List<Sight> sights;
    private final Quality quality;
    private final Clock clock = new Clock();
    private int frame;
    private long lastFrame;
    private FrameBuffer target;
    private ByteBuffer pixels;
    private byte[] before;
    private byte[] middle;
    private byte[] now;
    private float worst;
    private byte[] noise;
    private boolean failed;

    private FlyThrough(File out, Quality quality, List<Sight> sights) {
        super();
        this.out = out;
        this.quality = quality;
        this.sights = sights;
    }

    public static void main(String[] args) {
        File out = new File(args.length > 2 ? args[2] : "build/fly-through");
        out.mkdirs();
        List<String> names = Arrays.asList(args).subList(Math.min(args.length, 4), args.length);
        String level = names.isEmpty() ? "MangoCove" : names.get(0);
        List<Sight> sights = Arrays.stream(SIGHTS).filter(s -> s.level.equals(level) || names.contains(s.name)).toList();
        FlyThrough app = new FlyThrough(out, Quality.valueOf(args.length > 3 ? args[3] : "HIGH"), sights);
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

    @Override
    public void simpleInitApp() {
        setDisplayFps(false);
        setDisplayStatView(false);
        flyCam.setEnabled(false);
        rootNode.attachChild(IslandScenery.load(assetManager, sights.get(0).level, quality, cam));
        boolean island = sights.get(0).level.equals("MangoCove");
        DaylightState daylight = IslandScenery.daylight(island ? 0 : Float.NEGATIVE_INFINITY, quality);
        WorldRules.of(sights.get(0).level).light(daylight);
        stateManager.attach(daylight);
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
        place();
    }

    private void place() {
        Sight sight = sights.get(frame / FILM);
        int part = frame % FILM;
        int moved = Math.max(0, part - (WARM_UP + FROZEN + STILL));
        clock.step = part >= WARM_UP && part < WARM_UP + FROZEN ? 0 : STEP;
        Vector3f from = new Vector3f(sight.from[0], sight.from[1], sight.from[2]);
        Vector3f to = new Vector3f(sight.to[0], sight.to[1], sight.to[2]);
        Vector3f ahead = to.subtract(from).normalizeLocal();
        Vector3f side = ahead.cross(Vector3f.UNIT_Y).normalizeLocal();
        // Creeps at 0.3 m/s and turns by 1.5 degrees per second. That is less than a pixel per frame, so what jumps
        // is an edge or a highlight that flickers, and not a leaf that passes by.
        cam.setLocation(from.add(ahead.mult(moved * STEP * .3f)));
        cam.lookAt(cam.getLocation().add(ahead).addLocal(side.mult(FastMath.tan(moved * STEP * 1.5f * FastMath.DEG_TO_RAD))), Vector3f.UNIT_Y);
    }

    @Override
    public void simpleRender(RenderManager rm) {
        Sight sight = sights.get(frame / FILM);
        int part = frame % FILM - WARM_UP;
        if (part >= 0) {
            read();
            if (part < FROZEN) {
                if (part > 0) {
                    measure(middle, now, now, 1);
                    report(sight, "frozen", 0, part == FROZEN - 1);
                }
            } else if (part < FROZEN + STILL) {
                if (part >= FROZEN + 2) {
                    measure(before, middle, now, NOISY);
                    report(sight, "still", STILL_LIMIT, part == FROZEN + STILL - 1);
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
                System.out.printf("%-10s %,d ms, %,d objects, %,d triangles%n", sight.name,
                        (System.nanoTime() - lastFrame) / 1_000_000, data[Arrays.asList(labels).indexOf("Objects")],
                        data[Arrays.asList(labels).indexOf("Triangles")]);
            }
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
