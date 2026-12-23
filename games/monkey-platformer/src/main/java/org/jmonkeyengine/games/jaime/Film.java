package org.jmonkeyengine.games.jaime;

import com.jme3.app.SimpleApplication;
import com.jme3.math.FastMath;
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
import java.util.function.Consumer;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/**
 * Lets a script play and saves what it sees, at a fixed frame rate no matter how slow the computer is.
 * Arguments: script name, seconds, width, height, frames per second, output directory.
 */
public final class Film extends SimpleApplication {

    /** Goes through a list of places and moves. Reused by every script. */
    private final class Script implements Consumer<InputFrame> {
        private final String[] plan;
        private int at;
        private float wait;
        private int presses;

        Script(String plan) {
            this.plan = plan.trim().split("\\s*;\\s*");
        }

        @Override
        public void accept(InputFrame in) {
            in.clear();
            PlayerBody body = state.getSession().getPlayer();
            wait += Session.STEP;
            if (at >= plan.length) {
                return;
            }
            String[] w = plan[at].split("\\s+");
            boolean done = switch (w[0]) {
                case "wait" -> wait >= f(w, 1);
                case "go" -> go(in, body, f(w, 1), f(w, 2), 1);
                case "walk" -> go(in, body, f(w, 1), f(w, 2), .35f);
                case "jump", "hop" -> {                              // jump x z: jumps towards a place until he lands
                    in.jump = presses == 0;
                    in.jumpHeld = w[0].equals("jump");
                    presses++;
                    go(in, body, f(w, 1), f(w, 2), 1);
                    yield presses > 5 && body.isGrounded();
                }
                case "long" -> {
                    in.crouchHeld = presses < 4;
                    in.jump = presses == 1;
                    presses++;
                    go(in, body, f(w, 1), f(w, 2), 1);
                    yield presses > 5 && body.isGrounded();
                }
                case "flip" -> {
                    in.crouchHeld = presses < 12;
                    in.jump = presses == 10;
                    in.jumpHeld = true;
                    presses++;
                    if (presses > 14) {
                        go(in, body, f(w, 1), f(w, 2), 1);
                    }
                    yield presses > 14 && body.isGrounded();
                }
                case "fly" -> {                                      // fly turn dive seconds, flapping when slow
                    in.moveX = f(w, 1);
                    in.moveY = f(w, 2);
                    in.jump = body.getVelocity().length() < 7;
                    yield wait >= f(w, 3) || body.isGrounded();
                }
                case "flyto" -> {                                    // flyto x y z
                    Vector3f d = new Vector3f(f(w, 1), f(w, 2), f(w, 3)).subtractLocal(body.getPosition());
                    float flat = FastMath.sqrt(d.x * d.x + d.z * d.z);
                    float turn = FastMath.normalize(FastMath.atan2(d.x, d.z) - body.getFacing(), -FastMath.PI, FastMath.PI);
                    in.moveX = FastMath.clamp(-turn * 2.5f, -1, 1);
                    in.moveY = FastMath.clamp(-FastMath.atan2(d.y, flat) * 1.6f, -1, 1);
                    in.jump = body.getVelocity().length() < 7;
                    yield flat < 1 || body.isGrounded();
                }
                case "chase" -> {                                    // chase Kind: runs after the nearest one and hits it
                    Entity prey = null;
                    for (Entity e : state.getSession().getEntities()) {
                        if (e.getClass().getSimpleName().equals(w[1]) && (prey == null || distance(e, body) < distance(prey, body))) {
                            prey = e;
                        }
                    }
                    if (prey == null) {
                        yield true;
                    }
                    Vector3f there = prey.getNode().getLocalTranslation();
                    go(in, body, there.x, there.z, 1);
                    in.attack = distance(prey, body) < 1.6f && presses++ % 20 == 0;
                    yield false;
                }
                case "drum" -> {
                    if (presses == 0) {
                        body.wear(Ability.CHEST_DRUM);
                    }
                    in.ability = presses++ == 1;
                    yield presses > 60;
                }
                case "swing" -> {                                    // swing x z: catches a hook and jumps off towards a place
                    body.wear(Ability.TAIL_HOOK);
                    if (body.getMove() == Move.HOOKED) {
                        go(in, body, f(w, 1), f(w, 2), 1);
                        float dx = f(w, 1) - body.getPosition().x;
                        float dz = f(w, 2) - body.getPosition().z;
                        Vector3f v = body.getVelocity();
                        in.jump = body.getMoveTime() > .5f && v.y > 2.5f && v.x * dx + v.z * dz > 0;
                        yield in.jump;
                    }
                    go(in, body, f(w, 1), f(w, 2), 1);
                    in.ability = presses++ % 4 == 1;
                    yield false;
                }
                case "wear" -> {                                     // wear ABILITY
                    body.wear(Ability.valueOf(w[1]));
                    yield true;
                }
                case "press" -> {                                    // press: uses the ability once
                    in.ability = presses == 0;
                    yield presses++ > 45;
                }
                case "hold" -> {                                     // hold x z seconds: uses the ability while moving
                    in.ability = presses++ == 0;
                    in.abilityHeld = true;
                    yield go(in, body, f(w, 1), f(w, 2), 1) || wait >= f(w, 3);
                }
                case "hover" -> {                                    // hover x z: jumps and keeps the button down
                    in.jump = presses++ == 0;
                    in.jumpHeld = true;
                    go(in, body, f(w, 1), f(w, 2), 1);
                    yield presses > 5 && body.isGrounded();
                }
                case "pound" -> {
                    in.jump = presses == 0;
                    in.jumpHeld = true;
                    in.crouch = presses == 16;
                    presses++;
                    yield presses > 60 && body.getMove() == Move.GROUND;
                }
                case "hit" -> {
                    in.attack = presses == 0;
                    presses++;
                    yield presses > 28;
                }
                case "use" -> {
                    in.interact = presses == 0;
                    yield presses++ > 10;
                }
                case "vine" -> {                                     // vine x z height: jumps at a vine and climbs it
                    if (body.getMove() == Move.CLIMB) {
                        in.moveY = 1;
                        yield body.getPosition().y >= f(w, 3);
                    }
                    in.jump = body.isGrounded() && presses++ > 3;
                    in.jumpHeld = true;
                    go(in, body, f(w, 1), f(w, 2), 1);
                    yield false;
                }
                default -> throw new IllegalArgumentException(plan[at]);
            };
            if (done || wait > 12) {
                if (!done) {
                    System.out.println("Gave up on \"" + plan[at] + "\" at " + body.getPosition());
                }
                at++;
                wait = 0;
                presses = 0;
            }
        }

