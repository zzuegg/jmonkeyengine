package org.jmonkeyengine.games.shared.desktop;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.font.BitmapFont;
import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.math.ColorRGBA;
import com.jme3.profile.AppProfiler;
import com.jme3.profile.AppStep;
import com.jme3.profile.SpStep;
import com.jme3.profile.VpStep;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.opengl.GLRenderer;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Node;
import com.jme3.system.AppSettings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Locale;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengles.GLES20;

/**
 * Measures the speed of a game for ten seconds when the player presses F9, and adds the result to a text
 * file in the player's home folder. Nothing is sent anywhere.
 */
public final class SpeedReport extends BaseAppState implements ActionListener {

    private static final Logger LOG = Logger.getLogger(SpeedReport.class.getName());
    private static final String START = "SpeedReport.Start";
    private static final double SECONDS = 10;
    private static final float MESSAGE_SECONDS = 8;
    private static final int QUERIES = 16;

    private final String title;
    private final Path file;
    private final Supplier<String> place;
    private BitmapText text;
    private float textTime;
    private Measurement running;

    /**
     * @param title the name of the game, also used for the name of the file
     * @param folder where to write the file
     * @param place tells where in the game the player is, and with which picture settings
     */
    public SpeedReport(String title, Path folder, Supplier<String> place) {
        this.title = title;
        this.file = folder.resolve(title + " speed report.txt");
        this.place = place;
    }

    @Override
    protected void initialize(Application app) {
        app.getInputManager().addMapping(START, new KeyTrigger(KeyInput.KEY_F9));
        app.getInputManager().addListener(this, START);
        BitmapFont font = app.getAssetManager().loadFont("Interface/Fonts/Default.fnt");
        text = new BitmapText(font);
        text.setColor(ColorRGBA.White);
        text.setLocalTranslation(0, 0, 1000);
    }

    @Override
    protected void cleanup(Application app) {
        finish();
        text.removeFromParent();
        app.getInputManager().removeListener(this);
        app.getInputManager().deleteMapping(START);
    }

    @Override
    protected void onEnable() {
    }

    @Override
    protected void onDisable() {
    }

    @Override
    public void onAction(String name, boolean pressed, float tpf) {
        if (pressed && running == null) {
            running = new Measurement(getApplication(), place.get());
            getApplication().setAppProfiler(running);
            show("Measuring the speed for " + (int) SECONDS + " seconds, keep playing");
        }
    }

    @Override
    public void update(float tpf) {
        if (running != null && running.isDone()) {
            Measurement done = running;
            finish();
            show(write(done) ? "Saved in " + file : "The report could not be written to " + file);
        }
        if (running == null && textTime > 0) {
            textTime -= tpf;
            if (textTime <= 0) {
                text.removeFromParent();
            }
        }
    }

    private void finish() {
        if (running != null) {
            running.stop();
            getApplication().setAppProfiler(running.before);
            running = null;
        }
    }

    private void show(String message) {
        LOG.info(message);
        int height = getApplication().getCamera().getHeight();
        text.setSize(Math.max(16, height / 36f));
        text.setText(message);
        text.setLocalTranslation((getApplication().getCamera().getWidth() - text.getLineWidth()) / 2, height - height / 40f, 1000);
        Node gui = ((SimpleApplication) getApplication()).getGuiNode();
        gui.attachChild(text);
        textTime = MESSAGE_SECONDS;
    }

