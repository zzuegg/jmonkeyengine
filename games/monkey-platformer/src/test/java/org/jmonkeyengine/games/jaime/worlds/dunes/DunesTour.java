package org.jmonkeyengine.games.jaime.worlds.dunes;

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
import org.jmonkeyengine.games.jaime.GameState;
import org.jmonkeyengine.games.jaime.ui.GameUi;

/**
 * Goes to the sights of Shifting Dunes at a set time of the day and saves a picture of each. With "noise" it also lets
 * the camera creep and the sun move, and counts the pixels that jump there and back, as FlyThrough does for Mango Cove.
 * Arguments: width, height, output directory, "noise" or "pictures", and the names of the sights, or all of them.
 */
public final class DunesTour extends SimpleApplication {

    /** The sight at a time of the day; light is what moves while noise is measured. Jaime stands at the third place. */
    private record Sight(String name, float day, String light, float[] from, float[] to, float[] jaime) {
        Sight(String name, float day, float[] from, float[] to, float[] jaime) {
            this(name, day, DunesRules.SUN, from, to, jaime);
        }
    }

    private static float[] at(float x, float y, float z) {
        return new float[] {x, y, z};
    }

    private static final Sight[] SIGHTS = {
        new Sight("map", .3f, at(-5, 190, 48), at(-5, 0, 45), null),
        new Sight("arrival", .3f, at(2, 5, -58), at(0, 2, -30), at(0, .5f, -50)),
        new Sight("statue", .62f, at(-6, 4.5f, -47), at(4, 1, -32), at(0, .5f, -40)),
        new Sight("sundial", .42f, at(-9, 7, -20), at(0, 8, 4), at(0, .5f, -8)),
        new Sight("lake", .55f, at(16, 17, -9), at(-4, 0, 14), at(0, .5f, 3)),
        new Sight("dusk", .88f, at(9, 5, 2), at(-20, 4, 8), at(0, .5f, 3)),
        new Sight("market", .32f, at(17, 7, -18), at(36, 2, -13), at(21, .5f, -14)),
        new Sight("kites", .3f, at(20, 5, 7), at(40, 5, 12), at(23, .5f, 10)),
        new Sight("palace", .72f, at(-12, 7, 34), at(4, 3, 58), at(0, .5f, 40)),
        new Sight("eyes", .72f, at(5, 3, 53), at(8, 1, 44), null),
        new Sight("hall", .7f, at(0, 3, 62.8f), at(0, 1.5f, 74), at(0, .5f, 64)),
        new Sight("wall", .45f, at(30, 5, 42), at(37, 5, 60), at(33, .5f, 50)),
        new Sight("content", .72f, at(.5f, 4.5f, 36), at(8, .5f, 48), at(5, .5f, 42)),
        new Sight("slab", .62f, at(39, 11.5f, 55), at(35, 8.5f, 60), null),
        new Sight("regatta", .5f, at(30, 12, 74), at(20, 0, 115), at(38, .5f, 81)),
        new Sight("canyon", .2f, "lamp", at(-61, 4, -14.5f), at(-67, 1.5f, 6), at(-64, .5f, -11)),
        new Sight("lampcat", .6f, "lamp", at(-62, 3, 11), at(-67, 1, -6), at(-69, .5f, 10)),
        new Sight("theatre", .5f, "stage", at(-59.5f, 4, 23), at(-67, 5, 37), at(-64, .5f, 25)),
    };
    private static final int WARM_UP = 6;
    private static final int CREEP = 7;
    private static final int SETTLE = 60;
    private static final float STEP = 1 / 60f;
    private static final int NOISY = 24;

    /** Counts the time of the game, however long a picture takes to draw. */
    private static final class Clock extends NanoTimer {
        private float time;

        @Override
        public void update() {
            time += STEP;
        }