        private float distance(Entity e, PlayerBody body) {
            return e.getNode().getLocalTranslation().distance(body.getPosition());
        }

        private float f(String[] w, int i) {
            return Float.parseFloat(w[i]);
        }

        private boolean go(InputFrame in, PlayerBody body, float x, float z, float effort) {
            float dx = x - body.getPosition().x;
            float dz = z - body.getPosition().z;
            float d = FastMath.sqrt(dx * dx + dz * dz);
            if (d < .35f) {
                return true;
            }
            float yaw = state.getCamera().getYaw();
            float sin = FastMath.sin(yaw);
            float cos = FastMath.cos(yaw);
            effort = Math.min(effort, .25f + d * .5f);
            in.moveY = (dx * sin + dz * cos) / d * effort;
            in.moveX = (-dx * cos + dz * sin) / d * effort;
            return false;
        }
    }

    private static final String PLAYGROUND = """
            wait .6; go 0 6; go 0 15.5; go -6 8; hit; go -10 6; go -10 12; jump -4 14; wait .3; go 4 8; jump 9.5 8; jump 14.5 8; flip 15 13;
            wait 3.4; hop 8 20; go 0 -2; pound; wait .4; vine -4 -14 7.4; jump -4 -20; wait 3.6; go 6 -10; go 12 -4; long 24 -4; wait 1
            """;

    private final GameState state;
    private final float seconds;
    private final int fps;
    private final File out;
    private int frame = -3;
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
        state = new GameState(level, new Script(plan));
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

        Fixed(int fps) {
            this.fps = fps;
        }

        @Override
        public float getTimePerFrame() {
            return 1f / fps;
        }
    }

    @Override
    public void simpleInitApp() {
        setDisplayFps(false);
        setDisplayStatView(false);
        flyCam.setEnabled(false);
        stateManager.attach(state);
        pixels = BufferUtils.createByteBuffer(cam.getWidth() * cam.getHeight() * 4);
        // The default framebuffer holds linear colors that are only converted on their way to the window.
        // Drawing into sRGB buffers gives the picture that a player sees.
        drawn = buffer(4);
        resolved = buffer(1);
        viewPort.setOutputFrameBuffer(drawn);
        guiViewPort.setOutputFrameBuffer(drawn);
    }

    @Override
    public void simpleRender(RenderManager rm) {
        if (state.getSession() == null) {
            return;
        }
        if (frame == 0) {
            started = System.nanoTime();
        }
        if (frame >= 0) {
            long t = System.nanoTime();
            save(new File(out, String.format("%05d.jpg", frame)));
            spent += System.nanoTime() - t;
        }
        if (++frame >= seconds * fps) {
            float ms = (System.nanoTime() - started - spent) / 1e6f / frame;
            Vector3f p = state.getSession().getPlayer().getPosition();
            System.out.printf("%d frames, %.0f ms each on this computer; mangoes %d, lanterns %s, at %s%n", frame, ms,
                    state.getSession().getMangoes(), state.getSession().getLanterns(), p);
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
