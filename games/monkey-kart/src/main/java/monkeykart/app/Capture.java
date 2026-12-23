package monkeykart.app;

import com.jme3.app.state.ScreenshotAppState;
import com.jme3.math.Vector3f;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.system.Timer;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import monkeykart.MonkeyKart;
import monkeykart.view.Driver;

/**
 * Films a race that the computer drives, for reviewing pictures and motion. Time advances by the
 * same amount for every frame, however long it takes to draw, so films are repeatable.
 *
 * <p>Options, as name=value: track, out (directory), size (1280x720), start (seconds into the
 * race), frames, every (saves each n-th frame), fps, view (chase, side, front, above, still), seed.
 */
public final class Capture {

    private Capture() {
    }

    public static void main(String[] args) {
        Map<String, String> options = new HashMap<>();
        for (String arg : args) {
            int split = arg.indexOf('=');
            options.put(arg.substring(0, split), arg.substring(split + 1));
        }
        float start = Float.parseFloat(options.getOrDefault("start", "5"));
        int frames = Integer.parseInt(options.getOrDefault("frames", "1"));
        int every = Integer.parseInt(options.getOrDefault("every", "1"));
        float fps = Float.parseFloat(options.getOrDefault("fps", "60"));
        String angle = options.getOrDefault("view", "chase");
        long seed = Long.parseLong(options.getOrDefault("seed", "1"));
        File out = new File(options.getOrDefault("out", "build/capture"));
        if (!out.isDirectory() && !out.mkdirs()) {
            throw new IllegalStateException("Cannot create " + out);
        }

        RaceSetup setup = RaceSetup.forPlayer(options.getOrDefault("track", "LagoonLoop"),
                Driver.valueOf(options.getOrDefault("driver", "JAIME")), 0.6f, seed);
        RaceSetup demo = new RaceSetup(setup.track, setup.drivers, 0, 0.6f, seed);
        ScreenshotAppState camera = new ScreenshotAppState(out.getPath() + File.separator, "frame");
        MonkeyKart game = new MonkeyKart(demo) {
            private int frame = -4;

            @Override
            public void simpleInitApp() {
                super.simpleInitApp();
                setTimer(new FixedTimer(fps));
                stateManager.attach(camera);
            }

            @Override
            public void simpleUpdate(float tpf) {
                RaceState state = stateManager.getState(RaceState.class);
                if (frame == -4) {
                    state.skipTo(start);
                    if (options.containsKey("at")) {
                        // The number of the road and the fraction of its length.
                        String[] place = options.get("at").split(":");
                        state.race().moveTo(state.player(), state.race().track().at(
                                Integer.parseInt(place[0]), Float.parseFloat(place[1])), 0f);
                        state.skipTo(state.race().clock());
                    }
                    if (options.containsKey("ability")) {
                        state.race().useAbility(state.player());
                    }
                }
                frame++;
                place(state);
                if (frame > 0 && (frame - 1) % every == 0) {
                    camera.takeScreenshot();
                }
                if (frame > frames) {
                    stop();
                }
            }

            private void place(RaceState state) {
                Vector3f kart = state.view().position(state.player());
                Vector3f forward = state.player().forward(new Vector3f());
                Vector3f right = new Vector3f(-forward.z, 0f, forward.x);
                switch (angle) {
                    case "side":
                        look(kart.add(right.mult(3.4f)).addLocal(forward.mult(1.2f)).addLocal(0f, 1.2f, 0f), kart);
                        break;
                    case "front":
                        look(kart.add(forward.mult(3.6f)).addLocal(right.mult(1.3f)).addLocal(0f, 1.3f, 0f), kart);
                        break;
                    case "back":
                        look(kart.add(forward.mult(-3.4f)).addLocal(right.mult(1.4f)).addLocal(0f, 1.6f, 0f), kart);
                        break;
                    case "wide":
                        look(kart.add(forward.mult(-9f)).addLocal(right.mult(6f)).addLocal(0f, 5f, 0f), kart);
                        break;
                    case "above":
                        look(kart.add(-60f, 95f, -90f), kart);
                        break;
                    default:
                        break;
                }
            }

            private void look(Vector3f eye, Vector3f kart) {
                cam.setLocation(eye);
                cam.lookAt(kart.add(0f, 0.65f, 0f), Vector3f.UNIT_Y);
                cam.setFov(45f);
            }
        };
        AppSettings settings = MonkeyKart.settings();
        String[] size = options.getOrDefault("size", "1280x720").split("x");
        settings.setResolution(Integer.parseInt(size[0]), Integer.parseInt(size[1]));
        settings.setAudioRenderer(null);
        game.setSettings(settings);
        game.setShowSettings(false);
        game.start(JmeContext.Type.OffscreenSurface);
    }

    /** Advances by one frame at a time instead of following the clock. */
    private static final class FixedTimer extends Timer {
        private static final long RESOLUTION = 1_000_000L;
        private final float fps;
        private long ticks;

        FixedTimer(float fps) {
            this.fps = fps;
        }

        @Override
        public long getTime() {
            return ticks;
        }

        @Override
        public long getResolution() {
            return RESOLUTION;
        }

        @Override
        public float getFrameRate() {
            return fps;
        }

        @Override
        public float getTimePerFrame() {
            return 1f / fps;
        }

        @Override
        public void update() {
            ticks += Math.round(RESOLUTION / fps);
        }

        @Override
        public void reset() {
            ticks = 0;
        }
    }
}
