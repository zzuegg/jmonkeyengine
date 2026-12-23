package org.jmonkeyengine.games.jaime;

import com.jme3.app.SimpleApplication;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.system.NanoTimer;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.util.BufferUtils;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import org.jmonkeyengine.games.jaime.save.Options;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.save.Storage;
import org.jmonkeyengine.games.jaime.ui.GameUi;
import org.jmonkeyengine.games.jaime.worlds.World;

/**
 * Lets a script play and saves what it sees, at a fixed frame rate no matter how slow the computer is.
 * Arguments: script name, seconds, width, height, frames per second, output directory. For a quick look at a long
 * script, -Devery=40 draws only one frame of 40, -Dskip=60 begins with the second 60, and
 * -Dfinished=true plays a level after all other lanterns were found.
 * -Dtext=1.25 and -Dcontrast=true show the options for texts.
 */
public final class Film extends SimpleApplication {

    private static final String PLAYGROUND = """
            wait .6; go 0 6; go 0 15.5; go -6 8; hit; go -10 6; go -10 12; jump -4 14; wait .3; go 4 8; jump 9.5 8; jump 14.5 8; flip 15 13;
            wait 3.4; hop 8 20; go 0 -2; pound; wait .4; vine -4 -14 7.4; jump -4 -20; wait 3.6; go 6 -10; go 12 -4; long 24 -4; wait 1
            """;

    private static final int WARM_UP = 3;

    /** The beginning and the end of the game, instead of the name of a level. */
    private static final String OPENING = "opening";
    private static final String ENDING = "ending";

    private final GameState state;
    private final GameFlow flow;
    private final float seconds;
    private final int fps;
    private final File out;
    private int frame = -WARM_UP;
    private final boolean opening;
    private boolean telling;
    private final int every = Integer.getInteger("every", 1);
    private ByteBuffer pixels;
    private FrameBuffer drawn;
    private FrameBuffer resolved;
    private final ExecutorService writers = Executors.newFixedThreadPool(3, job -> {
        Thread t = new Thread(job, "Film writer");
        t.setDaemon(true);
        return t;
    });
    private final Queue<Future<?>> written = new ArrayDeque<>();
    private long spent;
    private long started;

    private Film(String level, String plan, float seconds, int fps, File out) {
        super();
        this.seconds = seconds;
        this.fps = fps;
        this.out = out;
        frame -= (int) (Float.parseFloat(System.getProperty("skip", "0")) * fps);
        Script script = new Script(plan);
        opening = level.equals(OPENING);
        flow = opening || level.equals(ENDING) ? new GameFlow(new Storage(out.toPath().resolve("game")), null, options -> { }) : null;
        state = flow != null ? null : GameState.script(level, in -> script.play(state().getSession(), in),
                Boolean.getBoolean("finished") ? finished() : Progress.withAllAbilities());
    }

    private GameState state() {
        return flow == null ? state : flow.getGame();
    }

    private static String arg(String[] a, int i, String fallback) {
        return a.length > i ? a[i] : fallback;
    }

    public static void main(String[] args) {
        String level = arg(args, 0, "playground");
        int fps = Integer.parseInt(arg(args, 4, "30"));
        File out = new File(arg(args, 5, "build/film"));
        out.mkdirs();
        String plan = System.getProperty("plan", PLAYGROUND);
        Film film = new Film(level, plan, Float.parseFloat(arg(args, 1, "10")), fps, out);
        AppSettings settings = new AppSettings(true);
        settings.setResolution(Integer.parseInt(arg(args, 2, "640")), Integer.parseInt(arg(args, 3, "360")));
        settings.setAudioRenderer(null);
        settings.setSamples(4);
        settings.setGammaCorrection(true);
        settings.setFrameRate(-1);
        film.setSettings(settings);
        film.setShowSettings(false);
        film.setTimer(new Fixed(fps));
        film.start(JmeContext.Type.OffscreenSurface);
    }

    /** A clock that advances by one frame per frame. */
    private static final class Fixed extends NanoTimer {
        private final int fps;
        private long frames;

        Fixed(int fps) {
            this.fps = fps;
        }

        @Override
        public float getTimePerFrame() {
            return 1f / fps;
        }

        // Shaders read this one: without it, water and clouds would race on a slow computer
        @Override
        public long getTime() {
            return frames * getResolution() / fps;
        }