        @Override
        public float getTimePerFrame() {
            return STEP;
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
    private final boolean noise;
    private final GameState state = GameState.script("ShiftingDunes", in -> { });
    private FrameBuffer target;
    private FrameBuffer drawn;
    private ByteBuffer pixels;
    private byte[] before;
    private byte[] middle;
    private byte[] now;
    private int frame;
    private long last = System.nanoTime();

    private DunesTour(File out, boolean noise, List<Sight> sights) {
        super();
        this.out = out;
        this.noise = noise;
        this.sights = sights;
    }

    public static void main(String[] args) {
        File out = new File(args[2]);
        out.mkdirs();
        List<String> names = Arrays.asList(args).subList(4, args.length);
        DunesTour app = new DunesTour(out, args[3].equals("noise"), Arrays.stream(SIGHTS).filter(s -> names.isEmpty() || names.contains(s.name)).toList());
        AppSettings settings = new AppSettings(true);
        settings.setResolution(Integer.parseInt(args[0]), Integer.parseInt(args[1]));
        settings.setAudioRenderer(null);
        settings.setGammaCorrection(true);
        settings.setFrameRate(-1);
        app.setSettings(settings);
        app.setShowSettings(false);
        app.setTimer(new Clock());
        app.start(JmeContext.Type.OffscreenSurface, true);
    }

    @Override
    public void simpleInitApp() {
        setDisplayFps(false);
        setDisplayStatView(false);
        flyCam.setEnabled(false);
        stateManager.attach(new GameUi());
        stateManager.attach(state);
        int size = cam.getWidth() * cam.getHeight() * 4;
        pixels = BufferUtils.createByteBuffer(size);
        before = new byte[size];
        middle = new byte[size];
        now = new byte[size];
        drawn = buffer(4);
        target = buffer(1);
        viewPort.setOutputFrameBuffer(drawn);
    }

    private FrameBuffer buffer(int samples) {
        FrameBuffer fb = new FrameBuffer(cam.getWidth(), cam.getHeight(), samples);
        fb.setSrgb(true);
        fb.addColorTarget(FrameBufferTarget.newTarget(Image.Format.RGBA8));
        fb.setDepthTarget(FrameBufferTarget.newTarget(Image.Format.Depth24));
        return fb;
    }

    private int film() {
        return noise ? WARM_UP + CREEP : WARM_UP;
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (state.getSession() == null || !(state.getSession().getRules() instanceof DunesRules rules)) {
            return;
        }
        Sight s = sights.get(frame / film());
        int part = frame % film();
        int moved = Math.max(0, part - WARM_UP);
        if (part <= 1) {
            rules.getCourse(DunesRules.SUN).move(s.light.equals(DunesRules.SUN) ? s.day : .3f);
            rules.getCourse(s.light).move(s.day);
            if (s.jaime != null) {
                state.getSession().getPlayer().place(new Vector3f(s.jaime[0], s.jaime[1], s.jaime[2]), 0);
            }
            for (int i = 0; i < SETTLE; i++) {                 // until eyes and cats have noticed the light
                state.getSession().update(STEP, in -> { }, 0);
            }
        }
        if (moved > 0) {
            rules.getCourse(s.light).move(s.day + moved * STEP * .02f);
        }
        Vector3f from = new Vector3f(s.from[0], s.from[1], s.from[2]);
        Vector3f ahead = new Vector3f(s.to[0], s.to[1], s.to[2]).subtractLocal(from).normalizeLocal();
        Vector3f up = Math.abs(ahead.y) > .95f ? new Vector3f(0, 0, -1) : Vector3f.UNIT_Y;
        Vector3f side = ahead.cross(up).normalizeLocal();
        cam.setLocation(from.add(ahead.mult(moved * STEP * .3f)));
        cam.lookAt(cam.getLocation().add(ahead).addLocal(side.mult(FastMath.tan(moved * STEP * 1.5f * FastMath.DEG_TO_RAD))), up);
    }

    @Override
    public void simpleRender(RenderManager rm) {
        if (state.getSession() == null) {
            return;
        }
        Sight s = sights.get(frame / film());
        int part = frame % film() - WARM_UP + 1;
        if (part >= 0) {
            read();
            if (part == 0) {
                save(now, s.name);
            } else if (part > 2) {
                measure(s, part);
            }
        }
        Statistics all = renderer.getStatistics();
        int[] data = new int[all.getLabels().length];
        all.getData(data);
        List<String> labels = Arrays.asList(all.getLabels());
        System.out.printf("%s %d: %,d objects, %,d triangles, %,d ms%n", s.name, frame % film(), data[labels.indexOf("Objects")],
                data[labels.indexOf("Triangles")], (System.nanoTime() - last) / 1_000_000);
        all.clearFrame();
        all.setEnabled(true);                                  // the statistics view turns it off
        last = System.nanoTime();
        if (++frame >= sights.size() * film()) {
            stop();
        }
    }

    private void read() {
        byte[] oldest = before;
        before = middle;
        middle = now;
        now = oldest;
        renderer.copyFrameBuffer(drawn, target, true, false);
        pixels.clear();
        renderer.readFrameBufferWithFormat(target, pixels, Image.Format.RGBA8);
        pixels.rewind();
        pixels.get(now);
    }

    private void measure(Sight s, int part) {
        int count = 0;
        byte[] map = new byte[now.length];
        for (int i = 0; i < now.length; i += 4) {
            int most = 0;
            for (int k = i; k < i + 3; k++) {
                most = Math.max(most, Math.abs((middle[k] & 255) - ((before[k] & 255) + (now[k] & 255)) / 2));
            }
            count += most > NOISY ? 1 : 0;
            map[i] = map[i + 1] = map[i + 2] = (byte) Math.min(255, most * 4);
        }
        System.out.printf("%-10s %d %.2f %% noisy%n", s.name, part, 100f * count / (now.length / 4));
        if (part == CREEP) {
            save(map, s.name + "-noise");
        }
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
