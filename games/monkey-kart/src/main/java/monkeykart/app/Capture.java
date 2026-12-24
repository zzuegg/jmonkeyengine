package monkeykart.app;

import com.jme3.app.state.ScreenshotAppState;
import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.system.Timer;
import java.io.File;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import monkeykart.MonkeyKart;
import monkeykart.race.ItemType;
import monkeykart.race.Kart;
import monkeykart.race.Meddler;
import monkeykart.track.TrackPosition;
import monkeykart.view.Driver;

/**
 * Films a race that the computer drives, for reviewing pictures and motion. Time advances by the
 * same amount for every frame, however long it takes to draw, so films are repeatable.
 *
 * <p>Options, as name=value: track, out (directory), size (1280x720), start (seconds into the
 * race), frames, every (how many frames pass from one picture to the next), fps, view (chase, side, front, back, wide, above, or creature
 * with creature=number), seed,
 * mode (race, heist, meddler or trial), players (how many share the screen), card (the name of one that is played), mango=1 (the player gets it), records (directory), driver, ability=1 (uses it at the start), item (its name, and after
 * a colon the place of the kart that uses it), after (seconds from then to the first picture), at (road:fraction:side, where the kart is put), and page (title, driver,
 * track, cup, options, controls, pause, results, standings, podium) for the menus. The level goes from 0 to 1.
 */
public final class Capture {

    /** How many pictures bounced light gets at most until it is complete. */
    private static final int LONGEST_WAIT = 60;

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

        String track = options.getOrDefault("track", "LagoonLoop");
        Driver driver = Driver.valueOf(options.getOrDefault("driver", "JAIME"));
        float level = Float.parseFloat(options.getOrDefault("level", "0.6"));
        RaceSetup setup = "trial".equals(options.get("mode")) ? RaceSetup.timeTrial(track, driver)
                : RaceSetup.forPlayer(RaceSetup.Mode.valueOf(options.getOrDefault("mode", "race").toUpperCase(Locale.ROOT)),
                        track, driver, level, seed);
        Path records = options.containsKey("records") ? Path.of(options.get("records")) : null;
        RaceSetup demo = setup.demo(Integer.parseInt(options.getOrDefault("players", "1")), level, seed);
        String page = options.get("page");
        boolean inRace = page == null || List.of("pause", "results", "standings").contains(page);
        ScreenshotAppState camera = new ScreenshotAppState(out.getPath() + File.separator, "frame");
        MonkeyKart game = new MonkeyKart(inRace ? demo : null, records) {
            private int frame = -4;
            private int waited;
            private int usualDrawCalls;

            @Override
            public void simpleInitApp() {
                super.simpleInitApp();
                setTimer(new FixedTimer(fps));
                stateManager.attach(camera);
            }

            @Override
            public void simpleUpdate(float tpf) {
                if (!menus().isReady()) {
                    return;
                }
                if (page != null) {
                    updatePage();
                    return;
                }
                RaceState state = menus().race();
                if (frame == -4) {
                    state.skipTo(start);
                    if (options.containsKey("at")) {
                        // The number of the road, the fraction of its length, and metres beside the middle.
                        String[] place = options.get("at").split(":");
                        state.race().moveTo(state.player(), state.race().track().at(
                                Integer.parseInt(place[0]), Float.parseFloat(place[1])),
                                place.length > 2 ? Float.parseFloat(place[2]) : 0f);
                        state.race().step();
                        state.skipTo(state.race().clock());
                    }
                    if (options.containsKey("mango")) {
                        // The player gets it.
                        TrackPosition mango = state.race().heist().place;
                        state.race().moveTo(state.player(), mango.distance, mango.side);
                        state.skipTo(state.race().clock() + Float.parseFloat(options.getOrDefault("after", "0.1")));
                    }
                    if (options.containsKey("card")) {
                        state.race().meddler().play(Meddler.Card.valueOf(options.get("card")));
                        if (options.containsKey("after")) {
                            state.skipTo(state.race().clock() + Float.parseFloat(options.get("after")));
                        }
                    }
                    if (options.containsKey("item")) {
                        // The item and who uses it: the player, or whoever has a place in the race.
                        String[] item = options.get("item").split(":");
                        Kart user = item.length > 1 ? state.race().standings().get(Integer.parseInt(item[1]) - 1)
                                : state.player();
                        state.race().useItem(user, ItemType.valueOf(item[0]));
                        state.skipTo(state.race().clock() + Float.parseFloat(options.getOrDefault("after", "0")));
                    }
                    if (options.containsKey("ability")) {
                        state.race().useAbility(state.player());
                    }
                }
                place(state);
                count();
            }

            private void updatePage() {
                if (frame == -4) {
                    if (inRace) {
                        menus().race().skipTo(start);
                    }
                    menus().showForCapture(page);
                }
                count();
            }

            private void count() {
                if (frame == -1 && isLightIncomplete()) {
                    return;
                }
                frame++;
                if (frame > 0 && (frame - 1) % every == 0 && (frame - 1) / every < frames) {
                    camera.takeScreenshot();
                }
                if (frame > (frames - 1) * every + 1) {
                    stop();
                }
            }

            /** Bounced light looks at the surroundings bit by bit. The race waits until it knows them. */
            private boolean isLightIncomplete() {
                ProbeGlobalIllumination light = viewPort.getPipeline() instanceof FrameGraph graph
                        ? graph.getTechnique(ProbeGlobalIllumination.class) : null;
                if (light == null) {
                    return false;
                }
                if (waited++ == 0) {
                    light.setProbesPerFrame(192);
                    return true;
                }
                boolean incomplete = light.getWaitingProbes(viewPort) > 0 && waited < LONGEST_WAIT;
                if (waited == 2) {
                    usualDrawCalls = light.getDrawCallsPerFrame();
                }
                light.setDrawCallsPerFrame(incomplete ? 50_000 : usualDrawCalls);
                speed = incomplete ? 1e-6f : 1f;
                return incomplete;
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
                    case "creature":
                        // From behind the one with the number of the option.
                        Vector3f place = menus().race().race().creatures()
                                .get(Integer.parseInt(options.getOrDefault("creature", "0"))).position;
                        look(place.add(forward.mult(-11f)).addLocal(right.mult(5f)).addLocal(0f, 3.5f, 0f), place.add(0f, 1f, 0f));
                        break;
                    case "above":
                        look(kart.add(-60f, 95f, -90f), kart);
                        break;
                    case "place":
                        // From one point to another: from=x,y,z to=x,y,z
                        look(point(options.get("from")), point(options.get("to")));
                        break;
                    default:
                        break;
                }
            }

            private Vector3f point(String text) {
                String[] parts = text.split(",");
                return new Vector3f(Float.parseFloat(parts[0]), Float.parseFloat(parts[1]), Float.parseFloat(parts[2]));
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
        // Offscreen surfaces do not apply gamma correction, so a window has to open.
        game.start(JmeContext.Type.Display);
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