        @Override
        public void update() {
            frames++;
        }

        @Override
        public void reset() {
            frames = 0;
        }
    }

    @Override
    public void simpleInitApp() {
        setDisplayFps(false);
        setDisplayStatView(false);
        flyCam.setEnabled(false);
        stateManager.attach(new GameUi());
        stateManager.attach(flow == null ? state : flow);
        pixels = BufferUtils.createByteBuffer(cam.getWidth() * cam.getHeight() * 4);
        // The default framebuffer holds linear colors that are only converted on their way to the window.
        // Drawing into sRGB buffers gives the picture that a player sees.
        drawn = buffer(4);
        resolved = buffer(1);
        viewPort.setOutputFrameBuffer(drawn);
        guiViewPort.setOutputFrameBuffer(drawn);
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (frame == -WARM_UP) {
            Options look = new Options();
            look.textScale = Float.parseFloat(System.getProperty("text", "1"));
            look.highContrast = Boolean.getBoolean("contrast");
            stateManager.getState(GameUi.class).setOptions(look);
        }
        if (flow != null && !telling) {
            telling = true;
            flow.showStory(opening ? new Progress() : finished(), opening);
        }
    }

    /** A game with every lantern of every world. */
    private static Progress finished() {
        Progress progress = Progress.withAllAbilities();
        for (World world : World.values()) {
            for (int i = 0; i < world.getHeldLanterns(); i++) {
                progress.getWorld(world.getLevel()).getLanterns().add(world.getLevel() + i);
            }
        }
        progress.addSeconds(7 * 3600);
        return progress;
    }

    @Override
    public void simpleRender(RenderManager rm) {
        if (state() == null || state().getSession() == null) {
            return;
        }
        if (frame == 0) {
            started = System.nanoTime();
        }
        if (frame >= 0 && frame % every == 0) {
            long t = System.nanoTime();
            save(new File(out, String.format("%05d.jpg", frame)));
            spent += System.nanoTime() - t;
        }
        frame++;
        viewPort.setEnabled(frame < 0 ? frame >= -WARM_UP : frame % every == 0);   // the rest is played, but not drawn
        if (frame >= seconds * fps) {
            float ms = (System.nanoTime() - started - spent) / 1e6f / frame;
            Vector3f p = state().getSession().getPlayer().getPosition();
            System.out.printf("%d frames, %.0f ms each on this computer; mangoes %d, lanterns %s, at %s%n", frame, ms,
                    state().getSession().getMangoes(), state().getSession().getLanterns(), p);
            written.forEach(Film::await);
            writers.shutdown();
            stop();
        }
    }

    private FrameBuffer buffer(int samples) {
        FrameBuffer fb = new FrameBuffer(cam.getWidth(), cam.getHeight(), samples);
        fb.setSrgb(true);
        fb.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.RGBA8));
        fb.setDepthTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.Depth24));
        return fb;
    }

    /** Copies the picture; compressing it happens in the background. */
    private void save(File file) {
        renderer.copyFrameBuffer(drawn, resolved, true, false);
        renderer.readFrameBufferWithFormat(resolved, pixels, Image.Format.RGBA8);
        int w = cam.getWidth();
        int h = cam.getHeight();
        byte[] copy = new byte[w * h * 4];
        pixels.rewind();
        pixels.get(copy);
        pixels.clear();
        written.add(writers.submit(() -> {
            compress(copy, w, h, file);
            return null;
        }));
        if (written.size() > 16) {
            await(written.remove());
        }
    }

    private static void await(Future<?> job) {
        try {
            job.get();
        } catch (Exception e) {
            throw new IllegalStateException("Can't save the film", e);
        }
    }

    private static void compress(byte[] rgba, int w, int h, File file) throws IOException {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = ((h - 1 - y) * w + x) * 4;
                row[x] = (rgba[i] & 255) << 16 | (rgba[i + 1] & 255) << 8 | rgba[i + 2] & 255;
            }
            image.setRGB(0, y, w, 1, row, 0, w);
        }
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        ImageWriteParam quality = writer.getDefaultWriteParam();
        quality.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        quality.setCompressionQuality(.95f);
        try (ImageOutputStream to = ImageIO.createImageOutputStream(file)) {
            writer.setOutput(to);
            writer.write(null, new IIOImage(image, null, null), quality);
        } finally {
            writer.dispose();
        }
    }
}