    private boolean write(Measurement done) {
        StringBuilder out = new StringBuilder();
        if (!Files.exists(file)) {
            out.append(title).append("\nEach part is one measurement of ").append((int) SECONDS)
                    .append(" seconds, started with F9.\n");
        }
        out.append('\n').append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")))
                .append('\n').append(done.describe(getApplication()));
        try {
            Files.writeString(file, out, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            return true;
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Can't write " + file, e);
            return false;
        }
    }

    /**
     * Returns a line about times.
     *
     * @param name what was measured
     * @param nanos the times, in any order
     */
    static String summary(String name, long[] nanos) {
        if (nanos.length == 0) {
            return name + ": not available\n";
        }
        long[] sorted = nanos.clone();
        Arrays.sort(sorted);
        return String.format(Locale.ROOT, "%s: %.2f ms on average, %.2f ms median, %.2f ms for the slowest 1%%, %.2f ms at most%n",
                name, Arrays.stream(sorted).average().orElse(0) / 1e6, sorted[sorted.length / 2] / 1e6,
                sorted[(int) (sorted.length * .99)] / 1e6, sorted[sorted.length - 1] / 1e6);
    }

    /** Collects the times of frames. */
    private static final class Measurement implements AppProfiler {

        private final AppProfiler before;
        private final Renderer renderer;
        private final String place;
        private final Times frames = new Times();
        private final Times processor = new Times();
        private final Times graphics = new Times();
        private final Deque<Integer> free = new ArrayDeque<>();
        private final Deque<Integer> waiting = new ArrayDeque<>();
        private final long start = System.nanoTime();
        private long frameStart;
        private boolean timing;

        Measurement(Application app, String place) {
            this.before = app.getAppProfiler();
            this.renderer = app.getRenderer();
            this.place = place;
            if (renderer.getCaps().contains(Caps.GpuTimerQuery)) {
                for (int id : renderer.generateProfilingTasks(QUERIES)) {
                    free.add(id);
                }
                renderer.isGpuTimingDisjoint(); // forgets jumps of the clock before this measurement
            }
        }

        boolean isDone() {
            return System.nanoTime() - start > SECONDS * 1e9;
        }

        @Override
        public void appStep(AppStep step) {
            if (step == AppStep.BeginFrame) {
                long now = System.nanoTime();
                if (frameStart != 0) {
                    frames.add(now - frameStart);
                }
                frameStart = now;
                readGraphicsTimes();
                if (!timing && !free.isEmpty()) { // a paused application begins frames that never end
                    renderer.startProfiling(free.peek());
                    timing = true;
                }
            } else if (step == AppStep.EndFrame && frameStart != 0) {
                if (timing) {
                    waiting.add(free.remove());
                    stop();
                }
                processor.add(System.nanoTime() - frameStart);
            }
        }

        private void readGraphicsTimes() {
            int ready = 0;
            for (int id : waiting) {
                if (!renderer.isTaskResultAvailable(id)) {
                    break;
                }
                ready++;
            }
            if (ready == 0) {
                return;
            }
            if (renderer.isGpuTimingDisjoint()) {
                // The clock of the graphics card jumped, for example to save power, so these times are wrong.
                free.addAll(waiting);
                waiting.clear();
                return;
            }
            for (; ready > 0; ready--) {
                graphics.add(renderer.getProfilingTime(waiting.peek()));
                free.add(waiting.remove());
            }
        }

        void stop() {
            if (timing) {
                renderer.stopProfiling();
                timing = false;
            }
        }

        @Override
        public void appSubStep(String... additionalInfo) {
        }

        @Override
        public void vpStep(VpStep step, ViewPort vp, Bucket bucket) {
        }

        @Override
        public void spStep(SpStep step, String... additionalInfo) {
        }

        String describe(Application app) {
            AppSettings settings = app.getContext().getSettings();
            String card = "see the log";
            if (renderer instanceof GLRenderer) {
                // OpenGL ES has functions of its own, but the numbers of the names are the same.
                IntFunction<String> read = renderer.getCaps().contains(Caps.OpenGLES20) ? GLES20::glGetString : GL11::glGetString;
                card = read.apply(GL11.GL_RENDERER) + ", " + read.apply(GL11.GL_VENDOR) + ", " + read.apply(GL11.GL_VERSION);
            }
            long[] all = frames.get();
            double seconds = Arrays.stream(all).sum() / 1e9;
            return "Graphics card: " + card
                    + "\nRenderer: " + settings.getRenderer()
                    + "\nComputer: " + System.getProperty("os.name") + " " + System.getProperty("os.version") + ", "
                    + System.getProperty("os.arch") + ", " + Runtime.getRuntime().availableProcessors() + " processor threads"
                    + "\nPicture: " + app.getContext().getFramebufferWidth() + " x " + app.getContext().getFramebufferHeight()
                    + (settings.isFullscreen() ? ", full screen" : ", window")
                    + (settings.isVSync() ? ", waits for the screen (vertical sync)" : ", does not wait for the screen")
                    + "\nPlace: " + place
                    + String.format(Locale.ROOT, "%nFrames per second: %.1f%n", seconds > 0 ? all.length / seconds : 0)
                    + summary("Whole frame", all)
                    + summary("Work of the processor", processor.get())
                    + summary("Work of the graphics card", graphics.get());
        }
    }

    /** A growing list of times without garbage. */
    private static final class Times {
        private long[] values = new long[4096];
        private int count;

        void add(long value) {
            if (count == values.length) {
                values = Arrays.copyOf(values, count * 2);
            }
            values[count++] = value;
        }

        long[] get() {
            return Arrays.copyOf(values, count);
        }
    }
}
